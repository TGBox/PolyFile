package com.example.polyfile.data.document.parser

import com.example.polyfile.data.document.DocumentContent
import com.example.polyfile.data.document.Sheet
import com.example.polyfile.data.document.SheetRow
import java.io.File
import java.util.Locale
import org.xml.sax.Attributes
import org.xml.sax.SAXException

/** Reads the visible sheets of an Excel workbook with the values that were last calculated. */
internal class XlsxParser(private val file: File, private val locale: Locale) {
    private class CellFormat(val id: Int, val code: String?)

    fun parse(): DocumentContent.Table = ZipPackage(file).use { zip ->
        val part = zip.relations("").values.firstOrNull { it.target.endsWith("workbook.xml") }?.target
            ?: "xl/workbook.xml"
        val folder = part.substringBeforeLast('/', "")
        val workbook = zip.requireXml(part)
        val relations = zip.relations(part)
        val strings = zip.read("$folder/sharedStrings.xml")?.let(::readSharedStrings).orEmpty()
        val formats = readFormats(zip, "$folder/styles.xml")
        val numberFormat = XlsxNumberFormat(
            locale,
            uses1904Dates = workbook.child("workbookPr")?.attr("date1904") in setOf("1", "true"),
        )

        val all = workbook.child("sheets")?.children("sheet").orEmpty()
        val visible = all.filter { (it.attr("state") ?: "visible") == "visible" }.ifEmpty { all }
        val sheets = visible.mapNotNull { sheet ->
            val target = relations[sheet.relationAttr("id")]?.target ?: return@mapNotNull null
            // Chart sheets have no cells and are left out.
            if ("chartsheets" in target) return@mapNotNull null
            val handler = SheetHandler(strings) { raw, style ->
                val format = formats.getOrNull(style)
                numberFormat.format(raw, format?.id ?: 0, format?.code)
            }
            zip.read(target)?.let { bytes ->
                try {
                    parseSax(bytes, handler)
                } catch (_: LimitReachedException) {
                    handler.isTruncated = true
                }
            }
            Sheet(sheet.attr("name").orEmpty(), handler.rows, handler.isTruncated)
        }
        DocumentContent.Table(sheets)
    }

    private fun readFormats(zip: ZipPackage, path: String): List<CellFormat> {
        val root = zip.xml(path) ?: return emptyList()
        val codes = root.child("numFmts")?.children("numFmt").orEmpty()
            .associate { it.attr("numFmtId") to it.attr("formatCode") }
        return root.child("cellXfs")?.children("xf").orEmpty().map { xf ->
            val id = xf.attr("numFmtId")
            CellFormat(id?.toIntOrNull() ?: 0, codes[id])
        }
    }

    private fun readSharedStrings(bytes: ByteArray): List<String> {
        val strings = mutableListOf<String>()
        parseSax(
            bytes,
            object : LocalSaxHandler() {
                private val text = StringBuilder()
                private var isText = false
                private var phoneticDepth = 0

                override fun startElement(uri: String?, name: String, qName: String?, attributes: Attributes) {
                    when (name) {
                        "si" -> text.setLength(0)
                        "rPh" -> phoneticDepth++
                        "t" -> isText = phoneticDepth == 0
                    }
                }

                override fun endElement(uri: String?, name: String, qName: String?) {
                    when (name) {
                        "si" -> strings += text.toString()
                        "rPh" -> phoneticDepth--
                        "t" -> isText = false
                    }
                }

                override fun characters(chars: CharArray, start: Int, length: Int) {
                    if (isText) text.append(chars, start, length)
                }
            },
        )
        return strings
    }

    private class LimitReachedException : SAXException()

    private class SheetHandler(
        private val strings: List<String>,
        private val formatNumber: (String, Int) -> String,
    ) : LocalSaxHandler() {
        val rows = mutableListOf<SheetRow>()
        var isTruncated = false

        private val text = StringBuilder()
        private var cells = mutableListOf<String>()
        private var rowNumber = 0
        private var column = -1
        private var type = "n"
        private var style = 0
        private var isValue = false
        private var cellCount = 0

        override fun startElement(uri: String?, name: String, qName: String?, attributes: Attributes) {
            when (name) {
                "row" -> {
                    rowNumber = attributes.getValue("r")?.toIntOrNull() ?: (rowNumber + 1)
                    cells = mutableListOf()
                    column = -1
                }
                "c" -> {
                    column = attributes.getValue("r")?.let(::columnIndex) ?: (column + 1)
                    type = attributes.getValue("t") ?: "n"
                    style = attributes.getValue("s")?.toIntOrNull() ?: 0
                    text.setLength(0)
                }
                "v", "t" -> isValue = true
            }
        }

        override fun endElement(uri: String?, name: String, qName: String?) {
            when (name) {
                "v", "t" -> isValue = false
                "c" -> endCell()
                "row" -> endRow()
            }
        }

        override fun characters(chars: CharArray, start: Int, length: Int) {
            if (isValue) text.append(chars, start, length)
        }

        private fun endCell() {
            val raw = text.toString()
            if (raw.isEmpty()) return
            if (column >= CsvParser.MAX_COLUMNS) {
                isTruncated = true
                return
            }
            while (cells.size < column) cells.add("")
            cells.add(
                when (type) {
                    "s" -> raw.trim().toIntOrNull()?.let(strings::getOrNull).orEmpty()
                    "b" -> if (raw.trim() == "1") "WAHR" else "FALSCH"
                    "n" -> formatNumber(raw.trim(), style)
                    else -> raw
                },
            )
        }

        private fun endRow() {
            val previous = rows.lastOrNull()?.number ?: 0
            // Keep small gaps as empty rows, but do not fill up huge ones.
            if (rowNumber - previous - 1 in 1..MAX_EMPTY_ROWS && cells.isNotEmpty()) {
                for (number in previous + 1 until rowNumber) rows += SheetRow(number, emptyList())
            }
            if (cells.isNotEmpty()) rows += SheetRow(rowNumber, cells)
            cellCount += cells.size + 1
            if (cellCount > CsvParser.MAX_CELLS) throw LimitReachedException()
        }

        private fun columnIndex(reference: String): Int =
            reference.takeWhile { it.isLetter() }.fold(0) { sum, char -> sum * 26 + (char.uppercaseChar() - 'A' + 1) } - 1
    }

    private companion object {
        const val MAX_EMPTY_ROWS = 100
    }
}
