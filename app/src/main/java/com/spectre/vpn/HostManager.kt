package com.spectre.vpn

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Décompte du host (4 h) et recherche automatique d'un nouveau host.
 *
 * - Le départ du décompte est fixé par le serveur au moment où le host est enregistré dans le bot.
 * - L'app se base sur l'horloge du serveur (écart mémorisé), jamais sur l'heure du téléphone seule.
 * - Le décompte tourne même si le VPN est arrêté : c'est une alarme système, pas l'écran.
 * - À partir de 3 h 40, l'app interroge le serveur toutes les 5 minutes, VPN connecté ou non.
 */
object HostManager {

    private const val ACTION_CHECK = "com.spectre.vpn.HOST_CHECK"
    private const val REQUEST_CODE = 7001

    fun serverNow(context: Context): Long =
        System.currentTimeMillis() + AccountManager.getClockOffset(context)

    /** Temps restant avant la fin de validité du host, ou -1 si le départ du décompte est inconnu. */
    fun remainingValidityMs(context: Context): Long {
        val setAt = AccountManager.getHostSetAt(context)
        if (setAt <= 0L) return -1L
        return setAt + AppConfig.HOST_VALIDITY_MS - serverNow(context)
    }

    /**
     * Enregistre le host reçu. Retourne true si le host lui-même a changé
     * (donc si le moteur doit être redémarré pour l'utiliser).
     */
    fun applyHost(context: Context, info: HostInfo): Boolean {
        val app = context.applicationContext
        val oldHost = AccountManager.getHost(app)
        val oldSetAt = AccountManager.getHostSetAt(app)

        val hostChanged = info.host != oldHost
        val setAt = when {
            info.setAt > 0L -> info.setAt
            hostChanged -> serverNow(app)
            else -> oldSetAt
        }

        AccountManager.saveHost(app, info.host)
        AccountManager.saveHostTiming(app, setAt)
        return hostChanged
    }

    /** Interroge le serveur maintenant (appel réseau : à lancer dans un thread). */
    fun checkNow(context: Context) {
        val app = context.applicationContext
        val token = AccountManager.getToken(app)

        if (token == null) {
            cancel(app)
            return
        }

        AccountManager.saveLastHostCheck(app, System.currentTimeMillis())
        val r = SpectreApi.getHostSync(app, token)
        val info = r.info

        if (info != null) {
            val changed = applyHost(app, info)
            if (changed) {
                AppLog.add("Nouveau serveur reçu")
                SpectreVpnService.instance?.onHostUpdated()
            } else {
                AppLog.add("Serveur à jour")
            }
        }

        // Si le VPN est coupé, on en profite pour envoyer la consommation en attente.
        UsageMeter.flushPendingNow(app)

        schedule(app)
    }

    /** Programme la prochaine vérification. */
    fun schedule(context: Context) {
        val app = context.applicationContext

        if (AccountManager.getToken(app) == null) {
            cancel(app)
            return
        }

        val now = System.currentTimeMillis()
        val setAt = AccountManager.getHostSetAt(app)
        val offset = AccountManager.getClockOffset(app)

        var next: Long
        if (setAt > 0L) {
            // moment de la première recherche = départ du décompte + 3 h 40 (en heure du téléphone)
            next = setAt - offset + AppConfig.HOST_REFRESH_AFTER_MS
        } else {
            next = now + AppConfig.HOST_POLL_INTERVAL_MS
        }

        if (next <= now) {
            // le décompte est dépassé : on cherche toutes les 5 minutes
            val last = AccountManager.getLastHostCheck(app)
            next = Math.max(now + 10000L, last + AppConfig.HOST_POLL_INTERVAL_MS)
        }

        try {
            val alarms = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending(app))
        } catch (e: Exception) {
            AppLog.add("Planification impossible")
        }
    }

    fun cancel(context: Context) {
        try {
            val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarms.cancel(pending(context))
        } catch (e: Exception) {
        }
    }

    private fun pending(context: Context): PendingIntent {
        val intent = Intent(context, HostAlarmReceiver::class.java)
        intent.action = ACTION_CHECK
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent, PendingIntent.FLAG_UPDATE_CURRENT)
    }
}

/** Reçoit l'alarme : vérifie le host en arrière-plan, puis programme la suivante. */
class HostAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext
        val pending = goAsync()

        Thread {
            try {
                HostManager.checkNow(app)
            } catch (e: Throwable) {
                HostManager.schedule(app)
            } finally {
                pending.finish()
            }
        }.start()
    }
}

/** Reprogramme l'alarme après un redémarrage du téléphone. */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            HostManager.schedule(context.applicationContext)
        }
    }
}
