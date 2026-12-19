package app.spielraum.core

import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * Reads bank exports:
 *  - Volksbank / Raiffeisenbank CSV (online banking "Umsätze → Export → CSV", Atruvia format,
 *    and the older format with an S/H column) and similar German bank CSVs (Buchungstag + Betrag),
 *  - Revolut CSV (app: Account → Statement → Excel),
 *  - Trade Republic transaction export CSV (app: profile → Kontoauszüge → Transaktionsexport),
 *  - ISO 20022 CAMT.052/.053/.054 XML (the standard format of European banks), also as ZIP.
 */
object Importers {
    fun read(bytes: ByteArray, name: String): ImportResult {
        if (bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) return readZip(bytes)
        if (bytes.size >= 4 && String(bytes, 0, 4, Charsets.ISO_8859_1) == "%PDF")
            throw ImportError("$name is a PDF. PDF statements cannot be read; please export CSV (or CAMT) instead.")
        val text = Text.decode(bytes)
        val head = text.trimStart().take(2000)
        if (head.startsWith("<")) return Camt.read(text)
        if (head.startsWith(":20:") || head.contains("\n:60F:"))
            throw ImportError("$name looks like MT940. Please export CSV or CAMT instead.")
        for (d in charArrayOf(';', ',', '\t')) {
            val rows = Text.parseCsv(text, d)
            TradeRepublic.read(rows)?.let { return it }
            Revolut.read(rows)?.let { return it }
            GermanCsv.read(rows)?.let { return it }
        }
        throw ImportError("$name: unknown format. Supported: Volksbank CSV, Revolut CSV, Trade Republic CSV, CAMT XML.")
    }

    private fun readZip(bytes: ByteArray): ImportResult {
        val parts = ArrayList<ImportResult>()
        val errors = ArrayList<String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (e.name.startsWith("xl/")) throw ImportError("This is an Excel .xlsx file. Please export CSV instead.")
                if (e.isDirectory || e.name.startsWith("__MACOSX") || e.name.substringAfterLast('/').startsWith(".")) continue
                val data = zip.readBytes()
                try { parts.add(read(data, e.name)) } catch (x: ImportError) { errors.add(x.message ?: e.name) }
            }
        }
        if (parts.isEmpty()) throw ImportError(errors.firstOrNull() ?: "The ZIP file contains no bank export.")
        return merge(parts)
    }

    fun merge(parts: List<ImportResult>): ImportResult {
        val accounts = LinkedHashMap<String, Account>()
        for (a in parts.flatMap { it.accounts }) {
            val old = accounts[a.id]
            accounts[a.id] = if (old == null) a else newer(old, a)
        }
        return ImportResult(
            parts.map { it.format }.distinct().joinToString(", "), accounts.values.toList(),
            parts.flatMap { it.txs }.distinctBy { it.id }, parts.sumOf { it.skipped })
    }

    /** the account record with the more recent balance */
    fun newer(a: Account, b: Account): Account {
        val da = a.balanceDate; val db = b.balanceDate
        val bWins = a.balance == null || (b.balance != null && db != null && (da == null || !db.isBefore(da)))
        return if (bWins) a.copy(balance = b.balance, balanceDate = b.balanceDate, manualBalance = b.manualBalance,
            name = a.name.ifBlank { b.name }, iban = a.iban.ifBlank { b.iban }, bank = a.bank.ifBlank { b.bank }) else a.copy(bank = a.bank.ifBlank { b.bank })
    }

    /**
     * Stable transaction ids: the same booking gets the same id in overlapping exports, so importing
     * a file twice (or overlapping date ranges) adds nothing twice. [n] numbers identical bookings
     * inside one export (two equal coffees on one day).
     */
    class Ids {
        private val seen = HashMap<String, Int>()
        fun next(account: String, date: LocalDate, amount: Long, vararg parts: String): String {
            val base = "$account|$date|$amount|" + parts.joinToString("|") { Text.squash(it) }
            val n = seen.getOrDefault(base, 0)
            seen[base] = n + 1
            return Text.sha1("$base|$n")
        }
    }

    /** latest balance per account from rows with a balance (by date, then [Tx.sortKey]) */
    fun balances(accounts: Map<String, Account>, txs: List<Tx>): List<Account> = accounts.values.map { a ->
        val last = txs.filter { it.account == a.id && it.balanceAfter != null }
            .maxWithOrNull(compareBy<Tx>({ it.date }, { it.sortKey }))
        if (last == null || a.balance != null) a else a.copy(balance = last.balanceAfter, balanceDate = last.date)
    }

    /** column index by header aliases (folded, letters only); -1 if none */
    fun col(header: List<String>, vararg names: String): Int {
        val keys = header.map { Text.headerKey(it) }
        for (n in names) { val i = keys.indexOf(n); if (i >= 0) return i }
        return -1
    }

    fun List<String>.at(i: Int): String = if (i in indices) this[i].trim() else ""

    /** sortKey for row [idx] of [n]: later bookings higher, whichever order the file uses */
    fun rowOrder(dates: List<LocalDate?>): (Int) -> Long {
        val d = dates.filterNotNull()
        val descending = d.size >= 2 && d.first().isAfter(d.last())
        val n = dates.size
        return { i -> (if (descending) n - i else i).toLong() }
    }
}

/** German bank CSV: header row with "Buchungstag" and "Betrag"/"Umsatz" (Volksbank, Sparkasse-like). */
object GermanCsv {
    fun read(rows: List<List<String>>): ImportResult? {
        val h = rows.indexOfFirst { r ->
            val k = r.map { Text.headerKey(it) }
            ("buchungstag" in k || "buchungsdatum" in k) && k.any { it == "betrag" || it == "umsatz" || it == "betrageur" || it == "umsatzineur" }
        }
        if (h < 0) return null
        val head = rows[h]
        val c = Importers
        val iDate = c.col(head, "buchungstag", "buchungsdatum")
        val iValuta = c.col(head, "valutadatum", "valuta", "wertstellung")
        val iName = c.col(head, "namezahlungsbeteiligter", "beguenstigterzahlungspflichtiger", "empfaengerzahlungspflichtiger",
            "zahlungsempfaengerin", "zahlungsempfaenger", "auftraggeberzahlungsempfaenger", "name", "empfaenger")
        val iIban = c.col(head, "ibanzahlungsbeteiligter", "kontonummeriban", "iban", "kontonummer")
        val iOwnIban = c.col(head, "ibanauftragskonto", "auftragskonto")
        val iOwnName = c.col(head, "bezeichnungauftragskonto")
        val iBank = c.col(head, "banknameauftragskonto", "bankname")
        val iBooking = c.col(head, "buchungstext", "vorgang", "umsatzart")
        val iPurpose = c.col(head, "verwendungszweck", "vorgangverwendungszweck")
        val iAmount = c.col(head, "betrag", "umsatz", "betrageur", "umsatzineur")
        val iCur = c.col(head, "waehrung", "whrung")
        val iBal = c.col(head, "saldonachbuchung", "saldo")
        val iCat = c.col(head, "kategorie")
        val iCred = c.col(head, "glaeubigerid", "glaeubigeridentifikation", "glaeubigeridentifikationsnummer")
        val iMandate = c.col(head, "mandatsreferenz")
        val data = rows.drop(h + 1).filter { r -> Text.date(r.getOrElse(iDate) { "" }) != null }
        // older format: a column after the amount with S (Soll, debit) / H (Haben, credit)
        val iSH = (iAmount + 1).takeIf { i ->
            data.isNotEmpty() && data.all { it.getOrElse(i) { "" }.trim().uppercase() in setOf("S", "H") }
        } ?: -1
        // own IBAN from the rows above the header (older format), else one column
        val preIban = rows.take(h).asSequence().flatten().mapNotNull { Text.findIban(it) }.firstOrNull()

        val ids = Importers.Ids()
        val order = Importers.rowOrder(data.map { Text.date(it[iDate]) })
        val accounts = LinkedHashMap<String, Account>()
        val txs = ArrayList<Tx>()
        with(Importers) {
            data.forEachIndexed { idx, r ->
                val date = Text.date(r.at(iDate)) ?: return@forEachIndexed
                var amount = Text.cents(r.at(iAmount)) ?: return@forEachIndexed
                if (iSH >= 0 && r.at(iSH).uppercase() == "S" && amount > 0) amount = -amount
                val ownIban = r.at(iOwnIban).replace(" ", "").ifBlank { preIban ?: "" }
                val accId = if (ownIban.isNotBlank()) "iban:$ownIban" else "csv:girokonto"
                accounts.getOrPut(accId) {
                    val label = r.at(iOwnName).ifBlank { "Girokonto" }
                    Account(accId, if (ownIban.length > 4) "$label …${ownIban.takeLast(4)}" else label, ownIban,
                        r.at(iCur).ifBlank { "EUR" }, bank = r.at(iBank))
                }
                val name = r.at(iName); val purpose = r.at(iPurpose).replace(Regex("\\s+"), " ")
                txs.add(Tx(
                    id = ids.next(accId, date, amount, name, purpose),
                    account = accId, date = date, amount = amount, currency = r.at(iCur).ifBlank { "EUR" },
                    counterparty = name, iban = r.at(iIban).replace(" ", ""), purpose = purpose,
                    bookingText = r.at(iBooking), creditorId = r.at(iCred), mandateRef = r.at(iMandate),
                    bankCategory = r.at(iCat), balanceAfter = if (iBal >= 0) Text.cents(r.at(iBal)) else null,
                    sortKey = order(idx),
                ))
            }
        }
        if (txs.isEmpty() && data.isEmpty()) return ImportResult("Bank CSV", accounts.values.toList(), txs)
        return ImportResult("Bank CSV", Importers.balances(accounts, txs), txs)
    }
}

/** Revolut statement CSV (English or German headers). Only completed transactions are taken. */
object Revolut {
    fun read(rows: List<List<String>>): ImportResult? {
        if (rows.isEmpty()) return null
        val head = rows[0]
        val c = Importers
        val iStart = c.col(head, "starteddate", "startdatum", "datumdesbeginns", "beginn")
        val iDesc = c.col(head, "description", "beschreibung")
        if (iStart < 0 || iDesc < 0) return null
        val iType = c.col(head, "type", "art", "typ")
        val iProduct = c.col(head, "product", "produkt")
        val iDone = c.col(head, "completeddate", "abschlussdatum", "datumdesabschlusses", "abgeschlossenam")
        val iAmount = c.col(head, "amount", "betrag")
        val iFee = c.col(head, "fee", "gebuehr", "gebuehren")
        val iCur = c.col(head, "currency", "waehrung")
        val iState = c.col(head, "state", "status")
        val iBal = c.col(head, "balance", "saldo", "kontostand")
        if (iAmount < 0) return null
        val ids = Importers.Ids()
        val accounts = LinkedHashMap<String, Account>()
        val txs = ArrayList<Tx>()
        var skipped = 0
        with(Importers) {
            rows.drop(1).forEachIndexed { idx, r ->
                val state = Text.fold(r.at(iState))
                if (iState >= 0 && state !in setOf("completed", "abgeschlossen", "ausgefuehrt", "erledigt")) { skipped++; return@forEachIndexed }
                val whenStr = r.at(iDone).ifBlank { r.at(iStart) }
                val date = Text.date(whenStr) ?: run { skipped++; return@forEachIndexed }
                val amount = (Text.cents(r.at(iAmount)) ?: run { skipped++; return@forEachIndexed }) - (Text.cents(r.at(iFee)) ?: 0)
                val cur = r.at(iCur).ifBlank { "EUR" }
                val product = r.at(iProduct).ifBlank { "Current" }
                val accId = "revolut:${Text.squash(product)}:$cur"
                accounts.getOrPut(accId) { Account(accId, "Revolut $product ($cur)", "", cur, include = cur == "EUR", bank = "Revolut") }
                val desc = r.at(iDesc)
                txs.add(Tx(
                    id = ids.next(accId, date, amount, r.at(iStart), desc),
                    account = accId, date = date, amount = amount, currency = cur, counterparty = desc,
                    bookingText = r.at(iType), balanceAfter = if (iBal >= 0) Text.cents(r.at(iBal)) else null,
                    sortKey = date.toEpochDay() * 100000 + Text.seconds(whenStr),
                ))
            }
        }
        return ImportResult("Revolut CSV", Importers.balances(accounts, txs), txs, skipped)
    }
}

/**
 * Trade Republic transaction export: one account "Trade Republic (EUR)", only euro rows; fee and tax are
 * netted into the amount; rows without money (splits, deliveries) and other currencies are skipped.
 * Same ids as the web app (pwa/src/core/importers.ts), so backups move between both without duplicates.
 */
object TradeRepublic {
    const val PREFIX = "traderepublic:"

    /** plain decimal point numbers ("-122.55", "-6.400000") → cents */
    private fun num(s: String): Long? = if (s.isEmpty()) null else s.toBigDecimalOrNull()?.movePointRight(2)?.setScale(0, java.math.RoundingMode.HALF_UP)?.toLong()

    fun read(rows: List<List<String>>): ImportResult? {
        if (rows.isEmpty()) return null
        val head = rows[0]
        val c = Importers
        val iTxId = c.col(head, "transactionid"); val iAccType = c.col(head, "accounttype"); val iAsset = c.col(head, "assetclass")
        val iDate = c.col(head, "date"); val iAmount = c.col(head, "amount")
        if (iTxId < 0 || iAccType < 0 || iAsset < 0 || iDate < 0 || iAmount < 0) return null
        val iTime = c.col(head, "datetime"); val iType = c.col(head, "type"); val iName = c.col(head, "name")
        val iFee = c.col(head, "fee"); val iTax = c.col(head, "tax"); val iCur = c.col(head, "currency")
        val iDesc = c.col(head, "description"); val iCp = c.col(head, "counterpartyname")
        val iIban = c.col(head, "counterpartyiban"); val iRef = c.col(head, "paymentreference")
        val accId = "${PREFIX}EUR"
        val accounts = LinkedHashMap<String, Account>()
        val ids = Importers.Ids()
        val txs = ArrayList<Tx>()
        var skipped = 0
        val time = Regex("T(\\d{2}):(\\d{2}):(\\d{2})")
        with(Importers) {
            for (r in rows.drop(1)) {
                val cur = r.at(iCur).ifBlank { "EUR" }
                val date = Text.date(r.at(iDate))
                val am = num(r.at(iAmount)); val fee = num(r.at(iFee)); val tax = num(r.at(iTax))
                if (cur != "EUR" || date == null || (am == null && fee == null && tax == null)) { skipped++; continue }
                val amount = (am ?: 0) + (fee ?: 0) + (tax ?: 0)
                if (amount == 0L) { skipped++; continue }
                accounts.getOrPut(accId) { Account(accId, "Trade Republic (EUR)", "", "EUR", bank = "Trade Republic") }
                val desc = r.at(iDesc).replace(Regex("\\s+"), " ")
                val cp = r.at(iCp).ifBlank { r.at(iName) }.ifBlank { desc }
                val t = time.find(r.at(iTime))
                val secs = if (t != null) t.groupValues[1].toLong() * 3600 + t.groupValues[2].toLong() * 60 + t.groupValues[3].toLong() else 0L
                txs.add(Tx(
                    id = ids.next(accId, date, amount, r.at(iTxId).ifBlank { desc }),
                    account = accId, date = date, amount = amount, currency = "EUR", counterparty = cp,
                    iban = r.at(iIban).replace(" ", "").uppercase(), purpose = r.at(iRef).replace(Regex("\\s+"), " ").ifBlank { desc },
                    bookingText = r.at(iType), sortKey = date.toEpochDay() * 100000 + secs,
                ))
            }
        }
        return ImportResult("Trade Republic CSV", accounts.values.toList(), txs, skipped)
    }
}

/** ISO 20022 camt.052 (report), camt.053 (statement), camt.054 (notification). */
object Camt {
    fun read(xml: String): ImportResult {
        val f = DocumentBuilderFactory.newInstance()
        f.isNamespaceAware = true
        for (feat in listOf("http://apache.org/xml/features/disallow-doctype-decl",
            "http://xml.org/sax/features/external-general-entities")) {
            try { f.setFeature(feat, feat.contains("disallow")) } catch (_: Exception) {}
        }
        val doc = try {
            f.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        } catch (e: Exception) {
            throw ImportError("XML file could not be read: ${e.message}")
        }
        val stmts = all(doc.documentElement, "Stmt") + all(doc.documentElement, "Rpt") + all(doc.documentElement, "Ntfctn")
        if (stmts.isEmpty()) throw ImportError("XML file is not a CAMT bank statement.")
        val ids = Importers.Ids()
        val accounts = LinkedHashMap<String, Account>()
        val txs = ArrayList<Tx>()
        var skipped = 0
        var seq = 0L
        for (st in stmts) {
            val acct = child(st, "Acct")
            val iban = acct?.let { text(it, "Id", "IBAN") } ?: ""
            val cur = acct?.let { text(it, "Ccy") }?.ifBlank { null } ?: "EUR"
            val accId = if (iban.isNotBlank()) "iban:$iban" else "camt:" + (acct?.let { text(it, "Id", "Othr", "Id") } ?: "konto")
            val name = acct?.let { text(it, "Nm") }.orEmpty().ifBlank { "Girokonto" }
            var acc = accounts.getOrPut(accId) { Account(accId, if (iban.length > 4) "$name …${iban.takeLast(4)}" else name, iban, cur,
                bank = acct?.let { text(it, "Svcr", "FinInstnId", "Nm") }.orEmpty()) }
            // balance: closing booked (CLBD), else interim booked (ITBD), else any; the latest date wins
            val bals = children(st, "Bal").mapNotNull { b ->
                val code = text(b, "Tp", "CdOrPrtry", "Cd")
                val amt = child(b, "Amt")?.textContent?.let { Text.cents(it) } ?: return@mapNotNull null
                val signed = if (text(b, "CdtDbtInd") == "DBIT") -amt else amt
                val d = Text.date(text(b, "Dt", "Dt").ifBlank { text(b, "Dt", "DtTm") }) ?: return@mapNotNull null
                Triple(code, d, signed)
            }
            val bal = bals.filter { it.first == "CLBD" }.maxByOrNull { it.second }
                ?: bals.filter { it.first == "ITBD" || it.first == "CLAV" }.maxByOrNull { it.second }
            if (bal != null) acc = Importers.newer(acc, acc.copy(balance = bal.third, balanceDate = bal.second))
            accounts[accId] = acc

            for (e in children(st, "Ntry")) {
                val sts = text(e, "Sts").ifBlank { text(e, "Sts", "Cd") }
                if (sts.isNotBlank() && sts != "BOOK") { skipped++; continue }
                val date = Text.date(text(e, "BookgDt", "Dt").ifBlank { text(e, "BookgDt", "DtTm") }
                    .ifBlank { text(e, "ValDt", "Dt") }) ?: run { skipped++; null } ?: continue
                val amt = child(e, "Amt")?.textContent?.let { Text.cents(it) } ?: run { skipped++; null } ?: continue
                val debit = text(e, "CdtDbtInd") == "DBIT"
                val amount = if (debit) -amt else amt
                val tx = first(e, "TxDtls")
                val party = if (debit) "Cdtr" else "Dbtr"
                val parties = tx?.let { first(it, "RltdPties") }
                val cp = parties?.let { p -> child(p, party)?.let { text(it, "Nm").ifBlank { text(it, "Pty", "Nm") } } }.orEmpty()
                val cpIban = parties?.let { text(it, party + "Acct", "Id", "IBAN") }.orEmpty()
                val purpose = tx?.let { t -> first(t, "RmtInf")?.let { r -> children(r, "Ustrd").joinToString(" ") { it.textContent.trim() } } }.orEmpty()
                    .replace(Regex("\\s+"), " ").trim()
                val mandate = tx?.let { first(it, "MndtId")?.textContent?.trim() }.orEmpty()
                val creditor = tx?.let { first(it, "CdtrSchmeId")?.let { s -> first(s, "Id")?.let { leaf(it) } } }.orEmpty()
                val booking = text(e, "AddtlNtryInf").ifBlank { tx?.let { text(it, "AddtlTxInf") }.orEmpty() }
                txs.add(Tx(
                    id = ids.next(accId, date, amount, cp, purpose), account = accId, date = date, amount = amount,
                    currency = child(e, "Amt")?.getAttribute("Ccy")?.ifBlank { null } ?: cur,
                    counterparty = cp, iban = cpIban, purpose = purpose, bookingText = booking,
                    creditorId = creditor, mandateRef = mandate, sortKey = seq++,
                ))
            }
        }
        return ImportResult("CAMT XML", accounts.values.toList(), txs, skipped)
    }

    private fun elements(n: Node): List<Element> {
        val out = ArrayList<Element>()
        val l = n.childNodes
        for (i in 0 until l.length) { val c = l.item(i); if (c is Element) out.add(c) }
        return out
    }
    private fun ln(e: Element) = e.localName ?: e.nodeName.substringAfter(':')
    fun child(e: Element, name: String): Element? = elements(e).firstOrNull { ln(it) == name }
    fun children(e: Element, name: String): List<Element> = elements(e).filter { ln(it) == name }
    /** text of the element at a path of direct children, "" if missing */
    fun text(e: Element, vararg path: String): String {
        var cur: Element = e
        for (p in path) cur = child(cur, p) ?: return ""
        return cur.textContent.trim()
    }
    /** first descendant with that local name (depth first) */
    fun first(e: Element, name: String): Element? {
        for (c in elements(e)) { if (ln(c) == name) return c; first(c, name)?.let { return it } }
        return null
    }
    private fun leaf(e: Element): String { var c = e; while (true) c = elements(c).firstOrNull() ?: return c.textContent.trim() }
    fun all(e: Element, name: String): List<Element> {
        val out = ArrayList<Element>()
        fun walk(x: Element) { for (c in elements(x)) { if (ln(c) == name) out.add(c) else walk(c) } }
        walk(e)
        return out
    }
}
