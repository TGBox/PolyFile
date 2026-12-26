package com.example.polyfile.data.document.parser

import com.example.polyfile.data.document.DocumentContent
import java.io.File
import org.w3c.dom.Element

/**
 * Converts Word documents to HTML: headings, text formatting, lists, tables, links, images and
 * footnotes. The page layout (columns, headers, exact positions) is deliberately not reproduced.
 */
internal class DocxParser(private val file: File) {
    private class Style(val name: String, val parent: String?, val properties: Element?)
    private class Cell(val element: Element, val column: Int, val span: Int, val merge: String?)

    private lateinit var zip: ZipPackage
    private lateinit var numbering: DocxNumbering
    private var styles: Map<String, Style> = emptyMap()
    private var defaultParagraphStyle: String? = null
    private var relations: Map<String, Relation> = emptyMap()
    private val noteIds = mutableListOf<Pair<String, String>>()

    fun parse(): DocumentContent.Web = ZipPackage(file).use { opened ->
        zip = opened
        val part = zip.relations("").values.firstOrNull { it.target.endsWith("document.xml") }?.target
            ?: "word/document.xml"
        val folder = part.substringBeforeLast('/', "")
        val body = zip.requireXml(part).child("body")
        zip.xml("$folder/styles.xml")?.let(::readStyles)
        numbering = DocxNumbering(zip.xml("$folder/numbering.xml"))
        relations = zip.relations(part)
        val content = body?.let(::blocks).orEmpty()
        DocumentContent.Web(HtmlPage.document(content + notes(folder)), zip.resources)
    }

    private fun readStyles(root: Element) {
        val elements = root.children("style")
        styles = elements.associate { style ->
            style.attr("styleId").orEmpty() to Style(
                name = style.child("name")?.attr("val").orEmpty().lowercase(),
                parent = style.child("basedOn")?.attr("val"),
                properties = style.child("pPr"),
            )
        }
        defaultParagraphStyle = elements
            .firstOrNull { it.attr("type") == "paragraph" && it.attr("default") in TRUE_VALUES }
            ?.attr("styleId")
    }

    private fun styleChain(styleId: String?): List<Style> =
        generateSequence(styles[styleId ?: defaultParagraphStyle]) { styles[it.parent] }.take(12).toList()

    private fun blocks(parent: Element): String = buildString {
        for (element in parent.elements()) {
            when (element.local) {
                "p" -> append(paragraph(element))
                "tbl" -> append(table(element))
                "sdt" -> element.child("sdtContent")?.let { append(blocks(it)) }
                "ins", "moveTo", "customXml" -> append(blocks(element))
                "AlternateContent" ->
                    (element.child("Choice") ?: element.child("Fallback"))?.let { append(blocks(it)) }
            }
        }
    }

    private fun paragraph(element: Element): String {
        val properties = element.child("pPr")
        val chain = styleChain(properties?.child("pStyle")?.attr("val"))
        val sources = listOfNotNull(properties) + chain.mapNotNull { it.properties }
        val heading = headingLevel(sources, chain)
        val text = inline(element, plainSize = heading == null)

        val css = buildString {
            when (sources.firstNotNullOfOrNull { it.child("jc") }?.attr("val")) {
                "center" -> append("text-align:center;")
                "right", "end" -> append("text-align:right;")
                "both" -> append("text-align:justify;")
            }
            val indent = sources.firstNotNullOfOrNull { source ->
                source.child("ind")?.let { it.attr("left") ?: it.attr("start") }
            }?.toFloatOrNull() ?: 0f
            val label = heading == null && hasList(sources)
            if (indent > 0 && !label) append("margin-left:${(indent / 240f).coerceAtMost(8f)}em;")
        }
        val style = if (css.isEmpty()) "" else " style=\"$css\""

        val label = listLabel(sources)
        return when {
            heading != null -> {
                val prefix = label?.let { HtmlPage.escape(it) + " " }.orEmpty()
                if (text.isBlank()) "" else "<h$heading$style>$prefix$text</h$heading>"
            }
            label != null -> {
                val level = listLevel(sources)
                "<div class=\"li\" style=\"margin-left:${level * 1.4f}em;$css\">" +
                    "<span class=\"n\">${HtmlPage.escape(label)}</span><div class=\"b\">$text</div></div>"
            }
            else -> "<div class=\"p\"$style>$text</div>"
        }
    }

    private fun headingLevel(sources: List<Element>, chain: List<Style>): Int? {
        val name = chain.firstOrNull()?.name
        if (name == "title") return 1
        val outline = sources.firstNotNullOfOrNull { it.child("outlineLvl")?.attr("val")?.toIntOrNull() }
        if (outline != null) return if (outline < 9) (outline + 1).coerceAtMost(6) else null
        return chain.firstNotNullOfOrNull { HEADING_NAME.matchEntire(it.name)?.groupValues?.get(1)?.toInt() }
            ?.coerceIn(1, 6)
    }

    private fun numberingProperties(sources: List<Element>): List<Element> =
        sources.mapNotNull { it.child("numPr") }

    private fun hasList(sources: List<Element>): Boolean = listId(sources) != null

    private fun listId(sources: List<Element>): String? =
        numberingProperties(sources).firstNotNullOfOrNull { it.child("numId")?.attr("val") }?.takeIf { it != "0" }

    private fun listLevel(sources: List<Element>): Int =
        numberingProperties(sources).firstNotNullOfOrNull { it.child("ilvl")?.attr("val")?.toIntOrNull() } ?: 0

    private fun listLabel(sources: List<Element>): String? =
        listId(sources)?.let { numbering.nextLabel(it, listLevel(sources)) }

    private fun inline(parent: Element, plainSize: Boolean): String = buildString {
        for (element in parent.elements()) {
            when (element.local) {
                "r" -> append(run(element, plainSize))
                "hyperlink" -> append(link(element, inline(element, plainSize)))
                "ins", "moveTo", "smartTag", "fldSimple", "customXml", "dir", "bdo" ->
                    append(inline(element, plainSize))
                "sdt" -> element.child("sdtContent")?.let { append(inline(it, plainSize)) }
                "bookmarkStart" -> element.attr("name")?.let {
                    append("<a id=\"").append(HtmlPage.escape(it)).append("\"></a>")
                }
                "oMath", "oMathPara" ->
                    element.descendants("t").forEach { append(HtmlPage.escape(it.textContent)) }
                "AlternateContent" -> append(alternate(element) { inline(it, plainSize) })
            }
        }
    }

    private fun link(element: Element, text: String): String {
        val target = element.relationAttr("id")?.let { relations[it]?.target }
            ?: element.attr("anchor")?.let { "#$it" }
            ?: return text
        return "<a href=\"${HtmlPage.escape(target)}\">$text</a>"
    }

    private fun run(element: Element, plainSize: Boolean): String {
        val properties = element.child("rPr")
        if (properties.isOn("vanish")) return ""
        val text = runContent(element)
        if (text.isEmpty() || properties == null) return text
        val css = runStyle(properties, plainSize)
        val styled = if (css.isEmpty()) text else "<span style=\"$css\">$text</span>"
        return when (properties.child("vertAlign")?.attr("val")) {
            "superscript" -> "<sup>$styled</sup>"
            "subscript" -> "<sub>$styled</sub>"
            else -> styled
        }
    }

    private fun runContent(parent: Element): String = buildString {
        for (element in parent.elements()) {
            when (element.local) {
                "t" -> append(HtmlPage.escape(element.textContent))
                "tab" -> append("&emsp;")
                "br", "cr" -> append("<br>")
                "noBreakHyphen" -> append("&#8209;")
                // Symbol fonts are not available, so a neutral bullet stands in for the glyph.
                "sym" -> append("•")
                "drawing", "pict", "object" -> append(graphic(element))
                "footnoteReference" -> append(noteReference("footnote", element))
                "endnoteReference" -> append(noteReference("endnote", element))
                "AlternateContent" -> append(alternate(element, ::runContent))
            }
        }
    }

    private fun alternate(element: Element, render: (Element) -> String): String =
        element.child("Choice")?.let(render)?.takeIf { it.isNotEmpty() }
            ?: element.child("Fallback")?.let(render).orEmpty()

    private fun runStyle(properties: Element, plainSize: Boolean): String = buildString {
        if (properties.isOn("b")) append("font-weight:bold;")
        if (properties.child("b")?.attr("val") in FALSE_VALUES) append("font-weight:normal;")
        if (properties.isOn("i")) append("font-style:italic;")
        val lines = listOfNotNull(
            "underline".takeIf { (properties.child("u")?.attr("val") ?: "none") != "none" },
            "line-through".takeIf { properties.isOn("strike") || properties.isOn("dstrike") },
        )
        if (lines.isNotEmpty()) append("text-decoration:${lines.joinToString(" ")};")
        if (properties.isOn("caps")) append("text-transform:uppercase;")
        if (properties.isOn("smallCaps")) append("font-variant:small-caps;")
        properties.child("color")?.attr("val")?.takeIf { HtmlPage.isHexColor(it) && it != "000000" }
            ?.let { append(HtmlPage.colorStyle(it)) }
        val background = properties.child("highlight")?.attr("val")?.let { HIGHLIGHTS[it] }
            ?: properties.child("shd")?.attr("fill")?.takeIf(HtmlPage::isHexColor)?.let { "#$it" }
        background?.let { append("--g:$it;") }
        val size = properties.child("sz")?.attr("val")?.toFloatOrNull()
        if (plainSize && size != null && size != DEFAULT_SIZE) {
            append("font-size:${(size / DEFAULT_SIZE).coerceIn(0.7f, 2.2f)}em;")
        }
    }

    private fun Element?.isOn(name: String): Boolean =
        this?.child(name)?.let { it.attr("val") !in FALSE_VALUES } ?: false

    private fun graphic(element: Element): String = buildString {
        val width = element.descendants("extent").firstOrNull()?.attr("cx")?.toLongOrNull()?.div(EMU_PER_PIXEL)
        val alt = element.descendants("docPr").firstOrNull()?.attr("descr").orEmpty()
        val ids = element.descendants("blip").mapNotNull { it.relationAttr("embed") } +
            element.descendants("imagedata").mapNotNull { it.relationAttr("id") }
        for (id in ids.distinct()) {
            val url = relations[id]?.takeIf { !it.isExternal }?.let { zip.imageUrl(it.target) } ?: continue
            val size = if (width != null && width > 0) " style=\"width:${width}px\"" else ""
            append("<img src=\"$url\" alt=\"${HtmlPage.escape(alt)}\"$size>")
        }
        element.descendants("txbxContent").firstOrNull()?.let { append("<div>${blocks(it)}</div>") }
    }

    private fun noteReference(kind: String, element: Element): String {
        val id = element.attr("id") ?: return ""
        noteIds += kind to id
        val number = noteIds.size
        return "<sup><a id=\"ref$number\" href=\"#note$number\">$number</a></sup>"
    }

    private fun notes(folder: String): String {
        if (noteIds.isEmpty()) return ""
        val parts = noteIds.map { it.first }.distinct().associateWith { kind ->
            zip.xml("$folder/${kind}s.xml")?.children(kind).orEmpty().associateBy { it.attr("id") }
        }
        val items = noteIds.toList().mapIndexed { index, (kind, id) ->
            val number = index + 1
            val text = parts[kind]?.get(id)?.let(::blocks).orEmpty()
            "<div class=\"li\" id=\"note$number\"><a class=\"n\" href=\"#ref$number\">$number</a>" +
                "<div class=\"b\">$text</div></div>"
        }
        return "<hr><div class=\"notes\">${items.joinToString("")}</div>"
    }

    private fun table(element: Element): String {
        val rows = rows(element).map(::cells)
        return buildString {
            append("<div class=\"scroll\"><table>")
            rows.forEachIndexed { rowIndex, cells ->
                append("<tr>")
                for (cell in cells) {
                    if (cell.merge == "continue") continue
                    append("<td")
                    if (cell.span > 1) append(" colspan=\"${cell.span}\"")
                    if (cell.merge == "restart") {
                        val height = 1 + rows.drop(rowIndex + 1).takeWhile { below ->
                            below.any { it.column == cell.column && it.merge == "continue" }
                        }.size
                        append(" rowspan=\"$height\"")
                    }
                    cell.element.child("tcPr")?.child("shd")?.attr("fill")?.takeIf(HtmlPage::isHexColor)
                        ?.takeIf { !it.equals("FFFFFF", ignoreCase = true) }
                        ?.let { append(" style=\"--g:#$it\"") }
                    append(">").append(blocks(cell.element)).append("</td>")
                }
                append("</tr>")
            }
            append("</table></div>")
        }
    }

    private fun rows(parent: Element): List<Element> = unwrap(parent, "tr")

    private fun cells(row: Element): List<Cell> {
        var column = row.child("trPr")?.child("gridBefore")?.attr("val")?.toIntOrNull() ?: 0
        return unwrap(row, "tc").map { element ->
            val properties = element.child("tcPr")
            val span = properties?.child("gridSpan")?.attr("val")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val merge = properties?.child("vMerge")?.let { it.attr("val") ?: "continue" }
            Cell(element, column, span, merge).also { column += span }
        }
    }

    /** Finds rows or cells, also inside content controls and tracked insertions. */
    private fun unwrap(parent: Element, name: String): List<Element> = parent.elements().flatMap { element ->
        when (element.local) {
            name -> listOf(element)
            "sdt", "sdtContent", "ins", "customXml" -> unwrap(element, name)
            else -> emptyList()
        }
    }

    private companion object {
        const val DEFAULT_SIZE = 22f
        const val EMU_PER_PIXEL = 9525L
        val HEADING_NAME = Regex("heading ([1-9])")
        val FALSE_VALUES = setOf("0", "false", "off")
        val TRUE_VALUES = setOf("1", "true", "on")
        val HIGHLIGHTS = mapOf(
            "yellow" to "#ffff66", "green" to "#8ef58e", "cyan" to "#9ff5f5", "magenta" to "#f7a8f7",
            "blue" to "#a9c1ff", "red" to "#ffabab", "darkYellow" to "#d6c25a", "lightGray" to "#d3d3d3",
            "darkGray" to "#a9a9a9", "darkGreen" to "#8fc98f", "darkCyan" to "#8cc9c9",
            "darkRed" to "#d99a9a", "darkMagenta" to "#cf9acf", "darkBlue" to "#9aa6d9",
        )
    }
}
