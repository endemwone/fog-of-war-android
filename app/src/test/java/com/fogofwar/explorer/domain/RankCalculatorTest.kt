package com.fogofwar.explorer.domain

import org.junit.Assert.*
import org.junit.Test

class RankCalculatorTest {

    @Test
    fun testInitialRankIsNoviceWayfarer() {
        val rank = RankCalculator.calculateRank(0.0)
        assertEquals(1, rank.level)
        assertEquals("Novice Wayfarer", rank.title)
        assertEquals(0.0f, rank.progressPercent, 0.001f)
    }

    @Test
    fun testLevel2Progression() {
        val rank = RankCalculator.calculateRank(0.25) // half way to 0.5
        assertEquals(1, rank.level)
        assertEquals(0.5f, rank.progressPercent, 0.01f)

        val rank2 = RankCalculator.calculateRank(0.5)
        assertEquals(2, rank2.level)
        assertEquals("Neighborhood Scout", rank2.title)
        assertEquals(0.0f, rank2.progressPercent, 0.01f)
    }

    @Test
    fun testMaxRankGrandCartographer() {
        val rank = RankCalculator.calculateRank(150.0)
        assertEquals(6, rank.level)
        assertEquals("Grand Cartographer", rank.title)
        assertEquals(1.0f, rank.progressPercent, 0.001f)
        assertNull(rank.nextLevelAreaKm2)
    }

    @Test
    fun testCalculateFromHexCount() {
        val rank = RankCalculator.calculateRankFromHexes(100) // 100 * 0.015 = 1.5 km2
        assertEquals(2, rank.level)
        assertEquals("Neighborhood Scout", rank.title)
    }
}
