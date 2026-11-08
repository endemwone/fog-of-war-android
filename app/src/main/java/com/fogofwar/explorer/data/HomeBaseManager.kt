package com.fogofwar.explorer.data

import android.content.Context
import android.content.SharedPreferences

data class HomeBase(
    val latitude: Double,
    val longitude: Double,
    val isSet: Boolean
)

/**
 * Stores and retrieves user's persistent Home Base coordinates.
 */
class HomeBaseManager(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "fog_of_war_home_base_prefs"
        private const val KEY_HOME_LAT = "home_latitude"
        private const val KEY_HOME_LNG = "home_longitude"
        private const val KEY_IS_SET = "is_home_base_set"
    }

    fun getHomeBase(): HomeBase {
        val isSet = prefs.getBoolean(KEY_IS_SET, false)
        val lat = prefs.getFloat(KEY_HOME_LAT, 10.6762f).toDouble()
        val lng = prefs.getFloat(KEY_HOME_LNG, 75.9703f).toDouble()
        return HomeBase(lat, lng, isSet)
    }

    fun setHomeBase(latitude: Double, longitude: Double) {
        prefs.edit()
            .putFloat(KEY_HOME_LAT, latitude.toFloat())
            .putFloat(KEY_HOME_LNG, longitude.toFloat())
            .putBoolean(KEY_IS_SET, true)
            .apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }
}
