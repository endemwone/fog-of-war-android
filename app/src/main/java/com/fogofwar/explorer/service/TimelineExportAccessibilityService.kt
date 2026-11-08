package com.fogofwar.explorer.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.fogofwar.explorer.ui.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ExportProgressState {
    IDLE,
    ARMED,
    CLICKED_LOCATION_SERVICES,
    CLICKED_TIMELINE,
    CLICKED_EXPORT_BUTTON,
    CLICKED_SAVE,
    COMPLETED,
    TIMED_OUT
}

/**
 * Android Accessibility Service that automates the on-device Timeline export flow:
 * Settings -> Location -> Location services -> Timeline -> Export timeline data -> Save.
 */
class TimelineExportAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "TimelineA11yService"
        private const val TIMEOUT_MS = 60_000L
        private const val ACTION_COOLDOWN_MS = 800L

        private val _serviceRunning = MutableStateFlow(false)
        val serviceRunning: StateFlow<Boolean> = _serviceRunning.asStateFlow()

        private val _exportState = MutableStateFlow(ExportProgressState.IDLE)
        val exportState: StateFlow<ExportProgressState> = _exportState.asStateFlow()

        private var instance: TimelineExportAccessibilityService? = null

        fun isConnected(): Boolean = instance != null

        fun startExportFlow(context: Context) {
            _exportState.value = ExportProgressState.ARMED
            Log.i(TAG, "Starting Timeline Auto-Export workflow. State set to ARMED.")

            // Launch system Location settings directly
            val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        }

        fun cancel() {
            _exportState.value = ExportProgressState.IDLE
            Log.i(TAG, "Timeline Auto-Export cancelled.")
        }
    }

    private var armedTimestamp: Long = 0L
    private var lastActionTimestamp: Long = 0L
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _serviceRunning.value = true
        Log.i(TAG, "TimelineExportAccessibilityService connected successfully.")
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance == this) {
            instance = null
        }
        _serviceRunning.value = false
        _exportState.value = ExportProgressState.IDLE
        Log.i(TAG, "TimelineExportAccessibilityService destroyed.")
    }

    override fun onInterrupt() {
        Log.w(TAG, "Accessibility service interrupted.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val state = _exportState.value
        if (state == ExportProgressState.IDLE || state == ExportProgressState.COMPLETED) {
            return
        }

        val currentTime = System.currentTimeMillis()
        if (armedTimestamp == 0L) {
            armedTimestamp = currentTime
        }

        // Timeout safeguard (60 seconds)
        if (currentTime - armedTimestamp > TIMEOUT_MS) {
            Log.w(TAG, "Auto-Export timed out after ${TIMEOUT_MS / 1000}s.")
            _exportState.value = ExportProgressState.TIMED_OUT
            armedTimestamp = 0L
            return
        }

        // Action cooldown to avoid repeated spam clicks on the same screen
        if (currentTime - lastActionTimestamp < ACTION_COOLDOWN_MS) {
            return
        }

        val rootNode = rootInActiveWindow ?: return

        try {
            processWindowContent(rootNode, event.packageName?.toString() ?: "")
        } catch (e: Exception) {
            Log.e(TAG, "Error processing accessibility node: ${e.message}", e)
        }
    }

    private fun processWindowContent(root: AccessibilityNodeInfo, packageName: String) {
        val state = _exportState.value

        // STEP 1: Search for "Location services" in Settings
        if (state == ExportProgressState.ARMED || state == ExportProgressState.CLICKED_LOCATION_SERVICES) {
            val locationServicesNode = findClickableTarget(
                root,
                listOf("Location services", "Location Services")
            )
            if (locationServicesNode != null) {
                Log.i(TAG, "Found Location services item. Clicking...")
                val clicked = performClick(locationServicesNode)
                if (clicked) {
                    lastActionTimestamp = System.currentTimeMillis()
                    _exportState.value = ExportProgressState.CLICKED_LOCATION_SERVICES
                    return
                }
            }
        }

        // STEP 2: Search for "Timeline" in Location services
        if (state == ExportProgressState.ARMED || 
            state == ExportProgressState.CLICKED_LOCATION_SERVICES ||
            state == ExportProgressState.CLICKED_TIMELINE
        ) {
            val timelineNode = findClickableTarget(
                root,
                listOf("Timeline", "Google Location History")
            )
            if (timelineNode != null) {
                Log.i(TAG, "Found Timeline item. Clicking...")
                val clicked = performClick(timelineNode)
                if (clicked) {
                    lastActionTimestamp = System.currentTimeMillis()
                    _exportState.value = ExportProgressState.CLICKED_TIMELINE
                    return
                }
            }
        }

        // STEP 3: Search for "Export timeline data" button/row in Timeline settings
        if (state == ExportProgressState.CLICKED_TIMELINE || 
            state == ExportProgressState.CLICKED_EXPORT_BUTTON ||
            state == ExportProgressState.ARMED
        ) {
            val exportDataNode = findClickableTarget(
                root,
                listOf("Export timeline data", "Export Timeline data", "Export timeline")
            )
            if (exportDataNode != null) {
                Log.i(TAG, "Found 'Export timeline data' row. Clicking...")
                val clicked = performClick(exportDataNode)
                if (clicked) {
                    lastActionTimestamp = System.currentTimeMillis()
                    _exportState.value = ExportProgressState.CLICKED_EXPORT_BUTTON
                    return
                }
            }

            // In case a confirmation dialog appears with "Export" or "Continue"
            val confirmButton = findClickableTarget(
                root,
                listOf("Export", "CONTINUE", "Continue")
            )
            if (confirmButton != null && !confirmButton.text.isNullOrBlank() && confirmButton.text.toString().equals("Export", ignoreCase = true)) {
                Log.i(TAG, "Found confirm 'Export' button. Clicking...")
                val clicked = performClick(confirmButton)
                if (clicked) {
                    lastActionTimestamp = System.currentTimeMillis()
                    _exportState.value = ExportProgressState.CLICKED_EXPORT_BUTTON
                    return
                }
            }
        }

        // STEP 4: System File Picker / DocumentsUI -> "Save" button
        if (state == ExportProgressState.CLICKED_EXPORT_BUTTON || 
            packageName.contains("documentsui", ignoreCase = true)
        ) {
            val saveButton = findClickableTarget(
                root,
                listOf("Save", "SAVE", "Download")
            ) ?: findNodeById(root, "com.google.android.documentsui:id/action_save")
              ?: findNodeById(root, "android:id/button1")

            if (saveButton != null) {
                Log.i(TAG, "Found DocumentsUI 'Save' button. Clicking...")
                val clicked = performClick(saveButton)
                if (clicked) {
                    lastActionTimestamp = System.currentTimeMillis()
                    _exportState.value = ExportProgressState.CLICKED_SAVE
                    Log.i(TAG, "Timeline export file saved! Returning to Fog of War app...")

                    // Return to app after short delay so the file finishes writing
                    mainHandler.postDelayed({
                        _exportState.value = ExportProgressState.COMPLETED
                        returnToApp()
                    }, 1500L)
                    return
                }
            }
        }
    }

    private fun returnToApp() {
        try {
            val launchIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                putExtra("EXTRA_AUTO_IMPORT_AFTER_EXPORT", true)
            }
            startActivity(launchIntent)
            Log.i(TAG, "Successfully requested Fog of War MainActivity back to front.")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to return to MainActivity: ${e.message}")
        }
    }

    private fun findClickableTarget(root: AccessibilityNodeInfo, targetTexts: List<String>): AccessibilityNodeInfo? {
        for (text in targetTexts) {
            val matched = root.findAccessibilityNodeInfosByText(text)
            for (node in matched) {
                val clickableNode = getClickableAncestor(node)
                if (clickableNode != null) {
                    return clickableNode
                }
            }
        }
        return null
    }

    private fun getClickableAncestor(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var current = node
        var depth = 0
        while (current != null && depth < 5) {
            if (current.isClickable && current.isEnabled) {
                return current
            }
            current = current.parent
            depth++
        }
        // Fallback: return the original node if it can receive clicks
        return if (node?.isEnabled == true) node else null
    }

    private fun findNodeById(root: AccessibilityNodeInfo, viewId: String): AccessibilityNodeInfo? {
        val list = root.findAccessibilityNodeInfosByViewId(viewId)
        return list?.firstOrNull { it.isEnabled }
    }

    private fun performClick(node: AccessibilityNodeInfo): Boolean {
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }
}
