# "Fog of War" Real-World Explorer — System Specification

> **Target Platform:** Android 17 (API 35+ / API 37)  
> **Target Device:** Google Pixel 10a (`arm64-v8a`, OLED Display)  
> **Language & UI Framework:** Kotlin 2.1+, Jetpack Compose, Material 3 (OLED Pitch-Black Abyss Palette)  
> **Base Engine:** Mapbox Maps SDK v11.9.0 (Jetpack Compose Extension)  
> **Repository:** `https://github.com/endemwone/fog-of-war-android`  
> **Current Version:** `1.0.0` (Production Debug Build)

---

## 1. Executive System Overview

**Fog of War** is an offline-first real-world exploration Android application that transforms physical movement into an uncovered tactical RPG map. 
The entire world is concealed under an atmospheric pitch-black OLED shroud (`#000000`). As the user physically walks, runs, cycles, or imports historical on-device Google Maps timeline archives, their path carves soft-feathered clearings through the fog, revealing the underlying roads, 3D buildings, and terrain in real time.

### Core Architectural Principles
1. **OLED Abyss Aesthetics:** High-contrast pitch black (`#000000`), neon emerald (`#10B981`), matrix cyan (`#00F5D4`), and glassmorphic slate overlays (`#141419`) engineered to minimize Pixel 10a battery consumption.
2. **Mapbox Maps SDK v11 Architecture:** Hardware-accelerated 3D vector map engine rendering extruded buildings, customizable lighting, and satellite photography via official Jetpack Compose bindings (`com.mapbox.maps.extension.compose.MapboxMap`).
3. **Deterministic Offline-First Privacy:** Zero remote servers, zero network telemetry, zero required user accounts. All geospatial footprint data remains strictly on the physical device in SQLite.
4. **60–120 FPS Viewport Rendering:** High-performance compositing pipeline using Jetpack Compose `Canvas` with native `BlendMode.Clear` on an offscreen buffer directly layered over Mapbox vector and satellite tiles.
5. **Single-Batch JNI Projection Bridge:** Bulk coordinate transformation via `mapboxMap.pixelsForCoordinates(visiblePoints)`, eliminating per-cell JNI overhead for thousands of active footprints.
6. **3D Perspective Foreshortening:** Automatic radial eraser compression along the vertical axis via `cos(pitch)` scale transform, ensuring perspective-aligned ellipse cutouts when tilting the camera into 3D.
7. **Resilient Dual-Engine Spatial Index:** Resolution 10 Uber H3 spatial index (~65m hexagonal cell edge) with an automatic fallback to a pure-Kotlin bit-packed 64-bit axial hexagonal grid when native JNI binaries are unavailable.
8. **Anti-Drift Background Telemetry:** Intelligent GPS filtering ignoring multipath noise, stationary jitter, and transit speed cheese, with continuous corridor line interpolation.
9. **Timeline Auto-Pilot:** Built-in Android `AccessibilityService` that automates system settings navigation to export and ingest on-device Google Maps `Timeline.json` archives in a single tap.

---

## 2. System Architecture & Component Hierarchy

```
                            [ MainActivity / Root Scaffold ]
                                            │
        ┌───────────────────────┬───────────┴───────────┬───────────────────────┐
        ▼                       ▼                       ▼                       ▼
  [ Tab 1: Scout ]     [ Tab 2: Expeditions ]  [ Tab 3: Intelligence ]  [ Tab 4: Settings ]
    - Persistent Mapbox  - Uncharted Radar       - Rank Calculator        - Power Profiles
    - Fog Canvas Mask    - Procedural Quests     - 5km Sector Ledger      - Shader Sliders
    - 3D Tilt Controls   - Relic POI Beacons     - Time-Lapse Player      - Map Engine Optics
    - Citadel Masks      - Custom Pin Drops      - Historical Scrubber    - Auto-Pilot Hub
    - Quick Action HUD   - Compass Bearings      - XP Progress Track      - Data Vault Purge
        │                       │                       │                       │
        └───────────────────────┴───────────┬───────────┴───────────────────────┘
                                            ▼
                    [ ExplorationRepository & ReconSettingsDataStore ]
                                            │
                   ┌────────────────────────┼────────────────────────┐
                   ▼                        ▼                        ▼
          [ unlocked_cells ]        [ citadel_zones ]         [ fog_relics ]
          (Room SQLite v2)          (Privacy Cloaks)          (POI Landmarks)
```

---

## 3. Functional Specifications

### 3.1. 4-Tab Navigation & Persistent Mapbox Viewport Retention
* **Navigation Architecture:** Anchored by `FogBottomNavBar`, a glassmorphic bottom bar (`#141419` at 90% alpha, 1dp `#2600F2FE` top border) providing instant switching between 4 sealed routes:
  1. `Scout` (`ScreenRoute.Scout`): Primary exploration cockpit.
  2. `Expeditions` (`ScreenRoute.Expeditions`): Procedural quests and nearby uncharted pockets.
  3. `Intelligence` (`ScreenRoute.Intelligence`): Progression tier, sector metrics, and time-lapse chronicle.
  4. `Settings` (`ScreenRoute.Settings`): GPS power profiles, shader tuning, Mapbox visual styles, Timeline auto-pilot, and data vault.
* **Zero-Latency Map Viewport Retention:**
  * Mapbox's `MapboxMap` composable is hosted in an outer composition layer (`MapWithFogContainer`).
  * The map instance is persistently retained across tab switches without destroying or detaching the surface.
  * Returning to the Scout tab has **0ms latency** with zero tile re-fetching, zero map re-initialization, and zero frame drops.
* **ClassLoader Circular Dependency Guard:** `ScreenRoute.items` uses a dynamic property getter (`val items: List<ScreenRoute> get() = ...`) to prevent static classloader `<clinit>` circular initialization issues.

---

### 3.2. Mapbox SDK v11 Engine & Multi-Style Optics
The rendering engine uses **Mapbox Maps SDK v11.9.0** (`com.mapbox.maps:android` and `com.mapbox.extension:maps-compose`).

* **Map Visual Styles (`MapVisualStyle`):**
  1. **`STANDARD_3D_NIGHT` (`Style.STANDARD`):** Mapbox Standard 3D vector map featuring dynamic extruded 3D buildings, pitch-black night lighting (`basemap.lightPreset = "night"`), decluttered labels, and 3D terrain.
  2. **`OLED_DARK_MATTER` (`Style.DARK`):** Ultra-minimalist monochrome vector style (`mapbox://styles/mapbox/dark-v11`) providing optimal contrast with glowing cyan hex boundaries.
  3. **`SATELLITE_RECON_HYBRID` (`Style.SATELLITE_STREETS`):** Crisp high-resolution aerial photography burned through the pitch-black fog with glowing highway shields and vector road lines.
* **3D Perspective Camera & Tilt Support:**
  * Supports smooth camera transitions between 2D Top-Down (`0.0°`) and 3D Tactical Pitch (`40.0°`).
  * Dedicated top-right tactical floating button and settings toggle for instant tilt animation via `mapViewportState.easeTo(...)`.
* **Credential Architecture:**
  * **Runtime Token (`MAPBOX_TOKEN_PK`):** Public token injected dynamically via Gradle `resValue("string", "mapbox_access_token", ...)` from `C:/Users/aadel/.env`.
  * **Downloads Token (`MAPBOX_TOKEN_SK`):** Secret token with `downloads:read` scope loaded by `settings.gradle.kts` for authenticating Mapbox Maven artifact downloads.
  * Zero hardcoded tokens in source control.

---

### 3.3. Fog of War Canvas Mask Pipeline (`FogOverlayCanvas`)
* **Offscreen Compositing:** Full-screen Jetpack Compose `Canvas` with `Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }`.
* **High-FPS Bulk JNI Projection Bridge:**
  * On viewport pan/zoom, visible geographic bounds are computed via `mapboxMap.coordinateBoundsForCamera(...)`.
  * In-memory cell coordinates are filtered and converted in a **single bulk JNI call**: `mapboxMap.pixelsForCoordinates(visiblePoints)`.
* **3D Tilt Foreshortening:**
  * When camera pitch $> 0°$, circular eraser holes are compressed vertically by `cos(Math.toRadians(cameraPitch))` using `withTransform { scale(1.0f, verticalScale, pivot) }`.
  * Ensures perspective-aligned ellipses that stay locked to street alignments at any tilt angle without distortion.
* **Atmospheric Shroud:**
  * *Ghost Mode (90% Opacity `#E6050508`):* Faint street outlines and landmarks remain visible to aid navigation.
  * *OLED Abyss Mode (100% Opacity `#000000`):* True unlit black for maximum OLED battery savings.
* **Feathered Radial Eraser:** Punches holes with `BlendMode.Clear` using a two-stop radial gradient (inner solid radius + adjustable outer feathered softness).
* **Hex Grid Rendering:** Displays glowing emerald/cyan boundary polygons (`#4710B981`) for all unlocked cells in the viewport.
* **Privacy Citadel Masks:** When a Citadel Zone has `isCloakActive == true`, renders an opaque `#141419` protective circle with a double Matrix Cyan border and central octagonal shield icon over the cleared roads to conceal sensitive home or workplace locations.
* **Beacon Pins:** Renders undiscovered and discovered `FogRelic` beacon pins directly on the canvas above the fog shroud.

---

### 3.4. Spatial Indexing & Hexagonal Grid (`SpatialIndexer`)
* **Resolution:** H3 Resolution 10 (~65m edge length, ~15,000 $m^2$ hexagonal area).
* **Dual-Engine Architecture:**
  * **Native Engine (`UberH3SpatialIndexer`):** Backed by `com.uber:h3:4.1.1` JNI native library.
  * **Fallback Engine (`PureKotlinAxialSpatialIndexer`):** Pure-Kotlin implementation using bit-packed 64-bit axial coordinates `(q, r)` with hexagonal rounding, boundary polygon projection, and distance metrics. Automatically engages if native JNI bindings are unavailable.
* **Corridor Line Generation:** `gridPathCells(startCell, endCell)` implements hexagonal Bresenham interpolation, guaranteeing continuous cleared corridors between consecutive GPS coordinates or timeline waypoints up to 500m apart.

---

### 3.5. Persistent Storage & Room SQLite Schema (Version 2)
The application utilizes Room SQLite database `fog_of_war.db` with non-destructive migration `MIGRATION_1_2`:

* **`unlocked_cells` Table:**
  * `cellId: Long` (Primary Key).
  * `unlockedAtTimestamp: Long` (Epoch millis).
  * `visitCount: Int` (Default `1`).
  * `clearanceScale: Float` (Default `1.0f`).
* **`citadel_zones` Table:**
  * `id: Long` (Primary Key, Autoincrement).
  * `label: String` (e.g., "Home Base", "Office HQ").
  * `centerLat: Double`, `centerLng: Double`.
  * `radiusMeters: Float` (Default `200.0f`).
  * `isCloakActive: Boolean` (Default `true`).
* **`fog_relics` Table:**
  * `cellId: Long` (Primary Key).
  * `title: String`, `category: String`.
  * `latitude: Double`, `longitude: Double`.
  * `discoveredAtTimestamp: Long?` (`null` = shrouded in fog).
* **Zero-Stutter Memory Cache:**
  * All unlocked cell IDs are loaded into a thread-safe `ConcurrentHashMap.newKeySet<Long>()` at startup.
  * Viewport queries at 60–120 FPS access only the in-memory cache; SQLite is never queried on the render thread.
* **Undo Engine:** Non-destructive LIFO stack (`ArrayDeque<Set<Long>>`) tracking brush strokes and rolling back SQLite persistence asynchronously.

---

### 3.6. Background GPS Recon Engine (`FogTrackerService`)
* **Foreground Service:** Runs with `foregroundServiceType="location"`, persistent notification, and battery-efficient location streaming via `FusedLocationProviderClient`.
* **Anti-Drift Filtering Engine (`GpsTrackerEngine`):**
  1. *Indoor Accuracy Filter:* Initial lock accepts $\le 45\text{m}$; ongoing tracking enforces $\le 25\text{m}$.
  2. *Displacement Gate:* Requires $\ge 15\text{m}$ movement from the last accepted fix to eliminate stationary drift.
  3. *Speed Governor:* Rejects fixes with speed $> 25\text{ m/s}$ ($90\text{ km/h}$) to prevent motorized highway cheating.
  4. *Corridor Interpolation:* Interpolates waypoints every 20m for consecutive fixes separated by $\le 500\text{m}$.
* **Speed-Adaptive Clearance Radii:**
  * **Walking ($< 3.5\text{ m/s}$ / $12.6\text{ km/h}$):** `clearanceScale = 1.25x` (~65m deep recon radius).
  * **Cycling / Commute ($3.5\dots 14.0\text{ m/s}$ / $12\dots 50\text{ km/h}$):** `clearanceScale = 1.0x` (~45m road corridor).
  * **Fast Transit ($> 14.0\text{ m/s}$ / $> 50\text{ km/h}$):** `clearanceScale = 0.65x` (tight lane cut).

---

### 3.7. On-Device Google Timeline Streaming Ingestion (`TimelineImporter`)
* **Supported Archive:** Android on-device JSON export (*Settings $\rightarrow$ Location $\rightarrow$ Location services $\rightarrow$ Timeline $\rightarrow$ Export timeline data*).
* **Streaming Parser:** Built with `com.google.gson.stream.JsonReader` over an `InputStreamReader`. Processes archives exceeding 100MB+ line-by-line with zero memory buffering.
* **Extracted Records:**
  1. `semanticSegments[].timelinePath[].point` (GPS path trajectories).
  2. `semanticSegments[].visit.topCandidate.placeLocation.latLng` (Visited POI coordinates).
* **Batch Flushing:** Ingests cells in chunks of 5,000 items, updating the in-memory cache and Room database concurrently while reporting live progress.

---

### 3.8. On-Device Timeline Auto-Pilot (`TimelineExportAccessibilityService`)
* **Functionality:** Built-in Android `AccessibilityService` that automates system settings navigation to export and ingest on-device Google Maps `Timeline.json` archives in a single tap.
* **Automated Flow:**
  1. Taps `"Location services"` in system Location settings (`com.android.settings`).
  2. Taps `"Timeline"` under Google Location Services (`com.google.android.gms`).
  3. Taps `"Export timeline data"` and confirms the `"Export"` dialog.
  4. Taps `"Save"` in the system file picker (`com.google.android.documentsui`).
  5. Brings Fog of War back to the front and triggers automatic file detection and ingestion.
* **Safety Guards:** 800ms action cooldown, 60-second execution timeout, and verified permission checking via `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES`.

---

### 3.9. Procedural Expeditions & Uncharted Alley Sweeper (`ExpeditionEngine`)
* **Procedural Pocket Detection:**
  * Analyzes radial rings from 150m to 1,800m around the user's current GPS position or sector center.
  * Identifies locked "Fog Islands" bordered by unlocked corridors.
  * Calculates physical distance (meters) and 8-point compass bearing (N, NE, E, SE, S, SW, W, NW).
* **Quests & Beacons:**
  * Generates procedural quests categorized as `ALLEYWAY`, `UNCHARTED_POCKET`, `CORRIDOR_GAP`, or `SECRET_CORNER` with distance-scaled XP.
  * Features a "Pin Beacon" action that records undiscovered landmarks into `fog_relics` and renders glowing radar beacons on the map.

---

### 3.10. Tactical Intelligence & Historical Time-Lapse Player
* **RPG Exploration Ranks (`RankCalculator`):**
  * **Level 1 — Novice Wayfarer:** $0.0\text{ km}^2$
  * **Level 2 — Neighborhood Scout:** $0.5\text{ km}^2$ (~35 hexes)
  * **Level 3 — Urban Vanguard:** $2.5\text{ km}^2$ (~170 hexes)
  * **Level 4 — District Pathfinder:** $10.0\text{ km}^2$ (~670 hexes)
  * **Level 5 — Metropolitan Pioneer:** $35.0\text{ km}^2$ (~2,300 hexes)
  * **Level 6 — Grand Cartographer:** $100.0+\text{ km}^2$ (~6,700+ hexes)
* **5km Sector Analytics (`SectorMetricsCalculator`):**
  * Measures exploration percentage within a 5km radius circle centered at Home Base ($N_{\text{total}} = 5,236$ hexes).
  * Computes total uncovered area ($km^2$) and total cleared hex count.
* **Chronological Time-Lapse Player:**
  * Queries all historical footprints ordered by `unlockedAtTimestamp`.
  * Interactive scrubber slider and animated play/pause controls allowing users to watch their exploration unfold chronologically.

---

### 3.11. Reactive Configuration & Settings (`ReconSettingsDataStore`)
Persistent user settings backed by Jetpack DataStore (`recon_settings`):
* **Map Visual Style:**
  * `STANDARD_3D_NIGHT`: 3D buildings, night lighting, decluttered POIs.
  * `OLED_DARK_MATTER`: Ultra-minimalist dark vector map.
  * `SATELLITE_RECON_HYBRID`: High-resolution satellite photography under cleared fog.
* **Camera Pitch:** 0.0° (2D Top-Down) vs 40.0° (3D Tactical Perspective).
* **GPS Telemetry Profiles:**
  * `HIGH_FIDELITY_WALK`: 2s update interval, 5m displacement threshold, 30m accuracy cap.
  * `BALANCED_RIDE`: 5s update interval, 15m displacement threshold, 25m accuracy cap.
  * `ECO_PASSIVE`: 15s update interval, 35m displacement threshold, 40m accuracy cap.
* **Shader Optics Sliders:**
  * `fogOpacity`: 0.50 to 1.00 (Ghost Mode vs OLED Abyss).
  * `featherSharpness`: 0.30 to 0.90 (Radial inner stop gradient).
  * `showHexGrid`: Boolean toggle for H3 Res 10 boundary lines.
* **Privacy Citadel Management:** Lists active citadels with toggle switches and deletion controls.
* **Data Vault:** "Reset All Exploration Data" danger zone tool with double-confirmation dialog to purge SQLite footprints, citadels, and relics.

---

## 4. UI/UX Color Tokens & Components

```
OledPitchBlack       #000000   (True OLED background & 100% Abyss fog)
AbyssShroud90        #E6050508 (90% Opacity ghost fog)
GlassSlateSurface    #141419   (Glassmorphic bottom HUD & bottom nav bar)
GlassSlateCard       #0B0F17   (Card backings & modals)
PrimaryNeonEmerald   #10B981   (Active recon, progress bar, radar dot)
SecondaryRecon       #34D399   (Secondary accents)
MatrixCyan           #00F5D4   (Active tab indicator, hex borders, pulse rings)
WarningDriftAmber    #F59E0B   (Weak signal warning, beacon pins)
ErrorSignalRed       #FF5252   (Critical GPS drop & Danger Zone purge)
```

---

## 5. Security, Privacy & Offline-First Guarantees

* **Strictly Local Footprints:** All GPS coordinates, imported timeline segments, citadels, and settings are stored locally on the device in SQLite. No cloud server connection or analytics SDK is bundled.
* **Anti-Doxxing Citadel Cloaks:** Street-level precision inside sensitive user zones (home, office) is obfuscated on screen, protecting user privacy during screenshots and screen recordings.
* **Scoped Storage Compliant:** Detects Timeline files via `MediaStore.Downloads` and reads selected files through Android's Storage Access Framework (`OpenDocument`), ensuring full compatibility with Android 14–17 scoped storage restrictions.
* **Foreground Service Transparency:** Continuous GPS recon tracking operates via an explicit Android foreground service with a persistent notification and immediate pause/resume toggles.
