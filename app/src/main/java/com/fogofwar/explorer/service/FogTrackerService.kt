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

    internal fun setTracking(active: Boolean) {
        _isTracking.value = active
    }

    internal fun setLocation(loc: Location?) {
        _lastGpsLocation.value = loc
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

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()

        val spatialIndexer = SpatialIndexerFactory.get()
        trackerEngine = GpsTrackerEngine(spatialIndexer)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                for (location in result.locations) {
                    processIncomingLocation(location)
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
        val initialNotification = buildNotification("Initializing satellite lock...")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(NOTIFICATION_ID, initialNotification)
        }

        requestLocationUpdates()
        Log.i(TAG, "Recon tracking service started in foreground")
    }

    @SuppressLint("MissingPermission")
    private fun requestLocationUpdates() {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3000L)
            .setMinUpdateIntervalMillis(1500L)
            .setMinUpdateDistanceMeters(GpsTrackerEngine.MIN_DISPLACEMENT_METERS)
            .setWaitForAccurateLocation(true)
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
            val unlockedCells = trackerEngine.processLocationPing(location)

            if (unlockedCells.isNotEmpty()) {
                val app = application as? FogOfWarApplication
                app?.repository?.unlockCells(unlockedCells)

                val count = app?.repository?.unlockedCells?.value?.size ?: 0
                val text = "Recon Active: $count total hexes cleared (${unlockedCells.size} new)"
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
