package com.fogofwar.explorer.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import com.fogofwar.explorer.FogOfWarApplication
import com.fogofwar.explorer.domain.GpsTrackerEngine
import com.fogofwar.explorer.domain.SpatialIndexerFactory
import com.fogofwar.explorer.ui.MainActivity
import com.google.android.gms.location.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

object TrackerServiceState {
    private val _isTracking = MutableStateFlow(false)
    val isTracking: StateFlow<Boolean> = _isTracking.asStateFlow()

    private val _lastGpsLocation = MutableStateFlow<Location?>(null)
    val lastGpsLocation: StateFlow<Location?> = _lastGpsLocation.asStateFlow()

    private val _gpsStatusText = MutableStateFlow("GPS STANDBY")
    val gpsStatusText: StateFlow<String> = _gpsStatusText.asStateFlow()

    internal fun setTracking(active: Boolean) {
        _isTracking.value = active
        if (!active) {
            _gpsStatusText.value = "GPS STANDBY"
        }
    }

    internal fun setLocation(loc: Location?) {
        _lastGpsLocation.value = loc
        if (loc != null) {
            val acc = if (loc.hasAccuracy()) "±%.1fm".format(loc.accuracy) else "±?m"
            _gpsStatusText.value = "GPS LOCKED ($acc)"
        }
    }

    internal fun setStatusText(status: String) {
        _gpsStatusText.value = status
    }
}

class FogTrackerService : Service() {

    companion object {
        private const val TAG = "FogTrackerService"
        const val CHANNEL_ID = "fog_recon_channel"
        const val NOTIFICATION_ID = 1001

        const val ACTION_START = "com.fogofwar.explorer.action.START"
        const val ACTION_STOP = "com.fogofwar.explorer.action.STOP"

        fun startService(context: Context) {
            val intent = Intent(context, FogTrackerService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            val intent = Intent(context, FogTrackerService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationCallback: LocationCallback
    private lateinit var trackerEngine: GpsTrackerEngine
    private lateinit var notificationManager: NotificationManager
    private var reconSettingsDataStore: com.fogofwar.explorer.data.preferences.ReconSettingsDataStore? = null
    private var currentProfile = com.fogofwar.explorer.data.preferences.TrackingProfile.BALANCED_RIDE

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()

        val spatialIndexer = SpatialIndexerFactory.get()
        trackerEngine = GpsTrackerEngine(spatialIndexer)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        reconSettingsDataStore = com.fogofwar.explorer.data.preferences.ReconSettingsDataStore(this)
        serviceScope.launch {
            reconSettingsDataStore?.settingsFlow?.collect { settings ->
                trackerEngine.maxAccuracyMeters = settings.maxAccuracyMeters
                trackerEngine.minDisplacementMeters = settings.minDisplacementMeters
                trackerEngine.speedGovernorMs = settings.speedGovernorMs
                if (settings.trackingProfile != currentProfile) {
                    currentProfile = settings.trackingProfile
                    if (TrackerServiceState.isTracking.value) {
                        requestLocationUpdates()
                    }
                }
            }
        }

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                for (location in result.locations) {
                    processIncomingLocation(location)
                }
            }

            override fun onLocationAvailability(availability: LocationAvailability) {
                if (!availability.isLocationAvailable) {
                    TrackerServiceState.setStatusText("SEARCHING GPS...")
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTracking()
                stopSelf()
            }
            ACTION_START, null -> {
                startTracking()
            }
        }
        return START_STICKY
    }

    private fun startTracking() {
        TrackerServiceState.setTracking(true)
        TrackerServiceState.setStatusText("ACQUIRING SATELLITES...")
        val initialNotification = buildNotification("Acquiring GPS satellite fix...")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(NOTIFICATION_ID, initialNotification)
        }

        requestImmediateLocation()
        requestLocationUpdates()
        Log.i(TAG, "Recon tracking service started in foreground")
    }

    @SuppressLint("MissingPermission")
    private fun requestImmediateLocation() {
        // Immediate last known fix
        fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
            if (loc != null) {
                Log.i(TAG, "Acquired immediate lastLocation: ${loc.latitude}, ${loc.longitude} (acc=${loc.accuracy}m)")
                processIncomingLocation(loc)
            }
        }

        // Active single fresh fix
        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { loc ->
                if (loc != null) {
                    Log.i(TAG, "Acquired fresh high-accuracy location: ${loc.latitude}, ${loc.longitude}")
                    processIncomingLocation(loc)
                }
            }
    }

    @SuppressLint("MissingPermission")
    private fun requestLocationUpdates() {
        val interval = currentProfile.intervalMillis
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, interval)
            .setMinUpdateIntervalMillis((interval / 2).coerceAtLeast(500L))
            .setMinUpdateDistanceMeters(0f)
            .setWaitForAccurateLocation(false)
            .build()

        try {
            fusedLocationClient.requestLocationUpdates(
                request,
                locationCallback,
                Looper.getMainLooper()
            )
        } catch (e: SecurityException) {
            Log.e(TAG, "Location permission missing: ${e.message}")
            stopTracking()
        }
    }

    private fun processIncomingLocation(location: Location) {
        serviceScope.launch {
            TrackerServiceState.setLocation(location)

            if (location.hasAccuracy() && location.accuracy > trackerEngine.maxAccuracyMeters) {
                TrackerServiceState.setStatusText("WEAK SIGNAL (±%.0fm > %.0fm)".format(location.accuracy, trackerEngine.maxAccuracyMeters))
            } else {
                TrackerServiceState.setStatusText("GPS LOCKED (±%.1fm)".format(location.accuracy))
            }

            val unlockedCells = trackerEngine.processLocationPing(location)

            if (unlockedCells.isNotEmpty()) {
                val app = application as? FogOfWarApplication
                val clearanceScale = if (location.hasSpeed()) {
                    trackerEngine.calculateClearanceScale(location.speed)
                } else {
                    1.0f
                }
                app?.repository?.unlockCells(
                    unlockedCells,
                    recordForUndo = false,
                    clearanceScale = clearanceScale
                )

                val count = app?.repository?.unlockedCells?.value?.size ?: 0
                val text = "Recon Active: $count total hexes cleared (±%.1fm)".format(location.accuracy)
                updateNotification(text)
            }
        }
    }

    private fun stopTracking() {
        TrackerServiceState.setTracking(false)
        try {
            fusedLocationClient.removeLocationUpdates(locationCallback)
        } catch (e: Exception) {
            Log.w(TAG, "Error removing location updates: ${e.message}")
        }
        trackerEngine.reset()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        Log.i(TAG, "Recon tracking service stopped")
    }

    override fun onDestroy() {
        stopTracking()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Fog of War Recon Tracker",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows live status and statistics while exploring in the background"
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, FogTrackerService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("FOG OF WAR // RECON ACTIVE")
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppPendingIntent)
            .addAction(
                android.R.drawable.ic_media_pause,
                "Stop Recon",
                stopPendingIntent
            )
            .build()
    }

    private fun updateNotification(statusText: String) {
        val notification = buildNotification(statusText)
        notificationManager.notify(NOTIFICATION_ID, notification)
    }
}
