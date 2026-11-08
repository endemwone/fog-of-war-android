# "Fog of War" Real-World Explorer — Product & Technical Specifications

> **Target Platform:** Android 17 (API 35+ / API 37)  
> **Target Device:** Google Pixel 10a (`arm64-v8a`, OLED Display)  
> **Language & UI Framework:** Kotlin 2.1+, Jetpack Compose, Material 3 (OLED Pitch-Black Abyss Palette)  
> **Source Repository:** `https://github.com/endemwone/fog-of-war-android`

---

## 1. Executive Summary & Design Philosophy

**"Fog of War"** transforms physical real-world exploration into an uncovered tactical RPG map. 
The entire planet starts concealed under a 90%–100% pitch-black atmospheric shroud. As users walk, run, or cycle, their path carves organic, feathered clearings through the fog, revealing the roads, landmarks, and terrain underneath in real time.

### Core Pillars
1. **OLED Abyss Aesthetics:** High-contrast pitch black (`#050508`), neon emerald (`#00E676`), matrix cyan (`#00F2FE`), and glassmorphic HUD overlays optimized for Pixel 10a OLED battery saving.
2. **Deterministic Offline-First Architecture:** Zero remote servers, zero user tracking leaks, zero required accounts. All footprint data is stored locally in SQLite via Room.
3. **Rock-Solid 60 FPS Viewport Rendering:** High-performance canvas mask with zero custom C++/Vulkan OpenGL shaders. Fog rendering punches soft-edged holes over MapLibre vector tiles using native `BlendMode.Clear` on an offscreen buffer.
4. **Resilient Spatial Grid Engine:** Resolution 10 Uber H3 spatial index (~65m hexagonal cell edge) with a deterministic pure-Kotlin axial spatial grid fallback that runs 100% crash-free even without native JNI binaries.
5. **Anti-Drift Background Telemetry:** Intelligent GPS filtering that ignores indoor multipath noise, stationary jitter, and transit speed cheese, with continuous corridor line interpolation.
6. **Modern On-Device Timeline Ingestion:** Memory-efficient, streaming `JsonReader` parser capable of processing 100MB+ Android on-device Google Maps `Timeline.json` archives in seconds without `OutOfMemoryError`.

---

## 2. Milestone Architecture & Roadmap

| Milestone | Status | Key Deliverables |
|---|---|---|
| **Milestone 1: The Interactive Map & Fog Mask Loop** | **DONE** | MapLibre Dark Vector style (`openfreemap.org`), Compose Canvas overlay with `BlendMode.Clear`, radial gradient feathering, axial spatial grid coordinate converter, interactive scout brush, and glassmorphic bottom HUD. |
| **Milestone 2: Persistent GPS & Anti-Drift Service** | **DONE** | Room SQLite database (`unlocked_cells`), zero-stutter in-memory `ConcurrentHashMap` cache, foreground `FogTrackerService`, anti-drift filtering (accuracy, speed, displacement gates), non-destructive multi-stroke undo, real-time user radar beacon, and adaptive app icon. |
| **Milestone 3: Google Timeline Importer & Zone Analytics** | **DONE** | Modern Android `Timeline.json` streaming parser (`semanticSegments` path & visit ingestion), batch Room insertion (5,000 items/chunk), persistent Home Base coordinates (5km radius sector), real-time `% Explored` zone calculator, and total area ($km^2$) cleared metrics. |
| **Milestone 4: 4-Tab Navigation Scaffold & Preferences** | **DONE** | 4-Tab navigation suite (`Scout`, `Expeditions`, `Intelligence`, `Settings`) with zero-destroy MapLibre viewport retention and reactive Jetpack `DataStore` telemetry/shader preferences. |
| **Milestone 5: Privacy Citadels & Adaptive Speed Burn** | **DONE** | Room v2 SQLite migration (`citadel_zones`, `fog_relics`), anti-doxxing Privacy Citadel seals on canvas, and speed-adaptive clearance radii (Walking: 1.25x, Cycling: 1.0x, Transit: 0.65x). |
| **Milestone 6: Expeditions & Uncharted Alley Sweeper** | **DONE** | Procedural fog island / uncharted pocket generator (`ExpeditionEngine`), proximity radar, and discoverable beacon pins. |
| **Milestone 7: Intelligence & Time-Lapse Chronicle** | **DONE** | Level 1–6 RPG progression tiers (`RankCalculator`), 5km sector ledger, and historical time-lapse playback scrubber. |
| **Milestone 8: System Settings & Auto-Pilot Hub** | **DONE** | Android `AccessibilityService` automation (`TimelineExportAccessibilityService`) automating `Settings -> Location -> Location services -> Timeline -> Export -> Save`, telemetry profile gates, shader sliders, and database purge tools. |

---

## 3. Detailed Feature Specifications

### 3.1. Spatial Indexing & Hexagonal Grid (`SpatialIndexer`)
- **Resolution:** H3 Resolution 10 (~65m edge length, ~15,000 $m^2$ hex area).
- **Dual-Engine Architecture:**
  - **Native Engine:** `UberH3SpatialIndexer` backed by `com.uber:h3:4.1.1`.
  - **Fallback Engine:** `PureKotlinAxialSpatialIndexer`. Uses bit-packed 64-bit axial coordinates `(q, r)` with hexagonal rounding and distance metrics. Automatically engages if `libh3-java.so` native loader is unavailable on Android `arm64-v8a`.
- **Interpolation:** `gridPathCells(startCell, endCell)` implements hexagonal Bresenham line generation, ensuring that fast movements or periodic GPS pings produce continuous corridors rather than disjointed dots.

### 3.2. Fog of War Visual Rendering Pipeline
- **Canvas Layering:** Full-screen Jetpack Compose `Canvas` layered directly above MapLibre's `MapView`.
- **Offscreen Compositing:** `Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }` creates an isolated raster target.
- **Atmospheric Shroud:**
  - **Ghost Mode (90% Opacity `#E6050508`):** Faint street outlines and landmarks remain subtly visible beneath the fog to aid navigation.
  - **OLED Abyss Mode (100% Opacity `#FF050508`):** True unlit black for maximum contrast and battery conservation.
- **Eraser Blending:** For each unlocked cell within the active camera bounds, converts `LatLng` to screen pixel coordinates via MapLibre's active `Projection` and draws a circle with `BlendMode.Clear` using a two-stop radial gradient (solid center + feathered boundary).
- **Optional Hex Grid:** Neon cyan hex boundaries (`#00F2FE` at 25% alpha) rendered on demand.

### 3.3. Persistent Storage & Memory Architecture
- **Room SQLite Entity (`unlocked_cells`):**
  - `cellId: Long` (Primary Key).
  - `unlockedAtTimestamp: Long` (Unix epoch milliseconds).
- **Zero-Stutter Memory Cache:**
  - All unlocked cell IDs are loaded into a thread-safe `ConcurrentHashMap.newKeySet<Long>()` on startup.
  - Panning and zooming at 60 FPS queries only the in-memory cache against visible viewport bounds; SQLite is never touched on the render thread.
- **Undo Engine:**
  - Non-destructive LIFO stack (`ArrayDeque<Set<Long>>`) tracking brush strokes.
  - Reverts both the in-memory cache and Room SQLite persistence asynchronously.

### 3.4. GPS Recon Engine (`GpsTrackerEngine` & `FogTrackerService`)
- **Foreground Service:** Runs with `foregroundServiceType="location"`, persistent notification, and battery-efficient updates.
- **Anti-Drift Gates:**
  1. *Indoor Accuracy Filter:* Initial fix relaxed to $\le 45\text{m}$ for instant indoor lock; continuous tracking enforces $\le 25\text{m}$.
  2. *Displacement Gate:* Requires $\ge 15\text{m}$ movement from last accepted point to eliminate stationary wandering.
  3. *Speed Governor:* Rejects speeds $> 25\text{ m/s}$ ($90\text{ km/h}$) to prevent motorized highway/transit cheating.
  4. *Corridor Interpolator:* Automatically interpolates waypoints every 20m for displacements $\le 500\text{m}$.

### 3.5. On-Device Google Timeline Importer (`TimelineImporter`)
- **Supported Format:** Modern on-device JSON export (*Settings -> Location -> Location Services -> Timeline -> Export Timeline*).
- **Streaming Parser:** Built with `android.util.JsonReader` over an `InputStreamReader`. Zero full-file in-memory buffering.
- **Data Extractions:**
  1. `semanticSegments[].timelinePath[].point` (e.g. `"10.6762145°, 75.9703211°"`).
  2. `semanticSegments[].visit.topCandidate.placeLocation.latLng` (e.g. `"10.6762145°, 75.9703211°"`).
- **Corridor Generation:** Interpolates successive points within each timeline segment if separated by $\le 500\text{m}$.
- **Batch Processing:** Flushes parsed cells to Room and memory cache in batches of 5,000 items, reporting live progress percentages.

### 3.6. Home Base & Local Sector Analytics
- **Home Base Coordinate:** Saved in `SharedPreferences` (defaults to current GPS location).
- **Local Sector Definition:** Bounding circle of radius $R = 5.0\text{ km}$ centered at Home Base.
- **Total Possible Hexes in 5km:**
  $$\text{Area} = \pi \times 5^2 \approx 78.54\text{ km}^2$$
  $$\text{Hex Area at Res 10} \approx 0.015\text{ km}^2 \implies N_{\text{total}} \approx 5,236 \text{ hexes}$$
- **Metrics Calculated:**
  - **Local Sector Explored:** $(\text{Unlocked Hexes in 5km} / N_{\text{total}}) \times 100\%$
  - **Total Hexes Uncovered:** Total database count.
  - **Total Area Cleared ($km^2$):** $\text{Count} \times 0.015\text{ km}^2$.
  - **Exploration Level & Rank:** Progress tier based on uncovered area.

---

## 4. UI/UX Color Tokens & Components

```
OledPitchBlack       #050508   (Base surface & 100% OLED fog)
AbyssShroud90        #E6050508 (90% Opacity ghost fog)
GlassSlateSurface    #141419   (Glassmorphic bottom HUD card)
GlassSlateCard       #1A1C23   (Button and pill backings)
PrimaryNeonEmerald   #00E676   (Active recon, progress bar, radar dot)
SecondaryRecon       #00B0FF   (Brush active state)
MatrixCyan           #00F2FE   (Hex borders, radar pulse ring)
WarningDriftAmber    #FFB300   (Undo button, weak signal indicator)
ErrorSignalRed       #FF5252   (Critical GPS drop)
```

---

## 5. Security & Privacy Guarantees
- **Zero Network Transmission:** Footprint coordinates and timeline exports never leave the local device.
- **Sandboxed File Ingestion:** Timeline files are ingested exclusively via Android's Storage Access Framework (`OpenDocument` SAF picker). Temporary content URIs are closed immediately after streaming.
- **Foreground Visibility:** Background tracking requires an explicit foreground service notification with instant pause/stop controls.
