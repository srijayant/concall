package com.aiconference.app.relay

/** Quotes a string so it can be dropped into a JavaScript expression. */
object JsStrings {
    fun quote(value: String): String = buildString {
        append('"')
        value.forEach { ch ->
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '<' -> append("\\u003c")
                else -> if (ch.code < 32) append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
        append('"')
    }

    /** evaluateJavascript wraps a returned string in JSON quotes. */
    fun unquoteEvaluateResult(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return ""
        if (raw.length >= 2 && raw.first() == '"' && raw.last() == '"') {
            return raw.substring(1, raw.length - 1)
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\n", "\n")
        }
        return raw
    }
}
