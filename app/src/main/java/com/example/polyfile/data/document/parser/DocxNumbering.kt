package com.example.polyfile.data.document.parser

import org.w3c.dom.Element

/** Resolves list labels such as "2.1." or "•" from the numbering part of a Word document. */
internal class DocxNumbering(root: Element?) {
    private class Level(val format: String, val text: String, val start: Int)
    private class ListDefinition(val levels: Map<Int, Level>, val counters: IntArray)

    private val lists: Map<String, ListDefinition>

    init {
        val abstractLists = root?.children("abstractNum").orEmpty().associate { element ->
            element.attr("abstractNumId") to
                ListDefinition(element.children("lvl").associate(::readLevel), IntArray(LEVELS))
        }
        lists = root?.children("num").orEmpty().mapNotNull { num ->
            val base = abstractLists[num.child("abstractNumId")?.attr("val")] ?: return@mapNotNull null
            val overrides = num.children("lvlOverride").mapNotNull { override ->
                val level = override.attr("ilvl")?.toIntOrNull() ?: return@mapNotNull null
                val redefined = override.child("lvl")?.let { readLevel(it).second } ?: base.levels[level]
                val start = override.child("startOverride")?.attr("val")?.toIntOrNull()
                redefined?.let { level to Level(it.format, it.text, start ?: it.start) }
            }.toMap()
            // Lists with an override count on their own, all others share the counters of their base.
            val list = if (overrides.isEmpty()) base else ListDefinition(base.levels + overrides, IntArray(LEVELS))
            num.attr("numId").orEmpty() to list
        }.toMap()
    }

    /** Advances the counter of the list and returns the label, or null if the paragraph has none. */
    fun nextLabel(numId: String, levelIndex: Int): String? {
        val list = lists[numId] ?: return null
        val index = levelIndex.coerceIn(0, LEVELS - 1)
        val level = list.levels[index] ?: return null
        list.counters[index] = if (list.counters[index] == 0) level.start else list.counters[index] + 1
        list.counters.fill(0, index + 1, LEVELS)
        return when (level.format) {
            "none" -> null
            "bullet" -> BULLETS[index % BULLETS.size]
            else -> PLACEHOLDER.replace(level.text) { match ->
                val other = match.groupValues[1].toInt() - 1
                val definition = list.levels[other]
                val count = list.counters.getOrElse(other) { 0 }.takeIf { it > 0 } ?: definition?.start ?: 1
                formatNumber(count, definition?.format ?: "decimal")
            }
        }
    }

    private fun readLevel(element: Element): Pair<Int, Level> =
        (element.attr("ilvl")?.toIntOrNull() ?: 0) to Level(
            format = element.child("numFmt")?.attr("val") ?: "decimal",
            text = element.child("lvlText")?.attr("val").orEmpty(),
            start = element.child("start")?.attr("val")?.toIntOrNull() ?: 1,
        )

    companion object {
        private const val LEVELS = 9
        private val BULLETS = listOf("•", "◦", "▪")
        private val PLACEHOLDER = Regex("%([1-9])")
        private val ROMAN = listOf(
            1000 to "m", 900 to "cm", 500 to "d", 400 to "cd", 100 to "c", 90 to "xc", 50 to "l",
            40 to "xl", 10 to "x", 9 to "ix", 5 to "v", 4 to "iv", 1 to "i",
        )

        fun formatNumber(value: Int, format: String): String = when (format) {
            "lowerLetter" -> letters(value)
            "upperLetter" -> letters(value).uppercase()
            "lowerRoman" -> roman(value)
            "upperRoman" -> roman(value).uppercase()
            "decimalZero" -> value.toString().padStart(2, '0')
            else -> value.toString()
        }

        /** Word repeats the letter after z: a, b, ..., z, aa, bb. */
        private fun letters(value: Int): String =
            if (value < 1) "" else ('a' + (value - 1) % 26).toString().repeat((value - 1) / 26 + 1)

        private fun roman(value: Int): String = buildString {
            var rest = value
            for ((number, symbol) in ROMAN) {
                while (rest >= number) {
                    append(symbol)
                    rest -= number
                }
            }
        }
    }
}
