package com.example.polyfile.ui.viewer

import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import com.example.polyfile.data.document.DocumentContent
import com.example.polyfile.data.document.parser.HtmlPage
import com.example.polyfile.ui.openLink
import java.io.ByteArrayInputStream
import java.io.IOException

/**
 * Shows a page in a WebView without scripts, file access or network. Every request is answered
 * from memory by [DocumentWebClient].
 */
@Composable
internal fun WebViewer(
    content: DocumentContent.Web,
    find: FindController,
    textScale: Float,
    onCrash: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = isSystemInDarkTheme() && content.isOwnPage
    val background = if (content.isOwnPage) MaterialTheme.colorScheme.surface else Color.White
    val currentOnCrash by rememberUpdatedState(onCrash)

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                settings.apply {
                    javaScriptEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    builtInZoomControls = true
                    displayZoomControls = false
                    // Pages without a viewport declaration use the screen width, so text stays readable.
                    useWideViewPort = "name=\"viewport\"" in content.html
                    loadWithOverviewMode = true
                }
                webViewClient = DocumentWebClient(content, isDark) { currentOnCrash() }
                setFindListener { current, count, _ -> find.report(current, count) }
                find.onSearch = { if (it.isEmpty()) clearMatches() else findAllAsync(it) }
                find.onStep = { findNext(it) }
                loadUrl(HtmlPage.BASE_URL)
            }
        },
        update = { view ->
            view.setBackgroundColor(background.toArgb())
            // Keeps the font size from the Android accessibility settings.
            val systemScale = view.resources.configuration.fontScale
            view.settings.textZoom = (100 * systemScale * textScale).toInt()
        },
        onRelease = { view ->
            find.onSearch = {}
            find.onStep = {}
            view.destroy()
        },
    )
}

private class DocumentWebClient(
    private val content: DocumentContent.Web,
    private val isDark: Boolean,
    private val onCrash: () -> Unit,
) : WebViewClient() {

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
        val url = request.url.toString().substringBefore('#')
        if (url == HtmlPage.BASE_URL) {
            val page = if (isDark) HtmlPage.asDark(content.html) else content.html
            return response("text/html", page.toByteArray())
        }
        val resource = url.removePrefix("${HtmlPage.BASE_URL}res/").toIntOrNull()
            ?.let(content.resources::getOrNull)
        val bytes = try {
            resource?.load?.invoke()
        } catch (_: IOException) {
            null
        }
        return if (resource != null && bytes != null) response(resource.mimeType, bytes) else notFound()
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        if (request.url.toString().startsWith(HtmlPage.BASE_URL)) {
            // Only jumps within the page have a target, relative links to other files do not.
            return request.url.path != "/"
        }
        if (request.hasGesture()) view.context.openLink(request.url)
        return true
    }

    /** Without this override Android would end the whole app when a page needs too much memory. */
    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        onCrash()
        return true
    }

    private fun response(mimeType: String, bytes: ByteArray): WebResourceResponse {
        val encoding = if (mimeType.startsWith("text/")) "utf-8" else null
        return WebResourceResponse(mimeType, encoding, 200, "OK", HEADERS, ByteArrayInputStream(bytes))
    }

    private fun notFound() =
        WebResourceResponse("text/plain", "utf-8", 404, "Not Found", HEADERS, ByteArrayInputStream(ByteArray(0)))

    private companion object {
        val HEADERS = mapOf(
            "Content-Security-Policy" to
                "default-src 'none'; img-src 'self' data:; style-src 'unsafe-inline'; font-src data:",
        )
    }
}
