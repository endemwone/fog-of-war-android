package com.fogofwar.explorer.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "unlocked_cells")
data class UnlockedCellEntity(
    @PrimaryKey val cellId: Long,
    val unlockedAtTimestamp: Long = System.currentTimeMillis(),
    val visitCount: Int = 1,
    val clearanceScale: Float = 1.0f
)
