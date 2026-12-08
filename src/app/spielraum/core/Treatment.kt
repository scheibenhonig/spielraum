package app.spielraum.core

/** How a booking enters the Spielraum (it always enters the balance / liquidity). */
enum class Treat(val label: String, val short: String) {
    COUNT("Counts in the Spielraum", ""),
    /** e.g. a tax refund: real money, but not part of the cycle's budget */
    IGNORE("Not in the Spielraum", "⊘"),
    /** money laid out that comes back (business trip), and the money that comes back for it */
    REIMBURSABLE("Reimbursable", "↺"),
}

/**
 * Effective treatment of a booking: the booking's own setting, else the rule for its counterparty
 * and direction, else its category's setting (Tax refunds: not in the Spielraum by default).
 */
class Treatment(
    /** "groupKey|sign" → treatment */
    private val rules: Map<String, Treat>,
    /** category id → treatment (user settings over the defaults) */
    categories: Map<String, Treat>,
    private val category: (Tx) -> String,
) {
    val byCategory: Map<String, Treat> = DEFAULTS + categories

    fun of(t: Tx): Treat = t.flag ?: rules[ruleKey(t)] ?: byCategory[category(t)] ?: Treat.COUNT

    /** where the treatment comes from, for display */
    fun source(t: Tx): String = when {
        t.flag != null -> "set for this booking"
        rules.containsKey(ruleKey(t)) -> "rule for ${if (t.amount < 0) "payments to" else "money from"} “${Keys.display(t)}”"
        byCategory.containsKey(category(t)) -> "category ${Categories.name(category(t))}"
        else -> "default"
    }

    companion object {
        val DEFAULTS = mapOf(Categories.TAX_REFUND to Treat.IGNORE)
        fun ruleKey(t: Tx) = Keys.group(t) + "|" + (if (t.amount < 0) -1 else 1)
        val NONE = Treatment(emptyMap(), emptyMap()) { Categories.OTHER }
    }
}
