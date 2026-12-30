package com.spectre.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Base64
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import java.io.File

class SpectreVpnService : VpnService() {

    companion object {
        const val ACTION_CONNECT = "com.spectre.vpn.CONNECT"
        const val ACTION_DISCONNECT = "com.spectre.vpn.DISCONNECT"
        const val EXTRA_PROFILE = "profile"
        private const val CHANNEL_ID = "spectre_vpn"
        private const val NOTIFICATION_ID = 1

        @Volatile
        var instance: SpectreVpnService? = null
    }

    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()

    private var vpnInterface: ParcelFileDescriptor? = null
    private var controller: CoreController? = null
    private var meter: UsageMeter? = null
    private var ssh: SshTunnel? = null

    @Volatile
    private var sshRetries = 0

    @Volatile
    private var generation = 0

    @Volatile
    private var profile = AccountManager.PROFILE_ORANGE

    // Aucun message du moteur n'est affiché : il peut contenir l'adresse du serveur.
    // Un callback par démarrage : l'arrêt tardif d'un ancien moteur ne peut pas couper le nouveau.
    private fun newCallback(gen: Int): CoreCallbackHandler = object : CoreCallbackHandler {
        override fun startup(): Long {
            return 0L
        }

        override fun shutdown(): Long {
            // Arrêt du moteur sans qu'on l'ait demandé : on coupe tout proprement.
            if (isCurrent(gen) && VpnState.status == VpnStatus.CONNECTED) {
                AppLog.add("Le moteur s'est arrêté")
                stopVpn("engine_failed")
            }
            return 0L
        }

        override fun onEmitStatus(code: Long, message: String?): Long {
            return 0L
        }
    }

    // =====================================================
    // CYCLE DE VIE
    // =====================================================

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action

        if (action == ACTION_CONNECT) {
            startForeground(NOTIFICATION_ID, buildNotification("Connexion en cours…"))
            if (VpnState.status == VpnStatus.CONNECTING || VpnState.status == VpnStatus.CONNECTED) {
                return START_NOT_STICKY
            }
            profile = intent?.getStringExtra(EXTRA_PROFILE) ?: AccountManager.PROFILE_ORANGE
            startEngine(false)
        } else if (action == ACTION_DISCONNECT) {
            stopVpn(null)
        }
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        stopVpn(null)
        super.onRevoke()
    }

    override fun onDestroy() {
        instance = null
        synchronized(lock) { generation += 1 }
        val m = meter
        meter = null
        m?.stop()

        val core = controller
        val tun = vpnInterface
        controller = null
        vpnInterface = null

        Thread(Runnable {
            try {
                core?.stopLoop()
            } catch (e: Throwable) {
            }
            try {
                tun?.close()
            } catch (e: Throwable) {
            }
            closeSsh()
        }).start()

        if (VpnState.status != VpnStatus.IDLE) {
            VpnState.status = VpnStatus.IDLE
            VpnState.message = ""
            VpnState.changed()
        }
        super.onDestroy()
    }

    // =====================================================
    // DÉMARRAGE
    // =====================================================

    private fun isCurrent(gen: Int): Boolean = gen == generation

    private fun setStatus(status: VpnStatus, message: String) {
        VpnState.status = status
        VpnState.message = message
        VpnState.changed()
    }

    private fun startEngine(restart: Boolean) {
        val gen = synchronized(lock) {
            generation += 1
            generation
        }

        Thread(Runnable {
            try {
                runStart(gen, restart)
            } catch (e: Throwable) {
                AppLog.add("Erreur au démarrage du VPN")
                failStart(gen, "engine_failed")
            }
        }).start()
    }

    private fun runStart(gen: Int, restart: Boolean) {
        setStatus(
            VpnStatus.CONNECTING,
            if (restart) "Changement de serveur…" else "Connexion…"
        )

        if (!restart) {
            VpnState.resetSession()
            VpnState.lastStopReason = null
            sshRetries = 0
            if (!NetUtil.hasNetwork(this)) {
                failStart(gen, "network_unavailable")
                return
            }
        }

        // Préparation du moteur (copie des fichiers, initialisation) pendant que le tunnel s'ouvre
        var prep: Thread? = null
        if (!restart) {
            prep = Thread(Runnable {
                try {
                    SshPrewarm.prepareAssets(applicationContext)
                    Libv2ray.initCoreEnv(File(filesDir, "assets").absolutePath, xudpKey())
                } catch (e: Throwable) {
                }
            })
            prep.start()
        }

        var sshPort = 0
        if (profile == AccountManager.PROFILE_SSH) {
            val sp = AccountManager.loadSsh(this)
            if (sp == null) {
                failStart(gen, "profile_missing")
                return
            }
            // Contrôle strict du forfait, sans appel au serveur
            val pend = AccountManager.getSshPendingUp(this) + AccountManager.getSshPendingDown(this)
            val reason = sp.limitReason(HostManager.serverNow(this), pend)
            if (reason != null) {
                failStart(gen, reason)
                return
            }
            // Tunnel déjà ouvert à l'avance (au lancement de l'app) : connexion quasi instantanée
            if (sp.link.isNotEmpty()) sshPort = -1 // Xray : pas de tunnel SSH
            if (!restart && sp.link.isEmpty()) {
                val warm = SshPrewarm.take(sp, 4000L)
                if (warm != null) {
                    val wt = warm.first
                    wt.onLost = { reason -> onSshLost(reason) }
                    if (wt.lost) {
                        try {
                            wt.close()
                        } catch (e: Throwable) {
                        }
                    } else {
                        ssh = wt
                        sshPort = warm.second
                        AppLog.add("Tunnel prêt à l'avance")
                    }
                }
            }

            if (sshPort == 0) setStatus(VpnStatus.CONNECTING, "Ouverture du tunnel…")
            // Réessaie jusqu'à réussir (ou jusqu'à ce que l'utilisateur déconnecte).
            // Seul un mauvais identifiant est définitif ; les réponses HTTP n'arrêtent plus rien.
            var attempt = 0
            while (sshPort == 0) {
                if (!isCurrent(gen)) {
                    closeSsh()
                    return
                }
                attempt += 1
                try {
                    sshPort = openSsh(sp)
                    break
                } catch (e: SshError) {
                    if (e.code == "ssh_auth_failed") {
                        failStart(gen, e.code)
                        return
                    }
                    closeSsh()
                    AppLog.add("Essai " + attempt + " échoué, nouvel essai…")
                    setStatus(VpnStatus.CONNECTING, "Nouvelle tentative (" + (attempt + 1) + ")")
                    val pause = if (attempt < 3) 500 else if (attempt < 6) 1500 else 4000
                    var w = 0
                    while (w < pause) {
                        if (!isCurrent(gen)) return
                        Thread.sleep(100)
                        w += 100
                    }
                }
            }
            if (!isCurrent(gen)) {
                closeSsh()
                return
            }
        }

        val config = buildConfig(sshPort)
        if (config == null) {
            failStart(gen, "profile_missing")
            return
        }

        // Redémarrage : on ferme d'abord le compteur (dernier envoi) puis l'ancien moteur.
        // L'ancien tunnel reste ouvert : le trafic est bloqué (pas de fuite) pendant le changement.
        val oldTun = vpnInterface
        if (restart) {
            val oldMeter = meter
            meter = null
            oldMeter?.stop()
            oldMeter?.finalFlush()
            val oldCore = controller
            controller = null
            try {
                oldCore?.stopLoop()
            } catch (e: Throwable) {
            }
        }

        if (prep != null) {
            try {
                prep.join(8000)
            } catch (e: InterruptedException) {
            }
        } else {
            SshPrewarm.prepareAssets(applicationContext)
            Libv2ray.initCoreEnv(File(filesDir, "assets").absolutePath, xudpKey())
        }

        val builder = Builder()
            .setSession("SHIFU VPN")
            .setMtu(AccountManager.getMtu(this))
            .addAddress("10.10.14.2", 30)
            .addRoute("0.0.0.0", 0)
            // IPv6 aussi dans le tunnel : sinon il sortirait directement par le réseau mobile
            .addAddress("fd00:10:10:14::2", 126)
            .addRoute("::", 0)
            .addDnsServer("1.1.1.1")

        // Le trafic de l'app elle-même (API, vérifications) ne passe pas dans le tunnel
        try {
            builder.addDisallowedApplication(packageName)
        } catch (e: Exception) {
        }

        val tun = builder.establish()
        if (tun == null) {
            failStart(gen, "tunnel_refused")
            return
        }

        if (!isCurrent(gen)) {
            try {
                tun.close()
            } catch (e: Exception) {
            }
            return
        }

        vpnInterface = tun
        if (oldTun != null) {
            try {
                oldTun.close()
            } catch (e: Exception) {
            }
        }

        val core = Libv2ray.newCoreController(newCallback(gen))
        controller = core
        core.startLoop(config, tun.fd)

        // 1) Attendre que le moteur tourne vraiment
        var waited = 0
        while (!core.isRunning && waited < 250) {
            if (!isCurrent(gen)) return
            Thread.sleep(40)
            waited++
        }
        if (!core.isRunning) {
            failStart(gen, "engine_failed")
            return
        }

        // 2) Profil SSH : la session est déjà authentifiée et le moteur tourne, donc on affiche « Connecté »
        //    tout de suite. La vérification d'une vraie requête continue en arrière-plan et coupe
        //    proprement si le serveur ne répond pas. Les autres profils gardent la vérification avant.
        val fast = profile == AccountManager.PROFILE_SSH
        if (!fast) {
            var ms = -1L
            for (attempt in 0 until 3) {
                if (!isCurrent(gen)) return
                ms = try {
                    core.measureDelay(AppConfig.PROBE_URL)
                } catch (e: Throwable) {
                    -1L
                }
                if (ms > 0L) break
                Thread.sleep(1000)
            }
            if (ms <= 0L) {
                failStart(gen, "server_unreachable")
                return
            }
        }
        if (!isCurrent(gen)) return

        // 3) Compteur de consommation : coupure automatique dès que le forfait est atteint
        val store: UsageStore = if (profile == AccountManager.PROFILE_SSH) {
            SshUsageStore(applicationContext)
        } else {
            OrangeUsageStore(applicationContext)
        }
        val m = UsageMeter(applicationContext, core, store) { reason ->
            AppLog.add("Arrêt demandé : " + SpectreApi.errorMessage(reason))
            stopVpn(reason)
        }
        m.calibrate()
        m.start()
        meter = m

        if (!restart || VpnState.connectedAtElapsed == 0L) {
            VpnState.connectedAtElapsed = SystemClock.elapsedRealtime()
        }
        AppLog.add("Connecté")
        updateNotification("Protection active")
        setStatus(VpnStatus.CONNECTED, "Connecté")

        if (fast) verifyInBackground(gen, core)
    }

    /** Contrôle réel du trafic après l'affichage « Connecté » : 3 essais rapides, sinon arrêt propre. */
    private fun verifyInBackground(gen: Int, core: CoreController) {
        Thread(Runnable {
            var ok = false
            for (attempt in 0 until 3) {
                if (!isCurrent(gen)) return@Runnable
                val ms = try {
                    core.measureDelay(AppConfig.PROBE_URL)
                } catch (e: Throwable) {
                    -1L
                }
                if (ms > 0L) {
                    ok = true
                    break
                }
                try {
                    Thread.sleep(700)
                } catch (e: InterruptedException) {
                    return@Runnable
                }
            }
            if (!ok && isCurrent(gen)) failStart(gen, "server_unreachable")
        }).start()
    }

    private fun failStart(gen: Int, reason: String) {
        if (!isCurrent(gen)) return
        AppLog.add("Échec : " + SpectreApi.errorMessage(reason))
        stopVpn(reason)
    }

    // =====================================================
    // ARRÊT
    // =====================================================

    private fun stopVpn(reason: String?) {
        synchronized(lock) { generation += 1 }

        if (VpnState.status == VpnStatus.STOPPING) return

        // Session terminée : on la range dans l'historique
        if (VpnState.status == VpnStatus.CONNECTED && VpnState.connectedAtElapsed > 0L) {
            val dur = (SystemClock.elapsedRealtime() - VpnState.connectedAtElapsed) / 1000L
            if (dur >= 2L) {
                SessionHistory.add(
                    applicationContext,
                    SessionEntry(
                        System.currentTimeMillis() - dur * 1000L, dur,
                        VpnState.sessionDown, VpnState.sessionUp, reason ?: "manual"
                    )
                )
            }
        }
        setStatus(VpnStatus.STOPPING, "Arrêt…")

        val m = meter
        meter = null
        m?.stop()

        val core = controller
        val tun = vpnInterface
        controller = null
        vpnInterface = null

        Thread(Runnable {
            // dernier envoi de la consommation pendant que le réseau est encore là
            try {
                m?.finalFlush()
            } catch (e: Throwable) {
            }
            try {
                core?.stopLoop()
            } catch (e: Throwable) {
            }
            try {
                tun?.close()
            } catch (e: Throwable) {
            }

            closeSsh()

            VpnState.lastStopReason = reason
            VpnState.status = VpnStatus.IDLE
            VpnState.message = ""
            VpnState.changed()

            main.post {
                try {
                    stopForeground(true)
                } catch (e: Throwable) {
                }
                stopSelf()
            }
        }).start()
    }

    // =====================================================
    // ACTIONS DEPUIS L'EXTÉRIEUR
    // =====================================================

    /** Appelé quand un nouveau host a été reçu : redémarre le moteur pour l'utiliser. */
    fun onHostUpdated() {
        // Le profil SSH n'utilise pas le host du serveur ; un lien MTN personnel a le sien
        if (profile == AccountManager.PROFILE_SSH) return
        if (profile == AccountManager.PROFILE_MTN && AccountManager.getMtnVless(this) != null) return
        if (VpnState.status != VpnStatus.CONNECTED) return
        AppLog.add("Changement de serveur en cours")
        startEngine(true)
    }

    // =====================================================
    // TUNNEL SSH
    // =====================================================

    private fun openSsh(p: SshProfile): Int {
        closeSsh()
        val t = SshTunnel(p) { reason -> onSshLost(reason) }
        ssh = t
        return t.open()
    }

    private fun closeSsh() {
        val t = ssh
        ssh = null
        try {
            t?.close()
        } catch (e: Throwable) {
        }
    }

    /** La session SSH est tombée : reconnexion automatique (3 essais) ou arrêt du VPN. */
    private fun onSshLost(reason: String) {
        if (profile != AccountManager.PROFILE_SSH) return
        if (VpnState.status != VpnStatus.CONNECTED) return

        if (AccountManager.getAutoReconnect(this) && sshRetries < 3) {
            sshRetries += 1
            AppLog.add("Connexion perdue : reconnexion…")
            startEngine(true)
        } else {
            AppLog.add("Connexion perdue")
            stopVpn(reason)
        }
    }

    /** Test du moteur (bouton Tester) : retourne la latence en ms, ou -1. À appeler dans un thread. */
    fun probe(): Long {
        val core = controller ?: return -1L
        return try {
            core.measureDelay(AppConfig.PROBE_URL)
        } catch (e: Throwable) {
            -1L
        }
    }

    // =====================================================
    // OUTILS
    // =====================================================

    private fun buildConfig(sshPort: Int = 0): String? {
        // Config Xray complète fournie par l'utilisateur (prioritaire)
        val custom = AccountManager.getCustomXrayConfig(this)
        if (!custom.isNullOrBlank() && custom.trim().startsWith("{")) {
            AppLog.add("Utilisation de la config Xray personnalisée")
            return custom
        }
        val opts = VpnOptions(AccountManager.getDns(this), AccountManager.getMux(this))
        if (profile == AccountManager.PROFILE_SSH) {
            val link = AccountManager.loadSsh(this)?.link ?: ""
            if (link.isNotEmpty()) return ProtocolParser.parse(link).outbound?.let { XrayConfig.custom(it, opts) }
            return if (sshPort > 0) XrayConfig.ssh(sshPort, opts) else null
        }
        if (profile == AccountManager.PROFILE_MTN) {
            // Lien personnel (vless/vmess/trojan) : parse multi-protocoles
            val raw = AccountManager.getMtnVless(this)
            if (raw != null) {
                val parsed = ProtocolParser.parse(raw)
                if (parsed.outbound != null) {
                    return XrayConfig.custom(parsed.outbound, opts)
                }
                // fallback VLESS pur
                val v = VlessParser.parse(raw).profile ?: return null
                return XrayConfig.custom(v.outbound, opts)
            }
            val mtnHost = AccountManager.getHost(this) ?: return null
            return XrayConfig.mtn(mtnHost, opts)
        }
        val host = AccountManager.getHost(this) ?: return null
        return XrayConfig.orange(host, opts)
    }

    /** Le moteur exige une clé de 32 octets, encodée en base64 URL-safe sans padding. */
    private fun xudpKey(): String {
        val id = AccountManager.deviceId(this)
        val bytes = id.toByteArray(Charsets.UTF_8).copyOf(32)
        return Base64.encodeToString(
            bytes,
            Base64.NO_PADDING or Base64.URL_SAFE or Base64.NO_WRAP
        )
    }

    private fun buildNotification(text: String): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "SHIFU VPN", NotificationManager.IMPORTANCE_LOW)
        )

        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("SHIFU VPN")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        try {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NOTIFICATION_ID, buildNotification(text))
        } catch (e: Exception) {
        }
    }
}
