package com.fogofwar.explorer.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.net.Uri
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fogofwar.explorer.FogOfWarApplication
import com.fogofwar.explorer.data.ExplorationRepository
import com.fogofwar.explorer.data.HomeBaseManager
import com.fogofwar.explorer.data.preferences.ReconSettings
import com.fogofwar.explorer.data.preferences.ReconSettingsDataStore
import com.fogofwar.explorer.domain.DetectedTimelineFile
import com.fogofwar.explorer.domain.SectorMetricsCalculator
import com.fogofwar.explorer.domain.SpatialIndexer
import com.fogofwar.explorer.domain.SpatialIndexerFactory
import com.fogofwar.explorer.domain.TimelineAutomationManager
import com.fogofwar.explorer.domain.TimelineImporter
import com.fogofwar.explorer.service.FogTrackerService
import com.fogofwar.explorer.service.TrackerServiceState
import com.fogofwar.explorer.ui.expeditions.ExpeditionsScreen
import com.fogofwar.explorer.ui.hud.BottomHudOverlay
import com.fogofwar.explorer.ui.hud.TopTelemetryBar
import com.fogofwar.explorer.ui.intelligence.IntelligenceScreen
import com.fogofwar.explorer.ui.map.MapWithFogContainer
import com.fogofwar.explorer.ui.navigation.FogBottomNavBar
import com.fogofwar.explorer.ui.navigation.ScreenRoute
import com.fogofwar.explorer.ui.settings.SettingsScreen
import com.fogofwar.explorer.ui.theme.FogOfWarTheme
import com.fogofwar.explorer.data.preferences.MapVisualStyle
import com.fogofwar.explorer.ui.theme.MatrixCyan
import com.fogofwar.explorer.ui.theme.NeonEmerald
import com.fogofwar.explorer.ui.theme.OledPitchBlack
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.mapbox.geojson.Point
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val autoImportTriggered = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as FogOfWarApplication
        val spatialIndexer = SpatialIndexerFactory.get()

        checkAutoImportIntent(intent)

        setContent {
            FogOfWarTheme {
                FogOfWarApp(
                    repository = app.repository,
                    spatialIndexer = spatialIndexer,
                    autoImportTriggered = autoImportTriggered
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        checkAutoImportIntent(intent)
    }

    private fun checkAutoImportIntent(intent: Intent?) {
        if (intent?.getBooleanExtra("EXTRA_AUTO_IMPORT_AFTER_EXPORT", false) == true) {
            autoImportTriggered.value = true
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
fun FogOfWarApp(
    repository: ExplorationRepository,
    spatialIndexer: SpatialIndexer,
    autoImportTriggered: MutableState<Boolean>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val fusedLocationClient = remember { LocationServices.getFusedLocationProviderClient(context) }
    val homeBaseManager = remember { HomeBaseManager(context) }
    val sectorCalculator = remember { SectorMetricsCalculator(spatialIndexer) }
    val timelineImporter = remember { TimelineImporter(spatialIndexer) }
    val automationManager = remember { TimelineAutomationManager(context) }
    val dataStore = remember { ReconSettingsDataStore(context) }

    val settings by dataStore.settingsFlow.collectAsStateWithLifecycle(initialValue = ReconSettings())

    var currentRoute by remember { mutableStateOf(ScreenRoute.Scout.route) }

    // Live GPS telemetry from TrackerServiceState
    val serviceLocation by TrackerServiceState.lastGpsLocation.collectAsStateWithLifecycle()
    val gpsStatusText by TrackerServiceState.gpsStatusText.collectAsStateWithLifecycle()
    val isReconActive by TrackerServiceState.isTracking.collectAsStateWithLifecycle()

    // Persistent database entities
    val unlockedCellIds by repository.unlockedCells.collectAsStateWithLifecycle()
    val canUndo by repository.canUndo.collectAsStateWithLifecycle()
    val citadels by repository.citadelZones.collectAsStateWithLifecycle(initialValue = emptyList())
    val relics by repository.fogRelics.collectAsStateWithLifecycle(initialValue = emptyList())

    var userGpsLocation by remember { mutableStateOf<Location?>(null) }
    var persistentHomeBase by remember { mutableStateOf(homeBaseManager.getHomeBase()) }

    var isScoutBrushEnabled by remember { mutableStateOf(false) }
    var selectedCellId by remember { mutableStateOf(unlockedCellIds.firstOrNull() ?: 0L) }

    // Citadel Creation Modal State
    var showCitadelDialog by remember { mutableStateOf(false) }
    var citadelTargetPoint by remember { mutableStateOf<Point?>(null) }
    var citadelLabelInput by remember { mutableStateOf("Home Base") }
    var citadelRadiusMeters by remember { mutableFloatStateOf(200f) }

    // Timeline import state
    var detectedTimeline by remember { mutableStateOf<DetectedTimelineFile?>(null) }
    var isImportingTimeline by remember { mutableStateOf(false) }
    var importStatusText by remember { mutableStateOf<String?>(null) }

    fun refreshDetectedTimeline() {
        coroutineScope.launch(Dispatchers.IO) {
            val file = automationManager.findLatestTimelineFile()
            withContext(Dispatchers.Main) {
                detectedTimeline = file
            }
        }
    }

    fun startTimelineStream(inputStream: java.io.InputStream) {
        coroutineScope.launch(Dispatchers.IO) {
            isImportingTimeline = true
            importStatusText = "Streaming Timeline.json archive..."
            try {
                val importedTotal = timelineImporter.parseTimelineStream(
                    inputStream = inputStream,
                    onProgress = { progress ->
                        coroutineScope.launch(Dispatchers.Main) {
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
                    refreshDetectedTimeline()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    importStatusText = "Error: ${e.message}"
                    isImportingTimeline = false
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshDetectedTimeline()
    }

    // Auto-trigger import after Accessibility Service export finishes
    LaunchedEffect(autoImportTriggered.value) {
        if (autoImportTriggered.value) {
            autoImportTriggered.value = false
            withContext(Dispatchers.IO) {
                val file = automationManager.findLatestTimelineFile()
                if (file != null) {
                    val stream = automationManager.openDetectedFileInputStream(file)
                    startTimelineStream(stream)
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
                if (loc != null) userGpsLocation = loc
            }
            fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener { loc ->
                    if (loc != null) userGpsLocation = loc
                }
        }
    }

    val userLocationPoint = remember(userGpsLocation, persistentHomeBase) {
        userGpsLocation?.let { Point.fromLngLat(it.longitude, it.latitude) }
            ?: Point.fromLngLat(persistentHomeBase.longitude, persistentHomeBase.latitude)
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

    val effectiveHomeLat = persistentHomeBase.latitude
    val effectiveHomeLng = persistentHomeBase.longitude

    val initialCenter = remember {
        userLocationPoint ?: Point.fromLngLat(effectiveHomeLng, effectiveHomeLat)
    }

    val sectorStats = remember(unlockedCellIds, effectiveHomeLat, effectiveHomeLng) {
        sectorCalculator.computeStats(effectiveHomeLat, effectiveHomeLng, unlockedCellIds, radiusKm = 5.0)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OledPitchBlack)
    ) {
        // LAYER 1: PERSISTENT MAP VIEW (NEVER DESTROYED ACROSS TAB SWITCHES)
        MapWithFogContainer(
            unlockedCellIds = unlockedCellIds,
            spatialIndexer = spatialIndexer,
            userLocation = userLocationPoint,
            initialCenter = initialCenter,
            mapVisualStyle = settings.mapVisualStyle,
            cameraPitchDegrees = settings.cameraPitchDegrees,
            fogOpacity = settings.fogOpacity,
            featherSharpness = settings.featherSharpness,
            showHexGrid = settings.showHexGrid,
            isScoutBrushEnabled = isScoutBrushEnabled && currentRoute == ScreenRoute.Scout.route,
            citadels = citadels,
            relics = relics,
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
            onMapLongPress = { point ->
                citadelTargetPoint = point
                citadelLabelInput = "Privacy Citadel ${citadels.size + 1}"
                showCitadelDialog = true
            },
            onCycleMapStyle = {
                val styles = MapVisualStyle.entries
                val nextIndex = (styles.indexOf(settings.mapVisualStyle) + 1) % styles.size
                coroutineScope.launch { dataStore.updateMapVisualStyle(styles[nextIndex]) }
            },
            onToggleCameraPitch = {
                val newPitch = if (settings.cameraPitchDegrees > 5f) 0.0f else 40.0f
                coroutineScope.launch { dataStore.updateCameraPitch(newPitch) }
            },
            modifier = Modifier.fillMaxSize()
        )

        // LAYER 2: TAB CONTENT OVERLAYS
        when (currentRoute) {
            ScreenRoute.Scout.route -> {
                // Top Telemetry Bar
                TopTelemetryBar(
                    engineName = spatialIndexer.engineName,
                    currentCellFormatted = spatialIndexer.formatCellId(selectedCellId).takeLast(8),
                    isReconActive = isReconActive,
                    gpsStatusText = gpsStatusText,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.statusBars)
                )

                // Bottom Scout HUD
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
                    fogOpacity = settings.fogOpacity,
                    onToggleFogOpacity = {
                        val newOpacity = if (settings.fogOpacity >= 0.99f) 0.90f else 1.00f
                        coroutineScope.launch { dataStore.updateFogOpacity(newOpacity) }
                    },
                    showHexGrid = settings.showHexGrid,
                    onToggleHexGrid = {
                        coroutineScope.launch { dataStore.updateShowHexGrid(!settings.showHexGrid) }
                    },
                    hasGpsFix = userLocationPoint != null,
                    onSetHomeToCurrentGps = {
                        val loc = userLocationPoint
                        if (loc != null) {
                            homeBaseManager.setHomeBase(loc.latitude(), loc.longitude())
                            persistentHomeBase = homeBaseManager.getHomeBase()
                            repository.clearAll()
                            val realHome = seedHomeBaseCluster(spatialIndexer, loc.latitude(), loc.longitude())
                            repository.unlockCells(realHome, recordForUndo = false)
                            selectedCellId = realHome.firstOrNull() ?: 0L
                            Toast.makeText(context, "Home base relocated to current GPS position!", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Waiting for GPS fix...", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onSeedDemoCorridor = {
                        val centerLat = userLocationPoint?.latitude() ?: 10.6762
                        val centerLng = userLocationPoint?.longitude() ?: 75.9703
                        val demoCells = seedDemoCorridor(spatialIndexer, centerLat, centerLng, unlockedCellIds)
                        repository.unlockCells(demoCells, recordForUndo = true)
                    },
                    onResetHomeCluster = {
                        repository.clearAll()
                        val lat = userLocationPoint?.latitude() ?: 10.6762
                        val lng = userLocationPoint?.longitude() ?: 75.9703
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
                        automationManager.launchLocationSettings()
                    },
                    onImportTimelineClicked = {
                        timelineFilePicker.launch(arrayOf("application/json", "*/*"))
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 68.dp)
                )
            }

            ScreenRoute.Expeditions.route -> {
                ExpeditionsScreen(
                    repository = repository,
                    currentLat = userLocationPoint?.latitude() ?: effectiveHomeLat,
                    currentLng = userLocationPoint?.longitude() ?: effectiveHomeLng,
                    onTrackOnMap = { lat, lng ->
                        currentRoute = ScreenRoute.Scout.route
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 68.dp)
                )
            }

            ScreenRoute.Intelligence.route -> {
                IntelligenceScreen(
                    repository = repository,
                    homeBaseLat = effectiveHomeLat,
                    homeBaseLng = effectiveHomeLng,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 68.dp)
                )
            }

            ScreenRoute.Settings.route -> {
                SettingsScreen(
                    repository = repository,
                    dataStore = dataStore,
                    onImportDetectedFile = { detected ->
                        try {
                            val stream = automationManager.openDetectedFileInputStream(detected)
                            startTimelineStream(stream)
                            currentRoute = ScreenRoute.Scout.route
                        } catch (e: Exception) {
                            Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 68.dp)
                )
            }
        }

        // LAYER 3: PERSISTENT OLED BOTTOM NAVIGATION BAR
        FogBottomNavBar(
            currentRoute = currentRoute,
            onTabSelected = { selected ->
                currentRoute = selected.route
            },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    // Modal: Create Privacy Citadel Zone
    if (showCitadelDialog && citadelTargetPoint != null) {
        val target = citadelTargetPoint!!
        AlertDialog(
            onDismissRequest = { showCitadelDialog = false },
            title = {
                Text(
                    text = "CREATE PRIVACY CITADEL",
                    color = MatrixCyan,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            },
            text = {
                Column {
                    Text(
                        text = "Citadel cloaks mask your exact address with an opaque security seal on map screenshots.",
                        color = Color.LightGray,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = citadelLabelInput,
                        onValueChange = { citadelLabelInput = it },
                        label = { Text("Citadel Label", color = Color.Gray) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Mask Radius", color = Color.White, fontSize = 12.sp)
                        Text(text = "%.0fm".format(citadelRadiusMeters), color = MatrixCyan, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                    Slider(
                        value = citadelRadiusMeters,
                        onValueChange = { citadelRadiusMeters = it },
                        valueRange = 100f..400f,
                        colors = SliderDefaults.colors(thumbColor = MatrixCyan, activeTrackColor = MatrixCyan)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCitadelDialog = false
                        coroutineScope.launch {
                            repository.addCitadel(
                                label = citadelLabelInput.ifBlank { "Privacy Citadel" },
                                lat = target.latitude(),
                                lng = target.longitude(),
                                radiusMeters = citadelRadiusMeters
                            )
                            Toast.makeText(context, "Privacy Citadel Cloak Activated!", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MatrixCyan, contentColor = Color.Black)
                ) {
                    Text(text = "CREATE CLOAK", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCitadelDialog = false }) {
                    Text(text = "CANCEL", color = Color.White)
                }
            },
            containerColor = Color(0xFF141419)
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
