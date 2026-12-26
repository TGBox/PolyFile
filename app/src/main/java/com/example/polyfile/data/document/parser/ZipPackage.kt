package com.example.polyfile.data.document.parser

import com.example.polyfile.data.document.DocumentError
import com.example.polyfile.data.document.DocumentException
import com.example.polyfile.data.document.WebResource
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.util.zip.ZipFile
import org.w3c.dom.Element

internal data class Relation(val target: String, val isExternal: Boolean)

/** Read access to zip based documents (OOXML, ODF, EPUB) with a guard against zip bombs. */
internal class ZipPackage(private val file: File) : Closeable {
    private val zip = ZipFile(file)
    private val images = mutableListOf<WebResource>()
    private val imageUrls = mutableMapOf<String, String>()

    /** Embedded images that were requested through [imageUrl]. */
    val resources: List<WebResource> get() = images

    fun read(path: String): ByteArray? {
        val entry = zip.getEntry(path) ?: return null
        val output = ByteArrayOutputStream()
        zip.getInputStream(entry).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (output.size() + count > MAX_ENTRY_BYTES) throw DocumentException(DocumentError.TOO_LARGE)
                output.write(buffer, 0, count)
            }
        }
        return output.toByteArray()
    }

    fun xml(path: String): Element? = read(path)?.let(::parseXml)

    fun requireXml(path: String): Element = xml(path) ?: throw DocumentException(DocumentError.DAMAGED)

    /** Relationships of an OOXML part, keyed by id, with targets resolved to zip paths. */
    fun relations(part: String): Map<String, Relation> {
        val folder = part.substringBeforeLast('/', "")
        val rels = xml(resolvePath(folder, "_rels/${part.substringAfterLast('/')}.rels")) ?: return emptyMap()
        return rels.children("Relationship").associate { element ->
            val external = element.attr("TargetMode") == "External"
            val target = element.attr("Target").orEmpty()
            element.attr("Id").orEmpty() to
                Relation(if (external) target else resolvePath(folder, target), external)
        }
    }

    /** Registers an embedded image and returns its page URL, or null if a WebView cannot show it. */
    fun imageUrl(path: String): String? {
        val mimeType = HtmlPage.imageMimeType(path) ?: return null
        if (zip.getEntry(path) == null) return null
        return imageUrls.getOrPut(path) {
            val source = file
            images += WebResource(mimeType) { ZipPackage(source).use { it.read(path) } }
            HtmlPage.resourceUrl(images.lastIndex)
        }
    }

    override fun close() = zip.close()

    companion object {
        private const val MAX_ENTRY_BYTES = 120 * 1024 * 1024

        fun resolvePath(folder: String, target: String): String {
            if (target.startsWith("/")) return target.drop(1)
            val parts = folder.split('/').filter { it.isNotEmpty() }.toMutableList()
            for (part in target.split('/')) {
                when (part) {
                    "", "." -> Unit
                    ".." -> parts.removeLastOrNull()
                    else -> parts += part
                }
            }
            return parts.joinToString("/")
        }
    }
}
