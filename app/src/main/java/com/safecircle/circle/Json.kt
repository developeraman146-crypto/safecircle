package com.safecircle.circle

/**
 * A very small JSON writer/reader, used for the payloads that travel in QR codes.
 *
 * WHY NOT `org.json`: Android's `org.json` is part of the platform. In unit tests it is a
 * stub whose methods throw `RuntimeException: … not mocked`, so any payload logic built on it
 * silently cannot be tested on the JVM — which is exactly where the tamper tests need to run.
 * Adding a JSON library would mean another dependency in an app that promises to keep them
 * countable, and would add a parser with far more surface than these two payload shapes need.
 *
 * So: ~120 lines, no dependencies, deterministic output, and it works identically on the
 * device and on a plain JVM. It is deliberately **not** a general-purpose parser:
 *
 *   * only objects, strings, integers and arrays of strings;
 *   * no floats, no booleans, no null, no escapes beyond `\"` `\\` `\/` `\n` `\r` `\t`;
 *   * rejects anything malformed instead of guessing (a QR is attacker-controlled input).
 *
 * Anything that needs more than this should not be travelling in a QR code.
 */
object Json {

    // ---------------------------------------------------------------- writing

    /** Builds a flat object. Insertion order is preserved so the output is stable. */
    class Writer {
        private val parts = StringBuilder()

        fun putString(key: String, value: String): Writer = apply {
            sep()
            parts.append(quote(key)).append(':').append(quote(value))
        }

        fun putInt(key: String, value: Int): Writer = apply {
            sep()
            parts.append(quote(key)).append(':').append(value)
        }

        fun putStringArray(key: String, values: List<String>): Writer = apply {
            sep()
            parts.append(quote(key)).append(':').append('[')
            values.forEachIndexed { i, v ->
                if (i > 0) parts.append(',')
                parts.append(quote(v))
            }
            parts.append(']')
        }

        private fun sep() {
            if (parts.isNotEmpty()) parts.append(',')
        }

        fun build(): String = "{$parts}"
    }

    private fun quote(s: String): String {
        val out = StringBuilder(s.length + 2)
        out.append('"')
        for (c in s) {
            when (c) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (c < ' ') out.append("\\u").append(String.format("%04x", c.code)) else out.append(c)
            }
        }
        out.append('"')
        return out.toString()
    }

    // ---------------------------------------------------------------- reading

    /** A parsed flat object: string values, and arrays of strings. */
    class Obj internal constructor(
        private val strings: Map<String, String>,
        private val arrays: Map<String, List<String>>,
        private val ints: Set<String>,
    ) {
        fun optString(key: String, fallback: String = ""): String = strings[key] ?: fallback
        fun requiredString(key: String): String? = strings[key]
        fun optInt(key: String, fallback: Int = 0): Int =
            if (key in ints) strings[key]?.toIntOrNull() ?: fallback else fallback
        fun requiredInt(key: String): Int? = if (key in ints) strings[key]?.toIntOrNull() else null
        fun stringList(key: String): List<String> = arrays[key] ?: emptyList()
    }

    /** Parses [text] as a flat object; returns null for anything this reader does not support. */
    fun parseObject(text: String): Obj? {
        return try {
            val p = Parser(text)
            val obj = p.objectValue()
            p.expectEnd()
            obj
        } catch (e: Exception) {
            null
        }
    }

    private class Parser(private val s: String) {
        private var i = 0

        fun expectEnd() {
            ws()
            if (i != s.length) throw IllegalArgumentException("trailing data at $i")
        }

        fun objectValue(): Obj {
            ws()
            expect('{')
            val strings = LinkedHashMap<String, String>()
            val arrays = LinkedHashMap<String, List<String>>()
            val ints = HashSet<String>()
            ws()
            if (peek() == '}') { i++; return Obj(strings, arrays, ints) }
            while (true) {
                ws()
                val key = stringValue()
                ws()
                expect(':')
                ws()
                when (peek()) {
                    '"' -> strings[key] = stringValue()
                    '[' -> arrays[key] = arrayValue()
                    else -> {
                        ints.add(key)
                        strings[key] = intValue()
                    }
                }
                ws()
                when (peek()) {
                    ',' -> { i++ }
                    '}' -> { i++; return Obj(strings, arrays, ints) }
                    else -> throw IllegalArgumentException("expected , or } at $i")
                }
            }
        }

        private fun arrayValue(): List<String> {
            expect('[')
            val out = ArrayList<String>()
            ws()
            if (peek() == ']') { i++; return out }
            while (true) {
                ws()
                out.add(stringValue())
                ws()
                when (peek()) {
                    ',' -> i++
                    ']' -> { i++; return out }
                    else -> throw IllegalArgumentException("expected , or ] at $i")
                }
            }
        }

        private fun intValue(): String {
            val start = i
            if (peek() == '-') i++
            while (i < s.length && s[i].isDigit()) i++
            if (i == start) throw IllegalArgumentException("expected int at $start")
            return s.substring(start, i)
        }

        private fun stringValue(): String {
            expect('"')
            val out = StringBuilder()
            while (true) {
                if (i >= s.length) throw IllegalArgumentException("unterminated string")
                when (val c = s[i++]) {
                    '"' -> return out.toString()
                    '\\' -> {
                        if (i >= s.length) throw IllegalArgumentException("bad escape")
                        when (val e = s[i++]) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) throw IllegalArgumentException("bad \\u")
                                out.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> throw IllegalArgumentException("bad escape \\$e")
                        }
                    }
                    else -> out.append(c)
                }
            }
        }

        private fun ws() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        private fun peek(): Char {
            if (i >= s.length) throw IllegalArgumentException("unexpected end")
            return s[i]
        }

        private fun expect(c: Char) {
            if (peek() != c) throw IllegalArgumentException("expected $c at $i, found ${peek()}")
            i++
        }
    }
}
