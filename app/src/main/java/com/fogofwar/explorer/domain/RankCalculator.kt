package com.fogofwar.explorer.domain

data class ExplorationRank(
    val level: Int,
    val title: String,
    val description: String,
    val minAreaKm2: Double,
    val nextLevelAreaKm2: Double?,
    val progressPercent: Float,
    val badgeColorHex: Long
)

object RankCalculator {

    private val RANKS = listOf(
        Triple(1, "Novice Wayfarer", 0.0),
        Triple(2, "Neighborhood Scout", 0.5),
        Triple(3, "Urban Vanguard", 2.5),
        Triple(4, "District Pathfinder", 10.0),
        Triple(5, "Metropolitan Pioneer", 35.0),
        Triple(6, "Grand Cartographer", 100.0)
    )

    private val DESCRIPTIONS = mapOf(
        1 to "Take your first steps beyond the doorstep into the unknown.",
        2 to "Carved clear corridors through your neighborhood perimeter.",
        3 to "Mastered the city's arterial thoroughfares and avenues.",
        4 to "Deeply explored multiple districts and remote bypasses.",
        5 to "Conquered regional territory and sprawling transit corridors.",
        6 to "Legendary explorer of uncharted lands and hidden depths."
    )

    private val COLORS = mapOf(
        1 to 0xFF81C784L, // Soft Green
        2 to 0xFF4DD0E1L, // Light Cyan
        3 to 0xFF00E676L, // Neon Emerald
        4 to 0xFF00F2FEL, // Matrix Cyan
        5 to 0xFFFFD600L, // Tactical Gold
        6 to 0xFFFF4081L  // Radiant Pink
    )

    fun calculateRank(totalAreaKm2: Double): ExplorationRank {
        val currentTier = RANKS.lastOrNull { totalAreaKm2 >= it.third } ?: RANKS.first()
        val currentIndex = RANKS.indexOf(currentTier)

        val nextTier = if (currentIndex < RANKS.size - 1) RANKS[currentIndex + 1] else null

        val progressPercent = if (nextTier != null) {
            val range = nextTier.third - currentTier.third
            val progress = totalAreaKm2 - currentTier.third
            (progress / range).toFloat().coerceIn(0.0f, 1.0f)
        } else {
            1.0f
        }

        return ExplorationRank(
            level = currentTier.first,
            title = currentTier.second,
            description = DESCRIPTIONS[currentTier.first] ?: "",
            minAreaKm2 = currentTier.third,
            nextLevelAreaKm2 = nextTier?.third,
            progressPercent = progressPercent,
            badgeColorHex = COLORS[currentTier.first] ?: 0xFF00F2FEL
        )
    }

    fun calculateRankFromHexes(totalHexCount: Int): ExplorationRank {
        val totalAreaKm2 = totalHexCount * 0.015 // ~0.015 km2 per H3 Res 10 cell
        return calculateRank(totalAreaKm2)
    }
}
