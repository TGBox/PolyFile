package com.example.polyfile.ui.help

import androidx.annotation.StringRes
import com.example.polyfile.R
import com.example.polyfile.data.document.DocumentFormat

/**
 * One line of the file type help.
 *
 * @property format null for file types the app cannot show.
 * @property keywords further search terms, such as program names, that are not displayed.
 */
internal class HelpEntry(
    val format: DocumentFormat?,
    @StringRes val title: Int,
    @StringRes val keywords: Int,
    val extensions: List<String>,
)

private val CONFIGURATION = listOf("xml", "yaml", "yml", "toml", "ini", "cfg", "conf", "properties")
private val SOURCE_CODE = listOf(
    "py", "js", "ts", "css", "java", "kt", "c", "h", "cpp", "cs", "go", "rs", "php", "rb", "sql", "sh", "bat", "ps1",
)

/** The extensions come from [DocumentFormat], so the help always matches what the app can open. */
internal val HELP_ENTRIES: List<HelpEntry> = listOf(
    entry(DocumentFormat.PDF, R.string.help_pdf, R.string.help_pdf_keywords),
    entry(DocumentFormat.DOCX, R.string.help_docx, R.string.help_docx_keywords),
    entry(DocumentFormat.XLSX, R.string.help_xlsx, R.string.help_xlsx_keywords),
    entry(DocumentFormat.PPTX, R.string.help_pptx, R.string.help_pptx_keywords),
    entry(DocumentFormat.IMAGE, R.string.help_image, R.string.help_image_keywords),
    HelpEntry(
        DocumentFormat.TEXT,
        R.string.help_text,
        R.string.help_text_keywords,
        DocumentFormat.TEXT.extensions.filter { it !in CONFIGURATION && it !in SOURCE_CODE },
    ),
    entry(DocumentFormat.CSV, R.string.help_csv, R.string.help_csv_keywords),
    entry(DocumentFormat.EPUB, R.string.help_epub, R.string.help_epub_keywords),
    entry(DocumentFormat.ODT, R.string.help_odt, R.string.help_odt_keywords),
    entry(DocumentFormat.ODS, R.string.help_ods, R.string.help_ods_keywords),
    entry(DocumentFormat.ODP, R.string.help_odp, R.string.help_odp_keywords),
    entry(DocumentFormat.RTF, R.string.help_rtf, R.string.help_rtf_keywords),
    entry(DocumentFormat.MARKDOWN, R.string.help_markdown, R.string.help_markdown_keywords),
    entry(DocumentFormat.JSON, R.string.help_json, R.string.help_json_keywords),
    entry(DocumentFormat.HTML, R.string.help_html, R.string.help_html_keywords),
    HelpEntry(DocumentFormat.TEXT, R.string.help_config, R.string.help_config_keywords, CONFIGURATION),
    HelpEntry(DocumentFormat.TEXT, R.string.help_code, R.string.help_code_keywords, SOURCE_CODE),
    HelpEntry(null, R.string.help_legacy, R.string.help_legacy_keywords, listOf("doc", "xls", "ppt")),
    HelpEntry(null, R.string.help_heic, R.string.help_heic_keywords, listOf("heic", "heif")),
)

private fun entry(format: DocumentFormat, @StringRes title: Int, @StringRes keywords: Int) =
    HelpEntry(format, title, keywords, format.extensions.toList())

/** Splits a query into terms. File names and patterns such as "*.docx" are reduced to the extension. */
internal fun searchTerms(query: String): List<String> =
    query.lowercase().split(' ').map { it.substringAfterLast('.') }.filter { it.isNotEmpty() }

/** True if every term is the start of an extension or part of [text]. */
internal fun matchesHelp(terms: List<String>, extensions: List<String>, text: String): Boolean {
    val lowercaseText = text.lowercase()
    return terms.all { term -> extensions.any { it.startsWith(term) } || term in lowercaseText }
}
