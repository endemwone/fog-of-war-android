package com.fogofwar.explorer.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface UnlockedCellDao {

    @Query("SELECT cellId FROM unlocked_cells")
    suspend fun getAllCellIds(): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCells(cells: List<UnlockedCellEntity>): List<Long>

    @Query("SELECT COUNT(*) FROM unlocked_cells")
    fun observeTotalCount(): Flow<Int>

    @Query("DELETE FROM unlocked_cells WHERE cellId IN (:cellIds)")
    suspend fun deleteCells(cellIds: List<Long>): Int

    @Query("DELETE FROM unlocked_cells")
    suspend fun clearAll(): Int
}
