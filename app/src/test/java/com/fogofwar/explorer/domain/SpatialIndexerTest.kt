package com.fogofwar.explorer.domain

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

class SpatialIndexerTest {

    private lateinit var indexer: SpatialIndexer

    @Before
    fun setUp() {
        indexer = PureKotlinAxialSpatialIndexer()
    }

    @Test
    fun `latLngToCell returns deterministic non-zero cell ID`() {
        val lat = 12.9716
        val lng = 77.5946

        val cell1 = indexer.latLngToCell(lat, lng)
        val cell2 = indexer.latLngToCell(lat, lng)

        assertNotEquals(0L, cell1)
        assertEquals("Identical coordinates must produce identical cell ID", cell1, cell2)
    }

    @Test
    fun `cellToLatLng accurately roundtrips within grid resolution step`() {
        val originalLat = 12.9716
        val originalLng = 77.5946

        val cell = indexer.latLngToCell(originalLat, originalLng)
        val (decodedLat, decodedLng) = indexer.cellToLatLng(cell)

        assertTrue(
            "Decoded latitude should be within ~65m step ($originalLat vs $decodedLat)",
            abs(originalLat - decodedLat) < 0.001
        )
        assertTrue(
            "Decoded longitude should be within ~65m step ($originalLng vs $decodedLng)",
            abs(originalLng - decodedLng) < 0.001
        )
    }

    @Test
    fun `cellToBoundary produces exactly 6 hexagonal vertices`() {
        val cell = indexer.latLngToCell(12.9716, 77.5946)
        val boundary = indexer.cellToBoundary(cell)

        assertEquals("Hexagon boundary must contain exactly 6 vertices", 6, boundary.size)
        // Ensure all vertices are non-trivial coordinates
        boundary.forEach { (lat, lng) ->
            assertTrue(lat > 12.0 && lat < 14.0)
            assertTrue(lng > 76.0 && lng < 79.0)
        }
    }

    @Test
    fun `gridPathCells generates connected continuous line of cells`() {
        val startCell = indexer.latLngToCell(12.9716, 77.5946)
        val endCell = indexer.latLngToCell(12.9750, 77.5980)

        val path = indexer.gridPathCells(startCell, endCell)

        assertTrue("Interpolated path must have at least 2 cells", path.size >= 2)
        assertEquals("First cell must match startCell", startCell, path.first())
        assertEquals("Last cell must match endCell", endCell, path.last())

        // Verify all cells in path are unique
        val uniqueCount = path.toSet().size
        assertEquals("Path must not contain duplicate cells in a straight line", path.size, uniqueCount)
    }

    @Test
    fun `gridPathCells with identical start and end returns single cell`() {
        val cell = indexer.latLngToCell(12.9716, 77.5946)
        val path = indexer.gridPathCells(cell, cell)

        assertEquals(1, path.size)
        assertEquals(cell, path.first())
    }

    @Test
    fun `formatCellId returns valid hex string`() {
        val cell = indexer.latLngToCell(12.9716, 77.5946)
        val formatted = indexer.formatCellId(cell)

        assertTrue("Formatted ID must start with 8a", formatted.startsWith("8a"))
        assertTrue("Formatted ID must be valid hex", formatted.all { it.isDigit() || it in 'a'..'f' })
    }
}
