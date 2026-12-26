package com.example.polyfile.data.document.parser

/**
 * Indents and highlights JSON as HTML. Works on the raw characters, so numbers and key order stay
 * exactly as written, and incomplete or invalid input is still shown.
 */
internal object JsonFormatter {
    private const val MAX_HIGHLIGHT_LENGTH = 500_000

    fun format(source: String): String {
        val highlight = source.length <= MAX_HIGHLIGHT_LENGTH
        val text = indent(source, highlight)
        if (highlight) return "<pre class=\"text\">$text</pre>"
        return text.lineSequence().chunked(200)
            .joinToString("") { "<pre class=\"text\">${it.joinToString("\n")}\n</pre>" }
    }

    private fun indent(source: String, highlight: Boolean): String = buildString(source.length * 2) {
        var depth = 0
        var index = 0

        fun newLine() {
            append('\n')
            repeat(depth.coerceAtMost(40)) { append("  ") }
        }

        while (index < source.length) {
            val char = source[index]
            when (char) {
                '"' -> {
                    val end = stringEnd(source, index)
                    val literal = HtmlPage.escape(source.substring(index, end))
                    val isKey = source.getOrNull(skipSpace(source, end)) == ':'
                    when {
                        !highlight -> append(literal)
                        isKey -> append("<span class=\"k\">").append(literal).append("</span>")
                        else -> append("<span class=\"s\">").append(literal).append("</span>")
                    }
                    index = end
                    continue
                }
                '{', '[' -> {
                    append(char)
                    val next = skipSpace(source, index + 1)
                    if (source.getOrNull(next) == (if (char == '{') '}' else ']')) {
                        append(source[next])
                        index = next + 1
                        continue
                    }
                    depth++
                    newLine()
                }
                '}', ']' -> {
                    depth = (depth - 1).coerceAtLeast(0)
                    newLine()
                    append(char)
                }
                ',' -> {
                    append(char)
                    newLine()
                }
                ':' -> append(": ")
                // A line break between top-level values separates the records of JSON Lines files.
                '\n' -> if (depth == 0 && isNotEmpty()) append('\n')
                ' ', '\t', '\r' -> Unit
                else -> append(HtmlPage.escape(char.toString()))
            }
            index++
        }
    }

    private fun skipSpace(source: String, start: Int): Int {
        var index = start
        while (index < source.length && source[index].isWhitespace()) index++
        return index
    }

    private fun stringEnd(source: String, start: Int): Int {
        var index = start + 1
        while (index < source.length) {
            when (source[index]) {
                '\\' -> index++
                '"' -> return index + 1
            }
            index++
        }
        return source.length
    }
}
