package com.example.polyfile.ui

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.example.polyfile.R
import com.example.polyfile.ui.screens.HomeScreen
import com.example.polyfile.ui.screens.ViewerScreen

/** Shows the start screen or, while a document is open, the viewer. */
@Composable
fun PolyFileApp(
    uiState: MainUiState,
    onOpen: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onDisplayFailed: () -> Unit,
    onCloseViewer: () -> Unit,
) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { onOpen(it.toString()) }
    }

    if (uiState.viewer == ViewerState.Closed) {
        HomeScreen(
            recentFiles = uiState.recentFiles,
            onPickClick = {
                try {
                    // Many providers report no useful type for Markdown or logs, so nothing is filtered.
                    picker.launch(arrayOf("*/*"))
                } catch (_: ActivityNotFoundException) {
                    context.showToast(R.string.no_file_picker)
                }
            },
            onRecentClick = { onOpen(it.uri) },
            onRemoveClick = { onRemoveRecent(it.uri) },
        )
    } else {
        BackHandler(onBack = onCloseViewer)
        ViewerScreen(
            state = uiState.viewer,
            onBackClick = onCloseViewer,
            onDisplayFailed = onDisplayFailed,
        )
    }
}
