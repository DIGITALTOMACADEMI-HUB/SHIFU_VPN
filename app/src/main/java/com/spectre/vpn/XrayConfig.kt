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

    /**
     * Configuration avancée style injection (VLESS + WS + TLS via proxy HTTP upstream).
     * Correspond au modèle fourni : DNS locaux, inbounds TUN/SOCKS/HTTP,
     * outbound VLESS avec proxySettings vers un HTTP upstream avec en-têtes custom.
     */
    fun advancedInjection(
        vlessAddress: String,
        vlessPort: Int,
        vlessId: String,
        serverName: String,
        wsPath: String,
        upstreamAddress: String,
        upstreamPort: Int,
        extraHeaders: Map<String, String> = emptyMap(),
        dnsServers: List<String> = listOf("tcp+local://129.0.183.251", "tcp+local://129.0.68.59"),
        o: VpnOptions = VpnOptions()
    ): String {
        val root = JSONObject()

        // DNS
        val dns = JSONObject()
        val dnsArr = JSONArray()
        dnsServers.forEach { dnsArr.put(it) }
        dns.put("servers", dnsArr)
        dns.put("queryStrategy", "UseIPv4")
        dns.put("serveStale", true)
        dns.put("tag", "dns-in")
        root.put("dns", dns)

        // Inbounds (le TUN est géré par le service Android, on garde socks + http pour compat)
        val inbounds = JSONArray()

        val httpIn = JSONObject()
        httpIn.put("tag", "http-in")
        httpIn.put("listen", "0.0.0.0")
        httpIn.put("port", 10809)
        httpIn.put("protocol", "http")
        httpIn.put("settings", JSONObject())
        httpIn.put("sniffing", JSONObject().put("enabled", false))
        inbounds.put(httpIn)

        val socksIn = JSONObject()
        socksIn.put("tag", "socks-inbound")
        socksIn.put("listen", "127.0.0.1")
        socksIn.put("port", 10808)
        socksIn.put("protocol", "socks")
        socksIn.put("settings", JSONObject().put("auth", "noauth").put("udp", true))
        inbounds.put(socksIn)

        root.put("inbounds", inbounds)

        // Outbound VLESS
        val user = JSONObject()
        user.put("encryption", "none")
        user.put("flow", "")
        user.put("id", vlessId)
        user.put("level", 8)

        val vnext = JSONObject()
        vnext.put("address", vlessAddress)
        vnext.put("port", vlessPort)
        vnext.put("users", JSONArray().put(user))

        val tls = JSONObject()
        tls.put("allowInsecure", true)
        tls.put("serverName", serverName)

        val ws = JSONObject()
        ws.put("path", wsPath)
        ws.put("headers", JSONObject().put("Host", serverName))

        val stream = JSONObject()
        stream.put("network", "ws")
        stream.put("security", "tls")
        stream.put("tlsSettings", tls)
        stream.put("wsSettings", ws)

        val vless = JSONObject()
        vless.put("tag", "VLESS")
        vless.put("protocol", "vless")
        vless.put("settings", JSONObject().put("vnext", JSONArray().put(vnext)))
        vless.put("streamSettings", stream)
        vless.put("proxySettings", JSONObject().put("tag", "http-upstream").put("transportLayer", true))

        // HTTP upstream (injection)
        val upServer = JSONObject()
        upServer.put("address", upstreamAddress)
        upServer.put("port", upstreamPort)

        val headers = JSONObject()
        headers.put("Host", "$serverName:443")
        headers.put("VLESS-Connection", "keep-alive")
        headers.put("User-Agent", "FBAV/0.0")
        extraHeaders.forEach { (k, v) -> headers.put(k, v) }

        val httpUp = JSONObject()
        httpUp.put("tag", "http-upstream")
        httpUp.put("protocol", "http")
        httpUp.put("settings", JSONObject()
            .put("servers", JSONArray().put(upServer))
            .put("headers", headers))

        // Autres outbounds
        val dnsOut = JSONObject().put("tag", "dns-out").put("protocol", "dns")
        val direct = JSONObject()
            .put("tag", "direct")
            .put("protocol", "freedom")
            .put("settings", JSONObject().put("domainStrategy", "UseIP"))
        val block = JSONObject()
            .put("tag", "block")
            .put("protocol", "blackhole")
            .put("settings", JSONObject().put("response", JSONObject().put("type", "http")))

        val outs = JSONArray()
        outs.put(vless).put(httpUp).put(dnsOut).put(direct).put(block)
        root.put("outbounds", outs)

        // Routing
        val routing = JSONObject()
        routing.put("domainStrategy", "AsIs")
        val rules = JSONArray()

        // Bloquer multicast
        rules.put(JSONObject()
            .put("type", "field")
            .put("outboundTag", "block")
            .put("ip", JSONArray().put("224.0.0.0/4").put("ff00::/8")))

        // DNS
        rules.put(JSONObject()
            .put("type", "field")
            .put("inboundTag", JSONArray().put("tun").put("http-in"))
            .put("port", 53)
            .put("network", "tcp,udp")
            .put("outboundTag", "dns-out"))

        // Adresses privées en direct
        val privateIps = JSONArray()
        listOf(
            "0.0.0.0/8", "10.0.0.0/8", "100.64.0.0/10", "127.0.0.0/8",
            "169.254.0.0/16", "172.16.0.0/12", "192.0.0.0/24", "192.0.2.0/24",
            "192.168.0.0/16", "198.18.0.0/15", "198.51.100.0/24", "203.0.113.0/24",
            "224.0.0.0/4", "240.0.0.0/4", "::1/128", "fc00::/7", "fe80::/10"
        ).forEach { privateIps.put(it) }
        rules.put(JSONObject()
            .put("type", "field")
            .put("outboundTag", "direct")
            .put("ip", privateIps))

        // Tout le reste via VLESS
        rules.put(JSONObject()
            .put("type", "field")
            .put("inboundTag", JSONArray().put("tun").put("http-in").put("dns-in"))
            .put("network", "tcp,udp")
            .put("outboundTag", "VLESS"))

        routing.put("rules", rules)
        root.put("routing", routing)

        return root.toString()
    }

}
