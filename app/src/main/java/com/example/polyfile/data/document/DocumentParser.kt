package com.example.polyfile.data.document

import com.example.polyfile.data.document.parser.CsvParser
import com.example.polyfile.data.document.parser.DocxParser
import com.example.polyfile.data.document.parser.EpubParser
import com.example.polyfile.data.document.parser.HtmlPage
import com.example.polyfile.data.document.parser.JsonFormatter
import com.example.polyfile.data.document.parser.MarkdownRenderer
import com.example.polyfile.data.document.parser.OdfParser
import com.example.polyfile.data.document.parser.PptxParser
import com.example.polyfile.data.document.parser.RtfParser
import com.example.polyfile.data.document.parser.TextDecoder
import com.example.polyfile.data.document.parser.XlsxParser
import java.io.File
import java.util.Locale

/**
 * Converts a local file into its display model. Free of Android dependencies.
 */
object DocumentParser {
    private const val MAX_TEXT_BYTES = 3 * 1024 * 1024
    private const val MAX_CSV_BYTES = 40 * 1024 * 1024

    fun parse(
        file: File,
        name: String,
        format: DocumentFormat,
        locale: Locale = Locale.getDefault(),
    ): DocumentContent = when (format) {
        DocumentFormat.PDF -> DocumentContent.Pdf
        DocumentFormat.DOCX -> DocxParser(file).parse()
        DocumentFormat.XLSX -> XlsxParser(file, locale).parse()
        DocumentFormat.PPTX -> PptxParser(file).parse()
        DocumentFormat.ODT, DocumentFormat.ODS, DocumentFormat.ODP -> OdfParser(file).parse(format)
        DocumentFormat.EPUB -> EpubParser(file).parse()
        DocumentFormat.IMAGE -> image(file, name)
        DocumentFormat.CSV -> {
            val (text, truncated) = TextDecoder.read(file, MAX_CSV_BYTES)
            val sheet = CsvParser.parse(text)
            DocumentContent.Table(listOf(sheet.copy(isTruncated = sheet.isTruncated || truncated)))
        }
        else -> text(file, format)
    }

    private fun text(file: File, format: DocumentFormat): DocumentContent.Web {
        val limit = if (format == DocumentFormat.RTF) MAX_CSV_BYTES else MAX_TEXT_BYTES
        val (text, truncated) = TextDecoder.read(file, limit)
        return when (format) {
            DocumentFormat.HTML -> DocumentContent.Web(text, isTruncated = truncated, isOwnPage = false)
            DocumentFormat.MARKDOWN ->
                DocumentContent.Web(HtmlPage.document(MarkdownRenderer.render(text)), isTruncated = truncated)
            DocumentFormat.JSON ->
                DocumentContent.Web(HtmlPage.document(JsonFormatter.format(text)), isTruncated = truncated)
            DocumentFormat.RTF ->
                DocumentContent.Web(HtmlPage.document(RtfParser(text).parse()), isTruncated = truncated)
            else -> DocumentContent.Web(HtmlPage.document(HtmlPage.plainText(text)), isTruncated = truncated)
        }
    }

    private fun image(file: File, name: String): DocumentContent.Web {
        val mimeType = HtmlPage.imageMimeType(name) ?: "image/*"
        return DocumentContent.Web(
            html = HtmlPage.document("<img class=\"full\" src=\"${HtmlPage.resourceUrl(0)}\" alt=\"\">"),
            resources = listOf(WebResource(mimeType) { file.readBytes() }),
        )
    }
}
