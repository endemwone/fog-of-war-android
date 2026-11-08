package com.fogofwar.explorer.domain

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class GpsTrackerEngineTest {

    private lateinit var indexer: SpatialIndexer
    private lateinit var tracker: GpsTrackerEngine

    @Before
    fun setUp() {
        indexer = PureKotlinAxialSpatialIndexer()
        tracker = GpsTrackerEngine(indexer)
    }

    @Test
    fun `initial valid ping returns single unlocked cell`() {
        val ping = SimpleGpsPoint(
            latitude = 12.9716,
            longitude = 77.5946,
            accuracy = 4.0f,
            speed = 1.2f,
            hasSpeed = true
        )

        val unlocked = tracker.processPoint(ping)

        assertEquals("First valid ping must uncover 1 cell", 1, unlocked.size)
        assertEquals(indexer.latLngToCell(12.9716, 77.5946), unlocked.first())
    }

    @Test
    fun `rejects ping with poor accuracy exceeding initial 45m threshold`() {
        val badAccuracyPing = SimpleGpsPoint(
            latitude = 12.9716,
            longitude = 77.5946,
            accuracy = 55.0f // > 45m initial threshold
        )

        val unlocked = tracker.processPoint(badAccuracyPing)

        assertTrue("Gross jitter > 45m accuracy must be rejected", unlocked.isEmpty())
    }

    @Test
    fun `accepts initial indoor ping up to 45m but enforces strict 25m on subsequent pings`() {
        val indoorInitialPing = SimpleGpsPoint(
            latitude = 12.9716,
            longitude = 77.5946,
            accuracy = 32.0f // <= 45m initial
        )
        val r1 = tracker.processPoint(indoorInitialPing)
        assertEquals("Initial indoor fix must unlock the starting base", 1, r1.size)

        // Subsequent ping with 30m accuracy (which exceeds ongoing 25m limit)
        val subsequentIndoorPing = SimpleGpsPoint(
            latitude = 12.9730,
            longitude = 77.5960,
            accuracy = 30.0f // > 25m ongoing threshold
        )
        val r2 = tracker.processPoint(subsequentIndoorPing)
        assertTrue("Subsequent pings while moving must strictly meet < 25m accuracy", r2.isEmpty())
    }

    @Test
    fun `rejects ping exceeding 90 km-h (25 m-s) speed cap`() {
        val highSpeedPing = SimpleGpsPoint(
            latitude = 12.9716,
            longitude = 77.5946,
            accuracy = 5.0f,
            speed = 32.0f, // > 25 m/s (~115 km/h highway/train)
            hasSpeed = true
        )

        val unlocked = tracker.processPoint(highSpeedPing)

        assertTrue("Transit speed > 25 m/s must be ignored", unlocked.isEmpty())
    }

    @Test
    fun `rejects ping with sub-15m displacement`() {
        // Initial ping
        val p1 = SimpleGpsPoint(latitude = 12.97160, longitude = 77.59460, accuracy = 4.0f)
        val r1 = tracker.processPoint(p1)
        assertEquals(1, r1.size)

        // Second ping displaced by only ~4 meters
        val p2 = SimpleGpsPoint(latitude = 12.97163, longitude = 77.59463, accuracy = 4.0f)
        val r2 = tracker.processPoint(p2)

        assertTrue("Displacement < 15m must be dropped to prevent stationary jitter", r2.isEmpty())
    }

    @Test
    fun `interpolates continuous corridor when displacement is between 15m and 500m`() {
        val p1 = SimpleGpsPoint(latitude = 12.9716, longitude = 77.5946, accuracy = 4.0f)
        tracker.processPoint(p1)

        // Second ping ~200 meters away (typical cycling / running interval)
        val p2 = SimpleGpsPoint(latitude = 12.9730, longitude = 77.5960, accuracy = 4.0f)
        val corridor = tracker.processPoint(p2)

        assertTrue("Corridor between 15m and 500m must interpolate multiple cells", corridor.size > 1)
        assertEquals("Corridor must end at current location cell", indexer.latLngToCell(12.9730, 77.5960), corridor.last())
    }

    @Test
    fun `teleport or flight leap exceeding 500m unlocks only target cell without mass interpolation`() {
        val p1 = SimpleGpsPoint(latitude = 12.9716, longitude = 77.5946, accuracy = 4.0f)
        tracker.processPoint(p1)

        // Leap 10 km away
        val p2 = SimpleGpsPoint(latitude = 13.0500, longitude = 77.6500, accuracy = 4.0f)
        val leapCells = tracker.processPoint(p2)

        assertEquals("Leaps > 500m must only uncover 1 cell, not interpolate hundreds", 1, leapCells.size)
        assertEquals(indexer.latLngToCell(13.0500, 77.6500), leapCells.first())
    }

    @Test
    fun `reset clears previous location state`() {
        val p1 = SimpleGpsPoint(latitude = 12.9716, longitude = 77.5946, accuracy = 4.0f)
        tracker.processPoint(p1)

        tracker.reset()

        // Same point re-sent after reset must be treated as initial ping
        val r = tracker.processPoint(p1)
        assertEquals(1, r.size)
    }
}
