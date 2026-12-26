package com.example.polyfile.data.document.parser

import com.example.polyfile.data.document.DocumentContent
import com.example.polyfile.data.document.DocumentError
import com.example.polyfile.data.document.DocumentException
import java.io.File
import java.net.URLDecoder

/** Joins the chapters of an e-book into one scrollable page. */
internal class EpubParser(private val file: File) {

    fun parse(): DocumentContent.Web = ZipPackage(file).use { zip ->
        val packagePath = zip.requireXml("META-INF/container.xml").descendants("rootfile").firstOrNull()
            ?.attr("full-path") ?: throw DocumentException(DocumentError.DAMAGED)
        val folder = packagePath.substringBeforeLast('/', "")
        val root = zip.requireXml(packagePath)
        val manifest = root.child("manifest")?.children("item").orEmpty()
            .associate { it.attr("id") to ZipPackage.resolvePath(folder, decodeUrl(it.attr("href").orEmpty())) }
        val chapters = root.child("spine")?.children("itemref").orEmpty().mapNotNull { manifest[it.attr("idref")] }

        // Copy protected books list their encrypted chapters here. Obfuscated fonts are harmless.
        val encrypted = zip.xml("META-INF/encryption.xml")?.descendants("CipherReference").orEmpty()
            .mapNotNull { it.attr("URI") }.map(::decodeUrl)
        if (chapters.any { it in encrypted }) throw DocumentException(DocumentError.PROTECTED)

        val body = buildString {
            chapters.forEachIndexed { index, path ->
                val source = zip.read(path) ?: return@forEachIndexed
                append("<section class=\"chapter\" id=\"chapter$index\">")
                append(rewriteUrls(chapterBody(TextDecoder.decode(source)), path, chapters, zip))
                append("</section>")
            }
        }
        DocumentContent.Web(HtmlPage.document(body), zip.resources)
    }

    private fun chapterBody(source: String): String {
        val start = BODY_START.find(source)?.range?.last?.plus(1) ?: 0
        val end = source.lastIndexOf("</body", ignoreCase = true).takeIf { it >= start } ?: source.length
        // XHTML allows self-closed elements that an HTML parser would leave open.
        return source.substring(start, end)
            .replace(STYLE_OR_SCRIPT, "")
            .replace(SELF_CLOSED) { "<${it.groupValues[1]}${it.groupValues[2]}></${it.groupValues[1]}>" }
    }

    private fun rewriteUrls(html: String, path: String, chapters: List<String>, zip: ZipPackage): String =
        URL_ATTRIBUTE.replace(html) { match ->
            val (name, value) = match.destructured
            if (value.startsWith("#") || ABSOLUTE_URL.containsMatchIn(value)) return@replace match.value
            val target = ZipPackage.resolvePath(
                path.substringBeforeLast('/', ""),
                decodeUrl(value.substringBefore('#')),
            )
            val url = if (target in chapters) {
                "#" + value.substringAfter('#', "chapter${chapters.indexOf(target)}")
            } else {
                zip.imageUrl(target).orEmpty()
            }
            "$name=\"$url\""
        }

    private fun decodeUrl(value: String): String = try {
        URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")
    } catch (_: IllegalArgumentException) {
        value
    }

    private companion object {
        val BODY_START = Regex("<body[^>]*>", RegexOption.IGNORE_CASE)
        val STYLE_OR_SCRIPT = Regex("<(style|script)\\b[^>]*(/>|>[\\s\\S]*?</\\1>)", RegexOption.IGNORE_CASE)
        val SELF_CLOSED = Regex("<(a|p|div|span|i|b|em|strong|td|th|li|h[1-6]|title)(\\s[^<>]*)?/>")
        val URL_ATTRIBUTE = Regex("\\b((?:xlink:)?href|src)\\s*=\\s*[\"']([^\"']*)[\"']")
        val ABSOLUTE_URL = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
    }
}
