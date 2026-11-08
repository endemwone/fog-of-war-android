package com.fogofwar.explorer.domain

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class SectorMetricsCalculatorTest {

    private lateinit var spatialIndexer: PureKotlinAxialSpatialIndexer
    private lateinit var calculator: SectorMetricsCalculator

    @Before
    fun setUp() {
        spatialIndexer = PureKotlinAxialSpatialIndexer()
        calculator = SectorMetricsCalculator(spatialIndexer)
    }

    @Test
    fun `computeStats calculates local and global metrics accurately`() {
        val homeLat = 10.6762
        val homeLng = 75.9703

        // Create 10 cells right around home (within 1km)
        val nearCells = (0..9).map { i ->
            spatialIndexer.latLngToCell(homeLat + i * 0.001, homeLng + i * 0.001)
        }.toSet()

        // Create 5 cells far away (100km away)
        val farCells = (0..4).map { i ->
            spatialIndexer.latLngToCell(homeLat + 1.0 + i * 0.01, homeLng + 1.0 + i * 0.01)
        }.toSet()

        val allCells = nearCells + farCells

        val stats = calculator.computeStats(
            homeLat = homeLat,
            homeLng = homeLng,
            unlockedCellIds = allCells,
            radiusKm = 5.0
        )

        assertEquals(15, stats.totalUnlockedCells)
        assertEquals(10, stats.homeSectorUnlockedCells)
        assertEquals(5236, stats.totalSectorCells)
        assertTrue(stats.sectorExploredPercent > 0f)
        assertEquals(15 * SectorStats.CELL_AREA_KM2, stats.totalAreaKm2, 0.001f)
    }
}
