package com.spectre.vpn

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class UserAccount(
    val matricule: String,
    val name: String,
    val planCode: String,
    val plan: String,
    val expiration: String,
    val quotaBytes: Long,
    val usedBytes: Long
) {

    val unlimited: Boolean
        get() = quotaBytes <= 0L

    fun expirationMillis(): Long {
        return try {
            val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
            format.timeZone = TimeZone.getTimeZone("UTC")
            val date = format.parse(expiration.take(19))
            if (date == null) 0L else date.time
        } catch (e: Exception) {
            0L
        }
    }

    fun daysLeft(now: Long = System.currentTimeMillis()): Long {
        val diff = expirationMillis() - now
        return if (diff <= 0L) 0L else (diff + 86399999L) / 86400000L
    }

    fun expirationText(): String {
        val millis = expirationMillis()
        if (millis <= 0L) return "—"
        return SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date(millis))
    }
}

fun formatBytes(bytes: Long): String {
    val b = if (bytes < 0L) 0L else bytes
    return when {
        b < 1024L -> "$b o"
        b < 1024L * 1024L -> String.format("%.1f Ko", b / 1024.0)
        b < 1024L * 1024L * 1024L -> String.format("%.1f Mo", b / (1024.0 * 1024.0))
        else -> String.format("%.2f Go", b / (1024.0 * 1024.0 * 1024.0))
    }
}
