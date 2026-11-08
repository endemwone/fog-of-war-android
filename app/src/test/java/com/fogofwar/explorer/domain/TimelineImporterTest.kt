package com.fogofwar.explorer.domain

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream

class TimelineImporterTest {

    private lateinit var spatialIndexer: PureKotlinAxialSpatialIndexer
    private lateinit var importer: TimelineImporter

    @Before
    fun setUp() {
        spatialIndexer = PureKotlinAxialSpatialIndexer()
        importer = TimelineImporter(spatialIndexer)
    }

    @Test
    fun `parseCoordinateString handles degree symbol and commas properly`() {
        val raw = "10.6762145°, 75.9703211°"
        val coord = importer.parseCoordinateString(raw)

        assertNotNull(coord)
        assertEquals(10.6762145, coord!!.first, 0.00001)
        assertEquals(75.9703211, coord.second, 0.00001)
    }

    @Test
    fun `parseCoordinateString handles plain numbers without degrees`() {
        val raw = " 12.9716, 77.5946 "
        val coord = importer.parseCoordinateString(raw)

        assertNotNull(coord)
        assertEquals(12.9716, coord!!.first, 0.00001)
        assertEquals(77.5946, coord.second, 0.00001)
    }

    @Test
    fun `parseCoordinateString rejects invalid coordinates`() {
        assertNull(importer.parseCoordinateString("invalid, string"))
        assertNull(importer.parseCoordinateString("95.0, 77.0")) // lat > 90
        assertNull(importer.parseCoordinateString(""))
    }

    @Test
    fun `parseTimelineStream extracts both timelinePath and visit locations`() = kotlinx.coroutines.test.runTest {
        val sampleJson = """
        {
          "semanticSegments": [
            {
              "timelinePath": [
                { "point": "10.6760°, 75.9700°", "time": "2026-11-08T08:00:00Z" },
                { "point": "10.6770°, 75.9710°", "time": "2026-11-08T08:05:00Z" }
              ]
            },
            {
              "visit": {
                "topCandidate": {
                  "placeLocation": {
                    "latLng": "10.6800°, 75.9750°"
                  }
                }
              }
            }
          ]
        }
        """.trimIndent()

        val batches = mutableListOf<List<Long>>()
        var lastProgress: TimelineImportProgress? = null

        val count = importer.parseTimelineStream(
            inputStream = ByteArrayInputStream(sampleJson.toByteArray(Charsets.UTF_8)),
            onProgress = { progress -> lastProgress = progress },
            onBatchReady = { batch -> batches.add(batch) }
        )

        assertEquals("Expected 3 points parsed", 3, lastProgress?.pointsParsed)
        assertTrue("Expected count > 0 but got $count", count > 0)
        assertEquals(1, batches.size)
        assertTrue(batches[0].isNotEmpty())
        assertNotNull(lastProgress)
        assertTrue(lastProgress!!.isComplete)
    }
}
