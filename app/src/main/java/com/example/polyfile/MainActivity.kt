package com.example.polyfile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.polyfile.ui.navigation.AppNavHost
import com.example.polyfile.ui.theme.PolyFileTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * Main activity hosting the Jetpack Compose UI.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PolyFileTheme {
                AppNavHost()
            }
        }
    }
}