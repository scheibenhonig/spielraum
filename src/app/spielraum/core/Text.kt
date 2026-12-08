package app.spielraum.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Locale

/** Text helpers for bank exports: encodings, CSV, German/English numbers and dates. */
object Text {
    /** UTF-8 (with or without BOM), UTF-16 with BOM, else Windows-1252 (older German bank exports). */
    fun decode(b: ByteArray): String {
        if (b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte()) return String(b, 2, b.size - 2, Charsets.UTF_16LE)
        if (b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte()) return String(b, 2, b.size - 2, Charsets.UTF_16BE)
        val off = if (b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte()) 3 else 0
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(b, off, b.size - off)).toString()
        } catch (_: CharacterCodingException) {
            String(b, off, b.size - off, Charset.forName("windows-1252"))
        }
    }

    /** lower case, umlauts spelled out (for keyword matching and header names) */
    fun fold(s: String): String = s.lowercase(Locale.ROOT)
        .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
        .replace("é", "e").replace("è", "e").replace("á", "a").replace("à", "a")

    /** cents → "−1.000,50 €" */
    fun euro(c: Long): String = (if (c < 0) "−" else "") + String.format(Locale.GERMANY, "%,.2f €", kotlin.math.abs(c) / 100.0)

    /** header cell → comparable name: "BIC (SWIFT-Code) Zahlungsbeteiligter" → "bicswiftcodezahlungsbeteiligter" */
    fun headerKey(s: String): String = fold(s).filter { it in 'a'..'z' || it in '0'..'9' }

    /** CSV with quotes ("" inside quotes = one quote), CR/LF line ends, line breaks inside quotes. */
    fun parseCsv(text: String, delim: Char): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        val n = text.length
        while (i < n) {
            val c = text[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < n && text[i + 1] == '"') { cell.append('"'); i++ } else quoted = false
                } else cell.append(c)
            } else when (c) {
                '"' -> quoted = true
                delim -> { row.add(cell.toString()); cell.setLength(0) }
                '\r' -> {}
                '\n' -> {
                    row.add(cell.toString()); cell.setLength(0)
                    if (row.size > 1 || row[0].isNotBlank()) rows.add(row)
                    row = ArrayList()
                }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row.add(cell.toString())
            if (row.size > 1 || row[0].isNotBlank()) rows.add(row)
        }
        return rows
    }

    /**
     * "-1.234,56" / "1,234.56" / "-12.5" / "12,34 €" / "12,34-" → cents.
     * A lone separator followed by exactly three digits is a thousands separator.
     */
    fun cents(raw: String): Long? {
        var s = raw.trim().replace(" ", "").replace(" ", "").replace("€", "").replace("EUR", "")
        if (s.isEmpty()) return null
        var neg = false
        if (s.startsWith("(") && s.endsWith(")")) { neg = true; s = s.substring(1, s.length - 1) }
        if (s.endsWith("-")) { neg = !neg; s = s.dropLast(1) }
        if (s.startsWith("+")) s = s.substring(1)
        if (s.startsWith("-") || s.startsWith("−")) { neg = !neg; s = s.substring(1) }
        if (s.isEmpty()) return null
        val comma = s.lastIndexOf(','); val dot = s.lastIndexOf('.')
        val dec: Char? = when {
            comma >= 0 && dot >= 0 -> if (comma > dot) ',' else '.'
            comma >= 0 -> if (s.count { it == ',' } == 1 && s.length - comma - 1 != 3) ',' else null
            dot >= 0 -> if (s.count { it == '.' } == 1 && s.length - dot - 1 != 3) '.' else null
            else -> null
        }
        val plain = buildString {
            for (c in s) when {
                c.isDigit() -> append(c)
                c == dec -> append('.')
                c == ',' || c == '.' || c == '\'' -> {}
                else -> return null
            }
        }
        if (plain.isEmpty() || plain == ".") return null
        val v = BigDecimal(plain).movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
        return if (neg) -v else v
    }

    private val iso = Regex("""(\d{4})-(\d{1,2})-(\d{1,2})""")
    private val german = Regex("""(\d{1,2})\.(\d{1,2})\.(\d{2,4})""")
    private val slash = Regex("""(\d{1,2})/(\d{1,2})/(\d{4})""")
    private val time = Regex("""(\d{1,2}):(\d{2})(?::(\d{2}))?""")

    /** 2024-01-31, 31.01.2024, 31.01.24, 31/01/2024 (with or without a time after it) */
    fun date(raw: String): LocalDate? {
        val s = raw.trim()
        try {
            iso.find(s)?.let { m -> val (y, mo, d) = m.destructured; return LocalDate.of(y.toInt(), mo.toInt(), d.toInt()) }
            german.find(s)?.let { m ->
                val (d, mo, y) = m.destructured
                val yy = y.toInt().let { if (it < 100) 2000 + it else it }
                return LocalDate.of(yy, mo.toInt(), d.toInt())
            }
            slash.find(s)?.let { m -> val (d, mo, y) = m.destructured; return LocalDate.of(y.toInt(), mo.toInt(), d.toInt()) }
        } catch (_: Exception) {
        }
        return null
    }

    /** seconds of the day of a time in [raw] ("2024-01-31 14:03:22"), 0 if none */
    fun seconds(raw: String): Int {
        val m = time.find(raw.substringAfter(' ', "")) ?: return 0
        return m.groupValues[1].toInt() * 3600 + m.groupValues[2].toInt() * 60 + (m.groupValues[3].toIntOrNull() ?: 0)
    }

    private val ibanRe = Regex("""\b([A-Z]{2}\d{2}(?: ?[A-Z0-9]){11,30})\b""")

    fun findIban(s: String): String? = ibanRe.find(s.uppercase(Locale.ROOT))?.groupValues?.get(1)?.replace(" ", "")

    fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(24)

    /** letters/digits only, folded, at most [n] chars (stable across CSV/XML variants of the same booking) */
    fun squash(s: String, n: Int = 40): String = fold(s).filter { it.isLetterOrDigit() }.take(n)
}
