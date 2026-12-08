package app.spielraum.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.max

/**
 * Finds recurring payments and income: per counterparty and direction, bookings whose dates form a
 * regular series (weekly … yearly) with similar amounts. If the whole group is not regular (a shop
 * where you also buy other things), its amount clusters are tried one by one.
 */
object Recurring {
    /** amounts that belong to the same series / cluster */
    fun near(a: Long, center: Long): Boolean = abs(a - center) <= max(200L, center * 15 / 100)

    /** separator of the mandate part of a key: "huk coburg#m:12345" = one contract of a company */
    const val MANDATE = "#m:"

    /** key of a recurring payment created by hand without a booking: matched by a name in the booking */
    const val HINT = "hint:"

    fun keyMatches(t: Tx, key: String): Boolean {
        if (key.startsWith(HINT)) return Text.fold(Keys.display(t) + " " + t.counterparty + " " + t.purpose).contains(key.removePrefix(HINT))
        val i = key.indexOf(MANDATE)
        return if (i < 0) Keys.group(t) == key else key.regionMatches(0, Keys.group(t), 0, i) && Keys.group(t).length == i && key.substring(i + MANDATE.length) == t.mandateRef
    }

    fun matches(t: Tx, key: String, sign: Int, cluster: Long?, tol: Long? = null): Boolean =
        sign(t.amount) == sign && keyMatches(t, key) &&
            (cluster == null || abs(abs(t.amount) - cluster) <= (tol ?: max(200L, cluster * 15 / 100)))

    /**
     * A booking belongs to [r]: same counterparty and direction, and a plausible amount (between half
     * and twice the item's amount, so a 300 € expense refund from the employer is not the salary).
     */
    /**
     * Bookings the user added to (recurring id) or took out of ([UNLINKED]) a recurring payment by
     * hand: booking id → recurring id. Set from the settings before detection.
     */
    @Volatile var links: Map<String, String> = emptyMap()
    const val UNLINKED = "-"

    /** id prefix of recurring payments made by hand */
    const val MANUAL = "m:"

    /**
     * A recurring payment made by hand from one booking: this counterparty and direction, amounts
     * around this booking's (other bookings of the counterparty stay apart), next date one period on.
     */
    fun fromBooking(t: Tx, period: Period, amount: Long, category: String): RecItem {
        val sg = if (t.amount < 0) -1 else 1
        return RecItem(MANUAL + Text.sha1(t.id + period).take(10), Keys.group(t), sg, abs(t.amount), Keys.display(t), period,
            t.amount, t.date, category, t.account, 1, true, RecStatus.CONFIRMED,
            userAmount = if (amount != abs(t.amount)) sg * amount else null)
    }

    /** a recurring payment without any booking yet (new rent): matched later by [hint] in the booking */
    fun withoutBooking(name: String, hint: String, amount: Long, period: Period, first: LocalDate, category: String, account: String): RecItem {
        val h = Text.fold(hint.ifBlank { name }).trim()
        return RecItem(MANUAL + Text.sha1(name + first + amount).take(10), HINT + h, if (amount < 0) -1 else 1, null, name, period,
            amount, period.step(first, -1), category, account, 0, true, RecStatus.CONFIRMED)
    }

    fun matches(t: Tx, r: RecItem): Boolean {
        links[t.id]?.let { return it == r.id }
        val p = profiles[r.id]
        if (p != null && t.id in p.seen) return t.id in p.members
        if (!baseMatch(t, r)) return false
        // a booking the analysis has not seen yet (e.g. made up in a test): the learned rules
        if (p?.amount != null && abs(abs(t.amount) - p.amount) * 100 > p.amount) return false
        if (p?.word != null && p.word !in Patterns.words(t.purpose + " " + t.bookingText)) return false
        return true
    }

    /** counterparty, direction, amount group, and a plausible amount (half to twice the item's) */
    private fun baseMatch(t: Tx, r: RecItem): Boolean {
        if (!matches(t, r.key, r.sign, r.cluster, r.tol)) return false
        if (r.cluster != null) return true
        val ref = abs(r.amount); val a = abs(t.amount)
        return a * 2 >= ref && a <= ref * 2
    }

    /**
     * What a recurring payment learned from its bookings: which of the counterparty's bookings belong
     * to it ([members] of [seen]), its usual amount if it is a fixed one, a word its bookings share and
     * the counterparty's other bookings lack, and why the others were left out.
     */
    data class Profile(val members: Set<String>, val seen: Set<String>, val amount: Long?, val word: String?, val left: Map<String, String>,
                       val day: Int?)

    /** recurring id → profile; set by [applyProfiles] */
    @Volatile var profiles: Map<String, Profile> = emptyMap()

    /**
     * Learns each item's profile from all bookings (and the user's links), then takes its latest
     * amount and date from the bookings that really belong to it.
     */
    fun applyProfiles(recs: List<RecItem>, txs: List<Tx>): List<RecItem> {
        profiles = emptyMap()
        val ps = recs.mapNotNull { r -> analyze(r, txs)?.let { r.id to it } }.toMap()
        profiles = ps
        val byId = txs.associateBy { it.id }
        return recs.map { r ->
            val p = ps[r.id] ?: return@map r
            val last = (p.members.mapNotNull { byId[it] } + txs.filter { links[it.id] == r.id })
                .maxWithOrNull(compareBy({ it.date }, { it.sortKey })) ?: return@map r
            r.copy(amount = last.amount, lastDate = last.date)
        }
    }

    /**
     * For monthly and longer periods with at least three bookings:
     *  - one booking per period, the one nearest the usual day (within the period's slack);
     *  - a fixed amount (the same amount in at least half of the bookings): another amount once in
     *    between only with the same kind of text (a higher phone bill, not a ticket bought at the same
     *    company); repeated, it is a price change;
     *  - a word of the booking text that at least 80 % of its bookings share and at most 20 % of the
     *    counterparty's other bookings (also those the user took out) have.
     */
    fun analyze(r: RecItem, txs: List<Tx>): Profile? {
        if (r.period.months == 0 || r.key.startsWith(HINT)) return null
        val base = txs.filter { links[it.id] == null && baseMatch(it, r) }.sortedWith(compareBy({ it.date }, { it.sortKey }))
        if (base.size < 3) return null
        val left = LinkedHashMap<String, String>()
        val (mode, n) = base.groupingBy { abs(it.amount) }.eachCount().maxWithOrNull(compareBy({ it.value }, { it.key }))!!.toPair()
        val fixed = n >= 3 && n * 2 >= base.size
        val ref = if (fixed) base.filter { abs(it.amount) == mode } else base
        val anchor = ref.last().date
        val months = r.period.months.toLong()
        fun slot(t: Tx): Pair<Long, Long> {
            val diff = ChronoUnit.MONTHS.between(java.time.YearMonth.from(anchor), java.time.YearMonth.from(t.date))
            val k = Math.round(diff.toDouble() / months)
            val exp = anchor.plusMonths(k * months)
            return k to ChronoUnit.DAYS.between(exp, t.date)
        }
        var m = ArrayList<Tx>()
        val offDay = HashSet<String>()
        // period by period, oldest first: the booking whose amount continues the series (a price
        // change carries on), then the one nearest the usual day
        var cur: Long? = if (fixed) mode else null
        for ((_, l) in base.groupBy { slot(it).first }.toSortedMap()) {
            val inWin = l.filter { abs(slot(it).second) <= r.period.slack }
            for (t in l) if (t !in inWin) { left[t.id] = "not on the usual day"; offDay.add(t.id) }
            val c = cur
            val best = inWin.minWithOrNull(compareBy({ if (c != null) abs(abs(it.amount) - c) else 0L }, { abs(slot(it).second) })) ?: continue
            for (t in inWin) if (t !== best) left[t.id] = "a second booking in the same period"
            m.add(best)
            if (fixed) cur = abs(best.amount)
        }
        // the usual day does not hold (the day moved over time): no timing rule
        val timing = ref.count { it.id in offDay } * 10 <= ref.size * 3
        if (!timing) { left.clear(); m = ArrayList(base) }
        m.sortWith(compareBy({ it.date }, { it.sortKey }))
        if (fixed) {
            // words most of the series share: a one-off amount with the same kind of text (a higher phone
            // bill) still belongs to it; without shared words the text cannot tell, so it stays
            val ws = m.map { Patterns.words(it.purpose + " " + it.bookingText).toSet() }
            val shared = ws.flatten().distinct().filter { w -> ws.count { w in it } * 5 >= m.size * 4 }.toSet()
            val keep = m.filterIndexed { i, t ->
                val a = abs(t.amount)
                val ok = abs(a - mode) * 100 <= mode || (i > 0 && abs(m[i - 1].amount) == a) || (i < m.size - 1 && abs(m[i + 1].amount) == a) ||
                    shared.isEmpty() || Patterns.words(t.purpose + " " + t.bookingText).any { it in shared }
                if (!ok) left[t.id] = "different amount (usually ${Text.euro(mode)})"
                ok
            }
            m = ArrayList(keep)
        }
        val sg = r.sign
        val others = base.filter { it !in m } + txs.filter { links[it.id] == UNLINKED && keyMatches(it, r.key) && sign(it.amount) == sg }
        var word: String? = null
        if (others.isNotEmpty() && m.size >= 3) {
            val mw = m.map { Patterns.words(it.purpose + " " + it.bookingText).toSet() }
            val ow = others.map { Patterns.words(it.purpose + " " + it.bookingText).toSet() }
            word = mw.flatten().distinct().filter { w -> mw.count { w in it } * 5 >= m.size * 4 && ow.count { w in it } * 5 <= others.size }
                .maxWithOrNull(compareBy({ w -> mw.count { w in it } - ow.count { w in it } }, { it }))
            if (word != null) m = ArrayList(m.filter { t ->
                (word in Patterns.words(t.purpose + " " + t.bookingText)).also { ok -> if (!ok) left[t.id] = "text differs (no “$word”)" }
            })
        }
        if (m.isEmpty()) return null
        val amount = if (fixed) abs(m.last().amount) else null
        return Profile(m.map { it.id }.toSet(), base.map { it.id }.toSet(), amount, word, left.filterKeys { k -> m.none { it.id == k } },
            if (timing) anchor.dayOfMonth else null)
    }

    /**
     * The category chosen on a recurring payment ([byRec]: recurring id → category) for the item and
     * all its bookings, also future ones; a category set on a single booking stays.
     */
    fun withCategories(txs: List<Tx>, recs: List<RecItem>, byRec: Map<String, String>): Pair<List<Tx>, List<RecItem>> {
        if (byRec.isEmpty()) return txs to recs
        val items = recs.map { r -> byRec[r.id]?.let { r.copy(category = it) } ?: r }
        val withCat = items.filter { it.id in byRec && it.status != RecStatus.REJECTED }
        val out = txs.map { t ->
            if (t.categoryOverride != null) t
            else withCat.firstOrNull { matches(t, it) }?.let { t.copy(categoryOverride = byRec[it.id]) } ?: t
        }
        return out to items
    }

    private fun sign(a: Long) = if (a < 0) -1 else 1

    /** categories that never make a recurring suggestion on just two occurrences */
    private val variable = setOf("groceries", "dining", "shopping", "cash", "travel", "car", "transport", Categories.TRANSFER)

    /**
     * @param dataEnd last date covered by each account's data (an item is inactive when its next
     *        payment should already be in there)
     */
    fun detect(txs: List<Tx>, category: (Tx) -> String, dataEnd: (String) -> LocalDate, split: Set<String> = emptySet()): List<RecItem> {
        val out = ArrayList<RecItem>()
        val groups = txs.filter { it.amount != 0L && category(it) != Categories.TRANSFER }
            .groupBy { Keys.group(it) to sign(it.amount) }
        for ((k, all) in groups) {
            val (group, sg) = k
            if (all.size < 2) continue
            // several contracts with one company (two insurances): SEPA debits carry one mandate
            // reference per contract, so each mandate with at least two bookings is its own group
            val mandates = all.filter { it.mandateRef.isNotBlank() }.groupBy { it.mandateRef }.filterValues { it.size >= 2 }
            val parts = if (mandates.size >= 2)
                mandates.map { (m, l) -> "$group$MANDATE$m" to l } + listOf(group to all.filter { it.mandateRef !in mandates })
            else listOf(group to all)
            for ((key, list) in parts) {
                if (list.size < 2) continue
                val sorted = list.sortedWith(compareBy({ it.date }, { it.sortKey }))
                // several bookings on the same day: as many amount groups as bookings on such a day
                val perDay = sorted.groupBy { it.date }.values.map { it.size }
                val sameDay = perDay.count { it > 1 }
                val isSplit = "$key|$sg" in split || sameDay >= 2
                if (!isSplit) {
                    val whole = series(sorted, category)
                    if (whole != null) { out.add(item(key, sg, null, null, sorted, whole, category, dataEnd)); continue }
                }
                val kk = if (sameDay >= 2) perDay.maxOrNull()!!.coerceIn(2, 6) else 2
                val cls = if (isSplit) kMeans(sorted, kk) ?: clusters(sorted) else clusters(sorted)
                val centers = cls.map { cl -> cl.map { abs(it.amount) }.sorted()[cl.size / 2] }
                cls.forEachIndexed { i, cl ->
                    if (cl.size < 2) return@forEachIndexed
                    val p = series(cl, category) ?: return@forEachIndexed
                    // tolerance: never reach into the next group's amounts
                    val gap = centers.filterIndexed { j, _ -> j != i }.minOfOrNull { abs(it - centers[i]) }
                    val tol = minOf(max(200L, centers[i] * 15 / 100), gap?.let { it / 2 } ?: Long.MAX_VALUE)
                    out.add(item(key, sg, centers[i], tol, cl, p, category, dataEnd))
                }
            }
        }
        return out.sortedBy { it.name.lowercase() }
    }

    private fun item(key: String, sg: Int, center: Long?, tol: Long?, ts: List<Tx>, p: Period, category: (Tx) -> String, dataEnd: (String) -> LocalDate): RecItem {
        val last = ts.last()
        // the cluster id uses the oldest amount, which stays the same when newer data arrives
        val id = "r:$key:" + (if (sg < 0) "out" else "in") + (if (center != null) ":~${abs(ts.first().amount) / 100}" else "")
        val end = dataEnd(last.account)
        val active = !p.step(last.date, 1).plusDays(p.slack.toLong()).isBefore(end)
        return RecItem(id, key, sg, center, Keys.display(last), p, last.amount, last.date, category(last), last.account,
            ts.size, active, tol = tol)
    }

    /**
     * Splits bookings into [k] amount groups (1-D k-means on the absolute amounts, started at the
     * quantiles); null if a group would have fewer than two bookings.
     */
    fun kMeans(ts: List<Tx>, k: Int): List<List<Tx>>? {
        if (ts.size < 2 * k) return null
        val a = ts.map { abs(it.amount).toDouble() }
        val sorted = a.sorted()
        if (sorted.last() - sorted.first() < 1.0) return null
        var c = DoubleArray(k) { i -> sorted[(i * 2 + 1) * sorted.size / (2 * k)] }
        fun nearest(v: Double) = c.indices.minByOrNull { abs(v - c[it]) }!!
        repeat(30) {
            val groups = a.groupBy { nearest(it) }
            if (groups.size < k) return null
            c = DoubleArray(k) { i -> groups.getValue(i).average() }
        }
        val out = ts.groupBy { nearest(abs(it.amount).toDouble()) }.toSortedMap().values.toList()
        if (out.size < k || out.any { it.size < 2 }) return null
        return out
    }

    /** whether [r] can be split into two series (enough bookings in two amount groups) */
    fun canSplit(r: RecItem, txs: List<Tx>): Boolean =
        r.cluster == null && kMeans(txs.filter { matches(it, r.key, r.sign, null) }.sortedBy { it.date }, 2) != null

    /** groups of similar amounts (greedy over sorted absolute amounts) */
    private fun clusters(ts: List<Tx>): List<List<Tx>> {
        val out = ArrayList<MutableList<Tx>>()
        var start = -1L
        for (t in ts.sortedBy { abs(it.amount) }) {
            val a = abs(t.amount)
            if (out.isEmpty() || !near(a, start)) { out.add(ArrayList()); start = a }
            out.last().add(t)
        }
        return out.map { c -> c.sortedWith(compareBy({ it.date }, { it.sortKey })) }
    }

    /** the period if the (date-sorted) bookings form a regular series with similar amounts */
    fun series(ts: List<Tx>, category: (Tx) -> String): Period? {
        val byDay = ts.groupBy { it.date }.map { it.value.last() }
        if (byDay.size < 2) return null
        val iv = byDay.zipWithNext { a, b -> ChronoUnit.DAYS.between(a.date, b.date).toInt() }
        val med = iv.sorted()[iv.size / 2]
        val p = Period.values().firstOrNull { med in it.min..it.max } ?: return null
        if (byDay.size < p.minCount) return null
        val fits = iv.count { it in p.min..p.max }
        // a single missed period (twice the interval) is neutral, anything else counts against
        val bad = iv.count { it !in p.min..p.max && it !in 2 * p.min..2 * p.max }
        if (fits < p.minCount - 1 || bad * 4 > iv.size) return null
        val amounts = byDay.map { abs(it.amount) }
        val m = amounts.sorted()[amounts.size / 2]
        if (p.minCount <= 2) {
            // two occurrences are weak evidence: same amount (±5 %) and not a typical variable spend
            if (amounts.any { abs(it - m) > max(100L, m / 20) }) return null
            if (category(ts.last()) in variable) return null
        } else {
            val close = amounts.count { abs(it - m) <= max(200L, m / 5) }
            if (close * 4 < amounts.size * 3) return null
        }
        return p
    }

    /**
     * Keeps the user's decisions: detected items take status and amount from the stored ones; stored
     * confirmed / rejected items that are no longer detected stay (with their latest booking).
     */
    fun merge(stored: List<RecItem>, detected: List<RecItem>, txs: List<Tx>): List<RecItem> {
        val old = stored.associateBy { it.id }
        // an item made by hand becomes the detected one once the detection finds the same series
        val manualFor = HashMap<String, RecItem>()
        for (m in stored.filter { it.id.startsWith(MANUAL) && it.status != RecStatus.REJECTED }) {
            val d = detected.firstOrNull { it.id !in old && it.id !in manualFor && it.baseGroup == m.baseGroup &&
                (it.cluster == null || abs(abs(m.amount) - it.cluster) <= (it.tol ?: max(200L, it.cluster * 15 / 100))) } ?: continue
            manualFor[d.id] = m
        }
        val replaced = manualFor.values.map { it.id }.toSet()
        val out = LinkedHashMap<String, RecItem>()
        for (d in detected) {
            val s = old[d.id] ?: manualFor[d.id]
            out[d.id] = if (s != null) d.copy(status = s.status, userAmount = s.userAmount, endDate = s.endDate) else {
                // split / merged back: the parts take the decision of the whole and the other way round
                val related = stored.firstOrNull { it.baseGroup == d.baseGroup && it.status != RecStatus.SUGGESTED && it.shape != d.shape }
                if (related != null) d.copy(status = related.status, endDate = related.endDate) else d
            }
        }
        for (s in stored) {
            if (s.id in out || s.status == RecStatus.SUGGESTED || s.id in replaced) continue
            if (s.id.startsWith(MANUAL)) {
                // made by hand: keep it (with its newest booking), the detection does not know it
                val last = txs.filter { matches(it, s) }.maxWithOrNull(compareBy({ it.date }, { it.sortKey }))
                out[s.id] = if (last != null && last.date.isAfter(s.lastDate)) s.copy(lastDate = last.date, amount = last.amount) else s
                continue
            }
            // a whole-group item whose group is split now is replaced by the parts
            if (detected.any { it.baseGroup == s.baseGroup && it.shape != s.shape }) continue
            val last = txs.filter { matches(it, s) }.maxWithOrNull(compareBy({ it.date }, { it.sortKey }))
            out[s.id] = if (last != null && last.date.isAfter(s.lastDate)) s.copy(lastDate = last.date, amount = last.amount) else s
        }
        return out.values.toList()
    }
}
