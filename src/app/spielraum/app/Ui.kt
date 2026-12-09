package app.spielraum.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors

/** Small view-building helpers: the app's UI is built in code (no layouts, no AndroidX). */
object Ui {
    val bg = Executors.newSingleThreadExecutor { r -> Thread(r, "bg") }

    var night = false
    val BG get() = if (night) 0xFF0F1115.toInt() else 0xFFF4F5F7.toInt()
    val CARD get() = if (night) 0xFF1A1D23.toInt() else 0xFFFFFFFF.toInt()
    val TEXT get() = if (night) 0xFFF2F4F7.toInt() else 0xFF15181D.toInt()
    val SUB get() = if (night) 0xFF9AA3AE.toInt() else 0xFF5F6B7A.toInt()
    val ACCENT get() = if (night) 0xFF5EA8FF.toInt() else 0xFF2563EB.toInt()
    val GREEN get() = if (night) 0xFF3DD68C.toInt() else 0xFF15803D.toInt()
    val RED get() = if (night) 0xFFFF7070.toInt() else 0xFFC62828.toInt()
    val LINE get() = if (night) 0xFF2A2E36.toInt() else 0xFFE3E6EA.toInt()
    val CHIP get() = if (night) 0xFF252A33.toInt() else 0xFFE8EEFB.toInt()

    fun init(ctx: Context) {
        night = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    private val euro = NumberFormat.getCurrencyInstance(Locale.GERMANY)
    fun money(cents: Long, plus: Boolean = false): String =
        (if (plus && cents > 0) "+" else "") + euro.format(cents / 100.0).replace(' ', ' ')

    private val dShort = DateTimeFormatter.ofPattern("dd.MM.")
    private val dLong = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    fun day(d: LocalDate): String = d.format(dShort)
    fun date(d: LocalDate?): String = d?.format(dLong) ?: "–"

    fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    fun Context.text(s: CharSequence, size: Float = 15f, color: Int = TEXT, bold: Boolean = false): TextView = TextView(this).apply {
        text = s; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    fun Context.vbox(): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun Context.hbox(): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, weight: Float = 0f) =
        LinearLayout.LayoutParams(w, h, weight)

    fun round(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius
        if (stroke > 0) setStroke(stroke, strokeColor)
    }

    /** rounded card with padding, margin below */
    fun Context.card(): LinearLayout = vbox().apply {
        background = round(CARD, dp(16).toFloat())
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = lp().apply { setMargins(dp(12), dp(6), dp(12), dp(6)) }
    }

    fun Context.clickable(v: View, onClick: () -> Unit) {
        val mask = round(Color.WHITE, dp(12).toFloat())
        v.foreground = RippleDrawable(ColorStateList.valueOf(0x22888888), null, mask)
        v.isClickable = true
        v.setOnClickListener { onClick() }
    }

    fun Context.button(label: String, filled: Boolean = true, onClick: () -> Unit): TextView = text(label, 15f, if (filled) Color.WHITE else ACCENT, true).apply {
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(10), dp(16), dp(10))
        background = if (filled) round(ACCENT, dp(22).toFloat()) else round(Color.TRANSPARENT, dp(22).toFloat(), dp(1), ACCENT)
        clickable(this, onClick)
    }

    fun Context.chip(label: String, onClick: () -> Unit): TextView = text(label, 13f, TEXT).apply {
        setPadding(dp(12), dp(6), dp(12), dp(6))
        background = round(CHIP, dp(16).toFloat())
        clickable(this, onClick)
    }

    fun Context.divider(): View = View(this).apply {
        setBackgroundColor(LINE)
        layoutParams = lp(h = dp(1)).apply { setMargins(0, dp(8), 0, dp(8)) }
    }

    /** "label ......... value" */
    fun Context.row(label: CharSequence, value: CharSequence, valueColor: Int = TEXT, bold: Boolean = false, sub: CharSequence? = null): LinearLayout =
        hbox().apply {
            setPadding(0, dp(5), 0, dp(5))
            val left = vbox()
            left.addView(text(label, 15f, TEXT, bold))
            if (sub != null) left.addView(text(sub, 12.5f, SUB))
            addView(left, lp(0, weight = 1f))
            addView(text(value, 15f, valueColor, bold).apply { gravity = Gravity.END })
        }

    fun Context.section(title: String): TextView = text(title.uppercase(), 12.5f, SUB, true).apply {
        setPadding(dp(16), dp(16), dp(16), dp(4))
        letterSpacing = 0.06f
    }

    fun Context.progress(value: Long, max: Long, color: Int): ProgressBar =
        ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            this.max = 1000
            progress = if (max <= 0) 1000 else (value * 1000 / max).coerceIn(0, 1000).toInt()
            progressTintList = ColorStateList.valueOf(color)
            progressBackgroundTintList = ColorStateList.valueOf(LINE)
            layoutParams = lp(h = dp(8)).apply { setMargins(0, dp(6), 0, dp(2)) }
        }

    fun amountColor(c: Long) = if (c < 0) RED else if (c > 0) GREEN else SUB

    fun error(act: Activity, title: String, e: Throwable) {
        if (act.isFinishing) return
        AlertDialog.Builder(act).setTitle(title).setMessage(e.message ?: e.toString()).setPositiveButton("OK", null).show()
    }

    fun message(act: Activity, title: String, msg: CharSequence) {
        if (act.isFinishing) return
        AlertDialog.Builder(act).setTitle(title).setMessage(msg).setPositiveButton("OK", null).show()
    }

    /** dialog asking for an amount in euros; [onOk] gets cents (positive) */
    fun askAmount(act: Activity, title: String, initial: Long?, extra: String? = null, neutral: Pair<String, () -> Unit>? = null, onOk: (Long) -> Unit) {
        val box = act.vbox().apply { setPadding(act.dp(24), act.dp(8), act.dp(24), 0) }
        if (extra != null) box.addView(act.text(extra, 14f, SUB))
        val input = EditText(act).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            hint = "0,00 €"
            if (initial != null) setText("%.2f".format(Locale.GERMANY, initial / 100.0))
            setSelectAllOnFocus(true)
        }
        box.addView(input)
        val b = AlertDialog.Builder(act).setTitle(title).setView(box)
            .setPositiveButton("OK") { _, _ ->
                val c = app.spielraum.core.Text.cents(input.text.toString())
                if (c == null) message(act, title, L("Please enter an amount like 12,50.")) else onOk(c)
            }
            .setNegativeButton(L("Cancel"), null)
        if (neutral != null) b.setNeutralButton(neutral.first) { _, _ -> neutral.second() }
        b.show()
        input.requestFocus()
    }
}
