package com.example.polyfile.ui

/**
 * Immutable UI state exposed by [MainViewModel].
 */
data class MainUiState(
    val title: String = "PolyFile",
    val counter: Int = 0,
    val items: List<String> = emptyList(),
    val isLoading: Boolean = false,
    val statusMessage: String? = null,
)