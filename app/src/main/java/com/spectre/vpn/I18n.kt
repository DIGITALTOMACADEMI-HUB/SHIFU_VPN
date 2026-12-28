package com.spectre.vpn

/** Traduction FR/EN centralisée pour les libellés construits par l'interface. */
internal object I18n {
    var lang: String = "fr"
        private set

    fun init(context: android.content.Context) {
        lang = AccountManager.getLanguage(context)
    }

    fun set(context: android.content.Context, newLang: String) {
        lang = newLang
        AccountManager.setLanguage(context, newLang)
    }

    fun t(fr: String, en: String = fr): String = if (lang == "en") en else fr
    val isEnglish: Boolean get() = lang == "en"

    /** Traduction de secours pour les libellés historiques qui n'appelaient pas encore t(). */
    fun auto(value: String): String {
        if (!isEnglish) return value
        return translations[value] ?: value
    }

    private val translations = mapOf(
        "BIENVENUE" to "WELCOME", "STATISTIQUES" to "STATISTICS", "PING" to "PING", "EN DIRECT" to "LIVE",
        "VOTRE FORFAIT" to "YOUR PLAN", "Restant" to "Remaining", "Consommé" to "Used",
        "En attente" to "Waiting", "min – • moy – • max –" to "min – • avg – • max –",
        "Total 0 o" to "Total 0 B", "0 min" to "0 min", "0 o" to "0 B", "Aucun accès enregistré" to "No access saved",
        "● Inactif" to "● Inactive", "NOTIFICATIONS" to "NOTIFICATIONS", "Alertes" to "Alerts",
        "Abonnement" to "Subscription", "Détails de l'abonnement" to "Subscription details",
        "ACTIVITÉ" to "ACTIVITY", "Historique" to "History", "Vos connexions SHIFU, jour par jour" to "Your SHIFU connections, day by day",
        "Session en cours" to "Current session", "7 DERNIERS JOURS" to "LAST 7 DAYS", "SESSIONS" to "SESSIONS",
        "Effacer l'historique" to "Clear history", "Aucune session pour le moment" to "No sessions yet",
        "Vos connexions apparaîtront ici dès votre première déconnexion." to "Your connections will appear here after your first disconnection.",
        "Profil MTN" to "MTN profile", "Configuration VLESS" to "VLESS configuration",
        "Aucune configuration enregistrée" to "No configuration saved", "Profil Camtel" to "Camtel profile",
        "Profil à venir" to "Coming soon", "Plus tard" to "Later", "COMPTE" to "ACCOUNT",
        "Mon accès" to "My access", "CONSOMMATION" to "USAGE", "Supprimer mon accès" to "Delete my access",
        "Identifiant propre à cette installation de l'application." to "ID unique to this app installation.",
        "Serveur DNS" to "DNS server", "Résolution des noms dans le tunnel (en TCP pour le profil SSH)." to "Resolve domain names inside the tunnel (TCP for SSH profile).",
        "Taille maximale des paquets. Baissez-la si certaines pages se chargent mal." to "Maximum packet size. Lower it if some pages do not load correctly.",
        "Les réglages s'appliquent à la prochaine connexion." to "Settings apply to the next connection.",
        "Blocage hors VPN (kill switch)" to "Block connections outside VPN (kill switch)",
        "Fermer" to "Close", "Contactez le support SHIFU" to "Contact SHIFU support", "MTU" to "MTU",
        "Connecté" to "Connected", "Déconnecté" to "Disconnected", "Connexion…" to "Connecting…",
        "Appuyez pour vous connecter" to "Tap to connect", "Connecter" to "Connect", "Déconnecter" to "Disconnect",
        "Annuler" to "Cancel", "Arrêt" to "Stopping", "Préparation" to "Preparing", "Connexion" to "Connecting",
        "Durée de connexion" to "Connection time", "● Protection active" to "● Protection active",
        "● Connexion en cours" to "● Connecting", "● Non protégé" to "● Unprotected",
        "Choisir la langue" to "Choose language", "La langue de toute l'application sera changée." to "The entire app language will be changed.",
        "PARAMÈTRES" to "SETTINGS", "ACCÈS SSH" to "SSH ACCESS", "ALERTES" to "ALERTS",
        "HISTORIQUE" to "HISTORY", "Accueil" to "Home", "Profil" to "Profile",
        "Informations personnelles" to "Personal information", "Sécurité & Connexion" to "Security & Connection",
        "Notifications" to "Notifications", "TÉLÉCHARGER LE PROFIL" to "DOWNLOAD PROFILE", "CHARGEMENT…" to "LOADING…",
        "Aucune clé SHIFU trouvée dans le presse-papiers" to "No SHIFU key found in clipboard",
        "Déconnectez le VPN d'abord" to "Disconnect the VPN first", "Données locales effacées" to "Local data cleared",
        "WhatsApp est indisponible sur cet appareil" to "WhatsApp is unavailable on this device",
        "Identifiant" to "Identifier", "Nom" to "Name", "Date" to "Date", "Statut" to "Status",
        "Actif" to "Active", "Inactif" to "Inactive", "Oui" to "Yes", "Non" to "No"
    )
}
