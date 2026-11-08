package com.fogofwar.explorer.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.fogofwar.explorer.ui.theme.AbyssShroud100
import com.fogofwar.explorer.ui.theme.AbyssShroud90
import com.fogofwar.explorer.ui.theme.HexGridBorder

data class ProjectedCell(
    val cellId: Long,
    val center: Offset,
    val radiusPx: Float,
    val hexPolygon: Path? = null
)

/**
 * 60FPS Fog of War mask rendered directly over MapLibreView.
 * Uses CompositingStrategy.Offscreen with BlendMode.Clear to carve
 * smooth, feathered radial gradient corridors through the OLED shroud.
 */
@Composable
fun FogOverlayCanvas(
    projectedCells: List<ProjectedCell>,
    fogOpacity: Float = 0.90f,
    showHexGrid: Boolean = true,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxSize()
            // CRITICAL: Offscreen compositing buffer prevents BlendMode.Clear from punching through to the window black
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    ) {
        // 1. Draw the OLED Abyss Shroud (90% ghost opacity or 100% pitch black)
        val shroudColor = if (fogOpacity >= 0.99f) {
            AbyssShroud100
        } else {
            AbyssShroud90.copy(alpha = fogOpacity)
        }
        drawRect(color = shroudColor)

        // 2. Punch out unlocked H3 Res 10 cells using feathered radial eraser
        projectedCells.forEach { cell ->
            val clearRadius = cell.radiusPx * 1.65f
            val radialEraser = Brush.radialGradient(
                0.0f to Color.Black,
                0.65f to Color.Black.copy(alpha = 0.92f),
                1.0f to Color.Transparent,
                center = cell.center,
                radius = clearRadius
            )
            drawCircle(
                brush = radialEraser,
                radius = clearRadius,
                center = cell.center,
                blendMode = BlendMode.Clear
            )
        }

        // 3. Render glowing H3 Resolution 10 hexagonal boundaries
        if (showHexGrid) {
            val stroke = Stroke(width = 1.dp.toPx())
            projectedCells.forEach { cell ->
                cell.hexPolygon?.let { path ->
                    drawPath(
                        path = path,
                        color = HexGridBorder,
                        style = stroke
                    )
                }
            }
        }
    }
}
