package com.fogofwar.explorer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val OledAbyssColorScheme = darkColorScheme(
    primary = PrimaryNeonEmerald,
    secondary = SecondaryRecon,
    tertiary = MatrixCyan,
    background = OledPitchBlack,
    surface = GlassSlateSurface,
    surfaceVariant = GlassSlateCard,
    onPrimary = OledPitchBlack,
    onSecondary = OledPitchBlack,
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    outline = HexGridBorder
)

@Composable
fun FogOfWarTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = OledAbyssColorScheme,
        content = content
    )
}
