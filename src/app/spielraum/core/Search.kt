package app.spielraum.core

import kotlin.math.abs

/** Free-text search over bookings: name, purpose, booking text, category, or an amount. */
object Search {
    private val amountLike = Regex("""^[-+−]?\d{1,3}(?:[.,]?\d{3})*(?:[.,]\d{1,2})?$|^[-+−]?\d+(?:[.,]\d{1,2})?$""")

    fun matches(t: Tx, query: String, categoryName: String = ""): Boolean {
        val q = Text.fold(query.trim())
        if (q.isEmpty()) return true
        if (Text.fold(Keys.display(t) + " " + t.counterparty + " " + t.purpose + " " + t.bookingText + " " + categoryName).contains(q)) return true
        return amountMatches(t.amount, query)
    }

    /**
     * "45" matches 45,00 € and −45,xx €; "45,5" matches 45,50; "-45" only payments, "+45" only money in.
     * Whole euros match the euro part, with cents the amount must start with them.
     */
    fun amountMatches(amount: Long, query: String): Boolean {
        val s = query.trim().replace(" ", "").replace("€", "")
        if (!amountLike.matches(s)) return false
        if ((s.startsWith("-") || s.startsWith("−")) && amount >= 0) return false
        if (s.startsWith("+") && amount < 0) return false
        val body = s.trimStart('-', '+', '−')
        val q = Text.cents(body) ?: return false
        val a = abs(amount)
        val dec = body.lastIndexOfAny(charArrayOf(',', '.')).let { i -> if (i >= 0 && body.length - i - 1 in 1..2) body.length - i - 1 else 0 }
        return when (dec) {
            0 -> a / 100 == q / 100
            1 -> a / 10 == q / 10
            else -> a == q
        }
    }
}
