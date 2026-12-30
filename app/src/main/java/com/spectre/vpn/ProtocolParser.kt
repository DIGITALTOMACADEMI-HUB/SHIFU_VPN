package com.spectre.vpn

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.util.Locale

/**
 * Parseur multi-protocoles : vless://, vmess://, trojan://
 * Produit un outbound Xray prêt à l'emploi.
 */
object ProtocolParser {

    data class Result(val outbound: JSONObject?, val summary: String?, val error: String?)

    private fun decode(v: String): String = try {
        URLDecoder.decode(v, "UTF-8")
    } catch (e: Exception) { v }

    fun parse(input: String): Result {
        val text = input.trim()
        return when {
            text.startsWith("vless://", ignoreCase = true) -> parseVless(text)
            text.startsWith("trojan://", ignoreCase = true) -> parseTrojan(text)
            text.startsWith("ss://", ignoreCase = true) -> parseSs(text)
            text.startsWith("vmess://", ignoreCase = true) -> parseVmess(text)
            text.startsWith("{") && text.contains("outbounds") -> Result(null, "JSON Xray complet", null)
            else -> Result(null, null, "Format non reconnu (vless://, vmess://, trojan:// ou JSON Xray)")
        }
    }

    private fun parseSs(text: String): Result = try {
        val body = text.substring(5).substringBefore('#').substringBefore('?').trimEnd('/')
        fun b64(v: String) = String(android.util.Base64.decode(v.replace('-', '+').replace('_', '/'), android.util.Base64.DEFAULT), Charsets.UTF_8)
        val full = if (body.contains('@')) body else b64(body)
        var user = decode(full.substringBeforeLast('@'))
        if (!user.contains(':')) user = b64(user)
        val hp = full.substringAfterLast('@')
        val server = JSONObject().put("address", hp.substringBeforeLast(':').trim('[', ']'))
            .put("port", hp.substringAfterLast(':').toInt())
            .put("method", user.substringBefore(':')).put("password", user.substringAfter(':'))
        val outbound = JSONObject().put("tag", "proxy").put("protocol", "shadowsocks")
            .put("settings", JSONObject().put("servers", JSONArray().put(server)))
        Result(outbound, "Shadowsocks", null)
    } catch (e: Exception) {
        Result(null, null, "Lien Shadowsocks invalide")
    }

    private fun parseVless(text: String): Result {
        // Réutilise le parser existant
        val r = VlessParser.parse(text)
        return if (r.profile != null) Result(r.profile.outbound, r.profile.summary, null)
        else Result(null, null, r.error)
    }

    private fun parseTrojan(text: String): Result {
        var rest = text.substring(9)
        var name = "Trojan"
        val hash = rest.indexOf('#')
        if (hash >= 0) {
            val rawName = decode(rest.substring(hash + 1)).trim().take(40); name = if (rawName.isEmpty()) "Trojan" else rawName
            rest = rest.substring(0, hash)
        }
        var query = ""
        val q = rest.indexOf('?')
        if (q >= 0) {
            query = rest.substring(q + 1)
            rest = rest.substring(0, q)
        }
        val at = rest.lastIndexOf('@')
        if (at <= 0) return Result(null, null, "Lien Trojan invalide (mot de passe manquant)")

        val password = decode(rest.substring(0, at))
        val hostPort = rest.substring(at + 1).trimEnd('/')
        val colon = hostPort.lastIndexOf(':')
        if (colon < 0) return Result(null, null, "Port manquant")
        val host = hostPort.substring(0, colon)
        val port = hostPort.substring(colon + 1).toIntOrNull() ?: return Result(null, null, "Port invalide")

        val params = mutableMapOf<String, String>()
        query.split("&").forEach { p ->
            val kv = p.split("=", limit = 2)
            if (kv.size == 2) params[kv[0]] = decode(kv[1])
        }
        val network = params["type"] ?: "tcp"
        val security = params["security"] ?: "tls"
        val sni = params["sni"] ?: host
        val path = params["path"] ?: "/"
        val hostHeader = params["host"] ?: sni

        val stream = JSONObject()
        stream.put("network", network)
        when (security) {
            "tls" -> {
                stream.put("security", "tls")
                val tls = JSONObject().put("allowInsecure", true).put("serverName", sni)
                if (params["fp"]?.isNotEmpty() == true) tls.put("fingerprint", params["fp"])
                stream.put("tlsSettings", tls)
            }
            "reality" -> {
                stream.put("security", "reality")
                val reality = JSONObject()
                reality.put("serverName", sni)
                reality.put("fingerprint", params["fp"] ?: "chrome")
                reality.put("publicKey", params["pbk"] ?: "")
                reality.put("shortId", params["sid"] ?: "")
                stream.put("realitySettings", reality)
            }
            "none" -> stream.put("security", "none")
            else -> stream.put("security", security)
        }
        when (network) {
            "ws" -> {
                val ws = JSONObject().put("path", path).put("headers", JSONObject().put("Host", hostHeader))
                stream.put("wsSettings", ws)
            }
            "grpc" -> {
                stream.put("grpcSettings", JSONObject().put("serviceName", params["serviceName"] ?: ""))
            }
            "http", "h2" -> {
                val h2 = JSONObject()
                h2.put("path", path)
                h2.put("host", JSONArray().put(hostHeader))
                stream.put("httpSettings", h2)
            }
        }

        val server = JSONObject()
        server.put("address", host)
        server.put("port", port)
        server.put("password", password)

        val outbound = JSONObject()
        outbound.put("tag", "proxy")
        outbound.put("protocol", "trojan")
        outbound.put("settings", JSONObject().put("servers", JSONArray().put(server)))
        outbound.put("streamSettings", stream)

        val summary = "Trojan • ${network.toUpperCase()} • ${security.toUpperCase()}"
        return Result(outbound, summary, null)
    }

    private fun parseVmess(text: String): Result {
        // vmess:// est généralement base64 d'un JSON
        val b64 = text.substring(8)
        val jsonText = try {
            String(android.util.Base64.decode(b64, android.util.Base64.NO_WRAP or android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING), Charsets.UTF_8)
        } catch (e: Exception) {
            return Result(null, null, "VMess base64 invalide")
        }
        val obj = try { JSONObject(jsonText) } catch (e: Exception) {
            return Result(null, null, "VMess JSON invalide")
        }

        val host = obj.optString("add", "")
        val port = obj.optInt("port", 443)
        val id = obj.optString("id", "")
        val net = obj.optString("net", "tcp")
        val tls = obj.optString("tls", "")
        val path = obj.optString("path", "/")
        val hostHeader = obj.optString("host", host)
        val sni = obj.optString("sni", hostHeader)
        val aid = obj.optInt("aid", 0)
        val name = obj.optString("ps", "VMess")

        if (host.isEmpty() || id.isEmpty()) return Result(null, null, "VMess incomplet")

        val user = JSONObject()
        user.put("id", id)
        user.put("alterId", aid)
        user.put("security", obj.optString("scy", "auto"))
        user.put("level", 8)

        val server = JSONObject()
        server.put("address", host)
        server.put("port", port)
        server.put("users", JSONArray().put(user))

        val stream = JSONObject()
        stream.put("network", net)
        if (tls == "tls") {
            stream.put("security", "tls")
            stream.put("tlsSettings", JSONObject().put("allowInsecure", true).put("serverName", sni))
        } else {
            stream.put("security", "none")
        }
        if (net == "ws") {
            stream.put("wsSettings", JSONObject().put("path", path).put("headers", JSONObject().put("Host", hostHeader)))
        }

        val outbound = JSONObject()
        outbound.put("tag", "proxy")
        outbound.put("protocol", "vmess")
        outbound.put("settings", JSONObject().put("vnext", JSONArray().put(server)))
        outbound.put("streamSettings", stream)

        val summary = "VMess • ${net.toUpperCase()} • ${if (tls == "tls") "TLS" else "NONE"}"
        return Result(outbound, summary, null)
    }
}
