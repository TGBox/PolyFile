package com.example.polyfile.data.document.parser

import com.example.polyfile.data.document.Sheet
import com.example.polyfile.data.document.SheetRow

/**
 * RFC 4180 parser that detects the delimiter (semicolon, comma, tab or pipe) on its own.
 */
internal object CsvParser {
    const val MAX_CELLS = 1_000_000
    const val MAX_COLUMNS = 256
    private const val DELIMITERS = ";,\t|"
    private const val SAMPLE_LINES = 20

    fun parse(source: String): Sheet {
        // Excel writes an optional first line such as "sep=;".
        val declared = Regex("^\"?sep=(.)\"?\\r?\\n", RegexOption.IGNORE_CASE).find(source)
        val text = if (declared != null) source.substring(declared.range.last + 1) else source
        val delimiter = declared?.groupValues?.get(1)?.first() ?: detectDelimiter(text)

        val rows = mutableListOf<SheetRow>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var cellCount = 0
        var truncated = false
        var index = 0

        fun endField() {
            if (row.size < MAX_COLUMNS) row.add(field.toString()) else truncated = true
            field.setLength(0)
            cellCount++
        }

        fun endRow() {
            endField()
            rows += SheetRow(rows.size + 1, if (row.size == 1 && row[0].isEmpty()) emptyList() else row)
            row = mutableListOf()
        }

        while (index < text.length) {
            val char = text[index]
            when {
                quoted && char == '"' && text.getOrNull(index + 1) == '"' -> {
                    field.append('"')
                    index++
                }
                quoted && char == '"' -> quoted = false
                quoted -> field.append(char)
                char == '"' && field.isEmpty() -> quoted = true
                char == delimiter -> endField()
                char == '\n' || char == '\r' -> {
                    if (char == '\r' && text.getOrNull(index + 1) == '\n') index++
                    endRow()
                    if (cellCount >= MAX_CELLS) {
                        truncated = truncated || index < text.length - 1
                        break
                    }
                }
                else -> field.append(char)
            }
            index++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return Sheet(name = "", rows = rows, isTruncated = truncated)
    }

    /** Picks the delimiter that occurs most evenly outside of quotes in the first lines. */
    private fun detectDelimiter(text: String): Char {
        val counts = DELIMITERS.associateWith { mutableListOf(0) }
        var quoted = false
        var lines = 0
        for (char in text) {
            when {
                char == '"' -> quoted = !quoted
                quoted -> Unit
                char == '\n' -> {
                    if (++lines >= SAMPLE_LINES) break
                    counts.values.forEach { it += 0 }
                }
                char in counts -> counts.getValue(char).let { it[it.lastIndex]++ }
            }
        }
        return DELIMITERS.maxByOrNull { delimiter ->
            val perLine = counts.getValue(delimiter).let { if (it.size > 1 && it.last() == 0) it.dropLast(1) else it }
            val first = perLine.first()
            if (first == 0) 0 else perLine.count { it == first } * 1000 + first
        } ?: ','
    }
}
