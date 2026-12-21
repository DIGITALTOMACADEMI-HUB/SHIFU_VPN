package com.spectre.vpn

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Une session VPN terminée (page Historique). */
class SessionEntry(
    val startedAt: Long,
    val durationSec: Long,
    val downBytes: Long,
    val upBytes: Long,
    /** "manual" ou le code d'erreur qui a coupé la session. */
    val endReason: String
)

/** Les 60 dernières sessions, gardées uniquement sur l'appareil. */
object SessionHistory {

    private const val MAX = 60

    @Synchronized
    fun add(context: Context, e: SessionEntry) {
        try {
            val list = load(context).toMutableList()
            list.add(0, e)
            while (list.size > MAX) list.removeAt(list.size - 1)
            val arr = JSONArray()
            for (s in list) {
                val o = JSONObject()
                o.put("t", s.startedAt)
                o.put("d", s.durationSec)
                o.put("rx", s.downBytes)
                o.put("tx", s.upBytes)
                o.put("r", s.endReason)
                arr.put(o)
            }
            AccountManager.setHistoryJson(context, arr.toString())
        } catch (ex: Exception) {
            // l'historique n'est jamais critique
        }
    }

    @Synchronized
    fun load(context: Context): List<SessionEntry> {
        val out = ArrayList<SessionEntry>()
        try {
            val arr = JSONArray(AccountManager.getHistoryJson(context))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    SessionEntry(
                        o.optLong("t"), o.optLong("d"), o.optLong("rx"), o.optLong("tx"),
                        o.optString("r", "manual")
                    )
                )
            }
        } catch (ex: Exception) {
        }
        return out
    }

    @Synchronized
    fun clear(context: Context) {
        AccountManager.setHistoryJson(context, "[]")
    }
}
