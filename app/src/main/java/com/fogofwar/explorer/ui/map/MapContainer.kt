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
    showHexGrid: Boolean,
    isScoutBrushEnabled: Boolean,
    onCellsUnlocked: (List<Long>) -> Unit,
    onBrushStrokeFinished: (List<Long>) -> Unit,
    onSelectedCellChanged: (Long) -> Unit,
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
                map.uiSettings.isTiltGesturesEnabled = true

                map.addOnCameraMoveListener {
                    cameraRevision++
                }

                map.addOnMapClickListener { latLng ->
                    val cell = spatialIndexer.latLngToCell(latLng.latitude, latLng.longitude)
                    onCellsUnlocked(listOf(cell))
                    onBrushStrokeFinished(listOf(cell))
                    onSelectedCellChanged(cell)
                    true
                }

                mapInstance = map
            }
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }

    val projectedCells = remember(unlockedCellIds, cameraRevision, mapInstance) {
        val map = mapInstance ?: return@remember emptyList<ProjectedCell>()
        val projection = map.projection ?: return@remember emptyList<ProjectedCell>()

        val visibleRegion = try {
            projection.visibleRegion
        } catch (e: Exception) {
            null
        } ?: return@remember emptyList<ProjectedCell>()

        val bounds = visibleRegion.latLngBounds
        val paddedBounds = LatLngBounds.from(
            bounds.latitudeNorth + 0.005,
            bounds.longitudeEast + 0.005,
            bounds.latitudeSouth - 0.005,
            bounds.longitudeWest - 0.005
        )

        val result = mutableListOf<ProjectedCell>()

        for (cellId in unlockedCellIds) {
            val (lat, lng) = spatialIndexer.cellToLatLng(cellId)
            val centerLatLng = LatLng(lat, lng)

            if (paddedBounds.contains(centerLatLng)) {
                val centerPoint = projection.toScreenLocation(centerLatLng)
                val boundary = spatialIndexer.cellToBoundary(cellId)

                var radiusPx = 24f
                val hexPath = if (boundary.isNotEmpty()) {
                    val path = Path()
                    boundary.forEachIndexed { index, (bLat, bLng) ->
                        val bp = projection.toScreenLocation(LatLng(bLat, bLng))
                        if (index == 0) {
                            path.moveTo(bp.x, bp.y)
                            radiusPx = max(12f, hypot(bp.x - centerPoint.x, bp.y - centerPoint.y))
                        } else {
                            path.lineTo(bp.x, bp.y)
                        }
                    }
                    path.close()
                    path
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
                    detectTapGestures { offset ->
                        val map = mapInstance ?: return@detectTapGestures
                        val latLng = map.projection.fromScreenLocation(PointF(offset.x, offset.y))
                        val cell = spatialIndexer.latLngToCell(latLng.latitude, latLng.longitude)
                        onCellsUnlocked(listOf(cell))
                        onBrushStrokeFinished(listOf(cell))
                        onSelectedCellChanged(cell)
                        lastBrushCellId = cell
                    }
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
            Modifier.fillMaxSize()
        }

        FogOverlayCanvas(
            projectedCells = projectedCells,
            fogOpacity = fogOpacity,
            showHexGrid = showHexGrid,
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
                    .offset {
                        androidx.compose.ui.unit.IntOffset(
                            x = (userScreenPoint.x - 24.dp.toPx()).toInt(),
                            y = (userScreenPoint.y - 24.dp.toPx()).toInt()
                        )
                    }
                    .size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                // Expanding Radar Ring
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .scale(haloScale)
                        .clip(CircleShape)
                        .border(1.5.dp, MatrixCyan.copy(alpha = haloAlpha), CircleShape)
                )
                // Center Beacon Dot
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(PrimaryNeonEmerald)
                        .border(2.dp, Color.White, CircleShape)
                )
            }
        }

        // 4. "Center on Me" (GPS Crosshair FAB)
        if (userLocation != null) {
            Surface(
                onClick = {
                    mapInstance?.animateCamera(
                        CameraUpdateFactory.newLatLngZoom(userLocation, 16.0),
                        800
                    )
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 240.dp)
                    .size(48.dp),
                shape = CircleShape,
                color = GlassSlateSurface,
                border = androidx.compose.foundation.BorderStroke(1.dp, PrimaryNeonEmerald),
                shadowElevation = 8.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = "Center on my location",
                        tint = PrimaryNeonEmerald,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}
