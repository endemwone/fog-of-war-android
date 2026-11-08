package com.fogofwar.explorer

import android.app.Application
import com.fogofwar.explorer.data.AppDatabase
import com.fogofwar.explorer.data.ExplorationRepository
import com.fogofwar.explorer.domain.SpatialIndexerFactory
import org.maplibre.android.MapLibre

class FogOfWarApplication : Application() {

    lateinit var database: AppDatabase
        private set

    lateinit var repository: ExplorationRepository
        private set

    override fun onCreate() {
        super.onCreate()

        // 1. Initialize MapLibre Native singleton
        MapLibre.getInstance(this)

        // 2. Initialize Room Database & Spatial Indexer
        database = AppDatabase.getInstance(this)
        val spatialIndexer = SpatialIndexerFactory.get()

        // 3. Initialize Exploration Repository (Room + In-memory cache)
        repository = ExplorationRepository(
            dao = database.unlockedCellDao(),
            spatialIndexer = spatialIndexer,
            citadelDao = database.citadelZoneDao(),
            relicDao = database.fogRelicDao()
        )
    }
}
