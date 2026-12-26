package com.example.polyfile.ui.viewer

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Connects the search bar with the viewer that is on screen. The viewer registers how to search,
 * the search bar reads the result counts.
 */
@Stable
class FindController {
    var query by mutableStateOf("")
        private set
    var matchCount by mutableIntStateOf(0)
        private set

    /** Zero-based index of the highlighted match. */
    var currentMatch by mutableIntStateOf(0)
        private set

    var onSearch: (String) -> Unit = {}
    var onStep: (forward: Boolean) -> Unit = {}

    fun search(text: String) {
        query = text
        if (text.isEmpty()) report(0, 0)
        onSearch(text)
    }

    fun step(forward: Boolean) = onStep(forward)

    fun report(current: Int, count: Int) {
        currentMatch = current
        matchCount = count
    }
}
