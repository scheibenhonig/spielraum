package app.spielraum.core

/** Minimal JSON reader (objects, arrays, strings, numbers, true/false/null) for imported answers. */
object Json {
    class Error(msg: String) : Exception(msg)

    fun parse(s: String): Any? {
        val p = P(s)
        p.ws()
        val v = p.value()
        p.ws()
        if (p.i != s.length) throw Error("unexpected text at ${p.i}")
        return v
    }

    /** the outermost {...} of a text (answers often come with explanations or ``` fences around it) */
    fun extractObject(s: String): String? {
        val a = s.indexOf('{'); val b = s.lastIndexOf('}')
        return if (a >= 0 && b > a) s.substring(a, b + 1) else null
    }

    private class P(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun value(): Any? {
            if (i >= s.length) throw Error("unexpected end")
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> word("true", true)
                'f' -> word("false", false)
                'n' -> word("null", null)
                else -> if (c == '-' || c.isDigit()) num() else throw Error("unexpected '$c' at $i")
            }
        }
        fun word(w: String, v: Any?): Any? { if (!s.startsWith(w, i)) throw Error("bad literal at $i"); i += w.length; return v }
        fun num(): Double {
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            return s.substring(st, i).toDoubleOrNull() ?: throw Error("bad number at $st")
        }
        fun str(): String {
            i++
            val sb = StringBuilder()
            while (true) {
                if (i >= s.length) throw Error("unterminated string")
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        when (val e = s[i++]) {
                            'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r'); 'b' -> sb.append('\b'); 'f' -> sb.append('\u000c')
                            'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                            else -> sb.append(e)
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }
        fun arr(): List<Any?> {
            i++; ws()
            val out = ArrayList<Any?>()
            if (s.getOrNull(i) == ']') { i++; return out }
            while (true) {
                ws(); out.add(value()); ws()
                when (s.getOrNull(i)) { ',' -> i++; ']' -> { i++; return out }; else -> throw Error("expected , or ] at $i") }
            }
        }
        fun obj(): Map<String, Any?> {
            i++; ws()
            val out = LinkedHashMap<String, Any?>()
            if (s.getOrNull(i) == '}') { i++; return out }
            while (true) {
                ws()
                if (s.getOrNull(i) != '"') throw Error("expected key at $i")
                val k = str(); ws()
                if (s.getOrNull(i) != ':') throw Error("expected : at $i")
                i++; ws()
                out[k] = value(); ws()
                when (s.getOrNull(i)) { ',' -> i++; '}' -> { i++; return out }; else -> throw Error("expected , or } at $i") }
            }
        }
    }
}
