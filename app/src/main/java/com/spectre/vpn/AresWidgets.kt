package com.spectre.vpn

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator

/**
 * Courbe animée des statistiques (ping ou débit).
 * - la série A est tracée en couleur 1 avec un dégradé dessous,
 * - la série B (optionnelle) est tracée en couleur 2,
 * - un point pulsant marque la dernière valeur,
 * - sans données, un point balaie la ligne de base (l'écran reste vivant).
 * Les valeurs négatives (échec de mesure) sont ignorées.
 */
class SparkView(context: Context) : View(context) {

    companion object {
        const val POINTS = 30
    }

    private val density = resources.displayMetrics.density
    private var seriesA: List<Float> = emptyList()
    private var seriesB: List<Float> = emptyList()
    private var phase = 0f

    var colorA: Int = Palette.ACCENT2
        set(value) {
            field = value
            shaderA = null
            invalidate()
        }

    var colorB: Int = Palette.ACCENT
        set(value) {
            field = value
            shaderB = null
            invalidate()
        }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = Color.argb(40, 150, 160, 190)
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private var shaderA: Shader? = null
    private var shaderB: Shader? = null
    private val linePath = Path()
    private val fillPath = Path()

    private val animator: ValueAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1800
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    private var slide = 0f
    private var slideAnim: ValueAnimator? = null

    fun setData(a: List<Float>, b: List<Float> = emptyList()) {
        val fresh = a.isNotEmpty() && (a.size != seriesA.size || a.last() != seriesA.last())
        seriesA = a
        seriesB = b
        if (fresh) {
            slideAnim?.cancel()
            val an = ValueAnimator.ofFloat(1f, 0f)
            an.duration = 520
            an.interpolator = DecelerateInterpolator()
            an.addUpdateListener {
                slide = it.animatedValue as Float
                invalidate()
            }
            slideAnim = an
            an.start()
        } else {
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        shaderA = null
        shaderB = null
    }

    private fun fillShader(color: Int): Shader =
        LinearGradient(
            0f, 0f, 0f, height.toFloat(),
            Color.argb(90, Color.red(color), Color.green(color), Color.blue(color)),
            Color.argb(0, Color.red(color), Color.green(color), Color.blue(color)),
            Shader.TileMode.CLAMP
        )

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val padTop = 8f * density
        val padBottom = 6f * density
        val usable = Math.max(h - padTop - padBottom, 1f)

        // Quadrillage
        for (i in 0..2) {
            val y = padTop + usable * i / 2f
            canvas.drawLine(0f, y, w, y, gridPaint)
        }

        var max = 1f
        for (v in seriesA) if (v > max) max = v
        for (v in seriesB) if (v > max) max = v
        max *= 1.25f

        val hasData = seriesA.any { it >= 0f } || seriesB.any { it >= 0f }

        if (!hasData) {
            // Veille : un point balaie la ligne de base
            val x = w * phase
            val y = padTop + usable
            dotPaint.color = colorA
            dotPaint.alpha = 200
            canvas.drawCircle(x, y, 3.5f * density, dotPaint)
            dotPaint.alpha = 60
            canvas.drawCircle(x - 14f * density, y, 2.5f * density, dotPaint)
            return
        }

        if (shaderA == null) shaderA = fillShader(colorA)
        if (shaderB == null) shaderB = fillShader(colorB)

        drawSeries(canvas, seriesB, colorB, shaderB, max, w, padTop, usable, false)
        drawSeries(canvas, seriesA, colorA, shaderA, max, w, padTop, usable, true)
    }

    private fun drawSeries(
        canvas: Canvas,
        data: List<Float>,
        color: Int,
        shader: Shader?,
        max: Float,
        w: Float,
        padTop: Float,
        usable: Float,
        pulse: Boolean
    ) {
        if (data.isEmpty()) return

        val xs = ArrayList<Float>()
        val ys = ArrayList<Float>()
        val offset = POINTS - data.size
        val step = w / (POINTS - 1).toFloat()
        for (i in data.indices) {
            val v = data[i]
            if (v < 0f) continue
            xs.add((offset + i + slide) * step)
            ys.add(padTop + usable * (1f - Math.min(v / max, 1f)))
        }
        if (xs.isEmpty()) return

        linePath.reset()
        fillPath.reset()
        linePath.moveTo(xs[0], ys[0])
        fillPath.moveTo(xs[0], padTop + usable)
        fillPath.lineTo(xs[0], ys[0])
        for (i in 1 until xs.size) {
            val mx = (xs[i - 1] + xs[i]) / 2f
            val my = (ys[i - 1] + ys[i]) / 2f
            linePath.quadTo(xs[i - 1], ys[i - 1], mx, my)
            fillPath.quadTo(xs[i - 1], ys[i - 1], mx, my)
        }
        linePath.lineTo(xs[xs.size - 1], ys[ys.size - 1])
        fillPath.lineTo(xs[xs.size - 1], ys[ys.size - 1])
        fillPath.lineTo(xs[xs.size - 1], padTop + usable)
        fillPath.close()

        if (pulse) {
            fillPaint.shader = shader
            canvas.drawPath(fillPath, fillPaint)
            fillPaint.shader = null
        }

        linePaint.color = color
        canvas.drawPath(linePath, linePaint)

        // Dernier point : cœur plein + onde qui s'élargit
        val lx = xs[xs.size - 1]
        val ly = ys[ys.size - 1]
        dotPaint.color = color
        dotPaint.alpha = 255
        canvas.drawCircle(lx, ly, 3.6f * density, dotPaint)
        if (pulse) {
            dotPaint.alpha = (150 * (1f - phase)).toInt()
            canvas.drawCircle(lx, ly, (3.6f + 9f * phase) * density, dotPaint)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!animator.isStarted) animator.start()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) {
            if (!animator.isStarted) animator.start()
        } else {
            animator.cancel()
        }
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }
}

/**
 * Emblème ARES sur une grille 108x108 centrée en (cx, cy) : un « A » découpé.
 * Le trou du A est obtenu avec la règle de remplissage EVEN_ODD.
 */
internal fun aresMarkPath(cx: Float, cy: Float, k: Float): Path {
    fun x(v: Float) = cx + (v - 54f) * k
    fun y(v: Float) = cy + (v - 54f) * k

    val p = Path()
    p.fillType = Path.FillType.EVEN_ODD
    // Contour extérieur
    p.moveTo(x(54f), y(27f))
    p.lineTo(x(84f), y(81f))
    p.lineTo(x(71f), y(81f))
    p.lineTo(x(65f), y(70f))
    p.lineTo(x(43f), y(70f))
    p.lineTo(x(37f), y(81f))
    p.lineTo(x(24f), y(81f))
    p.close()
    // Trou triangulaire
    p.moveTo(x(54f), y(47f))
    p.lineTo(x(60.5f), y(59f))
    p.lineTo(x(47.5f), y(59f))
    p.close()
    return p
}

/** Hexagone (anneau) centré, rayon r (en pixels), pointe en haut. */
internal fun aresHexPath(cx: Float, cy: Float, r: Float): Path {
    val p = Path()
    for (i in 0..5) {
        val a = Math.toRadians((-90 + 60 * i).toDouble())
        val px = cx + (r * Math.cos(a)).toFloat()
        val py = cy + (r * Math.sin(a)).toFloat()
        if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
    }
    p.close()
    return p
}

enum class IconKind {
    HOME, USER, CARD, TERMINAL, SHIELD, KEY, CLOCK, BARS, PULSE, COPY, TRASH, DOWNLOAD,
    BELL, PHONE, CALENDAR, CHEVRON, LOCK, CHECK, WARN, POWER, CHAT, GEAR
}

private fun lerpColor(a: Int, b: Int, t: Float): Int = Color.argb(
    (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t).toInt(),
    (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
    (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
    (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
)

/**
 * Icône dessinée en traits fins arrondis (grille 24x24), sans image ni police.
 * - tint : couleur au repos ; activeTint : couleur quand l'icône est active.
 * - setActive(true) : la couleur passe doucement à activeTint, l'icône grossit un peu
 *   et un halo d'accent apparaît derrière (barre de navigation).
 */
class IconView(context: Context, private val kind: IconKind) : View(context) {

    var tint: Int = Palette.MUTED
        set(value) {
            field = value
            invalidate()
        }

    var activeTint: Int = Palette.TEXT

    /** false : pas de halo derrière l'icône (la barre du bas dessine sa propre tuile). */
    var halo: Boolean = true

    private var progress = 0f
    private var target = 0f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.9f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    private val rect = android.graphics.RectF()

    private val animator: ValueAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 220
        addUpdateListener {
            val f = it.animatedValue as Float
            progress = progress + (target - progress) * f
            invalidate()
        }
    }

    fun setActive(on: Boolean) {
        val t = if (on) 1f else 0f
        if (t == target) return
        target = t
        animator.cancel()
        animator.start()
    }

    private fun poly(c: Canvas, vararg v: Float) {
        path.reset()
        path.moveTo(v[0], v[1])
        var i = 2
        while (i < v.size) {
            path.lineTo(v[i], v[i + 1])
            i += 2
        }
        c.drawPath(path, paint)
    }

    private fun line(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float) {
        c.drawLine(x1, y1, x2, y2, paint)
    }

    private fun box(c: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float) {
        rect.set(l, t, r, b)
        c.drawRoundRect(rect, rad, rad, paint)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = Math.min(width, height).toFloat()
        if (s <= 0f) return
        val cx = width / 2f
        val cy = height / 2f

        if (halo && progress > 0.01f) {
            glowPaint.color = Palette.ACCENT
            glowPaint.alpha = (60 * progress).toInt()
            canvas.drawCircle(cx, cy, s * (0.55f + 0.15f * progress), glowPaint)
        }

        val sc = s / 24f * (1f + (if (halo) 0.1f else 0.06f) * progress)
        paint.color = lerpColor(tint, activeTint, progress)

        canvas.save()
        canvas.translate(cx - 12f * sc, cy - 12f * sc)
        canvas.scale(sc, sc)

        when (kind) {
            IconKind.HOME -> {
                poly(canvas, 3f, 11.5f, 12f, 3.5f, 21f, 11.5f)
                poly(canvas, 5.5f, 10f, 5.5f, 20f, 9.8f, 20f, 9.8f, 14.5f, 14.2f, 14.5f, 14.2f, 20f, 18.5f, 20f, 18.5f, 10f)
            }
            IconKind.USER -> {
                canvas.drawCircle(12f, 8f, 4f, paint)
                path.reset()
                path.moveTo(4.5f, 20.5f)
                path.cubicTo(4.5f, 16.5f, 8f, 14.5f, 12f, 14.5f)
                path.cubicTo(16f, 14.5f, 19.5f, 16.5f, 19.5f, 20.5f)
                canvas.drawPath(path, paint)
            }
            IconKind.CARD -> {
                box(canvas, 3f, 5.5f, 21f, 18.5f, 3f)
                line(canvas, 3f, 10f, 21f, 10f)
                line(canvas, 6.5f, 14.5f, 10.5f, 14.5f)
            }
            IconKind.TERMINAL -> {
                box(canvas, 3f, 4f, 21f, 20f, 3.5f)
                poly(canvas, 7.5f, 9f, 11f, 12f, 7.5f, 15f)
                line(canvas, 13f, 15f, 17f, 15f)
            }
            IconKind.SHIELD -> {
                path.reset()
                path.moveTo(12f, 3f)
                path.lineTo(19.5f, 6f)
                path.lineTo(19.5f, 12f)
                path.cubicTo(19.5f, 16.5f, 16.5f, 19.5f, 12f, 21f)
                path.cubicTo(7.5f, 19.5f, 4.5f, 16.5f, 4.5f, 12f)
                path.lineTo(4.5f, 6f)
                path.close()
                canvas.drawPath(path, paint)
                poly(canvas, 8.8f, 12f, 11f, 14.2f, 15.2f, 9.8f)
            }
            IconKind.KEY -> {
                canvas.drawCircle(7.5f, 12f, 3.5f, paint)
                line(canvas, 11f, 12f, 21f, 12f)
                line(canvas, 17.5f, 12f, 17.5f, 15.5f)
                line(canvas, 20.5f, 12f, 20.5f, 14.5f)
            }
            IconKind.CLOCK -> {
                canvas.drawCircle(12f, 12f, 9f, paint)
                poly(canvas, 12f, 7f, 12f, 12f, 15.5f, 14f)
            }
            IconKind.BARS -> {
                line(canvas, 6f, 20f, 6f, 13f)
                line(canvas, 12f, 20f, 12f, 5f)
                line(canvas, 18f, 20f, 18f, 10f)
            }
            IconKind.PULSE -> {
                poly(canvas, 3f, 12f, 7f, 12f, 9.5f, 5.5f, 14f, 18.5f, 16.5f, 12f, 21f, 12f)
            }
            IconKind.COPY -> {
                box(canvas, 9f, 9f, 20.5f, 20.5f, 2.5f)
                path.reset()
                path.moveTo(5.5f, 15f)
                path.lineTo(5.5f, 6.5f)
                path.quadTo(5.5f, 4f, 8f, 4f)
                path.lineTo(14.5f, 4f)
                canvas.drawPath(path, paint)
            }
            IconKind.TRASH -> {
                line(canvas, 4f, 7f, 20f, 7f)
                poly(canvas, 9f, 7f, 9f, 4f, 15f, 4f, 15f, 7f)
                poly(canvas, 6f, 7f, 7f, 20f, 17f, 20f, 18f, 7f)
                line(canvas, 10f, 11f, 10f, 16f)
                line(canvas, 14f, 11f, 14f, 16f)
            }
            IconKind.BELL -> {
                path.reset()
                path.moveTo(5.5f, 17f)
                path.cubicTo(6.8f, 15.8f, 7.3f, 14.4f, 7.3f, 11f)
                path.cubicTo(7.3f, 7.6f, 9.3f, 5.4f, 12f, 5.4f)
                path.cubicTo(14.7f, 5.4f, 16.7f, 7.6f, 16.7f, 11f)
                path.cubicTo(16.7f, 14.4f, 17.2f, 15.8f, 18.5f, 17f)
                path.close()
                canvas.drawPath(path, paint)
                line(canvas, 12f, 3.2f, 12f, 5.4f)
                path.reset()
                path.moveTo(9.8f, 19.8f)
                path.quadTo(12f, 22.2f, 14.2f, 19.8f)
                canvas.drawPath(path, paint)
            }
            IconKind.PHONE -> {
                box(canvas, 7f, 3f, 17f, 21f, 2.6f)
                line(canvas, 10.5f, 18f, 13.5f, 18f)
            }
            IconKind.CALENDAR -> {
                box(canvas, 4f, 5.5f, 20f, 20f, 3f)
                line(canvas, 4f, 10f, 20f, 10f)
                line(canvas, 8.5f, 3.5f, 8.5f, 7f)
                line(canvas, 15.5f, 3.5f, 15.5f, 7f)
            }
            IconKind.CHEVRON -> {
                poly(canvas, 9f, 5.5f, 15.5f, 12f, 9f, 18.5f)
            }
            IconKind.LOCK -> {
                box(canvas, 5.5f, 10.5f, 18.5f, 20.5f, 3f)
                path.reset()
                path.moveTo(8.5f, 10.5f)
                path.lineTo(8.5f, 8f)
                path.cubicTo(8.5f, 3.2f, 15.5f, 3.2f, 15.5f, 8f)
                path.lineTo(15.5f, 10.5f)
                canvas.drawPath(path, paint)
                line(canvas, 12f, 14.5f, 12f, 16.5f)
            }
            IconKind.CHECK -> {
                canvas.drawCircle(12f, 12f, 9f, paint)
                poly(canvas, 8f, 12.3f, 11f, 15.3f, 16.2f, 9.2f)
            }
            IconKind.WARN -> {
                poly(canvas, 12f, 4f, 21f, 19.5f, 3f, 19.5f, 12f, 4f)
                line(canvas, 12f, 10f, 12f, 14f)
                line(canvas, 12f, 16.6f, 12f, 16.8f)
            }
            IconKind.POWER -> {
                rect.set(6f, 6f, 18f, 18f)
                canvas.drawArc(rect, -50f, 280f, false, paint)
                line(canvas, 12f, 3.5f, 12f, 11f)
            }
            IconKind.CHAT -> {
                box(canvas, 3.5f, 4.5f, 20.5f, 16.5f, 4f)
                poly(canvas, 8.5f, 16.5f, 8.5f, 21f, 13f, 16.5f)
                line(canvas, 8f, 10.5f, 16f, 10.5f)
            }
            IconKind.GEAR -> {
                canvas.drawCircle(12f, 12f, 3.2f, paint)
                canvas.drawCircle(12f, 12f, 7.4f, paint)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val c = Math.cos(a).toFloat()
                    val s = Math.sin(a).toFloat()
                    line(canvas, 12f + c * 7.4f, 12f + s * 7.4f, 12f + c * 10.3f, 12f + s * 10.3f)
                }
            }
            IconKind.DOWNLOAD -> {
                line(canvas, 12f, 4f, 12f, 15f)
                poly(canvas, 7.5f, 10.5f, 12f, 15f, 16.5f, 10.5f)
                line(canvas, 5f, 20f, 19f, 20f)
            }
        }
        canvas.restore()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }
}


/**
 * Anneau de progression (pourcentage consommé) avec un texte au centre.
 * Dessiné avec un arc à bouts arrondis et un dégradé de la couleur 1 vers la couleur 2.
 */
class RingView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density

    var percent: Int = 0
        set(value) {
            field = value.coerceIn(0, 100)
            invalidate()
        }

    var centerText: String = "0%"
        set(value) {
            field = value
            invalidate()
        }

    var colorA: Int = Palette.ACCENT
        set(value) {
            field = value
            shader = null
            invalidate()
        }

    var colorB: Int = Palette.ACCENT2
        set(value) {
            field = value
            shader = null
            invalidate()
        }

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(60, 150, 170, 200)
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    private val box = android.graphics.RectF()
    private var shader: Shader? = null

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        shader = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val stroke = 9f * density
        val r = Math.min(w, h) / 2f - stroke
        if (r <= 0f) return
        val cx = w / 2f
        val cy = h / 2f
        box.set(cx - r, cy - r, cx + r, cy + r)

        trackPaint.strokeWidth = stroke
        canvas.drawCircle(cx, cy, r, trackPaint)

        if (percent > 0) {
            if (shader == null) {
                shader = LinearGradient(cx - r, cy - r, cx + r, cy + r, colorA, colorB, Shader.TileMode.CLAMP)
            }
            arcPaint.strokeWidth = stroke
            arcPaint.shader = shader
            canvas.drawArc(box, -90f, 360f * percent / 100f, false, arcPaint)
            arcPaint.shader = null
        } else {
            // Petit point de départ, comme sur la maquette
            arcPaint.strokeWidth = stroke
            arcPaint.color = colorB
            canvas.drawPoint(cx, cy - r, arcPaint)
        }

        textPaint.color = Palette.TEXT
        textPaint.textSize = r * 0.62f
        val off = (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(centerText, cx, cy - off, textPaint)
    }
}


/**
 * Point « en direct » : à chaque mesure, deux ondes sonar s'élargissent autour du point.
 */
class PulseDotView(context: Context) : View(context) {

    var dotColor: Int = Palette.MUTED
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private var t = 1f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val anim: ValueAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1100
        interpolator = LinearInterpolator()
        addUpdateListener {
            t = it.animatedValue as Float
            invalidate()
        }
    }

    fun ping() {
        anim.cancel()
        anim.start()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val core = 3.6f * density
        val maxR = Math.min(width, height) / 2f

        if (t < 1f) {
            for (k in 0..1) {
                val p = (t * 1.3f - k * 0.3f).coerceIn(0f, 1f)
                if (p > 0f && p < 1f) {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 1.6f * density
                    paint.color = dotColor
                    paint.alpha = (170 * (1f - p)).toInt()
                    canvas.drawCircle(cx, cy, core + (maxR - core) * p, paint)
                }
            }
        }
        paint.style = Paint.Style.FILL
        paint.color = dotColor
        paint.alpha = 255
        val bump = if (t < 1f) 1f + 0.35f * (1f - t) else 1f
        canvas.drawCircle(cx, cy, core * bump, paint)
    }

    override fun onDetachedFromWindow() {
        anim.cancel()
        super.onDetachedFromWindow()
    }
}

/**
 * Jauge de ping : dégradé vert → orange → rouge (0 à 400 ms). Le curseur glisse jusqu'à la valeur
 * avec un petit rebond ; en attente de mesure, un reflet balaie la jauge.
 */
class PingMeterView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private var pos = 0f
    private var hasValue = false
    private var shimmer = 0f
    private var moveAnim: ValueAnimator? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shimmerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9.5f * density }
    private val rect = RectF()
    private val matrix2 = Matrix()
    private val evaluator = ArgbEvaluator()
    private var trackShader: Shader? = null
    private var shimmerShader: Shader? = null

    private val stops = floatArrayOf(0f, 0.25f, 0.6f, 1f)

    private val shimmerAnim: ValueAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1500
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            shimmer = it.animatedValue as Float
            if (!hasValue) invalidate()
        }
    }

    private fun padX(): Float = 9f * density

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val l = padX()
        val r = w - padX()
        trackShader = LinearGradient(
            l, 0f, r, 0f,
            intArrayOf(Palette.GREEN, Palette.GREEN, Palette.ORANGE, Palette.RED), stops, Shader.TileMode.CLAMP
        )
        val band = (r - l) * 0.3f
        shimmerShader = LinearGradient(
            0f, 0f, band, 0f,
            intArrayOf(Color.argb(0, 255, 255, 255), Color.argb(120, 255, 255, 255), Color.argb(0, 255, 255, 255)),
            null, Shader.TileMode.CLAMP
        )
    }

    private fun colorAt(p: Float): Int {
        val c = intArrayOf(Palette.GREEN, Palette.GREEN, Palette.ORANGE, Palette.RED)
        for (i in 1 until stops.size) {
            if (p <= stops[i]) {
                val f = (p - stops[i - 1]) / (stops[i] - stops[i - 1])
                return evaluator.evaluate(f.coerceIn(0f, 1f), c[i - 1], c[i]) as Int
            }
        }
        return c[c.size - 1]
    }

    fun setPing(ms: Int) {
        val target = (ms / 400f).coerceIn(0f, 1f)
        moveAnim?.cancel()
        val from = if (hasValue) pos else 0f
        hasValue = true
        val a = ValueAnimator.ofFloat(from, target)
        a.duration = 700
        a.interpolator = OvershootInterpolator(1.4f)
        a.addUpdateListener {
            pos = (it.animatedValue as Float).coerceIn(0f, 1f)
            invalidate()
        }
        moveAnim = a
        a.start()
    }

    fun reset() {
        moveAnim?.cancel()
        hasValue = false
        pos = 0f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val l = padX()
        val r = width - padX()
        val barH = 6f * density
        val cy = 11f * density
        rect.set(l, cy - barH / 2f, r, cy + barH / 2f)
        val rad = barH / 2f

        // Piste atténuée
        trackPaint.shader = trackShader
        trackPaint.alpha = 70
        canvas.drawRoundRect(rect, rad, rad, trackPaint)

        val mx = l + (r - l) * pos
        if (hasValue) {
            // Partie allumée jusqu'au curseur
            canvas.save()
            canvas.clipRect(l, 0f, mx, height.toFloat())
            trackPaint.alpha = 255
            canvas.drawRoundRect(rect, rad, rad, trackPaint)
            canvas.restore()

            // Curseur
            val mc = colorAt(pos)
            markerPaint.style = Paint.Style.FILL
            markerPaint.color = mc
            markerPaint.alpha = 70
            canvas.drawCircle(mx, cy, 10f * density, markerPaint)
            markerPaint.alpha = 255
            markerPaint.color = Color.WHITE
            canvas.drawCircle(mx, cy, 6.5f * density, markerPaint)
            markerPaint.color = mc
            canvas.drawCircle(mx, cy, 3.8f * density, markerPaint)
        } else {
            // En attente : reflet qui balaie la jauge
            val band = (r - l) * 0.3f
            val x = l - band + (r - l + band) * shimmer
            matrix2.setTranslate(x, 0f)
            shimmerShader?.setLocalMatrix(matrix2)
            shimmerPaint.shader = shimmerShader
            canvas.save()
            canvas.clipRect(l, 0f, r, height.toFloat())
            canvas.drawRoundRect(rect, rad, rad, shimmerPaint)
            canvas.restore()
        }

        // Graduations
        textPaint.color = Palette.MUTED
        val ty = cy + 20f * density
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("0", l, ty, textPaint)
        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("100", l + (r - l) * 0.25f, ty, textPaint)
        canvas.drawText("200", l + (r - l) * 0.5f, ty, textPaint)
        textPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("400+ ms", r, ty, textPaint)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!shimmerAnim.isStarted) shimmerAnim.start()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) {
            if (!shimmerAnim.isStarted) shimmerAnim.start()
        } else {
            shimmerAnim.cancel()
        }
    }

    override fun onDetachedFromWindow() {
        shimmerAnim.cancel()
        moveAnim?.cancel()
        super.onDetachedFromWindow()
    }
}
