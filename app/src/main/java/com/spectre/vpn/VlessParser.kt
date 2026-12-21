package com.spectre.vpn

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.util.Locale

class VlessProfile(
    val name: String,
    /** Sortie Xray prête à être insérée dans la configuration (tag "proxy"). */
    val outbound: JSONObject,
    /** Résumé sans information sensible, par exemple "WS • TLS". */
    val summary: String
)

class VlessResult(val profile: VlessProfile?, val error: String?)

/** Lecture d'un lien vless:// et conversion en sortie Xray. */
object VlessParser {

    private val UUID_REGEX =
        Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    private val HOST_REGEX = Regex("^[A-Za-z0-9._\\-:]{1,253}$")

    private fun fail(message: String) = VlessResult(null, message)

    private fun decode(value: String): String {
        return try {
            URLDecoder.decode(value, "UTF-8")
        } catch (e: Exception) {
            value
        }
    }

    fun parse(input: String): VlessResult {
        val text = input.trim()

        if (!text.toLowerCase(Locale.ROOT).startsWith("vless://")) {
            return fail("Le lien doit commencer par vless://")
        }

        var rest = text.substring(8)

        var name = "MTN"
        val hash = rest.indexOf('#')
        if (hash >= 0) {
            val n = decode(rest.substring(hash + 1)).trim()
            if (n.isNotEmpty()) name = n.take(40)
            rest = rest.substring(0, hash)
        }

        var query = ""
        val q = rest.indexOf('?')
        if (q >= 0) {
            query = rest.substring(q + 1)
            rest = rest.substring(0, q)
        }

        val at = rest.lastIndexOf('@')
        if (at <= 0) return fail("Identifiant manquant dans le lien")

        val id = decode(rest.substring(0, at))
        if (!UUID_REGEX.matches(id)) return fail("Identifiant (UUID) invalide")

        val hostPort = rest.substring(at + 1).trimEnd('/')
        val host: String
        val portText: String

        if (hostPort.startsWith("[")) {
            val end = hostPort.indexOf(']')
            if (end < 0) return fail("Adresse invalide")
            host = hostPort.substring(1, end)
            portText = hostPort.substring(end + 1).removePrefix(":")
        } else {
            val colon = hostPort.lastIndexOf(':')
            if (colon < 0) return fail("Port manquant dans le lien")
            host = hostPort.substring(0, colon)
            portText = hostPort.substring(colon + 1)
        }

        if (host.isEmpty() || !HOST_REGEX.matches(host)) return fail("Adresse du serveur invalide")

        val port = portText.toIntOrNull()
        if (port == null || port < 1 || port > 65535) return fail("Port invalide")

        val params = HashMap<String, String>()
        if (query.isNotEmpty()) {
            for (pair in query.split("&")) {
                val eq = pair.indexOf('=')
                if (eq > 0) {
                    params[pair.substring(0, eq)] = decode(pair.substring(eq + 1))
                }
            }
        }

        var network = (params["type"] ?: "tcp").toLowerCase(Locale.ROOT)
        if (network == "splithttp") network = "xhttp"
        val security = (params["security"] ?: "none").toLowerCase(Locale.ROOT)
        val encryption = params["encryption"] ?: "none"
        val flow = params["flow"] ?: ""
        val sni = params["sni"] ?: ""
        val fp = params["fp"] ?: ""
        val alpn = params["alpn"] ?: ""
        val hostHeader = params["host"] ?: ""
        val path = params["path"] ?: "/"

        val stream = JSONObject()
        stream.put("network", network)

        when (network) {
            "tcp" -> {
                if ((params["headerType"] ?: "none") == "http") {
                    val request = JSONObject()
                    request.put("path", JSONArray().put(path))
                    if (hostHeader.isNotEmpty()) {
                        request.put("headers", JSONObject().put("Host", JSONArray().put(hostHeader)))
                    }
                    val header = JSONObject().put("type", "http").put("request", request)
                    stream.put("tcpSettings", JSONObject().put("header", header))
                }
            }
            "ws" -> {
                val ws = JSONObject().put("path", path)
                if (hostHeader.isNotEmpty()) {
                    ws.put("headers", JSONObject().put("Host", hostHeader))
                }
                stream.put("wsSettings", ws)
            }
            "grpc" -> {
                val grpc = JSONObject().put("serviceName", params["serviceName"] ?: "")
                grpc.put("multiMode", (params["mode"] ?: "") == "multi")
                stream.put("grpcSettings", grpc)
            }
            "httpupgrade" -> {
                val hu = JSONObject().put("path", path)
                if (hostHeader.isNotEmpty()) hu.put("host", hostHeader)
                stream.put("httpupgradeSettings", hu)
            }
            "xhttp" -> {
                val xh = JSONObject().put("path", path)
                if (hostHeader.isNotEmpty()) xh.put("host", hostHeader)
                val mode = params["mode"] ?: ""
                if (mode.isNotEmpty()) xh.put("mode", mode)
                stream.put("xhttpSettings", xh)
            }
            else -> return fail("Transport non pris en charge : $network")
        }

        when (security) {
            "none" -> stream.put("security", "none")
            "tls" -> {
                stream.put("security", "tls")
                val tls = JSONObject().put("allowInsecure", false)
                if (sni.isNotEmpty()) tls.put("serverName", sni)
                if (fp.isNotEmpty()) tls.put("fingerprint", fp)
                if (alpn.isNotEmpty()) {
                    val list = JSONArray()
                    for (a in alpn.split(",")) {
                        if (a.trim().isNotEmpty()) list.put(a.trim())
                    }
                    tls.put("alpn", list)
                }
                stream.put("tlsSettings", tls)
            }
            "reality" -> {
                val pbk = params["pbk"] ?: ""
                if (pbk.isEmpty()) return fail("Clé publique Reality manquante")
                stream.put("security", "reality")
                val reality = JSONObject()
                reality.put("serverName", sni)
                reality.put("fingerprint", if (fp.isEmpty()) "chrome" else fp)
                reality.put("publicKey", pbk)
                reality.put("shortId", params["sid"] ?: "")
                reality.put("spiderX", params["spx"] ?: "")
                stream.put("realitySettings", reality)
            }
            else -> return fail("Sécurité non prise en charge : $security")
        }

        val user = JSONObject()
        user.put("id", id)
        user.put("encryption", encryption)
        user.put("level", 8)
        if (flow.isNotEmpty()) user.put("flow", flow)

        val server = JSONObject()
        server.put("address", host)
        server.put("port", port)
        server.put("users", JSONArray().put(user))

        val outbound = JSONObject()
        outbound.put("tag", "proxy")
        outbound.put("protocol", "vless")
        outbound.put("settings", JSONObject().put("vnext", JSONArray().put(server)))
        outbound.put("streamSettings", stream)
        outbound.put("mux", JSONObject().put("enabled", false).put("concurrency", -1))

        val summary = network.toUpperCase(Locale.ROOT) + " • " + security.toUpperCase(Locale.ROOT)
        return VlessResult(VlessProfile(name, outbound, summary), null)
    }
}
