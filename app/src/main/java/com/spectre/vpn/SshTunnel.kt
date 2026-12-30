package com.spectre.vpn

import com.trilead.ssh2.Connection
import com.trilead.ssh2.ConnectionMonitor
import com.trilead.ssh2.DynamicPortForwarder
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

class SshError(val code: String) : Exception(code)

/**
 * Session SSH avec forward dynamique : un SOCKS local (127.0.0.1, port aléatoire) que le moteur
 * utilise comme sortie. Le payload éventuel est envoyé avant la poignée de main SSH (voir PayloadRelay).
 * L'application est exclue du tunnel VPN : cette connexion sort directement par le réseau mobile.
 */
class SshTunnel(
    private val profile: SshProfile,
    @Volatile var onLost: (String) -> Unit
) {

    /** Vrai si la session est tombée toute seule (utile pour un tunnel préparé à l'avance). */
    @Volatile
    var lost = false

    @Volatile
    private var connection: Connection? = null
    private var forwarder: DynamicPortForwarder? = null
    private var relay: PayloadRelay? = null

    @Volatile
    private var closing = false

    /** Ouvre la session et retourne le port SOCKS local. Lève SshError en cas d'échec. */
    fun open(): Int {
        closing = false
        var host = profile.host
        var port = profile.port

        if (profile.payload.isNotBlank() || profile.proxy.isNotBlank()) {
            val payload = profile.payload.ifBlank { "CONNECT [host_port] HTTP/1.1[crlf]Host: [host_port][crlf][crlf]" }
            val r = PayloadRelay(profile.host, profile.port, payload,
                profile.proxy.substringBeforeLast(':').ifEmpty { profile.host },
                profile.proxy.substringAfterLast(':').toIntOrNull() ?: profile.port)
            r.start()
            relay = r
            host = "127.0.0.1"
            port = r.port
        }

        val c = Connection(host, port)
        try {
            c.connect(null, 15000, 25000)
            if (!c.authenticateWithPassword(profile.username, profile.password)) {
                throw SshError("ssh_auth_failed")
            }
            val local = freePort()
            forwarder = c.createDynamicPortForwarder(
                InetSocketAddress(InetAddress.getByName("127.0.0.1"), local)
            )
            c.addConnectionMonitor(object : ConnectionMonitor {
                override fun connectionLost(reason: Throwable?) {
                    if (!closing) {
                        lost = true
                        onLost("ssh_lost")
                    }
                }
            })
            connection = c
            return local
        } catch (e: SshError) {
            abort(c)
            throw e
        } catch (e: Exception) {
            val refused = relay?.failure
            abort(c)
            throw SshError(refused ?: "ssh_failed")
        }
    }

    private fun freePort(): Int {
        val s = ServerSocket(0)
        val p = s.localPort
        s.close()
        return p
    }

    private fun abort(c: Connection) {
        closing = true
        try {
            forwarder?.close()
        } catch (e: Throwable) {
        }
        try {
            c.close()
        } catch (e: Throwable) {
        }
        relay?.stop()
        forwarder = null
        relay = null
        connection = null
    }

    fun close() {
        closing = true
        try {
            forwarder?.close()
        } catch (e: Throwable) {
        }
        try {
            connection?.close()
        } catch (e: Throwable) {
        }
        relay?.stop()
        forwarder = null
        connection = null
        relay = null
    }
}

/**
 * Petit relais local : la bibliothèque SSH se connecte ici ; le relais ouvre la vraie connexion,
 * envoie le payload (balises [host], [port], [crlf], [split]…), attend la réponse HTTP (1xx/2xx)
 * puis transmet les octets dans les deux sens.
 */
class PayloadRelay(
    private val remoteHost: String,
    private val remotePort: Int,
    payload: String,
    private val connectHost: String = remoteHost,
    private val connectPort: Int = remotePort
) {

    private val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
    val port: Int
        get() = server.localPort

    @Volatile
    var failure: String? = null

    @Volatile
    private var stopped = false

    private val sockets = ArrayList<Socket>()
    private val chunks: List<String> = buildChunks(payload)

    private fun buildChunks(payload: String): List<String> {
        // Séquences écrites en texte (\\r\\n) -> vrais retours à la ligne
        var t = payload.replace("\\r\\n", "\r\n").replace("\\n", "\n").replace("\\r", "\r")
        t = t.replace("\r\n", "\n").replace("\n", "\r\n")
        t = t.replace("[host_port]", remoteHost + ":" + remotePort)
            .replace("[netData]", "CONNECT " + remoteHost + ":" + remotePort + " HTTP/1.1")
            .replace("[host]", remoteHost)
            .replace("[port]", remotePort.toString())
            .replace("[protocol]", "HTTP/1.1")
            .replace("[ua]", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36")
            .replace("[crlf]", "\r\n")
            .replace("[cr]", "\r")
            .replace("[lf]", "\n")
            .replace("[instant_split]", "[split]")
            .replace("[delay_split]", "[split]")
        return t.split("[split]")
    }

    fun start() {
        val t = Thread(Runnable { serve() })
        t.isDaemon = true
        t.start()
    }

    fun stop() {
        stopped = true
        closeAll()
    }

    private fun closeAll() {
        try {
            server.close()
        } catch (e: Throwable) {
        }
        synchronized(sockets) {
            for (s in sockets) {
                try {
                    s.close()
                } catch (e: Throwable) {
                }
            }
        }
    }

    private fun serve() {
        try {
            val client = server.accept()
            val remote = Socket()
            synchronized(sockets) {
                sockets.add(client)
                sockets.add(remote)
            }
            remote.tcpNoDelay = true
            remote.connect(InetSocketAddress(connectHost, connectPort), 15000)

            val out = remote.getOutputStream()
            for (i in chunks.indices) {
                val part = chunks[i]
                if (part.isNotEmpty()) {
                    out.write(part.toByteArray(Charsets.ISO_8859_1))
                    out.flush()
                }
                if (i < chunks.size - 1) Thread.sleep(150)
            }

            val input = BufferedInputStream(remote.getInputStream())
            remote.soTimeout = 12000
            val first = readHeader(input)
            remote.soTimeout = 0
            if (first == null) {
                if (failure == null) failure = "payload_refused"
                closeAll()
                return
            }

            client.tcpNoDelay = true
            val clientOut = client.getOutputStream()
            if (first.isNotEmpty()) {
                clientOut.write(first)
                clientOut.flush()
            }

            val up = Thread(Runnable {
                copy(client.getInputStream(), remote.getOutputStream())
                closeAll()
            })
            val down = Thread(Runnable {
                copy(input, clientOut)
                closeAll()
            })
            up.isDaemon = true
            down.isDaemon = true
            up.start()
            down.start()
        } catch (e: Exception) {
            closeAll()
        }
    }

    /**
     * Lit la réponse au payload. Tolérant : plusieurs réponses HTTP à la suite sont acceptées
     * (le serveur répond souvent une fois par morceau [split]) et tout ce qui précède la bannière
     * SSH est ignoré. Retourne les octets à transmettre au client SSH (la bannière), un tableau vide
     * si une réponse 1xx/2xx a été reçue puis que le serveur attend le client, ou null si refus.
     */
    private fun readHeader(input: InputStream): ByteArray? {
        val buf = ByteArrayOutputStream()
        val status = Regex("HTTP/\\d(?:\\.\\d)? (\\d{3})")
        var accepted = false
        var lastCode = 0
        var blockStart = 0
        var last4 = 0
        while (buf.size() < 32768) {
            val b = try {
                input.read()
            } catch (e: java.net.SocketTimeoutException) {
                -2
            }
            if (b == -2) {
                // Silence du serveur : si une réponse 1xx/2xx est passée, le client SSH peut parler
                if (accepted) return ByteArray(0)
                break
            }
            if (b < 0) break
            buf.write(b)

            val size = buf.size()
            if (b == '-'.toInt() && size >= 4) {
                val bytes = buf.toByteArray()
                val atLineStart = size == 4 || bytes[size - 5] == '\n'.toByte()
                if (atLineStart &&
                    bytes[size - 4] == 'S'.toByte() &&
                    bytes[size - 3] == 'S'.toByte() &&
                    bytes[size - 2] == 'H'.toByte()
                ) {
                    return bytes.copyOfRange(size - 4, size)
                }
            }

            last4 = (last4 shl 8) or b
            if (last4 == 0x0D0A0D0A) {
                val bytes = buf.toByteArray()
                val text = String(bytes, blockStart, bytes.size - blockStart, Charsets.ISO_8859_1)
                blockStart = bytes.size
                val code = status.find(text)?.groupValues?.get(1)?.toIntOrNull()
                if (code != null) {
                    lastCode = code
                    // Tout code HTTP (même 4xx/5xx) est toléré : seule la poignée de main SSH décide
                    accepted = true
                }
            }
        }
        if (lastCode > 0) AppLog.add("Réponse du serveur : HTTP " + lastCode)
        if (failure == null) failure = "payload_refused"
        return null
    }

    private fun copy(input: InputStream, output: OutputStream) {
        try {
            // 65536 : gros bloc pour limiter le nombre d'allers-retours sur le tunnel SSH.
            val buf = ByteArray(65536)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                output.write(buf, 0, n)
                // On ne vide (flush) que quand il n'y a plus rien d'immédiatement disponible :
                // regrouper les écritures augmente fortement le débit sur un tunnel SSH.
                if (input.available() <= 0) output.flush()
            }
        } catch (e: Exception) {
        }
    }
}
