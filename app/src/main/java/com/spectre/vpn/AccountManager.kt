package com.spectre.vpn

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID

object AccountManager {

    private const val PREFS = "spectre_prefs"

    const val PROFILE_ORANGE = "orange"
    const val PROFILE_MTN = "mtn"
    const val PROFILE_SSH = "ssh"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---------- Valeurs chiffrées ----------

    private fun putSecret(context: Context, name: String, value: String?) {
        val e = prefs(context).edit()
        if (value == null) {
            e.remove(name)
        } else {
            val sealed = SecureStore.encrypt(value)
            if (sealed != null) e.putString(name, sealed) else e.remove(name)
        }
        e.apply()
    }

    private fun getSecret(context: Context, name: String): String? {
        val stored = prefs(context).getString(name, null) ?: return null
        return SecureStore.decrypt(stored)
    }

    // ---------- Identifiant d'appareil (aléatoire, propre à l'installation) ----------

    fun deviceId(context: Context): String {
        val p = prefs(context)
        val existing = p.getString("device_id", null)
        if (existing != null && existing.length >= 8) return existing
        val fresh = UUID.randomUUID().toString()
        p.edit().putString("device_id", fresh).commit()
        return fresh
    }

    // ---------- Token ----------

    fun saveToken(context: Context, token: String) = putSecret(context, "token_enc", token)

    fun getToken(context: Context): String? = getSecret(context, "token_enc")

    // ---------- Profil actif ----------

    fun getActiveProfile(context: Context): String =
        PROFILE_SSH // l'application fonctionne uniquement avec la clé SSH

    fun setActiveProfile(context: Context, profile: String) {
        prefs(context).edit().putString("active_profile", profile).apply()
    }

    // ---------- Réglages VPN ----------

    fun getHistoryJson(context: Context): String = prefs(context).getString("history", "[]") ?: "[]"

    fun setHistoryJson(context: Context, json: String) {
        prefs(context).edit().putString("history", json).apply()
    }

    fun getDns(context: Context): String = prefs(context).getString("dns", "1.1.1.1") ?: "1.1.1.1"

    fun setDns(context: Context, dns: String) {
        prefs(context).edit().putString("dns", dns).apply()
    }

    fun getMux(context: Context): Boolean = prefs(context).getBoolean("mux", false)

    fun setMux(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("mux", on).apply()
    }

    // ---------- Apparence et réglages professionnels ----------

    fun getTheme(context: Context): String = prefs(context).getString("theme", "dark") ?: "dark"

    fun setTheme(context: Context, theme: String) {
        prefs(context).edit().putString("theme", theme).apply()
    }

    fun getAccent(context: Context): String = prefs(context).getString("accent", "aurore") ?: "aurore"

    fun setAccent(context: Context, accent: String) {
        prefs(context).edit().putString("accent", accent).apply()
    }

    fun getLanguage(context: Context): String = prefs(context).getString("language", "fr") ?: "fr"

    fun setLanguage(context: Context, lang: String) {
        prefs(context).edit().putString("language", lang).apply()
    }

    fun getCustomXrayConfig(context: Context): String? =
        prefs(context).getString("custom_xray_config", null)

    fun setCustomXrayConfig(context: Context, json: String?) {
        val e = prefs(context).edit()
        if (json == null) e.remove("custom_xray_config") else e.putString("custom_xray_config", json)
        e.apply()
    }

    fun getMtu(context: Context): Int = prefs(context).getInt("mtu", 1500)

    fun setMtu(context: Context, mtu: Int) {
        prefs(context).edit().putInt("mtu", mtu).apply()
    }

    fun getAutoReconnect(context: Context): Boolean = prefs(context).getBoolean("auto_reconnect", true)

    fun setAutoReconnect(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("auto_reconnect", on).apply()
    }

    // ---------- Profil SSH (téléchargé avec une clé d'activation) ----------

    fun saveSsh(context: Context, p: SshProfile) {
        putSecret(context, "ssh_key_enc", p.key)
        putSecret(context, "ssh_host_enc", p.host)
        putSecret(context, "ssh_user_enc", p.username)
        putSecret(context, "ssh_pass_enc", p.password)
        putSecret(context, "ssh_payload_enc", if (p.payload.isEmpty()) null else p.payload)
        putSecret(context, "ssh_link_enc", p.link.ifEmpty { null })
        putSecret(context, "ssh_proxy_enc", p.proxy.ifEmpty { null })
        prefs(context).edit()
            .putInt("ssh_port", p.port)
            .putString("ssh_label", p.label)
            .putString("ssh_plan", p.plan)
            .putLong("ssh_quota", p.quotaBytes)
            .putLong("ssh_used", p.usedBytes)
            .putLong("ssh_exp", p.expiresAtMs)
            .putLong("ssh_updated", p.updatedAt)
            .apply()
    }

    fun loadSsh(context: Context): SshProfile? {
        val key = getSecret(context, "ssh_key_enc") ?: return null
        val host = getSecret(context, "ssh_host_enc") ?: return null
        val user = getSecret(context, "ssh_user_enc") ?: return null
        val pass = getSecret(context, "ssh_pass_enc") ?: return null
        val p = prefs(context)
        return SshProfile(
            key = key,
            label = p.getString("ssh_label", "") ?: "",
            plan = p.getString("ssh_plan", "") ?: "",
            host = host,
            port = p.getInt("ssh_port", 22),
            username = user,
            password = pass,
            payload = getSecret(context, "ssh_payload_enc") ?: "",
            quotaBytes = p.getLong("ssh_quota", 0L),
            usedBytes = p.getLong("ssh_used", 0L),
            expiresAtMs = p.getLong("ssh_exp", 0L),
            updatedAt = p.getLong("ssh_updated", 0L),
            link = getSecret(context, "ssh_link_enc") ?: "",
            proxy = getSecret(context, "ssh_proxy_enc") ?: ""
        )
    }

    fun clearSsh(context: Context) {
        val e = prefs(context).edit()
        for (name in arrayOf(
            "ssh_key_enc", "ssh_host_enc", "ssh_user_enc", "ssh_pass_enc", "ssh_payload_enc",
            "ssh_link_enc", "ssh_proxy_enc", "ssh_port", "ssh_label", "ssh_plan", "ssh_quota", "ssh_used", "ssh_exp", "ssh_updated",
            "ssh_pending_up", "ssh_pending_down"
        )) {
            e.remove(name)
        }
        e.apply()
    }

    fun saveSshUsed(context: Context, usedBytes: Long, quotaBytes: Long) {
        prefs(context).edit().putLong("ssh_used", usedBytes).putLong("ssh_quota", quotaBytes).apply()
    }

    fun getSshUsed(context: Context): Long = prefs(context).getLong("ssh_used", 0L)

    @Synchronized
    fun getSshPendingUp(context: Context): Long = prefs(context).getLong("ssh_pending_up", 0L)

    @Synchronized
    fun getSshPendingDown(context: Context): Long = prefs(context).getLong("ssh_pending_down", 0L)

    @Synchronized
    fun addSshPending(context: Context, up: Long, down: Long) {
        if (up <= 0L && down <= 0L) return
        prefs(context).edit()
            .putLong("ssh_pending_up", getSshPendingUp(context) + Math.max(0L, up))
            .putLong("ssh_pending_down", getSshPendingDown(context) + Math.max(0L, down))
            .apply()
    }

    @Synchronized
    fun subtractSshPending(context: Context, up: Long, down: Long) {
        prefs(context).edit()
            .putLong("ssh_pending_up", Math.max(0L, getSshPendingUp(context) - up))
            .putLong("ssh_pending_down", Math.max(0L, getSshPendingDown(context) - down))
            .apply()
    }

    /** Efface toutes les données locales (profils, token, host, SSH). Garde l'appareil et les réglages. */
    fun resetData(context: Context) {
        clearOrange(context)
        clearSsh(context)
        setHistoryJson(context, "[]")
        saveMtnVless(context, null)
        setActiveProfile(context, PROFILE_ORANGE)
    }

    // ---------- Configuration MTN (lien vless personnel) ----------

    fun saveMtnVless(context: Context, vless: String?) = putSecret(context, "mtn_vless_enc", vless)

    fun getMtnVless(context: Context): String? = getSecret(context, "mtn_vless_enc")

    // ---------- Configuration personnalisée (import presse-papiers / manuelle) ----------

    /** Sauvegarde une config brute (vless://, vmess://, trojan://, ss:// ou JSON). */
    fun saveCustomConfig(context: Context, config: String?, protocol: String = "vless") {
        putSecret(context, "custom_config_enc", config)
        prefs(context).edit().putString("custom_protocol", protocol).apply()
    }

    fun getCustomConfig(context: Context): String? = getSecret(context, "custom_config_enc")

    fun getCustomProtocol(context: Context): String =
        prefs(context).getString("custom_protocol", "vless") ?: "vless"

    fun clearCustomConfig(context: Context) {
        putSecret(context, "custom_config_enc", null)
        prefs(context).edit().remove("custom_protocol").apply()
    }

    // ---------- Compte (dernière réponse du serveur) ----------

    fun saveAccount(context: Context, account: UserAccount) {
        prefs(context).edit()
            .putString("matricule", account.matricule)
            .putString("name", account.name)
            .putString("plan_code", account.planCode)
            .putString("plan", account.plan)
            .putString("expiration", account.expiration)
            .putLong("quota", account.quotaBytes)
            .putLong("used", account.usedBytes)
            .apply()
    }

    fun loadAccount(context: Context): UserAccount? {
        val p = prefs(context)
        val matricule = p.getString("matricule", null) ?: return null

        return UserAccount(
            matricule = matricule,
            name = p.getString("name", "") ?: "",
            planCode = p.getString("plan_code", "") ?: "",
            plan = p.getString("plan", "") ?: "",
            expiration = p.getString("expiration", "") ?: "",
            quotaBytes = p.getLong("quota", 0L),
            usedBytes = p.getLong("used", 0L)
        )
    }

    /** Met à jour uniquement la consommation (réponse de report_usage). */
    fun saveUsed(context: Context, usedBytes: Long, quotaBytes: Long) {
        prefs(context).edit()
            .putLong("used", usedBytes)
            .putLong("quota", quotaBytes)
            .apply()
    }

    /** Efface le profil Orange (token, compte, host, consommation en attente). Garde l'appareil, le profil SSH et les réglages. */
    fun clearOrange(context: Context) {
        val p = prefs(context)
        val keep = HashMap<String, Any?>()
        for ((name, value) in p.all) {
            if (name == "device_id" || name == "active_profile" || name == "mtn_vless_enc" ||
                name == "custom_config_enc" || name == "custom_protocol" ||
                name == "dns" || name == "mux" || name == "theme" || name == "accent" ||
                name == "mtu" || name == "auto_reconnect" || name.startsWith("ssh_")
            ) {
                keep[name] = value
            }
        }
        val e = p.edit()
        e.clear()
        for ((name, value) in keep) {
            when (value) {
                is String -> e.putString(name, value)
                is Boolean -> e.putBoolean(name, value)
                is Int -> e.putInt(name, value)
                is Long -> e.putLong(name, value)
                is Float -> e.putFloat(name, value)
            }
        }
        e.apply()
    }

    // ---------- Host (serveur) ----------

    fun saveHost(context: Context, host: String) {
        prefs(context).edit().putString("host", host).apply()
    }

    fun getHost(context: Context): String? = prefs(context).getString("host", null)

    /** Moment (horloge du serveur, en ms) où le host courant a été enregistré côté bot. */
    fun getHostSetAt(context: Context): Long = prefs(context).getLong("host_set_at", 0L)

    fun saveHostTiming(context: Context, setAt: Long) {
        prefs(context).edit().putLong("host_set_at", setAt).apply()
    }

    /** Écart entre l'horloge du serveur et celle du téléphone (serveur - téléphone). */
    fun getClockOffset(context: Context): Long = prefs(context).getLong("clock_offset", 0L)

    fun saveClockOffset(context: Context, offset: Long) {
        prefs(context).edit().putLong("clock_offset", offset).apply()
    }

    fun getLastHostCheck(context: Context): Long = prefs(context).getLong("host_last_check", 0L)

    fun saveLastHostCheck(context: Context, at: Long) {
        prefs(context).edit().putLong("host_last_check", at).apply()
    }

    // ---------- Consommation pas encore confirmée par le serveur ----------

    @Synchronized
    fun getPendingUp(context: Context): Long = prefs(context).getLong("pending_up", 0L)

    @Synchronized
    fun getPendingDown(context: Context): Long = prefs(context).getLong("pending_down", 0L)

    @Synchronized
    fun addPending(context: Context, up: Long, down: Long) {
        if (up <= 0L && down <= 0L) return
        prefs(context).edit()
            .putLong("pending_up", getPendingUp(context) + Math.max(0L, up))
            .putLong("pending_down", getPendingDown(context) + Math.max(0L, down))
            .apply()
    }

    @Synchronized
    fun subtractPending(context: Context, up: Long, down: Long) {
        prefs(context).edit()
            .putLong("pending_up", Math.max(0L, getPendingUp(context) - up))
            .putLong("pending_down", Math.max(0L, getPendingDown(context) - down))
            .apply()
    }
}
