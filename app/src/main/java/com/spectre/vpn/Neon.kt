package com.spectre.vpn

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator

/**
 * Cadre « verre néon » : fond dégradé, bordure dégradée, et un halo lumineux
 * (avec un point de lumière qui suit le doigt) quand `glow` monte vers 1.
 * Le halo est dessiné dans la marge `insetDp`, donc jamais coupé par la vue.
 */
internal class NeonDrawable(
    private val density: Float,
    private val radiusDp: Float,
    private val fillTop: Int,
    private val fillBottom: Int,
    private val edgeA: Int,
    private val edgeB: Int,
    private val glowColor: Int,
    private val insetDp: Float = 0f
) : Drawable() {

    var glow: Float = 0f
        set(value) {
            field = value
            invalidateSelf()
        }

    var spotX: Float = -1f
    var spotY: Float = -1f
    var animator: ValueAnimator? = null

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val spotPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val rect = RectF()
    private val edgeRect = RectF()
    private val clip = Path()

    private var fillShader: Shader? = null
    private var edgeShader: Shader? = null
    private var spotShader: Shader? = null

    override fun onBoundsChange(b: android.graphics.Rect) {
        super.onBoundsChange(b)
        val inset = insetDp * density
        val l = b.left + inset
        val t = b.top + inset
        val r = b.right - inset
        val btm = b.bottom - inset
        if (r <= l || btm <= t) return
        fillShader = LinearGradient(0f, t, 0f, btm, fillTop, fillBottom, Shader.TileMode.CLAMP)
        edgeShader = LinearGradient(l, t, r, btm, edgeA, edgeB, Shader.TileMode.CLAMP)
        val spotRadius = Math.max(r - l, btm - t) * 0.9f
        spotShader = RadialGradient(
            0f, 0f, Math.max(spotRadius, 1f),
            Color.argb(120, Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor)),
            Color.argb(0, Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor)),
            Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        val inset = insetDp * density
        rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)
        val r = radiusDp * density
        val g = glow

        // Halo lumineux autour du cadre
        if (g > 0.01f && inset > 0f) {
            val steps = 7
            for (i in 1..steps) {
                val t = i / steps.toFloat()
                haloPaint.color = glowColor
                haloPaint.alpha = (170f * g * (1f - t) * (1f - t)).toInt()
                haloPaint.strokeWidth = inset / steps * 2.4f
                val grow = inset * t
                canvas.drawRoundRect(
                    rect.left - grow, rect.top - grow, rect.right + grow, rect.bottom + grow,
                    r + grow, r + grow, haloPaint
                )
            }
        }

        // Fond
        fillPaint.shader = fillShader
        canvas.drawRoundRect(rect, r, r, fillPaint)

        // Point de lumière qui suit le doigt
        if (g > 0.01f && spotX >= 0f) {
            canvas.save()
            clip.reset()
            clip.addRoundRect(rect, r, r, Path.Direction.CW)
            canvas.clipPath(clip)
            canvas.translate(spotX, spotY)
            spotPaint.shader = spotShader
            spotPaint.alpha = (255f * g).toInt()
            canvas.drawCircle(0f, 0f, Math.max(rect.width(), rect.height()) * 0.9f, spotPaint)
            canvas.restore()
        }

        // Bordure dégradée
        val sw = (1.1f + 1.6f * g) * density
        edgePaint.strokeWidth = sw
        edgePaint.shader = edgeShader
        edgePaint.alpha = (200f + 55f * g).toInt()
        edgeRect.set(rect.left + sw / 2f, rect.top + sw / 2f, rect.right - sw / 2f, rect.bottom - sw / 2f)
        canvas.drawRoundRect(edgeRect, r, r, edgePaint)
    }

    override fun setAlpha(alpha: Int) {}

    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Anime le halo du cadre vers `target` (0 = éteint, 1 = allumé). */
internal fun NeonDrawable.animateGlow(target: Float, ms: Long) {
    animator?.cancel()
    val a = ValueAnimator.ofFloat(glow, target)
    a.duration = ms
    a.interpolator = DecelerateInterpolator()
    a.addUpdateListener { glow = it.animatedValue as Float }
    animator = a
    a.start()
}

/** Allume le cadre au toucher (lumière qui suit le doigt) et l'éteint doucement au relâchement. */
internal fun View.neonTouch(d: NeonDrawable, pressScale: Float = 0.97f) {
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                d.spotX = e.x
                d.spotY = e.y
                d.animateGlow(1f, 110)
                v.animate().scaleX(pressScale).scaleY(pressScale).setDuration(90).start()
            }
            MotionEvent.ACTION_MOVE -> {
                d.spotX = e.x
                d.spotY = e.y
                d.invalidateSelf()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                // Même pour un tapotement très court, l'éclat reste bien visible
                if (d.glow < 0.9f) d.glow = 0.9f
                d.animateGlow(0f, 700)
                v.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(260)
                    .setInterpolator(OvershootInterpolator())
                    .start()
            }
        }
        false
    }
}

/**
 * Fond « aurore » : deux nappes de lumière (couleur d'accent) qui dérivent lentement.
 * L'animation s'arrête quand l'écran n'est plus visible.
 */
internal class AuroraView(context: Context) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var shaderA: Shader? = null
    private var shaderB: Shader? = null
    private var radius = 1f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        radius = Math.max(Math.max(w, h) * 0.85f, 1f)
        shaderA = RadialGradient(0f, 0f, radius * 0.8f, withAlpha(Palette.ACCENT, 120), withAlpha(Palette.ACCENT, 0), Shader.TileMode.CLAMP)
        shaderB = RadialGradient(0f, 0f, radius * 0.7f, withAlpha(Palette.ACCENT2, 62), withAlpha(Palette.ACCENT2, 0), Shader.TileMode.CLAMP)
    }

    /** Deux nappes de lumière fixes (violet en haut à gauche, bleu à droite) : aucune animation, aucun coût. */
    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Palette.BG)
        paint.shader = shaderA
        canvas.save()
        canvas.translate(width * 0.12f, 0f)
        canvas.drawCircle(0f, 0f, radius, paint)
        canvas.restore()
        paint.shader = shaderB
        canvas.save()
        canvas.translate(width * 1.0f, height * 0.62f)
        canvas.drawCircle(0f, 0f, radius, paint)
        canvas.restore()
    }
}

internal fun withAlpha(color: Int, alpha: Int): Int =
    Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

internal fun lighten(color: Int, f: Float): Int = Color.rgb(
    (Color.red(color) + (255 - Color.red(color)) * f).toInt(),
    (Color.green(color) + (255 - Color.green(color)) * f).toInt(),
    (Color.blue(color) + (255 - Color.blue(color)) * f).toInt()
)

internal fun darken(color: Int, f: Float): Int = Color.rgb(
    (Color.red(color) * (1f - f)).toInt(),
    (Color.green(color) * (1f - f)).toInt(),
    (Color.blue(color) * (1f - f)).toInt()
)
