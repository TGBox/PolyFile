package com.example.polyfile.data.repository

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.example.polyfile.data.document.DocumentError
import com.example.polyfile.data.document.DocumentException
import com.example.polyfile.data.document.DocumentFormat
import com.example.polyfile.data.document.DocumentParser
import com.example.polyfile.data.document.OpenedDocument
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Opens documents that other apps or the system file picker provide. */
interface DocumentRepository {
    /** @throws DocumentException if the document cannot be shown. */
    suspend fun open(uri: String): OpenedDocument

    /** Keeps read access to [uri] across restarts. Returns false if the provider does not allow it. */
    fun persistAccess(uri: String): Boolean

    fun releaseAccess(uri: String)

    /** Deletes the working copy of a document that is no longer shown. */
    fun close(document: OpenedDocument)
}

@Singleton
class DefaultDocumentRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : DocumentRepository {
    private val resolver: ContentResolver = context.contentResolver
    private val cacheFolder = File(context.cacheDir, "documents")

    override suspend fun open(uri: String): OpenedDocument = withContext(Dispatchers.IO) {
        deleteStaleCopies()
        var copy: File? = null
        try {
            val source = Uri.parse(uri)
            val mimeType = resolver.getType(source)
            val name = displayName(source, mimeType)
            copy = copyToCache(source)
            ensureActive()
            val format = DocumentFormat.detect(name, mimeType, copy)
            if (format == DocumentFormat.PDF) verifyPdf(copy)
            val content = DocumentParser.parse(copy, name, format)
            ensureActive()
            OpenedDocument(uri, name, format, copy, content)
        } catch (error: Throwable) {
            copy?.delete()
            throw when (error) {
                is CancellationException, is DocumentException -> error
                is OutOfMemoryError -> DocumentException(DocumentError.TOO_LARGE, error)
                is SecurityException, is FileNotFoundException ->
                    DocumentException(DocumentError.NOT_ACCESSIBLE, error)
                is Exception -> DocumentException(DocumentError.DAMAGED, error)
                else -> error
            }
        }
    }

    override fun persistAccess(uri: String): Boolean = try {
        resolver.takePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        true
    } catch (_: SecurityException) {
        false
    }

    override fun releaseAccess(uri: String) {
        try {
            resolver.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // The permission was already revoked, nothing left to release.
        }
    }

    override fun close(document: OpenedDocument) {
        document.file.delete()
    }

    private fun displayName(uri: Uri, mimeType: String?): String {
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        if ('.' in name) return name
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType) ?: return name
        return "$name.$extension"
    }

    /** ZIP and PDF access needs a real file, which content providers do not guarantee. */
    private fun copyToCache(uri: Uri): File {
        cacheFolder.mkdirs()
        val target = File(cacheFolder, UUID.randomUUID().toString())
        try {
            val input = resolver.openInputStream(uri) ?: throw DocumentException(DocumentError.NOT_ACCESSIBLE)
            input.use { source -> target.outputStream().use { source.copyTo(it) } }
        } catch (error: Exception) {
            target.delete()
            throw error
        }
        return target
    }

    private fun verifyPdf(file: File) {
        try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).close()
            }
        } catch (error: SecurityException) {
            throw DocumentException(DocumentError.PROTECTED, error)
        }
    }

    private fun deleteStaleCopies() {
        val limit = System.currentTimeMillis() - MAX_COPY_AGE_MILLIS
        cacheFolder.listFiles()?.filter { it.lastModified() < limit }?.forEach { it.delete() }
    }

    private companion object {
        const val MAX_COPY_AGE_MILLIS = 24 * 60 * 60 * 1000L
    }
}
