package app.spielraum.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** What happens to a budget's result at the end of a cycle. */
enum class CarryMode(val label: String) {
    OFF("Off"),
    OVERRUNS("Overruns only"),
    BOTH("Overruns and leftovers"),
}

/**
 * A budget result carried into the following cycles: [amount] < 0 an overrun to make up, > 0 a
 * leftover to spend later; spread over [cycles] cycles after the one starting [from]. 0 = decided
 * not to carry.
 */
data class CarryEntry(val category: String, val from: LocalDate, val amount: Long, val cycles: Int)

/**
 * Carry-over between cycles moves money within a category: the budget changes by the carried share,
 * and a Spielraum line ("Budget overruns" / "Budget leftover") of the same amount keeps the rest of
 * the Spielraum as it was, so an overrun is really made up and a leftover really comes from before.
 */
object Carry {
    const val PREFIX = "carry:"
    const val MODE = "carry_mode"
    const val SPREAD = "carry_spread"
    const val PER_CATEGORY = "carrycat:"

    fun key(cat: String, from: LocalDate) = "$PREFIX$cat:$from"
    fun value(amount: Long, cycles: Int) = "$amount|$cycles"

    fun parse(settings: Map<String, String>): List<CarryEntry> = settings.filter { it.key.startsWith(PREFIX) }.mapNotNull { (k, v) ->
        val rest = k.removePrefix(PREFIX)
        val cat = rest.substringBeforeLast(':')
        val from = runCatching { LocalDate.parse(rest.substringAfterLast(':')) }.getOrNull() ?: return@mapNotNull null
        val a = v.substringBefore('|').toLongOrNull() ?: return@mapNotNull null
        CarryEntry(cat, from, a, v.substringAfter('|', "1").toIntOrNull()?.coerceIn(0, 12) ?: 1)
    }

    fun mode(settings: Map<String, String>, cat: String? = null): CarryMode {
        val raw = cat?.let { settings[PER_CATEGORY + it] } ?: settings[MODE]
        return runCatching { CarryMode.valueOf(raw ?: "OFF") }.getOrDefault(CarryMode.OFF)
    }

    fun spread(settings: Map<String, String>): Int = settings[SPREAD]?.toIntOrNull()?.coerceIn(1, 3) ?: 1

    /** share of [e] in its [k]-th cycle after the source cycle (the last share takes the rounding rest) */
    fun share(e: CarryEntry, k: Int): Long {
        if (e.cycles <= 0 || k !in 1..e.cycles) return 0
        val base = e.amount / e.cycles
        return if (k == e.cycles) e.amount - base * (e.cycles - 1) else base
    }

    /**
     * Carried amount per category for a cycle whose previous cycles start at [prevStarts] (newest
     * first): an entry from the k-th previous cycle (start within a week, salary dates move) gives its k-th share.
     */
    fun applied(entries: List<CarryEntry>, prevStarts: List<LocalDate>): Map<String, Long> {
        val out = HashMap<String, Long>()
        for (e in entries) {
            val k = prevStarts.indexOfFirst { abs(ChronoUnit.DAYS.between(it, e.from)) <= 7 } + 1
            if (k <= 0) continue
            val v = share(e, k)
            if (v != 0L) out[e.category] = (out[e.category] ?: 0) + v
        }
        return out
    }

    /** what the global / budget setting carries of a cycle's [result] (limit after carry − spent); null = nothing */
    fun proposal(mode: CarryMode, result: Long): Long? = when {
        abs(result) < 100 -> null
        result < 0 && mode != CarryMode.OFF -> result
        result > 0 && mode == CarryMode.BOTH -> result
        else -> null
    }
}

/** a budget's result in a finished cycle: [limit] after carry-over, [spent] all its category's spending */
data class CarryResult(val category: String, val cycle: Cycle, val limit: Long, val spent: Long) {
    /** > 0 left over, < 0 over */
    val result: Long get() = limit - spent
}
