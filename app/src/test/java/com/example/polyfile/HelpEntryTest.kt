package com.example.polyfile

import com.example.polyfile.data.document.DocumentFormat
import com.example.polyfile.ui.help.HELP_ENTRIES
import com.example.polyfile.ui.help.matchesHelp
import com.example.polyfile.ui.help.searchTerms
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HelpEntryTest {
    private fun matches(query: String) =
        matchesHelp(searchTerms(query), listOf("docx", "docm"), "Word-Dokumente Microsoft Office")

    @Test
    fun help_listsEverySupportedExtensionExactlyOnce() {
        val listed = HELP_ENTRIES.filter { it.format != null }.flatMap { it.extensions }
        assertEquals(DocumentFormat.entries.flatMap { it.extensions }.sorted(), listed.sorted())
    }

    @Test
    fun help_doesNotClaimUnsupportedExtensions() {
        val supported = DocumentFormat.entries.flatMap { it.extensions }
        val unsupported = HELP_ENTRIES.filter { it.format == null }.flatMap { it.extensions }
        assertTrue(unsupported.none { it in supported })
    }

    @Test
    fun search_findsNamesProgramsExtensionsAndFileNames() {
        for (query in listOf("", " ", "word", "OFFICE", "doc", ".docx", "*.docx", "Mein Brief.DOCX".substringAfter(' '), "word docx")) {
            assertTrue(query, matches(query))
        }
    }

    @Test
    fun search_requiresAllTerms() {
        assertFalse(matches("pdf"))
        assertFalse(matches("word pdf"))
        assertFalse(matches("ocx"))
    }
}
