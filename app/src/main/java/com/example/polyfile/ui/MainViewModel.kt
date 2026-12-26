package com.example.polyfile.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.polyfile.data.repository.SampleRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel managing counter and sample items using unidirectional data flow.
 */
@HiltViewModel
class MainViewModel @Inject constructor(
    private val repository: SampleRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    /**
     * Increments the interactive counter in the UI state.
     */
    fun incrementCounter() {
        _uiState.update { state ->
            state.copy(counter = state.counter + 1)
        }
    }

    /**
     * Persists a new entry through the repository and updates the UI list.
     */
    fun addItem(label: String? = null) {
        viewModelScope.launch {
            val nextNumber = _uiState.value.items.size + 1
            val itemTitle = label?.takeIf { it.isNotBlank() } ?: "Eintrag #$nextNumber"
            repository.addItem(itemTitle)
            val updated = repository.getItems()
            _uiState.update { state ->
                state.copy(
                    items = updated,
                    statusMessage = "Hinzugefügt: $itemTitle",
                )
            }
        }
    }

    /**
     * Reloads items from the repository.
     */
    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, statusMessage = null) }
            try {
                val loaded = repository.getItems()
                _uiState.update { state ->
                    state.copy(
                        items = loaded,
                        isLoading = false,
                    )
                }
            } catch (ex: Exception) {
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        statusMessage = "Fehler beim Laden: ${ex.message ?: "Unbekannt"}",
                    )
                }
            }
        }
    }
}