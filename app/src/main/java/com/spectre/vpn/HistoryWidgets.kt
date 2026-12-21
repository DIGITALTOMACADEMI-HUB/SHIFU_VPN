package com.spectre.vpn

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.DecelerateInterpolator

/**
 * Histogramme des 7 derniers jours : les barres montent en douceur, la barre du jour est en dégradé,
 * un jour sans connexion reste un petit trait.
 */
class WeekBarsView(context: Context) : View(context) {

    private var values = LongArray(7)
    private var labels = Array(7) { "" }
    private var grow = 1f
    private val density = resources.displayMetrics.density

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var animator: ValueAnimator? = null

    init {
        trackPaint.color = Palette.STROKE
        trackPaint.alpha = 120
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 11f * density
        textPaint.typeface = Fonts.semi
        valuePaint.textAlign = Paint.Align.CENTER
        valuePaint.textSize = 10f * density
        valuePaint.typeface = Fonts.bold
    }

    fun setData(v: LongArray, l: Array<String>) {
        values = v
        labels = l
        play()
    }

    private fun play() {
        animator?.cancel()
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 800
        a.interpolator = DecelerateInterpolator(1.6f)
        a.addUpdateListener {
            grow = it.animatedValue as Float
            invalidate()
        }
        animator = a
        a.start()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val labelH = 22f * density
        val topPad = 16f * density
        val chartH = h - labelH - topPad
        val n = values.size
        if (n == 0 || chartH <= 0f) return

        val gap = 10f * density
        val barW = (w - gap * (n - 1)) / n
        var max = 1L
        for (v in values) if (v > max) max = v

        for (i in 0 until n) {
            val x = i * (barW + gap)
            // Rail
            rect.set(x, topPad, x + barW, topPad + chartH)
            canvas.drawRoundRect(rect, barW / 2f, barW / 2f, trackPaint)

            // Barre (minimum visible)
            val ratio = if (values[i] <= 0L) 0f else Math.max(0.08f, values[i].toFloat() / max.toFloat())
            val bh = Math.max(6f * density, chartH * ratio * grow)
            val top = topPad + chartH - bh
            rect.set(x, top, x + barW, topPad + chartH)
            val today = i == n - 1
            if (values[i] <= 0L) {
                barPaint.shader = null
                barPaint.color = Palette.STROKE
                barPaint.alpha = 255
            } else if (today) {
                barPaint.alpha = 255
                barPaint.shader = LinearGradient(
                    0f, top, 0f, topPad + chartH, Palette.ACCENT2, Palette.ACCENT, Shader.TileMode.CLAMP
                )
            } else {
                barPaint.shader = null
                barPaint.color = Palette.ACCENT
                barPaint.alpha = 120
            }
            canvas.drawRoundRect(rect, barW / 2f, barW / 2f, barPaint)

            // Valeur au-dessus du plus haut
            if (values[i] == max && values[i] > 0L && grow > 0.9f) {
                valuePaint.color = Palette.TEXT
                canvas.drawText(compact(values[i]), x + barW / 2f, top - 5f * density, valuePaint)
            }

            textPaint.color = if (today) Palette.TEXT else Palette.MUTED
            canvas.drawText(labels[i], x + barW / 2f, h - 5f * density, textPaint)
        }
    }

    private fun compact(b: Long): String = when {
        b < 1024L * 1024L -> String.format("%d Ko", b / 1024L)
        b < 1024L * 1024L * 1024L -> String.format("%d Mo", b / (1024L * 1024L))
        else -> String.format("%.1f Go", b / (1024.0 * 1024.0 * 1024.0))
    }
}
