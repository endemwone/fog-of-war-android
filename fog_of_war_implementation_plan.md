# MVP Implementation Plan: "Fog of War" Real-World Explorer

## 1. Project Overview & Core Philosophy

"Fog of War" turns real-world movement into an uncovered RPG map. The map starts covered in a dark shroud. As the user moves, their GPS path clears hexagons of fog. Users can also import their on-device Google Maps `Timeline.json` to backfill their historical footprint and see their `% Explored` for their local 5km zone.

### Target Specifications

* **OS & Hardware:** Android 17 (API 35+), optimized for Google Pixel 10a (`arm64-v8a`, OLED display).
* **Language & UI:** Kotlin 2.1+, Jetpack Compose, Material 3 (OLED Pitch-Black Theme).
* **MVP Philosophy:** Avoid fragile C++/JNI custom OpenGL shaders, massive offline tile files, and complex municipal GeoJSON topology in V1. Ship a rock-solid 60 FPS loop using standard Android & MapLibre primitives first.

---

## 2. Technical Architecture & Guardrails (CRITICAL FOR AGENT)

```
[ FusedLocationProviderClient ] ──(Accuracy <= 25m & Disp >= 15m)──> [ Speed Filter (< 25 m/s) ]
                                                                                │
                                                                                ▼
[ Timeline.json Stream Parser ] ──────────────────────────> [ H3 Indexer + gridPathCells Interpolation ]
                                                                                │
                                                                                ▼
                                                            [ Room DB (UnlockedHex) + HashSet Cache ]
                                                                                │
                                                          ┌─────────────────────┴─────────────────────┐
                                                          ▼                                           ▼
                                          [ Compose Canvas Overlay Mask ]             [ Local Zone % Calculator ]
                                          (BlendMode.Clear over MapView)              (gridDisk k=80 around Home)
```

### Strict Architectural Rules (Do Not Violate)

1. **NO Custom OpenGL/C++ Shaders:** Do not implement `org.maplibre.android.maps.renderer.customlayer`. Use a Jetpack Compose `Canvas` layered directly over the MapLibre view, using `BlendMode.Clear` (with `CompositingStrategy.Offscreen`) to punch soft-edged holes in the fog overlay.
2. **NO Offline Tile Bundling in MVP:** Use the free, unauthenticated vector style `https://tiles.openfreemap.org/styles/dark` (which MapLibre automatically caches locally up to 50MB).
3. **Spatial Grid Engine:** Use Uber H3 at **Resolution 10** ($\approx 65\text{m}$ cell edge).
   * *Fallback Note:* If `com.uber:h3` JNI fails to load on Android `arm64-v8a` during build, implement a deterministic pure-Kotlin `SpatialGrid` using a $0.0005^\circ \times 0.0005^\circ$ ($\approx 55\text{m}$) quantized `LatLng` bit-packed `Long` key so the app compiles and runs with zero native C++ dependency issues.
4. **Preventing "Breadcrumb Gaps" (Line Interpolation):** Background GPS pings at cycling/driving speeds can be 50m–200m apart. Whenever a new valid GPS point arrives and is $< 500\text{m}$ from the previous point, **interpolate a continuous line of cells** between `lastCell` and `currentCell` (`gridPathCells` or Bresenham line algorithm) so the user uncovers a solid corridor, not isolated dots.
5. **Preventing Indoor GPS Drift:** Reject any location where `location.accuracy > 25.0f` meters. Require a minimum displacement of `15.0f` meters from the last accepted location before processing. Ignore speeds $> 25\text{ m/s}$ ($90\text{ km/h}$) to prevent highway/train/flight cheese.

---

## 3. Step-by-Step Milestones

### Milestone 1: The "Fake-Walk" Render Loop (Zero GPS, Zero DB)

**Objective:** Prove the map loads and the fog mask clears at 60 FPS via touch interaction.

* [ ] **Dependencies (`build.gradle.kts`):**
  * MapLibre Native Android: `org.maplibre.gl:android-sdk:11.5.1`
  * Room Database, Coroutines, Lifecycle ViewModel Compose, Kotlinx Serialization.
* [ ] **Map View & Fog Canvas:**
  * Wrap MapLibre `MapView` inside an `AndroidView`. Load style `https://tiles.openfreemap.org/styles/dark`.
  * Listen to camera move events (`addOnCameraMoveListener`) to trigger a state update of the current `Projection` and `LatLngBounds`.
  * Place a full-screen Jetpack Compose `Canvas` directly on top of the `AndroidView` (with `pointerInput` passthrough so gestures still pan/zoom the map).
  * Use `Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }` on the `Canvas`.
  * Draw a full-screen rectangle with color `#E6050508` (90% opacity pitch-black so faint road ghosts are visible; provide a UI toggle for `100% #FF000000` OLED Abyss Mode).
  * For every unlocked cell within the current `LatLngBounds`, convert its center `LatLng` to screen pixel `(x, y)` via `map.projection.toScreenLocation(latLng)` and draw a circle with `BlendMode.Clear` and a radial gradient brush (solid inner radius, feathered outer edge) so overlapping hexes merge into smooth organic corridors.
* [ ] **Touch-to-Clear Test Mode:**
  * Add a debug toggle "Sandbox Brush". When enabled, tapping the map converts the screen coordinate to `LatLng`, resolves the cell ID, adds it to an in-memory `MutableStateFlow<Set<Long>>`, and immediately punches a hole in the fog.

---

### Milestone 2: Persistent GPS Tracking & Anti-Drift Engine

**Objective:** Walk or ride outside with the screen off and record a continuous, drift-free cleared path in SQLite.

* [ ] **Room Database Schema:**
  ```kotlin
  @Entity(tableName = "unlocked_cells")
  data class UnlockedCellEntity(
      @PrimaryKey val cellId: Long,
      val unlockedAtTimestamp: Long
  )

  @Dao
  interface UnlockedCellDao {
      @Query("SELECT cellId FROM unlocked_cells")
      suspend fun getAllCellIds(): List<Long>

      @Insert(onConflict = OnConflictStrategy.IGNORE)
      suspend fun insertCells(cells: List<UnlockedCellEntity>)

      @Query("SELECT COUNT(*) FROM unlocked_cells")
      fun observeTotalCount(): Flow<Int>
  }
  ```
* [ ] **In-Memory Cache (`ExplorationRepository`):**
  * On app startup, load all `cellId`s from Room into a thread-safe `ConcurrentHashMap.newKeySet<Long>()` exposed as a `StateFlow<Set<Long>>`.
  * Viewport queries filter this in-memory set against the active `LatLngBounds` so SQLite is never queried during 60 FPS map panning.
* [ ] **Foreground Location Service (`FogTrackerService`):**
  * Declare `android:foregroundServiceType="location"` in `AndroidManifest.xml`.
  * Provide an explicit **"Start / Stop Exploring"** FAB on the main screen. Do not auto-start on boot.
  * Request permissions sequentially: `ACCESS_FINE_LOCATION` + `POST_NOTIFICATIONS` first.
  * Configure `LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3000L)` with `setMinUpdateDistanceMeters(15f)`.
* [ ] **Path Interpolation Logic:**
  ```kotlin
  fun processNewLocation(prevLoc: Location?, newLoc: Location): List<Long> {
      if (newLoc.accuracy > 25f) return emptyList()
      if (newLoc.hasSpeed() && newLoc.speed > 25f) return emptyList() // Ignore > 90 km/h
      if (prevLoc != null && prevLoc.distanceTo(newLoc) < 15f) return emptyList()

      val targetCells = mutableListOf<Long>()
      if (prevLoc != null && prevLoc.distanceTo(newLoc) <= 500f) {
          // Interpolate points every 20 meters between prevLoc and newLoc
          targetCells.addAll(interpolateCellsBetween(prevLoc, newLoc, stepMeters = 20.0))
      } else {
          targetCells.add(latLngToCellId(newLoc.latitude, newLoc.longitude))
      }
      return targetCells.distinct()
  }
  ```

---

### Milestone 3: On-Device Google Timeline Importer & Local Stats

**Objective:** Parse modern Android on-device `Timeline.json` files without running out of memory, and calculate `% Explored`.

* [ ] **Target JSON Schema (Modern On-Device Export):**
  Users export this via *Android Settings -> Location -> Location Services -> Timeline -> Export Timeline*. The file contains `semanticSegments`. Your streaming parser (`android.util.JsonReader`) must extract coordinates from two specific paths inside each object in the `semanticSegments` array:
  1. `timelinePath` array -> `point` string (Format: `"12.9715987°, 77.5945627°"`):
     ```json
     {
       "semanticSegments": [
         {
           "timelinePath": [
             { "point": "12.9715987°, 77.5945627°", "time": "2026-10-14T08:12:00.000+05:30" }
           ]
         }
       ]
     }
     ```
  2. `visit` object -> `topCandidate` -> `placeLocation` -> `latLng` string (Format: `"12.9715987°, 77.5945627°"`):
     ```json
     {
       "visit": {
         "topCandidate": {
           "placeLocation": { "latLng": "12.9715987°, 77.5945627°" }
         }
       }
     }
     ```
* [ ] **Streaming Parser Implementation (`TimelineImporter.kt`):**
  * Launch via `ActivityResultContracts.OpenDocument()` accepting `application/json` or `*/*`.
  * Open an `InputStreamReader` wrapped in `android.util.JsonReader`. **NEVER** read the whole file into a `String`.
  * Parse `"lat°, lng°"` strings by stripping the `°` symbol and splitting on `,`.
  * Interpolate sequential points within the same `timelinePath` segment if they are $< 500\text{m}$ apart.
  * Batch insert into Room in chunks of `5,000` `UnlockedCellEntity` items, emitting progress to the UI (`"Imported 45,000 historical footprints..."`).
* [ ] **Local Zone `% Explored` Calculator:**
  * Allow the user to long-press or tap a button to set their **"Home Base" coordinate** (saved in `SharedPreferences` / `DataStore`).
  * Define the user's **"Local Sector"** as a $5\text{ km}$ radius bounding circle around their Home Base.
  * Compute:
    $$\text{Local Sector Explored \%} = \left( \frac{\text{Unlocked Cells within } 5\text{ km of Home Base}}{\text{Total Possible Cells in } 5\text{ km Radius}} \right) \times 100$$
  * Display a sleek bottom-sheet HUD showing:
    * **Total Hexes Uncovered:** `e.g., 4,812`
    * **Total Area Cleared:** `e.g., 14.5 km²`
    * **5km Home Sector Explored:** `e.g., 18.42%`
    * **Fog Opacity Toggle:** `90% Ghost Mode` vs `100% OLED Abyss`

---

## 4. Acceptance Criteria Checklist

1. **Zero Native Crashes:** App compiles and runs on API 35+ without JNI `UnsatisfiedLinkError` or OpenGL `SIGSEGV`.
2. **Smooth Panning:** Panning and zooming the map with 20,000 unlocked cells in the database maintains 60 FPS because only cells inside the visible camera `LatLngBounds` are projected and drawn on the Compose `Canvas`.
3. **Continuous Corridors:** Riding a bike or walking at normal speed produces a solid, connected cleared path on the map with feathered edges, not disconnected circles.
4. **Modern Timeline Support:** Importing a 100MB+ on-device `Timeline.json` completes in under 15 seconds with a live progress counter and zero `OutOfMemoryError`.