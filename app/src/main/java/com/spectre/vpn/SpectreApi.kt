package com.spectre.vpn

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class VerifyResult(val account: UserAccount?, val error: String?)

class HostInfo(
    val host: String,
    /** Moment d'enregistrement du host (horloge du serveur, ms), 0 si le serveur ne l'indique pas. */
    val setAt: Long,
    val expiresAt: Long,
    val refreshAt: Long
)

class HostResult(val info: HostInfo?, val error: String?)

class UsageAck(
    val used: Long,
    val quota: Long,
    val stop: Boolean,
    val status: String
)

class UsageResult(val ack: UsageAck?, val error: String?)

class SshResult(val profile: SshProfile?, val error: String?)

object SpectreApi {

    private val main = Handler(Looper.getMainLooper())

    /** Erreurs qui obligent à couper le VPN (le compte n'est plus utilisable). */
    val FATAL_ERRORS = setOf(
        "subscription_expired",
        "data_quota_exhausted",
        "account_suspended",
        "client_not_found",
        "invalid_token",
        "device_limit",
        "invalid_expiration"
    )

    // =====================================================
    // APPELS SYNCHRONES (à utiliser dans un thread, jamais sur le thread principal)
    // =====================================================

    fun verifyTokenSync(context: Context, token: String): VerifyResult {
        val body = JSONObject()
        body.put("action", "verify_token")
        body.put("token", token)

        val r = postSync(context, body)
        val json = r.first ?: return VerifyResult(null, r.second)

        return try {
            val c = json.getJSONObject("client")
            VerifyResult(
                UserAccount(
                    matricule = c.optString("matricule"),
                    name = c.optString("nom"),
                    planCode = c.optString("code_abonnement"),
                    plan = c.optString("forfait"),
                    expiration = c.optString("date_expiration"),
                    quotaBytes = c.optLong("quota_octets", 0L),
                    usedBytes = c.optLong("consommation_octets", 0L)
                ),
                null
            )
        } catch (e: Exception) {
            VerifyResult(null, "invalid_response")
        }
    }

    fun getHostSync(context: Context, token: String): HostResult {
        val body = JSONObject()
        body.put("action", "get_host")
        body.put("token", token)

        val r = postSync(context, body)
        val json = r.first ?: return HostResult(null, r.second)

        val host = json.optString("host", "").trim()
        if (host.isEmpty()) return HostResult(null, "host_not_configured")

        return HostResult(
            HostInfo(
                host = host,
                setAt = json.optLong("host_set_at", 0L),
                expiresAt = json.optLong("host_expires_at", 0L),
                refreshAt = json.optLong("refresh_after_at", 0L)
            ),
            null
        )
    }

    fun reportUsageSync(
        context: Context,
        token: String,
        sessionId: String,
        seq: Long,
        upBytes: Long,
        downBytes: Long
    ): UsageResult {
        val body = JSONObject()
        body.put("action", "report_usage")
        body.put("token", token)
        body.put("session_id", sessionId)
        body.put("seq", seq)
        body.put("up_bytes", upBytes)
        body.put("down_bytes", downBytes)

        val r = postSync(context, body)
        val json = r.first ?: return UsageResult(null, r.second)

        return UsageResult(
            UsageAck(
                used = json.optLong("consommation_octets", -1L),
                quota = json.optLong("quota_octets", 0L),
                stop = json.optBoolean("stop", false),
                status = json.optString("status", "active")
            ),
            null
        )
    }

    // ---------- Profil SSH (pont /ssh-event) ----------

    fun sshGetSync(context: Context, key: String): SshResult {
        val body = JSONObject()
        body.put("action", "ssh_get")
        body.put("key", key)

        val r = postSync(context, body, Secrets.SSH_API_URL)
        val json = r.first ?: return SshResult(null, r.second)

        val k = json.optJSONObject("key")
        val link = json.optString("xray", "")
        val s = json.optJSONObject("ssh") ?: if (link.isNotEmpty()) JSONObject() else null
        if (k == null || s == null) return SshResult(null, "invalid_response")

        val profile = SshProfile(
            key = key,
            label = k.optString("label", ""),
            plan = k.optString("forfait", ""),
            host = s.optString("host", ""),
            port = s.optInt("port", 22),
            username = s.optString("username", ""),
            password = s.optString("password", ""),
            payload = s.optString("payload", ""),
            quotaBytes = k.optLong("quota_octets", 0L),
            usedBytes = k.optLong("consommation_octets", 0L),
            expiresAtMs = isoToMillis(k.optString("expires_at", "")),
            updatedAt = json.optLong("server_time", System.currentTimeMillis()),
            link = link,
            proxy = s.optString("proxy", "")
        )
        if ((link.isEmpty() && (profile.host.isEmpty() || profile.username.isEmpty())) || profile.expiresAtMs <= 0L) {
            return SshResult(null, "invalid_response")
        }
        return SshResult(profile, null)
    }

    fun sshGet(context: Context, key: String, callback: (SshProfile?, String?) -> Unit) {
        val app = context.applicationContext
        Thread {
            AppLog.add("Mise à jour du serveur…")
            val r = sshGetSync(app, key)
            main.post { callback(r.profile, r.error) }
        }.start()
    }

    fun sshReportUsageSync(
        context: Context,
        key: String,
        sessionId: String,
        seq: Long,
        upBytes: Long,
        downBytes: Long
    ): UsageResult {
        val body = JSONObject()
        body.put("action", "ssh_report")
        body.put("key", key)
        body.put("session_id", sessionId)
        body.put("seq", seq)
        body.put("up_bytes", upBytes)
        body.put("down_bytes", downBytes)

        val r = postSync(context, body, Secrets.SSH_API_URL)
        val json = r.first
        if (json == null) {
            val mapped = when (r.second) {
                "key_expired" -> "subscription_expired"
                "quota_exhausted" -> "data_quota_exhausted"
                "key_not_found" -> "client_not_found"
                else -> r.second
            }
            return UsageResult(null, mapped)
        }

        val status = json.optString("status", "active")
        return UsageResult(
            UsageAck(
                used = json.optLong("consommation_octets", -1L),
                quota = json.optLong("quota_octets", 0L),
                stop = json.optBoolean("stop", false),
                status = when (status) {
                    "key_expired" -> "subscription_expired"
                    "quota_exhausted" -> "data_quota_exhausted"
                    else -> status
                }
            ),
            null
        )
    }

    // =====================================================
    // APPELS ASYNCHRONES POUR L'ÉCRAN (le résultat revient sur le thread principal)
    // =====================================================

    fun verifyToken(context: Context, token: String, callback: (UserAccount?, String?) -> Unit) {
        val app = context.applicationContext
        Thread {
            AppLog.add("Vérification du compte…")
            val r = verifyTokenSync(app, token)
            main.post { callback(r.account, r.error) }
        }.start()
    }

    fun getHost(context: Context, token: String, callback: (HostInfo?, String?) -> Unit) {
        val app = context.applicationContext
        Thread {
            AppLog.add("Recherche du serveur…")
            val r = getHostSync(app, token)
            main.post { callback(r.info, r.error) }
        }.start()
    }

    // =====================================================
    // MESSAGES
    // =====================================================

    fun errorMessage(code: String?): String = when (code) {
        null -> "Une erreur est survenue"
        "invalid_token" -> "Token invalide"
        "client_not_found" -> "Token introuvable (ou abonnement terminé)"
        "account_suspended" -> "Compte suspendu"
        "subscription_expired" -> "Votre forfait a expiré"
        "data_quota_exhausted" -> "Vos données sont épuisées"
        "host_not_configured" -> "Serveur non configuré"
        "device_limit" -> "Nombre maximum d'appareils atteint pour ce token"
        "invalid_device" -> "Appareil non reconnu"
        "bytes_out_of_range" -> "Consommation refusée par le serveur"
        "invalid_session" -> "Session invalide"
        "network_error" -> "Connexion impossible pour le moment"
        "api_not_configured" -> "Serveur non configuré dans l'application (liens API manquants)"
        "network_unavailable" -> "Aucun réseau mobile disponible"
        "profile_missing" -> "Profil introuvable ou incomplet"
        "tunnel_refused" -> "Tunnel VPN refusé"
        "engine_failed" -> "Le démarrage a échoué, réessayez"
        "server_unreachable" -> "Le serveur ne répond pas"
        "invalid_response" -> "Réponse du serveur invalide"
        "key_not_found" -> "Clé inconnue ou désactivée"
        "key_expired" -> "Cette clé a expiré"
        "invalid_key" -> "Format de clé invalide"
        "ssh_not_configured" -> "Aucun serveur disponible pour le moment"
        "quota_exhausted" -> "Vos données sont épuisées"
        "ssh_failed" -> "Connexion impossible pour le moment"
        "ssh_auth_failed" -> "Accès refusé : vérifiez votre clé"
        "payload_refused" -> "Le serveur a refusé la connexion"
        "ssh_lost" -> "Connexion interrompue"
        else -> "Erreur du serveur"
    }

    // =====================================================
    // RÉSEAU
    // =====================================================

    /** Retourne (json, null) en cas de succès, (null, code d'erreur) sinon. */
    private fun postSync(
        context: Context,
        body: JSONObject,
        url: String = Secrets.API_URL
    ): Pair<JSONObject?, String?> {
        val app = context.applicationContext
        val action = body.optString("action")

        // Lien du serveur pas encore configuré (voir tools/set_api.py)
        if (url.contains("invalid.invalid")) return Pair(null, "api_not_configured")

        try {
            body.put("device_id", AccountManager.deviceId(app))

            val connection = URL(url).openConnection() as HttpURLConnection
            var text = ""
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                connection.useCaches = false
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")

                connection.outputStream.use {
                    it.write(body.toString().toByteArray(Charsets.UTF_8))
                }

                val code = connection.responseCode
                val stream = if (code >= 400) connection.errorStream else connection.inputStream
                text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            } finally {
                connection.disconnect()
            }

            val json = try {
                JSONObject(text)
            } catch (e: Exception) {
                AppLog.add("Réponse du serveur illisible")
                return Pair(null, "invalid_response")
            }

            val serverTime = json.optLong("server_time", 0L)
            if (serverTime > 0L) {
                AccountManager.saveClockOffset(app, serverTime - System.currentTimeMillis())
            }

            if (json.optBoolean("success", false)) {
                return Pair(json, null)
            }

            val error = json.optString("error", "unknown_error")
            if (action != "report_usage" && action != "ssh_report") {
                AppLog.add("Serveur : " + errorMessage(error))
            }
            return Pair(null, error)
        } catch (e: Exception) {
            if (action != "report_usage" && action != "ssh_report") {
                AppLog.add("Réseau indisponible")
            }
            return Pair(null, "network_error")
        }
    }
}
