package com.stag200.link

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/** Горизонтальный индикатор с подписью и значением. */
class BarView(context: Context) : View(context) {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#202733") }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#33D17A") }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#8A94A6")
        textAlign = Paint.Align.LEFT
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.RIGHT
        isFakeBoldText = true
    }

    private var title = ""
    private var valueText = ""
    private var frac = 0f

    fun set(title: String, valueText: String, frac: Float) {
        set(title, valueText, frac, 0)
    }

    fun set(title: String, valueText: String, frac: Float, color: Int) {
        this.title = title
        this.valueText = valueText
        this.frac = frac.coerceIn(0f, 1f)
        if (color != 0) fillPaint.color = color
        invalidate()
    }

    private fun dp(f: Float) = f * resources.displayMetrics.density

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val w = width.toFloat()
        val h = height.toFloat()
        titlePaint.textSize = dp(12f)
        valuePaint.textSize = dp(15f)
        c.drawText(title, 0f, dp(15f), titlePaint)
        c.drawText(valueText, w, dp(15f), valuePaint)

        val barTop = dp(22f)
        val barH = dp(10f)
        val rf = RectF(0f, barTop, w, barTop + barH)
        c.drawRoundRect(rf, dp(5f), dp(5f), bgPaint)
        if (frac > 0f) {
            val fw = w * frac
            val fill = RectF(0f, barTop, fw, barTop + barH)
            c.drawRoundRect(fill, dp(5f), dp(5f), fillPaint)
        }
    }
}

/** Форсунки: 4 штуки друг под другом, справа — время впрыска. */
/** Форсунки: слева бензин (синие), справа газ (зелёные), 4 строки. */
class InjChartView(context: Context) : View(context) {

    private val petrol = FloatArray(4)
    private val gas = FloatArray(4)

    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.RIGHT
        isFakeBoldText = true
    }
    private val sepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1C222D") }

    private val blue = Color.parseColor("#4DA3FF")
    private val green = Color.parseColor("#33D17A")

    fun setValues(petrolMs: List<Float>, gasMs: List<Float>) {
        for (i in 0 until 4) {
            petrol[i] = if (i < petrolMs.size) petrolMs[i] else 0f
            gas[i] = if (i < gasMs.size) gasMs[i] else 0f
        }
        invalidate()
    }

    private fun dp(f: Float) = f * resources.displayMetrics.density

    private fun lighten(color: Int, add: Int): Int {
        val r = (((color shr 16) and 0xFF) + add).coerceAtMost(255)
        val g = (((color shr 8) and 0xFF) + add).coerceAtMost(255)
        val b = ((color and 0xFF) + add).coerceAtMost(255)
        return Color.rgb(r, g, b)
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val w = width.toFloat()
        val h = height.toFloat()
        val rowH = h / 4f
        valuePaint.textSize = dp(15f)
        val mid = w * 0.52f

        for (i in 0 until 4) {
            val top = rowH * i
            val cy = top + rowH / 2f

            // слева — бензин (синий)
            drawInjector(c, dp(8f), cy, rowH * 0.78f, blue)
            c.drawText(String.format(java.util.Locale.US, "%.2f", petrol[i]),
                mid - dp(10f), cy + dp(5.5f), valuePaint)

            // справа — газ (зелёный)
            drawInjector(c, mid + dp(8f), cy, rowH * 0.78f, green)
            c.drawText(String.format(java.util.Locale.US, "%.2f", gas[i]),
                w - dp(6f), cy + dp(5.5f), valuePaint)

            if (i < 3) c.drawLine(dp(8f), top + rowH, w - dp(6f), top + rowH, sepPaint)
        }
    }

    /** Детализированная форсунка: разъём, шейка, корпус с кольцом, сопло и факел. */
    private fun drawInjector(c: Canvas, x: Float, cy: Float, height: Float, color: Int) {
        bodyPaint.color = color
        bandPaint.color = lighten(color, 60)
        val wdt = height * 0.40f
        val left = x
        val cx = left + wdt / 2f
        val top = cy - height / 2f

        val connH = height * 0.11f
        c.drawRoundRect(left + wdt * 0.28f, top, left + wdt * 0.72f, top + connH,
            wdt * 0.15f, wdt * 0.15f, bandPaint)
        val neckTop = top + connH
        val neckH = height * 0.06f
        c.drawRect(left + wdt * 0.34f, neckTop, left + wdt * 0.66f, neckTop + neckH, bodyPaint)
        val bodyTop = neckTop + neckH
        val bodyH = height * 0.50f
        c.drawRoundRect(left, bodyTop, left + wdt, bodyTop + bodyH,
            wdt * 0.28f, wdt * 0.28f, bodyPaint)
        val ringTop = bodyTop + bodyH * 0.32f
        c.drawRect(left + wdt * 0.06f, ringTop, left + wdt * 0.94f, ringTop + bodyH * 0.12f, bandPaint)
        val shTop = bodyTop + bodyH
        val shH = height * 0.09f
        val p = Path()
        p.moveTo(left + wdt * 0.08f, shTop)
        p.lineTo(left + wdt * 0.92f, shTop)
        p.lineTo(left + wdt * 0.62f, shTop + shH)
        p.lineTo(left + wdt * 0.38f, shTop + shH)
        p.close()
        c.drawPath(p, bodyPaint)
        val nzTop = shTop + shH
        val nzH = height * 0.10f
        c.drawRect(left + wdt * 0.44f, nzTop, left + wdt * 0.56f, nzTop + nzH, bandPaint)
        val sY = nzTop + nzH + dp(1.5f)
        c.drawCircle(cx, sY + dp(1.2f), dp(1.4f), bandPaint)
        c.drawCircle(cx - dp(3.6f), sY + dp(3.2f), dp(1.0f), bandPaint)
        c.drawCircle(cx + dp(3.6f), sY + dp(3.2f), dp(1.0f), bandPaint)
    }
}