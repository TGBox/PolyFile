package com.example.polyfile

import com.example.polyfile.data.document.parser.CsvParser
import com.example.polyfile.data.document.parser.JsonFormatter
import com.example.polyfile.data.document.parser.MarkdownRenderer
import com.example.polyfile.data.document.parser.RtfParser
import com.example.polyfile.data.document.parser.TextDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TextFormatsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun csv(text: String) = CsvParser.parse(text).rows.map { it.cells }

    private fun plain(html: String) = html.replace(Regex("<[^>]+>"), "")

    @Test
    fun csv_detectsGermanDelimiterDespiteDecimalCommas() {
        assertEquals(
            listOf(listOf("Name", "Preis"), listOf("Brot", "3,49"), listOf("Milch", "1,19")),
            csv("Name;Preis\r\nBrot;3,49\r\nMilch;1,19\r\n"),
        )
    }

    @Test
    fun csv_readsQuotedFieldsWithDelimiterQuoteAndLineBreak() {
        assertEquals(
            listOf(listOf("a", "b"), listOf("x, \"y\"", "line 1\nline 2")),
            csv("a,b\n\"x, \"\"y\"\"\",\"line 1\nline 2\""),
        )
    }

    @Test
    fun csv_honorsDeclaredSeparatorAndKeepsEmptyLines() {
        assertEquals(listOf(listOf("a", "b"), emptyList(), listOf("", "c")), csv("sep=|\na|b\n\n|c"))
    }

    @Test
    fun decoder_recognizesCommonEncodings() {
        assertEquals("Grüße", TextDecoder.decode("Grüße".toByteArray(Charsets.UTF_8)))
        assertEquals("Grüße", TextDecoder.decode("Grüße".toByteArray(Charsets.ISO_8859_1)))
        assertEquals("Grüße", TextDecoder.decode("\uFEFFGrüße".toByteArray(Charsets.UTF_16LE)))
        assertEquals("Grüße", TextDecoder.decode("\uFEFFGrüße".toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun decoder_doesNotSplitCharacterAtLimit() {
        val file = folder.newFile().apply { writeText("aüb€c") }
        assertEquals("a" to true, TextDecoder.read(file, 2))
        assertEquals("aü" to true, TextDecoder.read(file, 3))
        assertEquals("aüb" to true, TextDecoder.read(file, 6))
        assertEquals("aüb€c" to false, TextDecoder.read(file, 100))
    }

    @Test
    fun json_isIndentedAndKeepsNumbersAndEscapes() {
        assertEquals(
            "{\n  \"id\": 12345678901234567890.10,\n  \"t\": \"a\\\"{b}\",\n  \"e\": [],\n  \"l\": [\n    1,\n    null\n  ]\n}",
            plain(JsonFormatter.format("{\"id\":12345678901234567890.10,\"t\":\"a\\\"{b}\", \"e\":[ ],\"l\":[1,null]}"))
                .replace("&quot;", "\""),
        )
    }

    @Test
    fun json_linesStaySeparateAndMarkupIsEscaped() {
        assertEquals("{\n  \"a\": \"&lt;b&gt;\"\n}\n{}", plain(JsonFormatter.format("{\"a\":\"<b>\"}\n{}")).replace("&quot;", "\""))
    }

    @Test
    fun markdown_supportsTablesAndTaskLists() {
        val html = MarkdownRenderer.render("# Titel\n\n|a|b|\n|-|-|\n|1|2|\n\n- [x] fertig\n\n~~weg~~")
        assertTrue(html, html.contains("<h1 id=\"titel\">Titel</h1>"))
        assertTrue(html, html.contains("<td>1</td>"))
        assertTrue(html, html.contains("checked"))
        assertTrue(html, html.contains("<del>weg</del>"))
    }

    @Test
    fun rtf_readsUmlautsFormattingAndSkipsMetadata() {
        val html = RtfParser(
            "{\\rtf1\\ansi\\ansicpg1252{\\fonttbl{\\f0 Arial;}}{\\*\\generator X;}\\pard Gr\\'fc\\'dfe \\b fett\\b0  " +
                "\\u8364?5\\par Ende\\par}",
        ).parse()
        assertTrue(html, html.contains("<div class=\"p\">Grüße <span style=\"font-weight:bold;\">fett</span> €5</div>"))
        assertTrue(html, html.contains(">Ende<"))
        assertTrue(html, !html.contains("Arial") && !html.contains("generator") && !html.contains("X;"))
    }
}
