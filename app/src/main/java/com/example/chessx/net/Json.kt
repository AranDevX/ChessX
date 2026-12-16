package com.example.chessx.net

/**
 * A very small JSON reader.
 *
 * The app only talks to one public API (Chess.com), so a full JSON library
 * would be a large dependency for a handful of fields. This reader understands
 * the whole JSON grammar (objects, arrays, strings with escapes, numbers,
 * true/false/null) and is unit-tested; it simply stops and returns null on
 * malformed input, which the caller shows as "unexpected answer from Chess.com".
 */
sealed interface JsonValue {

    data class Obj(val fields: Map<String, JsonValue>) : JsonValue
    data class Arr(val items: List<JsonValue>) : JsonValue
    data class Str(val value: String) : JsonValue
    data class Num(val value: Double) : JsonValue
    data class Bool(val value: Boolean) : JsonValue
    data object Null : JsonValue

    /** True for a JSON object, so `(value as? Obj)` is not needed everywhere. */
    fun asObj(): Obj? = this as? Obj

    /** The array items, or an empty list. */
    fun asArray(): List<JsonValue> = (this as? Arr)?.items.orEmpty()

    /** The text of a JSON string, or null for any other type. */
    fun asString(): String? = (this as? Str)?.value

    /** An integer value (ratings, dates), or null. */
    fun asLong(): Long? = (this as? Num)?.value?.toLong()

    /** The field [key] of an object, or null. */
    operator fun get(key: String): JsonValue? = (this as? Obj)?.fields?.get(key)

    companion object {
        /** Reads [text], or returns null when it is not valid JSON. */
        fun parse(text: String): JsonValue? = JsonParser(text).parseDocument()
    }
}

/** Recursive-descent reader for [JsonValue]. Kept private: call [JsonValue.parse]. */
private class JsonParser(private val text: String) {

    private var pos = 0

    fun parseDocument(): JsonValue? {
        val value = parseValue() ?: return null
        skipWhitespace()
        return if (pos == text.length) value else null
    }

    private fun parseValue(): JsonValue? {
        skipWhitespace()
        if (pos >= text.length) return null
        return when (val c = text[pos]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()?.let { JsonValue.Str(it) }
            't' -> literal("true", JsonValue.Bool(true))
            'f' -> literal("false", JsonValue.Bool(false))
            'n' -> literal("null", JsonValue.Null)
            else -> if (c == '-' || c.isDigit()) parseNumber() else null
        }
    }

    private fun parseObject(): JsonValue? {
        pos++ // '{'
        val fields = LinkedHashMap<String, JsonValue>()
        skipWhitespace()
        if (peek() == '}') {
            pos++
            return JsonValue.Obj(fields)
        }
        while (true) {
            skipWhitespace()
            if (peek() != '"') return null
            val key = parseString() ?: return null
            skipWhitespace()
            if (peek() != ':') return null
            pos++
            val value = parseValue() ?: return null
            fields[key] = value
            skipWhitespace()
            when (peek()) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return JsonValue.Obj(fields)
                }
                else -> return null
            }
        }
    }

    private fun parseArray(): JsonValue? {
        pos++ // '['
        val items = ArrayList<JsonValue>()
        skipWhitespace()
        if (peek() == ']') {
            pos++
            return JsonValue.Arr(items)
        }
        while (true) {
            items += parseValue() ?: return null
            skipWhitespace()
            when (peek()) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return JsonValue.Arr(items)
                }
                else -> return null
            }
        }
    }

    private fun parseString(): String? {
        if (peek() != '"') return null
        pos++
        val out = StringBuilder()
        while (pos < text.length) {
            when (val c = text[pos++]) {
                '"' -> return out.toString()
                '\\' -> {
                    if (pos >= text.length) return null
                    when (val escape = text[pos++]) {
                        '"' -> out.append('"')
                        '\\' -> out.append('\\')
                        '/' -> out.append('/')
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'u' -> {
                            if (pos + 4 > text.length) return null
                            val code = text.substring(pos, pos + 4).toIntOrNull(16) ?: return null
                            out.append(code.toChar())
                            pos += 4
                        }
                        else -> return null
                    }
                }
                else -> out.append(c)
            }
        }
        return null
    }

    private fun parseNumber(): JsonValue? {
        val start = pos
        if (peek() == '-') pos++
        while (pos < text.length && (text[pos].isDigit() || text[pos] in ".eE+-")) {
            pos++
        }
        val number = text.substring(start, pos).toDoubleOrNull() ?: return null
        return JsonValue.Num(number)
    }

    private fun literal(word: String, value: JsonValue): JsonValue? {
        if (!text.startsWith(word, pos)) return null
        pos += word.length
        return value
    }

    private fun peek(): Char? = text.getOrNull(pos)

    private fun skipWhitespace() {
        while (pos < text.length && text[pos].isWhitespace()) pos++
    }
}
