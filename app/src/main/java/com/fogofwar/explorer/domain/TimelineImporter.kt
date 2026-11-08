package com.fogofwar.explorer.domain

import android.util.Log
import com.google.gson.stream.JsonReader
import java.io.InputStream
import java.io.InputStreamReader
import kotlin.math.*

data class TimelineImportProgress(
    val pointsParsed: Int = 0,
    val cellsGenerated: Int = 0,
    val isComplete: Boolean = false,
    val errorMessage: String? = null
)

/**
 * High-performance, streaming Android Google Timeline JSON Parser.
 *
 * Uses android.util.JsonReader to stream modern on-device Timeline exports
 * without loading the entire JSON file into RAM.
 *
 * Supported schemas:
 * 1. semanticSegments[].timelinePath[].point ("10.6762145°, 75.9703211°")
 * 2. semanticSegments[].visit.topCandidate.placeLocation.latLng ("10.6762145°, 75.9703211°")
 */
class TimelineImporter(
    private val spatialIndexer: SpatialIndexer
) {
    companion object {
        private const val TAG = "TimelineImporter"
        private const val BATCH_CHUNK_SIZE = 5000
    }

    suspend fun parseTimelineStream(
        inputStream: InputStream,
        onProgress: suspend (TimelineImportProgress) -> Unit,
        onBatchReady: suspend (List<Long>) -> Unit
    ): Int {
        var pointsParsed = 0
        var totalCellsGenerated = 0
        val pendingBatch = mutableListOf<Long>()

        try {
            val reader = JsonReader(InputStreamReader(inputStream, "UTF-8"))
            reader.isLenient = true
            reader.beginObject()

            while (reader.hasNext()) {
                val name = reader.nextName()
                if (name == "semanticSegments") {
                    reader.beginArray()
                    while (reader.hasNext()) {
                        val segmentCells = parseSemanticSegment(reader) { pointCount ->
                            pointsParsed += pointCount
                        }
                        if (segmentCells.isNotEmpty()) {
                            pendingBatch.addAll(segmentCells)
                            totalCellsGenerated += segmentCells.size

                            if (pendingBatch.size >= BATCH_CHUNK_SIZE) {
                                val chunk = pendingBatch.toList()
                                pendingBatch.clear()
                                onBatchReady(chunk)
                                onProgress(
                                    TimelineImportProgress(
                                        pointsParsed = pointsParsed,
                                        cellsGenerated = totalCellsGenerated,
                                        isComplete = false
                                    )
                                )
                            }
                        }
                    }
                    reader.endArray()
                } else {
                    reader.skipValue()
                }
            }
            reader.endObject()
            reader.close()

            if (pendingBatch.isNotEmpty()) {
                onBatchReady(pendingBatch.toList())
                pendingBatch.clear()
            }

            onProgress(
                TimelineImportProgress(
                    pointsParsed = pointsParsed,
                    cellsGenerated = totalCellsGenerated,
                    isComplete = true
                )
            )
            return totalCellsGenerated
        } catch (e: Exception) {
            Log.e(TAG, "Error streaming timeline JSON: ${e.message}", e)
            System.err.println("TimelineImporter error: ${e.javaClass.name}: ${e.message}")
            e.printStackTrace()
            onProgress(
                TimelineImportProgress(
                    pointsParsed = pointsParsed,
                    cellsGenerated = totalCellsGenerated,
                    isComplete = true,
                    errorMessage = "${e.javaClass.simpleName}: ${e.message}"
                )
            )
            throw e
        }
    }

    private fun parseSemanticSegment(
        reader: JsonReader,
        onPointsCounted: (Int) -> Unit
    ): List<Long> {
        val segmentCells = mutableListOf<Long>()
        val pathCoordinates = mutableListOf<Pair<Double, Double>>()

        reader.beginObject()
        while (reader.hasNext()) {
            when (val fieldName = reader.nextName()) {
                "timelinePath" -> {
                    val pathPoints = parseTimelinePath(reader)
                    pathCoordinates.addAll(pathPoints)
                }
                "visit" -> {
                    val visitCoord = parseVisit(reader)
                    if (visitCoord != null) {
                        pathCoordinates.add(visitCoord)
                    }
                }
                else -> {
                    reader.skipValue()
                }
            }
        }
        reader.endObject()

        if (pathCoordinates.isNotEmpty()) {
            onPointsCounted(pathCoordinates.size)
            // Interpolate successive coordinates within the segment
            for (i in 0 until pathCoordinates.size) {
                val current = pathCoordinates[i]
                val currentCell = spatialIndexer.latLngToCell(current.first, current.second)

                if (i == 0) {
                    segmentCells.add(currentCell)
                } else {
                    val prev = pathCoordinates[i - 1]
                    val distMeters = approximateDistanceMeters(prev.first, prev.second, current.first, current.second)
                    if (distMeters <= 500.0) {
                        val prevCell = spatialIndexer.latLngToCell(prev.first, prev.second)
                        val interpolated = spatialIndexer.gridPathCells(prevCell, currentCell)
                        segmentCells.addAll(interpolated)
                    } else {
                        segmentCells.add(currentCell)
                    }
                }
            }
        }

        return segmentCells
    }

    private fun parseTimelinePath(reader: JsonReader): List<Pair<Double, Double>> {
        val points = mutableListOf<Pair<Double, Double>>()
        reader.beginArray()
        while (reader.hasNext()) {
            reader.beginObject()
            while (reader.hasNext()) {
                val field = reader.nextName()
                if (field == "point") {
                    val pointStr = reader.nextString()
                    val parsed = parseCoordinateString(pointStr)
                    if (parsed != null) {
                        points.add(parsed)
                    }
                } else {
                    reader.skipValue()
                }
            }
            reader.endObject()
        }
        reader.endArray()
        return points
    }

    private fun parseVisit(reader: JsonReader): Pair<Double, Double>? {
        var coord: Pair<Double, Double>? = null
        reader.beginObject()
        while (reader.hasNext()) {
            if (reader.nextName() == "topCandidate") {
                reader.beginObject()
                while (reader.hasNext()) {
                    if (reader.nextName() == "placeLocation") {
                        reader.beginObject()
                        while (reader.hasNext()) {
                            if (reader.nextName() == "latLng") {
                                val str = reader.nextString()
                                coord = parseCoordinateString(str)
                            } else {
                                reader.skipValue()
                            }
                        }
                        reader.endObject()
                    } else {
                        reader.skipValue()
                    }
                }
                reader.endObject()
            } else {
                reader.skipValue()
            }
        }
        reader.endObject()
        return coord
    }

    /**
     * Parses standard Google Timeline coordinate strings:
     * "10.6762145°, 75.9703211°" or "10.6762145, 75.9703211"
     */
    fun parseCoordinateString(raw: String): Pair<Double, Double>? {
        return try {
            val clean = raw.replace("°", "").trim()
            val parts = clean.split(",")
            if (parts.size >= 2) {
                val lat = parts[0].trim().toDouble()
                val lng = parts[1].trim().toDouble()
                if (lat in -90.0..90.0 && lng in -180.0..180.0) {
                    Pair(lat, lng)
                } else null
            } else null
        } catch (_: Exception) {
            null
        }
    }

    private fun approximateDistanceMeters(
        lat1: Double, lon1: Double,
        lat2: Double, lon2: Double
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return 6371000.0 * c
    }
}
