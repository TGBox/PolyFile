package com.example.polyfile

import com.example.polyfile.data.document.DocumentContent
import com.example.polyfile.data.document.DocumentError
import com.example.polyfile.data.document.DocumentException
import com.example.polyfile.data.document.DocumentFormat
import com.example.polyfile.data.document.DocumentParser
import com.example.polyfile.data.document.parser.XlsxNumberFormat
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Tests the ZIP based formats and format detection with minimal hand-written documents. */
class PackageFormatsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val word = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""
    private val relationsNamespace = "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\""

    private fun zip(vararg entries: Pair<String, String>): File = folder.newFile().apply {
        ZipOutputStream(outputStream()).use { zip ->
            for ((name, text) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
            }
        }
    }

    private fun html(file: File, format: DocumentFormat): String =
        (DocumentParser.parse(file, "test", format) as DocumentContent.Web).html.substringAfter("<body>")

    private fun docx(body: String, vararg parts: Pair<String, String>): String = html(
        zip("word/document.xml" to "<w:document $word $relationsNamespace><w:body>$body</w:body></w:document>", *parts),
        DocumentFormat.DOCX,
    )

    @Test
    fun docx_rendersHeadingFormattingAndEscapesText() {
        val html = docx(
            "<w:p><w:pPr><w:pStyle w:val=\"berschrift1\"/></w:pPr><w:r><w:t>Titel</w:t></w:r></w:p>" +
                "<w:p><w:r><w:rPr><w:b/></w:rPr><w:t>a &lt; b</w:t></w:r><w:del><w:r><w:delText>alt</w:delText></w:r></w:del></w:p>",
            "word/styles.xml" to "<w:styles $word><w:style w:type=\"paragraph\" w:styleId=\"berschrift1\">" +
                "<w:name w:val=\"heading 1\"/></w:style></w:styles>",
        )
        assertTrue(html, html.contains("<h1>Titel</h1>"))
        assertTrue(html, html.contains("<span style=\"font-weight:bold;\">a &lt; b</span>"))
        assertFalse(html, html.contains("alt"))
    }

    @Test
    fun docx_numbersNestedLists() {
        fun item(level: Int) = "<w:p><w:pPr><w:numPr><w:ilvl w:val=\"$level\"/><w:numId w:val=\"1\"/></w:numPr></w:pPr></w:p>"
        val html = docx(
            item(0) + item(1) + item(1) + item(0) + item(1),
            "word/numbering.xml" to "<w:numbering $word><w:abstractNum w:abstractNumId=\"0\">" +
                "<w:lvl w:ilvl=\"0\"><w:start w:val=\"1\"/><w:numFmt w:val=\"decimal\"/><w:lvlText w:val=\"%1.\"/></w:lvl>" +
                "<w:lvl w:ilvl=\"1\"><w:start w:val=\"1\"/><w:numFmt w:val=\"lowerLetter\"/><w:lvlText w:val=\"%1.%2)\"/></w:lvl>" +
                "</w:abstractNum><w:num w:numId=\"1\"><w:abstractNumId w:val=\"0\"/></w:num></w:numbering>",
        )
        val labels = Regex("class=\"n\">([^<]+)").findAll(html).map { it.groupValues[1] }.toList()
        assertEquals(listOf("1.", "1.a)", "1.b)", "2.", "2.a)"), labels)
    }

    @Test
    fun docx_mergesTableCells() {
        fun cell(text: String, properties: String = "") =
            "<w:tc><w:tcPr>$properties</w:tcPr><w:p><w:r><w:t>$text</w:t></w:r></w:p></w:tc>"
        val html = docx(
            "<w:tbl><w:tr>${cell("A", "<w:vMerge w:val=\"restart\"/>")}${cell("B")}</w:tr>" +
                "<w:tr>${cell("", "<w:vMerge/>")}${cell("C")}</w:tr>" +
                "<w:tr>${cell("D", "<w:gridSpan w:val=\"2\"/>")}</w:tr></w:tbl>",
        )
        assertTrue(html, html.contains("<td rowspan=\"2\">"))
        assertTrue(html, html.contains("<td colspan=\"2\">"))
        assertEquals(4, Regex("<td").findAll(html).count())
    }

    @Test
    fun xlsx_readsSharedStringsGapsAndFormats() {
        val main = "xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\""
        val file = zip(
            "xl/workbook.xml" to "<workbook $main $relationsNamespace><sheets>" +
                "<sheet name=\"Kasse\" sheetId=\"1\" r:id=\"rId1\"/>" +
                "<sheet name=\"Intern\" sheetId=\"2\" state=\"hidden\" r:id=\"rId1\"/></sheets></workbook>",
            "xl/_rels/workbook.xml.rels" to "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Target=\"worksheets/sheet1.xml\"/></Relationships>",
            "xl/sharedStrings.xml" to "<sst $main><si><r><t>Hal</t></r><r><t>lo</t></r></si></sst>",
            "xl/styles.xml" to "<styleSheet $main><cellXfs><xf numFmtId=\"0\"/><xf numFmtId=\"14\"/></cellXfs></styleSheet>",
            "xl/worksheets/sheet1.xml" to "<worksheet $main><sheetData><row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c>" +
                "<c r=\"C1\" s=\"1\"><v>46022</v></c></row><row r=\"3\"><c r=\"B3\"><f>1+1</f><v>2.5</v></c></row></sheetData></worksheet>",
        )
        val table = DocumentParser.parse(file, "a.xlsx", DocumentFormat.XLSX, Locale.GERMANY) as DocumentContent.Table
        val sheet = table.sheets.single()
        assertEquals("Kasse", sheet.name)
        assertEquals(listOf(listOf("Hallo", "", "31.12.2025"), emptyList(), listOf("", "2,5")), sheet.rows.map { it.cells })
        assertEquals(listOf(1, 2, 3), sheet.rows.map { it.number })
    }

    @Test
    fun xlsx_formatsNumbersLikeExcel() {
        val format = XlsxNumberFormat(Locale.GERMANY, uses1904Dates = false)
        assertEquals("0,3", format.format("0.30000000000000004", 0, null))
        assertEquals("1.234,50", format.format("1234.5", 4, null))
        assertEquals("19 %", format.format("0.19", 9, null))
        assertEquals("1.234,50 €", format.format("1234.5", 164, "#,##0.00\\ [\$€-407]"))
        assertEquals("1.234,50 €", format.format("1234.5", 164, "#,##0.00\\ \"€\";[Red]\\-#,##0.00\\ \"€\""))
        assertEquals("01.01.1900", format.format("1", 14, null))
        assertEquals("12:30", format.format("0.520833333333333", 20, null))
        assertEquals("30:00:00", format.format("1.25", 46, null))
        assertEquals("007", format.format("7", 164, "000"))
        assertEquals("kein", format.format("kein", 14, null))
    }

    @Test
    fun odt_rendersStylesListsAndLinks() {
        val html = html(
            zip(
                "content.xml" to "<o:document-content xmlns:o=\"urn:o\" xmlns:t=\"urn:t\" xmlns:s=\"urn:s\" xmlns:f=\"urn:f\" xmlns:x=\"urn:x\">" +
                    "<o:automatic-styles><s:style s:name=\"T1\"><s:text-properties f:font-weight=\"bold\"/></s:style></o:automatic-styles>" +
                    "<o:body><o:text><t:h t:outline-level=\"2\">Kapitel</t:h><t:p>a<t:s t:c=\"2\"/><t:span t:style-name=\"T1\">b</t:span></t:p>" +
                    "<t:list><t:list-item><t:p><t:a x:href=\"https://example.org\">c</t:a></t:p></t:list-item></t:list></o:text></o:body></o:document-content>",
            ),
            DocumentFormat.ODT,
        )
        assertTrue(html, html.contains("<h2>Kapitel</h2>"))
        assertTrue(html, html.contains("a&nbsp;&nbsp;<span style=\"font-weight:bold;\">b</span>"))
        assertTrue(html, html.contains("<ul><li><div class=\"p\"><a href=\"https://example.org\">c</a></div></li></ul>"))
    }

    @Test
    fun ods_expandsRepeatedCellsButNotTrailingEmptyOnes() {
        val file = zip(
            "content.xml" to "<o:document-content xmlns:o=\"urn:o\" xmlns:t=\"urn:t\" xmlns:x=\"urn:x\"><o:body><o:spreadsheet>" +
                "<t:table t:name=\"S\"><t:table-row><t:table-cell t:number-columns-repeated=\"2\"/><t:table-cell t:number-columns-repeated=\"2\"><x:p>1</x:p></t:table-cell>" +
                "<t:table-cell t:number-columns-repeated=\"16000\"/></t:table-row><t:table-row t:number-rows-repeated=\"1048575\"><t:table-cell/></t:table-row></t:table>" +
                "</o:spreadsheet></o:body></o:document-content>",
        )
        val table = DocumentParser.parse(file, "a.ods", DocumentFormat.ODS) as DocumentContent.Table
        assertEquals(listOf(listOf("", "", "1", "1")), table.sheets.single().rows.map { it.cells })
        assertFalse(table.sheets.single().isTruncated)
    }

    @Test
    fun epub_joinsChaptersAndRewritesLinks() {
        val html = html(
            zip(
                "META-INF/container.xml" to "<container><rootfiles><rootfile full-path=\"OPS/book.opf\"/></rootfiles></container>",
                "OPS/book.opf" to "<package><manifest><item id=\"a\" href=\"text/a%20b.xhtml\"/><item id=\"c\" href=\"text/c.xhtml\"/></manifest>" +
                    "<spine><itemref idref=\"a\"/><itemref idref=\"c\"/></spine></package>",
                "OPS/text/a b.xhtml" to "<html><body><a id=\"x\"/><a href=\"c.xhtml\">weiter</a><img src=\"../img/p.png\"/><script>böse()</script></body></html>",
                "OPS/text/c.xhtml" to "<html><body><a href=\"a%20b.xhtml#x\">zurück</a></body></html>",
                "OPS/img/p.png" to "PNG",
            ),
            DocumentFormat.EPUB,
        )
        assertTrue(html, html.contains("<a id=\"x\"></a><a href=\"#chapter1\">weiter</a>"))
        assertTrue(html, html.contains("src=\"https://polyfile.invalid/res/0\""))
        assertTrue(html, html.contains("<a href=\"#x\">zurück</a>"))
        assertFalse(html, html.contains("böse"))
    }

    @Test
    fun detection_usesExtensionThenMimeTypeThenContent() {
        val text = folder.newFile().apply { writeText("hallo") }
        val zip = zip("word/document.xml" to "")
        assertEquals(DocumentFormat.MARKDOWN, DocumentFormat.detect("LIESMICH.MD", "application/octet-stream", text))
        assertEquals(DocumentFormat.JSON, DocumentFormat.detect("download", "application/json; charset=utf-8", text))
        assertEquals(DocumentFormat.TEXT, DocumentFormat.detect("notiz", null, text))
        assertEquals(DocumentFormat.DOCX, DocumentFormat.detect("anhang", null, zip))
    }

    @Test
    fun detection_rejectsOldOfficeAndUnknownBinaryFiles() {
        val old = folder.newFile().apply { writeBytes(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0)) }
        val binary = folder.newFile().apply { writeBytes(byteArrayOf(1, 0, 2, 0)) }
        assertEquals(
            DocumentError.LEGACY_OFFICE,
            assertThrows(DocumentException::class.java) { DocumentFormat.detect("a.docx", null, old) }.error,
        )
        assertEquals(
            DocumentError.UNSUPPORTED,
            assertThrows(DocumentException::class.java) { DocumentFormat.detect("a.bin", null, binary) }.error,
        )
    }
}
