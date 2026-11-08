package com.fogofwar.explorer.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "fog_relics")
data class FogRelicEntity(
    @PrimaryKey val cellId: Long,
    val title: String,
    val category: String, // "VIEWPOINT", "PARK", "MONUMENT", "UNCHARTED_POCKET"
    val latitude: Double,
    val longitude: Double,
    val discoveredAtTimestamp: Long? = null // null = still shrouded in fog
)

@Dao
interface FogRelicDao {

    @Query("SELECT * FROM fog_relics ORDER BY title ASC")
    fun observeAllRelics(): Flow<List<FogRelicEntity>>

    @Query("SELECT * FROM fog_relics WHERE discoveredAtTimestamp IS NULL")
    fun observeUndiscoveredRelics(): Flow<List<FogRelicEntity>>

    @Query("SELECT * FROM fog_relics")
    suspend fun getAllRelics(): List<FogRelicEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRelics(relics: List<FogRelicEntity>): List<Long>

    @Query("UPDATE fog_relics SET discoveredAtTimestamp = :timestamp WHERE cellId = :cellId AND discoveredAtTimestamp IS NULL")
    suspend fun markDiscovered(cellId: Long, timestamp: Long): Int

    @Query("DELETE FROM fog_relics")
    suspend fun clearAll(): Int
}
