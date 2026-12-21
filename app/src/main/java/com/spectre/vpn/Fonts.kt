package com.spectre.vpn

import android.content.Context
import android.graphics.Typeface

/** Police de l'application : Inter (licence SIL OFL), embarquée dans assets/fonts. */
object Fonts {
    var regular: Typeface = Typeface.DEFAULT
    var semi: Typeface = Typeface.DEFAULT_BOLD
    var bold: Typeface = Typeface.DEFAULT_BOLD
    /** Grands chiffres du design Obsidian Or. */
    val serif: Typeface = Typeface.create("serif", Typeface.NORMAL)
    val serifItalic: Typeface = Typeface.create("serif", Typeface.ITALIC)
    val mono: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)

    private var ready = false

    fun init(context: Context) {
        if (ready) return
        try {
            val a = context.applicationContext.assets
            regular = Typeface.createFromAsset(a, "fonts/Inter-Regular.otf")
            semi = Typeface.createFromAsset(a, "fonts/Inter-SemiBold.otf")
            bold = Typeface.createFromAsset(a, "fonts/Inter-Bold.otf")
            ready = true
        } catch (e: Throwable) {
            // Police introuvable : on garde celle d'Android
        }
    }
}
