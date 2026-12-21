package com.spectre.vpn

import android.content.Context
import android.net.TrafficStats
import android.os.Process
import android.os.SystemClock
import libv2ray.CoreController
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.regex.Pattern

/**
 * Lecture du trafic réel qui traverse le moteur Xray (sortie "proxy").
 * Le format exact de queryAllOutboundTrafficStats() n'étant pas documenté, la lecture accepte
 * du JSON (objet par sortie ou liste de compteurs) ou du texte "uplink ... 123".
 */
object StatsParser {

    /** Retourne [envoyé, reçu] cumulés pour la sortie [tag], ou null si rien n'est lisible. */
    fun parse(raw: String?, tag: String): LongArray? {
        if (raw == null) return null
        val text = raw.trim()
        if (text.isEmpty()) return null

        // 1) Format JSON "par sortie" : {"proxy":{"uplink":1,"downlink":2}}
        try {
            if (text.startsWith("{")) {
                val root = JSONObject(text)
                val byTag = root.optJSONObject(tag)
                if (byTag != null) {
                    val up = firstLong(byTag, "uplink", "up", "upload", "tx")
                    val down = firstLong(byTag, "downlink", "down", "download", "rx")
                    if (up != null || down != null) {
                        return longArrayOf(up ?: 0L, down ?: 0L)
                    }
                }
            }
        } catch (e: Exception) {
        }

        // 2) Format "noms Xray" : outbound>>>proxy>>>traffic>>>uplink avec sa valeur
        val up2 = findAfter(text, Pattern.quote(">>>$tag>>>traffic>>>uplink"), 40, true)
        val down2 = findAfter(text, Pattern.quote(">>>$tag>>>traffic>>>downlink"), 40, true)
        if (up2 != null || down2 != null) {
            return longArrayOf(up2 ?: 0L, down2 ?: 0L)
        }

        // 3) Texte libre : on se place après le nom de la sortie, puis "uplink"/"downlink"
        val at = text.indexOf(tag)
        val zone = if (at >= 0) text.substring(at, Math.min(text.length, at + 400)) else text
        val up3 = findAfter(zone, "uplink", 8, false)
        val down3 = findAfter(zone, "downlink", 8, false)
        if (up3 != null || down3 != null) {
            return longArrayOf(up3 ?: 0L, down3 ?: 0L)
        }
        return null
    }

    private fun firstLong(obj: JSONObject, vararg names: String): Long? {
        for (n in names) {
            if (obj.has(n)) {
                val v = obj.optLong(n, Long.MIN_VALUE)
                if (v != Long.MIN_VALUE) return v
                val s = obj.optString(n, "").toLongOrNull()
                if (s != null) return s
            }
        }
        return null
    }

    /** Cherche [keyPattern], saute des caractères non alphanumériques, lit le nombre qui suit. */
    private fun findAfter(text: String, keyPattern: String, maxGap: Int, allowValueWord: Boolean): Long? {
        val valueWord = if (allowValueWord) "(?:value\\W{0,5})?" else ""
        val m = Pattern.compile(keyPattern + "\\W{0,$maxGap}?" + valueWord + "(\\d+)").matcher(text)
        if (m.find()) {
            return m.group(1)?.toLongOrNull()
        }
        return null
    }
}

/**
 * Mesure la consommation réelle pendant que le moteur tourne, et l'envoie au serveur au fil de l'eau.
 *
 * - On ne compte QUE le trafic du moteur (sortie "proxy") : pas les appels à l'API de l'app, pas le
 *   trafic hors VPN. Rien n'est compté quand le moteur n'est pas connecté.
 * - Un thread unique lit les compteurs chaque seconde et envoie au plus toutes les 5 secondes.
 * - Un lot envoyé garde le même numéro de séquence tant que le serveur ne l'a pas confirmé : un
 *   renvoi n'est jamais compté deux fois.
 * - Le serveur répond avec la consommation officielle et peut ordonner l'arrêt (stop).
 */
class UsageMeter(
    private val app: Context,
    private val core: CoreController,
    private val store: UsageStore?,
    private val onFatal: (String) -> Unit
) {

    private enum class Mode { CUMULATIVE, RESET, UID }

    @Volatile
    private var running = false
    private var thread: Thread? = null

    private var mode = Mode.CUMULATIVE
    private var lastUp = 0L
    private var lastDown = 0L
    private var baseRx = 0L
    private var baseTx = 0L
    private var everRead = false
    private var failures = 0

    private val reportToServer: Boolean = store != null
    private val sessionId: String = UUID.randomUUID().toString()
    private var seq = 0L
    private var batchSeq = 0L
    private var batchUp = 0L
    private var batchDown = 0L
    private var rejects = 0
    private var lastReportAt = 0L

    // ---------- Lecture des compteurs ----------

    private fun read(): LongArray? {
        return try {
            val raw = core.queryAllOutboundTrafficStats()
            val parsed = StatsParser.parse(raw, "proxy")
            if (parsed != null) everRead = true
            parsed
        } catch (e: Throwable) {
            null
        }
    }

    private fun uidBytes(): LongArray {
        val uid = Process.myUid()
        return longArrayOf(
            Math.max(0L, TrafficStats.getUidRxBytes(uid)),
            Math.max(0L, TrafficStats.getUidTxBytes(uid))
        )
    }

    private fun switchToUid() {
        val b = uidBytes()
        baseRx = b[0]
        baseTx = b[1]
        mode = Mode.UID
        AppLog.add("Compteur de secours activé")
    }

    /**
     * À appeler une fois, juste après la sonde de connexion : détermine si le moteur remet ses
     * compteurs à zéro à chaque lecture, et ignore le trafic de démarrage (sonde, poignée de main).
     */
    fun calibrate() {
        val a = read()
        if (a == null || a[0] + a[1] <= 0L) {
            switchToUid()
            return
        }
        val b = read()
        if (b != null && b[0] + b[1] < a[0] + a[1]) {
            mode = Mode.RESET
        } else {
            mode = Mode.CUMULATIVE
            lastUp = b?.get(0) ?: a[0]
            lastDown = b?.get(1) ?: a[1]
        }
        AppLog.add("Compteur du moteur prêt")
    }

    // ---------- Boucle ----------

    fun start() {
        if (running) return
        running = true
        lastReportAt = SystemClock.elapsedRealtime()

        val t = Thread(Runnable {
            while (running) {
                try {
                    Thread.sleep(AppConfig.SAMPLE_INTERVAL_MS)
                } catch (e: InterruptedException) {
                    break
                }
                if (!running) break

                try {
                    sample()
                    checkLimits()

                    if (reportToServer && running) {
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastReportAt >= AppConfig.REPORT_INTERVAL_MS) {
                            lastReportAt = now
                            report()
                        }
                    }
                } catch (e: Throwable) {
                    // une erreur ponctuelle ne doit jamais arrêter le comptage
                }
            }
        })
        t.isDaemon = true
        t.start()
        thread = t
    }

    fun stop() {
        running = false
        thread?.interrupt()
    }

    /** Dernière lecture + envoi (appelé à l'arrêt, avant la fermeture du moteur). */
    fun finalFlush() {
        try {
            sample()
            if (reportToServer) {
                report()
                if (batchUp + batchDown > 0L || pendingTotal() > 0L) report()
            }
        } catch (e: Throwable) {
        }
    }

    private fun pendingTotal(): Long =
        (store?.pendingUp() ?: 0L) + (store?.pendingDown() ?: 0L)

    // ---------- Échantillon ----------

    @Synchronized
    private fun sample() {
        var dUp = 0L
        var dDown = 0L

        when (mode) {
            Mode.CUMULATIVE -> {
                val cur = read()
                if (cur == null) {
                    noteFailure()
                } else {
                    failures = 0
                    if (cur[0] < lastUp || cur[1] < lastDown) {
                        // les compteurs ont été remis à zéro (moteur redémarré)
                        dUp = cur[0]
                        dDown = cur[1]
                    } else {
                        dUp = cur[0] - lastUp
                        dDown = cur[1] - lastDown
                    }
                    lastUp = cur[0]
                    lastDown = cur[1]
                }
            }
            Mode.RESET -> {
                val cur = read()
                if (cur == null) {
                    noteFailure()
                } else {
                    failures = 0
                    dUp = cur[0]
                    dDown = cur[1]
                }
            }
            Mode.UID -> {
                val b = uidBytes()
                dDown = Math.max(0L, b[0] - baseRx)
                dUp = Math.max(0L, b[1] - baseTx)
                baseRx = b[0]
                baseTx = b[1]
            }
        }

        if (dUp > 0L || dDown > 0L) {
            VpnState.sessionUp += dUp
            VpnState.sessionDown += dDown
            store?.addPending(dUp, dDown)
        }
    }

    private fun noteFailure() {
        // Si le moteur n'a jamais pu être lu, on bascule sur le compteur de secours.
        if (!everRead) {
            failures++
            if (failures >= 5) switchToUid()
        }
    }

    // ---------- Limites locales (le serveur reste l'autorité) ----------

    private fun checkLimits() {
        val st = store ?: return
        val lim = st.limits() ?: return

        val now = st.nowMs()
        val exp = lim[0]
        if (exp > 0L && now >= exp) {
            fatal("subscription_expired")
            return
        }
        if (lim[1] > 0L && lim[2] + pendingTotal() >= lim[1]) {
            fatal("data_quota_exhausted")
        }
    }

    private fun fatal(reason: String) {
        if (!running) return
        running = false
        onFatal(reason)
    }

    // ---------- Envoi au serveur ----------

    private val reporting = AtomicBoolean(false)

    private fun report() {
        val s = store ?: return
        if (!s.canReport()) return
        // un seul envoi à la fois (le serveur ne gère pas les écritures simultanées)
        if (!reporting.compareAndSet(false, true)) return
        try {
            sendPending(s, sessionId, true)
        } finally {
            reporting.set(false)
        }
    }

    /** Envoie un lot ; retourne true si le serveur l'a confirmé. */
    private fun sendPending(s: UsageStore, session: String, allowStop: Boolean): Boolean {
        val upP = s.pendingUp()
        val downP = s.pendingDown()
        if (upP + downP <= 0L && batchUp + batchDown <= 0L) return false

        if (batchUp + batchDown <= 0L) {
            // nouveau lot : on le fige (ce qui s'accumule ensuite ira dans le lot suivant)
            batchUp = upP
            batchDown = downP
            seq += 1
            batchSeq = seq
        }

        val r = s.report(session, batchSeq, batchUp, batchDown)
        val ack = r.ack

        if (ack != null) {
            s.subtractPending(batchUp, batchDown)
            batchUp = 0L
            batchDown = 0L
            rejects = 0

            if (ack.used >= 0L) {
                s.saveUsed(ack.used, ack.quota)
            }
            VpnState.changed()

            if (ack.stop && allowStop) {
                fatal(
                    when (ack.status) {
                        "active" -> "data_quota_exhausted"
                        else -> ack.status
                    }
                )
            }
            return true
        }

        val err = r.error
        if (err != null && SpectreApi.FATAL_ERRORS.contains(err)) {
            if (allowStop) fatal(err)
            return false
        }

        if (err == "bytes_out_of_range" || err == "invalid_session" || err == "invalid_bytes") {
            rejects++
            if (rejects >= 3) {
                // lot refusé à plusieurs reprises : on l'abandonne pour ne pas bloquer la suite
                s.subtractPending(batchUp, batchDown)
                batchUp = 0L
                batchDown = 0L
                rejects = 0
                AppLog.add("Une partie de la consommation a été ignorée")
            }
        }
        // sinon (réseau) : on réessaiera avec le même lot et le même numéro de séquence
        return false
    }

    companion object {

        private val flushing = AtomicBoolean(false)

        /**
         * Envoie la consommation restée en attente (VPN coupé, réseau absent lors du dernier envoi).
         * Sans effet si le VPN tourne : c'est alors le compteur du service qui s'en charge.
         * À appeler dans un thread.
         */
        fun flushPendingNow(context: Context) {
            val app = context.applicationContext
            if (VpnState.isActive) return
            flushStore(OrangeUsageStore(app))
            flushStore(SshUsageStore(app))
        }

        private fun flushStore(s: UsageStore) {
            if (!s.canReport()) return
            if (s.pendingUp() + s.pendingDown() <= 0L) return
            if (!flushing.compareAndSet(false, true)) return

            try {
                val up = s.pendingUp()
                val down = s.pendingDown()
                val r = s.report(UUID.randomUUID().toString(), 1L, up, down)
                val ack = r.ack
                if (ack != null) {
                    s.subtractPending(up, down)
                    if (ack.used >= 0L) s.saveUsed(ack.used, ack.quota)
                    VpnState.changed()
                }
            } finally {
                flushing.set(false)
            }
        }
    }
}
