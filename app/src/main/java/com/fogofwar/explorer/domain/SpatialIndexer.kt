package com.fogofwar.explorer.domain

import android.util.Log
import com.uber.h3core.H3Core
import kotlin.math.*

interface SpatialIndexer {
    val resolution: Int
    val isNativeH3: Boolean
    val engineName: String

    fun latLngToCell(lat: Double, lng: Double): Long
    fun cellToLatLng(cell: Long): Pair<Double, Double>
    fun cellToBoundary(cell: Long): List<Pair<Double, Double>>
    fun gridPathCells(startCell: Long, endCell: Long): List<Long>
    fun formatCellId(cell: Long): String
}

object SpatialIndexerFactory {
    private const val TAG = "SpatialIndexer"
    private var cachedInstance: SpatialIndexer? = null

    fun get(): SpatialIndexer {
        cachedInstance?.let { return it }

        val instance = try {
            val h3 = H3Core.newInstance()
            Log.i(TAG, "Uber H3 Native JNI loaded successfully")
            UberH3SpatialIndexer(h3)
        } catch (t: Throwable) {
            Log.w(TAG, "H3Core JNI unavailable, falling back to Pure Kotlin Axial Spatial Grid: ${t.message}")
            PureKotlinAxialSpatialIndexer()
        }

        cachedInstance = instance
        return instance
    }
}

/**
 * Native Uber H3 Implementation at Resolution 10 (~65m edge).
 */
class UberH3SpatialIndexer(private val h3: H3Core) : SpatialIndexer {
    override val resolution: Int = 10
    override val isNativeH3: Boolean = true
    override val engineName: String = "Uber H3 Res 10 (Native JNI)"

    override fun latLngToCell(lat: Double, lng: Double): Long {
        return h3.latLngToCell(lat, lng, resolution)
    }

    override fun cellToLatLng(cell: Long): Pair<Double, Double> {
        val coord = h3.cellToLatLng(cell)
        return Pair(coord.lat, coord.lng)
    }

    override fun cellToBoundary(cell: Long): List<Pair<Double, Double>> {
        val boundary = h3.cellToBoundary(cell)
        return boundary.map { Pair(it.lat, it.lng) }
    }

    override fun gridPathCells(startCell: Long, endCell: Long): List<Long> {
        return try {
            h3.gridPathCells(startCell, endCell)
        } catch (e: Exception) {
            listOf(startCell, endCell)
        }
    }

    override fun formatCellId(cell: Long): String {
        return h3.h3ToString(cell)
    }
}

/**
 * Pure Kotlin Deterministic Hexagonal Axial Grid (Res 10 equivalent ~65m).
 * Zero native C++ dependency, guaranteed 100% crash-free fallback.
 */
class PureKotlinAxialSpatialIndexer : SpatialIndexer {
    override val resolution: Int = 10
    override val isNativeH3: Boolean = false
    override val engineName: String = "Pure-Kotlin Axial Grid (Res 10 Sim)"

    companion object {
        private const val BASE_LAT = 0.0
        private const val BASE_LNG = 0.0
        // ~65m equivalent step in degrees
        private const val DEG_STEP = 0.00058
        private val SQRT_3 = sqrt(3.0)
    }

    data class AxialCoord(val q: Int, val r: Int)

    private fun latLngToAxial(lat: Double, lng: Double): AxialCoord {
        val y = (lat - BASE_LAT) / DEG_STEP
        val x = (lng - BASE_LNG) / DEG_STEP

        val q = ((SQRT_3 / 3.0) * x - (1.0 / 3.0) * y)
        val r = ((2.0 / 3.0) * y)
        return axialRound(q, r)
    }

    private fun axialToLatLng(q: Int, r: Int): Pair<Double, Double> {
        val x = SQRT_3 * q + (SQRT_3 / 2.0) * r
        val y = 1.5 * r
        val lat = BASE_LAT + y * DEG_STEP
        val lng = BASE_LNG + x * DEG_STEP
        return Pair(lat, lng)
    }

    private fun axialRound(q: Double, r: Double): AxialCoord {
        var x = q
        var z = r
        var y = -x - z
        var rx = x.roundToInt()
        var ry = y.roundToInt()
        var rz = z.roundToInt()

        val xDiff = abs(rx - x)
        val yDiff = abs(ry - y)
        val zDiff = abs(rz - z)

        if (xDiff > yDiff && xDiff > zDiff) {
            rx = -ry - rz
        } else if (yDiff > zDiff) {
            ry = -rx - rz
        } else {
            rz = -rx - ry
        }
        return AxialCoord(rx, rz)
    }

    private fun packAxial(q: Int, r: Int): Long {
        val uQ = (q.toLong() + 0x7FFFFFFF) and 0xFFFFFFFFL
        val uR = (r.toLong() + 0x7FFFFFFF) and 0xFFFFFFFFL
        return (uQ shl 32) or uR
    }

    private fun unpackAxial(cell: Long): AxialCoord {
        val uQ = (cell ushr 32) and 0xFFFFFFFFL
        val uR = cell and 0xFFFFFFFFL
        val q = (uQ - 0x7FFFFFFF).toInt()
        val r = (uR - 0x7FFFFFFF).toInt()
        return AxialCoord(q, r)
    }

    override fun latLngToCell(lat: Double, lng: Double): Long {
        val axial = latLngToAxial(lat, lng)
        return packAxial(axial.q, axial.r)
    }

    override fun cellToLatLng(cell: Long): Pair<Double, Double> {
        val axial = unpackAxial(cell)
        return axialToLatLng(axial.q, axial.r)
    }

    override fun cellToBoundary(cell: Long): List<Pair<Double, Double>> {
        val center = cellToLatLng(cell)
        val corners = mutableListOf<Pair<Double, Double>>()
        val radiusDeg = DEG_STEP * 0.65
        for (i in 0 until 6) {
            val angleDeg = 60.0 * i - 30.0
            val angleRad = Math.toRadians(angleDeg)
            val lat = center.first + radiusDeg * sin(angleRad)
            val lng = center.second + radiusDeg * cos(angleRad)
            corners.add(Pair(lat, lng))
        }
        return corners
    }

    override fun gridPathCells(startCell: Long, endCell: Long): List<Long> {
        val start = unpackAxial(startCell)
        val end = unpackAxial(endCell)
        val dist = (abs(start.q - end.q) + abs(start.q + start.r - end.q - end.r) + abs(start.r - end.r)) / 2

        val result = mutableListOf<Long>()
        if (dist == 0) {
            result.add(startCell)
            return result
        }

        for (i in 0..dist) {
            val t = i.toDouble() / dist.toDouble()
            val lerpQ = start.q + (end.q - start.q) * t
            val lerpR = start.r + (end.r - start.r) * t
            val rounded = axialRound(lerpQ, lerpR)
            result.add(packAxial(rounded.q, rounded.r))
        }
        return result
    }

    override fun formatCellId(cell: Long): String {
        return "8a" + java.lang.Long.toHexString(cell).padStart(13, '0')
    }
}
