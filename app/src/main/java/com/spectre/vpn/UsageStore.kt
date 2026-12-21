package com.spectre.vpn

import android.content.Context

/** Source des limites et de la consommation suivies par UsageMeter (Orange/MTN ou SSH). */
interface UsageStore {
    fun canReport(): Boolean
    fun pendingUp(): Long
    fun pendingDown(): Long
    fun addPending(up: Long, down: Long)
    fun subtractPending(up: Long, down: Long)

    /** [expiration en ms (0 = aucune), quota en octets (0 = illimité), consommé] ou null. */
    fun limits(): LongArray?
    fun saveUsed(used: Long, quota: Long)
    fun nowMs(): Long
    fun report(sessionId: String, seq: Long, up: Long, down: Long): UsageResult
}

class OrangeUsageStore(private val app: Context) : UsageStore {

    private val token: String? = AccountManager.getToken(app)

    override fun canReport(): Boolean = token != null
    override fun pendingUp(): Long = AccountManager.getPendingUp(app)
    override fun pendingDown(): Long = AccountManager.getPendingDown(app)
    override fun addPending(up: Long, down: Long) = AccountManager.addPending(app, up, down)
    override fun subtractPending(up: Long, down: Long) = AccountManager.subtractPending(app, up, down)

    override fun limits(): LongArray? {
        val acc = AccountManager.loadAccount(app) ?: return null
        return longArrayOf(acc.expirationMillis(), acc.quotaBytes, acc.usedBytes)
    }

    override fun saveUsed(used: Long, quota: Long) = AccountManager.saveUsed(app, used, quota)
    override fun nowMs(): Long = HostManager.serverNow(app)

    override fun report(sessionId: String, seq: Long, up: Long, down: Long): UsageResult {
        val tk = token ?: return UsageResult(null, "invalid_token")
        return SpectreApi.reportUsageSync(app, tk, sessionId, seq, up, down)
    }
}

class SshUsageStore(private val app: Context) : UsageStore {

    // Chargé une seule fois : le déchiffrement du profil ne doit pas se répéter chaque seconde.
    private val profile: SshProfile? = AccountManager.loadSsh(app)
    private var quota: Long = profile?.quotaBytes ?: 0L
    private var used: Long = profile?.usedBytes ?: 0L

    override fun canReport(): Boolean = profile != null
    override fun pendingUp(): Long = AccountManager.getSshPendingUp(app)
    override fun pendingDown(): Long = AccountManager.getSshPendingDown(app)
    override fun addPending(up: Long, down: Long) = AccountManager.addSshPending(app, up, down)
    override fun subtractPending(up: Long, down: Long) = AccountManager.subtractSshPending(app, up, down)

    override fun limits(): LongArray? {
        val p = profile ?: return null
        return longArrayOf(p.expiresAtMs, quota, used)
    }

    override fun saveUsed(used: Long, quota: Long) {
        this.used = used
        this.quota = quota
        AccountManager.saveSshUsed(app, used, quota)
    }

    override fun nowMs(): Long = HostManager.serverNow(app)

    override fun report(sessionId: String, seq: Long, up: Long, down: Long): UsageResult {
        val p = profile ?: return UsageResult(null, "profile_missing")
        return SpectreApi.sshReportUsageSync(app, p.key, sessionId, seq, up, down)
    }
}
