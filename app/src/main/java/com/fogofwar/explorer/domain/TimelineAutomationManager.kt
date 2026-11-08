package com.fogofwar.explorer.domain

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

data class DetectedTimelineFile(
    val file: File,
    val name: String,
    val sizeBytes: Long,
    val lastModifiedEpoch: Long
) {
    val sizeFormatted: String
        get() = "%.1f MB".format(sizeBytes / (1024.0 * 1024.0))
}

/**
 * Handles fast on-device detection of Timeline exports and intent deep-linking to system settings.
 */
class TimelineAutomationManager(
    private val context: Context
) {
    /**
     * Finds any exported Timeline JSON file in standard Download locations.
     * Checks /sdcard/Download/Timeline.json or other Timeline*.json variants.
     */
    fun findLatestTimelineFile(): DetectedTimelineFile? {
        val candidates = mutableListOf<File>()

        // 1. Primary Public Downloads dir
        val publicDownloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (publicDownloadDir != null && publicDownloadDir.exists()) {
            val matched = publicDownloadDir.listFiles { _, name ->
                name.startsWith("Timeline", ignoreCase = true) && name.endsWith(".json", ignoreCase = true)
            }
            if (matched != null) candidates.addAll(matched)
        }

        // 2. Direct /sdcard/Download fallback
        val sdcardDownload = File("/sdcard/Download")
        if (sdcardDownload.exists()) {
            val matched = sdcardDownload.listFiles { _, name ->
                name.startsWith("Timeline", ignoreCase = true) && name.endsWith(".json", ignoreCase = true)
            }
            if (matched != null) candidates.addAll(matched)
        }

        val bestMatch = candidates.distinctBy { it.absolutePath }
            .filter { it.isFile && it.length() > 0 }
            .maxByOrNull { it.lastModified() }

        return bestMatch?.let {
            DetectedTimelineFile(
                file = it,
                name = it.name,
                sizeBytes = it.length(),
                lastModifiedEpoch = it.lastModified()
            )
        }
    }

    /**
     * Opens an InputStream directly for the detected file.
     */
    fun openDetectedFileInputStream(detected: DetectedTimelineFile): InputStream {
        return FileInputStream(detected.file)
    }

    /**
     * Launches the system Location / Timeline Settings screen directly.
     */
    fun launchLocationSettings() {
        val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    }

    /**
     * Launches Google Maps directly into Your Timeline view.
     */
    fun launchGoogleMapsTimeline() {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/timeline")).apply {
                setPackage("com.google.android.apps.maps")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            launchLocationSettings()
        }
    }
}
