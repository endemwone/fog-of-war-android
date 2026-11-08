package com.fogofwar.explorer.domain

import com.fogofwar.explorer.data.FogRelicEntity
import kotlin.math.*

data class UnchartedQuest(
    val id: String,
    val title: String,
    val category: String, // "UNCHARTED_POCKET", "CORRIDOR_GAP", "ALLEYWAY", "PARK"
    val latitude: Double,
    val longitude: Double,
    val distanceMeters: Float,
    val compassBearing: String, // "NE", "SSW", etc.
    val cellId: Long,
    val estimatedRewardXp: Int
)

class ExpeditionEngine(
    private val spatialIndexer: SpatialIndexer
) {

    /**
     * Identifies unexplored pockets ("Fog Islands") close to the user's explored corridors.
     * Searches around [centerLat, centerLng] within [searchRadiusMeters].
     */
    fun findUnchartedPockets(
        centerLat: Double,
        centerLng: Double,
        unlockedCellIds: Set<Long>,
        limit: Int = 5
    ): List<UnchartedQuest> {
        val candidateCells = mutableSetOf<Long>()
        val radiiMeters = listOf(150.0, 300.0, 500.0, 800.0, 1200.0, 1800.0)
        val latRad = Math.toRadians(centerLat)
        val cosLat = cos(latRad).coerceAtLeast(0.01)

        for (radius in radiiMeters) {
            val stepCount = (8 + (radius / 100.0).toInt()).coerceAtMost(24)
            for (step in 0 until stepCount) {
                val angleRad = (step * 2 * Math.PI) / stepCount
                val dLat = (radius * cos(angleRad)) / 111320.0
                val dLng = (radius * sin(angleRad)) / (111320.0 * cosLat)
                val cell = spatialIndexer.latLngToCell(centerLat + dLat, centerLng + dLng)
                candidateCells.add(cell)
            }
        }

        // Filter for locked cells (still in the fog)
        val edgeLockedCells = candidateCells.filter { cellId ->
            !unlockedCellIds.contains(cellId)
        }

        val quests = mutableListOf<UnchartedQuest>()
        val categories = listOf("ALLEYWAY", "UNCHARTED_POCKET", "CORRIDOR_GAP", "SECRET_CORNER")

        for (cell in edgeLockedCells) {
            val (lat, lng) = spatialIndexer.cellToLatLng(cell)
            val distance = calculateDistanceMeters(centerLat, centerLng, lat, lng)
            if (distance < 80f || distance > 2500f) continue

            val bearing = calculateBearing(centerLat, centerLng, lat, lng)
            val cardinal = bearingToCardinal(bearing)
            val cat = categories[(cell % categories.size).toInt().absoluteValue]
            val xp = (distance / 10).toInt().coerceIn(50, 250)

            val title = when (cat) {
                "ALLEYWAY" -> "Uncharted Alley ($cardinal)"
                "CORRIDOR_GAP" -> "Dead-End Shroud ($cardinal)"
                "SECRET_CORNER" -> "Hidden Byway ($cardinal)"
                else -> "Mysterious Fog Pocket ($cardinal)"
            }

            quests.add(
                UnchartedQuest(
                    id = "quest_$cell",
                    title = title,
                    category = cat,
                    latitude = lat,
                    longitude = lng,
                    distanceMeters = distance,
                    compassBearing = cardinal,
                    cellId = cell,
                    estimatedRewardXp = xp
                )
            )
        }

        return quests.sortedBy { it.distanceMeters }.take(limit)
    }

    fun convertQuestToRelic(quest: UnchartedQuest): FogRelicEntity {
        return FogRelicEntity(
            cellId = quest.cellId,
            title = quest.title,
            category = quest.category,
            latitude = quest.latitude,
            longitude = quest.longitude,
            discoveredAtTimestamp = null
        )
    }

    private fun calculateDistanceMeters(
        lat1: Double, lon1: Double,
        lat2: Double, lon2: Double
    ): Float {
        val r = 6371000.0 // Earth radius in meters
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return (r * c).toFloat()
    }

    private fun calculateBearing(
        lat1: Double, lon1: Double,
        lat2: Double, lon2: Double
    ): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val deltaLambda = Math.toRadians(lon2 - lon1)

        val y = sin(deltaLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(deltaLambda)
        val theta = atan2(y, x)
        return (Math.toDegrees(theta) + 360.0) % 360.0
    }

    fun bearingToCardinal(bearing: Double): String {
        val directions = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val index = ((bearing + 22.5) / 45.0).toInt() % 8
        return directions[index]
    }
}
