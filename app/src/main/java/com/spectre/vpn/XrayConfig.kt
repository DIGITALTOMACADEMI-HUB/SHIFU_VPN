package com.spectre.vpn

import org.json.JSONArray
import org.json.JSONObject

/** Réglages choisis par l'utilisateur (page Paramètres). */
data class VpnOptions(val dns: String = "1.1.1.1", val mux: Boolean = false)

/** Construction de la configuration Xray. Aucun journal du moteur n'est écrit sur l'appareil. */
object XrayConfig {

    /** Profil Orange : tunnel Spectre, host dynamique reçu du serveur. */
    fun orange(host: String, o: VpnOptions = VpnOptions()): String =
        build(orangeOutbound(host, o), o)

    /** Profil personnalisé (MTN) : sortie venant d'un lien vless:// de l'utilisateur. */
    fun custom(outbound: JSONObject, o: VpnOptions = VpnOptions()): String {
        outbound.optJSONObject("mux")?.put("enabled", o.mux)
        return build(outbound, o)
    }

    /**
     * Profil MTN : même fonctionnement que Orange (host reçu du serveur, compte, quota),
     * avec l'adresse de sortie MTN et le passage par le proxy d'injection (CONNECT + en-têtes).
     */
    fun mtn(host: String, o: VpnOptions = VpnOptions()): String {
        val outbound = tunnelOutbound(host, Secrets.MTN_EDGE, Secrets.MTN_SNI, o.mux)
        outbound.getJSONObject("streamSettings")
            .put("sockopt", JSONObject().put("dialerProxy", "mtn-inject"))
        return build(outbound, o, mtnInject())
    }

    /** Profil SSH : la sortie est le SOCKS local ouvert par la session SSH (voir SshTunnel). */
    fun ssh(socksPort: Int, o: VpnOptions = VpnOptions()): String {
        val server = JSONObject()
        server.put("address", "127.0.0.1")
        server.put("port", socksPort)

        val outbound = JSONObject()
        outbound.put("tag", "proxy")
        outbound.put("protocol", "socks")
        outbound.put("settings", JSONObject().put("servers", JSONArray().put(server)))
        return build(outbound, o, null, true)
    }

    private fun mtnInject(): JSONObject {
        val hostPort = Secrets.MTN_PROXY
        val server = JSONObject()
        server.put("address", hostPort.substringBefore(':'))
        server.put("port", hostPort.substringAfter(':').toInt())

        val headers = JSONObject()
        headers.put("x-connected-to", Secrets.MTN_CONNECTED_TO)
        headers.put("proxy-connection", "keep-alive")
        headers.put("connection", "keep-alive")
        headers.put("user-agent", "FBAV/0.0")
        headers.put("x-iorg-bsid", Secrets.MTN_BSID)

        val settings = JSONObject()
        settings.put("servers", JSONArray().put(server))
        settings.put("headers", headers)

        val outbound = JSONObject()
        outbound.put("tag", "mtn-inject")
        outbound.put("protocol", "http")
        outbound.put("settings", settings)
        return outbound
    }

    private fun orangeOutbound(host: String, o: VpnOptions): JSONObject =
        tunnelOutbound(host, Secrets.EDGE_IP, Secrets.SNI, o.mux)

    private fun tunnelOutbound(host: String, edge: String, sni: String, muxOn: Boolean): JSONObject {
        val user = JSONObject()
        user.put("id", Secrets.VLESS_ID)
        user.put("level", 8)
        user.put("encryption", "none")

        val server = JSONObject()
        server.put("address", edge)
        server.put("port", 443)
        server.put("users", JSONArray().put(user))

        val ws = JSONObject()
        ws.put("path", Secrets.WS_PATH)
        ws.put("headers", JSONObject().put("Host", host))

        val tls = JSONObject()
        tls.put("allowInsecure", false)
        tls.put("serverName", sni)
        tls.put("show", false)

        val stream = JSONObject()
        stream.put("network", "ws")
        stream.put("security", "tls")
        stream.put("wsSettings", ws)
        stream.put("tlsSettings", tls)

        val mux = JSONObject()
        mux.put("enabled", muxOn)
        mux.put("concurrency", if (muxOn) 8 else -1)
        mux.put("xudpConcurrency", 8)
        mux.put("xudpProxyUDP443", "")

        val outbound = JSONObject()
        outbound.put("tag", "proxy")
        outbound.put("protocol", "vless")
        outbound.put("settings", JSONObject().put("vnext", JSONArray().put(server)))
        outbound.put("streamSettings", stream)
        outbound.put("mux", mux)
        return outbound
    }

    private fun build(
        proxy: JSONObject,
        o: VpnOptions,
        extra: JSONObject? = null,
        ssh: Boolean = false
    ): String {
        val root = JSONObject()

        // Pas de journaux : ni fichier, ni message, rien de sensible ne sort du moteur.
        root.put("log", JSONObject().put("loglevel", "none"))

        // Compteurs de trafic par sortie (lus par UsageMeter).
        root.put("stats", JSONObject())
        root.put(
            "policy",
            JSONObject().put(
                "system",
                JSONObject()
                    .put("statsOutboundUplink", true)
                    .put("statsOutboundDownlink", true)
            )
        )

        // Entrées : DNS local (loopback uniquement) + tunnel Android. Plus de proxy SOCKS ouvert.
        val dnsIn = JSONObject()
        dnsIn.put("tag", "dns-in")
        dnsIn.put("port", 10853)
        dnsIn.put("protocol", "dokodemo-door")
        dnsIn.put("listen", "127.0.0.1")
        dnsIn.put(
            "settings",
            JSONObject()
                .put("address", o.dns)
                .put("port", 53)
                .put("network", "tcp,udp")
        )

        val tunIn = JSONObject()
        tunIn.put("tag", "tun-in")
        tunIn.put("protocol", "tun")
        tunIn.put("settings", JSONObject().put("name", "xray0").put("userLevel", 8))
        tunIn.put(
            "sniffing",
            JSONObject()
                .put("enabled", true)
                .put("destOverride", JSONArray().put("http").put("tls"))
                .put("routeOnly", false)
        )

        root.put("inbounds", JSONArray().put(dnsIn).put(tunIn))

        // Sorties
        val direct = JSONObject()
        direct.put("tag", "direct")
        direct.put("protocol", "freedom")
        direct.put("settings", JSONObject().put("domainStrategy", "UseIP"))

        val block = JSONObject()
        block.put("tag", "block")
        block.put("protocol", "blackhole")
        block.put("settings", JSONObject().put("response", JSONObject().put("type", "http")))

        val dnsOut = JSONObject()
        dnsOut.put("tag", "dns-out")
        dnsOut.put("protocol", "dns")

        val outs = JSONArray().put(proxy)
        if (extra != null) outs.put(extra)
        outs.put(direct).put(block).put(dnsOut)
        root.put("outbounds", outs)

        // DNS
        val dns = JSONObject()
        // Tunnel SSH : pas d'UDP, le DNS passe en TCP
        dns.put("servers", JSONArray().put(if (ssh) "tcp://" + o.dns else o.dns))
        dns.put("hosts", JSONObject().put("domain:googleapis.cn", "googleapis.com"))
        root.put("dns", dns)

        // Routage : tout part dans "proxy" (première sortie) sauf les règles ci-dessous
        val ruleDns = JSONObject()
        ruleDns.put("type", "field")
        ruleDns.put("outboundTag", "dns-out")
        ruleDns.put("inboundTag", JSONArray().put("dns-in"))

        val ruleDnsProxy = JSONObject()
        ruleDnsProxy.put("type", "field")
        ruleDnsProxy.put("ip", JSONArray().put(o.dns))
        ruleDnsProxy.put("outboundTag", "proxy")
        ruleDnsProxy.put("port", "53")

        val ruleDnsDirect = JSONObject()
        ruleDnsDirect.put("type", "field")
        ruleDnsDirect.put("ip", JSONArray().put("223.5.5.5"))
        ruleDnsDirect.put("outboundTag", "direct")
        ruleDnsDirect.put("port", "53")

        val routing = JSONObject()
        routing.put("domainStrategy", "IPIfNonMatch")
        val rules = JSONArray().put(ruleDns)
        if (ssh) {
            // Requêtes DNS en UDP : résolues par le moteur (en TCP) ; autre UDP : bloqué (le SSH ne le transporte pas)
            val ruleUdpDns = JSONObject()
            ruleUdpDns.put("type", "field")
            ruleUdpDns.put("network", "udp")
            ruleUdpDns.put("port", "53")
            ruleUdpDns.put("outboundTag", "dns-out")
            ruleDnsProxy.put("network", "tcp")

            val ruleUdpBlock = JSONObject()
            ruleUdpBlock.put("type", "field")
            ruleUdpBlock.put("network", "udp")
            ruleUdpBlock.put("outboundTag", "block")

            rules.put(ruleUdpDns).put(ruleDnsProxy).put(ruleUdpBlock)
        } else {
            rules.put(ruleDnsProxy).put(ruleDnsDirect)
        }
        routing.put("rules", rules)
        root.put("routing", routing)

        return root.toString()
    }
}
