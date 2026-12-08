package com.example.egaliseur

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow

/** Affiche le spectre (échelle log) + 3 jauges de réglage conseillé. */
class SpectrumView(context: Context) : View(context) {

    private var analysis: Analysis? = null
    private val colors = intArrayOf(
        Color.rgb(255, 99, 71),   // basses
        Color.rgb(255, 200, 60),  // médiums
        Color.rgb(80, 180, 255)   // aigus
    )
    private val names = arrayOf("BASSES", "MÉDIUMS", "AIGUS")

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; strokeWidth = 3f; style = Paint.Style.STROKE
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER
    }
    private val grid = Paint().apply { color = Color.argb(60, 255, 255, 255); strokeWidth = 1f }
    private val path = Path()

    fun update(a: Analysis) {
        analysis = a
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        val a = analysis ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        val specH = h * 0.42f
        val d = resources.displayMetrics.density

        // ---------- Spectre ----------
        val fMin = 20f; val fMax = 20000f
        fun xOf(f: Float) = (ln(f / fMin) / ln(fMax / fMin)) * w

        // Zones colorées des bandes
        for (b in 0 until 3) {
            val (lo, hi) = AudioAnalyzer.BANDS[b]
            fill.color = Color.argb(40, Color.red(colors[b]), Color.green(colors[b]), Color.blue(colors[b]))
            canvas.drawRect(xOf(lo), 0f, xOf(hi), specH, fill)
        }
        text.textSize = 10 * d
        for (f in floatArrayOf(50f, 100f, 500f, 1000f, 5000f, 10000f)) {
            val x = xOf(f)
            canvas.drawLine(x, 0f, x, specH, grid)
            canvas.drawText(if (f >= 1000) "${(f / 1000).toInt()}k" else "${f.toInt()}", x, specH + 12 * d, text)
        }

        val binHz = a.sampleRate.toFloat() / (a.spectrumDb.size * 2)
        val dbTop = 0f; val dbBottom = -100f
        path.reset()
        var started = false
        // ~200 points répartis en log pour un tracé fluide
        val points = 200
        for (p in 0..points) {
            val f = fMin * (fMax / fMin).pow(p.toFloat() / points)
            val k = (f / binHz).toInt().coerceIn(1, a.spectrumDb.size - 1)
            val db = a.spectrumDb[k].coerceIn(dbBottom, dbTop)
            val y = specH * (dbTop - db) / (dbTop - dbBottom)
            val x = xOf(f)
            if (!started) { path.moveTo(x, y); started = true } else path.lineTo(x, y)
        }
        canvas.drawPath(path, line)

        // ---------- Jauges de réglage ----------
        val top = specH + 30 * d
        val bottom = h - 50 * d
        val mid = (top + bottom) / 2
        val range = (bottom - top) / 2
        val colW = w / 3

        canvas.drawLine(0f, mid, w, mid, grid)
        for (b in 0 until 3) {
            val cx = colW * b + colW / 2
            val g = a.suggestedDb[b]
            val y = mid - (g / AudioAnalyzer.MAX_GAIN) * range
            fill.color = colors[b]
            canvas.drawRect(cx - colW * 0.22f, minOf(mid, y), cx + colW * 0.22f, maxOf(mid, y), fill)

            text.textSize = 13 * d
            canvas.drawText(names[b], cx, bottom + 20 * d, text)
            text.textSize = 20 * d
            val sign = if (g >= 0) "+" else ""
            canvas.drawText("$sign${"%.1f".format(g)} dB", cx, bottom + 42 * d, text)

            text.textSize = 11 * d
            val hint = when {
                abs(g) < 1f -> "OK"
                g > 0 -> "▲ monter"
                else -> "▼ baisser"
            }
            canvas.drawText(hint, cx, top - 6 * d, text)
        }
    }
}
