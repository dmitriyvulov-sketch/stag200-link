package com.stag200.link

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/**
 * 2D-карта STAG: ось X — время впрыска (мс), ось Y — давление MAP (бар).
 * Синяя линия — точки, собранные на бензине; зелёная — на газу.
 * Линия рисуется, когда точек достаточно (как в PC-программе).
 */
class Map2DView(context: Context) : View(context) {

    private val petrol = HashMap<Int, FloatArray>()   // бин 0.1 мс → [сумма MAP, кол-во]
    private val gas = HashMap<Int, FloatArray>()

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F141C") }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#22454F")
        strokeWidth = dp(0.7f)
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(dp(2f), dp(3f)), 0f)
    }
    private val gridSolid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1E3A44")
        strokeWidth = dp(0.8f)
    }
    private val axis = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4A8A9A")
        strokeWidth = dp(1.1f)
    }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#BFD6DE")
        textSize = sp(9.5f)
    }
    private val txtSmall = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#7FA8B4")
        textSize = sp(8f)
    }
    private val petrolLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3B82F6")
        strokeWidth = dp(2.2f)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val gasLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#22C55E")
        strokeWidth = dp(2.2f)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val petrolDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#3B82F6") }
    private val gasDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#22C55E") }

    private fun dp(f: Float) = f * resources.displayMetrics.density
    private fun sp(f: Float) = f * resources.displayMetrics.scaledDensity

    /** Точка: время впрыска (мс) и MAP (бар). */
    fun addSample(petrolMs: Float, mapBar: Float, onGas: Boolean) {
        if (petrolMs <= 0.1f || petrolMs > 40f || mapBar <= 0f) return
        val bin = (petrolMs * 10f).toInt().coerceIn(0, 400)
        val target = if (onGas) gas else petrol
        val cur = target[bin]
        if (cur == null) target[bin] = floatArrayOf(mapBar, 1f)
        else { cur[0] += mapBar; cur[1] += 1f }
        invalidate()
    }

    fun clearAll() {
        petrol.clear()
        gas.clear()
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        c.drawColor(Color.parseColor("#0F141C"))

        val padL = dp(40f)
        val padR = dp(14f)
        val padB = dp(24f)
        val padT = dp(12f)
        val plotW = width - padL - padR
        val plotH = height - padT - padB
        if (plotW <= 0 || plotH <= 0) return

        // автомасштаб
        var maxMs = 6f
        var maxMap = 0.6f
        for (h in listOf(petrol, gas)) {
            for ((bin, v) in h) {
                maxMs = maxOf(maxMs, bin / 10f)
                if (v[1] > 0f) maxMap = maxOf(maxMap, v[0] / v[1])
            }
        }
        maxMs = (maxMs * 1.15f).coerceIn(3f, 30f)
        maxMap = (maxMap * 1.15f).coerceIn(0.3f, 1.0f)

        fun px(ms: Float) = padL + (ms / maxMs) * plotW
        fun py(map: Float) = padT + plotH - (map / maxMap) * plotH

        // сетка
        val stepX = if (maxMs <= 10f) 1 else 2
        var ms = 0
        while (ms <= maxMs.toInt()) {
            val x = px(ms.toFloat())
            c.drawLine(x, padT, x, padT + plotH, if (ms % 5 == 0) gridSolid else grid)
            if (ms % 5 == 0) c.drawText(ms.toString(), x - dp(5f), padT + plotH + sp(11f), txt)
            ms += stepX
        }
        for (i in 0..5) {
            val v = maxMap * i / 5f
            val y = py(v)
            c.drawLine(padL, y, padL + plotW, y, if (i % 1 == 0) gridSolid else grid)
            c.drawText(String.format(java.util.Locale.US, "%.1f", v).replace('.', ','),
                dp(4f), y + sp(3f), txt)
        }

        // оси
        c.drawLine(padL, padT, padL, padT + plotH, axis)
        c.drawLine(padL, padT + plotH, padL + plotW, padT + plotH, axis)
        c.drawText("MAP, бар", dp(4f), padT - dp(3f), txtSmall)
        c.drawText("Время впрыска [мс]", padL + plotW / 2f - dp(38f), padT + plotH + sp(19f), txtSmall)

        fun drawSeries(data: HashMap<Int, FloatArray>, line: Paint, dot: Paint, many: Int) {
            if (data.isEmpty()) return
            val keys = data.keys.sorted()
            for (k in keys) {
                val v = data[k] ?: continue
                c.drawCircle(px(k / 10f), py(v[0] / v[1]), dp(2.6f), dot)
            }
            // линия — только когда точек достаточно (как в PC-программе)
            if (keys.size >= many) {
                val path = Path()
                var started = false
                for (k in keys) {
                    val v = data[k] ?: continue
                    val x = px(k / 10f)
                    val y = py(v[0] / v[1])
                    if (!started) { path.moveTo(x, y); started = true } else path.lineTo(x, y)
                }
                c.drawPath(path, line)
            }
        }
        drawSeries(petrol, petrolLine, petrolDot, 5)
        drawSeries(gas, gasLine, gasDot, 5)

        if (petrol.isEmpty() && gas.isEmpty()) {
            txt.textSize = sp(10f)
            c.drawText("нет данных — покатайтесь на бензине и на газу",
                padL + dp(6f), padT + plotH / 2f, txt)
            txt.textSize = sp(9.5f)
        }
    }
}
