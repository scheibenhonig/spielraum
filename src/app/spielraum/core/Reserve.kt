package app.spielraum.core

import java.time.LocalDate

/**
 * Money put aside virtually: a gift or other one-off money that came in and should not raise the
 * Spielraum. It stays in the balance; the Spielraum ignores [amount] of the booking [tx]. Parts can be
 * released into a later cycle. Stored as the setting "reserve:<id>" (JSON, same as the web app), so
 * backups move between both apps.
 */
data class Reserve(
    val id: String,
    val name: String,
    /** total put aside (positive cents) */
    val amount: Long,
    val date: LocalDate,
    /** booking it was taken from ("" = none) */
    val tx: String = "",
    /** expected income (plan) it came from ("" = none) */
    val plan: String = "",
    val note: String = "",
    /** parts released into the Spielraum of the cycle containing the date */
    val releases: List<Pair<LocalDate, Long>> = emptyList(),
) {
    val released: Long get() = releases.sumOf { it.second }
    /** still set aside */
    val left: Long get() = maxOf(0L, amount - released)
}

object Reserves {
    const val PREFIX = "reserve:"
    const val SKIP = "aside_skip:"
    /** smallest incoming booking that is offered to be put aside */
    const val MIN_OFFER = 50_000L

    fun key(id: String) = PREFIX + id

    fun quote(s: String): String = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t") + "\""

    fun value(r: Reserve): String = "{\"name\":${quote(r.name)},\"amount\":${r.amount},\"date\":${quote(r.date.toString())},\"tx\":${quote(r.tx)}," +
        "\"plan\":${quote(r.plan)},\"note\":${quote(r.note)},\"rel\":[" + r.releases.joinToString(",") { "[${quote(it.first.toString())},${it.second}]" } + "]}"

    fun parse(settings: Map<String, String>): List<Reserve> = settings.filter { it.key.startsWith(PREFIX) }.mapNotNull { (k, v) ->
        try {
            val o = Json.parse(v) as? Map<*, *> ?: return@mapNotNull null
            val amount = (o["amount"] as? Double)?.toLong() ?: return@mapNotNull null
            if (amount <= 0) return@mapNotNull null
            val rel = (o["rel"] as? List<*>).orEmpty().mapNotNull { e ->
                val l = e as? List<*> ?: return@mapNotNull null
                val d = runCatching { LocalDate.parse(l[0] as String) }.getOrNull() ?: return@mapNotNull null
                d to ((l[1] as? Double)?.toLong() ?: return@mapNotNull null)
            }
            Reserve(k.removePrefix(PREFIX), (o["name"] as? String).orEmpty(), amount, LocalDate.parse(o["date"] as String), (o["tx"] as? String).orEmpty(),
                (o["plan"] as? String).orEmpty(), (o["note"] as? String).orEmpty(), rel)
        } catch (_: Exception) { null }
    }.sortedWith(compareBy({ it.date }, { it.id }))

    fun total(rs: List<Reserve>): Long = rs.sumOf { it.left }

    /** booking id → part of it put aside (the Spielraum ignores it) */
    fun asideByTx(rs: List<Reserve>): Map<String, Long> {
        val out = HashMap<String, Long>()
        for (r in rs) if (r.tx.isNotEmpty()) out[r.tx] = (out[r.tx] ?: 0) + r.amount
        return out
    }

    /** what was released into the cycle [start]..[end] (positive) */
    fun releasedIn(rs: List<Reserve>, start: LocalDate, end: LocalDate): Long =
        rs.sumOf { r -> r.releases.filter { !it.first.isBefore(start) && !it.first.isAfter(end) }.sumOf { it.second } }
}
