package com.spectre.vpn

/**
 * Système de traduction simple FR / EN pour l'interface.
 * Appeler I18n.init(context) au démarrage, puis I18n.t(fr, en) partout.
 */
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

    /** Retourne la chaîne dans la langue courante. */
    fun t(fr: String, en: String = fr): String = if (lang == "en") en else fr

    val isEnglish: Boolean get() = lang == "en"
}
