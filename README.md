# Fog of War // Real-World Explorer

An interactive, RPG-style real-world exploration Android application built with modern **Kotlin** and **Jetpack Compose**, optimized for **Google Pixel 10a** running **Android 17**.

---

## 🌟 Key Features

* **Interactive OLED Abyss Map & 60 FPS Fog Shroud:**
  * Free dark vector style powered by MapLibre Native SDK (`https://tiles.openfreemap.org/styles/dark`).
  * 90% opacity pitch-black shroud (`#E6050508`) allowing faint ghost street outlines, with 1-tap toggle to 100% pure OLED Abyss mode.
  * Offscreen compositing buffer (`CompositingStrategy.Offscreen`) punching organic, soft feathered holes using `BlendMode.Clear`.
* **Dual-Architecture Spatial Indexing Engine (Uber H3 + Pure Kotlin):**
  * Hexagonal partitioning at **Uber H3 Resolution 10** ($\approx 65\text{m}$ edge).
  * Deterministic fallback to pure-Kotlin axial hex grid (`PureKotlinAxialSpatialIndexer`) if JNI runtime is unavailable on the host architecture.
* **Scout Brush & Non-Destructive Undo:**
  * Drag your finger to paint corridors across city blocks in real time.
  * **UNDO** capability: every brush stroke is recorded as a discreet batch in an undo stack, allowing immediate reversal from both the in-memory render loop and the SQLite database.
* **Persistent Anti-Drift GPS Engine & Foreground Service:**
  * Background `FogTrackerService` (`foregroundServiceType="location"`) recording movements with the screen off.
  * Multi-stage anti-drift filtering: drops indoor GPS drift (`accuracy > 25m`), stationary jitter (`displacement < 15m`), and transit noise (`speed > 90 km/h`).
  * Continuous line interpolation (`gridPathCells`) filling breadcrumb gaps between 15m and 500m.
* **Offline-First Zero-Stutter Caching:**
  * Room database storing unlocked cells.
  * In-memory `ConcurrentHashMap.newKeySet<Long>()` cache queried by camera viewport bounds so SQLite is never touched during 60 FPS panning.

---

## 🧪 Comprehensive Test Suite (TDD)

The project includes unit tests verifying spatial indexing, anti-drift GPS filtering, and stroke undo behavior:

* **`SpatialIndexerTest`**:
  * Deterministic 64-bit cell indexing
  * Lat/Lng roundtripping within resolution tolerance
  * 6-vertex hexagonal boundary calculation
  * Connected corridor line interpolation
  * Hex formatting
* **`GpsTrackerEngineTest`**:
  * Indoor drift rejection ($> 25\text{m}$)
  * Transit speed rejection ($> 25\text{ m/s}$)
  * Sub-15m displacement rejection
  * Breadcrumb gap interpolation ($15\text{m} - 500\text{m}$)
  * Teleport / flight guard ($> 500\text{m}$)
  * State reset verification
* **`BrushUndoTest`**:
  * Stroke recording & `canUndo` state transitions
  * Reverting cells from in-memory set & database
  * Multi-stroke LIFO undo order
  * Safe no-op on empty stack

Run unit tests via:
```powershell
.\gradlew.bat testDebugUnitTest
```

---

## 📱 Sideload & Deployment (Google Pixel 10a)

### 1. Build and Install via Wireless Debugging
```powershell
.\gradlew.bat installDebug
```

### 2. Launch Main Activity
```powershell
adb shell am start -n com.fogofwar.explorer/.ui.MainActivity
```

### 3. Stream Telemetry
```powershell
adb logcat -s ExplorationRepository:V GpsTrackerEngine:V FogTrackerService:V SpatialIndexer:V
```
