package com.example.polyfile.data.document.parser

import com.example.polyfile.data.document.DocumentContent
import com.example.polyfile.data.document.DocumentError
import com.example.polyfile.data.document.DocumentException
import com.example.polyfile.data.document.DocumentFormat
import com.example.polyfile.data.document.Sheet
import com.example.polyfile.data.document.SheetRow
import java.io.File
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * Reads OpenDocument text, spreadsheet and presentation files, as written by LibreOffice.
 */
internal class OdfParser(private val file: File) {
    private lateinit var zip: ZipPackage
    private val styles = mutableMapOf<String, Element>()
    private val orderedLists = mutableSetOf<String>()
    private val notes = mutableListOf<String>()

    fun parse(format: DocumentFormat): DocumentContent = ZipPackage(file).use { opened ->
        zip = opened
        val isEncrypted = zip.xml("META-INF/manifest.xml")?.descendants("encryption-data")?.isNotEmpty()
        if (isEncrypted == true) throw DocumentException(DocumentError.PROTECTED)
        val root = zip.requireXml("content.xml")
        val body = root.child("body") ?: throw DocumentException(DocumentError.DAMAGED)
        when (format) {
            DocumentFormat.ODS -> DocumentContent.Table(body.child("spreadsheet")?.children("table").orEmpty().map(::sheet))
            DocumentFormat.ODP -> {
                readStyles(root)
                val slides = body.child("presentation")?.children("page").orEmpty()
                val html = slides.mapIndexed { index, page ->
                    "<section class=\"slide\"><div class=\"no\">${index + 1}</div>${slide(page)}</section>"
                }
                DocumentContent.Web(HtmlPage.document(html.joinToString("")), zip.resources)
            }
            else -> {
                readStyles(root)
                val html = body.child("text")?.let(::blocks).orEmpty()
                val footer = if (notes.isEmpty()) "" else "<hr><div class=\"notes\">${notes.joinToString("")}</div>"
                DocumentContent.Web(HtmlPage.document(html + footer), zip.resources)
            }
        }
    }

    private fun readStyles(content: Element) {
        for (root in listOfNotNull(zip.xml("styles.xml"), content)) {
            val groups = listOfNotNull(root.child("styles"), root.child("automatic-styles"))
            for (element in groups.flatMap { it.elements() }) {
                val name = element.attr("name") ?: continue
                when (element.local) {
                    "style" -> styles[name] = element
                    "list-style" -> {
                        val isOrdered = element.elements().firstOrNull()?.local == "list-level-style-number"
                        if (isOrdered) orderedLists += name else orderedLists -= name
                    }
                }
            }
        }
    }

    private fun css(styleName: String?): String {
        val chain = generateSequence(styles[styleName]) { styles[it.attr("parent-style-name")] }.take(12).toList()
        fun value(group: String, name: String): String? =
            chain.firstNotNullOfOrNull { it.child(group)?.attr(name) }
        return buildString {
            if (value("text-properties", "font-weight") == "bold") append("font-weight:bold;")
            if (value("text-properties", "font-style") == "italic") append("font-style:italic;")
            val lines = listOfNotNull(
                "underline".takeIf { (value("text-properties", "text-underline-style") ?: "none") != "none" },
                "line-through".takeIf { (value("text-properties", "text-line-through-style") ?: "none") != "none" },
            )
            if (lines.isNotEmpty()) append("text-decoration:${lines.joinToString(" ")};")
            value("text-properties", "color")?.removePrefix("#")
                ?.takeIf { HtmlPage.isHexColor(it) && it != "000000" }?.let { append(HtmlPage.colorStyle(it)) }
            value("text-properties", "background-color")?.takeIf { HtmlPage.isHexColor(it.removePrefix("#")) }
                ?.let { append("--g:$it;") }
            val position = value("text-properties", "text-position").orEmpty()
            if (position.startsWith("super")) append("vertical-align:super;font-size:.75em;")
            if (position.startsWith("sub")) append("vertical-align:sub;font-size:.75em;")
            when (value("paragraph-properties", "text-align")) {
                "center" -> append("text-align:center;")
                "end", "right" -> append("text-align:right;")
                "justify" -> append("text-align:justify;")
            }
        }
    }

    private fun styleAttribute(css: String): String = if (css.isEmpty()) "" else " style=\"$css\""

    private fun blocks(parent: Element, listStyle: String? = null): String = buildString {
        for (element in parent.elements()) {
            when (element.local) {
                "h" -> {
                    val level = (element.attr("outline-level")?.toIntOrNull() ?: 1).coerceIn(1, 6)
                    append("<h$level>${inline(element)}</h$level>")
                }
                "p" -> {
                    val styleName = element.attr("style-name")
                    val isTitle = styleName == "Title" || styles[styleName]?.attr("parent-style-name") == "Title"
                    if (isTitle) {
                        append("<h1>${inline(element)}</h1>")
                    } else {
                        append("<div class=\"p\"${styleAttribute(css(styleName))}>${inline(element)}</div>")
                    }
                }
                "list" -> {
                    val name = element.attr("style-name") ?: listStyle
                    val tag = if (name in orderedLists) "ol" else "ul"
                    append("<$tag>")
                    for (item in element.elements()) append("<li>${blocks(item, name)}</li>")
                    append("</$tag>")
                }
                "table" -> append(table(element))
                "frame" -> append(frame(element))
                "section", "index-body", "index-title", "table-of-content", "alphabetical-index",
                "illustration-index", "table-index", "bibliography", "numbered-paragraph",
                -> append(blocks(element, listStyle))
            }
        }
    }

    private fun inline(parent: Element): String = buildString {
        for (node in parent.nodes()) {
            when {
                node.nodeType == Node.TEXT_NODE -> append(HtmlPage.escape(node.nodeValue.replace(SPACES, " ")))
                node is Element -> append(inlineElement(node))
            }
        }
    }

    private fun inlineElement(element: Element): String = when (element.local) {
        "span" -> {
            val css = css(element.attr("style-name"))
            if (css.isEmpty()) inline(element) else "<span style=\"$css\">${inline(element)}</span>"
        }
        "a" -> "<a href=\"${HtmlPage.escape(element.attr("href").orEmpty())}\">${inline(element)}</a>"
        "s" -> "&nbsp;".repeat((element.attr("c")?.toIntOrNull() ?: 1).coerceIn(1, 200))
        "tab" -> "&emsp;"
        "line-break" -> "<br>"
        "bookmark", "bookmark-start" -> "<a id=\"${HtmlPage.escape(element.attr("name").orEmpty())}\"></a>"
        "note" -> note(element)
        "frame" -> frame(element)
        "annotation", "annotation-end", "tracked-changes" -> ""
        else -> inline(element)
    }

    private fun note(element: Element): String {
        val number = notes.size + 1
        notes += ""
        val text = element.child("note-body")?.let { blocks(it) }.orEmpty()
        notes[number - 1] = "<div class=\"li\" id=\"note$number\"><a class=\"n\" href=\"#ref$number\">$number</a>" +
            "<div class=\"b\">$text</div></div>"
        return "<sup><a id=\"ref$number\" href=\"#note$number\">$number</a></sup>"
    }

    private fun frame(element: Element): String {
        // A frame may offer the same picture in several formats, best one first.
        val url = element.children("image").firstNotNullOfOrNull { image ->
            image.attr("href")?.let { zip.imageUrl(ZipPackage.resolvePath("", it)) }
        }
        if (url != null) return "<img src=\"$url\" alt=\"\">"
        element.child("table")?.let { return table(it) }
        return element.child("text-box")?.let { "<div>${blocks(it)}</div>" }.orEmpty()
    }

    private fun slide(parent: Element): String = buildString {
        for (element in parent.elements()) {
            when (element.local) {
                "frame" -> {
                    val box = element.child("text-box")
                    if (box != null && element.attr("class") == "title") {
                        append("<h2>${box.elements().joinToString("<br>") { inline(it) }}</h2>")
                    } else {
                        append(frame(element))
                    }
                }
                "g" -> append(slide(element))
                "custom-shape", "rect", "ellipse" -> append(blocks(element))
            }
        }
    }

    private fun tableRows(parent: Element): List<Element> = parent.elements().flatMap { element ->
        when (element.local) {
            "table-row" -> listOf(element)
            "table-header-rows", "table-rows", "table-row-group" -> tableRows(element)
            else -> emptyList()
        }
    }

    private fun table(element: Element): String = buildString {
        append("<div class=\"scroll\"><table>")
        for (row in tableRows(element)) {
            append("<tr>")
            for (cell in row.children("table-cell")) {
                append("<td")
                cell.attr("number-columns-spanned")?.toIntOrNull()?.let { append(" colspan=\"$it\"") }
                cell.attr("number-rows-spanned")?.toIntOrNull()?.let { append(" rowspan=\"$it\"") }
                append(">").append(blocks(cell)).append("</td>")
            }
            append("</tr>")
        }
        append("</table></div>")
    }

    private fun sheet(table: Element): Sheet {
        val rows = mutableListOf<SheetRow>()
        var number = 1
        var cellCount = 0
        var truncated = false
        for (row in tableRows(table)) {
            val repeat = row.attr("number-rows-repeated")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val cells = mutableListOf<String>()
            var pendingEmpty = 0
            for (cell in row.elements()) {
                val text = cell.children("p").joinToString("\n", transform = ::cellText)
                val columns = cell.attr("number-columns-repeated")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                if (text.isEmpty()) {
                    pendingEmpty = minOf(pendingEmpty + columns, CsvParser.MAX_COLUMNS)
                    continue
                }
                repeat(pendingEmpty) { cells += "" }
                pendingEmpty = 0
                repeat(minOf(columns, CsvParser.MAX_COLUMNS)) { cells += text }
            }
            val visible = cells.take(CsvParser.MAX_COLUMNS)
            truncated = truncated || visible.size < cells.size
            // Long runs of repeated empty rows only fill the sheet up to its maximum size.
            val copies = if (visible.isEmpty() && repeat > MAX_EMPTY_ROWS) 0 else repeat
            for (copy in 0 until copies) {
                if (cellCount > CsvParser.MAX_CELLS) break
                rows += SheetRow(number + copy, visible)
                cellCount += visible.size + 1
            }
            number += repeat
            if (cellCount > CsvParser.MAX_CELLS) {
                truncated = true
                break
            }
        }
        while (rows.lastOrNull()?.cells?.isEmpty() == true) rows.removeAt(rows.lastIndex)
        return Sheet(table.attr("name").orEmpty(), rows, truncated)
    }

    private fun cellText(paragraph: Element): String = buildString {
        for (node in paragraph.nodes()) {
            when {
                node.nodeType == Node.TEXT_NODE -> append(node.nodeValue)
                node is Element && node.local == "s" -> append(" ")
                node is Element && node.local == "line-break" -> append("\n")
                node is Element && node.local != "annotation" -> append(cellText(node))
            }
        }
    }

    private companion object {
        const val MAX_EMPTY_ROWS = 100
        val SPACES = Regex("\\s+")
    }
}
