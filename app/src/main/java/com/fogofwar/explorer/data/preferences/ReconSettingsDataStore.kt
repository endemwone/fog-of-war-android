package com.fogofwar.explorer.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "recon_settings")

enum class TrackingProfile(
    val title: String,
    val description: String,
    val intervalMillis: Long,
    val minDistanceMeters: Float,
    val maxAccuracyMeters: Float
) {
    HIGH_FIDELITY_WALK(
        title = "High-Fidelity Walk",
        description = "2s updates, 5m displacement. Best for walking alleys & trails.",
        intervalMillis = 2000L,
        minDistanceMeters = 5f,
        maxAccuracyMeters = 30f
    ),
    BALANCED_RIDE(
        title = "Balanced Ride",
        description = "5s updates, 15m displacement. Ideal for cycling & daily commute.",
        intervalMillis = 5000L,
        minDistanceMeters = 15f,
        maxAccuracyMeters = 25f
    ),
    ECO_PASSIVE(
        title = "Eco Passive",
        description = "15s updates, 35m displacement. Saves maximum battery life.",
        intervalMillis = 15000L,
        minDistanceMeters = 35f,
        maxAccuracyMeters = 40f
    )
}

enum class MapVisualStyle(val title: String, val styleUri: String) {
    STANDARD_3D_NIGHT(
        title = "3D Tactical Night",
        styleUri = "mapbox://styles/mapbox/standard"
    ),
    OLED_DARK_MATTER(
        title = "OLED Dark Vector",
        styleUri = "mapbox://styles/mapbox/dark-v11"
    ),
    SATELLITE_RECON_HYBRID(
        title = "Satellite Recon Hybrid",
        styleUri = "mapbox://styles/mapbox/satellite-streets-v12"
    )
}

data class ReconSettings(
    val trackingProfile: TrackingProfile = TrackingProfile.BALANCED_RIDE,
    val maxAccuracyMeters: Float = 25.0f,
    val minDisplacementMeters: Float = 15.0f,
    val speedGovernorMs: Float = 25.0f, // 90 km/h
    val adaptiveSpeedRadius: Boolean = true,
    val fogOpacity: Float = 0.90f, // 90% Ghost Mode default
    val featherSharpness: Float = 0.65f,
    val showHexGrid: Boolean = true,
    val fogRegrowthDays: Int = 0, // 0 = disabled
    val mapVisualStyle: MapVisualStyle = MapVisualStyle.STANDARD_3D_NIGHT,
    val cameraPitchDegrees: Float = 0.0f
)

class ReconSettingsDataStore(private val context: Context) {

    companion object {
        val KEY_TRACKING_PROFILE = stringPreferencesKey("tracking_profile")
        val KEY_MAX_ACCURACY = floatPreferencesKey("max_accuracy_meters")
        val KEY_MIN_DISPLACEMENT = floatPreferencesKey("min_displacement_meters")
        val KEY_SPEED_GOVERNOR = floatPreferencesKey("speed_governor_ms")
        val KEY_ADAPTIVE_SPEED = booleanPreferencesKey("adaptive_speed_radius")
        val KEY_FOG_OPACITY = floatPreferencesKey("fog_opacity")
        val KEY_FEATHER_SHARPNESS = floatPreferencesKey("feather_sharpness")
        val KEY_SHOW_HEX_GRID = booleanPreferencesKey("show_hex_grid")
        val KEY_FOG_REGROWTH_DAYS = intPreferencesKey("fog_regrowth_days")
        val KEY_MAP_STYLE = stringPreferencesKey("map_visual_style")
        val KEY_CAMERA_PITCH = floatPreferencesKey("camera_pitch_degrees")
    }

    val settingsFlow: Flow<ReconSettings> = context.dataStore.data.map { prefs ->
        val profileName = prefs[KEY_TRACKING_PROFILE] ?: TrackingProfile.BALANCED_RIDE.name
        val profile = try {
            TrackingProfile.valueOf(profileName)
        } catch (e: Exception) {
            TrackingProfile.BALANCED_RIDE
        }

        val styleName = prefs[KEY_MAP_STYLE] ?: MapVisualStyle.STANDARD_3D_NIGHT.name
        val style = try {
            MapVisualStyle.valueOf(styleName)
        } catch (e: Exception) {
            MapVisualStyle.STANDARD_3D_NIGHT
        }

        ReconSettings(
            trackingProfile = profile,
            maxAccuracyMeters = prefs[KEY_MAX_ACCURACY] ?: 25.0f,
            minDisplacementMeters = prefs[KEY_MIN_DISPLACEMENT] ?: 15.0f,
            speedGovernorMs = prefs[KEY_SPEED_GOVERNOR] ?: 25.0f,
            adaptiveSpeedRadius = prefs[KEY_ADAPTIVE_SPEED] ?: true,
            fogOpacity = prefs[KEY_FOG_OPACITY] ?: 0.90f,
            featherSharpness = prefs[KEY_FEATHER_SHARPNESS] ?: 0.65f,
            showHexGrid = prefs[KEY_SHOW_HEX_GRID] ?: true,
            fogRegrowthDays = prefs[KEY_FOG_REGROWTH_DAYS] ?: 0,
            mapVisualStyle = style,
            cameraPitchDegrees = prefs[KEY_CAMERA_PITCH] ?: 0.0f
        )
    }

    suspend fun updateMapVisualStyle(style: MapVisualStyle) {
        context.dataStore.edit { prefs ->
            prefs[KEY_MAP_STYLE] = style.name
        }
    }

    suspend fun updateCameraPitch(pitch: Float) {
        context.dataStore.edit { prefs ->
            prefs[KEY_CAMERA_PITCH] = pitch
        }
    }

    suspend fun updateTrackingProfile(profile: TrackingProfile) {
        context.dataStore.edit { prefs ->
            prefs[KEY_TRACKING_PROFILE] = profile.name
            prefs[KEY_MAX_ACCURACY] = profile.maxAccuracyMeters
            prefs[KEY_MIN_DISPLACEMENT] = profile.minDistanceMeters
        }
    }

    suspend fun updateMaxAccuracy(accuracy: Float) {
        context.dataStore.edit { prefs ->
            prefs[KEY_MAX_ACCURACY] = accuracy
        }
    }

    suspend fun updateMinDisplacement(displacement: Float) {
        context.dataStore.edit { prefs ->
            prefs[KEY_MIN_DISPLACEMENT] = displacement
        }
    }

    suspend fun updateSpeedGovernor(speedMs: Float) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SPEED_GOVERNOR] = speedMs
        }
    }

    suspend fun updateAdaptiveSpeedRadius(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_ADAPTIVE_SPEED] = enabled
        }
    }

    suspend fun updateFogOpacity(opacity: Float) {
        context.dataStore.edit { prefs ->
            prefs[KEY_FOG_OPACITY] = opacity
        }
    }

    suspend fun updateFeatherSharpness(sharpness: Float) {
        context.dataStore.edit { prefs ->
            prefs[KEY_FEATHER_SHARPNESS] = sharpness
        }
    }

    suspend fun updateShowHexGrid(show: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SHOW_HEX_GRID] = show
        }
    }

    suspend fun updateFogRegrowthDays(days: Int) {
        context.dataStore.edit { prefs ->
            prefs[KEY_FOG_REGROWTH_DAYS] = days
        }
    }
}
