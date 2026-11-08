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
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.fogofwar.explorer.ui.theme.AbyssShroud100
import com.fogofwar.explorer.ui.theme.AbyssShroud90
import com.fogofwar.explorer.ui.theme.HexGridBorder
import com.fogofwar.explorer.ui.theme.MatrixCyan
import kotlin.math.cos
import kotlin.math.sin

data class ProjectedCell(
    val cellId: Long,
    val center: Offset,
    val radiusPx: Float,
    val clearanceScale: Float = 1.0f,
    val hexPolygon: Path? = null
)

data class ProjectedCitadel(
    val id: Long,
    val center: Offset,
    val radiusPx: Float,
    val label: String,
    val isCloakActive: Boolean
)

data class ProjectedRelic(
    val cellId: Long,
    val center: Offset,
    val title: String,
    val category: String,
    val isDiscovered: Boolean
)

/**
 * 60FPS Fog of War mask rendered directly over Mapbox MapView.
 * Uses CompositingStrategy.Offscreen with BlendMode.Clear to carve
 * smooth, feathered radial gradient corridors through the OLED shroud.
 * Also supports 3D Camera Pitch Foreshortening, Privacy Citadel Cloaks, and Discoverable Relics.
 */
@Composable
fun FogOverlayCanvas(
    projectedCells: List<ProjectedCell>,
    fogOpacity: Float = 0.90f,
    featherSharpness: Float = 0.65f,
    cameraPitch: Float = 0.0f,
    showHexGrid: Boolean = true,
    projectedCitadels: List<ProjectedCitadel> = emptyList(),
    projectedRelics: List<ProjectedRelic> = emptyList(),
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
            AbyssShroud90.copy(alpha = fogOpacity.coerceIn(0.1f, 1.0f))
        }
        drawRect(color = shroudColor)

        // Calculate 3D perspective foreshortening factor for tilted cameras
        val pitchRad = Math.toRadians(cameraPitch.toDouble().coerceIn(0.0, 60.0))
        val verticalScale = cos(pitchRad).toFloat().coerceAtLeast(0.45f)

        // 2. Punch out unlocked H3 Res 10 cells using feathered radial eraser
        val sharpness = featherSharpness.coerceIn(0.2f, 0.95f)
        projectedCells.forEach { cell ->
            val clearRadius = cell.radiusPx * 1.65f * cell.clearanceScale
            val radialEraser = Brush.radialGradient(
                0.0f to Color.Black,
                sharpness to Color.Black.copy(alpha = 0.92f),
                1.0f to Color.Transparent,
                center = cell.center,
                radius = clearRadius
            )

            if (verticalScale < 0.98f) {
                withTransform({
                    scale(scaleX = 1.0f, scaleY = verticalScale, pivot = cell.center)
                }) {
                    drawCircle(
                        brush = radialEraser,
                        radius = clearRadius,
                        center = cell.center,
                        blendMode = BlendMode.Clear
                    )
                }
            } else {
                drawCircle(
                    brush = radialEraser,
                    radius = clearRadius,
                    center = cell.center,
                    blendMode = BlendMode.Clear
                )
            }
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

        // 4. Privacy Citadel Cloak: Render opaque shield seals over active citadel zones
        projectedCitadels.forEach { citadel ->
            if (citadel.isCloakActive) {
                val sealFill = Color(0xFF141419)
                val outerStroke = Stroke(width = 2.dp.toPx())
                val innerStroke = Stroke(width = 1.dp.toPx())

                withTransform({
                    if (verticalScale < 0.98f) {
                        scale(scaleX = 1.0f, scaleY = verticalScale, pivot = citadel.center)
                    }
                }) {
                    // Draw solid masking circle over the cleared roads to protect home address
                    drawCircle(
                        color = sealFill,
                        radius = citadel.radiusPx,
                        center = citadel.center
                    )

                    // Double cyan border
                    drawCircle(
                        color = MatrixCyan.copy(alpha = 0.85f),
                        radius = citadel.radiusPx,
                        center = citadel.center,
                        style = outerStroke
                    )
                    drawCircle(
                        color = MatrixCyan.copy(alpha = 0.40f),
                        radius = citadel.radiusPx * 0.92f,
                        center = citadel.center,
                        style = innerStroke
                    )

                    // Draw central octagonal citadel seal icon
                    val iconRadius = 14.dp.toPx()
                    val octPath = Path()
                    for (i in 0 until 8) {
                        val angle = (i * Math.PI / 4.0).toFloat()
                        val x = citadel.center.x + iconRadius * cos(angle)
                        val y = citadel.center.y + iconRadius * sin(angle)
                        if (i == 0) octPath.moveTo(x, y) else octPath.lineTo(x, y)
                    }
                    octPath.close()

                    drawPath(
                        path = octPath,
                        color = MatrixCyan,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }
        }

        // 5. Discoverable Fog Relics: Render beacon pins
        projectedRelics.forEach { relic ->
            val beaconColor = if (relic.isDiscovered) MatrixCyan else Color(0xFFFFD600)
            val pulseRadius = 12.dp.toPx()

            // Outer pulse ring
            drawCircle(
                color = beaconColor.copy(alpha = 0.35f),
                radius = pulseRadius,
                center = relic.center
            )
            // Center pin
            drawCircle(
                color = beaconColor,
                radius = 5.dp.toPx(),
                center = relic.center
            )
        }
    }
}
