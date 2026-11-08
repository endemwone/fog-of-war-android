package com.fogofwar.explorer.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.net.Uri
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
import com.fogofwar.explorer.data.HomeBaseManager
import com.fogofwar.explorer.domain.DetectedTimelineFile
import com.fogofwar.explorer.domain.SectorMetricsCalculator
import com.fogofwar.explorer.domain.SpatialIndexer
import com.fogofwar.explorer.domain.SpatialIndexerFactory
import com.fogofwar.explorer.domain.TimelineAutomationManager
import com.fogofwar.explorer.domain.TimelineImporter
import com.fogofwar.explorer.service.FogTrackerService
import com.fogofwar.explorer.service.TrackerServiceState
import com.fogofwar.explorer.ui.hud.BottomHudOverlay
import com.fogofwar.explorer.ui.hud.TopTelemetryBar
import com.fogofwar.explorer.ui.map.MapWithFogContainer
import com.fogofwar.explorer.ui.theme.FogOfWarTheme
import com.fogofwar.explorer.ui.theme.OledPitchBlack
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.geometry.LatLng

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

@SuppressLint("MissingPermission")
@Composable
fun FogOfWarApp(
    repository: ExplorationRepository,
    spatialIndexer: SpatialIndexer,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val fusedLocationClient = remember { LocationServices.getFusedLocationProviderClient(context) }
    val homeBaseManager = remember { HomeBaseManager(context) }
    val sectorCalculator = remember { SectorMetricsCalculator(spatialIndexer) }
    val timelineImporter = remember { TimelineImporter(spatialIndexer) }
    val automationManager = remember { TimelineAutomationManager(context) }

    // Live GPS telemetry from TrackerServiceState
    val serviceLocation by TrackerServiceState.lastGpsLocation.collectAsStateWithLifecycle()
    val gpsStatusText by TrackerServiceState.gpsStatusText.collectAsStateWithLifecycle()
    val isReconActive by TrackerServiceState.isTracking.collectAsStateWithLifecycle()

    // Persistent unlocked cells & undo capability
    val unlockedCellIds by repository.unlockedCells.collectAsStateWithLifecycle()
    val canUndo by repository.canUndo.collectAsStateWithLifecycle()

    var userGpsLocation by remember { mutableStateOf<Location?>(null) }
    var persistentHomeBase by remember { mutableStateOf(homeBaseManager.getHomeBase()) }

    // Auto-detect timeline file in Downloads
    var detectedTimeline by remember { mutableStateOf<DetectedTimelineFile?>(null) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            detectedTimeline = automationManager.findLatestTimelineFile()
        }
    }

    // Timeline import state
    var isImportingTimeline by remember { mutableStateOf(false) }
    var importStatusText by remember { mutableStateOf<String?>(null) }

    fun startTimelineStream(inputStream: java.io.InputStream) {
        coroutineScope.launch(Dispatchers.IO) {
            isImportingTimeline = true
            importStatusText = "Streaming Timeline.json archive..."
            try {
                val importedTotal = timelineImporter.parseTimelineStream(
                    inputStream = inputStream,
                    onProgress = { progress ->
                        withContext(Dispatchers.Main) {
                            importStatusText = if (progress.isComplete) {
                                "Import complete! ${progress.cellsGenerated} footprints added."
                            } else {
                                "Importing: ${progress.pointsParsed} points (${progress.cellsGenerated} hexes)..."
                            }
                        }
                    },
                    onBatchReady = { batch ->
                        repository.importBatchCells(batch)
                    }
                )
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Import complete: $importedTotal cells cleared!", Toast.LENGTH_LONG).show()
                    isImportingTimeline = false
                    detectedTimeline = automationManager.findLatestTimelineFile()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    importStatusText = "Error: ${e.message}"
                    isImportingTimeline = false
                }
            }
        }
    }

    val timelineFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val stream = context.contentResolver.openInputStream(uri)
            if (stream != null) {
                startTimelineStream(stream)
            } else {
                Toast.makeText(context, "Unable to read selected file", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Update userGpsLocation whenever service delivers a fresh location
    LaunchedEffect(serviceLocation) {
        if (serviceLocation != null) {
            userGpsLocation = serviceLocation
        }
    }

    // Query immediate device location on launch if permission is granted
    val hasLocationPermission = remember {
        derivedStateOf {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    LaunchedEffect(hasLocationPermission.value) {
        if (hasLocationPermission.value) {
            fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) {
                    userGpsLocation = loc
                }
            }
            fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener { loc ->
                    if (loc != null) {
                        userGpsLocation = loc
                    }
                }
        }
    }

    val userLatLng = remember(userGpsLocation) {
        userGpsLocation?.let { LatLng(it.latitude, it.longitude) }
    }

    // Auto-seed initial cluster around user's real GPS position once discovered
    var hasSeededRealGpsHome by remember { mutableStateOf(false) }
    LaunchedEffect(userGpsLocation, unlockedCellIds) {
        val loc = userGpsLocation
        if (loc != null && !hasSeededRealGpsHome && unlockedCellIds.isEmpty()) {
            hasSeededRealGpsHome = true
            val realHome = seedHomeBaseCluster(spatialIndexer, loc.latitude, loc.longitude)
            repository.unlockCells(realHome, recordForUndo = false)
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

    // Sequential Permission Request Launcher
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineLocationGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        if (fineLocationGranted) {
            fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) userGpsLocation = loc
            }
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

    // Default center uses user's real coordinates if known, or fallback
    val initialCenter = remember {
        userLatLng ?: LatLng(10.6762, 75.9703) // Default to real device coordinates
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OledPitchBlack)
    ) {
        // 1. MapLibre View + Fog Overlay Canvas + Pulsing GPS Beacon
        MapWithFogContainer(
            unlockedCellIds = unlockedCellIds,
            spatialIndexer = spatialIndexer,
            userLocation = userLatLng,
            initialCenter = initialCenter,
            fogOpacity = fogOpacity,
            showHexGrid = showHexGrid,
            isScoutBrushEnabled = isScoutBrushEnabled,
            onCellsUnlocked = { newCells ->
                if (newCells.isNotEmpty()) {
                    repository.unlockCells(newCells, recordForUndo = false)
                }
            },
            onBrushStrokeFinished = { strokeCells ->
                if (strokeCells.isNotEmpty()) {
                    repository.unlockCells(strokeCells, recordForUndo = true)
                }
            },
            onSelectedCellChanged = { cell ->
                selectedCellId = cell
            },
            modifier = Modifier.fillMaxSize()
        )

        // 2. Top Telemetry Bar (GPS Status, Engine, Active Hex)
        TopTelemetryBar(
            engineName = spatialIndexer.engineName,
            currentCellFormatted = spatialIndexer.formatCellId(selectedCellId).takeLast(8),
            isReconActive = isReconActive,
            gpsStatusText = gpsStatusText,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
        )

        // Compute real-time 5km sector metrics around Home Base
        val effectiveHomeLat = persistentHomeBase.latitude
        val effectiveHomeLng = persistentHomeBase.longitude
        val sectorStats = remember(unlockedCellIds, effectiveHomeLat, effectiveHomeLng) {
            sectorCalculator.computeStats(effectiveHomeLat, effectiveHomeLng, unlockedCellIds, radiusKm = 5.0)
        }

        // 3. Bottom Glassmorphic HUD
        BottomHudOverlay(
            unlockedCount = unlockedCellIds.size,
            sectorStats = sectorStats,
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
            hasGpsFix = userLatLng != null,
            onSetHomeToCurrentGps = {
                val loc = userLatLng
                if (loc != null) {
                    homeBaseManager.setHomeBase(loc.latitude, loc.longitude)
                    persistentHomeBase = homeBaseManager.getHomeBase()
                    repository.clearAll()
                    val realHome = seedHomeBaseCluster(spatialIndexer, loc.latitude, loc.longitude)
                    repository.unlockCells(realHome, recordForUndo = false)
                    selectedCellId = realHome.firstOrNull() ?: 0L
                    Toast.makeText(context, "Home base relocated to current GPS position!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Waiting for GPS fix...", Toast.LENGTH_SHORT).show()
                }
            },
            onSeedDemoCorridor = {
                val centerLat = userLatLng?.latitude ?: 10.6762
                val centerLng = userLatLng?.longitude ?: 75.9703
                val demoCells = seedDemoCorridor(spatialIndexer, centerLat, centerLng, unlockedCellIds)
                repository.unlockCells(demoCells, recordForUndo = true)
            },
            onResetHomeCluster = {
                repository.clearAll()
                val lat = userLatLng?.latitude ?: 10.6762
                val lng = userLatLng?.longitude ?: 75.9703
                val freshHome = seedHomeBaseCluster(spatialIndexer, lat, lng)
                repository.unlockCells(freshHome, recordForUndo = false)
                selectedCellId = freshHome.firstOrNull() ?: 0L
            },
            isImportingTimeline = isImportingTimeline,
            importStatusText = importStatusText,
            detectedTimeline = detectedTimeline,
            onAutoImportDetectedClicked = {
                val detected = detectedTimeline
                if (detected != null) {
                    try {
                        val stream = automationManager.openDetectedFileInputStream(detected)
                        startTimelineStream(stream)
                    } catch (e: Exception) {
                        Toast.makeText(context, "Error opening detected file: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onOpenTimelineSettingsClicked = {
                automationManager.launchGoogleMapsTimeline()
            },
            onImportTimelineClicked = {
                timelineFilePicker.launch(arrayOf("application/json", "*/*"))
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
        )
    }
}

private fun seedHomeBaseCluster(
    indexer: SpatialIndexer,
    baseLat: Double,
    baseLng: Double
): Set<Long> {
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

private fun seedDemoCorridor(
    indexer: SpatialIndexer,
    centerLat: Double,
    centerLng: Double,
    current: Set<Long>
): Set<Long> {
    val waypoints = listOf(
        Pair(centerLat, centerLng),
        Pair(centerLat + 0.0022, centerLng + 0.0019),
        Pair(centerLat + 0.0052, centerLng + 0.0046),
        Pair(centerLat + 0.0086, centerLng + 0.0074),
        Pair(centerLat + 0.0120, centerLng + 0.0109),
        Pair(centerLat + 0.0102, centerLng + 0.0152),
        Pair(centerLat + 0.0069, centerLng + 0.0189)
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
