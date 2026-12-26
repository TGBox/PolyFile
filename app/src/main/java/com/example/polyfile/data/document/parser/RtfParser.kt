package com.example.polyfile.data.document.parser

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/** Extracts paragraphs with basic text formatting from RTF files. */
internal class RtfParser(private val source: String) {
    private data class State(
        val bold: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val skipped: Boolean = false,
        val unicodeFallback: Int = 1,
    )

    private val html = StringBuilder()
    private val paragraph = StringBuilder()
    private val pendingBytes = ByteArrayOutputStream()
    private val stack = ArrayDeque<State>()
    private var state = State()
    private var charset: Charset = Charset.forName("windows-1252")
    private var charactersToSkip = 0
    private var index = 0

    fun parse(): String {
        while (index < source.length) {
            when (val char = source[index++]) {
                '{' -> {
                    flushBytes()
                    stack.addLast(state)
                }
                '}' -> {
                    flushBytes()
                    state = stack.removeLastOrNull() ?: State()
                }
                '\\' -> control()
                '\r', '\n' -> Unit
                else -> text(char.toString())
            }
        }
        endParagraph()
        return html.toString()
    }

    private fun control() {
        val char = source.getOrNull(index) ?: return
        if (char == '\'') {
            val value = source.substring(index + 1, minOf(index + 3, source.length)).toIntOrNull(16)
            index = minOf(index + 3, source.length)
            when {
                charactersToSkip > 0 -> charactersToSkip--
                value != null && !state.skipped -> pendingBytes.write(value)
            }
            return
        }
        if (!char.isLetter()) {
            index++
            when (char) {
                '*' -> state = state.copy(skipped = true)
                '~' -> text("\u00A0")
                '_' -> text("\u2011")
                '\\', '{', '}' -> text(char.toString())
                '\n', '\r' -> endParagraph()
            }
            return
        }
        val start = index
        while (source.getOrNull(index)?.isLetter() == true) index++
        val word = source.substring(start, index)
        val numberStart = index
        if (source.getOrNull(index) == '-') index++
        while (source.getOrNull(index)?.isDigit() == true) index++
        val number = source.substring(numberStart, index).toIntOrNull()
        if (source.getOrNull(index) == ' ') index++
        flushBytes()
        apply(word, number)
    }

    private fun apply(word: String, number: Int?) {
        when (word) {
            in IGNORED_GROUPS -> state = state.copy(skipped = true)
            "bin" -> index = minOf(index + (number ?: 0).coerceAtLeast(0), source.length)
            "ansicpg" -> number?.let { page ->
                charset = runCatching { Charset.forName("windows-$page") }.getOrDefault(charset)
            }
            "uc" -> state = state.copy(unicodeFallback = number ?: 1)
            "u" -> if (number != null) {
                charactersToSkip = 0
                text((if (number < 0) number + 0x10000 else number).toChar().toString())
                charactersToSkip = state.unicodeFallback
            }
            "b" -> state = state.copy(bold = number != 0)
            "i" -> state = state.copy(italic = number != 0)
            "ul" -> state = state.copy(underline = number != 0)
            "ulnone" -> state = state.copy(underline = false)
            "plain" -> state = state.copy(bold = false, italic = false, underline = false)
            "par", "sect", "page", "row" -> if (!state.skipped) endParagraph()
            "line" -> if (!state.skipped) paragraph.append("<br>")
            "tab", "cell" -> text("\u2003")
            else -> SYMBOLS[word]?.let(::text)
        }
    }

    private fun text(value: String) {
        flushBytes()
        if (state.skipped) return
        if (charactersToSkip > 0) {
            charactersToSkip--
            return
        }
        val css = buildString {
            if (state.bold) append("font-weight:bold;")
            if (state.italic) append("font-style:italic;")
            if (state.underline) append("text-decoration:underline;")
        }
        val escaped = HtmlPage.escape(value.replace(SYMBOL_FONT_CHARACTER, "•"))
        val closing = "</span>"
        val opening = "<span style=\"$css\">"
        when {
            css.isEmpty() -> paragraph.append(escaped)
            // Extend the previous span instead of opening one per character.
            openStyle == css && paragraph.endsWith(closing) ->
                paragraph.insert(paragraph.length - closing.length, escaped)
            else -> paragraph.append(opening).append(escaped).append(closing)
        }
        openStyle = css
    }

    private var openStyle = ""

    private fun flushBytes() {
        if (pendingBytes.size() == 0) return
        val value = String(pendingBytes.toByteArray(), charset)
        pendingBytes.reset()
        text(value)
    }

    private fun endParagraph() {
        flushBytes()
        html.append("<div class=\"p\">").append(paragraph).append("</div>")
        paragraph.setLength(0)
        openStyle = ""
    }

    private companion object {
        val IGNORED_GROUPS = setOf(
            "fonttbl", "colortbl", "stylesheet", "info", "pict", "header", "headerl", "headerr", "headerf",
            "footer", "footerl", "footerr", "footerf", "listtable", "listoverridetable", "themedata",
            "object", "fldinst",
        )
        /** Private use characters only make sense in symbol fonts, where they are mostly bullets. */
        val SYMBOL_FONT_CHARACTER = Regex("[\\uE000-\\uF8FF]")
        val SYMBOLS = mapOf(
            "emdash" to "—", "endash" to "–", "bullet" to "•", "lquote" to "‘", "rquote" to "’",
            "ldblquote" to "“", "rdblquote" to "”", "emspace" to "\u2003", "enspace" to "\u2002",
        )
    }
}
