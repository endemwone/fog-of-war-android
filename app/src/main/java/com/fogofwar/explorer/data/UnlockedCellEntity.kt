package com.fogofwar.explorer.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "unlocked_cells")
data class UnlockedCellEntity(
    @PrimaryKey val cellId: Long,
    val unlockedAtTimestamp: Long = System.currentTimeMillis()
)
