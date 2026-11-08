package com.fogofwar.explorer.domain

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

data class DetectedTimelineFile(
    val uri: Uri?,
    val file: File?,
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
    companion object {
        private const val TAG = "TimelineAutomation"
    }

    /**
     * Finds any exported Timeline JSON file in standard Download locations.
     * Uses MediaStore.Downloads first (standard Android Scoped Storage compliant),
     * followed by direct java.io.File fallbacks.
     */
    fun findLatestTimelineFile(): DetectedTimelineFile? {
        // 1. MediaStore.Downloads query (No special permissions needed on Android 10-17)
        try {
            val projection = arrayOf(
                MediaStore.Downloads._ID,
                MediaStore.Downloads.DISPLAY_NAME,
                MediaStore.Downloads.SIZE,
                MediaStore.Downloads.DATE_MODIFIED
            )
            val selection = "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?"
            val selectionArgs = arrayOf("Timeline%.json")
            val sortOrder = "${MediaStore.Downloads.DATE_MODIFIED} DESC"

            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DATE_MODIFIED)

                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol)
                    val size = cursor.getLong(sizeCol)
                    val dateModified = cursor.getLong(dateCol) * 1000L
                    val contentUri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)

                    Log.i(TAG, "Found Timeline file via MediaStore: $name ($size bytes, uri: $contentUri)")
                    return DetectedTimelineFile(
                        uri = contentUri,
                        file = null,
                        name = name,
                        sizeBytes = size,
                        lastModifiedEpoch = dateModified
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "MediaStore query failed: ${e.message}")
        }

        // 2. java.io.File fallbacks (Primary Public Downloads & /sdcard/Download)
        try {
            val candidates = mutableListOf<File>()
            val publicDownloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (publicDownloadDir != null && publicDownloadDir.exists()) {
                val matched = publicDownloadDir.listFiles { _, name ->
                    name.startsWith("Timeline", ignoreCase = true) && name.endsWith(".json", ignoreCase = true)
                }
                if (matched != null) candidates.addAll(matched)
            }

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

            if (bestMatch != null) {
                Log.i(TAG, "Found Timeline file via File: ${bestMatch.name} (${bestMatch.length()} bytes)")
                return DetectedTimelineFile(
                    uri = null,
                    file = bestMatch,
                    name = bestMatch.name,
                    sizeBytes = bestMatch.length(),
                    lastModifiedEpoch = bestMatch.lastModified()
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "File search failed: ${e.message}")
        }

        return null
    }

    /**
     * Opens an InputStream directly for the detected file via ContentResolver or FileInputStream.
     */
    fun openDetectedFileInputStream(detected: DetectedTimelineFile): InputStream {
        if (detected.uri != null) {
            val stream = context.contentResolver.openInputStream(detected.uri)
            if (stream != null) return stream
        }
        if (detected.file != null) {
            return FileInputStream(detected.file)
        }
        throw IllegalStateException("No valid URI or file in DetectedTimelineFile")
    }

    /**
     * Checks if the TimelineExportAccessibilityService is currently enabled in system accessibility settings.
     */
    fun isAccessibilityServiceEnabled(): Boolean {
        val expectedServiceName = "${context.packageName}/com.fogofwar.explorer.service.TimelineExportAccessibilityService"
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        return enabledServices.split(':').any {
            it.equals(expectedServiceName, ignoreCase = true) ||
            it.contains("TimelineExportAccessibilityService", ignoreCase = true)
        }
    }

    /**
     * Opens system Accessibility Settings screen so the user can enable the service.
     */
    fun launchAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    }

    /**
     * Triggers the fully automated Timeline export via the Accessibility Service.
     * If the service is not enabled, returns false.
     */
    fun triggerAutoExport(): Boolean {
        if (!isAccessibilityServiceEnabled()) {
            return false
        }
        com.fogofwar.explorer.service.TimelineExportAccessibilityService.startExportFlow(context)
        return true
    }

    /**
     * Launches the system Location Settings screen directly (Settings -> Location).
     * From here, the user taps "Location services" -> "Timeline" -> "Export timeline data".
     */
    fun launchLocationSettings() {
        val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    }
}

