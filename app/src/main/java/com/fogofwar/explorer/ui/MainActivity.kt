package com.fogofwar.explorer.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fogofwar.explorer.FogOfWarApplication
import com.fogofwar.explorer.data.ExplorationRepository
import com.fogofwar.explorer.domain.SpatialIndexer
import com.fogofwar.explorer.domain.SpatialIndexerFactory
import com.fogofwar.explorer.service.FogTrackerService
import com.fogofwar.explorer.service.TrackerServiceState
import com.fogofwar.explorer.ui.hud.BottomHudOverlay
import com.fogofwar.explorer.ui.hud.TopTelemetryBar
import com.fogofwar.explorer.ui.map.MapWithFogContainer
import com.fogofwar.explorer.ui.theme.FogOfWarTheme
import com.fogofwar.explorer.ui.theme.OledPitchBlack

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as FogOfWarApplication
        val spatialIndexer = SpatialIndexerFactory.get()

        setContent {
            FogOfWarTheme {
                FogOfWarApp(
                    repository = app.repository,
                    spatialIndexer = spatialIndexer
                )
            }
        }
    }
}

@Composable
fun FogOfWarApp(
    repository: ExplorationRepository,
    spatialIndexer: SpatialIndexer,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    // Observe persistent unlocked cells from Room / in-memory cache
    val unlockedCellIds by repository.unlockedCells.collectAsStateWithLifecycle()

    // Observe foreground GPS tracking state
    val isReconActive by TrackerServiceState.isTracking.collectAsStateWithLifecycle()

    // Observe Undo state for brush strokes
    val canUndo by repository.canUndo.collectAsStateWithLifecycle()

    // Auto-seed initial home base cluster on very first launch if DB is empty
    LaunchedEffect(unlockedCellIds) {
        if (unlockedCellIds.isEmpty()) {
            val initial = seedHomeBaseCluster(spatialIndexer)
            repository.unlockCells(initial, recordForUndo = false)
        }
    }

    var selectedCellId by remember {
        mutableStateOf(unlockedCellIds.firstOrNull() ?: 0L)
    }

    LaunchedEffect(unlockedCellIds) {
        if (selectedCellId == 0L && unlockedCellIds.isNotEmpty()) {
            selectedCellId = unlockedCellIds.first()
        }
    }

    var fogOpacity by remember { mutableFloatStateOf(0.90f) }
    var showHexGrid by remember { mutableStateOf(true) }
    var isScoutBrushEnabled by remember { mutableStateOf(false) }

    // Sequential Permission Request Launcher (Fine Location + Notifications)
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineLocationGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        if (fineLocationGranted) {
            FogTrackerService.startService(context)
            Toast.makeText(context, "Recon tracking active in background", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Location permission required for Recon tracking", Toast.LENGTH_LONG).show()
        }
    }

    fun toggleReconService() {
        if (isReconActive) {
            FogTrackerService.stopService(context)
            Toast.makeText(context, "Recon tracking paused", Toast.LENGTH_SHORT).show()
        } else {
            val fineLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val permissionsNeeded = mutableListOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permissionsNeeded.add(Manifest.permission.POST_NOTIFICATIONS)
            }

            if (fineLoc) {
                FogTrackerService.startService(context)
                Toast.makeText(context, "Recon tracking active in background", Toast.LENGTH_SHORT).show()
            } else {
                permissionLauncher.launch(permissionsNeeded.toTypedArray())
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OledPitchBlack)
    ) {
        // 1. MapLibre View + Fog Overlay Canvas
        MapWithFogContainer(
            unlockedCellIds = unlockedCellIds,
            spatialIndexer = spatialIndexer,
            fogOpacity = fogOpacity,
            showHexGrid = showHexGrid,
            isScoutBrushEnabled = isScoutBrushEnabled,
            onCellsUnlocked = { newCells ->
                // Real-time canvas unlock while dragging
                if (newCells.isNotEmpty()) {
                    repository.unlockCells(newCells, recordForUndo = false)
                }
            },
            onBrushStrokeFinished = { strokeCells ->
                // Complete stroke recorded for undo
                if (strokeCells.isNotEmpty()) {
                    repository.unlockCells(strokeCells, recordForUndo = true)
                }
            },
            onSelectedCellChanged = { cell ->
                selectedCellId = cell
            },
            modifier = Modifier.fillMaxSize()
        )

        // 2. Top Telemetry Bar (Pixel 10a / Android 17 / H3 Cell info / Recon Pulse)
        TopTelemetryBar(
            engineName = spatialIndexer.engineName,
            currentCellFormatted = spatialIndexer.formatCellId(selectedCellId).takeLast(8),
            isReconActive = isReconActive,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
        )

        // 3. Bottom Glassmorphic HUD (Explored %, Start/Stop Recon, Brush, Undo, Fog Controls)
        BottomHudOverlay(
            unlockedCount = unlockedCellIds.size,
            totalSectorHexes = 420,
            isReconActive = isReconActive,
            onToggleRecon = { toggleReconService() },
            isScoutBrushEnabled = isScoutBrushEnabled,
            onToggleScoutBrush = {
                isScoutBrushEnabled = !isScoutBrushEnabled
            },
            canUndo = canUndo,
            onUndoBrush = {
                val reverted = repository.undoLastBrush()
                if (reverted > 0) {
                    Toast.makeText(context, "Undid stroke ($reverted hexes reverted)", Toast.LENGTH_SHORT).show()
                }
            },
            fogOpacity = fogOpacity,
            onToggleFogOpacity = {
                fogOpacity = if (fogOpacity >= 0.99f) 0.90f else 1.00f
            },
            showHexGrid = showHexGrid,
            onToggleHexGrid = {
                showHexGrid = !showHexGrid
            },
            onSeedDemoCorridor = {
                val demoCells = seedDemoCorridor(spatialIndexer, unlockedCellIds)
                repository.unlockCells(demoCells, recordForUndo = true)
            },
            onResetHomeCluster = {
                repository.clearAll()
                val freshHome = seedHomeBaseCluster(spatialIndexer)
                repository.unlockCells(freshHome, recordForUndo = false)
                selectedCellId = freshHome.firstOrNull() ?: 0L
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
        )
    }
}

private fun seedHomeBaseCluster(indexer: SpatialIndexer): Set<Long> {
    val baseLat = 12.9716
    val baseLng = 77.5946
    val centerCell = indexer.latLngToCell(baseLat, baseLng)
    val cells = mutableSetOf(centerCell)

    val radialOffsets = listOf(
        Pair(0.00058, 0.0), Pair(-0.00058, 0.0),
        Pair(0.0, 0.00058), Pair(0.0, -0.00058),
        Pair(0.00050, 0.00050), Pair(-0.00050, -0.00050),
        Pair(0.00050, -0.00050), Pair(-0.00050, 0.00050),
        Pair(0.00110, 0.0), Pair(-0.00110, 0.0),
        Pair(0.0, 0.00110), Pair(0.0, -0.00110),
        Pair(0.00100, 0.00060), Pair(-0.00100, -0.00060),
        Pair(0.00060, 0.00100), Pair(-0.00060, -0.00100),
        Pair(0.00150, 0.00020), Pair(-0.00150, -0.00020)
    )

    for ((dLat, dLng) in radialOffsets) {
        cells.add(indexer.latLngToCell(baseLat + dLat, baseLng + dLng))
    }
    return cells
}

private fun seedDemoCorridor(indexer: SpatialIndexer, current: Set<Long>): Set<Long> {
    val waypoints = listOf(
        Pair(12.9716, 77.5946),
        Pair(12.9738, 77.5965),
        Pair(12.9768, 77.5992),
        Pair(12.9802, 77.6020),
        Pair(12.9836, 77.6055),
        Pair(12.9818, 77.6098),
        Pair(12.9785, 77.6135)
    )

    val updated = current.toMutableSet()
    for (i in 0 until waypoints.size - 1) {
        val start = indexer.latLngToCell(waypoints[i].first, waypoints[i].second)
        val end = indexer.latLngToCell(waypoints[i + 1].first, waypoints[i + 1].second)
        val corridor = indexer.gridPathCells(start, end)
        updated.addAll(corridor)
    }
    return updated
}
