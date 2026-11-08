package com.fogofwar.explorer.ui.map

import android.graphics.PointF
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.fogofwar.explorer.data.CitadelZoneEntity
import com.fogofwar.explorer.data.FogRelicEntity
import com.fogofwar.explorer.domain.SpatialIndexer
import com.fogofwar.explorer.ui.theme.*
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import kotlin.math.hypot
import kotlin.math.max

private const val DEFAULT_STYLE_URL = "https://tiles.openfreemap.org/styles/dark"

@Composable
fun MapWithFogContainer(
    unlockedCellIds: Set<Long>,
    spatialIndexer: SpatialIndexer,
    userLocation: LatLng?,
    initialCenter: LatLng,
    fogOpacity: Float,
    featherSharpness: Float = 0.65f,
    showHexGrid: Boolean,
    isScoutBrushEnabled: Boolean,
    citadels: List<CitadelZoneEntity> = emptyList(),
    relics: List<FogRelicEntity> = emptyList(),
    onCellsUnlocked: (List<Long>) -> Unit,
    onBrushStrokeFinished: (List<Long>) -> Unit,
    onSelectedCellChanged: (Long) -> Unit,
    onMapLongPress: ((LatLng) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    remember {
        MapLibre.getInstance(context)
    }

    var mapInstance by remember { mutableStateOf<MapLibreMap?>(null) }
    var cameraRevision by remember { mutableIntStateOf(0) }
    var lastBrushCellId by remember { mutableStateOf<Long?>(null) }
    val currentStrokeCells = remember { mutableStateListOf<Long>() }

    // Animate camera to user's real location when first discovered
    var hasCenteredOnUser by remember { mutableStateOf(false) }
    LaunchedEffect(userLocation, mapInstance) {
        val map = mapInstance
        if (map != null && userLocation != null && !hasCenteredOnUser) {
            hasCenteredOnUser = true
            map.animateCamera(
                CameraUpdateFactory.newLatLngZoom(userLocation, 15.5),
                1200
            )
        }
    }

    val mapView = remember {
        MapView(context).apply {
            onCreate(null)
            getMapAsync { map ->
                map.setStyle(DEFAULT_STYLE_URL) {
                    // Dark Vector Style Ready
                }
                map.cameraPosition = CameraPosition.Builder()
                    .target(initialCenter)
                    .zoom(15.0)
                    .build()

                map.uiSettings.isAttributionEnabled = false
                map.uiSettings.isLogoEnabled = false
                map.uiSettings.isRotateGesturesEnabled = true
                map.uiSettings.isTiltGesturesEnabled = false

                map.addOnCameraMoveListener {
                    cameraRevision++
                }

                mapInstance = map
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Convert unlocked cells to screen pixel coordinates
    val projectedCells = remember(unlockedCellIds.size, cameraRevision, mapInstance) {
        val map = mapInstance ?: return@remember emptyList()
        val projection = map.projection
        val bounds: LatLngBounds? = try {
            projection.visibleRegion.latLngBounds
        } catch (e: Exception) {
            null
        }

        val result = mutableListOf<ProjectedCell>()
        unlockedCellIds.forEach { cellId ->
            val (lat, lng) = spatialIndexer.cellToLatLng(cellId)
            val centerLatLng = LatLng(lat, lng)

            val isInBounds = bounds?.contains(centerLatLng) ?: true
            if (isInBounds) {
                val centerPoint = projection.toScreenLocation(centerLatLng)

                val offsetLatLng = LatLng(lat + 0.00065, lng)
                val edgePoint = projection.toScreenLocation(offsetLatLng)
                val radiusPx = max(18f, hypot(edgePoint.x - centerPoint.x, edgePoint.y - centerPoint.y))

                val hexPath = if (showHexGrid) {
                    val boundary = spatialIndexer.cellToBoundary(cellId)
                    if (boundary.isNotEmpty()) {
                        val path = Path()
                        boundary.forEachIndexed { index, (bLat, bLng) ->
                            val p = projection.toScreenLocation(LatLng(bLat, bLng))
                            if (index == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                        }
                        path.close()
                        path
                    } else null
                } else null

                result.add(
                    ProjectedCell(
                        cellId = cellId,
                        center = Offset(centerPoint.x, centerPoint.y),
                        radiusPx = radiusPx,
                        hexPolygon = hexPath
                    )
                )
            }
        }
        result
    }

    // Convert active Citadel Zones to screen coordinates
    val projectedCitadels = remember(citadels, cameraRevision, mapInstance) {
        val map = mapInstance ?: return@remember emptyList()
        val projection = map.projection

        citadels.map { citadel ->
            val centerPoint = projection.toScreenLocation(LatLng(citadel.centerLat, citadel.centerLng))
            val edgePoint = projection.toScreenLocation(LatLng(citadel.centerLat + (citadel.radiusMeters / 111320.0), citadel.centerLng))
            val radiusPx = max(10f, hypot(edgePoint.x - centerPoint.x, edgePoint.y - centerPoint.y))

            ProjectedCitadel(
                id = citadel.id,
                center = Offset(centerPoint.x, centerPoint.y),
                radiusPx = radiusPx,
                label = citadel.label,
                isCloakActive = citadel.isCloakActive
            )
        }
    }

    // Convert Fog Relics to screen coordinates
    val projectedRelics = remember(relics, cameraRevision, mapInstance) {
        val map = mapInstance ?: return@remember emptyList()
        val projection = map.projection

        relics.map { relic ->
            val pt = projection.toScreenLocation(LatLng(relic.latitude, relic.longitude))
            ProjectedRelic(
                cellId = relic.cellId,
                center = Offset(pt.x, pt.y),
                title = relic.title,
                category = relic.category,
                isDiscovered = relic.discoveredAtTimestamp != null
            )
        }
    }

    // User location screen offset for live radar beacon
    val userScreenPoint = remember(userLocation, cameraRevision, mapInstance) {
        val map = mapInstance
        val loc = userLocation
        if (map != null && loc != null) {
            val p = map.projection.toScreenLocation(loc)
            Offset(p.x, p.y)
        } else null
    }

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Base MapLibre vector map
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize()
        )

        // 2. Full-screen Fog of War overlay canvas
        val canvasModifier = if (isScoutBrushEnabled) {
            Modifier
                .fillMaxSize()
                .pointerInput(isScoutBrushEnabled) {
                    detectTapGestures(
                        onLongPress = { offset ->
                            val map = mapInstance ?: return@detectTapGestures
                            val latLng = map.projection.fromScreenLocation(PointF(offset.x, offset.y))
                            onMapLongPress?.invoke(latLng)
                        },
                        onTap = { offset ->
                            val map = mapInstance ?: return@detectTapGestures
                            val latLng = map.projection.fromScreenLocation(PointF(offset.x, offset.y))
                            val cell = spatialIndexer.latLngToCell(latLng.latitude, latLng.longitude)
                            onCellsUnlocked(listOf(cell))
                            onBrushStrokeFinished(listOf(cell))
                            onSelectedCellChanged(cell)
                            lastBrushCellId = cell
                        }
                    )
                }
                .pointerInput(isScoutBrushEnabled) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            currentStrokeCells.clear()
                            val map = mapInstance ?: return@detectDragGestures
                            val latLng = map.projection.fromScreenLocation(PointF(offset.x, offset.y))
                            val cell = spatialIndexer.latLngToCell(latLng.latitude, latLng.longitude)
                            currentStrokeCells.add(cell)
                            onCellsUnlocked(listOf(cell))
                            onSelectedCellChanged(cell)
                            lastBrushCellId = cell
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val map = mapInstance ?: return@detectDragGestures
                            val latLng = map.projection.fromScreenLocation(PointF(change.position.x, change.position.y))
                            val currentCell = spatialIndexer.latLngToCell(latLng.latitude, latLng.longitude)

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
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onLongPress = { offset ->
                            val map = mapInstance ?: return@detectTapGestures
                            val latLng = map.projection.fromScreenLocation(PointF(offset.x, offset.y))
                            onMapLongPress?.invoke(latLng)
                        }
                    )
                }
        }

        FogOverlayCanvas(
            projectedCells = projectedCells,
            fogOpacity = fogOpacity,
            featherSharpness = featherSharpness,
            showHexGrid = showHexGrid,
            projectedCitadels = projectedCitadels,
            projectedRelics = projectedRelics,
            modifier = canvasModifier
        )

        // 3. User Location Pulsing Beacon Marker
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

            Box(
                modifier = Modifier
                    .offset(
                        x = (userScreenPoint.x - 24).dp,
                        y = (userScreenPoint.y - 24).dp
                    )
                    .size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                // Expanding Radar Halo Ring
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
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .border(2.dp, MatrixCyan, CircleShape)
                )
            }
        }

        // 4. Quick Action Floating Buttons (Re-center GPS & Fit Bounds)
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 72.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Re-center on user GPS fix
            if (userLocation != null) {
                FloatingActionButton(
                    onClick = {
                        mapInstance?.animateCamera(
                            CameraUpdateFactory.newLatLngZoom(userLocation, 16.0),
                            800
                        )
                    },
                    containerColor = Color(0xFF141419),
                    contentColor = MatrixCyan,
                    modifier = Modifier
                        .size(44.dp)
                        .border(1.dp, MatrixCyan.copy(alpha = 0.4f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = "Center on GPS",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Fit camera to view all uncovered territory
            if (unlockedCellIds.isNotEmpty()) {
                FloatingActionButton(
                    onClick = {
                        val map = mapInstance ?: return@FloatingActionButton
                        val points = unlockedCellIds.map {
                            val (lat, lng) = spatialIndexer.cellToLatLng(it)
                            LatLng(lat, lng)
                        }
                        if (points.isNotEmpty()) {
                            val boundsBuilder = LatLngBounds.Builder()
                            points.forEach { boundsBuilder.include(it) }
                            userLocation?.let { boundsBuilder.include(it) }
                            map.animateCamera(
                                CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 120),
                                1000
                            )
                        }
                    },
                    containerColor = Color(0xFF141419),
                    contentColor = NeonEmerald,
                    modifier = Modifier
                        .size(44.dp)
                        .border(1.dp, NeonEmerald.copy(alpha = 0.4f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.Place,
                        contentDescription = "Fit Explored Bounds",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
