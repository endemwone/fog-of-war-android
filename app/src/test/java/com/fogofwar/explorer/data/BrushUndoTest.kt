package com.fogofwar.explorer.data

import com.fogofwar.explorer.domain.PureKotlinAxialSpatialIndexer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class FakeUnlockedCellDao : UnlockedCellDao {
    val persistedRows = mutableMapOf<Long, Long>()

    override suspend fun getAllCellIds(): List<Long> = persistedRows.keys.toList()

    override suspend fun getAllCells(): List<UnlockedCellEntity> =
        persistedRows.map { UnlockedCellEntity(cellId = it.key, unlockedAtTimestamp = it.value) }

    override suspend fun getCellsUpToTime(maxTimestamp: Long): List<UnlockedCellEntity> =
        persistedRows.filter { it.value <= maxTimestamp }
            .map { UnlockedCellEntity(cellId = it.key, unlockedAtTimestamp = it.value) }

    override suspend fun insertCells(cells: List<UnlockedCellEntity>): List<Long> {
        cells.forEach { persistedRows[it.cellId] = it.unlockedAtTimestamp }
        return cells.map { it.cellId }
    }

    override fun observeTotalCount(): Flow<Int> = flowOf(persistedRows.size)

    override suspend fun deleteCells(cellIds: List<Long>): Int {
        var count = 0
        cellIds.forEach { if (persistedRows.remove(it) != null) count++ }
        return count
    }

    override suspend fun clearAll(): Int {
        val count = persistedRows.size
        persistedRows.clear()
        return count
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class BrushUndoTest {

    private lateinit var fakeDao: FakeUnlockedCellDao
    private lateinit var repository: ExplorationRepository
    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    @Before
    fun setUp() {
        fakeDao = FakeUnlockedCellDao()
        val indexer = PureKotlinAxialSpatialIndexer()
        repository = ExplorationRepository(
            dao = fakeDao,
            spatialIndexer = indexer,
            coroutineScope = testScope
        )
    }

    @Test
    fun `initial state has empty cells and canUndo is false`() {
        assertEquals(0, repository.unlockedCells.value.size)
        assertFalse(repository.canUndo.value)
    }

    @Test
    fun `unlocking with recordForUndo sets canUndo to true`() = testScope.runTest {
        val stroke = listOf(101L, 102L, 103L)
        repository.unlockCells(stroke, recordForUndo = true)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(3, repository.unlockedCells.value.size)
        assertTrue(repository.canUndo.value)
        assertEquals(3, fakeDao.persistedRows.size)
    }

    @Test
    fun `undoLastBrush reverts the stroke from memory and SQLite`() = testScope.runTest {
        val stroke = listOf(201L, 202L, 203L, 204L)
        repository.unlockCells(stroke, recordForUndo = true)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(4, repository.unlockedCells.value.size)
        assertTrue(repository.canUndo.value)

        val revertedCount = repository.undoLastBrush()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(4, revertedCount)
        assertEquals(0, repository.unlockedCells.value.size)
        assertFalse("canUndo must be false after reverting the only stroke", repository.canUndo.value)
        assertEquals("Database must have reverted all cells", 0, fakeDao.persistedRows.size)
    }

    @Test
    fun `multiple brush strokes are undone in reverse LIFO order`() = testScope.runTest {
        // Base non-undoable cells (e.g. Home base or GPS pings)
        repository.unlockCells(listOf(1L, 2L), recordForUndo = false)

        // First brush stroke
        repository.unlockCells(listOf(10L, 11L), recordForUndo = true)

        // Second brush stroke
        repository.unlockCells(listOf(20L, 21L, 22L), recordForUndo = true)

        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(7, repository.unlockedCells.value.size) // 2 base + 2 stroke1 + 3 stroke2
        assertTrue(repository.canUndo.value)

        // Undo stroke 2
        val count2 = repository.undoLastBrush()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(3, count2)
        assertEquals(4, repository.unlockedCells.value.size)
        assertTrue("canUndo must still be true because stroke 1 remains in stack", repository.canUndo.value)
        assertTrue(repository.unlockedCells.value.containsAll(listOf(1L, 2L, 10L, 11L)))
        assertFalse(repository.unlockedCells.value.contains(20L))

        // Undo stroke 1
        val count1 = repository.undoLastBrush()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(2, count1)
        assertEquals(2, repository.unlockedCells.value.size) // Only base remains
        assertFalse(repository.canUndo.value)
        assertEquals(setOf(1L, 2L), repository.unlockedCells.value)
    }

    @Test
    fun `undoing on empty stack safely returns 0 without error`() {
        val reverted = repository.undoLastBrush()
        assertEquals(0, reverted)
        assertFalse(repository.canUndo.value)
    }

    @Test
    fun `unlocking stroke after real-time unrecorded stream still records stroke and enables undo`() = testScope.runTest {
        val cells = listOf(501L, 502L, 503L)
        // 1. In drag gestures, onDrag calls onCellsUnlocked (recordForUndo = false) while finger is moving
        repository.unlockCells(cells, recordForUndo = false)
        testDispatcher.scheduler.advanceUntilIdle()
        assertFalse("canUndo should be false during mid-drag unrecorded stream", repository.canUndo.value)

        // 2. On finger lift (onDragEnd), onBrushStrokeFinished calls unlockCells(cells, recordForUndo = true)
        // Even though cells were already in memorySet from step 1, this MUST record to undoStack and set canUndo = true
        repository.unlockCells(cells, recordForUndo = true)
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue("canUndo MUST be true after stroke is finalized", repository.canUndo.value)

        // 3. Trigger undo
        val reverted = repository.undoLastBrush()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(3, reverted)
        assertEquals(0, repository.unlockedCells.value.size)
        assertFalse(repository.canUndo.value)
    }
}
