package com.spectre.vpn

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Date ISO du serveur (UTC) vers millisecondes ; 0 si illisible. */
fun isoToMillis(iso: String): Long {
    return try {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        val date = format.parse(iso.take(19))
        if (date == null) 0L else date.time
    } catch (e: Exception) {
        0L
    }
}

/** Profil SSH téléchargé avec une clé d'activation. Le forfait est contrôlé localement. */
data class SshProfile(
    val key: String,
    val label: String,
    val plan: String,
    val host: String,
    val port: Int,
    val username: String,
    val password: String,
    val payload: String,
    val quotaBytes: Long,
    val usedBytes: Long,
    val expiresAtMs: Long,
    val updatedAt: Long,
    val link: String = "",
    val proxy: String = ""
) {

    /** Jamais d'hôte, d'identifiants ni de payload dans les journaux. */
    override fun toString(): String = "SshProfile(***)"

    val unlimited: Boolean
        get() = quotaBytes <= 0L

    fun daysLeft(now: Long): Long {
        val diff = expiresAtMs - now
        return if (diff <= 0L) 0L else (diff + 86399999L) / 86400000L
    }

    fun expirationText(): String {
        if (expiresAtMs <= 0L) return "—"
        return SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date(expiresAtMs))
    }

    /** Raison de blocage (date atteinte ou quota atteint), ou null si le forfait est encore valide. */
    fun limitReason(now: Long, pendingBytes: Long): String? {
        if (expiresAtMs > 0L && now >= expiresAtMs) return "subscription_expired"
        if (quotaBytes > 0L && usedBytes + pendingBytes >= quotaBytes) return "data_quota_exhausted"
        return null
    }
}
