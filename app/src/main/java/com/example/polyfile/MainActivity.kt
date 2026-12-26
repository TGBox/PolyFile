package com.example.polyfile

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.polyfile.ui.MainViewModel
import com.example.polyfile.ui.PolyFileApp
import com.example.polyfile.ui.theme.PolyFileTheme
import dagger.hilt.android.AndroidEntryPoint

/** Hosts the Compose UI and receives documents that are opened from other apps. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openFrom(intent)
        setContent {
            PolyFileTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                PolyFileApp(
                    uiState = uiState,
                    onOpen = viewModel::open,
                    onRemoveRecent = viewModel::removeRecent,
                    onDisplayFailed = viewModel::onDisplayFailed,
                    onCloseViewer = {
                        // Return to the app that asked to show the document.
                        if (documentUri(intent) != null) finish() else viewModel.close()
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openFrom(intent)
    }

    private fun openFrom(intent: Intent) {
        documentUri(intent)?.let { viewModel.open(it.toString()) }
    }

    /** Only content URIs are accepted, so that no app can point the viewer at private files. */
    private fun documentUri(intent: Intent): Uri? = when (intent.action) {
        Intent.ACTION_VIEW -> intent.data
        Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        else -> null
    }?.takeIf { it.scheme == "content" }
}
