import app.spielraum.core.*
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlin.math.abs
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** JVM tests of the pure Kotlin core (no Android). Run with test.sh. */

var failures = 0
fun check(cond: Boolean, msg: () -> String) {
    if (!cond) { failures++; println("FAIL: " + msg()) }
}
fun eq(a: Any?, b: Any?, what: String) = check(a == b) { "$what: expected $b, got $a" }

fun money(c: Long) = "%.2f".format(c / 100.0).replace('.', ',')

fun volksbankCsv(today: LocalDate): ByteArray = Demo.volksbankCsv(today)
fun revolutCsv(): ByteArray = Demo.revolutCsv(LocalDate.of(2026, 10, 18))

val camt = """<?xml version="1.0" encoding="UTF-8"?>
<Document xmlns="urn:iso:std:iso:20022:tech:xsd:camt.053.001.02"><BkToCstmrStmt><GrpHdr><MsgId>1</MsgId></GrpHdr>
<Stmt><Id>1</Id><Acct><Id><IBAN>DE44500105175407324931</IBAN></Id><Ccy>EUR</Ccy></Acct>
<Bal><Tp><CdOrPrtry><Cd>OPBD</Cd></CdOrPrtry></Tp><Amt Ccy="EUR">100.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Dt><Dt>2026-10-01</Dt></Dt></Bal>
<Bal><Tp><CdOrPrtry><Cd>CLBD</Cd></CdOrPrtry></Tp><Amt Ccy="EUR">50.00</Amt><CdtDbtInd>DBIT</CdtDbtInd><Dt><Dt>2026-10-02</Dt></Dt></Bal>
<Ntry><Amt Ccy="EUR">150.00</Amt><CdtDbtInd>DBIT</CdtDbtInd><Sts>BOOK</Sts><BookgDt><Dt>2026-10-02</Dt></BookgDt><ValDt><Dt>2026-10-02</Dt></ValDt>
<AddtlNtryInf>Basislastschrift</AddtlNtryInf><NtryDtls><TxDtls><Refs><MndtId>M-77</MndtId></Refs>
<RltdPties><Cdtr><Nm>Stadtwerke Testtal</Nm></Cdtr><CdtrAcct><Id><IBAN>DE11111111111111111111</IBAN></Id></CdtrAcct></RltdPties>
<RmtInf><Ustrd>Abschlag Strom</Ustrd><Ustrd>Oktober</Ustrd></RmtInf></TxDtls></NtryDtls></Ntry>
<Ntry><Amt Ccy="EUR">5.00</Amt><CdtDbtInd>DBIT</CdtDbtInd><Sts>PDNG</Sts><BookgDt><Dt>2026-10-02</Dt></BookgDt></Ntry>
</Stmt></BkToCstmrStmt></Document>"""

fun main(args: Array<String>) {
    // --- text helpers
    eq(Text.cents("-1.234,56"), -123456L, "cents de")
    eq(Text.cents("1,234.56"), 123456L, "cents en")
    eq(Text.cents("-12.5"), -1250L, "cents dot")
    eq(Text.cents("12,34-"), -1234L, "cents trailing minus")
    eq(Text.cents("1.000"), 100000L, "cents thousands")
    eq(Text.cents("0.0"), 0L, "cents zero")
    eq(Text.date("31.01.24"), LocalDate.of(2024, 1, 31), "date short")
    eq(Text.date("2024-01-31 14:03:22"), LocalDate.of(2024, 1, 31), "date iso")
    eq(Text.parseCsv("a;\"b;\"\"c\"\"\nd\";e\r\nx;y\n", ';'), listOf(listOf("a", "b;\"c\"\nd", "e"), listOf("x", "y")), "csv")

    val today = LocalDate.of(2026, 10, 18)

    // --- Volksbank CSV
    val vb = Importers.read(volksbankCsv(LocalDate.of(2026, 10, 15)), "Umsaetze.csv")
    eq(vb.format, "Bank CSV", "vb format")
    eq(vb.accounts.size, 1, "vb accounts")
    val acc = vb.accounts[0]
    eq(acc.id, "iban:DE44500105175407324931", "vb account id")
    eq(acc.balance, 412055L, "vb balance (newest row)")
    eq(acc.balanceDate, LocalDate.of(2026, 10, 12), "vb balance date")
    check(vb.txs.any { it.counterparty == "Hausverwaltung Berger GmbH" }) { "umlaut decoded" }
    eq(vb.txs.distinctBy { it.id }.size, vb.txs.size, "unique ids")
    // overlapping second import gives the same ids
    val vb2 = Importers.read(volksbankCsv(LocalDate.of(2026, 10, 15)), "again.csv")
    eq(vb2.txs.map { it.id }.toSet(), vb.txs.map { it.id }.toSet(), "stable ids")

    // --- Revolut CSV
    val rv = Importers.read(revolutCsv(), "account-statement.csv")
    eq(rv.format, "Revolut CSV", "rv format")
    eq(rv.skipped, 1, "rv pending skipped")
    eq(rv.accounts.single().id, "revolut:current:EUR", "rv account")
    val atm = rv.txs.single { it.bookingText == "ATM" }
    eq(atm.amount, -4200L, "rv fee included")
    eq(rv.accounts.single().balance, rv.txs.sumOf { it.amount }, "rv balance = sum")

    // --- Trade Republic CSV: same ids, amounts and order as the web app (pwa/test/traderepublic.test.ts)
    val tr = Importers.read(TR_CSV.toByteArray(), "transactions.csv")
    eq(tr.format, "Trade Republic CSV", "tr format")
    eq(tr.accounts.map { it.id }, listOf("traderepublic:EUR"), "tr account")
    eq(tr.skipped, 2, "tr skipped (split, USD)")
    eq(tr.txs.map { "${it.id} ${it.amount} ${it.sortKey}" }, TR_IDS, "tr ids as in the web app")
    val trCat = Categorizer(emptyMap(), setOf("DE44500105175407324931"))
    eq(tr.txs.map { trCat.of(it) }, listOf("transfer", "transfer", "groceries", "other", "income", "income", "taxrefund"), "tr categories")
    eq(Sources.id(tr.accounts[0]), "traderepublic", "tr source")

    // --- CAMT (also inside a zip)
    val zipBytes = ByteArrayOutputStream().also { bo ->
        ZipOutputStream(bo).use { z -> z.putNextEntry(ZipEntry("camt/2026-10-02.xml")); z.write(camt.toByteArray()); z.closeEntry() }
    }.toByteArray()
    val cm = Importers.read(zipBytes, "camt.zip")
    eq(cm.format, "CAMT XML", "camt format")
    eq(cm.skipped, 1, "camt pending skipped")
    val ct = cm.txs.single()
    eq(ct.amount, -15000L, "camt amount")
    eq(ct.counterparty, "Stadtwerke Testtal", "camt counterparty")
    eq(ct.purpose, "Abschlag Strom Oktober", "camt purpose")
    eq(ct.mandateRef, "M-77", "camt mandate")
    eq(cm.accounts.single().balance, -5000L, "camt closing balance")

    // --- categories
    val all = vb.txs + rv.txs
    val ownIbans = setOf("DE44500105175407324931")
    val cat = Categorizer(emptyMap(), ownIbans)
    fun catOf(name: String) = cat.of(all.first { Keys.display(it).startsWith(name) })
    eq(catOf("REWE"), "groceries", "cat rewe")
    eq(catOf("Hausverwaltung"), "housing", "cat rent")
    eq(catOf("ACME"), "income", "cat salary")
    eq(catOf("Disney"), "subscriptions", "cat netflix via paypal")
    eq(catOf("Telekom"), "utilities", "cat vodafone")
    eq(catOf("Revolut Bank"), "transfer", "cat top-up (Volksbank side)")
    eq(catOf("Top-Up"), "transfer", "cat top-up (Revolut side)")
    eq(catOf("Café"), "dining", "cat café")
    eq(catOf("Cash at"), "cash", "cat atm")
    val wero = Tx("w1", "iban:X", today, 2350, counterparty = "Max Mustermann", purpose = "Wero Pizza Freitag", bookingText = "Gutschrift")
    eq(cat.of(wero), "reimbursement", "incoming Wero = reimbursement")
    eq(cat.of(wero.copy(id = "w2", amount = -2350)), "dining", "outgoing Wero is spending")
    val wero2 = Tx("w4", "iban:X", today, 1500, counterparty = "Kolle", purpose = "Wero: Kolle EREF: 01a1393ab6c772469b7a8d1b5584604f", bookingText = "Gutschrift")
    eq(cat.of(wero2), "reimbursement", "real Volksbank Wero text")
    eq(cat.of(wero.copy(id = "w3", purpose = "Lohn Oktober", bookingText = "Gutschrift")), "income", "salary booked as Gutschrift")
    Categories.custom = listOf(Category("c_hobby_1", "Hobby", "🎨", emptyList()))
    check(Categories.all.last().id == "other" && Categories.byId.containsKey("c_hobby_1")) { "custom categories before Other" }
    Categories.custom = emptyList()
    eq(Keys.group(all.first { Keys.display(it).startsWith("REWE") }), "rewe markt", "group key")
    eq(Keys.display(all.first { it.purpose.contains("Disney") }), "Disney Plus", "paypal merchant")
    val rules = Categorizer(mapOf("rewe markt" to "dining"), ownIbans)
    eq(rules.of(all.first { Keys.display(it).startsWith("REWE") }), "dining", "user rule")

    // --- recurring detection
    val accounts = vb.accounts + rv.accounts
    val end = all.groupBy { it.account }.mapValues { e -> e.value.maxOf { it.date } }
    val found = Recurring.detect(all, cat::of, dataEnd = { end[it] ?: today })
    val names = found.associateBy { it.name }
    println("detected: " + found.joinToString { "${it.name} ${it.period} ${it.amount} active=${it.active}" })
    eq(names["Hausverwaltung Berger GmbH"]?.period, Period.MONTHLY, "rent monthly")
    eq(names["ACME Software GmbH"]?.period, Period.MONTHLY, "salary monthly")
    eq(names["Disney Plus"]?.period, Period.MONTHLY, "netflix monthly")
    eq(names["Telekom Deutschland GmbH"]?.amount, -4495L, "vodafone latest amount")
    eq(names["Spotify"]?.period, Period.MONTHLY, "spotify monthly")
    check(found.none { it.name.startsWith("REWE") }) { "groceries not recurring" }
    check(found.none { it.name.startsWith("Mediamarkt") }) { "two equal purchases not recurring" }
    check(found.none { it.name.startsWith("Revolut") || it.name.startsWith("Top-Up") }) { "transfers not recurring" }
    check(found.none { it.name.startsWith("Café") && it.period != Period.MONTHLY }) { "café" }

    // --- merge keeps decisions
    val confirmed = found.map {
        when (it.name) {
            "Café Glück" -> it.copy(status = RecStatus.REJECTED)
            else -> it.copy(status = RecStatus.CONFIRMED)
        }
    }
    val merged = Recurring.merge(confirmed, found, all)
    eq(merged.count { it.status == RecStatus.CONFIRMED }, found.size - (if (names.containsKey("Café Glück")) 1 else 0), "merge keeps status")

    // --- forecast on 18 Oct with data until 15 Oct
    val fc = Forecaster.compute(today, Cycles.calendar(today), accounts, all, merged, mapOf("groceries" to 40000L, "dining" to 2000L), cat::of)
    println("forecast: balance=${fc.balance} openOut=${fc.openOut} openIn=${fc.openIn} reserve=${fc.budgetReserve} free=${fc.free} perDay=${fc.perDay}")
    fc.dues.forEach { println("  due ${it.date} ${it.item.name} ${it.amount} ${it.state}") }
    eq(fc.balance, 412055L + rv.accounts.single().balance!!, "forecast balance")
    // Netflix was paid 15.10, rent 01.10, Vodafone 03.10, Spotify 07.10 → paid; salary 27.10 still expected
    eq(fc.openIn, 285000L, "salary expected")
    eq(fc.openOut, 0L, "no fixed costs still due in October")
    check(fc.dues.any { it.item.name == "Hausverwaltung Berger GmbH" && it.state == DueState.PAID }) { "rent paid" }
    val groceries = fc.budgets.single { it.category == "groceries" }
    check(groceries.spent > 0 && groceries.reserve == 40000L - groceries.spent) { "groceries budget $groceries" }
    eq(fc.endBalance, fc.balance + 285000L - fc.budgetReserve, "end balance")
    eq(fc.free, fc.endBalance - fc.startBalance, "Spielraum = end balance - start balance")
    eq(fc.free, fc.moneyIn + fc.openIn + fc.fixedPaid + fc.openOut + fc.variableSpent + fc.transfers - fc.budgetReserve, "Spielraum from income")
    eq(fc.daysLeft, 14, "days left")

    // a confirmed monthly item last paid in September, data until 15 Oct: October date missed, not counted
    val fc2 = Forecaster.compute(LocalDate.of(2026, 11, 2), Cycles.calendar(LocalDate.of(2026, 11, 2)), accounts, all, merged, emptyMap(), cat::of)
    check(fc2.dues.any { it.item.name == "Hausverwaltung Berger GmbH" && it.state == DueState.OPEN && it.date == LocalDate.of(2026, 11, 1) }) { "rent open in November" }
    eq(fc2.openIn, 285000L, "salary open in November")

    // waterfall adds up: start balance + bookings of the cycle = balance
    eq(fc.startBalance + fc.moneyIn + fc.fixedPaid + fc.variableSpent + fc.transfers, fc.balance, "waterfall")
    eq(fc.fixedPaid, -(78000L + 4495 + 899 + 1199 + 2680), "fixed costs paid in October (incl. the bi-monthly Lidl item)")
    check(fc.variableSpent < 0) { "variable spending" }
    // liquidity: lowest point before the salary on 27.10 (budgets spread over the days)
    check(fc.lowBalance < fc.endBalance && fc.lowDate.isBefore(LocalDate.of(2026, 10, 28))) { "low point ${fc.lowBalance} ${fc.lowDate}" }

    // sources: one per bank; a Revolut pocket with old bookings does not make Revolut stale
    val pocket = app.spielraum.core.Account("revolut:savings:EUR", "Revolut Savings (EUR)", balance = 100, balanceDate = LocalDate.of(2026, 8, 14), bank = "Revolut")
    val srcs = Sources.all(accounts + pocket, all)
    eq(srcs.size, 2, "two sources")
    eq(srcs.single { it.id == "revolut" }.asOf, LocalDate.of(2026, 10, 16), "revolut fresh")
    eq(srcs.single { it.id == "blz:50010517" }.asOf, LocalDate.of(2026, 10, 12), "volksbank fresh")

    // cycles
    val salary = Cycles.mainIncome(merged, null)
    eq(salary?.name, "ACME Software GmbH", "main income")
    val sc = Cycles.salary(today, salary!!, all)
    eq(sc.start to sc.end, LocalDate.of(2026, 9, 28) to LocalDate.of(2026, 10, 27), "salary cycle")
    val sc2 = Cycles.salary(LocalDate.of(2026, 10, 30), salary, all) // October salary not in the data yet
    eq(sc2.start to sc2.end, LocalDate.of(2026, 10, 28) to LocalDate.of(2026, 11, 27), "salary cycle, salary due")
    val fcs = Forecaster.compute(LocalDate.of(2026, 10, 30), sc2, accounts, all, merged, emptyMap(), cat::of)
    eq(fcs.openIn, 285000L, "salary expected in new cycle")
    val fcs1 = Forecaster.compute(today, sc, accounts, all, merged, emptyMap(), cat::of)
    eq(fcs1.openIn, 0L, "next salary is outside the cycle")
    eq(fcs1.moneyIn, 285000L, "September salary is in this cycle")
    eq(Cycles.fixedDay(LocalDate.of(2026, 10, 18), 25).let { it.start to it.end }, LocalDate.of(2026, 9, 25) to LocalDate.of(2026, 10, 24), "fixed day")
    eq(Cycles.fixedDay(LocalDate.of(2026, 3, 1), 31).let { it.start to it.end }, LocalDate.of(2026, 2, 28) to LocalDate.of(2026, 3, 30), "fixed day 31")

    // AES zip (WinZip AE-2)
    eq(SecureZip.pbkdf2("password".toByteArray(), "salt".toByteArray(), 1, 20).joinToString("") { "%02x".format(it) },
        "0c60c80f961f0e71f3a9b524af6012062fe037a6", "pbkdf2 RFC 6070")
    val payload = ByteArray(100_000) { (it * 7 % 251).toByte() }
    val z = SecureZip.write(listOf("spielraum.db" to payload, "info.txt" to "hallo".toByteArray()), "geheim äß")
    check(SecureZip.isEncrypted(z)) { "encrypted" }
    val back = SecureZip.read(z, "geheim äß")
    check(back["spielraum.db"]!!.contentEquals(payload) && String(back["info.txt"]!!) == "hallo") { "zip round trip" }
    check(try { SecureZip.read(z, "falsch"); false } catch (e: SecureZip.WrongPassword) { true }) { "wrong password" }
    val plainZip = SecureZip.write(listOf("a.txt" to "x".toByteArray()), null)
    check(!SecureZip.isEncrypted(plainZip) && String(SecureZip.read(plainZip, null)["a.txt"]!!) == "x") { "plain zip" }
    if (args.isNotEmpty()) {
        java.io.File(args[0], "aes.zip").writeBytes(SecureZip.write(listOf("spielraum.db" to payload), "test123"))
        java.io.File(args[0], "payload.bin").writeBytes(payload)
    }

    // split: two contracts at one company, charged on the same day
    val two = ArrayList<Tx>()
    for (mo in 4..10) for ((i, amt) in listOf(-999L, -2999L).withIndex())
        two.add(Tx("v$mo$i", "iban:X", LocalDate.of(2026, mo, 3), amt + (if (mo == 9 && i == 1) -100 else 0), counterparty = "Telekom Deutschland GmbH"))
    val twoFound = Recurring.detect(two, { "utilities" }, { LocalDate.of(2026, 10, 15) })
    eq(twoFound.map { it.amount }.sorted(), listOf(-2999L, -999L), "same-day split")
    // manual split of a group with different amounts on different days
    val alt = (4..10).flatMap { mo -> listOf(Tx("a$mo", "iban:X", LocalDate.of(2026, mo, 1), -4000, counterparty = "Stadtwerke"),
        Tx("b$mo", "iban:X", LocalDate.of(2026, mo, 20), -1500, counterparty = "Stadtwerke")) }
    val whole = Recurring.detect(alt, { "utilities" }, { LocalDate.of(2026, 10, 25) })
    check(whole.none { it.cluster == null }) { "irregular whole group not one item: $whole" }
    val group = Keys.group(alt[0])
    val parent = RecItem("r:$group:out", group, -1, null, "Stadtwerke", Period.MONTHLY, -1500, LocalDate.of(2026, 10, 20), "utilities", "iban:X", 14, true, RecStatus.CONFIRMED)
    check(Recurring.canSplit(parent, alt)) { "can split" }
    val parts = Recurring.detect(alt, { "utilities" }, { LocalDate.of(2026, 10, 25) }, setOf(parent.group))
    eq(parts.map { it.amount }.sorted(), listOf(-4000L, -1500L), "manual split")
    val mergedParts = Recurring.merge(listOf(parent), parts, alt)
    check(mergedParts.size == 2 && mergedParts.all { it.status == RecStatus.CONFIRMED }) { "parts inherit confirmation: $mergedParts" }

    // end date: a confirmed item ending before the next date is not due any more
    val ended = merged.map { if (it.name == "ACME Software GmbH") it.copy(endDate = LocalDate.of(2026, 10, 1)) else it }
    eq(Forecaster.compute(today, Cycles.calendar(today), accounts, all, ended, emptyMap(), cat::of).openIn, 0L, "ended salary not expected")

    // 6-month projection and budget suggestion
    val sugg = Budgets.suggest(today, all, merged, accounts.map { it.id }.toSet(), cat::of)
    println("budget suggestion: $sugg")
    check((sugg["groceries"] ?: 0) in 10000..40000) { "groceries suggestion" }
    val avg = Budgets.average(today, all, merged, accounts.map { it.id }.toSet(), cat::of)
    check(avg["groceries"]!! <= sugg["groceries"]!! && sugg["groceries"]!! - avg["groceries"]!! < 1000) { "average vs rounded suggestion" }
    check("housing" !in sugg) { "fixed costs not in budget suggestion" }
    check("other" !in sugg) { "no budget suggestion for Other" }
    check((avg["housing"] ?: 0) == 78000L) { "average includes recurring payments: ${avg["housing"]}" }
    // budgets cover recurring payments too; one still due is not set aside twice
    val hb = Forecaster.compute(today, Cycles.calendar(today), accounts, all, merged, mapOf("housing" to 170000L), cat::of).budgets.single()
    eq(hb.spent to hb.reserve, 78000L to 92000L, "housing budget: rent paid counts")
    val nov = LocalDate.of(2026, 11, 2)
    val hn = Forecaster.compute(nov, Cycles.calendar(nov), accounts, all, merged, mapOf("housing" to 170000L), cat::of).budgets.single()
    eq(Triple(hn.spent, hn.fixedOpen, hn.reserve), Triple(0L, 78000L, 92000L), "housing budget: rent still due not set aside twice")
    eq(Budgets.recurringMonthly("housing", merged, today), 78000L, "recurring per month in housing")
    // carry-over: 100 € over in September, spread over 2 cycles; 80 € left in September carried
    val sepStart = LocalDate.of(2026, 9, 1)
    val over = CarryEntry("groceries", sepStart, -10000, 2)
    eq(listOf(Carry.share(over, 1), Carry.share(over, 2), Carry.share(over, 3)), listOf(-5000L, -5000L, 0L), "spread")
    eq(Carry.share(CarryEntry("x", sepStart, -10001, 3), 3), -3335L, "rounding rest in the last share")
    val octPrev = listOf(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 8, 1))
    eq(Carry.applied(listOf(over), octPrev), mapOf("groceries" to -5000L), "first share in October")
    eq(Carry.applied(listOf(over), listOf(LocalDate.of(2026, 10, 1)) + octPrev), mapOf("groceries" to -5000L), "second share in November")
    eq(Carry.applied(listOf(over), listOf(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 10, 1)) + octPrev), emptyMap<String, Long>(), "done after two")
    eq(Carry.proposal(CarryMode.OVERRUNS, 8000) to Carry.proposal(CarryMode.BOTH, 8000), null to 8000L, "leftovers only with BOTH")
    eq(Carry.proposal(CarryMode.OVERRUNS, -10000), -10000L, "overrun carried")
    val gNo = Forecaster.compute(today, Cycles.calendar(today), accounts, all, merged, mapOf("groceries" to 40000L), cat::of)
    val gOver = Forecaster.compute(today, Cycles.calendar(today), accounts, all, merged, mapOf("groceries" to 40000L), cat::of, carries = mapOf("groceries" to -5000L))
    val gLeft = Forecaster.compute(today, Cycles.calendar(today), accounts, all, merged, mapOf("groceries" to 40000L), cat::of, carries = mapOf("groceries" to 8000L))
    eq(gOver.budgets.single().effLimit to gOver.budgetOverruns, 35000L to -5000L, "overrun: smaller budget and a line")
    eq(gOver.free, gNo.free, "overrun made up: the rest of the Spielraum unchanged")
    eq(gLeft.budgets.single().effLimit to gLeft.budgetLeftover, 48000L to 8000L, "leftover: bigger budget and a line")
    eq(gLeft.free, gNo.free, "leftover from before: the rest of the Spielraum unchanged")
    check(Carry.parse(mapOf(Carry.key("c_x_1", sepStart) to Carry.value(-10000, 2))).single() == CarryEntry("c_x_1", sepStart, -10000, 2)) { "carry setting round trip" }
    val dbAcc = vb.accounts[0].id
    // Deutsche Bahn: a 63 € subscription on the 1st (68 € from August), tickets in between
    val dbT = ArrayList<Tx>()
    for (mo in 3..10) dbT.add(Tx("db$mo", dbAcc, LocalDate.of(2026, mo, 1), if (mo >= 8) -6800 else -6300, counterparty = "DB Vertrieb GmbH",
        purpose = "Deutschlandticket Abo ${mo}/2026 Kd 4711"))
    dbT.add(Tx("dbt1", dbAcc, LocalDate.of(2026, 4, 2), -5600, counterparty = "DB Vertrieb GmbH", purpose = "Fahrkarte Hamburg 0815"))
    dbT.add(Tx("dbt2", dbAcc, LocalDate.of(2026, 5, 17), -6300, counterparty = "DB Vertrieb GmbH", purpose = "Fahrkarte Berlin 4711"))
    dbT.add(Tx("dbt3", dbAcc, LocalDate.of(2026, 6, 30), -5600, counterparty = "DB Vertrieb GmbH", purpose = "Fahrkarte Kiel"))
    dbT.add(Tx("dbt4", dbAcc, LocalDate.of(2026, 9, 1), -6300, counterparty = "DB Vertrieb GmbH", purpose = "Fahrkarte Bonn 77"))
    // a month without the subscription, a ticket on the usual day: different amount and text → out
    dbT.removeAll { it.id == "db6" }; dbT.add(Tx("dbt5", dbAcc, LocalDate.of(2026, 6, 1), -2990, counterparty = "DB Vertrieb GmbH", purpose = "Fahrkarte Lübeck"))
    val dbRec = RecItem("r:db", Keys.group(dbT[0]), -1, null, "DB Vertrieb GmbH", Period.MONTHLY, -5600, LocalDate.of(2026, 9, 1), "transport", dbAcc, 12, true, RecStatus.CONFIRMED)
    val dbApplied = Recurring.applyProfiles(listOf(dbRec), dbT).single()
    val dbProf = Recurring.profiles[dbRec.id]!!
    println("db profile: members=${dbProf.members.sorted()} left=${dbProf.left} word=${dbProf.word} amount=${dbProf.amount}")
    eq(dbProf.members, (3..10).filter { it != 6 }.map { "db$it" }.toSet(), "only the subscription (price change kept, tickets out)")
    eq(dbProf.word, "deutschlandticket", "learned word")
    eq(dbApplied.amount to dbApplied.lastDate, -6800L to LocalDate.of(2026, 10, 1), "latest amount from the subscription, not a ticket")
    check(!Recurring.matches(Tx("x", dbAcc, LocalDate.of(2026, 11, 1), -6800, counterparty = "DB Vertrieb GmbH", purpose = "Fahrkarte"), dbApplied)) { "new ticket not matched" }
    check(Recurring.matches(Tx("y", dbAcc, LocalDate.of(2026, 11, 1), -6800, counterparty = "DB Vertrieb GmbH", purpose = "Deutschlandticket Abo 11"), dbApplied)) { "new subscription matched" }
    // taken out by hand: it stays out; the analysis also learns from it
    Recurring.links = mapOf("db5" to Recurring.UNLINKED)
    Recurring.applyProfiles(listOf(dbRec), dbT)
    check(!Recurring.matches(dbT.first { it.id == "db5" }, dbRec) && Recurring.profiles[dbRec.id]!!.members.size == 6) { "unlinked stays out" }
    Recurring.links = emptyMap(); Recurring.profiles = emptyMap()

    // a category chosen on a recurring payment: the item and all its bookings, a single booking's own choice stays
    val vfRec = merged.first { it.name.startsWith("Telekom") }
    val vfTxs = all.filter { Recurring.matches(it, vfRec) }
    val (ctx, crecs) = Recurring.withCategories(all.map { if (it.id == vfTxs[0].id) it.copy(categoryOverride = "fees") else it }, merged, mapOf(vfRec.id to "subscriptions"))
    eq(crecs.first { it.id == vfRec.id }.category, "subscriptions", "recurring category")
    eq(ctx.filter { t -> vfTxs.any { it.id == t.id } }.map { it.categoryOverride }.toSet(), setOf("fees", "subscriptions"), "bookings follow, own choice stays")
    check(ctx.filter { t -> vfTxs.none { it.id == t.id } }.all { it.categoryOverride == null }) { "other bookings unchanged" }
    eq(Projection.compute(fc, merged, all, mapOf("housing" to 100000L)).monthlyBudgets, 22000L, "forecast: only the budget beyond the rent")
    // a suggested (not yet confirmed) recurring payment is not budget either
    val onlySuggested = merged.map { if (it.name.startsWith("Hausverwaltung")) it.copy(status = RecStatus.SUGGESTED) else it }
    check("housing" !in Budgets.suggest(today, all, onlySuggested, accounts.map { it.id }.toSet(), cat::of)) { "suggested recurring not budget" }
    eq(fc.spendByCategory["housing"], 78000L, "rent counts towards a housing budget")
    val proj = Projection.compute(fc, merged, all, mapOf("groceries" to 40000L, "dining" to 2000L))
    eq(proj.points.size, 183, "projection days")
    val perMonth = merged.filter { it.status == RecStatus.CONFIRMED }.sumOf { it.monthly } - 42000
    val drift = proj.points.last().balance - proj.points[30].balance
    println("projection: low=${proj.low} end=${proj.points.last()} drift=$drift perMonth=$perMonth")
    check(abs(drift - perMonth * 152 / 30.44) < 60000) { "projection drift $drift vs ${perMonth * 5}" }

    // treatment: a tax refund and a reimbursed business trip do not change the Spielraum
    val accId = vb.accounts[0].id
    val refund = Tx("tr1", accId, LocalDate.of(2026, 10, 10), 84000, counterparty = "Finanzamt Testtal", purpose = "Erstattung ESt 2025")
    val trip = Tx("bt1", accId, LocalDate.of(2026, 10, 6), -45000, counterparty = "Lufthansa", purpose = "Flug Hamburg")
    val tripBack = Tx("bt2", accId, LocalDate.of(2026, 10, 14), 30000, counterparty = "ACME Software GmbH", purpose = "Reisekosten 09/2026")
    val withExtra = all + listOf(refund, trip, tripBack)
    val acc2 = accounts.map { if (it.id == accId) it.copy(balance = it.balance!! + 84000 - 45000 + 30000) else it }
    val cat2 = Categorizer(emptyMap(), ownIbans)
    eq(cat2.of(refund), "taxrefund", "tax refund category")
    val treat = Treatment(mapOf(Treatment.ruleKey(tripBack) to Treat.REIMBURSABLE), emptyMap(), cat2::of)
    val flagged = withExtra.map { if (it.id == "bt1") it.copy(flag = Treat.REIMBURSABLE) else it }
    eq(treat.of(refund), Treat.IGNORE, "tax refund ignored by default")
    eq(treat.of(tripBack), Treat.REIMBURSABLE, "counterparty rule (incoming only)")
    eq(treat.of(all.first { it.counterparty == "ACME Software GmbH" }), Treat.REIMBURSABLE, "same counterparty+direction")
    val treat2 = Treatment(emptyMap(), emptyMap(), cat2::of)
    val base = Forecaster.compute(today, Cycles.calendar(today), accounts, all, merged, emptyMap(), cat::of)
    // the trip is laid out and the money is expected back; the 300 € from ACME is not matched (amount too far off) → income
    val tripPlan = Planned("rf1", "Trip", 45000, LocalDate.of(2026, 10, 30), trip.date, origin = "bt1")
    fun fcT(vararg p: Planned) = Forecaster.compute(today, Cycles.calendar(today), acc2, withExtra, merged, emptyMap(), cat2::of, treat2::of, plans = p.toList())
    val fx = fcT(tripPlan)
    eq(fx.free, base.free + 30000, "refund ignored, trip expected back; repayment (not matched) counts")
    eq(fx.excluded, 84000L - 45000, "excluded sum")
    eq(fx.refundsOpen, 45000L, "45000 still to come back")
    eq(fx.startBalance + fx.moneyIn + fx.fixedPaid + fx.variableSpent + fx.transfers + fx.excluded, fx.balance, "waterfall with excluded")
    // matched by hand: the 300 € are money back for the trip, 150 € still expected
    val fy = fcT(tripPlan.copy(matched = listOf("bt2")))
    eq(fy.free, base.free, "Spielraum unchanged by tax refund and the trip")
    eq(fy.refundsOpen, 15000L, "15000 still to come back")
    eq(fy.plans.single().status(today), PlanStatus.PARTLY, "partly received")
    eq(fy.buckets["bt2"], Bucket.EXCLUDED, "money back not counted")
    // only 300 € of the 450 € were ever expected back: 150 € count as spending
    val fz = fcT(tripPlan.copy(amount = 30000, matched = listOf("bt2")))
    eq(fz.free, base.free - 15000, "partial refund: the rest counts")
    eq(fz.refundsOpen, 0L, "fully received")
    eq(fz.countedPart["bt1"], -15000L, "counted part of the outlay")
    eq(fz.buckets["bt1"], Bucket.VARIABLE, "the counted part is spending")
    eq(fz.startBalance + fz.moneyIn + fz.fixedPaid + fz.variableSpent + fz.transfers + fz.excluded, fz.balance, "waterfall with a partial refund")
    // closed short today: the 150 € that never came count in this cycle
    val fc5 = fcT(tripPlan.copy(matched = listOf("bt2"), closed = today))
    eq(fc5.refundShortfall, -15000L, "shortfall")
    eq(fc5.free, base.free - 15000, "shortfall in the closing cycle")
    eq(fc5.refundsOpen, 0L, "closed: nothing expected")
    val fc6 = fcT(tripPlan.copy(matched = listOf("bt2"), closed = LocalDate.of(2026, 11, 3)))
    eq(fc6.free to fc6.refundShortfall, base.free to 0L, "closed in a later cycle: not this one")
    // an open refund with a date ahead is in the projection
    val projR = Projection.compute(fy, merged, withExtra, emptyMap())
    val p29 = projR.points.first { it.date == LocalDate.of(2026, 10, 29) }.balance
    eq(projR.points.first { it.date == LocalDate.of(2026, 10, 30) }.balance - p29, 15000L, "money back on its date")
    // friends pay back a dinner one by one
    val dinner = Tx("d1", accId, LocalDate.of(2026, 10, 9), -12000, counterparty = "Trattoria", purpose = "Restaurant")
    val f1 = Tx("d2", accId, LocalDate.of(2026, 10, 10), 4000, counterparty = "Anna", purpose = "Wero Pizza")
    val f2 = Tx("d3", accId, LocalDate.of(2026, 10, 12), 4000, counterparty = "Ben", purpose = "Wero Pizza")
    val dPlan = Planned("rf2", "Dinner", 8000, LocalDate.of(2026, 10, 23), dinner.date, origin = "d1", matched = listOf("d2", "d3"))
    val acc4 = accounts.map { if (it.id == accId) it.copy(balance = it.balance!! - 4000) else it }
    val fd0 = Forecaster.compute(today, Cycles.calendar(today), acc4, all + listOf(dinner, f1, f2), merged, emptyMap(), cat::of)
    val fd = Forecaster.compute(today, Cycles.calendar(today), acc4, all + listOf(dinner, f1, f2), merged, emptyMap(), cat::of, plans = listOf(dPlan))
    eq(fd.free, fd0.free, "friends' share: same Spielraum (repayments counted before)")
    eq(fd.spendByCategory["dining"], (fd0.spendByCategory["dining"] ?: 0) - 8000, "dining: only the own 40 € of the dinner")
    eq(fd.plans.single().status(today), PlanStatus.MATCHED, "fully received")
    val onlyAnna = Forecaster.compute(today, Cycles.calendar(today), acc4, all + listOf(dinner, f1, f2), merged, emptyMap(), cat::of, plans = listOf(dPlan.copy(matched = listOf("d2"))))
    eq(onlyAnna.refundsOpen, 4000L, "Ben still owes 40 €")
    // suggestions to match by hand: within 5 % of what is still expected
    val cands = Plans.candidates(onlyAnna.plans.single(), listOf(f2, f2.copy(id = "d4", amount = 4300), f2.copy(id = "d5", amount = 4250)), emptySet())
    eq(cands.map { it.id }, listOf("d3"), "5 % margin")
    // the old "reimbursable" flag becomes money expected back
    val mig = Plans.fromReimbursable(withExtra.map { if (it.id == "bt1" || it.id == "bt2") it.copy(flag = Treat.REIMBURSABLE) else it },
        { it.flag == Treat.REIMBURSABLE }, { Keys.display(it) }, cat2::of)
    eq(mig.map { Triple(it.origin, it.amount, it.matched) }, listOf(Triple("bt1", 45000L, listOf("bt2"))), "reimbursable → refund")

    // planned payments: a normal one counts like a fixed cost; save-up spreads the amount over time
    val cal = Cycles.calendar(today)
    val sofa = Planned("p1", "Sofa", -60000, LocalDate.of(2026, 10, 30), LocalDate.of(2026, 10, 1))
    val bike = Planned("p2", "Bike", -100000, LocalDate.of(2027, 4, 30), LocalDate.of(2026, 10, 1), saveUp = true)
    val fp = Forecaster.compute(today, cal, accounts, all, merged, emptyMap(), cat::of, plans = listOf(sofa, bike))
    eq(fp.plannedOpen, -60000L, "sofa still due")
    val bikeShare = bike.savingIn(cal.start, cal.end)
    eq(bikeShare, 100000L * 31 / 212, "31 of 212 days of the bike this month")
    eq(fp.free, base.free - 60000 - bikeShare, "plans lower the Spielraum")
    eq(fp.endBalance, base.endBalance - 60000, "only the sofa leaves the account this cycle")
    // the sofa gets booked: now "planned, paid" instead of "still due", Spielraum unchanged
    val sofaTx = Tx("s1", accId, LocalDate.of(2026, 10, 12), -58900, counterparty = "IKEA", purpose = "Sofa")
    val acc3 = accounts.map { if (it.id == accId) it.copy(balance = it.balance!! - 58900) else it }
    val fp2 = Forecaster.compute(today, cal, acc3, all + sofaTx, merged, emptyMap(), cat::of, plans = listOf(sofa, bike))
    eq(fp2.plans.first { it.plan.id == "p1" }.tx?.id, "s1", "sofa matched")
    eq(fp2.plannedPaid to fp2.plannedOpen, -58900L to 0L, "sofa paid")
    eq(fp2.free, base.free - 58900 - bikeShare, "paid sofa in the Spielraum")
    eq(fp2.startBalance + fp2.moneyIn + fp2.fixedPaid + fp2.variableSpent + fp2.transfers + fp2.excluded + fp2.plannedPaid, fp2.balance, "waterfall with plans")
    // the bike bought in April: paid from savings, not from that cycle's Spielraum
    val notThis = sofa.copy(skip = setOf("s1"))
    eq(Plans.match(listOf(notThis), listOf(sofaTx)).single().tx, null, "not this booking")
    val april = LocalDate.of(2027, 4, 20)
    val bikeTx = Tx("b1", accId, LocalDate.of(2027, 4, 18), -99900, counterparty = "Radhaus", purpose = "Fahrrad")
    val fa = Forecaster.compute(april, Cycles.calendar(april), acc3, all + bikeTx, merged, emptyMap(), cat::of, plans = listOf(bike))
    eq(fa.excluded, -99900L, "bike purchase kept out of the Spielraum")
    eq(fa.savings, 0L, "nothing left to save once bought")
    eq(bike.savedBy(LocalDate.of(2027, 4, 30)), 100000L, "fully saved at the date")
    val projP = Projection.compute(fp, merged, all, emptyMap())
    val projBase = Projection.compute(base, merged, all, emptyMap())
    eq(projP.points.last().balance, projBase.points.last().balance - 60000, "sofa in the 6-month forecast (bike due after its end)")

    // two insurances at one company, same day, different amounts: one recurring item each
    val ins = (4..10).flatMap { mo -> listOf(
        Tx("h$mo-a", "iban:X", LocalDate.of(2026, mo, 1), -3012, counterparty = "HUK-COBURG", purpose = "Hausrat 123", mandateRef = "HR-1"),
        Tx("h$mo-b", "iban:X", LocalDate.of(2026, mo, 1), -3350, counterparty = "HUK-COBURG", purpose = "Haftpflicht 456", mandateRef = "HP-2")) }
    val insFound = Recurring.detect(ins, { "insurance" }, dataEnd = { LocalDate.of(2026, 10, 15) })
    eq(insFound.map { it.amount }.sorted(), listOf(-3350L, -3012L), "split by mandate")
    check(insFound.all { r -> ins.count { Recurring.matches(it, r) } == 7 }) { "each mandate item has its 7 bookings" }
    // the same without mandate references: split by amount, tolerances do not overlap
    val insNoM = ins.map { it.copy(mandateRef = "") }
    val insFound2 = Recurring.detect(insNoM, { "insurance" }, dataEnd = { LocalDate.of(2026, 10, 15) })
    eq(insFound2.map { it.amount }.sorted(), listOf(-3350L, -3012L), "split by amount (close amounts)")
    check(insNoM.all { t -> insFound2.count { Recurring.matches(t, it) } == 1 }) { "every booking belongs to exactly one item" }
    // three contracts on one day
    val three = insNoM + (4..10).map { mo -> Tx("h$mo-c", "iban:X", LocalDate.of(2026, mo, 1), -9000, counterparty = "HUK-COBURG", purpose = "Kfz") }
    eq(Recurring.detect(three, { "insurance" }, dataEnd = { LocalDate.of(2026, 10, 15) }).size, 3, "three contracts")
    // a confirmed whole item is replaced by its mandate parts, which inherit the confirmation
    val wholeIns = RecItem("r:huk coburg:out", "huk coburg", -1, null, "HUK-COBURG", Period.MONTHLY, -6362, LocalDate.of(2026, 10, 1), "insurance", "iban:X", 7, true, RecStatus.CONFIRMED)
    val mergedIns = Recurring.merge(listOf(wholeIns), insFound, ins)
    check(mergedIns.size == 2 && mergedIns.all { it.status == RecStatus.CONFIRMED }) { "mandate parts inherit: $mergedIns" }

    // text rules ("all similar bookings")
    val sug = Patterns.suggest(ins[0], ins)
    println("pattern suggestion: $sug")
    check(Regex(sug).containsMatchIn(Text.fold("HUK-COBURG Hausrat 123")) && !Regex(sug).containsMatchIn(Text.fold("HUK-COBURG Haftpflicht 456"))) { "suggestion picks the kind: $sug" }
    val pc = Categorizer(emptyMap(), emptySet(), listOf(PatternRule("x", "hausrat", "housing", -1)))
    eq(pc.of(ins[0]) to pc.of(ins[1]), "housing" to "insurance", "pattern rule wins, others stay")
    eq(Patterns.error("(unclosed") != null, true, "invalid pattern")

    // buckets: every line of the overview lists exactly its bookings
    for (b in Bucket.values()) {
        val sum = all.filter { fc.buckets[it.id] == b }.sumOf { it.amount }
        val line = when (b) { Bucket.MONEY_IN -> fc.moneyIn; Bucket.FIXED_PAID -> fc.fixedPaid; Bucket.VARIABLE -> fc.variableSpent - fc.budgetSpent; Bucket.BUDGET -> fc.budgetSpent
            Bucket.TRANSFER -> fc.transfers; Bucket.PLANNED_PAID -> fc.plannedPaid; Bucket.EXCLUDED -> fc.excluded }
        eq(sum, line, "bucket $b")
    }
    // the cycle's liquidity: real balance up to yesterday, projection from today
    val cs = CycleLiquidity.series(fc, merged, all, emptyMap())
    eq(cs.first().date to cs.last().date, fc.start to fc.end, "cycle series covers the cycle")
    eq(cs.first { it.date == today.minusDays(1) }.balance, fc.balance - all.filter { it.date == today && it.account in fc.accounts.map { a -> a.id } }.sumOf { it.amount }, "real balance yesterday")

    // AI review: export without IBANs / references, answer read back (with fences and chatter around it)
    val otherTxs = listOf(
        Tx("o1", "iban:X", today, -1999, counterparty = "Bastelladen Meier", purpose = "EREF+ABC123456789 Einkauf DE89370400440532013000"),
        Tx("o2", "iban:X", today, -4500, counterparty = "Vereinsheim", purpose = "Mitglied 2026"),
        Tx("o3", "iban:X", today, -500, counterparty = "Bastelladen Meier", purpose = "Pinsel"))
    val ritems = Review.items(otherTxs) { "other" }
    eq(ritems.map { it.name }, listOf("Vereinsheim", "Bastelladen Meier"), "review items, largest first")
    val (rtext, rn) = Review.export(ritems, Categories.all)
    eq(rn, 2, "exported items")
    check(!rtext.contains("DE89370400440532013000") && !rtext.contains("ABC123456789") && rtext.contains(ritems[1].id)) { "export cleaned:\n$rtext" }
    val answer = "Here you go:\n```json\n{\"new_categories\":[{\"id\":\"crafts\",\"name\":\"Crafts\",\"icon\":\"✂\"}]," +
        "\"assignments\":[{\"id\":\"${ritems[1].id}\",\"category\":\"crafts\"},{\"id\":\"${ritems[0].id}\",\"category\":\"leisure\"}," +
        "{\"id\":\"zzz\",\"category\":\"leisure\"}]}\n```"
    val parsed = Review.parse(answer, ritems.associateBy { it.id }, Categories.all.map { it.id }.toSet())
    eq(parsed.newCategories.map { it.name }, listOf("Crafts"), "new category from answer")
    eq(parsed.assignments[ritems[0].key], "leisure", "assignment existing category")
    eq(parsed.assignments[ritems[1].key], parsed.newCategories[0].id, "assignment new category")
    eq(parsed.problems.size, 1, "unknown id reported")
    eq((Json.parse("{\"a\": [1, 2.5, \"x\\u00e4\", true, null]}") as Map<*, *>)["a"], listOf(1.0, 2.5, "xä", true, null), "json")

    // manual links: a booking added to a recurring payment by hand, and one taken out
    val vf = merged.first { it.name == "Telekom Deutschland GmbH" }
    val odd = Tx("odd", accId, LocalDate.of(2026, 10, 15), -4500, counterparty = "Vodafone West", purpose = "Nachzahlung")
    check(!Recurring.matches(odd, vf)) { "not matched automatically" }
    Recurring.links = mapOf("odd" to vf.id, all.first { it.counterparty == "Telekom Deutschland GmbH" }.id to Recurring.UNLINKED)
    check(Recurring.matches(odd, vf)) { "linked by hand" }
    check(!Recurring.matches(all.first { it.counterparty == "Telekom Deutschland GmbH" }, vf)) { "taken out by hand" }
    Recurring.links = emptyMap()

    // budget history: previous cycles and their spending
    val sc3 = Cycles.salary(today, salary, all)
    val prev = History.cycles(sc3, all, 1, 3)
    eq(prev.map { it.start }, listOf(LocalDate.of(2026, 6, 28), LocalDate.of(2026, 7, 28), LocalDate.of(2026, 8, 28)), "previous salary cycles")
    eq(prev.last().end, sc3.start.minusDays(1), "cycles are contiguous")
    eq(History.previous(Cycles.calendar(today), all, 1).start, LocalDate.of(2026, 9, 1), "previous calendar month")
    val sept = History.spent(Cycles.calendar(LocalDate.of(2026, 9, 10)), "groceries", all, merged, accounts.map { it.id }.toSet(), cat::of) { Treat.COUNT }
    eq(sept, -all.filter { it.date.monthValue == 9 && cat.of(it) == "groceries" }.sumOf { it.amount }, "groceries in September")
    // a category with only fixed costs: the rent is its fixed part (the budget bars showed 0 before)
    val housing = History.split(Cycles.calendar(LocalDate.of(2026, 9, 10)), "housing", all, merged, accounts.map { it.id }.toSet(), cat::of, { Treat.COUNT })
    eq(housing, History.Spent(78000, 0), "housing: rent is fixed")

    // search
    val rewe = all.first { Keys.display(it).startsWith("REWE") }
    check(Search.matches(rewe, "rewe") && Search.matches(rewe, "Groceries", Categories.name("groceries"))) { "search text" }
    val rentTx = all.first { it.counterparty.startsWith("Hausverwaltung") }
    check(Search.matches(rentTx, "780") && Search.matches(rentTx, "780,00") && Search.matches(rentTx, "-780") && Search.matches(rentTx, "780.0")) { "search amount" }
    check(!Search.matches(rentTx, "+780") && !Search.matches(rentTx, "78") && !Search.matches(rentTx, "780,5")) { "search amount strict" }
    check(Search.amountMatches(-4550, "45,5") && Search.amountMatches(160000, "1.600") && Search.amountMatches(160000, "1600")) { "search amount formats" }

    // links (e.g. from an AI assistant)
    val lr = Links.parse("""Here you go:
        spielraum://plan?name=Bike%20Rose&amount=-1000&date=2027-04-01&saveup=1&hint=rose&category=Leisure
        and spielraum://booking?date=18.10.2026&amount=-23,50&name=Bakery+Kamps&category=groceries.
        spielraum://plan?name=Deposit&amount=300&date=2026-11-02&category=Nonsense
        spielraum://plan?name=Broken&amount=abc&date=2026-11-02
        spielraum://delete?id=1""", today, accounts, idBase = 7)
    eq(lr.actions.size, 3, "links: 3 actions")
    val lp = (lr.actions[0] as Links.Action.Plan).plan
    eq(listOf(lp.name, lp.amount, lp.date, lp.saveUp, lp.hint, lp.category), listOf("Bike Rose", -100000L, LocalDate.of(2027, 4, 1), true, "rose", "leisure"), "plan link")
    val lb = (lr.actions[1] as Links.Action.Booking).tx
    eq(listOf(lb.counterparty, lb.amount, lb.date, lb.account, lb.categoryOverride), listOf("Bakery Kamps", -2350L, LocalDate.of(2026, 10, 18), Manual.CASH, "groceries"), "booking link")
    check(Manual.isManual(lb)) { "link booking is manual" }
    eq((lr.actions[2] as Links.Action.Plan).plan.let { it.amount to it.category }, 30000L to "other", "expected income, unknown category")
    eq(lr.warnings.size, 1, "unknown category warned")
    eq(lr.errors.size, 2, "broken amount and unknown kind")
    check(!Links.hasLinks("nothing here") && Links.hasLinks("x spielraum://plan?a=1")) { "hasLinks" }
    check(Links.FORMAT.contains("spielraum://plan?") && Links.FORMAT.contains("spielraum://booking?")) { "format text" }

    // demo data: deterministic, imports and computes
    val demoDay = LocalDate.of(2027, 2, 3)
    check(Demo.files(demoDay).map { it.second.toList() } == Demo.files(demoDay).map { it.second.toList() }) { "demo deterministic" }
    val demoTx = Demo.files(demoDay).flatMap { Importers.read(it.second, it.first).txs }
    val demoAcc = Demo.files(demoDay).flatMap { Importers.read(it.second, it.first).accounts }
    check(demoTx.none { it.date.isAfter(demoDay) } && demoTx.minOf { it.date } == LocalDate.of(2026, 8, 1)) { "demo dates relative to the day" }
    val ds = Demo.setup(demoDay, demoTx)
    eq(ds.plans.map { it.id }.toSet(), setOf("demo-bike", "demo-sofa", "demo-return", "demo-dinner"), "demo plans")
    val dcat = Categorizer(emptyMap(), setOf("DE44500105175407324931"))
    val drecs = Recurring.detect(demoTx, dcat::of, dataEnd = { demoDay }).map { r -> if (Demo.CONFIRM.any { r.name.startsWith(it) }) r.copy(status = RecStatus.CONFIRMED) else r }
    check(drecs.count { it.status == RecStatus.CONFIRMED } >= 4) { "demo confirms recurring: ${drecs.map { it.name }}" }
    val dfc = Forecaster.compute(demoDay, Cycles.calendar(demoDay), Manual.effectiveAccounts(demoAcc + Manual.cashAccount(), demoTx + ds.manual),
        demoTx + ds.manual, drecs, ds.budgets, dcat::of, plans = ds.plans)
    println("demo: free=${dfc.free} refundsOpen=${dfc.refundsOpen} plans=${dfc.plans.map { it.plan.id + ":" + it.status(demoDay) }}")
    eq(dfc.refundsOpen, 8990L + 3200L, "demo: Sixt 300 € and Ben's 40 € still to come back")
    // the learned recognition keeps every booking of the regular payments
    val dApplied = Recurring.applyProfiles(drecs, demoTx)
    for (name in listOf("Hausverwaltung", "ACME", "Disney", "Telekom")) {
        val r = dApplied.first { it.name.startsWith(name) }
        val raw = demoTx.count { Keys.group(it) == r.key.substringBefore(Recurring.MANDATE) && (it.amount < 0) == (r.sign < 0) }
        eq(demoTx.count { Recurring.matches(it, r) }, raw, "demo: all bookings of $name still recognised")
    }
    Recurring.profiles = emptyMap()

    // wealth: manual assets by availability
    val assets = listOf(Asset("a1", "Scalable cash", AssetKind.CASH, 120000, today.minusDays(3)),
        Asset("a2", "Scalable portfolio", AssetKind.SECURITIES, 840000, today.minusDays(40)),
        Asset("a3", "Quirion", AssetKind.SECURITIES, 510000, today.minusDays(10)))
    val pocketAcc = Account("revolut:savings:EUR", "Revolut Savings", balance = 30000, include = false)
    val ws = Wealth.summary(accounts + pocketAcc, assets, today)
    eq(ws.availableToday, fc.balance + 30000 + 120000, "available today")
    eq(ws.withinDays, 1350000L, "within days")
    eq(ws.stale.map { it.name }, listOf("Scalable portfolio"), "stale asset")
    val wh = Wealth.history(listOf(AssetValue("a1", LocalDate.of(2026, 9, 1), 100), AssetValue("a2", LocalDate.of(2026, 9, 5), 1000),
        AssetValue("a1", LocalDate.of(2026, 10, 1), 300)))
    eq(wh.map { it.second }, listOf(100L, 1100L, 1300L), "wealth history")

    // a payment the export should contain but does not: still counted until confirmed as skipped
    val noVf = all.filter { !(it.counterparty == "Telekom Deutschland GmbH" && it.date == LocalDate.of(2026, 10, 3)) }
    // (as detected on the data without that booking: last one in September)
    val vfItem = merged.first { it.name == "Telekom Deutschland GmbH" }.copy(lastDate = LocalDate.of(2026, 9, 3))
    val mergedNoVf = merged.map { if (it.id == vfItem.id) vfItem else it }
    val fnf = Forecaster.compute(today, Cycles.calendar(today), accounts, noVf, mergedNoVf, emptyMap(), cat::of)
    val vfDue = fnf.dues.single { it.item.id == vfItem.id }
    eq(vfDue.state, DueState.NOT_FOUND, "October Vodafone not found")
    eq(fnf.openOut, -4495L, "not found is still counted")
    val fsk = Forecaster.compute(today, Cycles.calendar(today), accounts, noVf, mergedNoVf, emptyMap(), cat::of, skipped = mapOf(vfItem.id to setOf(vfDue.date)))
    eq(fsk.dues.single { it.item.id == vfItem.id }.state to fsk.openOut, DueState.SKIPPED to 0L, "confirmed skipped: not counted")

    // a recurring payment made by hand from one booking
    val gym = Tx("gym1", accId, LocalDate.of(2026, 10, 2), -2990, counterparty = "FitX", purpose = "Mitgliedschaft")
    val manualRec = Recurring.fromBooking(gym, Period.MONTHLY, 2990, "leisure")
    val withGym = all + gym
    val fm = Forecaster.compute(today, Cycles.calendar(LocalDate.of(2026, 11, 5)),
        accounts, withGym, merged + manualRec, emptyMap(), cat::of)
    check(fm.dues.any { it.item.id == manualRec.id && it.date == LocalDate.of(2026, 11, 2) }) { "manual item due a month later" }
    val mergedManual = Recurring.merge(merged + manualRec, Recurring.detect(withGym, cat::of, dataEnd = { today }), withGym)
    check(mergedManual.any { it.id == manualRec.id && it.status == RecStatus.CONFIRMED }) { "manual item kept" }
    // three more months: the detection finds the series, the manual item becomes that one (settings kept)
    val gyms = (7..9).map { gym.copy(id = "gym$it", date = LocalDate.of(2026, it, 2)) } + gym
    val withGyms = all + gyms
    val endSet = manualRec.copy(endDate = LocalDate.of(2027, 6, 30))
    val m2 = Recurring.merge(merged + endSet, Recurring.detect(withGyms, cat::of, dataEnd = { today }), withGyms)
    val gymItems = m2.filter { it.name == "FitX" }
    check(gymItems.size == 1 && !gymItems[0].id.startsWith("m:") && gymItems[0].endDate == LocalDate.of(2027, 6, 30) &&
        gymItems[0].status == RecStatus.CONFIRMED) { "manual item replaced by the detected one: $gymItems" }
    // without any booking yet: matched later by a name in the booking
    val rent = Recurring.withoutBooking("New flat", "Wohnbau Nord", -110000, Period.MONTHLY, LocalDate.of(2026, 11, 1), "housing", accId)
    check(Recurring.matches(Tx("w1", accId, LocalDate.of(2026, 11, 1), -110000, counterparty = "WOHNBAU NORD eG", purpose = "Miete"), rent)) { "hint matches" }
    eq(rent.nextDate, LocalDate.of(2026, 11, 1), "first date")

    // manual bookings: in the balance after the imported one; an import with the same booking is found
    val manualTx = Manual.booking(accId, LocalDate.of(2026, 10, 17), -1250, "Bäckerei Schmidt", "Kuchen", "dining")
    val eff = Manual.effectiveAccounts(accounts, all + manualTx)
    eq(eff.first { it.id == accId }.balance, accounts.first { it.id == accId }.balance!! - 1250, "manual booking in the balance")
    val imported = Tx("imp1", accId, LocalDate.of(2026, 10, 18), -1250, counterparty = "BAECKEREI SCHMIDT", purpose = "Kartenzahlung")
    eq(Manual.duplicates(listOf(manualTx), listOf(imported))[manualTx.id]?.id, "imp1", "manual booking found in an import")
    // a manual booking dated in the future is not in today's balance; it becomes an expected entry on its account
    val xmas = Manual.booking(accId, LocalDate.of(2026, 12, 25), 20000, "Oma", "Weihnachten", null)
    eq(Manual.effectiveAccounts(accounts, all + xmas, today).first { it.id == accId }.balance, accounts.first { it.id == accId }.balance, "future booking not in today's balance")
    val xp = Manual.toPlan(xmas, today, "other")
    eq(listOf(xp.amount, xp.date, xp.account), listOf(20000L, LocalDate.of(2026, 12, 25), accId), "future booking → expected entry")
    check(Plans.fits(xp, Tx("xm", accId, LocalDate.of(2026, 12, 24), 20000, counterparty = "Oma")) &&
        !Plans.fits(xp, Tx("xr", "revolut:current:EUR", LocalDate.of(2026, 12, 24), 20000, counterparty = "Oma"))) { "plan matches only on its account" }
    eq(Manual.duplicates(listOf(manualTx), listOf(imported.copy(amount = -2500))).size, 0, "different amount: no duplicate")
    eq(Sources.all(accounts, all + manualTx.copy(date = LocalDate.of(2026, 12, 1))).single { it.id == "blz:50010517" }.asOf, LocalDate.of(2026, 10, 12), "manual booking does not make the bank fresh")


    // --- money put aside (reserve): a gift stays in the balance but does not raise the Spielraum
    run {
        val gift = Tx("gift1", accId, LocalDate.of(2026, 10, 10), 100000, counterparty = "Oma", purpose = "Schenkung", bookingText = "Gutschrift")
        val accG = accounts.map { if (it.id == accId) it.copy(balance = it.balance!! + 100000) else it }
        val txG = all + gift
        fun fcG(aside: Map<String, Long> = emptyMap(), release: Long = 0, plans: List<Planned> = emptyList(), repay: Long = 0, a: List<Account> = accG, t: List<Tx> = txG) =
            Forecaster.compute(today, Cycles.calendar(today), a, t, merged, emptyMap(), cat::of, plans = plans, aside = aside, release = release, repay = repay)
        val none = Forecaster.compute(today, Cycles.calendar(today), accounts, all, merged, emptyMap(), cat::of)
        eq(fcG().free, none.free + 100000, "a gift raises the Spielraum")
        val ag = fcG(mapOf("gift1" to 100000L))
        eq(ag.free, none.free, "put aside: the Spielraum unchanged"); eq(ag.setAside, 100000L, "set aside sum")
        eq(ag.startBalance + ag.moneyIn + ag.fixedPaid + ag.variableSpent + ag.transfers + ag.excluded + ag.plannedPaid, ag.balance, "waterfall with a reserve")
        eq(fcG(mapOf("gift1" to 60000L)).free, none.free + 40000, "a part put aside")
        eq(fcG(mapOf("gift1" to 100000L), release = 25000).free, none.free + 25000, "released into the cycle")
        eq(fcG(mapOf("gift1" to 999999L)).setAside, 100000L, "never more than the booking")
        val gp = Planned("p1", "Gift Oma", 1000000, LocalDate.of(2026, 10, 25), LocalDate.of(2026, 10, 1), setAside = true)
        val fa = Forecaster.compute(today, Cycles.calendar(today), accounts, all, merged, emptyMap(), cat::of, plans = listOf(gp))
        val fb = Forecaster.compute(today, Cycles.calendar(today), accounts, all, merged, emptyMap(), cat::of, plans = listOf(gp.copy(setAside = false)))
        eq(fb.free, none.free + 1000000, "expected income raises the Spielraum"); eq(fa.free, none.free, "expected gift put aside on arrival: no")
        eq(fa.endBalance, none.endBalance + 1000000, "but the money will be there")
        val r = Reserve("x1", "Gift \"Oma\"", 100000, LocalDate.of(2026, 10, 10), "gift1", "", "for the roof", listOf(LocalDate.of(2026, 11, 3) to 20000L))
        val rs = Reserves.parse(mapOf(Reserves.key("x1") to Reserves.value(r), "reserve:bad" to "{not json", "other" to "x"))
        eq(rs, listOf(r), "reserve round trip"); eq(r.left, 80000L, "left"); eq(Reserves.total(rs), 80000L, "total")
        eq(Reserves.asideByTx(rs), mapOf("gift1" to 100000L), "aside by booking")
        eq(Reserves.releasedIn(rs, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)), 20000L, "released in november")
        // deficit: cycle results and paying back over three cycles
        val nets = Deficit.cycleNets(Cycles.calendar(today), all, 1, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 10, 15), compute = { d, c ->
            Forecaster.compute(d, c, accounts, all, merged, emptyMap(), cat::of) })
        check(nets.size >= 3 && nets.last().running) { "cycle results: ${nets.size}" }
        for (n in nets.filter { !it.running }) { val f = Forecaster.compute(n.cycle.end, n.cycle, accounts, all, merged, emptyMap(), cat::of)
            eq(n.net, f.moneyIn + f.fixedPaid + f.variableSpent + f.plannedPaid, "net of ${n.cycle.start}") }
        eq(Deficit.cumulative(nets), nets.filter { !it.running }.sumOf { it.net }, "cumulative")
        val dp = DeficitPlan("d1", "Deficit 2026", 100000, LocalDate.of(2026, 11, 1), 3)
        eq(Deficit.parse(mapOf("deficit:d1" to Deficit.value(dp))), listOf(dp), "deficit plan round trip")
        fun st(vararg d: LocalDate) = d.toList()
        val o = LocalDate.of(2026, 10, 1); val n = LocalDate.of(2026, 11, 1); val dd = LocalDate.of(2026, 12, 1); val j = LocalDate.of(2027, 1, 1); val f = LocalDate.of(2027, 2, 1)
        eq(listOf(Deficit.repaymentNow(listOf(dp), st(o)), Deficit.repaymentNow(listOf(dp), st(n, o)), Deficit.repaymentNow(listOf(dp), st(dd, n, o)),
            Deficit.repaymentNow(listOf(dp), st(j, dd, n)), Deficit.repaymentNow(listOf(dp), st(f, j, dd, n))), listOf(0L, -33333L, -33333L, -33334L, 0L), "repayment shares")
        eq(Deficit.repaidSoFar(dp, st(dd, n)), 66666L, "repaid so far")
        eq(fcG(repay = -33333, a = accounts, t = all).free, none.free - 33333, "repayment lowers the Spielraum")
        eq(Deficit.savingIdeas(mapOf("groceries" to 40000L, "housing" to 78000L, "cash" to 1000L), emptyMap(), setOf("housing")).map { it.category to it.saves }, listOf("groceries" to 4000L), "saving ideas")
    }

    // German category names in links (Categories.tr set by the app), "bar" = cash, German AI prompt
    run {
        val oldTr = Categories.tr
        Categories.tr = { mapOf("Eating out" to "Auswärts essen", "Groceries & drugstore" to "Lebensmittel & Drogerie")[it] ?: it }
        try {
            val g = Links.parse("spielraum://booking?date=2026-10-18&amount=-23.50&name=Bäckerei&category=Auswärts%20essen&account=bar " +
                "spielraum://plan?name=X&amount=-5&date=2027-01-02&category=Lebensmittel", LocalDate.of(2026, 10, 1))
            eq(g.errors + g.warnings, emptyList<String>(), "German link: no errors")
            eq((g.actions[0] as Links.Action.Booking).tx.categoryOverride, "dining", "German category name")
            eq((g.actions[1] as Links.Action.Plan).plan.category, "groceries", "German category prefix")
            val (prompt, _) = Review.export(emptyList(), Categories.all, true)
            check(prompt.startsWith("Bitte ordne") && prompt.contains("groceries: Lebensmittel & Drogerie")) { "German AI prompt" }
        } finally { Categories.tr = oldTr }
    }

    // German field names are accepted too (documented format stays English)
    run {
        val g = Links.parse("spielraum://buchung?datum=2026-10-18&betrag=-5&name=Kiosk&konto=bar spielraum://geplant?name=Sofa&betrag=-900&datum=2027-03-01&ansparen=ja", LocalDate.of(2026, 10, 1))
        eq(g.errors, emptyList<String>(), "German link fields: no errors")
        check(g.actions[0] is Links.Action.Booking && (g.actions[1] as Links.Action.Plan).plan.saveUp) { "German link kinds and ansparen=ja" }
        val item = Review.Item("a1", "k1", "Kiosk", emptyList())
        val ans = Review.parse("""{"neue_kategorien":[{"id":"x","name":"Hobby","symbol":"🎨"}],"zuordnungen":[{"id":"a1","kategorie":"x"}]}""", mapOf("a1" to item), setOf("groceries"))
        eq(ans.problems, emptyList<String>(), "German JSON keys: no problems")
        eq(ans.newCategories.firstOrNull()?.icon, "🎨", "symbol as icon")
        eq(ans.assignments["k1"], ans.newCategories.firstOrNull()?.id, "zuordnungen")
    }

    if (failures > 0) { println("$failures FAILED"); System.exit(1) }
    syncTests()
    remindTests()
    potTests()
    dataFormatTests()
    lockTests()
    wealthTimelineTests()
    println("all core tests OK")
}

val TR_CSV = """"datetime","date","account_type","category","type","asset_class","name","symbol","shares","price","amount","fee","tax","currency","original_amount","original_currency","fx_rate","description","transaction_id","counterparty_name","counterparty_iban","payment_reference","mcc_code"
"2026-01-01T12:00:00.000Z","2026-01-01","DEFAULT","TRADING","BUY","CRYPTO","Bitcoin","BTC","0.0001000000","50000.0000000000","-5.00","-1.00","","EUR","","","","Buy trade XF000BTC0000 Bitcoin, quantity: 0.0001","00000000-0000-0000-0000-000000000001","","","",""
"2026-01-02T08:00:00.000Z","2026-01-02","DEFAULT","CASH","CUSTOMER_INBOUND","","","","","","500.00","","","EUR","","","","Incoming transfer from Max Mustermann","00000000-0000-0000-0000-000000000002","Max Mustermann","DE44500105175407324931","Sparen",""
"2026-01-03T18:30:00.000Z","2026-01-03","DEFAULT","CASH","CARD_TRANSACTION","","REWE Markt","","","","-23.45","","","EUR","","","","REWE Markt GmbH","00000000-0000-0000-0000-000000000003","REWE Markt","","","5411"
"2026-01-04T10:00:00.000Z","2026-01-04","DEFAULT","CASH","CARD_TRANSACTION_INTERNATIONAL","","Shop NYC","","","","-9.20","","","EUR","-10.00","USD","0.92","Shop NYC","00000000-0000-0000-0000-000000000004","Shop NYC","","","5999"
"2026-01-05T00:00:00.000Z","2026-01-05","DEFAULT","CASH","DIVIDEND","STOCK","Apple","US0378331005","","","2.87","","-0.76","EUR","3.12","USD","0.919872","Dividend","00000000-0000-0000-0000-000000000005","","","",""
"2026-01-31T23:00:00.000Z","2026-02-01","DEFAULT","CASH","INTEREST_PAYMENT","","","","","","4.12","","-1.09","EUR","","","","Interest payment Booking","00000000-0000-0000-0000-000000000006","","","",""
"2026-02-02T09:00:00.000Z","2026-02-02","DEFAULT","CORPORATE_ACTION","SPLIT","STOCK","Apple","US0378331005","4.0000000000","","","","","EUR","","","","Split","00000000-0000-0000-0000-000000000007","","","",""
"2026-02-03T09:00:00.000Z","2026-02-03","DEFAULT","CASH","TAX_OPTIMIZATION","","","","","","0.00","","0.42","EUR","","","","Steueroptimierung","00000000-0000-0000-0000-000000000008","","","",""
"2026-02-04T09:00:00.000Z","2026-02-04","DEFAULT","CASH","CARD_TRANSACTION","","Shop","","","","-1.00","","","USD","","","","Other currency","00000000-0000-0000-0000-000000000009","","","",""
"""

val TR_IDS = listOf("1923142d270961b3e4ee64a9 -600 2045443200", "dc116dfa036680ed57c9b228 50000 2045528800", "3acebc428594293997a30764 -2345 2045666600", "86fdb281a8b577f14ef7df3f -920 2045736000", "77b4c24ab3d1079582a22c45 211 2045800000", "0da93834a0a1fb8d383b49a3 303 2048582800", "cdf5e05cf69d046ab80033d6 42 2048732400")

// ---------------------------------------------------------------- sync (same cases as pwa/test/sync.test.ts)

/** in-memory WebDAV: ETags count up, honours If-Match / If-None-Match; [tags] false = a server without ETags */
class FakeDav(val tags: Boolean = true) : SyncHttp {
    val files = HashMap<String, Pair<ByteArray, String>>()
    val log = ArrayList<String>()
    private var n = 0
    override fun call(method: String, url: String, headers: Map<String, String>, body: ByteArray?): HttpResult {
        log.add(method + (if (headers.containsKey("If-Match")) " if-match" else "") + (if (headers.containsKey("If-None-Match")) " if-none-match" else ""))
        if (headers["Authorization"] != "Basic " + java.util.Base64.getEncoder().encodeToString("u:p".toByteArray())) return HttpResult(401, null, ByteArray(0))
        val f = files[url]
        fun res(st: Int, x: Pair<ByteArray, String>?) = HttpResult(st, if (tags) x?.second else null, x?.first ?: ByteArray(0))
        if (method == "GET" || method == "HEAD") {
            if (f == null) return res(404, null)
            if (tags && headers["If-None-Match"] == f.second) return res(304, f)
            return res(200, f)
        }
        if (tags && headers["If-Match"] != null && (f == null || f.second != headers["If-Match"])) return res(412, null)
        if (headers["If-None-Match"] == "*" && f != null) return res(412, null)
        val nf = body!! to "\"${++n}\""
        files[url] = nf
        return res(if (f == null) 201 else 204, nf)
    }
}

/** a device whose data is a list of booking ids; the "backup" is the ids as text */
class FakeDevice(var ids: MutableList<String>) : SyncLocal {
    private fun h(list: List<String>) = Sync.dataHash(emptyList(), list.map { Tx(it, "a", LocalDate.of(2026, 12, 1), -100) }, emptyMap(), emptyMap(), emptyList(), emptyList(), emptyList(), emptyList(), mapOf("backup_pw" to "secret1"))
    private fun parse(b: ByteArray) = String(b).let { if (it.isEmpty()) mutableListOf() else it.split(",").toMutableList() }
    override fun hash() = h(ids)
    override fun hashOf(bytes: ByteArray) = h(parse(bytes))
    override fun empty() = ids.isEmpty()
    override fun export() = ids.joinToString(",").toByteArray() to h(ids)
    override fun replace(bytes: ByteArray): String { ids = parse(bytes); return h(ids) }
}

fun syncTests() {
    val cfg = SyncConfig(on = true, url = "https://dav.example/spielraum/", user = "u", pass = "p")
    val url = "https://dav.example/spielraum/spielraum.zip"
    val now = "2026-12-19T10:00:00Z"
    fun t(o: SyncOutcome) = o::class.simpleName
    // upload first, then only on changes; a second device takes the data; changes travel both ways
    run {
        val srv = FakeDav(); val a = FakeDevice(mutableListOf("t1")); val b = FakeDevice(mutableListOf())
        var (o, ca) = Sync.once(cfg, a, srv, now); eq(t(o), "Uploaded", "sync first upload")
        Sync.once(ca, a, srv, now).let { eq(t(it.first), "Unchanged", "sync unchanged"); ca = it.second }
        var (o2, cb) = Sync.once(cfg, b, srv, now); eq(t(o2), "Downloaded", "sync second device downloads"); eq(b.ids, listOf("t1"), "sync b data")
        b.ids.add("t2"); Sync.once(cb, b, srv, now).let { eq(t(it.first), "Uploaded", "sync b uploads"); cb = it.second }
        Sync.once(ca, a, srv, now).let { eq(t(it.first), "Downloaded", "sync a downloads"); ca = it.second }
        eq(a.ids, listOf("t1", "t2"), "sync a data")
        eq(srv.log.filter { it.startsWith("PUT") }, listOf("PUT if-none-match", "PUT if-match"), "sync conditional PUTs")
    }
    // conflicts, same change is no conflict, deleted data asks, first sync with own data asks
    run {
        val srv = FakeDav(); val a = FakeDevice(mutableListOf("t1")); val b = FakeDevice(mutableListOf())
        var ca = Sync.once(cfg, a, srv, now).second; var cb = Sync.once(cfg, b, srv, now).second
        a.ids.add("from-a"); b.ids.add("from-b")
        cb = Sync.once(cb, b, srv, now).second
        val (o, same) = Sync.once(ca, a, srv, now)
        check(o is SyncOutcome.Conflict && same == ca) { "sync conflict" }
        ca = Sync.keepRemote(ca, a, (o as SyncOutcome.Conflict).remote, o.etag, now)
        eq(a.ids, listOf("t1", "from-b"), "sync keep remote")
        eq(t(Sync.once(ca, a, srv, now).first), "Unchanged", "sync after keep remote")
        a.ids.add("same"); b.ids.add("same")
        ca = Sync.once(ca, a, srv, now).second
        eq(t(Sync.once(cb, b, srv, now).first), "Unchanged", "sync same change is no conflict")
        a.ids.clear()
        check(Sync.once(ca, a, srv, now).first is SyncOutcome.Conflict) { "sync deleted data asks" }
        val c = FakeDevice(mutableListOf("x"))
        val (oc, cc) = Sync.once(cfg, c, srv, now)
        check(oc is SyncOutcome.Conflict) { "sync first sync with own data asks" }
        Sync.keepLocal(cc, c, srv, (oc as SyncOutcome.Conflict).etag, now)
        eq(String(srv.files[url]!!.first), "x", "sync keep local")
    }
    // without ETags
    run {
        val srv = FakeDav(tags = false); val a = FakeDevice(mutableListOf("t1")); val b = FakeDevice(mutableListOf())
        var ca = Sync.once(cfg, a, srv, now).second
        var cb = Sync.once(cfg, b, srv, now).second
        eq(t(Sync.once(cb, b, srv, now).first), "Unchanged", "sync no etag unchanged")
        a.ids.add("t2"); Sync.once(ca, a, srv, now).let { eq(t(it.first), "Uploaded", "sync no etag upload"); ca = it.second }
        Sync.once(cb, b, srv, now).let { eq(t(it.first), "Downloaded", "sync no etag download"); cb = it.second }
        eq(b.ids, listOf("t1", "t2"), "sync no etag data")
    }
    // errors
    check(try { Sync.once(cfg.copy(pass = "x"), FakeDevice(mutableListOf("t")), FakeDav(), now); false } catch (e: SyncError) { e.message!!.contains("access denied") }) { "sync wrong login" }
    check(try { Sync.once(cfg, FakeDevice(mutableListOf("t")), SyncHttp { _, _, _, _ -> throw java.io.IOException("offline") }, now); false } catch (e: SyncError) { e.message!!.contains("not reachable") }) { "sync offline" }
    // hash: row order and device-only settings don't matter, recomputed recurring values neither
    val tx1 = Tx("a", "x", LocalDate.of(2026, 1, 1), 1); val tx2 = Tx("b", "x", LocalDate.of(2026, 1, 2), 2)
    val r = RecItem("r1", "k", -1, null, "Netflix", Period.MONTHLY, -1299, LocalDate.of(2026, 12, 1), "subscriptions", "x", 5, true, RecStatus.CONFIRMED)
    fun hh(txs: List<Tx>, rec: RecItem, st: Map<String, String>) = Sync.dataHash(emptyList(), txs, emptyMap(), emptyMap(), listOf(rec), emptyList(), emptyList(), emptyList(), st)
    eq(hh(listOf(tx1, tx2), r, mapOf("cycle_mode" to "SALARY", "last_backup" to "2026-12-01")), hh(listOf(tx2, tx1), r.copy(amount = -1399, count = 6, lastDate = LocalDate.of(2027, 1, 1)), mapOf("cycle_mode" to "SALARY")), "sync hash stable")
    check(hh(listOf(tx1), r, emptyMap()) != hh(listOf(tx1), r.copy(status = RecStatus.REJECTED), emptyMap())) { "sync hash sees decisions" }
    eq(Sync.fileUrl(cfg.copy(file = "mein file.zip")), "https://dav.example/spielraum/mein%20file.zip", "sync file url")
    println("sync: OK")
}

fun remindTests() {
    val s = mapOf(Reminders.assetKey("scalable") to "7", Reminders.sourceKey("revolut") to "0", Reminders.BACKUP_KEY to "x")
    eq(Reminders.days(s, Reminders.assetKey("scalable"), Reminders.ASSET), 7, "remind own days")
    eq(Reminders.days(s, Reminders.assetKey("other"), Reminders.ASSET), 30, "remind default")
    eq(Reminders.days(s, Reminders.sourceKey("revolut"), Reminders.SOURCE), null, "remind off")
    eq(Reminders.days(s, Reminders.BACKUP_KEY, Reminders.BACKUP), 7, "remind bad value = default")
    check(!Reminders.isDue(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 17), 7) && Reminders.isDue(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 18), 7)) { "remind due" }
    check(Reminders.isDue(null, LocalDate.of(2026, 12, 18), 7) && !Reminders.isDue(LocalDate.of(2020, 1, 1), LocalDate.of(2026, 12, 18), null)) { "remind never/off" }
}

// ---------------------------------------------------------------- pots (same cases as pwa/test/pots.test.ts and invariants.test.ts)
fun potTests() {
    fun pot(goal: Long? = 200000, date: LocalDate? = LocalDate.of(2027, 7, 10), monthly: Long? = null, dep: Map<LocalDate, Long> = emptyMap(),
            adds: List<PotAdd> = emptyList(), outs: List<PotOut> = emptyList(), advance: Long? = null, from: String? = null, cap: Long? = null, initial: Long = 0) =
        Pot("p1", "Urlaub", "c_urlaub", goal, date, monthly, LocalDate.of(2026, 12, 1), null, initial, dep, adds, outs, advance, from, cap)
    fun months(from: LocalDate, n: Int) = (0 until n).map { val s = from.plusMonths(it.toLong()); s to s.plusMonths(1).minusDays(1) }
    val cs = months(LocalDate.of(2026, 12, 1), 10)
    fun spend(m: Map<LocalDate, Long>): (LocalDate, LocalDate) -> Long = { s, _ -> m[s] ?: 0 }
    // stored as the web app stores it, and read back
    val p0 = pot(dep = mapOf(LocalDate.of(2026, 12, 1) to 15000L), adds = listOf(PotAdd(LocalDate.of(2026, 12, 5), 5000, "t1")), outs = listOf(PotOut(LocalDate.of(2026, 12, 6), 1000)))
    eq(Pots.parse(mapOf(Pots.key("p1") to Pots.value(p0), "pot:broken" to "{")), listOf(p0), "pot round trip")
    val web = """{"name":"Urlaub","cat":"c_u","goal":200000,"date":"2027-07-10","monthly":null,"created":"2026-12-01","closed":null,"initial":0,"dep":{"2026-12-01":5000},"adds":[],"outs":[],"advance":0,"from":"groceries","cap":8000}"""
    val pw = Pots.parse(mapOf("pot:x" to web)).single()
    check(pw.from == "groceries" && pw.cap == 8000L && pw.dep[LocalDate.of(2026, 12, 1)] == 5000L) { "pot from the web app" }
    eq(Pots.cyclesUntil(LocalDate.of(2026, 12, 1), LocalDate.of(2027, 7, 10)), 7, "cycles until")
    eq(Pots.autoDeposit(pot(), 0, LocalDate.of(2026, 12, 1)), 25000L, "deposit")
    eq(Pots.autoDeposit(pot(), 40000, LocalDate.of(2026, 12, 1)), 20000L, "deposit with 400 € in")
    eq(Pots.autoDeposit(pot(goal = 30000, date = null, monthly = 10000), 25000, LocalDate.of(2026, 12, 1)), 5000L, "no date: stops at the goal")
    // holiday 2,300 €: 300 € in July's Spielraum, nothing after
    val r1 = Pots.timeline(pot(), cs, spend(mapOf(LocalDate.of(2027, 7, 1) to 230000L)))
    val july = r1.first { it.start == LocalDate.of(2027, 7, 1) }
    check(july.overflow == 30000L && july.balance == 0L) { "holiday overflow $july" }
    eq(r1.filter { it.start.isAfter(LocalDate.of(2027, 7, 1)) }.map { it.deposit }, listOf(0L, 0L), "no deposits after")
    // flight early: advanced, deposits unchanged
    val plain = Pots.timeline(pot(), cs) { _, _ -> 0 }
    val r2 = Pots.timeline(pot(), cs, spend(mapOf(LocalDate.of(2027, 3, 1) to 64000L)))
    eq(r2.map { it.deposit }, plain.map { it.deposit }, "deposits unchanged by an early payment")
    eq(r2.first { it.start == LocalDate.of(2027, 7, 1) }.balance, 200000L - 64000, "in the pot at the goal")
    eq(Pots.timeline(pot(), cs, spend(mapOf(LocalDate.of(2027, 3, 1) to 250000L))).first { it.start == LocalDate.of(2027, 3, 1) }.overflow, 50000L, "beyond the goal")
    // exact goal, cents
    eq(Pots.timeline(pot(goal = 10050, date = LocalDate.of(2027, 2, 15)), months(LocalDate.of(2026, 12, 1), 3)) { _, _ -> 0 }.map { it.deposit }, listOf(3400L, 3400L, 3250L), "exact last deposit")
    // balancing pot: relief now, paid back, zero over its life after a correction
    val bal = pot(goal = 3000, date = LocalDate.of(2027, 1, 31), advance = 3000, from = "groceries", cap = 12000, dep = mapOf(LocalDate.of(2026, 12, 1) to 0L, LocalDate.of(2027, 1, 1) to 4000L))
    val br = Pots.timeline(bal, months(LocalDate.of(2026, 12, 1), 2)) { _, _ -> 0 }
    check(Pots.balancingDone(bal, br)) { "balancing done" }
    val relief = Pots.effect(listOf(bal), mapOf(bal.id to br), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)).release
    eq(relief - 4000 + br.last().balance, 0L, "balancing pot zero over its life")
    // a deficit pot: no relief
    val def = bal.copy(from = "")
    eq(Pots.effect(listOf(def), mapOf(def.id to br), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)).release, 0L, "deficit pot: no relief")
    // effect: deposit + put in from the Spielraum out, booking part aside, taken out back in
    val p2 = pot(adds = listOf(PotAdd(LocalDate.of(2026, 12, 3), 20000, "gift"), PotAdd(LocalDate.of(2026, 12, 4), 1000, "")), outs = listOf(PotOut(LocalDate.of(2026, 12, 20), 3000)))
    val rows2 = mapOf(p2.id to Pots.timeline(p2, cs.take(1)) { _, _ -> 0 })
    val e = Pots.effect(listOf(p2), rows2, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31))
    check(e.deposits == rows2[p2.id]!![0].deposit + 1000 && e.aside == mapOf("gift" to 20000L) && e.release == 3000L) { "pot effect $e" }
    // per pot (the line "From pots" on the overview): the same sums as the effect
    eq(Pots.releaseIn(bal, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)), relief, "release per pot: balancing")
    eq(Pots.releaseIn(bal, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31)), 0L, "release per pot: next cycle")
    eq(Pots.releaseIn(p2, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)), 3000L, "release per pot: taken out")
    eq(Pots.monthsToGoal(200000, 0, 15000), 14, "months to goal")
    eq(Pots.perCycleFor(200000, LocalDate.of(2026, 12, 1), LocalDate.of(2027, 8, 10)), 22300L, "per cycle for a date")
    println("pots: OK")
}

fun dataFormatTests() {
    check(DataFormat.of(emptyMap()) == 1) { "no key: format 1" }
    check(!DataFormat.tooNew(mapOf(DataFormat.KEY to DataFormat.VERSION.toString()))) { "own format is fine" }
    check(DataFormat.tooNew(mapOf(DataFormat.KEY to (DataFormat.VERSION + 1).toString()))) { "newer format refused" }
    println("data format: OK")
}

fun lockTests() {
    check(Lock.validPin("1234") && Lock.validPin("123456789012")) { "4 to 12 digits" }
    check(listOf("123", "1234567890123", "12a4", "", " 1234").none { Lock.validPin(it) }) { "invalid PINs" }
    eq(listOf(0, 4, 5, 6, 7, 50).map { Lock.waitMs(it) }, listOf(0L, 0L, 30_000L, 60_000L, 120_000L, 900_000L), "wait after wrong PINs")
    eq(Lock.waitLeft(5, 1000, 11_000), 20_000L, "wait left")
    eq(Lock.waitLeft(5, 9_000_000_000_000, 1000), 30_000L, "wait left with a changed clock")
    eq(Lock.hash("1234", "salt", 1000), "fef292d231f6e6f5e787b22db128b0e50d2e75d0c3d7f2989e77f7202646717b", "PIN hash as in the web app")
    println("PIN lock: OK")
}

/** the same numbers as "wealth over time" in pwa/test/pots.test.ts */
fun wealthTimelineTests() {
    fun d(day: Int) = LocalDate.of(2026, 10, day)
    val accs = listOf(Account("a", "A", balance = 100000), Account("b", "B", balance = 50000, include = false))
    val txs = listOf(Tx("1", "a", d(1), 200000), Tx("2", "a", d(10), -50000), Tx("3", "b", d(12), 20000))
    val pts = Wealth.timeline(accs, txs, listOf(Asset("x", "ETF", AssetKind.SECURITIES, 300000, d(15))), listOf(AssetValue("x", d(5), 250000)), d(18)).toMap()
    eq(pts.keys.first(), d(1), "timeline starts with the data")
    eq(pts[d(18)], 450000L, "wealth today")
    eq(pts[d(1)], 430000L, "wealth on the first day")
    eq(pts[d(11)], 380000L, "wealth in between")
    println("wealth over time: OK")
}
