package com.stag200.link

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/**
 * Карта топлива в стиле STAG 200 Easy:
 * X — время впрыска (мс), слева — множитель, справа — давление (MAP).
 * Точки: (бензиновое время, множитель = газ/бензин).
 */
class FuelMapView(context: Context) : View(context) {

    private val accum = HashMap<Int, FloatArray>()   // бин 0.1 мс → [сумма множителя, кол-во]
    private val petrol2d = HashMap<Int, FloatArray>() // бин 0.1 мс → [сумма MAP, кол-во] (бензин)
    private val gas2d = HashMap<Int, FloatArray>()    // то же для газа
    private var currentMap = 0f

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
    private val oneLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F5A623")
        strokeWidth = dp(2f)
    }
    private val curve = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFC24A")
        strokeWidth = dp(2.2f)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFF3B0") }
    private val dotEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#8A6A20")
        strokeWidth = dp(1f)
        style = Paint.Style.STROKE
    }
    private val mapBar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2F6FE4") }
    private val petrol2dLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3B82F6"); strokeWidth = dp(2f); style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val gas2dLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#22C55E"); strokeWidth = dp(2f); style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val petrol2dDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#3B82F6") }
    private val gas2dDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#22C55E") }

    private fun dp(f: Float) = f * resources.displayMetrics.density
    private fun sp(f: Float) = f * resources.displayMetrics.scaledDensity

    /** Точка: бензиновое время (мс), газовое время (мс), текущий MAP (бар). */
    fun addSample(petrolMs: Float, gasMs: Float, mapBar: Float, onGas: Boolean) {
        currentMap = mapBar
        if (onGas && petrolMs > 0.2f && gasMs > 0.2f) {
            val mult = (gasMs / petrolMs).coerceIn(0f, 2.5f)
            val bin = (petrolMs * 10f).toInt().coerceIn(0, 320)
            val cur = accum[bin]
            if (cur == null) accum[bin] = floatArrayOf(mult, 1f)
            else { cur[0] += mult; cur[1] += 1f }
        }
        invalidate()
    }

    /** Точка для 2D-карты (MAP от времени впрыска). */
    fun add2D(petrolMs: Float, mapBar: Float, onGas: Boolean) {
        if (petrolMs <= 0.1f || mapBar <= 0f) return
        val bin = (petrolMs * 10f).toInt().coerceIn(0, 320)
        val t = if (onGas) gas2d else petrol2d
        val cur = t[bin]
        if (cur == null) t[bin] = floatArrayOf(mapBar, 1f) else { cur[0] += mapBar; cur[1] += 1f }
        invalidate()
    }

    fun clearAll() { accum.clear(); petrol2d.clear(); gas2d.clear(); invalidate() }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        c.drawColor(Color.parseColor("#0F141C"))

        val padL = dp(46f)
        val padR = dp(42f)
        val padB = dp(26f)
        val padT = dp(10f)
        val plotW = width - padL - padR
        val plotH = height - padT - padB
        if (plotW <= 0 || plotH <= 0) return

        // автомасштаб по накопленным точкам
        var dataMaxMs = 8f
        var dataMaxMult = 1.4f
        for ((bin, v) in accum) {
            dataMaxMs = maxOf(dataMaxMs, bin / 10f)
            if (v[1] > 0f) dataMaxMult = maxOf(dataMaxMult, v[0] / v[1])
        }
        val maxMs = (dataMaxMs * 1.15f).coerceIn(8f, 30f)
        val maxMult = (dataMaxMult * 1.2f).coerceIn(1.4f, 2.5f)
        var maxMap = 1.0f        // Y справа: 0..1 бар
        for (h in listOf(petrol2d, gas2d)) {
            for ((_, v) in h) if (v[1] > 0f) maxMap = maxOf(maxMap, v[0] / v[1])
        }
        maxMap = (maxMap * 1.15f).coerceIn(0.4f, 2.5f)

        fun px(ms: Float) = padL + (ms / maxMs) * plotW
        fun py(mult: Float) = padT + plotH - (mult / maxMult) * plotH

        // вертикальная сетка: шаг 1 мс (или 2 мс при широком диапазоне)
        val stepX = if (maxMs <= 12f) 1 else 2
        var msI = 0
        while (msI <= maxMs.toInt()) {
            val x = px(msI.toFloat())
            if (msI % 5 == 0) c.drawLine(x, padT, x, padT + plotH, gridSolid)
            else c.drawLine(x, padT, x, padT + plotH, grid)
            if (msI % 5 == 0) c.drawText(msI.toString(), x - dp(5f), padT + plotH + sp(11f), txt)
            msI += stepX
        }
        // горизонтальная сетка: по MAP
        for (i in 0..10) {
            val v = maxMap * i / 10f
            val y = py(v)
            c.drawLine(padL, y, padL + plotW, y, if (i % 2 == 0) gridSolid else grid)
        }

        // базовые линии
        c.drawLine(padL, padT, padL, padT + plotH, axis)
        c.drawLine(padL, padT + plotH, padL + plotW, padT + plotH, axis)
        c.drawLine(padL + plotW, padT, padL + plotW, padT + plotH, axis)

        // подписи осей
        c.drawText("MAP, бар", dp(4f), padT + sp(2f), txtSmall)
        c.drawText("Время впрыска [мс]", padL + plotW / 2f - dp(38f), padT + plotH + sp(20f), txtSmall)

        // левая шкала MAP
        for (i in 0..10) {
            val v = maxMap * i / 10f
            val y = py(v)
            if (i % 2 == 0) {
                val s = String.format(java.util.Locale.US, "%.1f", v).replace('.', ',')
                c.drawText(s, dp(4f), y + sp(3f), txt)
            }
        }

        // правая шкала MAP
        for (i in 0..10) {
            val v = maxMap * i / 10f
            val y = padT + plotH - (v / maxMap) * plotH
            c.drawLine(padL + plotW, y, padL + plotW + dp(4f), y, axis)
            if (i % 2 == 0) {
                val s = String.format(java.util.Locale.US, "%.1f", v).replace('.', ',')
                c.drawText(s, padL + plotW + dp(7f), y + sp(3f), txt)
            }
        }

        // ── 2D-карта: LOWESS — кривая по центру облака точек (как в PC-программе)
        fun draw2d(h: HashMap<Int, FloatArray>, line: Paint, dot: Paint) {
            if (h.isEmpty()) return
            val all = ArrayList<FloatArray>()
            for ((k, v) in h) if (v[1] > 0f) all.add(floatArrayOf(k / 10f, v[0] / v[1]))
            if (all.size < 3) return
            val minX = all.minOf { it[0] }
            val maxX = all.maxOf { it[0] }
            if (maxX - minX < 0.3f) return

            val nodes = ArrayList<FloatArray>()
            var x = minX
            while (x <= maxX + 0.001f) {
                var sw = 0f
                var sy = 0f
                var n = 0
                for (p in all) {
                    val dx = p[0] - x
                    if (kotlin.math.abs(dx) <= 1.5f) {
                        val w = kotlin.math.exp(-(dx * dx)).toFloat()
                        sw += w
                        sy += p[1] * w
                        n++
                    }
                }
                // узел рисуем только при достаточном покрытии
                if (n >= 3 && sw > 0f) {
                    nodes.add(
                        floatArrayOf(
                            px(x.coerceIn(0f, maxMs)),
                            py((sy / sw).coerceIn(0f, maxMap))
                        )
                    )
                }
                x += 0.5f
            }
            if (nodes.size >= 3) c.drawPath(smoothPath(nodes), line)
        }
        draw2d(petrol2d, petrol2dLine, petrol2dDot)
        draw2d(gas2d, gas2dLine, gas2dDot)



        // текущий MAP — синий маркер справа
        if (currentMap > 0f) {
            val ym = padT + plotH - (currentMap.coerceIn(0f, maxMap) / maxMap) * plotH
            c.drawRect(
                padL + plotW - dp(4f), ym - dp(4f),
                padL + plotW + dp(2f), ym + dp(4f), mapBar
            )
        }

        // кривая множителя по точкам
        if (accum.isEmpty()) {
            c.drawText(
                "нет данных — покатайтесь на газу",
                padL + dp(10f), padT + plotH / 2f, txtSmall
            )
        } else {
            val keys = accum.keys.sorted()
            // сглаженная линия множителя (5 точек, два прохода)
            val pts = ArrayList<FloatArray>()
            for (k in keys) {
                val v = accum[k] ?: continue
                pts.add(floatArrayOf(px(k / 10f), py((v[0] / v[1]).coerceIn(0f, maxMult))))
            }
            if (pts.size >= 3) {
                var cur = pts
                repeat(2) {
                    val sm = ArrayList<FloatArray>()
                    for (i in cur.indices) {
                        var sum = 0f
                        var n = 0
                        for (d in -2..2) {
                            val idx = (i + d).coerceIn(0, cur.size - 1)
                            sum += cur[idx][1]
                            n++
                        }
                        sm.add(floatArrayOf(cur[i][0], sum / n))
                    }
                    cur = sm
                }
                c.drawPath(smoothPath(cur), curve)
            }
        }
    }

    /** Плавная кривая через точки (Catmull-Rom → кубические Безье). */
    private fun smoothPath(pts: List<FloatArray>): Path {
        val path = Path()
        if (pts.isEmpty()) return path
        path.moveTo(pts[0][0], pts[0][1])
        if (pts.size == 1) return path
        for (i in 0 until pts.size - 1) {
            val p0 = pts[maxOf(0, i - 1)]
            val p1 = pts[i]
            val p2 = pts[i + 1]
            val p3 = pts[minOf(pts.size - 1, i + 2)]
            val c1x = p1[0] + (p2[0] - p0[0]) / 6f
            val c1y = p1[1] + (p2[1] - p0[1]) / 6f
            val c2x = p2[0] - (p3[0] - p1[0]) / 6f
            val c2y = p2[1] - (p3[1] - p1[1]) / 6f
            path.cubicTo(c1x, c1y, c2x, c2y, p2[0], p2[1])
        }
        return path
    }
}
