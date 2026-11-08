package com.fogofwar.explorer.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "citadel_zones")
data class CitadelZoneEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String, // e.g. "Home Base", "Office HQ"
    val centerLat: Double,
    val centerLng: Double,
    val radiusMeters: Float = 200f,
    val isCloakActive: Boolean = true
)

@Dao
interface CitadelZoneDao {

    @Query("SELECT * FROM citadel_zones ORDER BY id ASC")
    fun observeAllCitadels(): Flow<List<CitadelZoneEntity>>

    @Query("SELECT * FROM citadel_zones ORDER BY id ASC")
    suspend fun getAllCitadels(): List<CitadelZoneEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCitadel(citadel: CitadelZoneEntity): Long

    @Update
    suspend fun updateCitadel(citadel: CitadelZoneEntity): Int

    @Delete
    suspend fun deleteCitadel(citadel: CitadelZoneEntity): Int

    @Query("DELETE FROM citadel_zones WHERE id = :id")
    suspend fun deleteById(id: Long): Int
}
