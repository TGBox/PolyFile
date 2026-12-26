package com.example.polyfile.data.document

import java.io.File
import java.util.zip.ZipFile

/**
 * All document types the app can display.
 */
enum class DocumentFormat(
    val label: String,
    val extensions: Set<String>,
    val mimeTypes: Set<String> = emptySet(),
) {
    PDF("PDF", setOf("pdf"), setOf("application/pdf")),
    DOCX(
        "DOCX",
        setOf("docx", "docm", "dotx"),
        setOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    ),
    XLSX(
        "XLSX",
        setOf("xlsx", "xlsm", "xltx"),
        setOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    ),
    PPTX(
        "PPTX",
        setOf("pptx", "pptm", "ppsx"),
        setOf("application/vnd.openxmlformats-officedocument.presentationml.presentation"),
    ),
    ODT("ODT", setOf("odt", "ott"), setOf("application/vnd.oasis.opendocument.text")),
    ODS("ODS", setOf("ods", "ots"), setOf("application/vnd.oasis.opendocument.spreadsheet")),
    ODP("ODP", setOf("odp", "otp"), setOf("application/vnd.oasis.opendocument.presentation")),
    EPUB("EPUB", setOf("epub"), setOf("application/epub+zip")),
    RTF("RTF", setOf("rtf"), setOf("application/rtf", "text/rtf")),
    CSV(
        "CSV",
        setOf("csv", "tsv", "tab"),
        setOf("text/csv", "text/comma-separated-values", "text/tab-separated-values"),
    ),
    MARKDOWN("MD", setOf("md", "markdown", "mdown"), setOf("text/markdown", "text/x-markdown")),
    JSON(
        "JSON",
        setOf("json", "jsonl", "ndjson", "geojson"),
        setOf("application/json", "application/x-ndjson"),
    ),
    HTML("HTML", setOf("html", "htm", "xhtml"), setOf("text/html", "application/xhtml+xml")),
    IMAGE("BILD", setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "svg")),
    TEXT(
        "TXT",
        setOf(
            "txt", "text", "log", "xml", "yaml", "yml", "toml", "ini", "cfg", "conf", "properties",
            "sql", "sh", "bat", "ps1", "py", "js", "ts", "css", "java", "kt", "c", "h", "cpp", "cs",
            "go", "rs", "php", "rb", "tex", "srt", "vtt", "ics", "vcf",
        ),
        setOf("application/xml"),
    ),
    ;

    companion object {
        private val OLE_MAGIC = listOf(0xD0, 0xCF, 0x11, 0xE0).map { it.toByte() }

        /**
         * Detects the format from the file extension, then the MIME type, then the file content.
         *
         * @throws DocumentException if the content cannot be displayed.
         */
        fun detect(name: String, mimeType: String?, file: File): DocumentFormat {
            val head = file.inputStream().use { input ->
                val buffer = ByteArray(HEAD_SIZE)
                buffer.copyOf(input.read(buffer).coerceAtLeast(0))
            }
            // Binary Office 97-2003 files and encrypted OOXML files share the OLE container.
            if (head.take(OLE_MAGIC.size) == OLE_MAGIC) {
                throw DocumentException(DocumentError.LEGACY_OFFICE)
            }
            val extension = name.substringAfterLast('.', "").lowercase()
            entries.firstOrNull { extension in it.extensions }?.let { return it }

            val mime = mimeType?.substringBefore(';')?.trim()?.lowercase()
            entries.firstOrNull { mime in it.mimeTypes }?.let { return it }

            return detectByContent(head, file)
                ?: throw DocumentException(DocumentError.UNSUPPORTED)
        }

        private fun detectByContent(head: ByteArray, file: File): DocumentFormat? {
            val start = String(head, Charsets.ISO_8859_1)
            return when {
                start.startsWith("%PDF") -> PDF
                start.startsWith("{\\rtf") -> RTF
                start.startsWith("PK") -> detectZip(file)
                start.startsWith("\u0089PNG") || start.startsWith("\u00FF\u00D8\u00FF") ||
                    start.startsWith("GIF8") || start.startsWith("BM") && '\u0000' in start ||
                    start.startsWith("RIFF") && start.startsWith("WEBP", 8) -> IMAGE
                start.startsWith("\u00FF\u00FE") || start.startsWith("\u00FE\u00FF") -> TEXT
                '\u0000' !in start -> TEXT
                else -> null
            }
        }

        private fun detectZip(file: File): DocumentFormat? = ZipFile(file).use { zip ->
            val declared = zip.getEntry("mimetype")?.let { entry ->
                zip.getInputStream(entry).use { String(it.readBytes().copyOf(100)).trim('\u0000', ' ', '\n') }
            }
            when {
                zip.getEntry("word/document.xml") != null -> DOCX
                zip.getEntry("xl/workbook.xml") != null -> XLSX
                zip.getEntry("ppt/presentation.xml") != null -> PPTX
                else -> entries.firstOrNull { declared in it.mimeTypes }
            }
        }

        private const val HEAD_SIZE = 4096
    }
}
