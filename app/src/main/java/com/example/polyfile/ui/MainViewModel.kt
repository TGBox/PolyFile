package com.example.polyfile.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.polyfile.data.document.DocumentError
import com.example.polyfile.data.document.DocumentException
import com.example.polyfile.data.document.OpenedDocument
import com.example.polyfile.data.repository.DocumentRepository
import com.example.polyfile.data.repository.RecentFile
import com.example.polyfile.data.repository.RecentFilesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Opens documents and keeps the list of recently used files. */
@HiltViewModel
class MainViewModel @Inject constructor(
    private val documents: DocumentRepository,
    private val recentFiles: RecentFilesRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val viewer = MutableStateFlow<ViewerState>(ViewerState.Closed)
    private var openJob: Job? = null

    val uiState: StateFlow<MainUiState> = combine(recentFiles.files, viewer, ::MainUiState)
        .stateIn(viewModelScope, SharingStarted.Eagerly, MainUiState(recentFiles.files.value))

    init {
        // Reopens the document after the system stopped the app in the background.
        savedState.get<String>(KEY_URI)?.let(::open)
    }

    fun open(uri: String) {
        openJob?.cancel()
        releaseDocument()
        viewer.value = ViewerState.Loading
        savedState[KEY_URI] = uri
        openJob = viewModelScope.launch {
            viewer.value = try {
                val document = documents.open(uri)
                remember(document)
                ViewerState.Ready(document)
            } catch (error: DocumentException) {
                ViewerState.Failed(error.error)
            }
        }
    }

    fun close() {
        openJob?.cancel()
        releaseDocument()
        savedState.remove<String>(KEY_URI)
        viewer.value = ViewerState.Closed
    }

    /** Called when a viewer cannot display a document that was parsed successfully. */
    fun onDisplayFailed() {
        releaseDocument()
        viewer.value = ViewerState.Failed(DocumentError.TOO_LARGE)
    }

    fun removeRecent(uri: String) {
        recentFiles.remove(uri)
        documents.releaseAccess(uri)
    }

    private fun remember(document: OpenedDocument) {
        // Without lasting access the entry would stop working after a restart.
        if (!documents.persistAccess(document.uri)) return
        val file = RecentFile(document.uri, document.name, document.format, System.currentTimeMillis())
        recentFiles.add(file).forEach { documents.releaseAccess(it.uri) }
    }

    private fun releaseDocument() {
        (viewer.value as? ViewerState.Ready)?.let { documents.close(it.document) }
    }

    override fun onCleared() = releaseDocument()

    private companion object {
        const val KEY_URI = "open_uri"
    }
}
