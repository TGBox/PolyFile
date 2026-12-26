package com.example.polyfile.data.document.parser

/**
 * Builds the HTML pages shown in the document WebView.
 */
object HtmlPage {
    const val BASE_URL = "https://polyfile.invalid/"
    private const val LINES_PER_BLOCK = 200

    fun resourceUrl(index: Int): String = "${BASE_URL}res/$index"

    /** Wraps [body] into a page. The viewer adds the `dark` class to follow the app theme. */
    fun document(body: String): String =
        "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">" +
            "<style>$CSS</style></head><body>$body</body></html>"

    fun asDark(page: String): String = page.replaceFirst("<html>", "<html class=\"dark\">")

    /** Splits long text into blocks, so that the WebView only lays out what is visible. */
    fun plainText(text: String): String = buildString(text.length + text.length / 8) {
        text.lineSequence().chunked(LINES_PER_BLOCK).forEach { lines ->
            append("<pre class=\"text\">")
            lines.forEach { append(escape(it)).append('\n') }
            append("</pre>")
        }
    }

    fun escape(text: String): String = buildString(text.length + 16) {
        for (char in text) {
            when (char) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                else -> append(char)
            }
        }
    }

    fun imageMimeType(path: String): String? = when (path.substringAfterLast('.', "").lowercase()) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "bmp" -> "image/bmp"
        "svg" -> "image/svg+xml"
        else -> null
    }

    /** Inline style that sets a text color which stays readable in dark mode. */
    internal fun colorStyle(hex: String): String = "--c:#$hex;"

    internal fun isHexColor(value: String?): Boolean = value != null && value.matches(HEX_COLOR)

    private val HEX_COLOR = Regex("[0-9A-Fa-f]{6}")

    private val CSS = """
        :root{--text:#1b1c1e;--muted:#5d6066;--line:#c9ccd1;--soft:#f1f2f4;--link:#0b57d0;--str:#146c2e;--key:#0b57d0}
        .dark{--text:#e4e5e8;--muted:#a3a7ae;--line:#484b50;--soft:#26282c;--link:#a8c7fa;--str:#8fd6a0;--key:#a8c7fa}
        body{margin:0;padding:16px 16px 48px;color:var(--text);font:16px/1.55 sans-serif;overflow-wrap:anywhere}
        body>:first-child{margin-top:0} a{color:var(--link)} img{max-width:100%;height:auto} img.full{display:block;margin:0 auto}
        h1,h2,h3,h4,h5,h6{line-height:1.25;margin:1.2em 0 .5em} h1{font-size:1.7em} h2{font-size:1.4em}
        h3{font-size:1.2em} h4,h5,h6{font-size:1.05em}
        .p{margin:0 0 .6em;min-height:1em} .li{display:flex;margin:0 0 .3em} .li>.n{flex:none;min-width:1.6em;padding-right:.3em}
        .li>.b{flex:1;min-width:0}
        [style*="--c"]{color:var(--c)} [style*="--g"]{background:var(--g)}
        .dark [style*="--c"]{color:color-mix(in srgb,var(--c) 45%,#fff)} .dark [style*="--g"]{background:var(--soft)}
        .scroll{overflow-x:auto;margin:.8em 0} table{border-collapse:collapse;overflow-wrap:normal}
        td,th{border:1px solid var(--line);padding:6px 8px;vertical-align:top;min-width:2em} th{background:var(--soft);text-align:left}
        pre,code{font-family:monospace;font-size:.9em} code{background:var(--soft);border-radius:4px;padding:.1em .3em}
        pre{background:var(--soft);border-radius:8px;padding:12px;overflow-x:auto} pre code{padding:0;background:none}
        pre.text{margin:0;padding:0;background:none;white-space:pre-wrap;content-visibility:auto;contain-intrinsic-size:auto 4000px}
        .k{color:var(--key)} .s{color:var(--str)}
        blockquote{margin:1em 0;padding-left:1em;border-left:3px solid var(--line);color:var(--muted)}
        hr{border:0;border-top:1px solid var(--line);margin:1.5em 0} .notes{font-size:.9em;color:var(--muted)}
        .slide{border:1px solid var(--line);border-radius:12px;padding:12px 16px;margin:0 0 16px}
        .slide>.no{color:var(--muted);font-size:.8em} .slide h2{margin-top:.2em}
        .chapter{content-visibility:auto;contain-intrinsic-size:auto 3000px;margin-bottom:3em}
    """.trimIndent()
}
