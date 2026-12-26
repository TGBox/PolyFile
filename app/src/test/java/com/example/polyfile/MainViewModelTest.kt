package com.example.polyfile

import androidx.lifecycle.SavedStateHandle
import com.example.polyfile.data.document.DocumentContent
import com.example.polyfile.data.document.DocumentError
import com.example.polyfile.data.document.DocumentException
import com.example.polyfile.data.document.DocumentFormat
import com.example.polyfile.data.document.OpenedDocument
import com.example.polyfile.data.repository.DocumentRepository
import com.example.polyfile.data.repository.RecentFile
import com.example.polyfile.data.repository.RecentFilesRepository
import com.example.polyfile.ui.MainViewModel
import com.example.polyfile.ui.ViewerState
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {
    private val documents = FakeDocuments()
    private val recentFiles = FakeRecentFiles()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(state: SavedStateHandle = SavedStateHandle()) = MainViewModel(documents, recentFiles, state)

    @Test
    fun open_showsDocumentAndRemembersIt() {
        val viewModel = viewModel()
        viewModel.open("content://a")
        assertEquals("content://a", (viewModel.uiState.value.viewer as ViewerState.Ready).document.uri)
        assertEquals(listOf("content://a"), viewModel.uiState.value.recentFiles.map { it.uri })
    }

    @Test
    fun open_withoutLastingAccessIsNotRemembered() {
        documents.canPersist = false
        val viewModel = viewModel()
        viewModel.open("content://a")
        assertTrue(viewModel.uiState.value.viewer is ViewerState.Ready)
        assertTrue(viewModel.uiState.value.recentFiles.isEmpty())
    }

    @Test
    fun open_reportsError() {
        documents.error = DocumentError.PROTECTED
        val viewModel = viewModel()
        viewModel.open("content://a")
        assertEquals(ViewerState.Failed(DocumentError.PROTECTED), viewModel.uiState.value.viewer)
    }

    @Test
    fun close_deletesWorkingCopyAndForgetsDocument() {
        val state = SavedStateHandle()
        val viewModel = viewModel(state)
        viewModel.open("content://a")
        viewModel.close()
        assertEquals(ViewerState.Closed, viewModel.uiState.value.viewer)
        assertEquals(listOf("content://a"), documents.closed)
        assertEquals(ViewerState.Closed, viewModel(state).uiState.value.viewer)
    }

    @Test
    fun restart_reopensDocument() {
        val state = SavedStateHandle()
        viewModel(state).open("content://a")
        assertTrue(viewModel(state).uiState.value.viewer is ViewerState.Ready)
    }

    private class FakeDocuments : DocumentRepository {
        var canPersist = true
        var error: DocumentError? = null
        val closed = mutableListOf<String>()

        override suspend fun open(uri: String): OpenedDocument {
            error?.let { throw DocumentException(it) }
            return OpenedDocument(uri, "a.txt", DocumentFormat.TEXT, File("a"), DocumentContent.Web(""))
        }

        override fun persistAccess(uri: String) = canPersist
        override fun releaseAccess(uri: String) = Unit
        override fun close(document: OpenedDocument) {
            closed += document.uri
        }
    }

    private class FakeRecentFiles : RecentFilesRepository {
        override val files = MutableStateFlow(emptyList<RecentFile>())
        override fun add(file: RecentFile): List<RecentFile> {
            files.value = listOf(file) + files.value
            return emptyList()
        }

        override fun remove(uri: String) {
            files.value = files.value.filter { it.uri != uri }
        }
    }
}
