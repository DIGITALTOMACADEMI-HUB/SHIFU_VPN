package com.spectre.vpn

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File

/**
 * Prépare la connexion AVANT que l'utilisateur appuie sur le bouton :
 *  - copie des fichiers du moteur (geoip / geosite) une seule fois ;
 *  - ouverture à l'avance de la session SSH (poignée de main = l'étape la plus lente).
 * Quand on appuie sur Connexion, le service récupère ce tunnel déjà authentifié :
 * il ne reste plus qu'à démarrer le moteur (moins d'une seconde).
 * Le tunnel inutilisé est fermé au bout de MAX_AGE_MS. Aucune donnée n'est consommée à vide.
 */
object SshPrewarm {

    private const val MAX_AGE_MS = 90_000L

    private val lock = Object()
    private val main = Handler(Looper.getMainLooper())

    private var tunnel: SshTunnel? = null
    private var port = 0
    private var readyAt = 0L
    private var profileId = ""
    private var opening = false
    private var expiry: Runnable? = null

    private fun idOf(p: SshProfile): String = p.key + "|" + p.host + "|" + p.port + "|" + p.username

    /** Copie geoip.dat / geosite.dat dans le stockage de l'app (une seule fois). */
    fun prepareAssets(context: Context) {
        val dir = File(context.filesDir, "assets")
        if (!dir.exists()) dir.mkdirs()
        for (name in arrayOf("geoip.dat", "geosite.dat")) {
            val target = File(dir, name)
            if (target.exists() && target.length() > 0L) continue
            try {
                context.assets.open(name).use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            } catch (e: Exception) {
            }
        }
    }

    /** À appeler dès que possible (démarrage de l'app, fin d'une session, clé enregistrée). */
    fun warm(context: Context) {
        val app = context.applicationContext
        if (VpnState.isActive || VpnState.status == VpnStatus.STOPPING) return

        val p = AccountManager.loadSsh(app) ?: return
        if (p.link.isNotEmpty()) return
        val pending = AccountManager.getSshPendingUp(app) + AccountManager.getSshPendingDown(app)
        if (p.limitReason(HostManager.serverNow(app), pending) != null) return

        synchronized(lock) {
            if (opening) return
            if (tunnel != null && profileId == idOf(p) && SystemClock.elapsedRealtime() - readyAt < MAX_AGE_MS && tunnel?.lost == false) return
            opening = true
        }

        Thread(Runnable {
            var t: SshTunnel? = null
            var openedPort = 0
            try {
                prepareAssets(app)
                if (NetUtil.hasNetwork(app)) {
                    t = SshTunnel(p) { }
                    openedPort = t.open()
                }
            } catch (e: Throwable) {
                try {
                    t?.close()
                } catch (x: Throwable) {
                }
                t = null
            }

            synchronized(lock) {
                val old = tunnel
                if (t != null) {
                    tunnel = t
                    port = openedPort
                    readyAt = SystemClock.elapsedRealtime()
                    profileId = idOf(p)
                    scheduleExpiry()
                    if (old != null && old !== t) {
                        try {
                            old.close()
                        } catch (x: Throwable) {
                        }
                    }
                }
                opening = false
                lock.notifyAll()
            }
        }).start()
    }

    private fun scheduleExpiry() {
        val old = expiry
        if (old != null) main.removeCallbacks(old)
        val r = Runnable { cancel() }
        expiry = r
        main.postDelayed(r, MAX_AGE_MS)
    }

    /**
     * Récupère le tunnel préparé (attend jusqu'à waitMs s'il est en cours d'ouverture).
     * Retourne null si rien d'utilisable : le service ouvre alors sa propre session.
     */
    fun take(p: SshProfile, waitMs: Long): Pair<SshTunnel, Int>? {
        val end = SystemClock.elapsedRealtime() + waitMs
        synchronized(lock) {
            while (opening) {
                val left = end - SystemClock.elapsedRealtime()
                if (left <= 0L) break
                try {
                    lock.wait(left)
                } catch (e: InterruptedException) {
                    break
                }
            }
            val t = tunnel ?: return null
            tunnel = null
            val old = expiry
            if (old != null) main.removeCallbacks(old)
            expiry = null

            val fresh = SystemClock.elapsedRealtime() - readyAt < MAX_AGE_MS
            if (!fresh || t.lost || profileId != idOf(p)) {
                try {
                    t.close()
                } catch (x: Throwable) {
                }
                return null
            }
            return Pair(t, port)
        }
    }

    /** Ferme le tunnel préparé (clé supprimée, délai dépassé…). */
    fun cancel() {
        synchronized(lock) {
            val t = tunnel
            tunnel = null
            val old = expiry
            if (old != null) main.removeCallbacks(old)
            expiry = null
            if (t != null) {
                Thread(Runnable {
                    try {
                        t.close()
                    } catch (x: Throwable) {
                    }
                }).start()
            }
        }
    }
}
