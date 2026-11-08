package com.fogofwar.explorer.ui.hud

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fogofwar.explorer.ui.theme.*

@Composable
fun TopTelemetryBar(
    engineName: String,
    currentCellFormatted: String,
    isReconActive: Boolean,
    gpsStatusText: String,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "Pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "PulseScale"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(16.dp),
        color = GlassSlateSurface,
        border = BorderStroke(1.dp, HexGridBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .scale(if (isReconActive) pulseScale else 1.0f)
                        .clip(CircleShape)
                        .background(
                            when {
                                isReconActive && gpsStatusText.contains("LOCKED") -> PrimaryNeonEmerald
                                isReconActive && gpsStatusText.contains("WEAK") -> WarningDriftAmber
                                isReconActive -> MatrixCyan
                                else -> TextMuted
                            }
                        )
                )
                Column {
                    Text(
                        text = if (isReconActive) gpsStatusText else "FOG OF WAR // PIXEL 10a",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.1.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = when {
                            isReconActive && gpsStatusText.contains("LOCKED") -> PrimaryNeonEmerald
                            isReconActive && gpsStatusText.contains("WEAK") -> WarningDriftAmber
                            else -> TextPrimary
                        }
                    )
                    Text(
                        text = engineName,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace
                        ),
                        color = TextSecondary
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = GlassSlateCard,
                border = BorderStroke(1.dp, BorderDark)
            ) {
                Text(
                    text = "0x$currentCellFormatted",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace
                    ),
                    color = MatrixCyan,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
fun BottomHudOverlay(
    unlockedCount: Int,
    sectorStats: com.fogofwar.explorer.domain.SectorStats,
    isReconActive: Boolean,
    onToggleRecon: () -> Unit,
    isScoutBrushEnabled: Boolean,
    onToggleScoutBrush: () -> Unit,
    canUndo: Boolean,
    onUndoBrush: () -> Unit,
    fogOpacity: Float,
    onToggleFogOpacity: () -> Unit,
    showHexGrid: Boolean,
    onToggleHexGrid: () -> Unit,
    hasGpsFix: Boolean,
    onSetHomeToCurrentGps: () -> Unit,
    onSeedDemoCorridor: () -> Unit,
    onResetHomeCluster: () -> Unit,
    isImportingTimeline: Boolean,
    importStatusText: String?,
    detectedTimeline: com.fogofwar.explorer.domain.DetectedTimelineFile?,
    onAutoImportDetectedClicked: () -> Unit,
    onOpenTimelineSettingsClicked: () -> Unit,
    onImportTimelineClicked: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(false) }

    val animatedProgress by animateFloatAsState(
        targetValue = minOf(1.0f, sectorStats.sectorExploredPercent / 100f),
        label = "ExploredProgress"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = RoundedCornerShape(24.dp),
        color = GlassSlateSurface,
        border = BorderStroke(1.dp, if (isReconActive) PrimaryNeonEmerald else HexGridBorder),
        shadowElevation = 14.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            // Header Row: Sector Metric + Recon Foreground Service Toggle Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "LOCAL 5KM SECTOR",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.sp
                        ),
                        color = TextSecondary
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "%.2f%%".format(sectorStats.sectorExploredPercent),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace
                            ),
                            color = PrimaryNeonEmerald
                        )
                        Text(
                            text = "(${sectorStats.homeSectorUnlockedCells}/${sectorStats.totalSectorCells})",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace
                            ),
                            color = TextSecondary,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }
                }

                // Explicit Foreground GPS Recon Toggle Button (Start / Stop Exploring)
                Button(
                    onClick = onToggleRecon,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isReconActive) PrimaryNeonEmerald else GlassSlateCard,
                        contentColor = if (isReconActive) OledPitchBlack else PrimaryNeonEmerald
                    ),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, PrimaryNeonEmerald),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = if (isReconActive) "PAUSE RECON" else "START RECON",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Neon Progress Bar
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
                color = PrimaryNeonEmerald,
                trackColor = GlassSlateCard
            )

            // Global exploration summary banner
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "TOTAL FOOTPRINT: ${sectorStats.totalUnlockedCells} HEXES",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp
                    ),
                    color = TextSecondary
                )
                Text(
                    text = "AREA: %.2f KM²".format(sectorStats.totalAreaKm2),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp
                    ),
                    color = MatrixCyan
                )
            }

            // Timeline import progress ticker
            if (isImportingTimeline || importStatusText != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = GlassSlateCard,
                    border = BorderStroke(1.dp, if (isImportingTimeline) MatrixCyan else BorderDark),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isImportingTimeline) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                color = MatrixCyan,
                                strokeWidth = 1.5.dp
                            )
                        }
                        Text(
                            text = importStatusText ?: "Processing timeline archive...",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            ),
                            color = MatrixCyan
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Action & Settings Row (Brush, Undo, Shroud Mode, Grid, Drawer)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Scout Brush Toggle Pill Button
                Button(
                    onClick = onToggleScoutBrush,
                    modifier = Modifier.weight(1.1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isScoutBrushEnabled) SecondaryRecon else GlassSlateCard,
                        contentColor = if (isScoutBrushEnabled) OledPitchBlack else TextPrimary
                    ),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderDark),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) {
                    Text(
                        text = if (isScoutBrushEnabled) "BRUSH: ON" else "BRUSH: OFF",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }

                // Undo Brush Stroke Button
                OutlinedButton(
                    onClick = onUndoBrush,
                    enabled = canUndo,
                    modifier = Modifier.weight(0.9f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (canUndo) WarningDriftAmber else BorderDark),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = if (canUndo) WarningDriftAmber else TextMuted,
                        disabledContentColor = TextMuted.copy(alpha = 0.4f)
                    ),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) {
                    Text(
                        text = "UNDO",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }

                // Shroud Mode Toggle (90% Ghost vs 100% OLED)
                OutlinedButton(
                    onClick = onToggleFogOpacity,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderDark),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = TextPrimary
                    ),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) {
                    Text(
                        text = if (fogOpacity >= 0.99f) "100% OLED" else "90% GHOST",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace
                        )
                    )
                }

                // Hex Grid Toggle
                OutlinedButton(
                    onClick = onToggleHexGrid,
                    modifier = Modifier.weight(0.9f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderDark),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = if (showHexGrid) MatrixCyan else TextMuted
                    ),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) {
                    Text(
                        text = if (showHexGrid) "GRID: ON" else "GRID: OFF",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace
                        )
                    )
                }

                // Expand Drawer Toggle
                OutlinedButton(
                    onClick = { isExpanded = !isExpanded },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderDark),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (isExpanded) "▲" else "▼",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }

            // Expandable Drawer for Demo & Reset Actions
            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                ) {
                    HorizontalDivider(color = BorderDark, thickness = 1.dp)
                    Spacer(modifier = Modifier.height(10.dp))

                    // Center Home on Real GPS Button
                    Button(
                        onClick = onSetHomeToCurrentGps,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (hasGpsFix) PrimaryNeonEmerald else GlassSlateCard,
                            contentColor = if (hasGpsFix) OledPitchBlack else PrimaryNeonEmerald
                        ),
                        border = BorderStroke(1.dp, PrimaryNeonEmerald)
                    ) {
                        Text(
                            text = if (hasGpsFix) "RELOCATE HOME TO CURRENT GPS" else "ACQUIRING GPS POSITION...",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // 1-Tap Auto-Import Detected Timeline.json (if present in Downloads)
                    if (detectedTimeline != null) {
                        Button(
                            onClick = onAutoImportDetectedClicked,
                            enabled = !isImportingTimeline,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PrimaryNeonEmerald.copy(alpha = 0.15f),
                                contentColor = PrimaryNeonEmerald
                            ),
                            border = BorderStroke(1.dp, PrimaryNeonEmerald)
                        ) {
                            Text(
                                text = "⚡ AUTO-IMPORT ${detectedTimeline.name} (${detectedTimeline.sizeFormatted})",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    // 1-Tap System Location Settings Shortcut
                    Button(
                        onClick = onOpenTimelineSettingsClicked,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlassSlateCard,
                            contentColor = TextPrimary
                        ),
                        border = BorderStroke(1.dp, BorderDark)
                    ) {
                        Text(
                            text = "OPEN SYSTEM LOCATION SERVICES",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }

                    Text(
                        text = "Path: Location services ➔ Timeline ➔ Export timeline data",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                        color = TextSecondary,
                        modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 4.dp)
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // Browse/Pick Manual JSON File
                    OutlinedButton(
                        onClick = onImportTimelineClicked,
                        enabled = !isImportingTimeline,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MatrixCyan
                        ),
                        border = BorderStroke(1.dp, MatrixCyan)
                    ) {
                        Text(
                            text = if (isImportingTimeline) "IMPORTING TIMELINE ARCHIVE..." else "CHOOSE TIMELINE.JSON MANUALLY",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onSeedDemoCorridor,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GlassSlateCard,
                                contentColor = MatrixCyan
                            ),
                            border = BorderStroke(1.dp, MatrixCyan)
                        ) {
                            Text(
                                text = "SEED TRAIL",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace
                                )
                            )
                        }

                        Button(
                            onClick = onResetHomeCluster,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GlassSlateCard,
                                contentColor = WarningDriftAmber
                            ),
                            border = BorderStroke(1.dp, WarningDriftAmber)
                        ) {
                            Text(
                                text = "RESET BASE",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "GPS auto-centers on your physical coordinates. Use 'RELOCATE HOME TO CURRENT GPS' to set your local base right where you stand.",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = TextMuted,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}
