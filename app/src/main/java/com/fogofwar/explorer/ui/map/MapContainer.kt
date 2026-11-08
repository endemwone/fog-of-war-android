package com.fogofwar.explorer.ui.map

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.fogofwar.explorer.data.CitadelZoneEntity
import com.fogofwar.explorer.data.FogRelicEntity
import com.fogofwar.explorer.data.preferences.MapVisualStyle
import com.fogofwar.explorer.domain.SpatialIndexer
import com.fogofwar.explorer.ui.theme.*
import com.mapbox.bindgen.Value
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.CoordinateBounds
import com.mapbox.maps.EdgeInsets
import com.mapbox.maps.MapboxMap as NativeMapboxMap
import com.mapbox.maps.ScreenCoordinate
import com.mapbox.maps.Style
import com.mapbox.maps.extension.compose.MapEffect
import com.mapbox.maps.extension.compose.MapboxMap
import com.mapbox.maps.extension.compose.animation.viewport.rememberMapViewportState
import com.mapbox.maps.plugin.locationcomponent.location
import com.mapbox.maps.plugin.animation.MapAnimationOptions
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.max

/**
 * 60-120 FPS Mapbox Maps SDK v11 Container integrated with FogOverlayCanvas.
 * - Persistent map lifecycle across tab switches
 * - High-speed bulk JNI coordinate projection (pixelsForCoordinates)
 * - 3D Pitch Perspective Support (0° - 45°)
 * - Multi-style switcher: STANDARD_3D_NIGHT, OLED_DARK_MATTER, SATELLITE_RECON_HYBRID
 */
@Composable
fun MapWithFogContainer(
    unlockedCellIds: Set<Long>,
    spatialIndexer: SpatialIndexer,
    userLocation: Point?,
    initialCenter: Point,
    mapVisualStyle: MapVisualStyle = MapVisualStyle.STANDARD_3D_NIGHT,
    cameraPitchDegrees: Float = 0.0f,
    fogOpacity: Float,
    featherSharpness: Float = 0.65f,
    showHexGrid: Boolean,
    isScoutBrushEnabled: Boolean,
    citadels: List<CitadelZoneEntity> = emptyList(),
    relics: List<FogRelicEntity> = emptyList(),
    onCellsUnlocked: (List<Long>) -> Unit,
    onBrushStrokeFinished: (List<Long>) -> Unit,
    onSelectedCellChanged: (Long) -> Unit,
    onMapLongPress: ((Point) -> Unit)? = null,
    onCycleMapStyle: (() -> Unit)? = null,
    onToggleCameraPitch: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    var nativeMapInstance by remember { mutableStateOf<NativeMapboxMap?>(null) }
    var cameraRevision by remember { mutableIntStateOf(0) }
    var lastBrushCellId by remember { mutableStateOf<Long?>(null) }
    val currentStrokeCells = remember { mutableStateListOf<Long>() }

    val mapViewportState = rememberMapViewportState {
        setCameraOptions {
            center(initialCenter)
            zoom(15.2)
            pitch(cameraPitchDegrees.toDouble())
        }
    }

    // Smoothly animate camera pitch when updated from settings / HUD
    LaunchedEffect(cameraPitchDegrees) {
        val currentCenter = mapViewportState.cameraState?.center ?: return@LaunchedEffect
        val currentZoom = mapViewportState.cameraState?.zoom ?: 15.0
        val currentBearing = mapViewportState.cameraState?.bearing ?: 0.0
        mapViewportState.easeTo(
            cameraOptions = CameraOptions.Builder()
                .center(currentCenter)
                .zoom(currentZoom)
                .bearing(currentBearing)
                .pitch(cameraPitchDegrees.toDouble())
                .build(),
            animationOptions = MapAnimationOptions.mapAnimationOptions {
                duration(500)
            }
        )
    }

    // Auto-center on user GPS position when first available
    var hasCenteredOnUser by remember { mutableStateOf(false) }
    LaunchedEffect(userLocation) {
        if (userLocation != null && !hasCenteredOnUser) {
            hasCenteredOnUser = true
            mapViewportState.flyTo(
                cameraOptions = CameraOptions.Builder()
                    .center(userLocation)
                    .zoom(15.5)
                    .pitch(cameraPitchDegrees.toDouble())
                    .build(),
                animationOptions = MapAnimationOptions.mapAnimationOptions {
                    duration(1200)
                }
            )
        }
    }

    // High-performance bulk coordinate projection
    val cameraPitch = mapViewportState.cameraState?.pitch?.toFloat() ?: cameraPitchDegrees

    val projectedCells = remember(unlockedCellIds.size, cameraRevision, nativeMapInstance, showHexGrid) {
        val map = nativeMapInstance ?: return@remember emptyList()
        val cameraState = map.cameraState

        val bounds: CoordinateBounds? = try {
            map.coordinateBoundsForCamera(
                CameraOptions.Builder()
                    .center(cameraState.center)
                    .zoom(cameraState.zoom)
                    .pitch(cameraState.pitch)
                    .bearing(cameraState.bearing)
                    .build()
            )
        } catch (e: Exception) {
            null
        }

        val latMargin = 0.02
        val lngMargin = 0.02
        val minLat = (bounds?.southwest?.latitude() ?: -90.0) - latMargin
        val maxLat = (bounds?.northeast?.latitude() ?: 90.0) + latMargin
        val minLng = (bounds?.southwest?.longitude() ?: -180.0) - lngMargin
        val maxLng = (bounds?.northeast?.longitude() ?: 180.0) + lngMargin

        val visibleCells = mutableListOf<Long>()
        val visiblePoints = mutableListOf<Point>()

        unlockedCellIds.forEach { cellId ->
            val (lat, lng) = spatialIndexer.cellToLatLng(cellId)
            if (lat in minLat..maxLat && lng in minLng..maxLng) {
                visibleCells.add(cellId)
                visiblePoints.add(Point.fromLngLat(lng, lat))
            }
        }

        if (visiblePoints.isEmpty()) {
            return@remember emptyList()
        }

        // Single bulk JNI projection for all visible cell centers
        val screenCoords: List<ScreenCoordinate> = map.pixelsForCoordinates(visiblePoints)

        // Compute base pixel radius based on reference distance
        val center = cameraState.center
        val edgePt = Point.fromLngLat(center.longitude(), center.latitude() + 0.00065)
        val centerPix = map.pixelForCoordinate(center)
        val edgePix = map.pixelForCoordinate(edgePt)
        val baseRadiusPx = max(18f, hypot(edgePix.x - centerPix.x, edgePix.y - centerPix.y).toFloat())

        val result = ArrayList<ProjectedCell>(screenCoords.size)
        val canRenderHexMesh = showHexGrid && cameraState.zoom >= 13.5

        for (i in screenCoords.indices) {
            val sc = screenCoords[i]
            if (sc.x >= -120 && sc.y >= -120) {
                val cellId = visibleCells[i]
                val hexPath = if (canRenderHexMesh) {
                    val boundary = spatialIndexer.cellToBoundary(cellId)
                    if (boundary.isNotEmpty()) {
                        val boundPoints = boundary.map { (bLat, bLng) -> Point.fromLngLat(bLng, bLat) }
                        val boundPixels = map.pixelsForCoordinates(boundPoints)
                        val path = Path()
                        boundPixels.forEachIndexed { idx, bp ->
                            if (idx == 0) path.moveTo(bp.x.toFloat(), bp.y.toFloat())
                            else path.lineTo(bp.x.toFloat(), bp.y.toFloat())
                        }
                        path.close()
                        path
                    } else null
                } else null

                result.add(
                    ProjectedCell(
                        cellId = cellId,
                        center = Offset(sc.x.toFloat(), sc.y.toFloat()),
                        radiusPx = baseRadiusPx,
                        clearanceScale = 1.0f,
                        hexPolygon = hexPath
                    )
                )
            }
        }
        result
    }

    // Convert Citadel Privacy Zones in bulk
    val projectedCitadels = remember(citadels, cameraRevision, nativeMapInstance) {
        val map = nativeMapInstance ?: return@remember emptyList()
        if (citadels.isEmpty()) return@remember emptyList()

        val centerPoints = citadels.map { Point.fromLngLat(it.centerLng, it.centerLat) }
        val edgePoints = citadels.map { Point.fromLngLat(it.centerLng, it.centerLat + (it.radiusMeters / 111320.0)) }
        val centerPixels = map.pixelsForCoordinates(centerPoints)
        val edgePixels = map.pixelsForCoordinates(edgePoints)

        citadels.mapIndexed { i, citadel ->
            val cp = centerPixels[i]
            val ep = edgePixels[i]
            val radiusPx = max(10f, hypot(ep.x - cp.x, ep.y - cp.y).toFloat())
            ProjectedCitadel(
                id = citadel.id,
                center = Offset(cp.x.toFloat(), cp.y.toFloat()),
                radiusPx = radiusPx,
                label = citadel.label,
                isCloakActive = citadel.isCloakActive
            )
        }
    }

    // Convert Fog Relics in bulk
    val projectedRelics = remember(relics, cameraRevision, nativeMapInstance) {
        val map = nativeMapInstance ?: return@remember emptyList()
        if (relics.isEmpty()) return@remember emptyList()

        val relicPoints = relics.map { Point.fromLngLat(it.longitude, it.latitude) }
        val relicPixels = map.pixelsForCoordinates(relicPoints)

        relics.mapIndexed { i, relic ->
            val rp = relicPixels[i]
            ProjectedRelic(
                cellId = relic.cellId,
                center = Offset(rp.x.toFloat(), rp.y.toFloat()),
                title = relic.title,
                category = relic.category,
                isDiscovered = relic.discoveredAtTimestamp != null
            )
        }
    }

    // User GPS location radar beacon screen offset
    val userScreenPoint = remember(userLocation, cameraRevision, nativeMapInstance) {
        val map = nativeMapInstance
        val loc = userLocation
        if (map != null && loc != null) {
            val sc = map.pixelForCoordinate(loc)
            if (sc.x >= -50 && sc.y >= -50) Offset(sc.x.toFloat(), sc.y.toFloat()) else null
        } else null
    }

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Mapbox Maps SDK v11 Base Map
        MapboxMap(
            modifier = Modifier.fillMaxSize(),
            mapViewportState = mapViewportState,
            scaleBar = {},
            compass = {},
            onMapLongClickListener = { point ->
                if (!isScoutBrushEnabled) {
                    onMapLongPress?.invoke(point)
                    true
                } else {
                    false
                }
            }
        ) {
            // Bind native map instance and listen to camera movement
            MapEffect(Unit) { mapView ->
                val map = mapView.mapboxMap
                nativeMapInstance = map
                try {
                    mapView.location.updateSettings {
                        enabled = true
                        puckBearingEnabled = true
                    }
                } catch (_: Exception) {}

                val cancelable = map.subscribeCameraChanged {
                    cameraRevision++
                }
                try {
                    awaitCancellation()
                } finally {
                    cancelable.cancel()
                }
            }

            // Apply selected visual style
            MapEffect(mapVisualStyle) { mapView ->
                val map = mapView.mapboxMap
                when (mapVisualStyle) {
                    MapVisualStyle.STANDARD_3D_NIGHT -> {
                        map.loadStyle(Style.STANDARD) { style ->
                            try {
                                style.setStyleImportConfigProperty("basemap", "lightPreset", Value.valueOf("night"))
                                style.setStyleImportConfigProperty("basemap", "showPointOfInterestLabels", Value.valueOf(false))
                                style.setStyleImportConfigProperty("basemap", "showTransitLabels", Value.valueOf(false))
                                style.setStyleImportConfigProperty("basemap", "show3dObjects", Value.valueOf(true))
                            } catch (_: Exception) {}
                        }
                    }
                    MapVisualStyle.OLED_DARK_MATTER -> {
                        map.loadStyle(Style.DARK)
                    }
                    MapVisualStyle.SATELLITE_RECON_HYBRID -> {
                        map.loadStyle(Style.SATELLITE_STREETS)
                    }
                }
            }
        }

        // 2. Full-screen Fog of War Overlay Canvas with 3D Perspective Foreshortening
        val canvasModifier = if (isScoutBrushEnabled) {
            Modifier
                .fillMaxSize()
                .pointerInput(isScoutBrushEnabled) {
                    detectTapGestures(
                        onTap = { offset ->
                            val map = nativeMapInstance ?: return@detectTapGestures
                            val point = map.coordinateForPixel(ScreenCoordinate(offset.x.toDouble(), offset.y.toDouble()))
                            if (point != null) {
                                val cell = spatialIndexer.latLngToCell(point.latitude(), point.longitude())
                                onCellsUnlocked(listOf(cell))
                                onBrushStrokeFinished(listOf(cell))
                                onSelectedCellChanged(cell)
                                lastBrushCellId = cell
                            }
                        }
                    )
                }
                .pointerInput(isScoutBrushEnabled) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            currentStrokeCells.clear()
                            val map = nativeMapInstance ?: return@detectDragGestures
                            val point = map.coordinateForPixel(ScreenCoordinate(offset.x.toDouble(), offset.y.toDouble()))
                            if (point != null) {
                                val cell = spatialIndexer.latLngToCell(point.latitude(), point.longitude())
                                currentStrokeCells.add(cell)
                                onCellsUnlocked(listOf(cell))
                                onSelectedCellChanged(cell)
                                lastBrushCellId = cell
                            }
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val map = nativeMapInstance ?: return@detectDragGestures
                            val point = map.coordinateForPixel(ScreenCoordinate(change.position.x.toDouble(), change.position.y.toDouble()))
                            if (point != null) {
                                val currentCell = spatialIndexer.latLngToCell(point.latitude(), point.longitude())
                                val prevCell = lastBrushCellId
                                val interpolated = if (prevCell != null && prevCell != currentCell) {
                                    spatialIndexer.gridPathCells(prevCell, currentCell)
                                } else {
                                    listOf(currentCell)
                                }
                                currentStrokeCells.addAll(interpolated)
                                onCellsUnlocked(interpolated)
                                onSelectedCellChanged(currentCell)
                                lastBrushCellId = currentCell
                            }
                        },
                        onDragEnd = {
                            if (currentStrokeCells.isNotEmpty()) {
                                onBrushStrokeFinished(currentStrokeCells.toList())
                                currentStrokeCells.clear()
                            }
                            lastBrushCellId = null
                        },
                        onDragCancel = {
                            if (currentStrokeCells.isNotEmpty()) {
                                onBrushStrokeFinished(currentStrokeCells.toList())
                                currentStrokeCells.clear()
                            }
                            lastBrushCellId = null
                        }
                    )
                }
        } else {
            Modifier.fillMaxSize()
        }

        FogOverlayCanvas(
            projectedCells = projectedCells,
            fogOpacity = fogOpacity,
            featherSharpness = featherSharpness,
            cameraPitch = cameraPitch,
            showHexGrid = showHexGrid,
            projectedCitadels = projectedCitadels,
            projectedRelics = projectedRelics,
            modifier = canvasModifier
        )

        // 3. User Location Pulsing Radar Beacon
        if (userScreenPoint != null) {
            val infiniteTransition = rememberInfiniteTransition(label = "RadarBeacon")
            val haloScale by infiniteTransition.animateFloat(
                initialValue = 0.8f,
                targetValue = 2.4f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1800, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "HaloScale"
            )
            val haloAlpha by infiniteTransition.animateFloat(
                initialValue = 0.6f,
                targetValue = 0.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1800, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "HaloAlpha"
            )

            val beaconSizePx = with(density) { 48.dp.toPx() }
            val halfBeaconPx = beaconSizePx / 2f

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (userScreenPoint.x - halfBeaconPx).toInt(),
                            (userScreenPoint.y - halfBeaconPx).toInt()
                        )
                    }
                    .size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                // Expanding Radar Halo
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .scale(haloScale)
                        .clip(CircleShape)
                        .background(MatrixCyan.copy(alpha = haloAlpha))
                )
                // Solid Inner Core Beacon
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .border(3.dp, MatrixCyan, CircleShape)
                )
            }
        }

        // 4. Tactical Map Controls (Compass North, Style Cycle, 3D Pitch, GPS Recenter, Fit Bounds)
        val currentBearing = mapViewportState.cameraState?.bearing?.toFloat() ?: 0.0f
        val isOffNorth = kotlin.math.abs(currentBearing) > 1.0f

        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 72.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Compass: Reset bearing to True North (rotates dynamically with camera orientation)
            FloatingActionButton(
                onClick = {
                    coroutineScope.launch {
                        val currentCenter = mapViewportState.cameraState?.center ?: return@launch
                        val currentZoom = mapViewportState.cameraState?.zoom ?: 15.0
                        val currentPitch = mapViewportState.cameraState?.pitch ?: 0.0
                        mapViewportState.easeTo(
                            cameraOptions = CameraOptions.Builder()
                                .center(currentCenter)
                                .zoom(currentZoom)
                                .pitch(currentPitch)
                                .bearing(0.0)
                                .build(),
                            animationOptions = MapAnimationOptions.mapAnimationOptions {
                                duration(400)
                            }
                        )
                    }
                },
                containerColor = Color(0xFF141419),
                contentColor = if (isOffNorth) WarningDriftAmber else Color.Gray,
                modifier = Modifier
                    .size(44.dp)
                    .border(
                        1.dp,
                        (if (isOffNorth) WarningDriftAmber else Color.Gray).copy(alpha = 0.4f),
                        CircleShape
                    )
            ) {
                Icon(
                    imageVector = Icons.Default.Navigation,
                    contentDescription = "Face True North",
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(-currentBearing)
                )
            }

            // Cycle Mapbox Styles (Standard 3D -> OLED Dark -> Satellite Hybrid)
            if (onCycleMapStyle != null) {
                FloatingActionButton(
                    onClick = onCycleMapStyle,
                    containerColor = Color(0xFF141419),
                    contentColor = MatrixCyan,
                    modifier = Modifier
                        .size(44.dp)
                        .border(1.dp, MatrixCyan.copy(alpha = 0.4f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.Layers,
                        contentDescription = "Cycle Map Style",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // 2D Overhead (0°) vs 3D Tactical Tilt (40°) Toggle
            if (onToggleCameraPitch != null) {
                FloatingActionButton(
                    onClick = onToggleCameraPitch,
                    containerColor = Color(0xFF141419),
                    contentColor = if (cameraPitchDegrees > 5f) MatrixCyan else Color.Gray,
                    modifier = Modifier
                        .size(44.dp)
                        .border(1.dp, (if (cameraPitchDegrees > 5f) MatrixCyan else Color.Gray).copy(alpha = 0.4f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.ViewInAr,
                        contentDescription = "Toggle 3D Pitch",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Re-center on user GPS fix
            if (userLocation != null) {
                FloatingActionButton(
                    onClick = {
                        coroutineScope.launch {
                            mapViewportState.flyTo(
                                cameraOptions = CameraOptions.Builder()
                                    .center(userLocation)
                                    .zoom(16.0)
                                    .pitch(cameraPitchDegrees.toDouble())
                                    .build(),
                                animationOptions = MapAnimationOptions.mapAnimationOptions {
                                    duration(800)
                                }
                            )
                        }
                    },
                    containerColor = Color(0xFF141419),
                    contentColor = MatrixCyan,
                    modifier = Modifier
                        .size(44.dp)
                        .border(1.dp, MatrixCyan.copy(alpha = 0.4f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.MyLocation,
                        contentDescription = "Center on GPS",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Fit camera to view all unlocked cells
            if (unlockedCellIds.isNotEmpty()) {
                FloatingActionButton(
                    onClick = {
                        val map = nativeMapInstance ?: return@FloatingActionButton
                        val points = unlockedCellIds.map {
                            val (lat, lng) = spatialIndexer.cellToLatLng(it)
                            Point.fromLngLat(lng, lat)
                        }
                        if (points.isNotEmpty()) {
                            val allPoints = if (userLocation != null) points + userLocation else points
                            val camera = map.cameraForCoordinates(
                                coordinates = allPoints,
                                camera = CameraOptions.Builder().pitch(cameraPitchDegrees.toDouble()).build(),
                                coordinatesPadding = EdgeInsets(100.0, 100.0, 100.0, 100.0),
                                maxZoom = 16.0,
                                offset = null
                            )
                            coroutineScope.launch {
                                mapViewportState.flyTo(
                                    cameraOptions = camera,
                                    animationOptions = MapAnimationOptions.mapAnimationOptions {
                                        duration(1000)
                                    }
                                )
                            }
                        }
                    },
                    containerColor = Color(0xFF141419),
                    contentColor = NeonEmerald,
                    modifier = Modifier
                        .size(44.dp)
                        .border(1.dp, NeonEmerald.copy(alpha = 0.4f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.ZoomOutMap,
                        contentDescription = "Fit Explored Bounds",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
