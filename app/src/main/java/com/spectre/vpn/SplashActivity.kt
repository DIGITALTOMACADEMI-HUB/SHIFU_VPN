package com.spectre.vpn

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/** Écran de démarrage, puis ouverture de l'écran principal. */
class SplashActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private var opened = false

    private val openMain = Runnable {
        if (!opened) {
            opened = true
            startActivity(Intent(this, MainActivity::class.java))
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Fonts.init(this)
        I18n.init(this)
        Palette.apply(AccountManager.getTheme(this), AccountManager.getAccent(this), false)

        // Pendant l'animation : on prépare déjà le moteur et le tunnel SSH
        SshPrewarm.warm(this)

        window.statusBarColor = Palette.BG
        window.navigationBarColor = Palette.BG
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            val flags = window.decorView.systemUiVisibility
            if (!Palette.isDark) {
                window.decorView.systemUiVisibility = flags or android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            } else {
                window.decorView.systemUiVisibility = flags and android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            }
        }

        val view = SplashView(this)
        setContentView(view)
        view.start()

        handler.postDelayed(openMain, 1100)
    }

    override fun onDestroy() {
        handler.removeCallbacks(openMain)
        super.onDestroy()
    }
}
