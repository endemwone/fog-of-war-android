package com.fogofwar.explorer.data

import android.util.Log
import com.fogofwar.explorer.domain.SpatialIndexer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class ExplorationRepository(
    private val dao: UnlockedCellDao,
    val spatialIndexer: SpatialIndexer,
    val citadelDao: CitadelZoneDao? = null,
    val relicDao: FogRelicDao? = null,
    private val coroutineScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val memorySet = ConcurrentHashMap.newKeySet<Long>()
    private val undoStack = ArrayDeque<Set<Long>>()

    private val _unlockedCells = MutableStateFlow<Set<Long>>(emptySet())
    val unlockedCells: StateFlow<Set<Long>> = _unlockedCells.asStateFlow()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    // Citadel and Relic flows
    val citadelZones: Flow<List<CitadelZoneEntity>> = citadelDao?.observeAllCitadels() ?: emptyFlow()
    val fogRelics: Flow<List<FogRelicEntity>> = relicDao?.observeAllRelics() ?: emptyFlow()
    val undiscoveredRelics: Flow<List<FogRelicEntity>> = relicDao?.observeUndiscoveredRelics() ?: emptyFlow()

    init {
        loadPersistedCells()
    }

    private fun loadPersistedCells() {
        coroutineScope.launch {
            try {
                val persisted = dao.getAllCellIds()
                if (persisted.isNotEmpty()) {
                    memorySet.addAll(persisted)
                    _unlockedCells.value = memorySet.toSet()
                    Log.i("ExplorationRepository", "Loaded ${persisted.size} persisted cells from SQLite")
                }
            } catch (e: Exception) {
                Log.e("ExplorationRepository", "Error loading cells from SQLite: ${e.message}", e)
            }
        }
    }

    suspend fun getAllPersistedCells(): List<UnlockedCellEntity> {
        return dao.getAllCells()
    }

    suspend fun getCellsUpToTime(maxTimestamp: Long): List<UnlockedCellEntity> {
        return dao.getCellsUpToTime(maxTimestamp)
    }

    /**
     * Efficiently ingests a batch of cells from Timeline import without triggering per-cell overhead.
     */
    suspend fun importBatchCells(cellIds: Collection<Long>): Int {
        if (cellIds.isEmpty()) return 0
        val newCells = cellIds.filter { memorySet.add(it) }
        if (newCells.isNotEmpty()) {
            _unlockedCells.value = memorySet.toSet()
            try {
                val now = System.currentTimeMillis()
                val entities = newCells.map { 
                    UnlockedCellEntity(
                        cellId = it,
                        unlockedAtTimestamp = now,
                        visitCount = 1,
                        clearanceScale = 1.0f
                    ) 
                }
                dao.insertCells(entities)
            } catch (e: Exception) {
                Log.e("ExplorationRepository", "Error batch inserting imported cells: ${e.message}", e)
            }
        }
        return newCells.size
    }

    /**
     * Unlocks cells with movement clearance scale and optionally records them as an undoable brush stroke.
     */
    fun unlockCells(
        cellIds: Collection<Long>, 
        recordForUndo: Boolean = false,
        clearanceScale: Float = 1.0f
    ): List<Long> {
        if (cellIds.isEmpty()) return emptyList()
        val newCells = cellIds.filter { memorySet.add(it) }
        if (newCells.isNotEmpty()) {
            _unlockedCells.value = memorySet.toSet()

            coroutineScope.launch {
                try {
                    val now = System.currentTimeMillis()
                    val entities = newCells.map { 
                        UnlockedCellEntity(
                            cellId = it, 
                            unlockedAtTimestamp = now,
                            visitCount = 1,
                            clearanceScale = clearanceScale
                        ) 
                    }
                    dao.insertCells(entities)
                } catch (e: Exception) {
                    Log.e("ExplorationRepository", "Error inserting cells into SQLite: ${e.message}", e)
                }
            }
        }

        if (recordForUndo) {
            val strokeSet = cellIds.toSet()
            if (strokeSet.isNotEmpty()) {
                undoStack.addLast(strokeSet)
                _canUndo.value = true
                Log.d("ExplorationRepository", "Recorded stroke for undo: ${strokeSet.size} cells (stack size: ${undoStack.size})")
            }
        }
        return newCells
    }

    /**
     * Reverts the most recent brush stroke, removing cells from in-memory cache and Room DB.
     * Returns the number of cells reverted, or 0 if undo stack is empty.
     */
    fun undoLastBrush(): Int {
        if (undoStack.isEmpty()) return 0
        val lastStroke = undoStack.removeLast()
        _canUndo.value = undoStack.isNotEmpty()

        if (lastStroke.isEmpty()) return 0

        memorySet.removeAll(lastStroke)
        _unlockedCells.value = memorySet.toSet()

        coroutineScope.launch {
            try {
                dao.deleteCells(lastStroke.toList())
                Log.i("ExplorationRepository", "Undid brush stroke: deleted ${lastStroke.size} cells from SQLite")
            } catch (e: Exception) {
                Log.e("ExplorationRepository", "Error deleting reverted cells from SQLite: ${e.message}", e)
            }
        }

        return lastStroke.size
    }

    // Citadel Management
    suspend fun addCitadel(label: String, lat: Double, lng: Double, radiusMeters: Float = 200f): Long {
        val entity = CitadelZoneEntity(
            label = label,
            centerLat = lat,
            centerLng = lng,
            radiusMeters = radiusMeters,
            isCloakActive = true
        )
        return citadelDao?.insertCitadel(entity) ?: -1L
    }

    suspend fun updateCitadel(citadel: CitadelZoneEntity) {
        citadelDao?.updateCitadel(citadel)
    }

    suspend fun removeCitadel(id: Long) {
        citadelDao?.deleteById(id)
    }

    suspend fun getAllCitadels(): List<CitadelZoneEntity> {
        return citadelDao?.getAllCitadels() ?: emptyList()
    }

    // Relic Management
    suspend fun addRelics(relics: List<FogRelicEntity>) {
        relicDao?.insertRelics(relics)
    }

    suspend fun markRelicDiscovered(cellId: Long, timestamp: Long = System.currentTimeMillis()) {
        relicDao?.markDiscovered(cellId, timestamp)
    }

    fun clearAll() {
        memorySet.clear()
        undoStack.clear()
        _canUndo.value = false
        _unlockedCells.value = emptySet()
        coroutineScope.launch {
            try {
                dao.clearAll()
                citadelDao?.getAllCitadels()?.forEach { citadelDao.deleteCitadel(it) }
                relicDao?.clearAll()
            } catch (e: Exception) {
                Log.e("ExplorationRepository", "Error clearing database: ${e.message}", e)
            }
        }
    }
}
