package com.fogofwar.explorer.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector

sealed class ScreenRoute(
    val route: String,
    val title: String,
    val icon: ImageVector
) {
    object Scout : ScreenRoute("scout", "Scout", Icons.Default.Explore)
    object Expeditions : ScreenRoute("expeditions", "Expeditions", Icons.Default.Radar)
    object Intelligence : ScreenRoute("intelligence", "Intelligence", Icons.Default.Analytics)
    object Settings : ScreenRoute("settings", "Settings", Icons.Default.Settings)

    companion object {
        val items: List<ScreenRoute>
            get() = listOf(Scout, Expeditions, Intelligence, Settings)
    }
}
