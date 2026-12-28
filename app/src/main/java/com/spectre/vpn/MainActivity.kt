package com.spectre.vpn

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    companion object {
        private const val REQUEST_VPN = 1001
        private const val REQUEST_IMPORT = 2001
        private const val REQUEST_EXPORT = 2002

        private const val PAGE_HOME = 0
        private const val PAGE_PROFILE = 1
        private const val PAGE_PLAN = 2
        private const val PAGE_LOGS = 3
        private const val PAGE_MTN = 4
        private const val PAGE_CAMTEL = 5
        private const val PAGE_SETTINGS = 6
        private const val PAGE_SSH = 7
        private const val PAGE_ALERTS = 8

        /** Intervalle entre deux mesures de ping (une minuscule requête). */
        private const val PING_INTERVAL_MS = 6000L

        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }

    // Barre du haut et menu
    private lateinit var topTitle: TextView
    private lateinit var statusDot: View

    // Accueil
    private lateinit var connectButton: ConnectButton
    private lateinit var profileChip: TextView
    private lateinit var stateText: TextView
    private lateinit var timerText: TextView
    private lateinit var downText: TextView
    private lateinit var upText: TextView
    private lateinit var homePlan: TextView
    private lateinit var homeBar: RoundedBar
    private lateinit var homeHint: TextView

    // Profil (Orange)
    private lateinit var pSessionState: TextView
    private lateinit var pSessionTime: TextView
    private lateinit var pSessionData: TextView
    private lateinit var usageText: TextView
    private lateinit var usageBar: RoundedBar
    private lateinit var usagePercent: TextView
    private lateinit var tokenInput: EditText
    private lateinit var downloadButton: Button
    private lateinit var profileMessage: TextView

    // Abonnement
    private lateinit var aStatus: TextView
    private lateinit var aName: TextView
    private lateinit var aMatricule: TextView
    private lateinit var aPlan: TextView
    private lateinit var aCode: TextView
    private lateinit var aHost: TextView
    private lateinit var aValidity: TextView
    private lateinit var aExpire: TextView
    private lateinit var aDays: TextView
    private lateinit var aQuota: TextView
    private lateinit var aRemaining: TextView

    // Historique
    private lateinit var histSessions: TextView
    private lateinit var histTime: TextView
    private lateinit var histData: TextView
    private lateinit var histWeek: WeekBarsView
    private lateinit var histList: LinearLayout
    private lateinit var histClear: TextView
    private lateinit var histLive: LinearLayout
    private lateinit var histLiveDot: View
    private lateinit var histLiveTime: TextView
    private lateinit var histLiveData: TextView
    private var histSig = ""
    private var histPulse = false

    // Journal interne (non affiché)
    private lateinit var logText: TextView
    private lateinit var logScroll: ScrollView
    private var logPending = false

    // MTN
    private lateinit var mtnInput: EditText
    private lateinit var mtnStatus: TextView
    private lateinit var mtnMessage: TextView

    private val pages = ArrayList<View>()
    private val tabs = ArrayList<View>()
    private val tabIcons = ArrayList<IconView>()
    private val tabLabels = ArrayList<TextView>()
    private val tabTiles = ArrayList<View>()
    private val tabUnders = ArrayList<View>()

    /** Page ouverte par chaque onglet : Accueil, Historique (journal), Profil, Alertes. */
    private val tabPages = intArrayOf(PAGE_HOME, PAGE_LOGS, PAGE_PROFILE, PAGE_ALERTS)
    private var currentPage = PAGE_HOME

    // Messages animés
    private lateinit var banner: LinearLayout
    private lateinit var bannerIcon: IconView
    private lateinit var bannerText: TextView
    private var bannerFull = ""
    private var bannerTyped = 0
    private val bannerHide = Runnable { hideBanner() }
    private val bannerTyper = object : Runnable {
        override fun run() {
            bannerTyped = Math.min(bannerFull.length, bannerTyped + 2)
            bannerText.text = bannerFull.substring(0, bannerTyped)
            if (bannerTyped < bannerFull.length) handler.postDelayed(this, 14)
        }
    }

    // Points animés pendant la connexion
    private var dotsStep = 0
    private var dotsBase = ""
    private var dotsRunning = false
    private val dotsTick = object : Runnable {
        override fun run() {
            if (!dotsRunning) return
            dotsStep = (dotsStep + 1) % 4
            stateText.text = I18n.auto(dotsBase) + ".".repeat(dotsStep)
            handler.postDelayed(this, 380)
        }
    }

    // Accueil : ping, débit, forfait
    private lateinit var greetName: TextView
    private lateinit var homeBig: TextView
    private lateinit var homeRing: RingView
    private lateinit var protectPill: TextView
    private lateinit var pingText: TextView
    private lateinit var pingQuality: TextView
    private lateinit var pingRange: TextView
    private lateinit var pingGraph: SparkView
    private lateinit var pingLive: PulseDotView
    private lateinit var pingMeter: PingMeterView
    private var shownPing = 0
    private var pingShownColor = Color.WHITE
    private var pingAnim: ValueAnimator? = null
    private lateinit var speedDownBar: RoundedBar
    private lateinit var speedUpBar: RoundedBar
    private lateinit var speedDownTotal: TextView
    private lateinit var speedUpTotal: TextView
    private lateinit var speedDownText: TextView
    private lateinit var speedUpText: TextView
    private val pingHistory = ArrayList<Float>()
    private var lastSampleAt = 0L
    private var lastDown = 0L
    private var lastUp = 0L
    private var lastPingAt = 0L
    private var pinging = false
    private var lastStatus = VpnStatus.IDLE

    // Alertes
    private lateinit var alertsBox: LinearLayout
    private lateinit var alertDot: View

    // Profil (cartes style forfait)
    private lateinit var profAvatar: TextView
    private lateinit var profName: TextView
    private lateinit var profBadge: TextView
    private lateinit var profSub: TextView
    private lateinit var profDeviceExp: TextView
    private lateinit var profDeviceDays: TextView
    private lateinit var profTotal: TextView
    private lateinit var profUsed: TextView
    private lateinit var profRemain: TextView
    private lateinit var profBar: RoundedBar
    private lateinit var profPlanExp: TextView
    private lateinit var profActivate: LinearLayout

    private var account: UserAccount? = null
    private var busy = false
    private var preparing = false
    private var pendingExport: String? = null

    private var sshProfile: SshProfile? = null
    private lateinit var sshKeyInput: EditText
    private lateinit var sshMsg: TextView
    private lateinit var sshUpdateButton: Button
    private lateinit var sshBar: RoundedBar
    private lateinit var sshBarText: TextView
    private lateinit var sshKeyMask: TextView
    private lateinit var sshUser: TextView
    private lateinit var sshPlan: TextView
    private lateinit var sshData: TextView
    private lateinit var sshExpire: TextView
    private lateinit var sshServer: TextView
    private lateinit var sshUpdated: TextView

    private val dnsOptions = arrayOf("1.1.1.1" to "Cloudflare", "8.8.8.8" to "Google", "9.9.9.9" to "Quad9")
    private val dnsChips = ArrayList<TextView>()

    private val handler = Handler(Looper.getMainLooper())

    private val tick = object : Runnable {
        override fun run() {
            updateSession()
            updateStats()
            renderAll()
            handler.postDelayed(this, 1000)
        }
    }

    // =====================================================
    // CYCLE DE VIE
    // =====================================================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Fonts.init(this)

        // Thème et couleur d'accent choisis dans les Paramètres
        val night = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        Palette.apply(AccountManager.getTheme(this), AccountManager.getAccent(this), night)
        I18n.init(this)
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

        actionBar?.hide()
        sshProfile = AccountManager.loadSsh(this)
        createInterface()
        AppLog.onChange = { handler.post { scheduleLogRefresh() } }
        AppLog.add("Application démarrée")
        refreshLogs()

        account = AccountManager.loadAccount(this)
        renderAll()
        renderConnection()
        showPage(intent.getIntExtra("open_page", PAGE_HOME))
        intent.removeExtra("open_page")

        HostManager.schedule(this)

        // Première ouverture : on demande la clé SSH tout de suite
        if (sshProfile == null) {
            handler.postDelayed({ if (!isFinishing && sshProfile == null) showSshKeyDialog() }, 500)
        }
    }

    override fun onStart() {
        super.onStart()
        VpnState.listener = { handler.post { renderConnection() } }
        renderConnection()
        handler.removeCallbacks(tick)
        handler.post(tick)

        Thread { UsageMeter.flushPendingNow(applicationContext) }.start()

        // Tunnel préparé à l'avance : le bouton Connexion n'a plus qu'à l'activer
        SshPrewarm.warm(this)
    }

    override fun onStop() {
        VpnState.listener = null
        handler.removeCallbacks(tick)
        super.onStop()
    }

    override fun onDestroy() {
        AppLog.onChange = null
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onBackPressed() {
        if (currentPage != PAGE_HOME) {
            showPage(PAGE_HOME)
        } else {
            super.onBackPressed()
        }
    }

    // =====================================================
    // OUTILS DE DESIGN
    // =====================================================

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(
        color: Int,
        radiusDp: Int,
        strokeColor: Int = 0,
        strokeDp: Int = 0
    ): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(color)
        d.cornerRadius = dp(radiusDp).toFloat()
        if (strokeDp > 0) {
            d.setStroke(dp(strokeDp), strokeColor)
        }
        return d
    }

    private fun label(
        text: String,
        sizeSp: Float,
        color: Int,
        bold: Boolean = false
    ): TextView {
        val t = TextView(this)
        t.text = I18n.auto(text)
        t.textSize = sizeSp
        t.setTextColor(color)
        t.typeface = if (bold) Fonts.bold else Fonts.regular
        return t
    }

    private fun valueText(initial: String = "—"): TextView =
        label(initial, 14f, Palette.TEXT, true)

    private fun vlp(topDp: Int): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(MATCH, WRAP)
        p.topMargin = dp(topDp)
        return p
    }

    private fun half(left: Int, right: Int): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(0, WRAP, 1f)
        p.leftMargin = dp(left)
        p.rightMargin = dp(right)
        return p
    }

    private val glassTop: Int
        get() = Color.argb(255, 32, 33, 70)

    private val glassBottom: Int
        get() = Color.argb(255, 21, 22, 50)

    private fun neon(
        radiusDp: Int, top: Int, bottom: Int, edgeA: Int, edgeB: Int, glow: Int, insetDp: Int = 0
    ): NeonDrawable = NeonDrawable(
        resources.displayMetrics.density, radiusDp.toFloat(), top, bottom, edgeA, edgeB, glow, insetDp.toFloat()
    )

    private fun styleInput(e: EditText) {
        val d = neon(14, glassTop, glassBottom, withAlpha(Palette.STROKE, 255), withAlpha(Palette.ACCENT, 150), Palette.ACCENT, 4)
        e.background = d
        e.setPadding(dp(18), dp(16), dp(18), dp(16))
        e.typeface = Fonts.regular
        e.setOnFocusChangeListener { _, focused -> d.animateGlow(if (focused) 0.8f else 0f, 350) }
    }

    private fun styleChip(chip: View, on: Boolean) {
        val d = if (on) {
            neon(12, lighten(Palette.ACCENT, 0.12f), darken(Palette.ACCENT, 0.3f), lighten(Palette.ACCENT, 0.5f), Palette.ACCENT2, Palette.ACCENT2)
        } else {
            neon(12, glassTop, glassBottom, withAlpha(Palette.STROKE, 255), withAlpha(Palette.STROKE, 255), Palette.ACCENT)
        }
        chip.background = d
        chip.neonTouch(d)
    }

    private fun styleMenu(r: View, accent: Int, active: Boolean) {
        val d = if (active) {
            neon(16, withAlpha(accent, 80), glassBottom, accent, lighten(accent, 0.45f), accent, 5)
        } else {
            neon(16, glassTop, glassBottom, withAlpha(accent, 150), withAlpha(Palette.STROKE, 255), accent, 5)
        }
        r.background = d
        r.neonTouch(d)
    }

    /** Dégradé des tuiles actives (barre du bas, avatar). */
    private fun gradientTile(radiusDp: Int): GradientDrawable {
        val d = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Palette.ACCENT2, Palette.ACCENT))
        d.cornerRadius = dp(radiusDp).toFloat()
        return d
    }

    private fun tileInk(): Int {
        val mid = Color.rgb(
            (Color.red(Palette.ACCENT) + Color.red(Palette.ACCENT2)) / 2,
            (Color.green(Palette.ACCENT) + Color.green(Palette.ACCENT2)) / 2,
            (Color.blue(Palette.ACCENT) + Color.blue(Palette.ACCENT2)) / 2
        )
        return Palette.onAccent(mid)
    }

    private fun styleTile(tile: View, selected: Boolean) {
        tile.background = if (selected) {
            gradientTile(18)
        } else {
            rounded(Color.argb(22, 255, 255, 255), 18, Color.argb(36, 255, 255, 255), 1)
        }
    }

    private fun stylePill(t: TextView, color: Int) {
        t.setTextColor(color)
        t.background = rounded(withAlpha(color, 34), 14, withAlpha(color, 150), 1)
    }

    private fun iconBox(kind: IconKind, accent: Int): FrameLayout {
        val f = FrameLayout(this)
        f.background = rounded(withAlpha(accent, 40), 12, withAlpha(accent, 120), 1)
        val ic = IconView(this, kind)
        ic.tint = accent
        val lp = FrameLayout.LayoutParams(dp(22), dp(22))
        lp.gravity = Gravity.CENTER
        f.addView(ic, lp)
        return f
    }

    /** Petit effet d'apparition (fondu + glissement) pour les messages qui changent. */
    private fun popIn(v: View) {
        v.animate().cancel()
        v.alpha = 0f
        v.translationY = dp(10).toFloat()
        v.animate().alpha(1f).translationY(0f).setDuration(260).setInterpolator(DecelerateInterpolator()).start()
    }

    // ---------- Messages animés (remplacent les toasts) ----------

    private fun buildBanner(): LinearLayout {
        val b = LinearLayout(this)
        b.orientation = LinearLayout.HORIZONTAL
        b.gravity = Gravity.CENTER_VERTICAL
        b.setPadding(dp(16), dp(14), dp(16), dp(14))
        b.background = neon(18, glassTop, glassBottom, Palette.ACCENT, withAlpha(Palette.STROKE, 255), Palette.ACCENT, 0)
        b.elevation = dp(12).toFloat()
        b.visibility = View.GONE
        b.setOnClickListener { hideBanner() }

        bannerIcon = IconView(this, IconKind.CHECK)
        bannerIcon.tint = Palette.GREEN
        b.addView(bannerIcon, LinearLayout.LayoutParams(dp(24), dp(24)))

        bannerText = label("", 13.5f, Palette.TEXT, true)
        val tp = LinearLayout.LayoutParams(0, WRAP, 1f)
        tp.leftMargin = dp(12)
        b.addView(bannerText, tp)
        return b
    }

    private fun looksLikeError(m: String): Boolean {
        val t = m.toLowerCase()
        val words = arrayOf("impossible", "échec", "erreur", "expiré", "terminé", "invalide", "entrez", "déconnectez",
            "indisponible", "injoignable", "épuisé", "refusé", "ajoutez", "aucun")
        for (w in words) if (t.contains(w)) return true
        return false
    }

    private fun toast(message: String) {
        val err = looksLikeError(message)
        handler.removeCallbacks(bannerHide)
        handler.removeCallbacks(bannerTyper)
        banner.animate().cancel()

        banner.removeViewAt(0)
        bannerIcon = IconView(this, if (err) IconKind.WARN else IconKind.CHECK)
        bannerIcon.tint = if (err) Palette.ORANGE else Palette.GREEN
        banner.addView(bannerIcon, 0, LinearLayout.LayoutParams(dp(24), dp(24)))
        banner.background = neon(
            18, glassTop, glassBottom,
            if (err) Palette.ORANGE else Palette.ACCENT, withAlpha(Palette.STROKE, 255),
            if (err) Palette.ORANGE else Palette.ACCENT, 0
        )

        bannerFull = I18n.auto(message)
        bannerTyped = 0
        bannerText.text = ""
        banner.visibility = View.VISIBLE
        banner.alpha = 0f
        banner.translationY = -dp(36).toFloat()
        banner.scaleX = 0.96f
        banner.animate().alpha(1f).translationY(0f).scaleX(1f).setDuration(340)
            .setInterpolator(OvershootInterpolator(1.1f)).start()
        handler.postDelayed(bannerTyper, 120)
        handler.postDelayed(bannerHide, 3400L + message.length * 25L)
    }

    private fun hideBanner() {
        handler.removeCallbacks(bannerHide)
        banner.animate().alpha(0f).translationY(-dp(26).toFloat()).setDuration(240).withEndAction {
            banner.visibility = View.GONE
        }.start()
    }

    private fun card(): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.setPadding(dp(20), dp(20), dp(20), dp(20))
        c.background = neon(18, glassTop, glassBottom, Color.argb(80, 255, 255, 255), withAlpha(Palette.STROKE, 255), Palette.ACCENT, 5)
        return c
    }

    private fun row(name: String, value: TextView): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.setPadding(0, dp(7), 0, dp(7))

        r.addView(label(name, 14f, Palette.MUTED), LinearLayout.LayoutParams(0, WRAP, 1f))

        value.gravity = Gravity.END
        r.addView(value, LinearLayout.LayoutParams(WRAP, WRAP))
        return r
    }

    private fun button(text: String, color: Int): Button {
        val b = Button(this)
        b.text = I18n.auto(text)
        b.textSize = 14f
        b.typeface = Fonts.bold
        b.letterSpacing = 0.04f
        val d = if (color == Palette.STROKE) {
            b.setTextColor(Palette.TEXT)
            neon(16, glassTop, glassBottom, withAlpha(Palette.ACCENT, 170), withAlpha(Palette.STROKE, 255), Palette.ACCENT, 5)
        } else {
            b.setTextColor(Palette.onAccent(color))
            neon(16, lighten(color, 0.16f), darken(color, 0.28f), lighten(color, 0.6f), lighten(color, 0.15f), lighten(color, 0.3f), 5)
        }
        b.background = d
        b.stateListAnimator = null
        b.minHeight = dp(62)
        b.minimumHeight = dp(62)
        b.setPadding(dp(16), dp(6), dp(16), dp(6))
        b.setAllCaps(false)
        b.neonTouch(d)
        return b
    }

    private fun page(content: LinearLayout): ScrollView {
        content.setPadding(dp(15), dp(12), dp(15), dp(24))
        val s = ScrollView(this)
        s.addView(content, ViewGroup.LayoutParams(MATCH, WRAP))
        return s
    }

    private fun formatClock(totalSeconds: Long): String {
        val s = Math.max(0L, totalSeconds)
        return String.format("%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
    }

    // =====================================================
    // INTERFACE
    // =====================================================

    private fun createInterface() {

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

        // Anciens écrans « token » (Orange/MTN), masqués : on initialise leurs vues pour éviter toute erreur
        tokenInput = EditText(this)
        downloadButton = Button(this)
        profileMessage = TextView(this)
        usageText = TextView(this)
        usageBar = RoundedBar(this)
        usagePercent = TextView(this)

        val rootFrame = FrameLayout(this)
        rootFrame.setBackgroundColor(Palette.BG)
        rootFrame.addView(AuroraView(this), FrameLayout.LayoutParams(MATCH, MATCH))

        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL

        column.addView(buildTopBar(), LinearLayout.LayoutParams(MATCH, dp(56)))

        val frame = FrameLayout(this)

        val home = page(buildHome())
        val profile = page(buildProfile())
        val plan = page(buildPlan())
        val logs = page(buildLogs())
        val mtn = page(buildMtn())
        val camtel = page(buildCamtel())
        val settings = page(buildSettings())
        val sshPage = page(buildSsh())
        val alerts = page(buildAlerts())
        logScroll = logs

        pages.add(home)
        pages.add(profile)
        pages.add(plan)
        pages.add(logs)
        pages.add(mtn)
        pages.add(camtel)
        pages.add(settings)
        pages.add(sshPage)
        pages.add(alerts)

        for (p in pages) {
            frame.addView(p, FrameLayout.LayoutParams(MATCH, MATCH))
        }

        column.addView(frame, LinearLayout.LayoutParams(MATCH, 0, 1f))
        val tabParams = LinearLayout.LayoutParams(MATCH, WRAP)
        tabParams.setMargins(dp(14), dp(2), dp(14), dp(12))
        column.addView(buildTabBar(), tabParams)

        rootFrame.addView(column, FrameLayout.LayoutParams(MATCH, MATCH))

        banner = buildBanner()
        val bannerParams = FrameLayout.LayoutParams(MATCH, WRAP)
        bannerParams.topMargin = dp(64)
        bannerParams.leftMargin = dp(14)
        bannerParams.rightMargin = dp(14)
        rootFrame.addView(banner, bannerParams)

        setContentView(rootFrame)
    }

    private fun buildTopBar(): LinearLayout {
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL

        // Left: contacts button
        val contactsBtn = TextView(this)
        contactsBtn.text = "☰"
        contactsBtn.textSize = 18f
        contactsBtn.setTextColor(Palette.TEXT)
        contactsBtn.gravity = Gravity.CENTER
        contactsBtn.setOnClickListener { showContactsDialog() }
        bar.addView(contactsBtn, LinearLayout.LayoutParams(dp(48), MATCH))

        topTitle = label("SHIFU VPN", 17f, Palette.TEXT, true)
        topTitle.typeface = Fonts.bold
        topTitle.letterSpacing = 0.34f
        topTitle.gravity = Gravity.CENTER
        bar.addView(topTitle, LinearLayout.LayoutParams(0, MATCH, 1f))

        val dotBox = FrameLayout(this)
        statusDot = View(this)
        statusDot.background = rounded(Palette.MUTED, 6)
        val dp12 = dp(12)
        val dotParams = FrameLayout.LayoutParams(dp12, dp12)
        dotParams.gravity = Gravity.CENTER
        dotBox.addView(statusDot, dotParams)
        bar.addView(dotBox, LinearLayout.LayoutParams(dp(56), MATCH))

        return bar
    }

    private fun showContactsDialog() {
        val d = Dialog(this)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(24), dp(24), dp(24), dp(20))
        box.background = neon(26, glassTop, glassBottom, withAlpha(Palette.ACCENT, 200), withAlpha(Palette.STROKE, 255), Palette.ACCENT, 0)

        // Titre
        val title = label(I18n.t("PARAMÈTRES ET CONTACTS", "SETTINGS & CONTACTS"), 18f, Palette.TEXT, true)
        title.gravity = Gravity.CENTER
        title.letterSpacing = 0.08f
        box.addView(title)

        val subtitle = label("Contactez le support SHIFU", 13f, Palette.MUTED)
        subtitle.gravity = Gravity.CENTER
        box.addView(subtitle, vlp(6))

        // Séparateur
        val sep = View(this)
        sep.background = rounded(withAlpha(Palette.ACCENT, 80), 1)
        val sepP = LinearLayout.LayoutParams(MATCH, dp(1))
        sepP.topMargin = dp(16)
        sepP.bottomMargin = dp(16)
        box.addView(sep, sepP)

        // Ligne Telegram
        fun contactRow(iconText: String, labelText: String, value: String, onClick: () -> Unit): LinearLayout {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(12), dp(12), dp(12), dp(12))
            row.background = neon(14, glassTop, glassBottom, withAlpha(Palette.ACCENT, 60), withAlpha(Palette.STROKE, 180), Palette.ACCENT2, 3)
            row.setOnClickListener { onClick() }

            val icon = label(iconText, 20f, Palette.ACCENT2, true)
            icon.gravity = Gravity.CENTER
            row.addView(icon, LinearLayout.LayoutParams(dp(40), dp(40)))

            val texts = LinearLayout(this)
            texts.orientation = LinearLayout.VERTICAL
            texts.addView(label(labelText, 12f, Palette.MUTED))
            val valTv = label(value, 15f, Palette.TEXT, true)
            texts.addView(valTv)
            val tp = LinearLayout.LayoutParams(0, WRAP, 1f)
            tp.leftMargin = dp(10)
            row.addView(texts, tp)

            val arrow = label("›", 22f, Palette.ACCENT2)
            arrow.gravity = Gravity.CENTER
            row.addView(arrow, LinearLayout.LayoutParams(dp(28), MATCH))

            return row
        }

        val tg = contactRow("✈", "Telegram", "t.me/SHIFU_VPN2") {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/SHIFU_VPN2")))
            d.dismiss()
        }
        box.addView(tg)

        val wa = contactRow("💬", "WhatsApp", "+237 654145540") {
            openWhatsApp(null)
            d.dismiss()
        }
        box.addView(wa, vlp(10))

        val ct = contactRow("@", "Contact Telegram", "@Scotpro3") {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/Scotpro3")))
            d.dismiss()
        }
        box.addView(ct, vlp(10))

        // Boutons d'action
        val buttons = LinearLayout(this)
        buttons.orientation = LinearLayout.HORIZONTAL
        buttons.gravity = Gravity.CENTER

        val btnTg = button("Telegram", Palette.ACCENT)
        btnTg.minHeight = dp(50)
        btnTg.minimumHeight = dp(50)
        btnTg.setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/SHIFU_VPN2")))
            d.dismiss()
        }

        val btnWa = button("WhatsApp", Palette.ACCENT2)
        btnWa.minHeight = dp(50)
        btnWa.minimumHeight = dp(50)
        btnWa.setOnClickListener {
            openWhatsApp(null)
            d.dismiss()
        }

        buttons.addView(btnTg, half(0, 6))
        buttons.addView(btnWa, half(6, 0))
        box.addView(buttons, vlp(18))

        val close = label("Fermer", 14f, Palette.MUTED, true)
        close.gravity = Gravity.CENTER
        close.setPadding(0, dp(12), 0, dp(4))
        close.setOnClickListener { d.dismiss() }
        box.addView(close)

        d.setContentView(box)
        d.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        d.window?.setLayout((resources.displayMetrics.widthPixels * 0.90f).toInt(), WindowManager.LayoutParams.WRAP_CONTENT)
        d.show()

        // Animation d'apparition
        box.alpha = 0f
        box.scaleX = 0.90f
        box.scaleY = 0.90f
        box.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(280).setInterpolator(OvershootInterpolator(1.15f)).start()
    }

    private fun buildTabBar(): LinearLayout {
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.background = neon(30, glassTop, glassBottom, withAlpha(Palette.ACCENT, 90), withAlpha(Palette.STROKE, 255), Palette.ACCENT, 0)
        bar.setPadding(dp(6), dp(10), dp(6), dp(8))
        bar.elevation = dp(8).toFloat()

        val kinds = arrayOf(IconKind.HOME, IconKind.CLOCK, IconKind.USER, IconKind.BELL)
        val names = arrayOf(
            I18n.t("Accueil", "Home"),
            I18n.t("Historique", "History"),
            I18n.t("Profil", "Profile"),
            I18n.t("Alertes", "Alerts")
        )

        for (i in names.indices) {
            val item = LinearLayout(this)
            item.orientation = LinearLayout.VERTICAL
            item.gravity = Gravity.CENTER_HORIZONTAL

            val tile = FrameLayout(this)
            val icon = IconView(this, kinds[i])
            icon.halo = false
            icon.tint = Palette.MUTED
            icon.activeTint = tileInk()
            val ip = FrameLayout.LayoutParams(dp(26), dp(26))
            ip.gravity = Gravity.CENTER
            tile.addView(icon, ip)

            if (kinds[i] == IconKind.BELL) {
                alertDot = View(this)
                alertDot.background = rounded(Palette.RED, 6, Color.argb(255, 21, 22, 50), 2)
                alertDot.visibility = View.GONE
                val dl = FrameLayout.LayoutParams(dp(12), dp(12))
                dl.gravity = Gravity.TOP or Gravity.END
                dl.topMargin = dp(9)
                dl.rightMargin = dp(9)
                tile.addView(alertDot, dl)
            }
            styleTile(tile, false)
            val tp = LinearLayout.LayoutParams(dp(54), dp(54))
            tp.gravity = Gravity.CENTER_HORIZONTAL
            item.addView(tile, tp)

            val text = label(names[i], 11f, Palette.MUTED, true)
            text.gravity = Gravity.CENTER
            item.addView(text, vlp(5))

            val under = View(this)
            under.background = rounded(Palette.ACCENT2, 2)
            under.visibility = View.INVISIBLE
            val up = LinearLayout.LayoutParams(dp(18), dp(3))
            up.gravity = Gravity.CENTER_HORIZONTAL
            up.topMargin = dp(3)
            item.addView(under, up)

            item.setOnClickListener { showPage(tabPages[i]) }
            tabs.add(item)
            tabIcons.add(icon)
            tabLabels.add(text)
            tabTiles.add(tile)
            tabUnders.add(under)
            bar.addView(item, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        return bar
    }

    /** Les blocs d'une page apparaissent l'un après l'autre (léger glissement + fondu). */
    private fun cascade(page: View) {
        val content = (page as? ScrollView)?.getChildAt(0) as? ViewGroup ?: return
        for (i in 0 until content.childCount) {
            val v = content.getChildAt(i)
            v.animate().cancel()
            v.alpha = 0f
            v.translationY = dp(18).toFloat()
            v.animate().alpha(1f).translationY(0f)
                .setStartDelay(45L * Math.min(i, 7)).setDuration(340)
                .setInterpolator(DecelerateInterpolator(1.4f)).start()
        }
    }

    private fun showPage(index: Int) {
        currentPage = index
        for (k in pages.indices) {
            val on = k == index
            if (on && pages[k].visibility != View.VISIBLE) {
                pages[k].alpha = 0f
                pages[k].translationY = dp(12).toFloat()
                pages[k].visibility = View.VISIBLE
                pages[k].animate().alpha(1f).translationY(0f).setDuration(240).start()
                if (k == PAGE_HOME || k == PAGE_PROFILE || k == PAGE_ALERTS) cascade(pages[k])
            } else if (!on) {
                pages[k].visibility = View.GONE
            }
        }
        // Les pages ouvertes depuis le Profil gardent l'onglet Profil allumé
        var activeTab = tabPages.indexOf(index)
        if (activeTab < 0 && (index == PAGE_SSH || index == PAGE_SETTINGS)) activeTab = tabPages.indexOf(PAGE_PROFILE)
        for (k in tabs.indices) {
            val on = k == activeTab
            tabLabels[k].setTextColor(if (on) Palette.TEXT else Palette.MUTED)
            tabIcons[k].setActive(on)
            styleTile(tabTiles[k], on)
            tabUnders[k].visibility = if (on) View.VISIBLE else View.INVISIBLE
        }
        topTitle.text = when (index) {
            PAGE_SETTINGS -> I18n.t("PARAMÈTRES", "SETTINGS")
            PAGE_SSH -> I18n.t("ACCÈS SSH", "SSH ACCESS")
            PAGE_ALERTS -> I18n.t("ALERTES", "ALERTS")
            PAGE_LOGS -> I18n.t("HISTORIQUE", "HISTORY")
            else -> "SHIFU VPN"
        }
        renderVisiblePage()
        if (index == PAGE_ALERTS) renderAlerts()
        if (index == PAGE_LOGS) renderHistory(true)
    }

    // ----- Lignes de menu -----

    private fun menuItem(
        kind: IconKind,
        title: String,
        subtitle: String,
        accent: Int,
        onClick: () -> Unit
    ): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(16), dp(14), dp(16), dp(14))
        styleMenu(r, accent, false)

        r.addView(iconBox(kind, accent), LinearLayout.LayoutParams(dp(44), dp(44)))

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        texts.addView(label(title, 15f, Palette.TEXT, true))
        if (subtitle.isNotEmpty()) {
            texts.addView(label(subtitle, 12f, Palette.MUTED))
        }
        val tp = LinearLayout.LayoutParams(0, WRAP, 1f)
        tp.leftMargin = dp(14)
        r.addView(texts, tp)

        val chev = IconView(this, IconKind.CHEVRON)
        chev.tint = Palette.MUTED
        r.addView(chev, LinearLayout.LayoutParams(dp(18), dp(18)))

        r.setOnClickListener { onClick() }
        return r
    }

    private fun openWhatsApp(message: String?) {
        var url = "https://wa.me/" + AppConfig.WHATSAPP_NUMBER
        if (message != null) {
            url += "?text=" + URLEncoder.encode(message, "UTF-8")
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            toast("WhatsApp est indisponible sur cet appareil")
        }
    }

    // ----- Accueil -----

    private fun statCard(title: String, value: TextView, tint: Int): LinearLayout {
        val c = card()
        c.addView(label(title, 12f, tint, true))
        value.textSize = 20f
        c.addView(value, vlp(4))
        return c
    }

    private fun buildHome(): LinearLayout {
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL

        val greet = label("BIENVENUE", 11f, Palette.MUTED, true)
        greet.letterSpacing = 0.2f
        p.addView(greet, vlp(0))
        greetName = label("—", 22f, Palette.TEXT, true)
        greetName.textSize = 26f
        greetName.setSingleLine(true)
        greetName.ellipsize = android.text.TextUtils.TruncateAt.END
        p.addView(greetName, vlp(2))

        // Zone de connexion : grand bouton rond « Connecter », texte d'action et durée de connexion
        val hero = LinearLayout(this)
        hero.orientation = LinearLayout.VERTICAL
        hero.gravity = Gravity.CENTER_HORIZONTAL

        profileChip = label("● SHIFU", 12f, Palette.TEXT, true)
        profileChip.gravity = Gravity.CENTER
        profileChip.setPadding(dp(16), dp(6), dp(16), dp(6))
        profileChip.letterSpacing = 0.06f
        profileChip.background = neon(16, glassTop, glassBottom, Palette.ACCENT, Palette.ACCENT2, Palette.ACCENT)
        val chipParams = LinearLayout.LayoutParams(WRAP, WRAP)
        chipParams.gravity = Gravity.CENTER_HORIZONTAL
        hero.addView(profileChip, chipParams)

        connectButton = ConnectButton(this)
        connectButton.caption = I18n.t("Connecter", "Connect")
        val bp = LinearLayout.LayoutParams(dp(290), dp(290))
        bp.gravity = Gravity.CENTER_HORIZONTAL
        bp.topMargin = dp(2)
        connectButton.setOnClickListener { onConnectClicked() }
        hero.addView(connectButton, bp)

        stateText = label(I18n.t("Appuyez pour vous connecter", "Tap to connect"), 20f, Palette.TEXT, true)
        stateText.gravity = Gravity.CENTER
        hero.addView(stateText, vlp(0))

        // Durée de connexion
        val timeRow = LinearLayout(this)
        timeRow.orientation = LinearLayout.HORIZONTAL
        timeRow.gravity = Gravity.CENTER
        timeRow.setPadding(dp(20), dp(14), dp(20), dp(14))
        timeRow.background = rounded(Palette.CARD, 18, Palette.STROKE, 1)
        val timeIcon = IconView(this, IconKind.CLOCK)
        timeIcon.tint = Palette.MUTED
        timeRow.addView(timeIcon, LinearLayout.LayoutParams(dp(20), dp(20)))
        val timeLabel = label(I18n.t("Durée de connexion", "Connection time"), 14f, Palette.MUTED)
        val tll = LinearLayout.LayoutParams(WRAP, WRAP)
        tll.leftMargin = dp(10)
        timeRow.addView(timeLabel, tll)

        timerText = label("00:00:00", 22f, Palette.TEXT, true)
        timerText.typeface = Fonts.bold
        timerText.fontFeatureSettings = "tnum"
        timerText.letterSpacing = 0.04f
        val ttl = LinearLayout.LayoutParams(WRAP, WRAP)
        ttl.leftMargin = dp(14)
        timeRow.addView(timerText, ttl)
        hero.addView(timeRow, vlp(18))

        protectPill = label(I18n.t("● Non protégé", "● Unprotected"), 12f, Palette.MUTED, true)
        protectPill.gravity = Gravity.CENTER
        protectPill.setPadding(dp(14), dp(5), dp(14), dp(5))
        stylePill(protectPill, Palette.MUTED)
        val ppl = LinearLayout.LayoutParams(WRAP, WRAP)
        ppl.gravity = Gravity.CENTER_HORIZONTAL
        ppl.topMargin = dp(12)
        hero.addView(protectPill, ppl)
        p.addView(hero, vlp(12))

        // Statistiques : ping en direct
        val statsTitle = label("STATISTIQUES", 11f, Palette.ACCENT2, true)
        statsTitle.letterSpacing = 0.2f
        p.addView(statsTitle, vlp(18))

        val pingCard = card()
        val pingRow = LinearLayout(this)
        pingRow.orientation = LinearLayout.HORIZONTAL
        pingRow.gravity = Gravity.CENTER_VERTICAL

        val pingLeft = LinearLayout(this)
        pingLeft.orientation = LinearLayout.VERTICAL
        val pingLabel = label("PING", 11f, Palette.MUTED, true)
        pingLabel.letterSpacing = 0.18f
        val pingHead = LinearLayout(this)
        pingHead.orientation = LinearLayout.HORIZONTAL
        pingHead.gravity = Gravity.CENTER_VERTICAL
        pingHead.addView(pingLabel)
        pingLive = PulseDotView(this)
        val liveLp = LinearLayout.LayoutParams(dp(24), dp(24))
        liveLp.leftMargin = dp(4)
        pingHead.addView(pingLive, liveLp)
        val liveTxt = label("EN DIRECT", 9.5f, Palette.MUTED, true)
        liveTxt.letterSpacing = 0.14f
        pingHead.addView(liveTxt, LinearLayout.LayoutParams(WRAP, WRAP).also { it.leftMargin = dp(5) })
        pingLeft.addView(pingHead)
        pingText = label("—", 32f, Palette.TEXT, true)
        pingLeft.addView(pingText, vlp(2))
        pingRow.addView(pingLeft, LinearLayout.LayoutParams(0, WRAP, 1f))

        val pingRight = LinearLayout(this)
        pingRight.orientation = LinearLayout.VERTICAL
        pingRight.gravity = Gravity.END
        pingQuality = label("En attente", 13f, Palette.MUTED, true)
        pingQuality.gravity = Gravity.END
        pingRight.addView(pingQuality)
        pingRange = label("min – • moy – • max –", 11f, Palette.MUTED)
        pingRange.gravity = Gravity.END
        pingRight.addView(pingRange, vlp(4))
        pingRow.addView(pingRight, LinearLayout.LayoutParams(WRAP, WRAP))
        pingCard.addView(pingRow)

        pingMeter = PingMeterView(this)
        pingCard.addView(pingMeter, LinearLayout.LayoutParams(MATCH, dp(34)).also { it.topMargin = dp(12) })

        pingGraph = SparkView(this)
        pingGraph.colorA = Palette.ACCENT2
        pingCard.addView(pingGraph, LinearLayout.LayoutParams(MATCH, dp(72)).also { it.topMargin = dp(10) })
        p.addView(pingCard, vlp(8))

        // Débit en direct : deux tuiles avec jauge animée et total de la session
        speedDownText = label("—", 24f, Palette.TEXT, true)
        speedUpText = label("—", 24f, Palette.TEXT, true)
        speedDownBar = RoundedBar(this)
        speedUpBar = RoundedBar(this)
        speedDownTotal = label("Total 0 o", 11f, Palette.MUTED)
        speedUpTotal = label("Total 0 o", 11f, Palette.MUTED)
        val speedRow = LinearLayout(this)
        speedRow.orientation = LinearLayout.HORIZONTAL
        speedRow.addView(
            speedTile("↓", "RÉCEPTION", Palette.ACCENT2, speedDownText, speedDownBar, speedDownTotal),
            LinearLayout.LayoutParams(0, WRAP, 1f).also { it.rightMargin = dp(6) }
        )
        speedRow.addView(
            speedTile("↑", "ENVOI", Palette.ACCENT, speedUpText, speedUpBar, speedUpTotal),
            LinearLayout.LayoutParams(0, WRAP, 1f).also { it.leftMargin = dp(6) }
        )
        p.addView(speedRow, vlp(8))

        // Totaux de la session (gardés pour la page Profil, non affichés ici)
        downText = valueText("—")
        upText = valueText("—")
        pSessionState = valueText("Déconnecté")
        pSessionTime = valueText("00:00:00")
        pSessionData = valueText("—")

        // Carte forfait : gros volume restant + anneau de consommation
        val planCard = card()
        val planHead = LinearLayout(this)
        planHead.orientation = LinearLayout.HORIZONTAL
        planHead.gravity = Gravity.CENTER_VERTICAL
        val planTitle = label("VOTRE FORFAIT", 11f, Palette.ACCENT2, true)
        planTitle.letterSpacing = 0.14f
        planHead.addView(planTitle, LinearLayout.LayoutParams(0, WRAP, 1f))
        homePlan = label("—", 12f, Palette.TEXT, true)
        homePlan.setSingleLine(true)
        homePlan.ellipsize = android.text.TextUtils.TruncateAt.END
        homePlan.maxWidth = dp(190)
        homePlan.setPadding(dp(10), dp(4), dp(10), dp(4))
        homePlan.background = rounded(withAlpha(Palette.ACCENT, 30), 12, withAlpha(Palette.ACCENT, 130), 1)
        planHead.addView(homePlan, LinearLayout.LayoutParams(WRAP, WRAP))
        planCard.addView(planHead)

        val gigaRow = LinearLayout(this)
        gigaRow.orientation = LinearLayout.HORIZONTAL
        gigaRow.gravity = Gravity.CENTER_VERTICAL
        val gigaLeft = LinearLayout(this)
        gigaLeft.orientation = LinearLayout.VERTICAL
        homeBig = label("—", 38f, Palette.TEXT, true)
        gigaLeft.addView(homeBig)
        gigaLeft.addView(label("Restant", 13f, Palette.MUTED), vlp(0))
        gigaRow.addView(gigaLeft, LinearLayout.LayoutParams(0, WRAP, 1f))
        homeRing = RingView(this)
        homeRing.colorA = Palette.ACCENT
        homeRing.colorB = Palette.ACCENT2
        gigaRow.addView(homeRing, LinearLayout.LayoutParams(dp(92), dp(92)))
        planCard.addView(gigaRow, vlp(10))
        val gigaCap = label("Consommé", 11f, Palette.MUTED)
        gigaCap.gravity = Gravity.END
        planCard.addView(gigaCap, vlp(0))

        homeBar = RoundedBar(this)
        val barParams = LinearLayout.LayoutParams(MATCH, dp(8))
        barParams.topMargin = dp(10)
        planCard.addView(homeBar, barParams)
        homeHint = label("", 13f, Palette.MUTED)
        planCard.addView(homeHint, vlp(8))
        p.addView(planCard, vlp(8))

        return p
    }

    // ----- Statistiques en direct -----

    private fun push(list: ArrayList<Float>, v: Float) {
        list.add(v)
        while (list.size > SparkView.POINTS) list.removeAt(0)
    }

    private fun formatSpeed(bytesPerSec: Float): String = when {
        bytesPerSec < 1024f -> String.format("%.0f o/s", bytesPerSec)
        bytesPerSec < 1024f * 1024f -> String.format("%.1f Ko/s", bytesPerSec / 1024f)
        else -> String.format("%.2f Mo/s", bytesPerSec / (1024f * 1024f))
    }

    private fun speedTile(arrow: String, title: String, color: Int, value: TextView, bar: RoundedBar, total: TextView): LinearLayout {
        val t = card()
        t.setPadding(dp(16), dp(16), dp(16), dp(16))
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val badge = label(arrow, 16f, color, true)
        badge.gravity = Gravity.CENTER
        badge.background = rounded(withAlpha(color, 34), 12, withAlpha(color, 120), 1)
        head.addView(badge, LinearLayout.LayoutParams(dp(32), dp(32)))
        val name = label(title, 11f, color, true)
        name.letterSpacing = 0.14f
        head.addView(name, LinearLayout.LayoutParams(WRAP, WRAP).also { it.leftMargin = dp(10) })
        t.addView(head)
        value.setSingleLine(true)
        t.addView(value, vlp(14))
        bar.barColor = color
        t.addView(bar, LinearLayout.LayoutParams(MATCH, dp(6)).also { it.topMargin = dp(10) })
        t.addView(total, vlp(8))
        return t
    }

    /** Débit -> pourcentage de jauge (échelle logarithmique : 20 Mo/s = jauge pleine). */
    private fun ratePercent(bytesPerSec: Float): Int {
        if (bytesPerSec <= 0f) return 0
        val p = Math.log(1.0 + bytesPerSec / 1024.0) / Math.log(1.0 + 20480.0) * 100.0
        return p.toInt().coerceIn(0, 100)
    }

    private fun animateBar(bar: RoundedBar, target: Int) {
        val from = bar.percent
        if (from == target) return
        val a = ValueAnimator.ofInt(from, target)
        a.duration = 450
        a.interpolator = DecelerateInterpolator()
        a.addUpdateListener { bar.percent = it.animatedValue as Int }
        a.start()
    }

    private fun resetStats() {
        pingHistory.clear()
        lastSampleAt = 0L
        lastPingAt = 0L
        pingText.text = "—"
        pingText.setTextColor(Palette.TEXT)
        pingQuality.text = "En attente"
        pingQuality.setTextColor(Palette.MUTED)
        pingRange.text = "min – • moy – • max –"
        speedDownText.text = "—"
        speedUpText.text = "—"
        speedDownTotal.text = "Total 0 o"
        speedUpTotal.text = "Total 0 o"
        speedDownBar.percent = 0
        speedUpBar.percent = 0
        pingLive.dotColor = Palette.MUTED
        pingMeter.reset()
        pingAnim?.cancel()
        shownPing = 0
        pingShownColor = Color.WHITE
        pingGraph.colorA = Palette.ACCENT2
        pingGraph.setData(pingHistory)
    }

    /** Appelé chaque seconde : calcule le débit, lance un ping toutes les PING_INTERVAL_MS. */
    private fun updateStats() {
        if (VpnState.status != VpnStatus.CONNECTED) {
            if (pingHistory.isNotEmpty() || lastSampleAt != 0L) resetStats()
            return
        }

        val now = SystemClock.elapsedRealtime()
        val down = VpnState.sessionDown
        val up = VpnState.sessionUp

        if (lastSampleAt == 0L) {
            lastDown = down
            lastUp = up
            lastSampleAt = now
        } else {
            val dt = (now - lastSampleAt) / 1000f
            if (dt >= 0.9f) {
                val dd = Math.max(0L, down - lastDown) / dt
                val uu = Math.max(0L, up - lastUp) / dt
                lastDown = down
                lastUp = up
                lastSampleAt = now
                speedDownText.text = formatSpeed(dd)
                speedUpText.text = formatSpeed(uu)
                animateBar(speedDownBar, ratePercent(dd))
                animateBar(speedUpBar, ratePercent(uu))
                speedDownTotal.text = "Total " + formatBytes(down)
                speedUpTotal.text = "Total " + formatBytes(up)
            }
        }

        if (!pinging && now - lastPingAt >= PING_INTERVAL_MS) {
            lastPingAt = now
            pinging = true
            Thread {
                val ms = SpectreVpnService.instance?.probe() ?: -1L
                handler.post {
                    pinging = false
                    onPingResult(ms)
                }
            }.start()
        }
    }

    /** Le chiffre du ping « compte » jusqu'à la nouvelle valeur et change de couleur en douceur. */
    private fun animatePingValue(ms: Int, color: Int) {
        pingAnim?.cancel()
        val fromV = shownPing
        val fromC = pingShownColor
        val ev = android.animation.ArgbEvaluator()
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 650
        a.interpolator = DecelerateInterpolator()
        a.addUpdateListener {
            val f = it.animatedValue as Float
            val v = (fromV + (ms - fromV) * f).toInt()
            pingText.text = "$v ms"
            pingText.setTextColor(ev.evaluate(f, fromC, color) as Int)
        }
        pingAnim = a
        a.start()
        shownPing = ms
        pingShownColor = color

        // Petit rebond du chiffre
        pingText.animate().cancel()
        pingText.pivotX = 0f
        pingText.pivotY = pingText.height / 2f
        pingText.scaleX = 1.14f
        pingText.scaleY = 1.14f
        pingText.animate().scaleX(1f).scaleY(1f).setDuration(450).setInterpolator(OvershootInterpolator()).start()
    }

    private fun onPingResult(ms: Long) {
        if (VpnState.status != VpnStatus.CONNECTED) return
        push(pingHistory, if (ms > 0L) ms.toFloat() else -1f)

        // Onde sonar à chaque mesure
        pingLive.ping()
        if (ms > 0L) {
            val (qLabel, qColor) = when {
                ms < 100L -> Pair("Excellent", Palette.GREEN)
                ms < 200L -> Pair("Bon", Palette.GREEN)
                ms < 350L -> Pair("Moyen", Palette.ORANGE)
                else -> Pair("Lent", Palette.RED)
            }
            animatePingValue(ms.toInt(), qColor)
            pingLive.dotColor = qColor
            pingMeter.setPing(ms.toInt())
            pingGraph.colorA = qColor
            if (pingQuality.text.toString() != qLabel) {
                pingQuality.text = qLabel
                popIn(pingQuality)
            }
            pingQuality.setTextColor(qColor)
        } else {
            pingAnim?.cancel()
            shownPing = 0
            pingShownColor = Palette.MUTED
            pingText.text = "—"
            pingText.setTextColor(Palette.MUTED)
            pingLive.dotColor = Palette.RED
            pingMeter.reset()
            pingQuality.text = "Pas de réponse"
            pingQuality.setTextColor(Palette.RED)
        }

        val valid = pingHistory.filter { it > 0f }
        if (valid.isNotEmpty()) {
            val mn = valid.min()!!.toInt()
            val mx = valid.max()!!.toInt()
            val avg = (valid.sum() / valid.size).toInt()
            pingRange.text = "min $mn • moy $avg • max $mx"
        }
        pingGraph.setData(pingHistory)
    }

    private fun setGiga(big: String, percent: Int, ringText: String) {
        homeBig.text = big
        homeRing.percent = percent
        homeRing.centerText = ringText
    }

    private fun initials(name: String): String {
        val parts = name.trim().split(" ").filter { it.isNotEmpty() }
        return when {
            parts.isEmpty() -> "?"
            parts.size == 1 -> parts[0].substring(0, 1).toUpperCase()
            else -> (parts[0].substring(0, 1) + parts[1].substring(0, 1)).toUpperCase()
        }
    }

    // ----- Profil -----

    private fun settingsRow(kind: IconKind, accent: Int, title: String, value: String?, onClick: () -> Unit): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(4), dp(13), dp(4), dp(13))
        r.addView(iconBox(kind, accent), LinearLayout.LayoutParams(dp(44), dp(44)))
        val t = label(title, 15f, Palette.TEXT, true)
        val tp = LinearLayout.LayoutParams(0, WRAP, 1f)
        tp.leftMargin = dp(14)
        r.addView(t, tp)
        if (value != null) {
            r.addView(label(value, 12f, Palette.MUTED), LinearLayout.LayoutParams(WRAP, WRAP).also { it.rightMargin = dp(8) })
        }
        val chev = IconView(this, IconKind.CHEVRON)
        chev.tint = Palette.MUTED
        r.addView(chev, LinearLayout.LayoutParams(dp(18), dp(18)))
        r.setOnClickListener { onClick() }
        return r
    }

    private fun thinDivider(): View {
        val v = View(this)
        v.setBackgroundColor(withAlpha(Palette.STROKE, 200))
        return v
    }

    private fun showDevices() {
        val model = (android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL).trim()
        val id = AccountManager.deviceId(this)
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Appareils autorisés")
            .setMessage("1 appareil\n\n• " + model + " (cet appareil)\n  ID : " + id.take(8) + "…")
            .setPositiveButton("OK", null)
            .show()
    }

    private fun buildProfile(): LinearLayout {
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL

        // En-tête : avatar à initiales, nom, statut
        val head = card()
        head.setOnClickListener { showPage(PAGE_SSH) }
        val hr = LinearLayout(this)
        hr.orientation = LinearLayout.HORIZONTAL
        hr.gravity = Gravity.CENTER_VERTICAL

        profAvatar = label("?", 24f, Palette.onAccent(Palette.ACCENT), true)
        profAvatar.gravity = Gravity.CENTER
        profAvatar.background = gradientTile(20)
        hr.addView(profAvatar, LinearLayout.LayoutParams(dp(66), dp(66)))

        val names = LinearLayout(this)
        names.orientation = LinearLayout.VERTICAL
        profName = label("—", 20f, Palette.TEXT, true)
        profName.setSingleLine(true)
        profName.ellipsize = android.text.TextUtils.TruncateAt.END
        names.addView(profName)
        profBadge = label("● Inactif", 11f, Palette.MUTED, true)
        profBadge.setPadding(dp(12), dp(5), dp(12), dp(5))
        profBadge.background = rounded(withAlpha(Palette.MUTED, 40), 14, Palette.MUTED, 1)
        names.addView(profBadge, LinearLayout.LayoutParams(WRAP, WRAP).also { it.topMargin = dp(8) })
        val np = LinearLayout.LayoutParams(0, WRAP, 1f)
        np.leftMargin = dp(16)
        hr.addView(names, np)

        val headChev = IconView(this, IconKind.CHEVRON)
        headChev.tint = Palette.MUTED
        hr.addView(headChev, LinearLayout.LayoutParams(dp(20), dp(20)))
        head.addView(hr)
        profSub = label("Aucun accès enregistré", 12f, Palette.MUTED)
        head.addView(profSub, vlp(10))
        p.addView(head, vlp(0))

        // Activation (visible tant qu'aucune clé n'est enregistrée)
        profActivate = card()
        profActivate.addView(label(I18n.t("Activez votre accès", "Activate your access"), 16f, Palette.TEXT, true))
        profActivate.addView(label(I18n.t("Collez la clé SHIFU reçue de l'administrateur pour débloquer votre forfait.", "Paste the SHIFU key received from the administrator to unlock your plan."), 13f, Palette.MUTED), vlp(4))
        val act = button(I18n.t("Coller ma clé SHIFU", "Paste my SHIFU key"), Palette.ACCENT)
        act.setOnClickListener { showSshKeyDialog() }
        profActivate.addView(act, vlp(12))
        p.addView(profActivate, vlp(12))

        // Expiration de l'appareil
        val dev = card()
        dev.addView(label(I18n.t("Expiration de l'appareil", "Device expiration"), 12f, Palette.MUTED))
        profDeviceExp = label("—", 22f, Palette.TEXT, true)
        dev.addView(profDeviceExp, vlp(6))
        profDeviceDays = label("", 12f, Palette.ACCENT2)
        dev.addView(profDeviceDays, vlp(2))
        p.addView(dev, vlp(12))

        // Votre forfait : Total / Utilisé / Restant
        val plan = card()
        val ph = LinearLayout(this)
        ph.orientation = LinearLayout.HORIZONTAL
        ph.gravity = Gravity.CENTER_VERTICAL
        val phIcon = IconView(this, IconKind.SHIELD)
        phIcon.tint = Palette.ACCENT
        ph.addView(phIcon, LinearLayout.LayoutParams(dp(20), dp(20)))
        val phText = label("VOTRE FORFAIT", 11f, Palette.MUTED, true)
        phText.letterSpacing = 0.14f
        ph.addView(phText, LinearLayout.LayoutParams(WRAP, WRAP).also { it.leftMargin = dp(8) })
        plan.addView(ph)

        profTotal = label("—", 20f, Palette.TEXT, true)
        profUsed = label("—", 20f, Palette.TEXT, true)
        profRemain = label("—", 20f, Palette.ACCENT, true)
        val stats = LinearLayout(this)
        stats.orientation = LinearLayout.HORIZONTAL
        val cols = arrayOf(Pair(profTotal, "Total"), Pair(profUsed, "Utilisé"), Pair(profRemain, "Restant"))
        for (c in cols) {
            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            col.gravity = Gravity.CENTER_HORIZONTAL
            c.first.gravity = Gravity.CENTER
            col.addView(c.first)
            val cl = label(c.second, 12f, Palette.MUTED)
            cl.gravity = Gravity.CENTER
            col.addView(cl, vlp(2))
            stats.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        plan.addView(stats, vlp(16))

        profBar = RoundedBar(this)
        plan.addView(profBar, LinearLayout.LayoutParams(MATCH, dp(8)).also { it.topMargin = dp(14) })

        val exp = LinearLayout(this)
        exp.orientation = LinearLayout.HORIZONTAL
        exp.gravity = Gravity.CENTER_VERTICAL
        val expIcon = IconView(this, IconKind.CALENDAR)
        expIcon.tint = Palette.MUTED
        exp.addView(expIcon, LinearLayout.LayoutParams(dp(18), dp(18)))
        profPlanExp = label("—", 12f, Palette.MUTED)
        exp.addView(profPlanExp, LinearLayout.LayoutParams(WRAP, WRAP).also { it.leftMargin = dp(8) })
        plan.addView(exp, vlp(12))
        p.addView(plan, vlp(12))

        // Liste de réglages
        val rows = card()
        rows.setPadding(dp(14), dp(6), dp(14), dp(6))
        rows.addView(settingsRow(IconKind.USER, Palette.ACCENT2, I18n.t("Informations personnelles", "Personal information"), null) { showPage(PAGE_SSH) })
        rows.addView(thinDivider(), LinearLayout.LayoutParams(MATCH, dp(1)))
        rows.addView(settingsRow(IconKind.PHONE, Palette.ACCENT2, I18n.t("Appareils autorisés", "Authorized devices"), I18n.t("1 appareil", "1 device")) { showDevices() })
        rows.addView(thinDivider(), LinearLayout.LayoutParams(MATCH, dp(1)))
        rows.addView(settingsRow(IconKind.SHIELD, Palette.ACCENT, I18n.t("Sécurité & Connexion", "Security & Connection"), null) { showPage(PAGE_SETTINGS) })
        rows.addView(thinDivider(), LinearLayout.LayoutParams(MATCH, dp(1)))
        rows.addView(settingsRow(IconKind.BELL, Palette.ORANGE, I18n.t("Notifications", "Notifications"), null) { showPage(PAGE_ALERTS) })
        rows.addView(thinDivider(), LinearLayout.LayoutParams(MATCH, dp(1)))
        rows.addView(settingsRow(IconKind.GEAR, Palette.ACCENT2, I18n.t("Langue", "Language"), I18n.t("Français / English", "Français / English")) { switchLanguage() })
        rows.addView(thinDivider(), LinearLayout.LayoutParams(MATCH, dp(1)))
        rows.addView(settingsRow(IconKind.GEAR, Palette.ACCENT, I18n.t("Thème / Couleur", "Theme / Color"), I18n.t("Par défaut / Claire", "Default / Light")) { changeTheme() })
        p.addView(rows, vlp(12))

        return p
    }

    private fun renderProfile() {
        val pr = sshProfile
        if (pr == null) {
            profAvatar.text = "?"
            profName.text = "Accès non activé"
            profBadge.text = "● Inactif"
            profBadge.setTextColor(Palette.MUTED)
            profBadge.background = rounded(withAlpha(Palette.MUTED, 40), 14, Palette.MUTED, 1)
            profSub.text = I18n.t("Aucune clé SHIFU enregistrée", "No SHIFU key registered")
            profActivate.visibility = View.VISIBLE
            profDeviceExp.text = "—"
            profDeviceDays.text = ""
            profTotal.text = "—"
            profUsed.text = "—"
            profRemain.text = "—"
            profBar.percent = 0
            profPlanExp.text = "Aucun forfait actif"
            return
        }

        profActivate.visibility = View.GONE
        val name = if (pr.label.isNotEmpty()) pr.label else "Accès SSH"
        val used = sshUsedTotal()
        val remaining = if (pr.unlimited) 0L else Math.max(0L, pr.quotaBytes - used)
        val days = pr.daysLeft(HostManager.serverNow(this))
        val active = !sshLimitReached()
        val badgeColor = if (active) Palette.GREEN else Palette.RED

        profAvatar.text = initials(name)
        profName.text = name
        profBadge.text = if (active) "● Actif" else "● Terminé"
        profBadge.setTextColor(badgeColor)
        profBadge.background = rounded(withAlpha(badgeColor, 40), 14, badgeColor, 1)
        profSub.text = "Forfait " + pr.plan
        profDeviceExp.text = pr.expirationText().take(10)
        profDeviceDays.text = "$days jour(s) restant(s)"
        profTotal.text = if (pr.unlimited) "Illimité" else formatBytes(pr.quotaBytes)
        profUsed.text = formatBytes(used)
        profRemain.text = if (pr.unlimited) "Illimité" else formatBytes(remaining)
        profRemain.setTextColor(if (!pr.unlimited && remaining <= 0L) Palette.RED else Palette.ACCENT)
        if (pr.unlimited) {
            profBar.percent = 0
        } else {
            val percent = ((used * 100L) / pr.quotaBytes).toInt().coerceIn(0, 100)
            profBar.percent = percent
            profBar.barColor = when {
                percent >= 90 -> Palette.RED
                percent >= 70 -> Palette.ORANGE
                else -> Palette.GREEN
            }
        }
        profPlanExp.text = "Forfait valable jusqu'au " + pr.expirationText()
    }

    // ----- Alertes -----

    private fun buildAlerts(): LinearLayout {
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL
        val top = label("NOTIFICATIONS", 11f, Palette.ACCENT2, true)
        top.letterSpacing = 0.2f
        p.addView(top, vlp(0))
        p.addView(label("Alertes", 24f, Palette.TEXT, true), vlp(2))
        p.addView(label(I18n.t("État de votre forfait et de la protection", "Status of your plan and protection"), 12f, Palette.MUTED), vlp(2))
        alertsBox = LinearLayout(this)
        alertsBox.orientation = LinearLayout.VERTICAL
        p.addView(alertsBox, vlp(14))
        return p
    }

    private fun alertCard(kind: IconKind, color: Int, title: String, text: String): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.HORIZONTAL
        c.gravity = Gravity.CENTER_VERTICAL
        c.setPadding(dp(16), dp(16), dp(16), dp(16))
        c.background = neon(18, glassTop, glassBottom, withAlpha(color, 140), withAlpha(Palette.STROKE, 255), color, 4)
        c.addView(iconBox(kind, color), LinearLayout.LayoutParams(dp(44), dp(44)))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(label(title, 15f, Palette.TEXT, true))
        col.addView(label(text, 13f, Palette.MUTED), vlp(2))
        val cp = LinearLayout.LayoutParams(0, WRAP, 1f)
        cp.leftMargin = dp(14)
        c.addView(col, cp)
        return c
    }

    private var alertsSignature = ""

    /** Alertes calculées sur l'état local : protection, expiration, consommation. */
    private fun renderAlerts() {
        val items = ArrayList<Array<Any>>()
        var warnings = 0

        fun add(kind: IconKind, color: Int, title: String, text: String, warn: Boolean) {
            items.add(arrayOf<Any>(kind, color, title, text))
            if (warn) warnings++
        }

        val pr = sshProfile
        if (VpnState.status == VpnStatus.CONNECTED) {
            add(IconKind.SHIELD, Palette.GREEN, "Protection active", "Votre connexion est protégée.", false)
        }
        if (pr == null) {
            add(IconKind.KEY, Palette.ACCENT2, I18n.t("Accès non activé", "Access not activated"), I18n.t("Collez votre clé SHIFU pour commencer.", "Paste your SHIFU key to get started."), true)
        } else if (sshLimitReached()) {
            add(IconKind.WARN, Palette.RED, "Forfait terminé", "Votre quota ou votre durée est atteint. Mettez à jour avec une nouvelle clé.", true)
        } else {
            val days = pr.daysLeft(HostManager.serverNow(this))
            if (days <= 7) {
                add(IconKind.CALENDAR, Palette.ORANGE, "Expiration proche", "$days jour(s) restant(s) avant la fin de votre forfait.", true)
            }
            if (!pr.unlimited) {
                val percent = ((sshUsedTotal() * 100L) / pr.quotaBytes).toInt().coerceIn(0, 100)
                if (percent >= 90) {
                    add(IconKind.WARN, Palette.RED, "Données presque épuisées", "$percent % de votre forfait est consommé.", true)
                } else if (percent >= 70) {
                    add(IconKind.BARS, Palette.ORANGE, "Consommation élevée", "$percent % de votre forfait est consommé.", true)
                }
            }
        }
        if (items.isEmpty()) {
            add(IconKind.CHECK, Palette.GREEN, "Tout est en ordre", "Aucune alerte pour le moment.", false)
        }

        alertDot.visibility = if (warnings > 0) View.VISIBLE else View.GONE

        // Reconstruit la liste seulement si elle a changé (évite de la faire clignoter chaque seconde)
        var sig = ""
        for (it in items) sig += it[2].toString() + "|" + it[3].toString() + ";"
        if (sig == alertsSignature) return
        alertsSignature = sig

        alertsBox.removeAllViews()
        for (i in items.indices) {
            val it = items[i]
            val card = alertCard(it[0] as IconKind, it[1] as Int, it[2].toString(), it[3].toString())
            alertsBox.addView(card, vlp(if (i == 0) 0 else 10))
            card.alpha = 0f
            card.translationY = dp(14).toFloat()
            card.animate().alpha(1f).translationY(0f).setStartDelay(i * 70L).setDuration(300).start()
        }
    }

    // ----- Abonnement -----

    private fun buildPlan(): LinearLayout {
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL

        p.addView(label("Abonnement", 24f, Palette.TEXT, true), vlp(0))

        aStatus = valueText()
        aName = valueText()
        aMatricule = valueText()
        aPlan = valueText()
        aCode = valueText()
        aHost = valueText()
        aValidity = valueText()
        aExpire = valueText()
        aDays = valueText()
        aQuota = valueText()
        aRemaining = valueText()

        val c = card()
        c.addView(label("Détails de l'abonnement", 16f, Palette.TEXT, true))
        c.addView(row("Statut", aStatus), vlp(8))
        c.addView(row("Client", aName), vlp(0))
        c.addView(row("Matricule", aMatricule), vlp(0))
        c.addView(row("Forfait", aPlan), vlp(0))
        c.addView(row("Code", aCode), vlp(0))
        c.addView(row("Serveur", aHost), vlp(0))
        c.addView(row("Validité du serveur", aValidity), vlp(0))
        c.addView(row("Expire le", aExpire), vlp(0))
        c.addView(row("Jours restants", aDays), vlp(0))
        c.addView(row("Quota", aQuota), vlp(0))
        c.addView(row("Données restantes", aRemaining), vlp(0))
        p.addView(c, vlp(16))

        val refresh = button("ACTUALISER", Palette.ACCENT)
        refresh.setOnClickListener { onRefreshClicked() }
        p.addView(refresh, vlp(16))

        return p
    }

    // ----- Historique des sessions -----

    private fun buildLogs(): LinearLayout {
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL

        // Le journal technique n'est plus affiché ; il reste en mémoire pour le support.
        logText = TextView(this)

        val kicker = label("ACTIVITÉ", 11f, Palette.MUTED, true)
        kicker.letterSpacing = 0.2f
        p.addView(kicker, vlp(0))
        p.addView(label("Historique", 28f, Palette.TEXT, true), vlp(2))
        p.addView(label("Vos connexions SHIFU, jour par jour", 13f, Palette.MUTED), vlp(2))

        // Session en cours (visible uniquement quand le VPN est connecté)
        histLive = LinearLayout(this)
        histLive.orientation = LinearLayout.HORIZONTAL
        histLive.gravity = Gravity.CENTER_VERTICAL
        histLive.setPadding(dp(16), dp(14), dp(16), dp(14))
        histLive.background = rounded(withAlpha(Palette.GREEN, 24), 18, withAlpha(Palette.GREEN, 150), 1)
        histLive.visibility = View.GONE
        histLiveDot = View(this)
        histLiveDot.background = rounded(Palette.GREEN, 6)
        histLive.addView(histLiveDot, LinearLayout.LayoutParams(dp(12), dp(12)))
        val liveTexts = LinearLayout(this)
        liveTexts.orientation = LinearLayout.VERTICAL
        liveTexts.addView(label("Session en cours", 15f, Palette.TEXT, true))
        histLiveData = label("↓ 0 o   ↑ 0 o", 12f, Palette.MUTED)
        liveTexts.addView(histLiveData, vlp(2))
        val ltp = LinearLayout.LayoutParams(0, WRAP, 1f)
        ltp.leftMargin = dp(14)
        histLive.addView(liveTexts, ltp)
        histLiveTime = label("00:00:00", 20f, Palette.GREEN, true)
        histLiveTime.typeface = Fonts.mono
        histLive.addView(histLiveTime, LinearLayout.LayoutParams(WRAP, WRAP))
        p.addView(histLive, vlp(16))

        // Résumé
        val summary = card()
        val cols = LinearLayout(this)
        cols.orientation = LinearLayout.HORIZONTAL
        histSessions = label("0", 24f, Palette.TEXT, true)
        histTime = label("0 min", 24f, Palette.TEXT, true)
        histData = label("0 o", 24f, Palette.ACCENT, true)
        val names = arrayOf("Sessions", "Temps connecté", "Données")
        val vals = arrayOf(histSessions, histTime, histData)
        for (i in 0 until 3) {
            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            col.gravity = Gravity.CENTER_HORIZONTAL
            vals[i].setSingleLine(true)
            vals[i].gravity = Gravity.CENTER
            col.addView(vals[i], LinearLayout.LayoutParams(WRAP, WRAP))
            val n = label(names[i], 12f, Palette.MUTED)
            n.gravity = Gravity.CENTER
            col.addView(n, vlp(3))
            cols.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        summary.addView(cols)
        p.addView(summary, vlp(14))

        // 7 derniers jours
        val weekTitle = label("7 DERNIERS JOURS", 11f, Palette.ACCENT2, true)
        weekTitle.letterSpacing = 0.2f
        p.addView(weekTitle, vlp(22))
        val weekCard = card()
        histWeek = WeekBarsView(this)
        weekCard.addView(histWeek, LinearLayout.LayoutParams(MATCH, dp(132)))
        p.addView(weekCard, vlp(8))

        // Sessions regroupées par jour
        val listTitle = label("SESSIONS", 11f, Palette.ACCENT2, true)
        listTitle.letterSpacing = 0.2f
        p.addView(listTitle, vlp(22))
        histList = LinearLayout(this)
        histList.orientation = LinearLayout.VERTICAL
        p.addView(histList, vlp(4))

        histClear = label("Effacer l'historique", 13f, Palette.MUTED, true)
        histClear.gravity = Gravity.CENTER
        histClear.setPadding(dp(16), dp(14), dp(16), dp(14))
        histClear.setOnClickListener { confirmClearHistory() }
        p.addView(histClear, vlp(14))
        return p
    }

    private fun formatDuration(sec: Long): String {
        val s = Math.max(0L, sec)
        return when {
            s < 60L -> "$s s"
            s < 3600L -> (s / 60L).toString() + " min"
            else -> String.format(Locale.FRANCE, "%d h %02d", s / 3600L, (s % 3600L) / 60L)
        }
    }

    private fun dayKey(ms: Long): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(ms))

    private fun dayTitle(ms: Long): String {
        val now = System.currentTimeMillis()
        return when (dayKey(ms)) {
            dayKey(now) -> "AUJOURD'HUI"
            dayKey(now - 86400000L) -> "HIER"
            else -> SimpleDateFormat("EEEE d MMMM", Locale.FRANCE).format(Date(ms)).toUpperCase()
        }
    }

    private fun endLabel(reason: String): Pair<String, Int> =
        if (reason == "manual") Pair("Déconnexion", Palette.MUTED)
        else Pair(SpectreApi.errorMessage(reason), Palette.ORANGE)

    private fun sessionRow(e: SessionEntry): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(2), dp(12), dp(2), dp(12))
        r.addView(iconBox(IconKind.SHIELD, Palette.ACCENT), LinearLayout.LayoutParams(dp(44), dp(44)))

        val hm = SimpleDateFormat("HH:mm", Locale.FRANCE)
        val mid = LinearLayout(this)
        mid.orientation = LinearLayout.VERTICAL
        val range = hm.format(Date(e.startedAt)) + " – " + hm.format(Date(e.startedAt + e.durationSec * 1000L))
        mid.addView(label(range, 15f, Palette.TEXT, true))
        mid.addView(label("↓ " + formatBytes(e.downBytes) + "    ↑ " + formatBytes(e.upBytes), 12f, Palette.MUTED), vlp(3))
        val mp = LinearLayout.LayoutParams(0, WRAP, 1f)
        mp.leftMargin = dp(14)
        r.addView(mid, mp)

        val right = LinearLayout(this)
        right.orientation = LinearLayout.VERTICAL
        right.gravity = Gravity.END
        val d = label(formatDuration(e.durationSec), 14f, Palette.ACCENT2, true)
        d.gravity = Gravity.END
        right.addView(d)
        val end = endLabel(e.endReason)
        val t = label(end.first, 11f, end.second)
        t.gravity = Gravity.END
        t.setSingleLine(true)
        t.ellipsize = android.text.TextUtils.TruncateAt.END
        t.maxWidth = dp(120)
        right.addView(t, vlp(3))
        r.addView(right, LinearLayout.LayoutParams(WRAP, WRAP))
        return r
    }

    private fun emptyHistory(): LinearLayout {
        val c = card()
        c.gravity = Gravity.CENTER_HORIZONTAL
        val tile = FrameLayout(this)
        tile.background = rounded(withAlpha(Palette.ACCENT, 30), 22, withAlpha(Palette.ACCENT, 110), 1)
        val ic = IconView(this, IconKind.CLOCK)
        ic.tint = Palette.ACCENT
        tile.addView(ic, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER))
        c.addView(tile, LinearLayout.LayoutParams(dp(64), dp(64)))
        val t = label("Aucune session pour le moment", 16f, Palette.TEXT, true)
        t.gravity = Gravity.CENTER
        c.addView(t, vlp(14))
        val s = label("Vos connexions apparaîtront ici dès votre première déconnexion.", 13f, Palette.MUTED)
        s.gravity = Gravity.CENTER
        c.addView(s, vlp(6))
        return c
    }

    /** Reconstruit la liste seulement si l'historique a changé. */
    private fun renderHistory(force: Boolean = false) {
        val list = SessionHistory.load(this)
        val sig = list.size.toString() + ":" + (if (list.isEmpty()) 0L else list[0].startedAt)
        if (!force && sig == histSig) return
        histSig = sig

        var total = 0L
        var bytes = 0L
        for (e in list) {
            total += e.durationSec
            bytes += e.downBytes + e.upBytes
        }
        histSessions.text = list.size.toString()
        histTime.text = formatDuration(total)
        histData.text = formatBytes(bytes)

        // Graphique : octets par jour sur 7 jours
        val values = LongArray(7)
        val names = Array(7) { "" }
        val now = System.currentTimeMillis()
        for (i in 0 until 7) {
            val ms = now - (6 - i) * 86400000L
            val key = dayKey(ms)
            for (e in list) if (dayKey(e.startedAt) == key) values[i] += e.downBytes + e.upBytes
            names[i] = SimpleDateFormat("EEE", Locale.FRANCE).format(Date(ms)).substring(0, 1).toUpperCase()
        }
        histWeek.setData(values, names)

        histList.removeAllViews()
        histClear.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        if (list.isEmpty()) {
            histList.addView(emptyHistory(), vlp(4))
            return
        }
        var lastDay = ""
        var group: LinearLayout? = null
        for (e in list) {
            val k = dayKey(e.startedAt)
            if (k != lastDay) {
                lastDay = k
                val h = label(dayTitle(e.startedAt), 11f, Palette.MUTED, true)
                h.letterSpacing = 0.14f
                histList.addView(h, vlp(if (histList.childCount == 0) 6 else 18))
                group = card()
                group.setPadding(dp(16), dp(4), dp(16), dp(4))
                histList.addView(group, vlp(8))
            } else {
                group?.addView(thinDivider(), LinearLayout.LayoutParams(MATCH, 1))
            }
            group?.addView(sessionRow(e))
        }
        // Apparition en cascade
        for (i in 0 until histList.childCount) {
            val v = histList.getChildAt(i)
            v.alpha = 0f
            v.translationY = dp(14).toFloat()
            v.animate().alpha(1f).translationY(0f).setStartDelay(60L * Math.min(i, 8)).setDuration(320)
                .setInterpolator(DecelerateInterpolator()).start()
        }
    }

    /** Carte « session en cours » : mise à jour chaque seconde, point qui pulse. */
    private fun renderHistoryLive() {
        val on = VpnState.status == VpnStatus.CONNECTED
        if (!on) {
            if (histLive.visibility != View.GONE) {
                histLive.visibility = View.GONE
                histLiveDot.animate().cancel()
            }
            return
        }
        if (histLive.visibility != View.VISIBLE) {
            histLive.visibility = View.VISIBLE
            popIn(histLive)
        }
        histLiveTime.text = formatClock((SystemClock.elapsedRealtime() - VpnState.connectedAtElapsed) / 1000)
        histLiveData.text = "↓ " + formatBytes(VpnState.sessionDown) + "    ↑ " + formatBytes(VpnState.sessionUp)
        if (!histPulse) {
            histPulse = true
            pulseLiveDot()
        }
    }

    private fun pulseLiveDot() {
        if (VpnState.status != VpnStatus.CONNECTED) {
            histPulse = false
            histLiveDot.alpha = 1f
            histLiveDot.scaleX = 1f
            histLiveDot.scaleY = 1f
            return
        }
        histLiveDot.animate().alpha(0.35f).scaleX(0.7f).scaleY(0.7f).setDuration(700).withEndAction {
            histLiveDot.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(700).withEndAction {
                pulseLiveDot()
            }.start()
        }.start()
    }

    private fun confirmClearHistory() {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Effacer l'historique ?")
            .setMessage("Toutes les sessions enregistrées sur cet appareil seront supprimées.")
            .setPositiveButton("Effacer") { _, _ ->
                SessionHistory.clear(this)
                renderHistory(true)
                toast("Historique effacé")
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    // ----- MTN -----

    private fun buildMtn(): LinearLayout {
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL

        p.addView(label("Profil MTN", 24f, Palette.TEXT, true), vlp(0))
        p.addView(
            label(
                "Optionnel : sans lien, le profil MTN utilise la configuration Spectre (comme Orange). Entrez un lien VLESS personnel pour la remplacer. Il reste sur cet appareil, chiffré.",
                13f, Palette.MUTED
            ),
            vlp(4)
        )

        val c = card()
        c.addView(label("Configuration VLESS", 16f, Palette.TEXT, true))

        mtnStatus = label("Aucune configuration enregistrée", 13f, Palette.MUTED)
        c.addView(mtnStatus, vlp(6))

        mtnInput = EditText(this)
        mtnInput.hint = "vless://…"
        mtnInput.setHintTextColor(Palette.MUTED)
        mtnInput.setTextColor(Palette.TEXT)
        mtnInput.textSize = 13f
        mtnInput.minLines = 3
        mtnInput.gravity = Gravity.TOP
        mtnInput.inputType =
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        styleInput(mtnInput)
        c.addView(mtnInput, vlp(12))

        val save = button("ENREGISTRER", Palette.ACCENT)
        save.setOnClickListener { onMtnSave() }
        c.addView(save, vlp(12))

        val files = LinearLayout(this)
        files.orientation = LinearLayout.HORIZONTAL
        val imp = button("IMPORTER", Palette.STROKE)
        imp.setOnClickListener { onMtnImport() }
        val exp = button("EXPORTER", Palette.STROKE)
        exp.setOnClickListener { onMtnExport() }
        files.addView(imp, half(0, 4))
        files.addView(exp, half(4, 0))
        c.addView(files, vlp(8))

        mtnMessage = label("", 13f, Palette.MUTED)
        c.addView(mtnMessage, vlp(8))

        val delete = button("SUPPRIMER LA CONFIGURATION", Palette.STROKE)
        delete.setOnClickListener { onMtnDelete() }
        c.addView(delete, vlp(8))

        c.addView(
            label(
                "Le fichier exporté (.spectre) est personnel : il ne peut être lu que par cette application.",
                12f, Palette.MUTED
            ),
            vlp(12)
        )

        p.addView(c, vlp(16))
        return p
    }

    // ----- Camtel -----

    private fun buildCamtel(): LinearLayout {
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL
        p.gravity = Gravity.CENTER_HORIZONTAL

        val badge = label("C", 34f, Color.WHITE, true)
        badge.gravity = Gravity.CENTER
        badge.background = rounded(Palette.BRAND_CAMTEL, 40)
        val bp = LinearLayout.LayoutParams(dp(80), dp(80))
        bp.gravity = Gravity.CENTER_HORIZONTAL
        bp.topMargin = dp(60)
        p.addView(badge, bp)

        val title = label("Profil Camtel", 22f, Palette.TEXT, true)
        title.gravity = Gravity.CENTER
        p.addView(title, vlp(20))

        val soon = label("Profil à venir", 16f, Palette.MUTED)
        soon.gravity = Gravity.CENTER
        p.addView(soon, vlp(8))

        return p
    }

    // =====================================================
    // JOURNAL
    // =====================================================

    private fun scheduleLogRefresh() {
        if (logPending) return
        logPending = true
        handler.postDelayed({
            logPending = false
            refreshLogs()
        }, 300)
    }

    private fun refreshLogs() {
        logText.text = AppLog.text()
    }

    // =====================================================
    // AFFICHAGE
    // =====================================================

    private fun usedTotal(): Long {
        val acc = account ?: return 0L
        return acc.usedBytes + AccountManager.getPendingUp(this) + AccountManager.getPendingDown(this)
    }

    private fun limitReached(): Boolean {
        val acc = account ?: return true
        if (acc.daysLeft(HostManager.serverNow(this)) <= 0L) return true
        return !acc.unlimited && usedTotal() >= acc.quotaBytes
    }

    private fun setStateText(text: String, color: Int) {
        if (stateText.text.toString() != text) {
            stateText.animate().cancel()
            stateText.text = text
            stateText.alpha = 0f
            stateText.translationY = dp(6).toFloat()
            stateText.animate().alpha(1f).translationY(0f).setDuration(260).start()
        }
        stateText.setTextColor(color)
    }

    private fun startDots(base: String) {
        stateText.setTextColor(Palette.TEXT)
        if (dotsRunning && dotsBase == base) return
        dotsBase = base
        dotsStep = 0
        dotsRunning = true
        stateText.animate().cancel()
        stateText.alpha = 1f
        stateText.translationY = 0f
        stateText.text = base
        handler.removeCallbacks(dotsTick)
        handler.postDelayed(dotsTick, 380)
    }

    private fun stopDots() {
        dotsRunning = false
        dotsBase = ""
        handler.removeCallbacks(dotsTick)
    }

    private fun setProtect(text: String, color: Int) {
        if (protectPill.text.toString() != text) {
            protectPill.text = text
            popIn(protectPill)
        }
        stylePill(protectPill, color)
    }

    private fun renderConnection() {
        var status = VpnState.status

        if (preparing && status == VpnStatus.IDLE) {
            status = VpnStatus.CONNECTING
        } else if (status != VpnStatus.IDLE) {
            preparing = false
        }

        when (status) {
            VpnStatus.CONNECTED -> {
                stopDots()
                connectButton.state = ButtonState.ON
                connectButton.caption = I18n.t("Déconnecter", "Disconnect")
                setStateText(I18n.t("Connecté", "Connected"), Palette.GREEN)
                statusDot.background = rounded(Palette.GREEN, 6)
                pSessionState.text = I18n.t("Connecté", "Connected")
                setProtect(I18n.t("● Protection active", "● Protected"), Palette.GREEN)
            }
            VpnStatus.CONNECTING, VpnStatus.STOPPING -> {
                connectButton.state = ButtonState.CONNECTING
                connectButton.caption = I18n.t("Annuler", "Cancel")
                val m = VpnState.message
                val base = when {
                    status == VpnStatus.STOPPING -> I18n.t("Arrêt", "Stopping")
                    preparing && VpnState.status == VpnStatus.IDLE -> I18n.t("Préparation", "Preparing")
                    m.isEmpty() -> I18n.t("Connexion", "Connecting")
                    else -> m.trimEnd('…', '.', ' ')
                }
                startDots(base)
                statusDot.background = rounded(Palette.ORANGE, 6)
                pSessionState.text = I18n.t("Connexion…", "Connecting…")
                setProtect(I18n.t("● Connexion en cours", "● Connecting"), Palette.ORANGE)
            }
            else -> {
                stopDots()
                connectButton.state = ButtonState.OFF
                connectButton.caption = I18n.t("Connecter", "Connect")
                setStateText(I18n.t("Appuyez pour vous connecter", "Tap to connect"), Palette.TEXT)
                statusDot.background = rounded(Palette.MUTED, 6)
                pSessionState.text = I18n.t("Déconnecté", "Disconnected")
                setProtect(I18n.t("● Non protégé", "● Unprotected"), Palette.MUTED)

                // Retour à l'état libre : on prépare déjà la prochaine connexion
                if (lastStatus != VpnStatus.IDLE) SshPrewarm.warm(this)

                val reason = VpnState.lastStopReason
                if (reason != null) {
                    VpnState.lastStopReason = null
                    toast(SpectreApi.errorMessage(reason))
                }
            }
        }
        lastStatus = status

        updateSession()
        renderAll()
    }

    private fun updateSession() {
        if (VpnState.status == VpnStatus.CONNECTED) {
            val seconds = (SystemClock.elapsedRealtime() - VpnState.connectedAtElapsed) / 1000
            val time = formatClock(seconds)
            timerText.text = time
            pSessionTime.text = time

            val down = VpnState.sessionDown
            val up = VpnState.sessionUp
            downText.text = formatBytes(down)
            upText.text = formatBytes(up)
            pSessionData.text = formatBytes(down + up)
        } else {
            timerText.text = "00:00:00"
            pSessionTime.text = "00:00:00"
            downText.text = "—"
            upText.text = "—"
            pSessionData.text = "—"
        }
    }

    /** Tout l'affichage dépend du profil SSH : accueil, profil, alertes. */
    /** Ne met à jour que la page affichée : les autres se rafraîchissent quand on les ouvre. */
    private fun renderVisiblePage() {
        when (currentPage) {
            PAGE_HOME -> renderSshHome()
            PAGE_SSH -> renderSsh()
            PAGE_PROFILE -> renderProfile()
            else -> {
            }
        }
    }

    private fun renderAll() {
        profileChip.text = "● SHIFU"
        renderVisiblePage()
        renderAlerts()
        renderHistoryLive()
        if (currentPage == PAGE_LOGS) renderHistory()
    }

    private fun showMessage(text: String, error: Boolean?) {
        profileMessage.text = text
        profileMessage.setTextColor(
            when (error) {
                null -> Palette.MUTED
                true -> Palette.RED
                false -> Palette.GREEN
            }
        )
    }

    private fun setBusy(value: Boolean) {
        busy = value
        downloadButton.isEnabled = !value
        downloadButton.alpha = if (value) 0.5f else 1f
        downloadButton.text = if (value) I18n.t("CHARGEMENT…", "LOADING…") else I18n.t("TÉLÉCHARGER LE PROFIL", "DOWNLOAD PROFILE")
    }

    // =====================================================
    // SERVEUR : COMPTE ET HOST
    // =====================================================

    /** done reçoit null si le compte est valide, sinon le code d'erreur du serveur. */
    private fun refreshProfile(token: String, done: (String?) -> Unit) {

        setBusy(true)
        showMessage("Vérification du token…", null)

        SpectreApi.verifyToken(this, token) { acc, err ->

            if (acc == null) {
                setBusy(false)
                showMessage(SpectreApi.errorMessage(err), true)
                done(err ?: "unknown_error")
            } else {
                AccountManager.saveToken(this, token)
                AccountManager.saveAccount(this, acc)
                account = acc
                renderAll()

                SpectreApi.getHost(this, token) { info, hostError ->
                    setBusy(false)

                    if (info != null) {
                        val changed = HostManager.applyHost(this, info)
                        if (changed) {
                            SpectreVpnService.instance?.onHostUpdated()
                        }
                        showMessage("✓ Profil et serveur à jour", false)
                    } else {
                        showMessage(
                            "Profil chargé. Serveur non récupéré : " +
                                SpectreApi.errorMessage(hostError),
                            true
                        )
                    }

                    HostManager.schedule(this)
                    renderAll()
                    done(null)
                }
            }
        }
    }

    // =====================================================
    // ACTIONS (PROFIL ORANGE)
    // =====================================================

    private fun onDownloadClicked() {

        if (busy) return

        val token = tokenInput.text.toString().trim()

        if (!token.matches(Regex("^[A-Za-z0-9]{32}$"))) {
            showMessage("Token invalide : 32 lettres et chiffres.", true)
            return
        }

        refreshProfile(token) { err ->
            if (err == null) {
                tokenInput.setText("")
            }
        }
    }

    private fun onRefreshClicked() {

        if (busy) return

        val token = AccountManager.getToken(this)

        if (token == null) {
            toast("Ajoutez d'abord votre token dans Profil")
            showPage(PAGE_PROFILE)
            return
        }

        refreshProfile(token) { err ->
            if (err == null) {
                toast("Abonnement actualisé")
            } else {
                toast(SpectreApi.errorMessage(err))
            }
        }
    }

    private fun onLogoutClicked() {

        if (VpnState.isActive) {
            toast("Déconnectez le VPN avant de supprimer le profil")
            return
        }

        AccountManager.clearOrange(this)
        HostManager.cancel(this)
        account = null
        renderAll()
        showMessage("Profil supprimé de cet appareil", null)
    }

    // =====================================================
    // CONNEXION VPN
    // =====================================================

    private fun onConnectClicked() {

        if (busy || preparing) return

        when (VpnState.status) {
            VpnStatus.CONNECTED, VpnStatus.CONNECTING -> {
                stopVpnService()
                return
            }
            VpnStatus.STOPPING -> return
            else -> {
            }
        }

        // Pas de réseau (mode avion, données coupées) : on demande de les activer
        if (!NetUtil.hasNetwork(this)) {
            askEnableData()
            return
        }

        // Profil SSH : le serveur est déjà téléchargé, aucune vérification au lancement
        if (AccountManager.getActiveProfile(this) == AccountManager.PROFILE_SSH) {
            if (sshProfile == null) {
                showSshKeyDialog()
                return
            }
            if (sshLimitReached()) {
                toast("Forfait terminé : mettez à jour avec une nouvelle clé")
                showPage(PAGE_SSH)
                return
            }
            preparing = true
            renderConnection()
            prepareVpn()
            return
        }

        val token = AccountManager.getToken(this)

        if (token == null) {
            toast("Ajoutez d'abord votre token dans Profil")
            showPage(PAGE_PROFILE)
            return
        }

        // Serveur déjà téléchargé : pas de vérification au lancement, contrôle strict du forfait en local
        if (account != null && AccountManager.getHost(this) != null && HostManager.remainingValidityMs(this) > 0L) {
            if (limitReached()) {
                toast("Abonnement expiré ou quota épuisé")
                return
            }
            preparing = true
            renderConnection()
            prepareVpn()
            return
        }

        preparing = true
        renderConnection()

        refreshProfile(token) { err ->
            // Serveur injoignable alors que le réseau existe : on se connecte avec le profil
            // enregistré (compte, host) jusqu'à pouvoir recontacter le serveur.
            val offlineOk = err == "network_error" &&
                account != null &&
                AccountManager.getHost(this) != null &&
                !limitReached()

            if (offlineOk) {
                AppLog.add("Serveur injoignable : profil enregistré utilisé")
                toast("Serveur injoignable : profil enregistré utilisé")
                prepareVpn()
            } else if (err != null) {
                preparing = false
                renderConnection()
                toast(SpectreApi.errorMessage(err))
            } else if (limitReached()) {
                preparing = false
                renderConnection()
                toast("Abonnement expiré ou quota épuisé")
            } else if (AccountManager.getHost(this) == null) {
                preparing = false
                renderConnection()
                toast("Serveur indisponible, réessayez dans un instant")
            } else {
                prepareVpn()
            }
        }
    }

    /** Mode avion ou données coupées : explique et propose d'ouvrir les paramètres. */
    private fun askEnableData() {
        val airplane = try {
            Settings.Global.getInt(contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
        } catch (e: Exception) {
            false
        }

        val message = if (airplane) {
            "Le mode avion est activé. Désactivez-le, puis activez les données mobiles pour vous connecter."
        } else {
            "Aucun réseau disponible. Activez les données mobiles pour vous connecter."
        }

        AlertDialog.Builder(this)
            .setTitle("Réseau indisponible")
            .setMessage(message)
            .setPositiveButton("Ouvrir les paramètres") { _, _ ->
                try {
                    startActivity(
                        Intent(
                            if (airplane) Settings.ACTION_AIRPLANE_MODE_SETTINGS
                            else Settings.ACTION_WIRELESS_SETTINGS
                        )
                    )
                } catch (e: Exception) {
                    toast("Ouvrez les paramètres et activez les données mobiles")
                }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun prepareVpn() {

        val intent = VpnService.prepare(this)

        if (intent != null) {
            startActivityForResult(intent, REQUEST_VPN)
        } else {
            startVpnService()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        when (requestCode) {
            REQUEST_VPN -> {
                if (resultCode == RESULT_OK) {
                    startVpnService()
                } else {
                    preparing = false
                    renderConnection()
                }
            }
            REQUEST_EXPORT -> {
                val uri = data?.data
                val content = pendingExport
                pendingExport = null
                if (resultCode == RESULT_OK && uri != null && content != null) {
                    try {
                        contentResolver.openOutputStream(uri)?.use {
                            it.write(content.toByteArray(Charsets.UTF_8))
                        }
                        mtnMessage.text = "✓ Profil exporté"
                        mtnMessage.setTextColor(Palette.GREEN)
                    } catch (e: Exception) {
                        mtnMessage.text = "Export impossible"
                        mtnMessage.setTextColor(Palette.RED)
                    }
                }
            }
            REQUEST_IMPORT -> {
                val uri = data?.data
                if (resultCode == RESULT_OK && uri != null) {
                    importFromUri(uri)
                }
            }
        }
    }

    private fun startVpnService() {

        val intent = Intent(this, SpectreVpnService::class.java)
        intent.action = SpectreVpnService.ACTION_CONNECT
        intent.putExtra(SpectreVpnService.EXTRA_PROFILE, AccountManager.getActiveProfile(this))
        startForegroundService(intent)

        // Si le service ne répond pas, on rend la main au bout de 8 s
        handler.postDelayed({
            if (preparing) {
                preparing = false
                renderConnection()
            }
        }, 8000)
    }

    private fun stopVpnService() {
        preparing = false

        val intent = Intent(this, SpectreVpnService::class.java)
        intent.action = SpectreVpnService.ACTION_DISCONNECT
        startService(intent)
    }

    // =====================================================
    // PROFIL SSH
    // =====================================================

    private fun sshUsedTotal(): Long =
        AccountManager.getSshUsed(this) + AccountManager.getSshPendingUp(this) + AccountManager.getSshPendingDown(this)

    /** Contrôle strict du forfait SSH, en local : date atteinte ou quota atteint. */
    private fun sshLimitReached(): Boolean {
        val p = sshProfile ?: return true
        val pending = AccountManager.getSshPendingUp(this) + AccountManager.getSshPendingDown(this)
        val fresh = p.copy(usedBytes = AccountManager.getSshUsed(this))
        return fresh.limitReason(HostManager.serverNow(this), pending) != null
    }

    private fun showSshMessage(text: String, error: Boolean) {
        sshMsg.text = text
        sshMsg.setTextColor(if (error) Palette.RED else Palette.GREEN)
        sshMsg.visibility = View.VISIBLE
        popIn(sshMsg)
    }

    private fun renderSshHome() {
        val p = sshProfile
        val name = if (p != null && p.label.isNotEmpty()) p.label else null
        greetName.text = name ?: (if (p == null) "Activez votre accès" else "Bienvenue")
        if (p == null) {
            homePlan.text = "Aucun accès"
            setGiga("—", 0, "0%")
            homeBar.percent = 0
            homeHint.text = I18n.t("Collez votre clé SHIFU pour activer votre forfait.", "Paste your SHIFU key to activate your plan.")
            return
        }
        val used = sshUsedTotal()
        val days = p.daysLeft(HostManager.serverNow(this))
        homePlan.text = p.plan
        if (p.unlimited) {
            setGiga("Illimité", 0, "∞")
            homeBar.percent = 0
            homeHint.text = "$days j restants • ${formatBytes(used)} utilisés"
        } else {
            val percent = ((used * 100L) / p.quotaBytes).toInt().coerceIn(0, 100)
            val remaining = Math.max(0L, p.quotaBytes - used)
            setGiga(formatBytes(remaining), percent, "$percent%")
            homeBar.percent = percent
            homeBar.barColor = when {
                percent >= 90 -> Palette.RED
                percent >= 70 -> Palette.ORANGE
                else -> Palette.GREEN
            }
            homeHint.text = "$days j • ${formatBytes(remaining)} restants"
        }
    }

    // ----- Activation par clé SSH (page, fenêtre de collage) -----

    private val keyRegex = Regex("SHIFU-[A-Z0-9]{4}(-[A-Z0-9]{4}){3}")

    /** Retrouve une clé SSH dans un texte collé (même au milieu d'un message). */
    private fun extractKey(text: String): String? = keyRegex.find(text.toUpperCase())?.value

    private fun clipboardKey(): String? {
        return try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip
            if (clip == null || clip.itemCount == 0) null
            else extractKey(clip.getItemAt(0).coerceToText(this).toString())
        } catch (e: Exception) {
            null
        }
    }

    /** Télécharge (ou met à jour) l'accès avec la clé. Seule étape qui contacte le serveur. */
    private fun activateSshKey(raw: String, onResult: (Boolean, String) -> Unit) {
        if (busy) return
        if (VpnState.isActive) {
            onResult(false, "Déconnectez le VPN avant la mise à jour")
            return
        }
        val key = extractKey(raw)
        if (key == null) {
            onResult(false, "Clé invalide : elle ressemble à SHIFU-XXXX-XXXX-XXXX-XXXX")
            return
        }
        if (!NetUtil.hasNetwork(this)) {
            askEnableData()
            onResult(false, "Aucun réseau : activez vos données mobiles")
            return
        }

        busy = true
        val app = applicationContext
        Thread {
            // Envoie d'abord la consommation en attente pour que le serveur ait le total exact
            UsageMeter.flushPendingNow(app)
            handler.post {
                SpectreApi.sshGet(this, key) { profile, err ->
                    busy = false
                    if (profile == null) {
                        onResult(false, SpectreApi.errorMessage(err ?: "network_error"))
                    } else {
                        AccountManager.saveSsh(this, profile)
                        AccountManager.setActiveProfile(this, AccountManager.PROFILE_SSH)
                        sshProfile = profile
                        renderAll()
                        SshPrewarm.warm(this)
                        onResult(true, "✓ Accès activé : vous pouvez vous connecter")
                    }
                }
            }
        }.start()
    }

    private var keyDialog: Dialog? = null

    /** Fenêtre animée : l'utilisateur colle sa clé SSH et l'active. */
    private fun showSshKeyDialog() {
        if (keyDialog?.isShowing == true) return

        val d = Dialog(this)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(22), dp(22), dp(22), dp(18))
        box.background = neon(24, glassTop, glassBottom, withAlpha(Palette.ACCENT, 190), withAlpha(Palette.STROKE, 255), Palette.ACCENT, 0)

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.addView(iconBox(IconKind.KEY, Palette.ACCENT), LinearLayout.LayoutParams(dp(52), dp(52)))
        val tt = LinearLayout(this)
        tt.orientation = LinearLayout.VERTICAL
        tt.addView(label(I18n.t("Activez votre accès", "Activate your access"), 19f, Palette.TEXT, true))
        tt.addView(label(I18n.t("Collez votre clé SHIFU pour commencer.", "Paste your SHIFU key to get started."), 13f, Palette.MUTED), vlp(2))
        val ttp = LinearLayout.LayoutParams(0, WRAP, 1f)
        ttp.leftMargin = dp(14)
        top.addView(tt, ttp)
        box.addView(top)

        val input = dialogField("SHIFU-XXXX-XXXX-XXXX-XXXX", "", false)
        input.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
            InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        box.addView(input, vlp(18))

        val msg = label("", 13f, Palette.MUTED, true)
        msg.visibility = View.GONE
        box.addView(msg, vlp(10))

        val buttons = LinearLayout(this)
        buttons.orientation = LinearLayout.HORIZONTAL
        val paste = button("Coller", Palette.STROKE)
        val activate = button("Activer", Palette.ACCENT)
        paste.minHeight = dp(52)
        paste.minimumHeight = dp(52)
        activate.minHeight = dp(52)
        activate.minimumHeight = dp(52)
        buttons.addView(paste, half(0, 6))
        buttons.addView(activate, half(6, 0))
        box.addView(buttons, vlp(16))

        val later = label("Plus tard", 13f, Palette.MUTED, true)
        later.gravity = Gravity.CENTER
        later.setPadding(0, dp(14), 0, dp(4))
        later.setOnClickListener { d.dismiss() }
        box.addView(later, vlp(4))

        fun say(text: String, ok: Boolean?) {
            msg.text = text
            msg.setTextColor(
                when (ok) {
                    null -> Palette.MUTED
                    true -> Palette.GREEN
                    false -> Palette.RED
                }
            )
            msg.visibility = View.VISIBLE
            popIn(msg)
        }

        paste.setOnClickListener {
            val k = clipboardKey()
            if (k == null) {
                say(I18n.t("Aucune clé SHIFU trouvée dans le presse-papiers", "No SHIFU key found in clipboard"), false)
            } else {
                input.setText(k)
                input.setSelection(k.length)
                say("Clé collée : appuyez sur Activer", true)
            }
        }

        activate.setOnClickListener {
            activate.isEnabled = false
            say("Activation en cours…", null)
            activateSshKey(input.text.toString()) { ok, m ->
                activate.isEnabled = true
                say(m, ok)
                if (ok) {
                    handler.postDelayed({
                        if (d.isShowing) d.dismiss()
                        showPage(PAGE_HOME)
                    }, 1000)
                }
            }
        }

        d.setContentView(box)
        d.setOnDismissListener { keyDialog = null }
        d.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        d.window?.setLayout((resources.displayMetrics.widthPixels * 0.92f).toInt(), WindowManager.LayoutParams.WRAP_CONTENT)
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        keyDialog = d
        d.show()

        // Apparition animée
        box.alpha = 0f
        box.scaleX = 0.88f
        box.scaleY = 0.88f
        box.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(OvershootInterpolator(1.2f)).start()

        // Clé déjà copiée ? On la colle toute seule.
        val k = clipboardKey()
        if (k != null) {
            input.setText(k)
            input.setSelection(k.length)
            say("Clé détectée dans le presse-papiers : appuyez sur Activer", true)
        }
    }

    private fun renderSsh() {
        val p = sshProfile
        if (p == null) {
            sshUser.text = "Accès non activé"
            sshPlan.text = "—"
            sshData.text = "—"
            sshExpire.text = "—"
            sshUpdated.text = "—"
            sshServer.text = "● Inactif"
            stylePill(sshServer, Palette.MUTED)
            sshBar.percent = 0
            sshBarText.text = "Aucune donnée"
            sshKeyMask.text = "Aucune clé enregistrée"
            sshUpdateButton.text = "Activer mon accès"
            return
        }
        val used = sshUsedTotal()
        val days = p.daysLeft(HostManager.serverNow(this))
        val blocked = sshLimitReached()
        sshUser.text = if (p.label.isNotEmpty()) p.label else "Client SHIFU"
        sshPlan.text = if (p.plan.isBlank()) "—" else p.plan
        sshData.text = if (p.unlimited) {
            "${formatBytes(used)}\nillimité"
        } else {
            "${formatBytes(used)}\nsur ${formatBytes(p.quotaBytes)}"
        }
        sshExpire.text = p.expirationText() + "\n" + days + " jour(s)"
        sshServer.text = if (blocked) "● Terminé" else "● Protégé"
        stylePill(sshServer, if (blocked) Palette.RED else Palette.GREEN)
        sshUpdated.text = if (p.updatedAt > 0L) {
            java.text.SimpleDateFormat("dd/MM/yyyy\nHH:mm", java.util.Locale.FRANCE).format(java.util.Date(p.updatedAt))
        } else {
            "—"
        }
        val percent = if (p.unlimited) 0 else ((used * 100L) / p.quotaBytes).toInt().coerceIn(0, 100)
        val barC = when {
            percent >= 90 -> Palette.RED
            percent >= 70 -> Palette.ORANGE
            else -> Palette.GREEN
        }
        if (sshBar.barColor != barC) sshBar.barColor = barC
        if (sshBar.percent != percent) sshBar.percent = percent
        sshBarText.text = if (p.unlimited) "Forfait illimité" else "$percent % consommé"
        val parts = p.key.split("-")
        sshKeyMask.text = if (parts.size == 5) parts[0] + "-" + parts[1] + "-••••-••••-" + parts[4] else "••••••••"
        sshUpdateButton.text = "Actualiser mon forfait"
    }

    private fun infoTile(kind: IconKind, accent: Int, title: String, value: TextView): LinearLayout {
        val t = LinearLayout(this)
        t.orientation = LinearLayout.VERTICAL
        t.setPadding(dp(16), dp(16), dp(16), dp(16))
        t.background = rounded(withAlpha(accent, 16), 20, withAlpha(accent, 90), 1)
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val ic = IconView(this, kind)
        ic.tint = accent
        head.addView(ic, LinearLayout.LayoutParams(dp(18), dp(18)))
        val c = label(title.toUpperCase(), 10.5f, Palette.MUTED, true)
        c.letterSpacing = 0.12f
        val cp = LinearLayout.LayoutParams(WRAP, WRAP)
        cp.leftMargin = dp(8)
        head.addView(c, cp)
        t.addView(head)
        value.textSize = 15f
        value.setLineSpacing(0f, 1.1f)
        t.addView(value, vlp(10))
        return t
    }

    private fun buildSsh(): LinearLayout {
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL

        // Anciens champs gardés en mémoire (la saisie de la clé se fait dans la fenêtre d'activation)
        sshKeyInput = EditText(this)
        sshMsg = label("", 13f, Palette.MUTED)
        sshMsg.visibility = View.GONE
        sshUser = valueText("—")
        sshPlan = valueText("—")
        sshData = valueText("—")
        sshExpire = valueText("—")
        sshUpdated = valueText("—")
        sshServer = label("● Inactif", 12f, Palette.MUTED, true)
        sshServer.setPadding(dp(12), dp(5), dp(12), dp(5))
        sshKeyMask = label("—", 13f, Palette.MUTED)
        sshKeyMask.typeface = Fonts.mono

        val kicker = label("COMPTE", 11f, Palette.MUTED, true)
        kicker.letterSpacing = 0.2f
        p.addView(kicker, vlp(0))
        p.addView(label("Mon accès", 28f, Palette.TEXT, true), vlp(2))

        // Carte identité
        val hero = LinearLayout(this)
        hero.orientation = LinearLayout.VERTICAL
        hero.setPadding(dp(20), dp(20), dp(20), dp(20))
        hero.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(withAlpha(Palette.ACCENT2, 70), Color.argb(255, 18, 19, 44), withAlpha(Palette.ACCENT2, 60))
        ).also {
            it.cornerRadius = dp(26).toFloat()
            it.setStroke(dp(1), withAlpha(Palette.ACCENT, 130))
        }
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val badge = FrameLayout(this)
        badge.background = gradientTile(20)
        val keyIc = IconView(this, IconKind.KEY)
        keyIc.halo = false
        keyIc.tint = tileInk()
        badge.addView(keyIc, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER))
        top.addView(badge, LinearLayout.LayoutParams(dp(62), dp(62)))
        val names = LinearLayout(this)
        names.orientation = LinearLayout.VERTICAL
        sshUser.textSize = 20f
        sshUser.setSingleLine(true)
        sshUser.ellipsize = android.text.TextUtils.TruncateAt.END
        names.addView(sshUser)
        names.addView(sshServer, LinearLayout.LayoutParams(WRAP, WRAP).also { it.topMargin = dp(8) })
        val np = LinearLayout.LayoutParams(0, WRAP, 1f)
        np.leftMargin = dp(16)
        top.addView(names, np)
        hero.addView(top)

        val keyRow = LinearLayout(this)
        keyRow.orientation = LinearLayout.HORIZONTAL
        keyRow.gravity = Gravity.CENTER_VERTICAL
        keyRow.setPadding(dp(14), dp(12), dp(14), dp(12))
        keyRow.background = rounded(Color.argb(150, 8, 9, 26), 14, withAlpha(Palette.STROKE, 255), 1)
        val lock = IconView(this, IconKind.LOCK)
        lock.tint = Palette.MUTED
        keyRow.addView(lock, LinearLayout.LayoutParams(dp(18), dp(18)))
        val kp = LinearLayout.LayoutParams(WRAP, WRAP)
        kp.leftMargin = dp(10)
        keyRow.addView(sshKeyMask, kp)
        hero.addView(keyRow, vlp(18))
        p.addView(hero, vlp(16))

        // Consommation
        val use = card()
        val useHead = LinearLayout(this)
        useHead.orientation = LinearLayout.HORIZONTAL
        val ut = label("CONSOMMATION", 11f, Palette.ACCENT2, true)
        ut.letterSpacing = 0.16f
        useHead.addView(ut, LinearLayout.LayoutParams(0, WRAP, 1f))
        sshBarText = label("—", 12f, Palette.MUTED, true)
        useHead.addView(sshBarText, LinearLayout.LayoutParams(WRAP, WRAP))
        use.addView(useHead)
        sshBar = RoundedBar(this)
        use.addView(sshBar, LinearLayout.LayoutParams(MATCH, dp(10)).also { it.topMargin = dp(12) })
        p.addView(use, vlp(12))

        // Détails en tuiles
        val r1 = LinearLayout(this)
        r1.orientation = LinearLayout.HORIZONTAL
        r1.addView(infoTile(IconKind.BARS, Palette.ACCENT, "Données", sshData), half(0, 6))
        r1.addView(infoTile(IconKind.CALENDAR, Palette.ORANGE, "Expiration", sshExpire), half(6, 0))
        p.addView(r1, vlp(12))
        val r2 = LinearLayout(this)
        r2.orientation = LinearLayout.HORIZONTAL
        r2.addView(infoTile(IconKind.CARD, Palette.ACCENT2, "Forfait", sshPlan), half(0, 6))
        r2.addView(infoTile(IconKind.CLOCK, Palette.MUTED, "Mis à jour", sshUpdated), half(6, 0))
        p.addView(r2, vlp(12))

        // Actions
        sshUpdateButton = button("Actualiser mon forfait", Palette.ACCENT)
        sshUpdateButton.setOnClickListener { onSshUpdateClicked() }
        p.addView(sshUpdateButton, vlp(18))
        p.addView(sshMsg, vlp(10))

        val change = button(I18n.t("Changer de clé SHIFU", "Change SHIFU key"), Palette.STROKE)
        change.setOnClickListener { showSshKeyDialog() }
        p.addView(change, vlp(10))

        val del = label("Supprimer mon accès", 14f, Palette.RED, true)
        del.gravity = Gravity.CENTER
        del.setPadding(dp(16), dp(16), dp(16), dp(16))
        del.setOnClickListener {
            if (VpnState.isActive && AccountManager.getActiveProfile(this) == AccountManager.PROFILE_SSH) {
                toast("Déconnectez le VPN d'abord")
            } else {
                AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("Supprimer votre accès ?")
                    .setMessage("La clé et le forfait enregistrés sur cet appareil seront effacés.")
                    .setPositiveButton("Supprimer") { _, _ ->
                        AccountManager.clearSsh(this)
                        sshProfile = null
                        SshPrewarm.cancel()
                        renderAll()
                        toast("Accès supprimé")
                        handler.postDelayed({ showSshKeyDialog() }, 600)
                    }
                    .setNegativeButton("Annuler", null)
                    .show()
            }
        }
        p.addView(del, vlp(6))
        return p
    }

    private fun onSshUpdateClicked() {
        if (sshProfile == null) {
            showSshKeyDialog()
            return
        }
        val typed = sshKeyInput.text.toString().trim()
        val stored = sshProfile
        val raw = if (typed.isNotEmpty()) typed else (if (stored != null) stored.key else "")
        sshUpdateButton.isEnabled = false
        showSshMessage("Mise à jour de l'accès…", false)
        activateSshKey(raw) { ok, m ->
            sshUpdateButton.isEnabled = true
            showSshMessage(m, !ok)
            if (ok) sshKeyInput.setText("")
        }
    }

    // =====================================================
    // PARAMÈTRES
    // =====================================================

    private fun sectionTitle(text: String): TextView {
        val t = label(text.toUpperCase(), 11f, Palette.MUTED, true)
        t.letterSpacing = 0.12f
        return t
    }

    private fun copyToClipboard(name: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(name, text))
    }

    private fun importFromClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        if (clip == null || clip.itemCount == 0) {
            toast("Presse-papiers vide")
            return
        }
        val text = clip.getItemAt(0).text?.toString()?.trim() ?: ""
        if (text.isEmpty()) {
            toast("Aucun texte dans le presse-papiers")
            return
        }

        when {
            text.startsWith("{") && text.contains("outbounds") -> {
                AccountManager.setCustomXrayConfig(this, text)
                AccountManager.saveCustomConfig(this, text, "json")
                toast("✓ Config Xray complète enregistrée")
                renderAll()
            }
            else -> {
                val parsed = ProtocolParser.parse(text)
                if (parsed.outbound != null) {
                    // Sauvegarde le lien et marque comme config personnalisée
                    AccountManager.saveCustomConfig(this, text, parsed.outbound.optString("protocol", "custom"))
                    AccountManager.setCustomXrayConfig(this, null) // on laisse le service construire
                    // Stocke l'outbound sérialisé pour le service
                    AccountManager.saveMtnVless(this, text) // réutilise le stockage existant
                    AccountManager.setActiveProfile(this, AccountManager.PROFILE_MTN)
                    toast("✓ ${parsed.summary ?: "Config"} enregistrée")
                    renderAll()
                } else {
                    toast(parsed.error ?: "Format non reconnu")
                }
            }
        }
    }

    private fun switchLanguage() {
        val d = Dialog(this)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(24), dp(22), dp(24), dp(18))
        box.background = neon(26, glassTop, glassBottom, withAlpha(Palette.ACCENT, 200), withAlpha(Palette.STROKE, 255), Palette.ACCENT, 0)

        val title = label(I18n.t("Choisir la langue", "Choose language"), 18f, Palette.TEXT, true)
        title.gravity = Gravity.CENTER
        box.addView(title)
        box.addView(label(I18n.t("La langue de toute l'application sera changée.", "The language of the entire app will change."), 13f, Palette.MUTED), vlp(6))

        fun langOption(code: String, name: String, flag: String): LinearLayout {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(14), dp(14), dp(14), dp(14))
            val selected = I18n.lang == code
            row.background = neon(14, glassTop, glassBottom, if (selected) withAlpha(Palette.ACCENT, 120) else withAlpha(Palette.ACCENT, 40), withAlpha(Palette.STROKE, 180), Palette.ACCENT2, 3)
            row.setOnClickListener {
                if (code != I18n.lang) {
                    I18n.set(this, code)
                    intent.putExtra("open_page", PAGE_PROFILE)
                    recreate()
                }
                d.dismiss()
            }
            val icon = label(flag, 22f, Palette.TEXT)
            icon.gravity = Gravity.CENTER
            row.addView(icon, LinearLayout.LayoutParams(dp(40), dp(40)))
            val texts = LinearLayout(this)
            texts.orientation = LinearLayout.VERTICAL
            texts.addView(label(name, 16f, Palette.TEXT, true))
            texts.addView(label(if (code == "fr") "Français" else "English", 12f, Palette.MUTED))
            val tp = LinearLayout.LayoutParams(0, WRAP, 1f)
            tp.leftMargin = dp(12)
            row.addView(texts, tp)
            if (selected) {
                val check = label("✓", 18f, Palette.ACCENT2, true)
                row.addView(check)
            }
            return row
        }

        box.addView(langOption("fr", "Français", "🇫🇷"), vlp(16))
        box.addView(langOption("en", "English", "🇬🇧"), vlp(10))

        val close = label(I18n.t("Fermer", "Close"), 14f, Palette.MUTED, true)
        close.gravity = Gravity.CENTER
        close.setPadding(0, dp(14), 0, dp(4))
        close.setOnClickListener { d.dismiss() }
        box.addView(close)

        d.setContentView(box)
        d.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        d.window?.setLayout((resources.displayMetrics.widthPixels * 0.88f).toInt(), WindowManager.LayoutParams.WRAP_CONTENT)
        d.show()
        box.alpha = 0f
        box.scaleX = 0.92f
        box.scaleY = 0.92f
        box.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(OvershootInterpolator(1.1f)).start()
    }

    private fun changeTheme() {
        val d = Dialog(this)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(24), dp(22), dp(24), dp(18))
        box.background = neon(26, glassTop, glassBottom, withAlpha(Palette.ACCENT, 200), withAlpha(Palette.STROKE, 255), Palette.ACCENT, 0)

        val title = label(I18n.t("Thème / Couleur", "Theme / Color"), 18f, Palette.TEXT, true)
        title.gravity = Gravity.CENTER
        box.addView(title)
        box.addView(label(I18n.t("Choisissez le thème : par défaut ou claire.", "Choose the theme: default or light."), 13f, Palette.MUTED), vlp(6))

        val currentTheme = AccountManager.getTheme(this)
        val options = listOf(
            Pair("dark", I18n.t("Par défaut", "Default")),
            Pair("light", I18n.t("Claire", "Light"))
        )

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER
        row.setPadding(0, dp(16), 0, dp(8))

        for ((themeKey, labelText) in options) {
            val selected = (themeKey == "dark" && currentTheme != "light") || (themeKey == "light" && currentTheme == "light")
            val btn = button(labelText, if (selected) Palette.ACCENT else Palette.CARD)
            btn.setTextColor(if (selected) Palette.onAccent(Palette.ACCENT) else Palette.TEXT)
            val lp = LinearLayout.LayoutParams(0, dp(48), 1f)
            lp.leftMargin = dp(6)
            lp.rightMargin = dp(6)
            btn.setOnClickListener {
                if (!selected) {
                    changeAppearance(themeKey, null)
                }
                d.dismiss()
            }
            row.addView(btn, lp)
        }
        box.addView(row)

        val close = label(I18n.t("Fermer", "Close"), 14f, Palette.MUTED, true)
        close.gravity = Gravity.CENTER
        close.setPadding(0, dp(16), 0, dp(4))
        close.setOnClickListener { d.dismiss() }
        box.addView(close)

        d.setContentView(box)
        d.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        d.window?.setLayout((resources.displayMetrics.widthPixels * 0.90f).toInt(), WindowManager.LayoutParams.WRAP_CONTENT)
        d.show()
        box.alpha = 0f
        box.scaleX = 0.92f
        box.scaleY = 0.92f
        box.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(OvershootInterpolator(1.1f)).start()
    }

    private fun switchRow(
        title: String,
        hint: String,
        checked: Boolean,
        onChange: (Boolean) -> Unit
    ): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        texts.addView(label(title, 15f, Palette.TEXT, true))
        texts.addView(label(hint, 12f, Palette.MUTED))
        r.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
        val sw = android.widget.Switch(this)
        sw.isChecked = checked
        sw.setOnCheckedChangeListener { _, v -> onChange(v) }
        r.addView(sw)
        return r
    }

    private fun settingsNotice() {
        if (VpnState.isActive) toast("Appliqué à la prochaine connexion")
    }

    private fun renderDnsChips() {
        val cur = AccountManager.getDns(this)
        for (i in dnsChips.indices) {
            val on = dnsOptions[i].first == cur
            styleChip(dnsChips[i], on)
            dnsChips[i].setTextColor(if (on) Palette.onAccent(Palette.ACCENT) else Palette.MUTED)
        }
    }

    private fun framed(title: String): LinearLayout {
        val f = card()
        val t = label(title.toUpperCase(), 11f, Palette.ACCENT, true)
        t.letterSpacing = 0.12f
        f.addView(t, vlp(0))
        val line = View(this)
        line.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(withAlpha(Palette.ACCENT, 220), withAlpha(Palette.ACCENT2, 0)))
        val lp = LinearLayout.LayoutParams(MATCH, dp(2))
        lp.topMargin = dp(8)
        lp.bottomMargin = dp(12)
        f.addView(line, lp)
        return f
    }

    private fun choiceRow(
        options: Array<Pair<String, String>>,
        current: String,
        onPick: (String) -> Unit
    ): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val chips = ArrayList<TextView>()

        fun paint(selected: String) {
            for (i in chips.indices) {
                val on = options[i].first == selected
                styleChip(chips[i], on)
                chips[i].setTextColor(if (on) Palette.onAccent(Palette.ACCENT) else Palette.MUTED)
            }
        }

        for (i in options.indices) {
            val chip = label(options[i].second, 13f, Palette.TEXT, true)
            chip.gravity = Gravity.CENTER
            chip.setPadding(0, dp(12), 0, dp(12))
            chip.setOnClickListener {
                paint(options[i].first)
                onPick(options[i].first)
            }
            chips.add(chip)
            row.addView(chip, half(if (i == 0) 0 else 4, if (i == options.size - 1) 0 else 4))
        }
        paint(current)
        return row
    }

    private fun accentRow(): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val current = AccountManager.getAccent(this)
        for (choice in Palette.ACCENT_CHOICES) {
            val dot = View(this)
            val selected = choice.first == current
            dot.background = rounded(choice.second, 20, if (selected) Palette.TEXT else Palette.STROKE, if (selected) 3 else 1)
            dot.setOnClickListener {
                if (!selected) changeAppearance(null, choice.first)
            }
            val lp = LinearLayout.LayoutParams(dp(38), dp(38))
            lp.rightMargin = dp(9)
            row.addView(dot, lp)
        }
        return row
    }

    /** Applique le thème / l'accent : l'écran est reconstruit et revient sur les Paramètres. */
    private fun changeAppearance(theme: String?, accent: String?) {
        if (theme != null) AccountManager.setTheme(this, theme)
        if (accent != null) AccountManager.setAccent(this, accent)
        intent.putExtra("open_page", PAGE_SETTINGS)
        recreate()
    }

    private fun resetLocalData() {
        if (VpnState.isActive) {
            toast("Déconnectez le VPN d'abord")
            return
        }
        AccountManager.resetData(this)
        account = null
        sshProfile = null
        renderAll()
        SshPrewarm.cancel()
        showPage(PAGE_HOME)
        toast("Données locales effacées")
        handler.postDelayed({ showSshKeyDialog() }, 600)
    }

    private fun buildSettings(): LinearLayout {
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL

        p.addView(label(I18n.t("Paramètres", "Settings"), 24f, Palette.TEXT, true), vlp(0))

        // Identifiant de l'appareil
        val idCard = framed("Identifiant de l'appareil")
        val id = AccountManager.deviceId(this)
        val idText = label(id, 13f, Palette.TEXT, true)
        idText.typeface = Typeface.MONOSPACE
        idText.setTextIsSelectable(true)
        idCard.addView(idText)
        idCard.addView(label("Identifiant propre à cette installation de l'application.", 12f, Palette.MUTED), vlp(6))
        val copy = button("COPIER L'IDENTIFIANT", Palette.ACCENT)
        copy.setOnClickListener {
            copyToClipboard("Identifiant SHIFU", id)
            toast("Identifiant copié")
        }
        idCard.addView(copy, vlp(12))
        p.addView(idCard, vlp(16))

        // Connexion VPN
        val vpn = framed("Connexion VPN")
        vpn.addView(label("Serveur DNS", 15f, Palette.TEXT, true))
        vpn.addView(label("Résolution des noms dans le tunnel (en TCP pour le profil SSH).", 12f, Palette.MUTED), vlp(2))
        vpn.addView(
            choiceRow(
                Array(dnsOptions.size) { Pair(dnsOptions[it].first, dnsOptions[it].second + "\n" + dnsOptions[it].first) },
                AccountManager.getDns(this)
            ) {
                AccountManager.setDns(this, it)
                settingsNotice()
            },
            vlp(12)
        )
        vpn.addView(label("MTU", 15f, Palette.TEXT, true), vlp(18))
        vpn.addView(label("Taille maximale des paquets. Baissez-la si certaines pages se chargent mal.", 12f, Palette.MUTED), vlp(2))
        vpn.addView(
            choiceRow(
                arrayOf("1280" to "1280", "1400" to "1400", "1500" to "1500"),
                AccountManager.getMtu(this).toString()
            ) {
                AccountManager.setMtu(this, it.toInt())
                settingsNotice()
            },
            vlp(12)
        )
        vpn.addView(
            switchRow("Multiplexage (Mux)", "Regroupe plusieurs connexions dans un même flux.", AccountManager.getMux(this)) {
                AccountManager.setMux(this, it)
                settingsNotice()
            },
            vlp(18)
        )
        vpn.addView(
            switchRow("Reconnexion automatique", "Relance la session SSH (3 essais) si elle tombe.", AccountManager.getAutoReconnect(this)) {
                AccountManager.setAutoReconnect(this, it)
            },
            vlp(14)
        )
        vpn.addView(label("Les réglages s'appliquent à la prochaine connexion.", 12f, Palette.MUTED), vlp(12))
        p.addView(vpn, vlp(16))

        // Sécurité
        val sec = framed("Sécurité")
        sec.addView(label("Blocage hors VPN (kill switch)", 15f, Palette.TEXT, true))
        sec.addView(
            label(
                "Dans les réglages Android, activez « VPN permanent » puis « Bloquer les connexions sans VPN » pour SHIFU VPN.",
                12f, Palette.MUTED
            ),
            vlp(2)
        )
        val vpnSettings = button("OUVRIR LES RÉGLAGES VPN", Palette.STROKE)
        vpnSettings.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
            } catch (e: Exception) {
                toast("Réglages VPN indisponibles sur cet appareil")
            }
        }
        sec.addView(vpnSettings, vlp(12))
        p.addView(sec, vlp(16))

        // Profils et fichiers
        val files = framed("Mon accès")
        files.addView(
            menuItem(IconKind.KEY, I18n.t("Clé SHIFU", "SHIFU key"), I18n.t("Activer ou mettre à jour mon accès", "Activate or update my access"), Palette.GREEN) { showPage(PAGE_SSH) },
            vlp(0)
        )
        files.addView(
            menuItem(IconKind.CLOCK, "Historique", "Vos sessions de connexion", Palette.ACCENT) { showPage(PAGE_LOGS) },
            vlp(8)
        )
        p.addView(files, vlp(16))

        // Données
        val data = framed("Données locales")
        data.addView(label(I18n.t("Efface la clé SHIFU et le forfait enregistrés sur cet appareil. Les réglages sont conservés.", "Deletes the SHIFU key and plan stored on this device. Settings are kept."), 12f, Palette.MUTED))
        val wipe = button("EFFACER LES DONNÉES LOCALES", Palette.RED)
        wipe.setOnClickListener {
            AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Effacer les données locales ?")
                .setMessage(I18n.t("Vous devrez coller de nouveau votre clé SHIFU.", "You will need to paste your SHIFU key again."))
                .setPositiveButton("Effacer") { _, _ -> resetLocalData() }
                .setNegativeButton("Annuler", null)
                .show()
        }
        data.addView(wipe, vlp(12))
        p.addView(data, vlp(16))

        // À propos
        val about = framed("À propos")
        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "—"
        } catch (e: Exception) {
            "—"
        }
        about.addView(row("Version", valueText(version)))
        p.addView(about, vlp(16))

        return p
    }

    private fun dialogField(hint: String, text: String, password: Boolean): EditText {
        val e = EditText(this)
        e.hint = hint
        e.setText(text)
        e.setHintTextColor(Palette.MUTED)
        e.setTextColor(Palette.TEXT)
        e.textSize = 14f
        e.inputType = if (password) {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        } else {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        styleInput(e)
        return e
    }

    // =====================================================
    // PROFIL MTN : SAISIE, IMPORT ET EXPORT
    // =====================================================

    private fun renderMtn() {
        val raw = AccountManager.getMtnVless(this)
        if (raw == null) {
            mtnStatus.text = "Aucun lien personnel : la configuration MTN Spectre est utilisée"
            mtnStatus.setTextColor(Palette.MUTED)
            return
        }
        val parsed = VlessParser.parse(raw).profile
        if (parsed == null) {
            mtnStatus.text = "Configuration enregistrée (illisible)"
            mtnStatus.setTextColor(Palette.RED)
        } else {
            mtnStatus.text = "✓ ${parsed.name} • ${parsed.summary}"
            mtnStatus.setTextColor(Palette.GREEN)
        }
    }

    private fun showMtnMessage(text: String, error: Boolean) {
        mtnMessage.text = text
        mtnMessage.setTextColor(if (error) Palette.RED else Palette.GREEN)
    }

    private fun onMtnSave() {
        val text = mtnInput.text.toString().trim()
        val result = VlessParser.parse(text)

        if (result.profile == null) {
            showMtnMessage(result.error ?: "Configuration invalide", true)
            return
        }

        AccountManager.saveMtnVless(this, text)
        AccountManager.setActiveProfile(this, AccountManager.PROFILE_MTN)
        mtnInput.setText("")
        showMtnMessage("✓ Configuration enregistrée", false)
        renderMtn()
        renderAll()
    }

    private fun onMtnDelete() {
        if (VpnState.isActive && AccountManager.getActiveProfile(this) == AccountManager.PROFILE_MTN) {
            toast("Déconnectez le VPN avant de supprimer la configuration")
            return
        }
        AccountManager.saveMtnVless(this, null)
        showMtnMessage("Configuration supprimée", false)
        renderMtn()
    }

    private fun onMtnExport() {
        val raw = AccountManager.getMtnVless(this)
        val parsed = if (raw == null) null else VlessParser.parse(raw).profile

        if (raw == null || parsed == null) {
            showMtnMessage("Aucune configuration valide à exporter", true)
            return
        }

        showExportDialog(raw, parsed.name)
    }

    /** Fenêtre d'export : nom, mot de passe facultatif et durée de validité du fichier. */
    private fun showExportDialog(raw: String, defaultName: String) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(12), dp(20), dp(4))

        val nameIn = dialogField("Nom du profil", defaultName, false)
        val passIn = dialogField("Mot de passe (facultatif)", "", true)
        box.addView(sectionTitle("Nom"))
        box.addView(nameIn, vlp(6))
        box.addView(sectionTitle("Mot de passe"), vlp(14))
        box.addView(passIn, vlp(6))
        box.addView(sectionTitle("Validité du fichier"), vlp(14))

        val choices = arrayOf(
            "Illimitée" to 0L,
            "1 heure" to 3600000L,
            "24 heures" to 86400000L,
            "7 jours" to 604800000L,
            "30 jours" to 2592000000L
        )
        val group = android.widget.RadioGroup(this)
        val ids = ArrayList<Int>()
        for (c in choices) {
            val rb = android.widget.RadioButton(this)
            rb.text = c.first
            rb.setTextColor(Palette.TEXT)
            rb.id = View.generateViewId()
            ids.add(rb.id)
            group.addView(rb)
        }
        group.check(ids[0])
        box.addView(group, vlp(4))

        val dialog = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Exporter le profil")
            .setView(box)
            .setPositiveButton("Exporter", null)
            .setNegativeButton("Annuler", null)
            .create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val pw = passIn.text.toString()
            if (pw.isNotEmpty() && pw.length < 4) {
                toast("Mot de passe : 4 caractères minimum")
                return@setOnClickListener
            }
            val name = nameIn.text.toString().trim().ifEmpty { defaultName }.take(40)
            val ms = choices[ids.indexOf(group.checkedRadioButtonId)].second
            dialog.dismiss()
            exportProfile(raw, name, pw, ms)
        }
    }

    private fun exportProfile(raw: String, name: String, password: String, validityMs: Long) {
        val now = System.currentTimeMillis()
        val json = JSONObject()
        json.put("v", 2)
        json.put("type", "mtn")
        json.put("name", name)
        json.put("vless", raw)
        json.put("created", now)
        if (validityMs > 0L) json.put("exp", now + validityMs)
        pendingExport = ProfileFile.seal(json.toString(), if (password.isEmpty()) null else password)

        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
        intent.addCategory(Intent.CATEGORY_OPENABLE)
        intent.type = "application/octet-stream"
        intent.putExtra(Intent.EXTRA_TITLE, name.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".spectre")
        try {
            startActivityForResult(intent, REQUEST_EXPORT)
        } catch (e: Exception) {
            pendingExport = null
            showMtnMessage("Export indisponible sur cet appareil", true)
        }
    }

    private fun onMtnImport() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
        intent.addCategory(Intent.CATEGORY_OPENABLE)
        intent.type = "*/*"
        try {
            startActivityForResult(intent, REQUEST_IMPORT)
        } catch (e: Exception) {
            showMtnMessage("Import indisponible sur cet appareil", true)
        }
    }

    private fun importFromUri(uri: Uri) {
        try {
            val text = contentResolver.openInputStream(uri)?.use { stream ->
                val bytes = stream.readBytes()
                if (bytes.size > 65536) null else String(bytes, Charsets.UTF_8)
            }
            if (text == null) {
                showMtnMessage("Fichier invalide : ce n'est pas un profil Spectre", true)
                return
            }
            if (ProfileFile.isProtected(text)) {
                askImportPassword(text)
            } else {
                finishImport(text, null)
            }
        } catch (e: Exception) {
            showMtnMessage("Import impossible", true)
        }
    }

    private fun askImportPassword(text: String) {
        val input = dialogField("Mot de passe", "", true)
        val box = LinearLayout(this)
        box.setPadding(dp(20), dp(12), dp(20), dp(4))
        box.addView(input, LinearLayout.LayoutParams(MATCH, WRAP))
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Fichier protégé")
            .setView(box)
            .setPositiveButton("Ouvrir") { _, _ -> finishImport(text, input.text.toString()) }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun finishImport(text: String, password: String?) {
        try {
            val plain = ProfileFile.open(text, password)
            if (plain == null) {
                showMtnMessage(
                    if (password != null) "Mot de passe incorrect"
                    else "Fichier invalide : ce n'est pas un profil Spectre",
                    true
                )
                return
            }

            val json = JSONObject(plain)
            val exp = json.optLong("exp", 0L)
            if (exp > 0L && System.currentTimeMillis() > exp) {
                showMtnMessage("Ce profil a expiré", true)
                return
            }

            val vless = json.optString("vless", "")
            val result = VlessParser.parse(vless)
            if (result.profile == null) {
                showMtnMessage(result.error ?: "Configuration invalide dans le fichier", true)
                return
            }

            AccountManager.saveMtnVless(this, vless)
            AccountManager.setActiveProfile(this, AccountManager.PROFILE_MTN)
            var msg = "✓ Profil importé"
            if (exp > 0L) {
                val fmt = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault())
                msg += " • valable jusqu'au " + fmt.format(java.util.Date(exp))
            }
            showMtnMessage(msg, false)
            renderMtn()
            renderAll()
        } catch (e: Exception) {
            showMtnMessage("Import impossible", true)
        }
    }
}
