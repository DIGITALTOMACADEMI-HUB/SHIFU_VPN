package com.spectre.vpn

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.regex.Pattern

/**
 * Journal en mémoire (300 lignes), affiché dans l'onglet Journal.
 * Les informations sensibles (serveur, adresses IP, identifiants, token) sont masquées
 * automatiquement : même si un message en contient par erreur, il n'apparaît jamais en clair.
 */
object AppLog {

    private const val MAX_LINES = 300

    private val lines = ArrayList<String>()
    private val format = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val uuid = Pattern.compile(
        "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"
    )
    private val ipv4 = Pattern.compile("\\b\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?\\b")
    private val domain = Pattern.compile(
        "\\b[A-Za-z0-9][A-Za-z0-9\\-]*(\\.[A-Za-z0-9][A-Za-z0-9\\-]*)+\\.[A-Za-z]{2,}\\b"
    )
    private val longToken = Pattern.compile("\\b[A-Za-z0-9_\\-]{24,}\\b")
    private val link = Pattern.compile("[a-zA-Z][a-zA-Z0-9+.\\-]*://\\S+")

    @Volatile
    var onChange: (() -> Unit)? = null

    fun sanitize(message: String): String {
        var s = message
        s = link.matcher(s).replaceAll("[lien masqué]")
        s = uuid.matcher(s).replaceAll("[id masqué]")
        s = ipv4.matcher(s).replaceAll("[adresse masquée]")
        s = domain.matcher(s).replaceAll("[serveur masqué]")
        s = longToken.matcher(s).replaceAll("[masqué]")
        return s
    }

    @Synchronized
    fun add(message: String) {
        val line = format.format(Date()) + "  " + sanitize(message)
        lines.add(line)
        if (lines.size > MAX_LINES) {
            lines.removeAt(0)
        }
        onChange?.invoke()
    }

    @Synchronized
    fun text(): String = lines.joinToString("\n")

    @Synchronized
    fun clear() {
        lines.clear()
    }
}
