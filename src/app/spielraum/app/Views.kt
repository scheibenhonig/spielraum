package app.spielraum.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.min

/**
 * The Spielraum as a ring like the app icon: dark disc, faint full ring = the cycle's income,
 * bright arc = the share of it that is still free to spend, the amount in the middle.
 */
class RingView(ctx: Context) : View(ctx) {
    var free = 0L
    var income = 0L
    var subtitle = ""
    private val d = ctx.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    override fun onMeasure(w: Int, h: Int) {
        val size = (220 * d).toInt()
        setMeasuredDimension(resolveSize(size, w), resolveSize(size, h))
    }

    override fun onDraw(c: Canvas) {
        val size = min(width, height).toFloat()
        val cx = width / 2f; val cy = height / 2f
        paint.style = Paint.Style.FILL
        paint.color = 0xFF1E3A8A.toInt()
        c.drawCircle(cx, cy, size / 2f, paint)
        val stroke = size * 0.075f
        val r = size / 2f * 0.74f
        rect.set(cx - r, cy - r, cx + r, cy + r)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = 0xFF5577C8.toInt()
        c.drawArc(rect, 0f, 360f, false, paint)
        val share = if (income > 0) free.toFloat() / income else if (free > 0) 1f else 0f
        val sweep = 360f * share.coerceIn(-1f, 1f)
        if (sweep != 0f) {
            paint.color = if (free >= 0) 0xFF4ADE80.toInt() else 0xFFFF6B6B.toInt()
            c.drawArc(rect, -90f, if (abs(sweep) < 2f) (if (sweep > 0) 2f else -2f) else sweep, false, paint)
        }
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.WHITE
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val text = Ui.money(free)
        paint.textSize = size * 0.13f
        while (paint.measureText(text) > r * 1.6f && paint.textSize > 10f) paint.textSize -= 1f
        c.drawText(text, cx, cy + paint.textSize * 0.2f, paint)
        paint.typeface = Typeface.DEFAULT
        paint.textSize = size * 0.055f
        paint.color = 0xFFB9C7EE.toInt()
        if (income > 0) c.drawText(L("{0} % of income", Math.round(share * 100)), cx, cy - size * 0.13f, paint)
        // line below the amount: fit it into the inner circle at its height (German is longer than English)
        val subY = size * 0.13f
        val inner = r - stroke / 2f - 2f * d
        val subW = 2f * kotlin.math.sqrt(inner * inner - subY * subY)
        while (paint.measureText(subtitle) > subW && paint.textSize > 8f * d) paint.textSize -= 0.5f
        c.drawText(subtitle, cx, cy + subY, paint)
    }
}

/**
 * A simple line chart of values over time (amounts of a counterparty, projected balance).
 * Touch shows the value at that point.
 */
class LineChart(ctx: Context) : View(ctx) {
    var points: List<Pair<LocalDate, Long>> = emptyList()
        set(v) { field = v; invalidate() }
    var color = Ui.ACCENT
    /** draw dots on the values (few points) */
    var dots = true
    /** draw the 0 line in red when the values cross it */
    var zeroLine = true
    /** events on the line (planned payments): date → label */
    var markers: List<Pair<LocalDate, String>> = emptyList()
    /** a dashed "today" line */
    var today: LocalDate? = null
    /** the line from this day on is dashed (a forecast) */
    var dashFrom: LocalDate? = null
    var heightDp = 180
    private val d = ctx.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var touchX = -1f

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(resolveSize((300 * d).toInt(), w), resolveSize((heightDp * d).toInt(), h))
    }

    private var downX = 0f
    private val slop = android.view.ViewConfiguration.get(ctx).scaledTouchSlop
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; touchX = e.x; invalidate() }
            MotionEvent.ACTION_MOVE -> {
                // only a sideways move keeps the finger on the chart; up and down scrolls the page
                if (kotlin.math.abs(e.x - downX) > slop) parent?.requestDisallowInterceptTouchEvent(true)
                touchX = e.x; invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { touchX = -1f; invalidate() }
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        if (points.isEmpty()) return
        val left = 8 * d; val right = width - 8 * d
        val top = 22 * d; val bottom = height - 20 * d
        val t0 = points.first().first.toEpochDay(); val t1 = points.last().first.toEpochDay()
        var lo = points.minOf { it.second }; var hi = points.maxOf { it.second }
        if (zeroLine && lo > 0 && hi > 0 && lo < hi / 3) lo = 0
        if (hi == lo) { hi += 100; lo -= 100 }
        fun x(day: Long) = if (t1 == t0) (left + right) / 2 else left + (right - left) * (day - t0) / (t1 - t0).toFloat()
        fun y(v: Long) = bottom - (bottom - top) * (v - lo) / (hi - lo).toFloat()

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1 * d
        paint.color = Ui.LINE
        c.drawLine(left, bottom, right, bottom, paint)
        if (zeroLine && lo < 0 && hi > 0) {
            paint.color = Ui.RED
            paint.pathEffect = DashPathEffect(floatArrayOf(6 * d, 4 * d), 0f)
            c.drawLine(left, y(0), right, y(0), paint)
            paint.pathEffect = null
        }
        paint.color = color
        paint.strokeWidth = 2.5f * d
        paint.strokeJoin = Paint.Join.ROUND
        fun line(ps: List<Pair<LocalDate, Long>>) = Path().apply {
            ps.forEachIndexed { i, (day, v) -> if (i == 0) moveTo(x(day.toEpochDay()), y(v)) else lineTo(x(day.toEpochDay()), y(v)) }
        }
        val cut = dashFrom?.let { f -> points.indexOfFirst { !it.first.isBefore(f) } } ?: -1
        c.drawPath(line(if (cut > 0) points.subList(0, cut + 1) else points), paint)
        if (cut > 0) {
            paint.pathEffect = DashPathEffect(floatArrayOf(6 * d, 5 * d), 0f)
            c.drawPath(line(points.subList(cut, points.size)), paint)
            paint.pathEffect = null
        }
        if (dots && points.size <= 60) {
            paint.style = Paint.Style.FILL
            for ((day, v) in points) c.drawCircle(x(day.toEpochDay()), y(v), 3.2f * d, paint)
        }

        today?.let { td ->
            if (td.toEpochDay() in t0..t1) {
                val tx = x(td.toEpochDay())
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 1 * d; paint.color = Ui.SUB
                paint.pathEffect = DashPathEffect(floatArrayOf(3 * d, 3 * d), 0f)
                c.drawLine(tx, top, tx, bottom, paint)
                paint.pathEffect = null
                paint.style = Paint.Style.FILL; paint.textSize = 10 * d; paint.textAlign = Paint.Align.CENTER
                c.drawText(L("today"), tx, bottom + 12 * d, paint)
            }
        }
        // planned payments: an amber dot on the line and the name above it (alternating heights)
        val byDate = points.associate { it.first to it.second }
        markers.filter { it.first.toEpochDay() in t0..t1 }.sortedBy { it.first }.forEachIndexed { i, (md, label) ->
            val v = byDate[md] ?: points.minByOrNull { abs(it.first.toEpochDay() - md.toEpochDay()) }!!.second
            val mx = x(md.toEpochDay()); val my = y(v)
            paint.style = Paint.Style.FILL; paint.color = 0xFFE0A100.toInt()
            c.drawCircle(mx, my, 4.5f * d, paint)
            paint.textSize = 10.5f * d
            paint.textAlign = if (mx < width * 0.2f) Paint.Align.LEFT else if (mx > width * 0.8f) Paint.Align.RIGHT else Paint.Align.CENTER
            val ly = (my - (8 + (i % 2) * 11) * d).coerceAtLeast(top + 2 * d)
            c.drawText(if (label.length > 14) label.take(13) + "…" else label, mx, ly, paint)
        }

        paint.style = Paint.Style.FILL
        paint.textSize = 11 * d
        paint.color = Ui.SUB
        paint.textAlign = Paint.Align.LEFT
        c.drawText(Ui.date(points.first().first), left, height - 4 * d, paint)
        paint.textAlign = Paint.Align.RIGHT
        c.drawText(Ui.date(points.last().first), right, height - 4 * d, paint)
        val sel = if (touchX >= 0) points.minByOrNull { abs(x(it.first.toEpochDay()) - touchX) } else null
        paint.textAlign = Paint.Align.LEFT
        if (sel == null) {
            c.drawText(L("max {0} · min {1}", Ui.money(points.maxOf { it.second }), Ui.money(points.minOf { it.second })), left, 14 * d, paint)
        } else {
            val sx = x(sel.first.toEpochDay())
            paint.color = Ui.SUB
            c.drawLine(sx, top, sx, bottom, paint.apply { strokeWidth = 1 * d })
            paint.color = Ui.TEXT
            paint.textSize = 12.5f * d
            c.drawText("${Ui.date(sel.first)}   ${Ui.money(sel.second)}", left, 14 * d, paint)
            paint.color = color
            c.drawCircle(sx, y(sel.second), 5 * d, paint)
        }
    }
}

/**
 * Bars per cycle (category history): recurring payments grey at the bottom, other spending on top;
 * the whole bar is compared with the budget [limit] (dashed line), over it = red.
 */
class BarChart(ctx: Context) : View(ctx) {
    class Bar(val label: String, val value: Long, val current: Boolean, val fixed: Long = 0) {
        val total: Long get() = fixed + value
    }
    var bars: List<Bar> = emptyList()
    var limit: Long? = null
    /** a bar was tapped (its index) */
    var onPick: ((Int) -> Unit)? = null
    private val d = ctx.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(resolveSize((300 * d).toInt(), w), resolveSize((150 * d).toInt(), h))
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val pick = onPick ?: return super.onTouchEvent(e)
        if (e.action == MotionEvent.ACTION_UP && bars.isNotEmpty()) { performClick(); pick((e.x / (width.toFloat() / bars.size)).toInt().coerceIn(0, bars.size - 1)) }
        return true
    }
    override fun performClick(): Boolean = super.performClick()

    override fun onDraw(c: Canvas) {
        if (bars.isEmpty()) return
        val top = 16 * d; val bottom = height - 18 * d
        val max = maxOf(bars.maxOf { it.total }, limit ?: 0L, 1L) * 11 / 10
        val slot = width.toFloat() / bars.size
        fun y(v: Long) = bottom - (bottom - top) * v.coerceAtLeast(0) / max.toFloat()
        bars.forEachIndexed { i, b ->
            val over = limit != null && b.total > limit!!
            val x0 = slot * i + slot * 0.2f; val x1 = slot * (i + 1) - slot * 0.2f
            val base = b.fixed.coerceAtLeast(0)
            paint.style = Paint.Style.FILL
            if (base > 0) {
                paint.color = Ui.SUB; paint.alpha = if (b.current) 90 else 150
                c.drawRoundRect(x0, y(base), x1, bottom, 3 * d, 3 * d, paint)
            }
            if (b.value > 0) {
                paint.color = if (over) Ui.RED else Ui.GREEN
                paint.alpha = if (b.current) 140 else 255
                c.drawRoundRect(x0, y(base + b.value), x1, y(base), 3 * d, 3 * d, paint)
            }
            paint.alpha = 255
            paint.color = Ui.SUB; paint.textSize = 10.5f * d; paint.textAlign = Paint.Align.CENTER
            c.drawText(b.label, (x0 + x1) / 2, height - 4 * d, paint)
            paint.color = Ui.TEXT; paint.textSize = 10f * d
            c.drawText(Ui.money(b.total).replace(",00", "").replace(" €", "\u202F€"), (x0 + x1) / 2, y(b.total) - 3 * d, paint)
        }
        limit?.let { l ->
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.5f * d; paint.color = Ui.ACCENT
            paint.pathEffect = DashPathEffect(floatArrayOf(6 * d, 4 * d), 0f)
            c.drawLine(0f, y(l), width.toFloat(), y(l), paint)
            paint.pathEffect = null
        }
    }
}

/**
 * Slider for a budget amount: the part covered by recurring payments shaded, markers for the
 * average and this cycle's spending; the phone ticks when the thumb crosses one of them, and it
 * snaps to a marker when released close to it.
 */
class BudgetSlider(ctx: Context) : View(ctx) {
    class Mark(val value: Long, val label: String, val color: Int)

    var max = 100000L
    var value = 0L
        set(v) { field = v.coerceIn(0, max); invalidate() }
    /** recurring payments of the category per month (shaded from 0) */
    var recurring = 0L
    var marks: List<Mark> = emptyList()
    var onChange: ((Long) -> Unit)? = null
    private val d = ctx.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val left get() = 18 * d
    private val right get() = width - 18 * d
    private val trackY get() = 46 * d

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(resolveSize((300 * d).toInt(), w), resolveSize((84 * d).toInt(), h))
    }

    private fun x(v: Long) = left + (right - left) * v.coerceIn(0, max) / max.toFloat()
    private fun valueAt(px: Float): Long {
        val raw = ((px - left) / (right - left)).coerceIn(0f, 1f) * max
        val step = if (max > 200000) 1000L else 500L
        return (Math.round(raw / step) * step).coerceIn(0, max)
    }

    private fun points(): List<Long> = marks.map { it.value } + (if (recurring > 0) listOf(recurring) else emptyList())

    private fun tick() {
        try {
            val v = context.getSystemService(android.os.Vibrator::class.java)
            if (v != null && v.hasVibrator()) v.vibrate(android.os.VibrationEffect.createPredefined(android.os.VibrationEffect.EFFECT_TICK))
            else performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        } catch (_: Exception) {
            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun move(nv: Long) {
        val old = value
        if (nv == old) return
        val lo = minOf(old, nv); val hi = maxOf(old, nv)
        // crossing (or landing on) a marker: a little tick
        if (points().any { p -> p in lo..hi && p != old }) tick()
        value = nv
        onChange?.invoke(value)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> { parent?.requestDisallowInterceptTouchEvent(true); move(valueAt(e.x)) }
            MotionEvent.ACTION_UP -> {
                // released close to a marker: take its exact value
                val near = points().minByOrNull { abs(x(it) - e.x) }
                if (near != null && abs(x(near) - e.x) < 10 * d && near != value) { value = near; onChange?.invoke(value) }
            }
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        val y = trackY
        paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 6 * d; paint.color = Ui.LINE
        c.drawLine(left, y, right, y, paint)
        if (recurring > 0) {
            paint.strokeWidth = 12 * d; paint.color = Ui.SUB; paint.alpha = 110
            c.drawLine(left, y, x(recurring), y, paint)
            paint.alpha = 255
        }
        paint.strokeWidth = 6 * d
        paint.color = if (recurring > 0 && value < recurring) Ui.RED else Ui.ACCENT
        c.drawLine(left, y, x(value), y, paint)
        // markers above the track, labels alternate in height when close together
        paint.strokeCap = Paint.Cap.BUTT
        paint.textSize = 11 * d
        var lastX = -1000f; var level = 0
        for (m in marks.sortedBy { it.value }) {
            val mx = x(m.value)
            level = if (mx - lastX < 70 * d) 1 - level else 0
            lastX = mx
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 2 * d; paint.color = m.color
            c.drawLine(mx, y - 12 * d, mx, y + 8 * d, paint)
            paint.style = Paint.Style.FILL
            paint.textAlign = if (mx < width * 0.15f) Paint.Align.LEFT else if (mx > width * 0.85f) Paint.Align.RIGHT else Paint.Align.CENTER
            c.drawText(m.label, mx, y - (16 + level * 13) * d, paint)
        }
        if (recurring > 0) {
            paint.style = Paint.Style.FILL; paint.color = Ui.SUB; paint.textSize = 10.5f * d
            val rx = x(recurring)
            paint.textAlign = if (rx < width * 0.3f) Paint.Align.LEFT else Paint.Align.RIGHT
            c.drawText(L("recurring {0}", Ui.money(recurring).replace(",00", "")), if (rx < width * 0.3f) left else rx, y + 24 * d, paint)
        }
        // thumb
        paint.style = Paint.Style.FILL; paint.color = if (recurring > 0 && value < recurring) Ui.RED else Ui.ACCENT
        c.drawCircle(x(value), y, 11 * d, paint)
        paint.color = Ui.CARD
        c.drawCircle(x(value), y, 4.5f * d, paint)
    }
}

/** Result per cycle: bars up (green) and down (red) from a zero line, the running total as a dashed line; the running cycle is pale. */
class NetBarChart(ctx: Context) : View(ctx) {
    var nets: List<app.spielraum.core.CycleNet> = emptyList()
    var labels: List<String> = emptyList()
    private val d = ctx.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(resolveSize((300 * d).toInt(), w), resolveSize((170 * d).toInt(), h))
    }

    override fun onDraw(c: Canvas) {
        if (nets.isEmpty()) return
        val top = 18 * d; val bottom = height - 22 * d; val mid = (top + bottom) / 2
        val max = maxOf(1L, nets.maxOf { abs(it.net) })
        var run = 0L
        val cum = nets.map { if (it.running) null else { run += it.net; run } }
        val cmax = maxOf(1L, cum.filterNotNull().maxOfOrNull { abs(it) } ?: 1L)
        val scale = maxOf(max, cmax)
        val slot = width.toFloat() / nets.size
        fun yv(v: Long) = mid - (mid - top) * v / max.toFloat()
        fun yc(v: Long) = mid - (mid - top) * v / scale.toFloat()
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 1 * d; paint.color = Ui.LINE
        c.drawLine(0f, mid, width.toFloat(), mid, paint)
        paint.style = Paint.Style.FILL
        nets.forEachIndexed { i, n ->
            val x0 = slot * i + slot * 0.2f; val x1 = slot * (i + 1) - slot * 0.2f
            val y = yv(n.net)
            paint.color = if (n.net >= 0) Ui.GREEN else Ui.RED
            paint.alpha = if (n.running) 110 else 255
            c.drawRoundRect(x0, minOf(y, mid), x1, maxOf(y, mid + 1), 3 * d, 3 * d, paint)
            paint.alpha = 255
            paint.textAlign = Paint.Align.CENTER
            paint.color = Ui.SUB; paint.textSize = 10.5f * d
            c.drawText(labels.getOrElse(i) { "" }, (x0 + x1) / 2, height - 5 * d, paint)
            paint.color = Ui.TEXT; paint.textSize = 10f * d
            val t = Ui.money(n.net).replace(",00", "").replace(" €", "\u202F€")
            c.drawText(t, (x0 + x1) / 2, if (n.net >= 0) y - 3 * d else y + 12 * d, paint)
        }
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 2 * d; paint.color = Ui.ACCENT
        paint.pathEffect = DashPathEffect(floatArrayOf(5 * d, 3 * d), 0f)
        val path = Path()
        var started = false
        cum.forEachIndexed { i, v -> if (v != null) { val x = slot * i + slot / 2; if (!started) { path.moveTo(x, yc(v)); started = true } else path.lineTo(x, yc(v)) } }
        c.drawPath(path, paint)
        paint.pathEffect = null
    }
}

/**
 * The Spielraum as blocks: [cells] colours (ARGB) with hollow flags, 10 per row, rounded squares with a gap.
 * Filled = already happened, outlined = still to come; [dim] = index of the segment to highlight (others faded).
 */
class BlocksView(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    var cells: List<Triple<Int, Boolean, Int>> = emptyList() // colour, hollow, segment index
        set(v) { field = v; requestLayout(); invalidate() }
    var highlight: Int = -1
        set(v) { field = v; invalidate() }
    var onTapSegment: (Int) -> Unit = {}
    private val cols = 10
    private fun cell(w: Int) = (w - (cols - 1) * 4 * d) / cols

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = MeasureSpec.getSize(wSpec)
        val rows = (cells.size + cols - 1) / cols
        setMeasuredDimension(w, (rows * cell(w) + (rows - 1).coerceAtLeast(0) * 4 * d).toInt() + 2)
    }

    override fun onDraw(c: Canvas) {
        val s = cell(width); val gap = 4 * d
        cells.forEachIndexed { i, (color, hollow, seg) ->
            val x = (i % cols) * (s + gap); val y = (i / cols) * (s + gap)
            r.set(x + d, y + d, x + s - d, y + s - d)
            paint.color = color
            paint.alpha = if (highlight >= 0 && highlight != seg) 46 else 255
            paint.style = if (hollow) Paint.Style.STROKE else Paint.Style.FILL
            paint.strokeWidth = 2 * d
            c.drawRoundRect(r, 4 * d, 4 * d, paint)
            if (!hollow) { paint.style = Paint.Style.STROKE; c.drawRoundRect(r, 4 * d, 4 * d, paint) }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_UP) {
            val s = cell(width); val gap = 4 * d
            val i = (e.y / (s + gap)).toInt() * cols + (e.x / (s + gap)).toInt().coerceIn(0, cols - 1)
            cells.getOrNull(i)?.let { onTapSegment(it.third) }
            performClick()
        }
        return true
    }
    override fun performClick(): Boolean = super.performClick()
}

/**
 * A pot cycle by cycle: what is in it at the end of each cycle (below zero: advanced, red), the running
 * cycle outlined, the look ahead paler; a 🎯 label marks the goal's cycle.
 */
class PotChart(ctx: Context) : View(ctx) {
    class Bar(val label: String, val value: Long, val current: Boolean = false, val ahead: Boolean = false)
    var bars: List<Bar> = emptyList()
    private val d = ctx.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(resolveSize((300 * d).toInt(), w), resolveSize((150 * d).toInt(), h))
    }

    override fun onDraw(c: Canvas) {
        if (bars.isEmpty()) return
        val top = 16 * d; val bottom = height - 18 * d
        val hi = maxOf(bars.maxOf { it.value }, 0L); val lo = minOf(bars.minOf { it.value }, 0L)
        val span = maxOf(hi - lo, 1L) * 11 / 10
        fun y(v: Long) = top + (bottom - top) * (hi - v) / span.toFloat()
        val zero = y(0)
        val slot = width.toFloat() / bars.size
        bars.forEachIndexed { i, b ->
            val x0 = slot * i + slot * 0.2f; val x1 = slot * (i + 1) - slot * 0.2f
            paint.style = Paint.Style.FILL
            paint.color = if (b.value < 0) Ui.RED else Ui.ACCENT
            paint.alpha = if (b.ahead) 110 else 255
            if (b.value != 0L) c.drawRoundRect(x0, minOf(y(b.value), zero), x1, maxOf(y(b.value), zero), 3 * d, 3 * d, paint)
            paint.alpha = 255
            if (b.current) {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 2 * d; paint.color = Ui.TEXT
                c.drawRoundRect(x0 - 2 * d, minOf(y(b.value), zero) - 2 * d, x1 + 2 * d, maxOf(y(b.value), zero) + 2 * d, 4 * d, 4 * d, paint)
                paint.style = Paint.Style.FILL
            }
            paint.color = Ui.SUB; paint.textSize = 10.5f * d; paint.textAlign = Paint.Align.CENTER
            c.drawText(b.label, (x0 + x1) / 2, height - 4 * d, paint)
            paint.color = Ui.TEXT; paint.textSize = 10f * d
            val ty = if (b.value >= 0) y(b.value) - 3 * d else y(b.value) + 11 * d
            c.drawText(Ui.money(b.value).replace(",00", "").replace(" €", "\u202F€"), (x0 + x1) / 2, ty.coerceIn(top - 4 * d, bottom), paint)
        }
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 1f * d; paint.color = Ui.SUB
        c.drawLine(0f, zero, width.toFloat(), zero, paint)
    }
}
