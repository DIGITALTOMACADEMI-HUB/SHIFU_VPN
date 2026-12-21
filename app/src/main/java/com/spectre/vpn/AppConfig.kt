package com.spectre.vpn

/** Réglages non secrets de l'application. À adapter ici, à un seul endroit. */
object AppConfig {

    /** Numéro WhatsApp de l'administrateur, au format international sans "+" ni espaces. */
    const val WHATSAPP_NUMBER = "237654145540"

    /** Message pré-rempli ouvert depuis le bouton Support (le matricule est ajouté si connu). */
    const val SUPPORT_MESSAGE = "Bonjour, j'ai besoin d'aide avec SHIFU VPN."

    /** Nom affiché à la place de l'adresse du serveur. */
    const val COVER_NAME = "SHIFU"

    /** Durée de vie d'un host côté serveur (4 h) et moment où l'app commence à chercher (3 h 40). */
    const val HOST_VALIDITY_MS = 4L * 60L * 60L * 1000L
    const val HOST_REFRESH_AFTER_MS = (3L * 60L + 40L) * 60L * 1000L
    const val HOST_POLL_INTERVAL_MS = 5L * 60L * 1000L

    /** Lecture des compteurs du moteur chaque seconde, envoi au serveur au plus toutes les 5 s. */
    const val SAMPLE_INTERVAL_MS = 1000L
    const val REPORT_INTERVAL_MS = 5000L

    /** URL utilisée pour vérifier que le moteur fait bien passer du trafic. */
    const val PROBE_URL = "https://www.gstatic.com/generate_204"
}
