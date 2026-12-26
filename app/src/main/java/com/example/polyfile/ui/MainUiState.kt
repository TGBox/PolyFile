package com.example.polyfile.ui

import com.example.polyfile.data.document.DocumentError
import com.example.polyfile.data.document.OpenedDocument
import com.example.polyfile.data.repository.RecentFile

/** Immutable UI state exposed by [MainViewModel]. */
data class MainUiState(
    val recentFiles: List<RecentFile> = emptyList(),
    val viewer: ViewerState = ViewerState.Closed,
)

sealed interface ViewerState {
    data object Closed : ViewerState
    data object Loading : ViewerState
    data class Ready(val document: OpenedDocument) : ViewerState
    data class Failed(val error: DocumentError) : ViewerState
}
