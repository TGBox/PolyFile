package com.example.polyfile.data.document.parser

import com.example.polyfile.data.document.DocumentContent
import java.io.File
import org.w3c.dom.Element

/**
 * Converts presentations into one readable card per slide with its text, tables and images.
 */
internal class PptxParser(private val file: File) {
    private lateinit var zip: ZipPackage
    private var relations: Map<String, Relation> = emptyMap()

    fun parse(): DocumentContent.Web = ZipPackage(file).use { opened ->
        zip = opened
        val slides = zip.relations(PRESENTATION)
        val body = zip.requireXml(PRESENTATION).child("sldIdLst")?.children("sldId").orEmpty()
            .mapNotNull { slides[it.relationAttr("id")]?.target }
            .mapIndexed { index, part ->
                relations = zip.relations(part)
                val tree = zip.xml(part)?.child("cSld")?.child("spTree")
                "<section class=\"slide\"><div class=\"no\">${index + 1}</div>${tree?.let(::shapes).orEmpty()}</section>"
            }
        DocumentContent.Web(HtmlPage.document(body.joinToString("")), zip.resources)
    }

    private fun shapes(parent: Element): String = buildString {
        for (element in parent.elements()) {
            when (element.local) {
                "sp" -> append(shape(element))
                "grpSp" -> append(shapes(element))
                "pic" -> append(image(element))
                "graphicFrame" -> element.descendants("tbl").firstOrNull()?.let { append(table(it)) }
                "AlternateContent" ->
                    (element.child("Fallback") ?: element.child("Choice"))?.let { append(shapes(it)) }
            }
        }
    }

    private fun shape(element: Element): String {
        val placeholder = element.child("nvSpPr")?.child("nvPr")?.child("ph")
        val type = placeholder?.attr("type")
        if (type in IGNORED_PLACEHOLDERS) return ""
        val paragraphs = element.child("txBody")?.children("p").orEmpty()
        if (type == "title" || type == "ctrTitle") {
            val title = paragraphs.map(::text).filter { it.isNotBlank() }.joinToString("<br>")
            return if (title.isEmpty()) "" else "<h2>$title</h2>"
        }
        val isList = placeholder != null && type != "subTitle"
        return paragraphs.joinToString("") { paragraph(it, isList) }
    }

    private fun paragraph(element: Element, isList: Boolean): String {
        val text = text(element)
        if (text.isBlank()) return ""
        val properties = element.child("pPr")
        val level = properties?.attr("lvl")?.toIntOrNull() ?: 0
        val hasBullet = properties?.child("buNone") == null &&
            (isList || properties?.child("buChar") != null || properties?.child("buAutoNum") != null)
        val indent = "margin-left:${level * 1.4f}em"
        return if (hasBullet) {
            "<div class=\"li\" style=\"$indent\"><span class=\"n\">•</span><div class=\"b\">$text</div></div>"
        } else {
            "<div class=\"p\" style=\"$indent\">$text</div>"
        }
    }

    private fun text(paragraph: Element): String = buildString {
        for (element in paragraph.elements()) {
            when (element.local) {
                "br" -> append("<br>")
                "r", "fld" -> append(run(element))
            }
        }
    }

    private fun run(element: Element): String {
        val properties = element.child("rPr")
        val text = HtmlPage.escape(element.child("t")?.textContent.orEmpty())
        val css = buildString {
            if (properties?.attr("b") == "1") append("font-weight:bold;")
            if (properties?.attr("i") == "1") append("font-style:italic;")
            if ((properties?.attr("u") ?: "none") != "none") append("text-decoration:underline;")
        }
        val styled = if (css.isEmpty()) text else "<span style=\"$css\">$text</span>"
        val target = properties?.child("hlinkClick")?.relationAttr("id")?.let { relations[it] }
        return if (target?.isExternal == true) {
            "<a href=\"${HtmlPage.escape(target.target)}\">$styled</a>"
        } else {
            styled
        }
    }

    private fun image(element: Element): String {
        val id = element.descendants("blip").firstOrNull()?.relationAttr("embed")
        val url = relations[id]?.takeIf { !it.isExternal }?.let { zip.imageUrl(it.target) } ?: return ""
        val alt = element.child("nvPicPr")?.child("cNvPr")?.attr("descr").orEmpty()
        return "<div class=\"p\"><img src=\"$url\" alt=\"${HtmlPage.escape(alt)}\"></div>"
    }

    private fun table(element: Element): String = buildString {
        append("<div class=\"scroll\"><table>")
        for (row in element.children("tr")) {
            append("<tr>")
            for (cell in row.children("tc")) {
                if (cell.attr("hMerge") == "1" || cell.attr("vMerge") == "1") continue
                append("<td")
                cell.attr("gridSpan")?.toIntOrNull()?.let { append(" colspan=\"$it\"") }
                cell.attr("rowSpan")?.toIntOrNull()?.let { append(" rowspan=\"$it\"") }
                append(">")
                append(cell.child("txBody")?.children("p").orEmpty().joinToString("<br>", transform = ::text))
                append("</td>")
            }
            append("</tr>")
        }
        append("</table></div>")
    }

    private companion object {
        const val PRESENTATION = "ppt/presentation.xml"
        val IGNORED_PLACEHOLDERS = setOf("sldNum", "dt", "ftr", "hdr")
    }
}
