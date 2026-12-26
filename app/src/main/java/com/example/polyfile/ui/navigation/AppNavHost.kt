package com.example.polyfile.ui.navigation

import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.polyfile.ui.screens.DetailScreen
import com.example.polyfile.ui.screens.HomeScreen
import com.example.polyfile.ui.MainViewModel

private object AppRoutes {
    const val HOME = "home"
    const val DETAILS = "details"
}

/**
 * Top-level Compose Navigation graph for Home and Detail screens.
 */
@Composable
fun AppNavHost(
    viewModel: MainViewModel = hiltViewModel(),
) {
    val navController = rememberNavController()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    NavHost(
        navController = navController,
        startDestination = AppRoutes.HOME,
    ) {
        composable(AppRoutes.HOME) {
            HomeScreen(
                uiState = uiState,
                onIncrementClick = viewModel::incrementCounter,
                onAddItemClick = viewModel::addItem,
                onRefreshClick = viewModel::refresh,
                onNavigateToDetails = { navController.navigate(AppRoutes.DETAILS) },
            )
        }
        composable(AppRoutes.DETAILS) {
            DetailScreen(
                counter = uiState.counter,
                itemCount = uiState.items.size,
                onBackClick = { navController.popBackStack() },
            )
        }
    }
}
