package com.fogofwar.explorer.domain

import android.location.Location
import android.util.Log
import kotlin.math.*

interface GpsPoint {
    val latitude: Double
    val longitude: Double
    val accuracy: Float
    val hasAccuracy: Boolean
    val speed: Float
    val hasSpeed: Boolean
    fun distanceTo(other: GpsPoint): Float
}

data class SimpleGpsPoint(
    override val latitude: Double,
    override val longitude: Double,
    override val accuracy: Float = 5.0f,
    override val hasAccuracy: Boolean = true,
    override val speed: Float = 0.0f,
    override val hasSpeed: Boolean = false
) : GpsPoint {
    override fun distanceTo(other: GpsPoint): Float {
        // High-precision Haversine distance formula in meters
        val r = 6371000.0 // Earth radius in meters
        val lat1Rad = Math.toRadians(latitude)
        val lat2Rad = Math.toRadians(other.latitude)
        val dLat = Math.toRadians(other.latitude - latitude)
        val dLng = Math.toRadians(other.longitude - longitude)

        val a = sin(dLat / 2).pow(2) + cos(lat1Rad) * cos(lat2Rad) * sin(dLng / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return (r * c).toFloat()
    }
}

class AndroidLocationPoint(private val location: Location) : GpsPoint {
    override val latitude: Double get() = location.latitude
    override val longitude: Double get() = location.longitude
    override val accuracy: Float get() = location.accuracy
    override val hasAccuracy: Boolean get() = location.hasAccuracy()
    override val speed: Float get() = location.speed
    override val hasSpeed: Boolean get() = location.hasSpeed()

    override fun distanceTo(other: GpsPoint): Float {
        return if (other is AndroidLocationPoint) {
            location.distanceTo(other.location)
        } else {
            SimpleGpsPoint(latitude, longitude).distanceTo(other)
        }
    }
}

class GpsTrackerEngine(private val spatialIndexer: SpatialIndexer) {

    companion object {
        private const val TAG = "GpsTrackerEngine"
        const val MAX_ACCURACY_METERS = 25.0f         // Guard against indoor WiFi/cell tower jitter
        const val MIN_DISPLACEMENT_METERS = 15.0f     // Minimum movement before triggering an unlock
        const val MAX_INTERP_DISTANCE_METERS = 500.0f // Fill GPS gaps at cycling/driving speed
        const val MAX_SPEED_MS = 25.0f                // 90 km/h speed cap to prevent transit/highway cheese
    }

    private var lastAcceptedPoint: GpsPoint? = null
    private var lastCellId: Long? = null

    /**
     * Processes Android framework Location.
     */
    fun processLocationPing(location: Location): List<Long> {
        return processPoint(AndroidLocationPoint(location))
    }

    /**
     * Core Anti-Drift and Interpolation logic operating on decoupled GpsPoint.
     */
    fun processPoint(point: GpsPoint): List<Long> {
        // 1. Accuracy Filter: Reject imprecise indoor / multipath drift
        if (!point.hasAccuracy || point.accuracy > MAX_ACCURACY_METERS) {
            Log.d(TAG, "Rejected location due to poor accuracy: ${point.accuracy}m > ${MAX_ACCURACY_METERS}m")
            return emptyList()
        }

        // 2. Speed Filter: Cap movement at 90 km/h (25 m/s)
        if (point.hasSpeed && point.speed > MAX_SPEED_MS) {
            Log.d(TAG, "Rejected location due to excess speed: ${point.speed} m/s > ${MAX_SPEED_MS} m/s")
            return emptyList()
        }

        val prevPoint = lastAcceptedPoint
        // 3. Displacement Filter: Require at least 15m displacement
        if (prevPoint != null && prevPoint.distanceTo(point) < MIN_DISPLACEMENT_METERS) {
            Log.d(TAG, "Rejected location due to sub-15m displacement: ${prevPoint.distanceTo(point)}m")
            return emptyList()
        }

        val currentCell = spatialIndexer.latLngToCell(point.latitude, point.longitude)
        val prevCell = lastCellId

        val unlockedCorridor = if (
            prevPoint != null &&
            prevCell != null &&
            prevPoint.distanceTo(point) <= MAX_INTERP_DISTANCE_METERS
        ) {
            // 4. Fill breadcrumb gaps between batched background GPS pings
            val path = spatialIndexer.gridPathCells(prevCell, currentCell)
            Log.i(TAG, "Interpolated corridor of ${path.size} cells between pings")
            path
        } else {
            listOf(currentCell)
        }

        lastAcceptedPoint = point
        lastCellId = currentCell
        return unlockedCorridor
    }

    fun reset() {
        lastAcceptedPoint = null
        lastCellId = null
    }
}
