package com.spectre.vpn

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.LinearGradient
import android.graphics.RectF
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator

internal object Palette {
    var BG = Color.rgb(8, 18, 36)           // fond bleu nuit
    var CARD = Color.rgb(16, 32, 58)        // cartes un peu plus claires
    var CARD_LIGHT = Color.rgb(24, 44, 78)
    var STROKE = Color.rgb(40, 70, 110)
    var FRAME = Color.argb(140, 0, 200, 255)
    var TEXT = Color.WHITE
    var MUTED = Color.rgb(140, 170, 200)
    var ACCENT = Color.rgb(0, 200, 255)     // cyan
    var ACCENT2 = Color.rgb(0, 160, 220)
    /** Le thème est toujours sombre : seules les couleurs d'accent changent. */
    var isDark = true

    /** Couleurs d'accent proposées. */
    val ACCENT_CHOICES = arrayOf(
        Pair("aurore", Color.rgb(52, 224, 161)),
        Pair("ares", Color.rgb(240, 62, 76)),
        Pair("violet", Color.rgb(124, 108, 255)),
        Pair("blue", Color.rgb(30, 136, 229)),
        Pair("green", Color.rgb(22, 163, 110)),
        Pair("orange", Color.rgb(230, 110, 20))
    )

    /** Deux thèmes : défaut (nuit violette) et claire. */
    fun apply(theme: String, accent: String, systemNight: Boolean) {
        val light = theme == "light" || theme == "claire"
        isDark = !light
        if (light) {
            // Thème claire
            BG = Color.rgb(245, 247, 250)
            CARD = Color.rgb(255, 255, 255)
            CARD_LIGHT = Color.rgb(240, 242, 245)
            STROKE = Color.rgb(210, 214, 220)
            TEXT = Color.rgb(30, 32, 40)
            MUTED = Color.rgb(110, 116, 130)
            ACCENT = Color.rgb(0, 180, 230)
            ACCENT2 = Color.rgb(0, 140, 200)
            FRAME = Color.argb(100, 0, 180, 230)
        } else {
            // Thème par défaut (bleu nuit + cyan, style NexoNet)
            BG = Color.rgb(8, 18, 36)
            CARD = Color.rgb(16, 32, 58)
            CARD_LIGHT = Color.rgb(24, 44, 78)
            STROKE = Color.rgb(40, 70, 110)
            TEXT = Color.WHITE
            MUTED = Color.rgb(140, 170, 200)
            ACCENT = Color.rgb(0, 200, 255)
            ACCENT2 = Color.rgb(0, 160, 220)
            FRAME = Color.argb(140, 0, 200, 255)
        }
    }

    /** Couleur de texte lisible posée sur une couleur d'accent (sombre sur clair, blanc sur foncé). */
    fun onAccent(c: Int): Int {
        val lum = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0
        return if (lum > 0.6) Color.rgb(10, 12, 30) else Color.WHITE
    }

    val GREEN = Color.rgb(52, 224, 161)
    val ORANGE = Color.rgb(255, 170, 40)
    val RED = Color.rgb(255, 90, 90)

    val BRAND_ORANGE = Color.rgb(255, 121, 0)
    val BRAND_MTN = Color.rgb(255, 204, 0)
    val BRAND_CAMTEL = Color.rgb(30, 136, 229)
    val WHATSAPP = Color.rgb(37, 211, 102)
}

enum class ButtonState { OFF, CONNECTING, ON }

/**
 * Gros bouton rond de connexion.
 * - OFF : disque sombre, anneau violet
 * - CONNECTING : arc qui tourne
 * - ON : disque vert avec ondes qui pulsent
 * Chaque appui déclenche un petit effet de rebond et une onde.
 */
class ConnectButton(context: Context) : View(context) {

    var state: ButtonState = ButtonState.OFF
        set(value) {
            if (field == value) return
            field = value
            updateAnimators()
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private var pulse = 0f
    private var spin = 0f
    private var burst = 1f

    private val pulseAnimator: ValueAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1800
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            pulse = it.animatedValue as Float
            invalidate()
        }
    }

    private val spinAnimator: ValueAnimator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 1100
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            spin = it.animatedValue as Float
            invalidate()
        }
    }

    private val burstAnimator: ValueAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 550
        interpolator = DecelerateInterpolator()
        addUpdateListener {
            burst = it.animatedValue as Float
            invalidate()
        }
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4.5f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rect = RectF()

    /** Texte affiché dans le disque, sous le symbole power (ex. « Connecter »). */
    var caption: String = ""
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = Color.WHITE
    }

    private fun updateAnimators() {
        when (state) {
            ButtonState.ON -> {
                spinAnimator.cancel()
                if (!pulseAnimator.isStarted) pulseAnimator.start()
            }
            ButtonState.CONNECTING -> {
                pulseAnimator.cancel()
                if (!spinAnimator.isStarted) spinAnimator.start()
            }
            ButtonState.OFF -> {
                pulseAnimator.cancel()
                spinAnimator.cancel()
                pulse = 0f
                spin = 0f
            }
        }
    }

    override fun performClick(): Boolean {
        playClick()
        return super.performClick()
    }

    private fun playClick() {
        burstAnimator.cancel()
        burst = 0f
        burstAnimator.start()

        animate().cancel()
        animate()
            .scaleX(0.92f)
            .scaleY(0.92f)
            .setDuration(90)
            .withEndAction {
                animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(220)
                    .setInterpolator(OvershootInterpolator())
                    .start()
            }
            .start()
    }

    private val sweepMatrix = Matrix()
    private var diskOff: Shader? = null
    private var diskOn: Shader? = null
    private var ringOff: SweepGradient? = null
    private var ringOn: SweepGradient? = null
    private var ringBusy: SweepGradient? = null

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val cx = w / 2f
        val cy = h / 2f
        val base = Math.max(Math.min(w, h) / 2f * 0.58f, 1f)
        val cyan = Color.rgb(125, 211, 252)
        diskOff = LinearGradient(cx, cy - base, cx, cy + base, Color.rgb(106, 122, 146), Color.rgb(72, 86, 112), Shader.TileMode.CLAMP)
        diskOn = LinearGradient(cx, cy - base, cx, cy + base, Color.rgb(52, 224, 161), Color.rgb(16, 150, 106), Shader.TileMode.CLAMP)
        ringOff = SweepGradient(cx, cy, intArrayOf(Palette.ACCENT, Palette.ACCENT2, Palette.ACCENT), null)
        ringOn = SweepGradient(cx, cy, intArrayOf(Palette.ACCENT, cyan, Palette.ACCENT), null)
        ringBusy = SweepGradient(
            cx, cy,
            intArrayOf(Palette.ACCENT, Palette.ACCENT2, Color.argb(0, Color.red(Palette.ACCENT2), Color.green(Palette.ACCENT2), Color.blue(Palette.ACCENT2))),
            floatArrayOf(0f, 0.28f, 1f)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val cx = width / 2f
        val cy = height / 2f
        val base = Math.min(width, height) / 2f * 0.62f
        val on = state == ButtonState.ON
        val accent = if (on) Palette.GREEN else Palette.ACCENT

        // Anneaux concentriques style NexoNet
        ringPaint.shader = null
        ringPaint.strokeWidth = 2.5f * density
        for (i in 0..3) {
            val r = base * (0.55f + i * 0.18f)
            ringPaint.color = accent
            ringPaint.alpha = if (on) 40 + i * 15 else 30 + i * 20
            canvas.drawCircle(cx, cy, r, ringPaint)
        }

        // Arc cyan épais (haut-droit) qui tourne en connexion
        val arcR = base * 0.92f
        rect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
        ringPaint.strokeWidth = 7f * density
        ringPaint.alpha = 255
        ringPaint.color = accent
        val start = if (state == ButtonState.CONNECTING) spin else -40f
        val sweep = if (state == ButtonState.CONNECTING) 110f else 140f
        canvas.drawArc(rect, start, sweep, false, ringPaint)

        // Petit arc secondaire
        ringPaint.strokeWidth = 3.5f * density
        ringPaint.alpha = 180
        canvas.drawArc(rect, start + 200f, 50f, false, ringPaint)
        ringPaint.strokeWidth = 3f * density

        // Ondes si connecté
        if (on) {
            for (i in 0..1) {
                val p = (pulse + i * 0.5f) % 1f
                ringPaint.color = Palette.GREEN
                ringPaint.alpha = (120 * (1f - p)).toInt()
                canvas.drawCircle(cx, cy, base + base * 0.45f * p, ringPaint)
            }
        }

        // Halo lumineux et disque central profond pour un bouton premium plus lisible.
        val diskRadius = base * 0.53f
        glowPaint.color = accent
        glowPaint.alpha = if (on) 42 else 30
        canvas.drawCircle(cx, cy, diskRadius * (1.18f + pulse * 0.035f), glowPaint)
        centerPaint.shader = LinearGradient(cx, cy - diskRadius, cx, cy + diskRadius,
            if (on) Color.rgb(24, 92, 72) else Color.rgb(31, 39, 75),
            if (on) Color.rgb(10, 48, 43) else Color.rgb(12, 18, 43), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, diskRadius, centerPaint)
        centerPaint.shader = null
        ringPaint.color = accent
        ringPaint.alpha = 110
        ringPaint.strokeWidth = 1.5f * density
        canvas.drawCircle(cx, cy, diskRadius, ringPaint)

        // Symbole power au centre (cyan)
        val hasCaption = caption.isNotEmpty()
        val r = base * (if (hasCaption) 0.22f else 0.28f)
        val iy = if (hasCaption) cy - base * 0.08f else cy
        iconPaint.color = accent
        iconPaint.strokeWidth = 5f * density
        rect.set(cx - r, iy - r, cx + r, iy + r)
        canvas.drawArc(rect, -50f, 280f, false, iconPaint)
        canvas.drawLine(cx, iy - r * 1.2f, cx, iy - r * 0.1f, iconPaint)
        iconPaint.strokeWidth = 4.5f * density

        if (hasCaption) {
            textPaint.typeface = Fonts.bold
            textPaint.textSize = 15f * density
            textPaint.color = Color.WHITE
            canvas.drawText(caption, cx, cy + base * 0.52f, textPaint)
        }
    }

    override fun onDetachedFromWindow() {
        pulseAnimator.cancel()
        spinAnimator.cancel()
        burstAnimator.cancel()
        super.onDetachedFromWindow()
    }
}

/** Barre de progression arrondie, dégradée et lumineuse. */
class RoundedBar(context: Context) : View(context) {

    var percent: Int = 0
        set(value) {
            field = value.coerceIn(0, 100)
            invalidate()
        }

    var barColor: Int = Color.rgb(139, 107, 255)
        set(value) {
            field = value
            shader = null
            invalidate()
        }

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(60, 160, 160, 170)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var shader: Shader? = null
    private var shaderWidth = 0f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val h = height.toFloat()
        val w = width.toFloat()
        val r = h / 2f

        canvas.drawRoundRect(0f, 0f, w, h, r, r, trackPaint)

        if (percent > 0) {
            val fillWidth = Math.max(h, w * percent / 100f)
            if (shader == null || shaderWidth != w) {
                shader = LinearGradient(0f, 0f, w, 0f, barColor, lighten(barColor, 0.45f), Shader.TileMode.CLAMP)
                shaderWidth = w
            }
            glowPaint.color = barColor
            glowPaint.alpha = 60
            canvas.drawRoundRect(0f, -h * 0.25f, fillWidth, h * 1.25f, r * 1.4f, r * 1.4f, glowPaint)
            fillPaint.shader = shader
            canvas.drawRoundRect(0f, 0f, fillWidth, h, r, r, fillPaint)
        }
    }
}

/** Écran de démarrage : anneau animé, logo et nom. */
class SplashView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private var progress = 0f
    private var spin = 0f

    private val progressAnimator: ValueAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1300
        interpolator = DecelerateInterpolator()
        addUpdateListener {
            progress = it.animatedValue as Float
            invalidate()
        }
    }

    private val spinAnimator: ValueAnimator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 1400
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            spin = it.animatedValue as Float
            invalidate()
        }
    }

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val ghostPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(245, 240, 255)
    }
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(27, 18, 54)
    }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
        textSize = 24f * density
        letterSpacing = 0.18f
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.MUTED
        textAlign = Paint.Align.CENTER
        textSize = 13f * density
    }
    private val rect = RectF()

    fun start() {
        progressAnimator.start()
        spinAnimator.start()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Palette.BG)

        val cx = width / 2f
        val cy = height / 2f - 40f * density
        val r = 62f * density * (0.8f + 0.2f * progress)

        // Emblème SHIFU : lettre S blanche dans un anneau de progression animé.
        ringPaint.color = Palette.ACCENT
        ringPaint.alpha = 255
        rect.set(cx - r, cy - r, cx + r, cy + r)
        canvas.drawArc(rect, spin, 90f, false, ringPaint)

        ghostPaint.color = if (Palette.isDark) Color.WHITE else Color.rgb(30, 32, 40)
        ghostPaint.alpha = (255 * progress).toInt()
        ghostPaint.textAlign = Paint.Align.CENTER
        ghostPaint.typeface = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.BOLD)
        ghostPaint.textSize = r * 1.58f
        val sBaseline = cy - (ghostPaint.ascent() + ghostPaint.descent()) / 2f
        canvas.drawText("S", cx, sBaseline, ghostPaint)

        titlePaint.color = Palette.TEXT
        titlePaint.alpha = (255 * progress).toInt()
        canvas.drawText("SHIFU VPN", cx, cy + r + 56f * density, titlePaint)

        subPaint.alpha = (200 * progress).toInt()
        canvas.drawText(I18n.t("Connexion sécurisée", "Secure connection"), cx, cy + r + 84f * density, subPaint)
    }

    override fun onDetachedFromWindow() {
        progressAnimator.cancel()
        spinAnimator.cancel()
        super.onDetachedFromWindow()
    }
}

/** Fantôme Spectre (même dessin que l'icône) : coordonnées d'une grille 108x108 centrée en (54, 54). */
internal fun ghostPath(cx: Float, cy: Float, k: Float): Path {
    fun x(v: Float) = cx + (v - 54f) * k
    fun y(v: Float) = cy + (v - 54f) * k

    val p = Path()
    p.moveTo(x(38f), y(54f))
    p.cubicTo(x(38f), y(42f), x(45f), y(33f), x(54f), y(33f))
    p.cubicTo(x(63f), y(33f), x(70f), y(42f), x(70f), y(54f))
    p.lineTo(x(70f), y(74f))
    p.lineTo(x(65.5f), y(70f))
    p.lineTo(x(61f), y(75f))
    p.lineTo(x(57.5f), y(70f))
    p.lineTo(x(54f), y(75f))
    p.lineTo(x(50.5f), y(70f))
    p.lineTo(x(47f), y(75f))
    p.lineTo(x(42.5f), y(70f))
    p.lineTo(x(38f), y(74f))
    p.close()
    return p
}

/** Dessine les deux yeux du fantôme. */
internal fun drawGhostEyes(canvas: Canvas, cx: Float, cy: Float, k: Float, paint: Paint) {
    for (ex in floatArrayOf(48.5f, 59.5f)) {
        val x = cx + (ex - 54f) * k
        val y = cy + (53f - 54f) * k
        canvas.drawOval(x - 2.8f * k, y - 3.6f * k, x + 2.8f * k, y + 3.6f * k, paint)
    }
}

/** Logo complet (carré arrondi + anneau + fantôme), utilisé dans le menu. */
class LogoView(context: Context) : View(context) {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(27, 18, 54) }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(139, 107, 255)
        strokeJoin = Paint.Join.ROUND
    }
    private val ghostPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(245, 240, 255) }
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(27, 18, 54) }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()
        val size = Math.min(w, h)
        val k = size / 108f
        val cx = w / 2f
        val cy = h / 2f

        canvas.drawRoundRect(0f, 0f, w, h, size * 0.24f, size * 0.24f, bgPaint)

        ringPaint.strokeWidth = 3f * k
        canvas.drawPath(aresHexPath(cx, cy, 40f * k), ringPaint)

        canvas.drawPath(aresMarkPath(cx, cy, k * 0.8f), ghostPaint)
    }
}
