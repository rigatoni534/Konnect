package com.konnect.app.ui.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws the Material 3 Expressive style wavy battery ring as a bitmap, for places Compose can't
 * render: notifications and home-screen widgets.
 */
object RingBitmap {
    fun render(
        percent: Int,
        charging: Boolean,
        size: Int,
        indicator: Int,
        track: Int,
        text: Int,
        background: Int? = null,
    ): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = size / 2f
        val stroke = size * 0.075f
        val radius = size / 2f - stroke * 1.6f
        background?.let {
            c.drawCircle(cx, cx, size / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = it })
        }
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
            color = track
        }
        val wavePaint = Paint(trackPaint).apply { color = indicator }

        val p = percent.coerceIn(0, 100) / 100f
        val start = -PI / 2
        val sweep = 2 * PI * p
        val gap = 0.35 // radians between the indicator and the track

        // Track: plain arc for the remaining part.
        if (p < 1f) {
            val path = Path()
            val trackStart = start + sweep + gap
            val trackSweep = 2 * PI - sweep - 2 * gap
            if (trackSweep > 0) {
                val steps = 90
                for (i in 0..steps) {
                    val a = trackStart + trackSweep * i / steps
                    val x = cx + radius * cos(a).toFloat()
                    val y = cx + radius * sin(a).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                c.drawPath(path, trackPaint)
            }
        }
        // Indicator: wavy arc (radius oscillates along the sweep).
        if (p > 0f) {
            val path = Path()
            val waves = 12.0
            val amp = stroke * (if (charging) 0.55f else 0.35f)
            val steps = (240 * p).toInt().coerceAtLeast(8)
            for (i in 0..steps) {
                val a = start + sweep * i / steps
                val r = radius + amp * sin(a * waves).toFloat()
                val x = cx + r * cos(a).toFloat()
                val y = cx + r * sin(a).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            c.drawPath(path, wavePaint)
        }
        val label = if (percent >= 0) "$percent" else "–"
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = text
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = size * if (label.length >= 3) 0.24f else 0.3f
        }
        val y = cx - (tp.descent() + tp.ascent()) / 2 - if (charging) size * 0.05f else 0f
        c.drawText(label, cx, y, tp)
        if (charging) {
            tp.textSize = size * 0.16f
            c.drawText("⚡", cx, y + size * 0.2f, tp)
        }
        return bmp
    }
}
