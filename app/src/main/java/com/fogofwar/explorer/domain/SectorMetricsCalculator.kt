package com.fogofwar.explorer.domain

import kotlin.math.*

data class SectorStats(
    val homeLat: Double,
    val homeLng: Double,
    val totalUnlockedCells: Int,
    val homeSectorUnlockedCells: Int,
    val totalSectorCells: Int = TOTAL_SECTOR_HEXES_5KM,
    val sectorExploredPercent: Float,
    val totalAreaKm2: Float,
    val sectorRadiusKm: Double = 5.0
) {
    companion object {
        // Area of 5km radius = pi * 5^2 ~ 78.54 km2
        // H3 Res 10 cell area ~ 0.015 km2 -> 78.54 / 0.015 ~ 5,236 hexes
        const val TOTAL_SECTOR_HEXES_5KM = 5236
        const val CELL_AREA_KM2 = 0.015f
    }
}

/**
 * Calculates local 5km sector coverage and global unlocked area metrics.
 */
class SectorMetricsCalculator(
    private val spatialIndexer: SpatialIndexer
) {
    /**
     * Computes exploration statistics for the specified home base coordinates and unlocked cell set.
     */
    fun computeStats(
        homeLat: Double,
        homeLng: Double,
        unlockedCellIds: Set<Long>,
        radiusKm: Double = 5.0
    ): SectorStats {
        val totalUnlocked = unlockedCellIds.size
        val totalAreaKm2 = totalUnlocked * SectorStats.CELL_AREA_KM2

        var inSectorCount = 0
        for (cell in unlockedCellIds) {
            val (lat, lng) = spatialIndexer.cellToLatLng(cell)
            val dist = haversineDistanceKm(homeLat, homeLng, lat, lng)
            if (dist <= radiusKm) {
                inSectorCount++
            }
        }

        val pct = if (SectorStats.TOTAL_SECTOR_HEXES_5KM > 0) {
            minOf(100f, (inSectorCount.toFloat() / SectorStats.TOTAL_SECTOR_HEXES_5KM.toFloat()) * 100f)
        } else 0f

        return SectorStats(
            homeLat = homeLat,
            homeLng = homeLng,
            totalUnlockedCells = totalUnlocked,
            homeSectorUnlockedCells = inSectorCount,
            totalSectorCells = SectorStats.TOTAL_SECTOR_HEXES_5KM,
            sectorExploredPercent = pct,
            totalAreaKm2 = totalAreaKm2,
            sectorRadiusKm = radiusKm
        )
    }

    private fun haversineDistanceKm(
        lat1: Double, lon1: Double,
        lat2: Double, lon2: Double
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return 6371.0 * c
    }
}
