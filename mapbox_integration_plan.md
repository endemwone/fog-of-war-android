# Phase 3 Implementation Plan: Mapbox SDK v11 Aesthetic & 3D Upgrade

> **Target Platform:** Android 17 (API 35+ / API 37)  
> **Target Device:** Google Pixel 10a (`arm64-v8a`, OLED Display)  
> **Language & UI Framework:** Kotlin 2.1+, Jetpack Compose, Material 3 (OLED Pitch-Black Abyss Palette)  
> **Base Codebase:** `https://github.com/endemwone/fog-of-war-android` (Phase 2 Complete)  
> **Credentials Location:** `C:/Users/aadel/.env` containing `MAPBOX_TOKEN=pk.eyJ...`

---

## 1. Objective & Architectural Guardrails

Upgrade the map rendering engine from **MapLibre Native** to **Mapbox Maps SDK v11.9.0 (Jetpack Compose extension)** while preserving 100% of the Phase 2 architecture (Room v2 database, H3/Axial dual spatial indexer, foreground GPS service, Citadel cloaks, and AccessibilityService Timeline auto-pilot).

### Critical Engineering Guardrails (DO NOT VIOLATE)
1. **Zero Custom Maven Repo Auth (`mavenCentral()` Only):** Mapbox SDK v11.4+ is published directly on `mavenCentral()`. **Do NOT** add `api.mapbox.com/downloads/v2/releases/maven` to `settings.gradle.kts`. Doing so with a `pk.` public token will cause a `401 Unauthorized` Gradle sync failure.
2. **Automatic Resource Token Injection:** Mapbox v11 automatically reads `R.string.mapbox_access_token` at runtime. Inject the token from `C:/Users/aadel/.env` strictly via `resValue("string", "mapbox_access_token", mapboxToken)` in `app/build.gradle.kts`.
3. **Bulk JNI Coordinate Projection (`pixelsForCoordinates`):** Never call `mapboxMap.pixelForCoordinate(point)` inside a per-cell loop on the UI thread (which causes 2,000+ JNI crossings per frame). Always batch visible coordinates into a single `List<Point>` and invoke `mapboxMap.pixelsForCoordinates(points)` once per camera update.
4. **3D Pitch Foreshortening Compensation:** When the Mapbox camera tilts (`pitch > 0°`), a flat 2D screen-space `drawCircle` stretches into a giant vertical oval toward the horizon. Compensate for camera tilt by scaling the vertical axis of the eraser brush by `cos(Math.toRadians(cameraPitch))` (using `withTransform { scale(scaleX = 1f, scaleY = pitchScale, pivot = center) }`) or projecting the 6 hex boundary vertices directly.

---

## 2. Sequential Implementation Milestones

### Milestone 9.1: Token Ingestion & Gradle Dependency Swap

* [ ] **Keep `settings.gradle.kts` Clean:**
  Ensure `dependencyResolutionManagement` uses standard `google()` and `mavenCentral()` without custom Mapbox credentials blocks.

* [ ] **Read `C:/Users/aadel/.env` in `app/build.gradle.kts`:**
  Add a helper function at the top of `app/build.gradle.kts` to extract `MAPBOX_TOKEN` safely without committing secrets to git:
  ```kotlin
  import java.io.File
  import java.util.Properties

  fun resolveMapboxToken(): String {
      val envFile = File("C:/Users/aadel/.env")
      if (envFile.exists()) {
          envFile.readLines().forEach { line ->
              val trimmed = line.trim()
              if (trimmed.startsWith("MAPBOX_TOKEN=")) {
                  return trimmed
                      .substringAfter("MAPBOX_TOKEN=")
                      .trim()
                      .removeSurrounding("\"")
                      .removeSurrounding("'")
              }
          }
      }
      val localProps = File(rootDir, "local.properties")
      if (localProps.exists()) {
          val props = Properties().apply { load(localProps.inputStream()) }
          props.getProperty("MAPBOX_TOKEN")?.let { return it }
      }
      return System.getenv("MAPBOX_TOKEN") ?: ""
  }

  val mapboxToken = resolveMapboxToken()
  ```

* [ ] **Inject Resource & Swap Dependencies in `app/build.gradle.kts`:**
  * Inside `defaultConfig`:
    ```kotlin
    resValue("string", "mapbox_access_token", mapboxToken)
    ```
  * Inside `dependencies`:
    * Remove `org.maplibre.gl:android-sdk` (and any MapLibre artifacts).
    * Add official Mapbox v11 artifacts from Maven Central:
      ```kotlin
      implementation("com.mapbox.maps:android:11.9.0")
      implementation("com.mapbox.extension:maps-compose:11.9.0")
      ```

---

### Milestone 9.2: Persistent `MapboxMap` Viewport & Bulk Projection Bridge

* [ ] **Refactor `MapWithFogContainer.kt` to `MapboxMap`:**
  * Retain the outer-scaffold instantiation pattern so switching across the 4 bottom tabs (`Scout`, `Expeditions`, `Intelligence`, `Settings`) keeps the Mapbox surface alive with **0ms tab-switch latency**.
  * Use `rememberMapViewportState` initialized to the user's Home Base or last known coordinate (`zoom = 15.2`, `pitch = 0.0` default, supporting 2-finger tilt up to `45.0°`).
  * Hide noisy default Mapbox ornaments (scale bar, attribution text clutter) or tint the compass ornament to match `GlassSlateSurface` (`#141419`) and `MatrixCyan` (`#00F5D4`).

* [ ] **Implement High-FPS Bulk Coordinate Projection:**
  * Whenever the camera state changes (`mapViewportState.cameraState`) or the unlocked cell set updates:
    1. Query `mapboxMap.coordinateBoundsForCamera(cameraState.toCameraOptions())` to obtain the visible `[southWest, northEast]` bounding box.
    2. Filter the in-memory `ConcurrentHashMap.newKeySet<Long>()` for cells within the visible bounds.
    3. Convert visible cell centers to `com.mapbox.geojson.Point.fromLngLat(lng, lat)`.
    4. Execute a **single bulk JNI call**:
       ```kotlin
       val screenPixels: List<ScreenCoordinate> = mapboxMap.pixelsForCoordinates(visiblePoints)
       ```
    5. Pass the resulting screen offsets, per-cell `clearanceScale`, and current `cameraState.pitch` into `FogOverlayCanvas`.

* [ ] **Update `FogOverlayCanvas.kt` for 3D Pitch Foreshortening:**
  * Keep `Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }`.
  * Compute vertical foreshortening factor:
    ```kotlin
    val pitchRad = Math.toRadians(cameraPitch.coerceIn(0.0, 60.0))
    val verticalScale = kotlin.math.cos(pitchRad).toFloat().coerceAtLeast(0.45f)
    ```
  * When punching `BlendMode.Clear` radial gradient holes for each unlocked cell, wrap the draw call in `withTransform`:
    ```kotlin
    withTransform({
        if (verticalScale < 0.98f) {
            scale(scaleX = 1.0f, scaleY = verticalScale, pivot = centerOffset)
        }
    }) {
        drawCircle(
            brush = radialEraserBrush,
            radius = scaledRadiusPx,
            center = centerOffset,
            blendMode = BlendMode.Clear
        )
    }
    ```
  * This guarantees that tilting the map into 3D perspective compresses the circular cutouts into perspective-aligned ellipses that stay locked onto the streets.

---

### Milestone 9.3: Mapbox Standard 3D Lighting, Satellite Hybrid & Style Switcher

* [ ] **Add Map Style Setting to `ReconSettingsDataStore.kt`:**
  Define an enum `MapVisualStyle`:
  1. `STANDARD_3D_NIGHT`: `Style.STANDARD` configured with dynamic 3D buildings, `"night"` light preset, and decluttered POIs:
     ```kotlin
     mapboxMap.loadStyle(Style.STANDARD) { style ->
         style.setStyleImportConfigProperty("basemap", "lightPreset", Value.valueOf("night"))
         style.setStyleImportConfigProperty("basemap", "showPointOfInterestLabels", Value.valueOf(false))
         style.setStyleImportConfigProperty("basemap", "showTransitLabels", Value.valueOf(false))
         style.setStyleImportConfigProperty("basemap", "show3dObjects", Value.valueOf(true))
     }
     ```
  2. `OLED_DARK_MATTER`: `Style.DARK` (`mapbox://styles/mapbox/dark-v11`) — flat, ultra-minimalist monochrome dark vector map for maximum contrast with the `#00F5D4` H3 grid.
  3. `SATELLITE_RECON_HYBRID`: `Style.SATELLITE_STREETS` (`mapbox://styles/mapbox/satellite-streets-v12`) — burns through the pitch-black fog to reveal real high-resolution satellite photography and glowing street vectors underneath.

* [ ] **Expose Style Controls in UI:**
  * **Tab 4 (Settings):** Add a "Map Engine & Optics Style" selector card allowing switching between `3D Tactical Night`, `OLED Dark Vector`, and `Satellite Recon Hybrid`, plus a quick `2D Top-Down (0°)` vs `3D Tactical Pitch (40°)` camera toggle.
  * **Tab 1 (Scout Quick HUD):** Add a compact layers pill on the top-right edge to cycle styles or tilt the camera on the fly while scouting.

---

### Milestone 9.4: Wireless ADB Deployment & Verification

* [ ] **Compile, Install, and Launch on Connected Pixel 10a:**
  ```bash
  ./gradlew assembleDebug installDebug && adb shell am start -n com.fogofwar/.MainActivity
  ```

* [ ] **Verification Checklist:**
  1. Gradle syncs from `mavenCentral()` and builds cleanly using `C:/Users/aadel/.env` with zero hardcoded keys in source control.
  2. Mapbox loads `STANDARD_3D_NIGHT` with 3D extruded buildings and dark lighting at 60–120 FPS.
  3. Switching to `SATELLITE_RECON_HYBRID` reveals crisp aerial photography strictly inside the cleared fog corridors.
  4. Tilting the camera to 40° foreshortens the fog holes accurately without stretching toward the horizon.
  5. Panning, pinch-zooming, Scout brush painting, Undo, Citadel shields, Relic beacons, and the Intelligence Time-Lapse player operate with zero frame drops.