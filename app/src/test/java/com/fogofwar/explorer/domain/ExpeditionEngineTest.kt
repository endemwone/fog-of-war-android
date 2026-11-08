package com.fogofwar.explorer.domain

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class ExpeditionEngineTest {

    private lateinit var indexer: PureKotlinAxialSpatialIndexer
    private lateinit var engine: ExpeditionEngine

    @Before
    fun setUp() {
        indexer = PureKotlinAxialSpatialIndexer()
        engine = ExpeditionEngine(indexer)
    }

    @Test
    fun testBearingToCardinal() {
        assertEquals("N", engine.bearingToCardinal(0.0))
        assertEquals("NE", engine.bearingToCardinal(45.0))
        assertEquals("E", engine.bearingToCardinal(90.0))
        assertEquals("SE", engine.bearingToCardinal(135.0))
        assertEquals("S", engine.bearingToCardinal(180.0))
        assertEquals("SW", engine.bearingToCardinal(225.0))
        assertEquals("W", engine.bearingToCardinal(270.0))
        assertEquals("NW", engine.bearingToCardinal(315.0))
        assertEquals("N", engine.bearingToCardinal(359.0))
    }

    @Test
    fun testFindUnchartedPocketsFindsNearbyLockedCells() {
        val centerLat = 10.0
        val centerLng = 76.0
        val centerCell = indexer.latLngToCell(centerLat, centerLng)

        // User has only unlocked the center cell
        val unlockedCells = setOf(centerCell)

        val quests = engine.findUnchartedPockets(centerLat, centerLng, unlockedCells, limit = 3)
        assertNotNull(quests)
        assertTrue(quests.isNotEmpty())
        assertTrue(quests.size <= 3)

        val first = quests.first()
        assertFalse(unlockedCells.contains(first.cellId))
        assertTrue(first.distanceMeters >= 80f)
        assertTrue(first.estimatedRewardXp > 0)
    }
}
