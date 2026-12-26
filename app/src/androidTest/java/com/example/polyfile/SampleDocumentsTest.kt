package com.example.polyfile

import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.example.polyfile.data.document.DocumentError
import com.example.polyfile.ui.MainViewModel
import com.example.polyfile.ui.ViewerState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Opens real documents in the running app. The samples are created by `tools/create_samples.py`
 * with the usual office libraries; without them the tests are skipped.
 */
class SampleDocumentsTest {
    @get:Rule(order = 0)
    val rule = createAndroidComposeRule<MainActivity>()

    /** Keeps a picture of the screen at the moment a test fails. */
    @get:Rule(order = 1)
    val failureScreenshot = object : TestWatcher() {
        override fun failed(e: Throwable, description: Description) = capture("failed-${description.methodName}")
    }

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun viewModel(): MainViewModel = ViewModelProvider(rule.activity)[MainViewModel::class.java]

    private fun open(name: String): ViewerState {
        val assets = instrumentation.context.assets
        assumeTrue("Sample $name is missing", name in assets.list("samples").orEmpty())
        val file = File(instrumentation.targetContext.cacheDir, name)
        assets.open("samples/$name").use { input -> file.outputStream().use { input.copyTo(it) } }
        rule.runOnUiThread { viewModel().open(Uri.fromFile(file).toString()) }
        rule.waitUntil(20_000) { viewModel().uiState.value.viewer.let { it is ViewerState.Ready || it is ViewerState.Failed } }
        rule.waitForIdle()
        return viewModel().uiState.value.viewer
    }

    private fun assertOpens(name: String) {
        val state = open(name)
        assertTrue("$name: $state", state is ViewerState.Ready)
    }

    /** Opens a page and checks through the search that [expected] is really part of the rendered text. */
    private fun assertPageShows(name: String, expected: String) {
        assertOpens(name)
        rule.waitUntil(20_000) { isPageLoaded() }
        rule.onNodeWithContentDescription("Suchen").performClick()
        rule.onNodeWithText("Suchen").performTextInput(expected)
        rule.waitUntil(10_000) { rule.onNodeWithText("1 / 1").isDisplayed() }
        rule.onNodeWithContentDescription("Zurück").performClick()
        screenshot(name)
    }

    private fun isPageLoaded(): Boolean = rule.runOnUiThread {
        findWebView(rule.activity.window.decorView)?.let { it.progress == 100 && it.contentHeight > 0 } == true
    }

    private fun findWebView(view: View): WebView? = when (view) {
        is WebView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findWebView(view.getChildAt(it)) }
        else -> null
    }

    private fun screenshot(name: String) {
        rule.waitForIdle()
        SystemClock.sleep(1500)
        capture(name)
    }

    private fun capture(name: String) {
        val folder = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun startScreen() {
        rule.waitUntil(20_000) { rule.onNodeWithText("Noch nichts geöffnet").isDisplayed() }
        rule.onNodeWithText("Datei öffnen").assertHasClickAction()
        screenshot("start")
    }

    @Test
    fun help_findsFileTypeBySearch() {
        rule.onNodeWithContentDescription("Hilfe: unterstützte Dateitypen").performClick()
        rule.onNodeWithText("PDF-Dokumente").assertIsDisplayed()
        screenshot("help")
        rule.onNode(hasSetTextAction()).performTextInput("python")
        rule.onNodeWithText("Quellcode").assertIsDisplayed()
        rule.onNodeWithText("PDF-Dokumente").assertDoesNotExist()
        screenshot("help-search")
        rule.onNodeWithContentDescription("Zurück").performClick()
        rule.onNodeWithText("Noch nichts geöffnet").assertIsDisplayed()
    }

    @Test
    fun docx() = assertPageShows("sample.docx", "Fettes Wort")

    @Test
    fun odt() = assertPageShows("sample.odt", "Fettes Wort")

    @Test
    fun pptx() = assertPageShows("sample.pptx", "Erster Punkt")

    @Test
    fun odp() = assertPageShows("sample.odp", "Erster Punkt")

    @Test
    fun epub() = assertPageShows("sample.epub", "Es war einmal")

    @Test
    fun rtf() = assertPageShows("sample.rtf", "Fettes Wort")

    @Test
    fun markdown() = assertPageShows("sample.md", "Einkaufsliste")

    @Test
    fun json() = assertPageShows("sample.json", "Müller")

    @Test
    fun text() = assertPageShows("sample.txt", "Zeile 777 ")

    @Test
    fun html() = assertPageShows("sample.html", "Eigene Seite")

    @Test
    fun image() {
        assertOpens("sample.png")
        screenshot("sample.png")
    }

    @Test
    fun pdf() {
        assertOpens("sample.pdf")
        rule.waitUntil(10_000) { rule.onNodeWithContentDescription("Seite 1").isDisplayed() }
        rule.onNodeWithText("1 / 3").assertIsDisplayed()
        screenshot("sample.pdf")
    }

    @Test
    fun protectedPdf() = assertEquals(ViewerState.Failed(DocumentError.PROTECTED), open("protected.pdf"))

    @Test
    fun damagedDocx() = assertEquals(ViewerState.Failed(DocumentError.DAMAGED), open("damaged.docx"))

    @Test
    fun xlsx() {
        assertOpens("sample.xlsx")
        rule.onNodeWithText("Miete").assertIsDisplayed()
        screenshot("sample.xlsx")
        rule.onNodeWithText("Notizen").performClick()
        rule.onNodeWithText("Zweites Blatt").assertIsDisplayed()
    }

    @Test
    fun ods() {
        assertOpens("sample.ods")
        rule.onNodeWithText("Miete").assertIsDisplayed()
    }

    @Test
    fun csv_searchJumpsToDistantRow() {
        assertOpens("sample.csv")
        rule.onNodeWithText("Produkt 1").assertIsDisplayed()
        rule.onNodeWithContentDescription("Suchen").performClick()
        rule.onNodeWithText("Suchen").performTextInput("Produkt 4321")
        rule.waitUntil(10_000) { rule.onNodeWithText("1 / 1").isDisplayed() }
        // The number is only composed when the grid has scrolled to the match.
        rule.waitUntil(10_000) { rule.onNodeWithText("4322").isDisplayed() }
        screenshot("sample.csv")
    }
}
