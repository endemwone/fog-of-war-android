import React, { useState, useEffect, useRef, useMemo, useCallback } from 'react';
import {
  Compass,
  Navigation,
  ShieldAlert,
  Database,
  Code2,
  Layers,
  Play,
  Pause,
  Upload,
  RotateCcw,
  Zap,
  CheckCircle2,
  XCircle,
  Eye,
  EyeOff,
  Sliders,
  Copy,
  Check,
  Terminal,
  Cpu,
  ChevronUp,
  ChevronDown,
  MapPin,
  Radio,
  Sparkles,
  FileJson,
  Activity,
  Maximize2
} from 'lucide-react';

// --- CONSTANTS & THEME TOKENS ---
const THEMES = {
  cyan: {
    id: 'cyan',
    name: 'OLED Cyan Matrix',
    primary: '#00F5D4',
    secondary: '#10B981',
    glow: 'rgba(0, 245, 212, 0.45)',
    border: 'rgba(0, 245, 212, 0.28)',
    kotlinPrimary: '0xFF00F5D4',
    kotlinSecondary: '0xFF10B981',
  },
  emerald: {
    id: 'emerald',
    name: 'Recon Emerald',
    primary: '#10B981',
    secondary: '#34D399',
    glow: 'rgba(16, 185, 129, 0.45)',
    border: 'rgba(16, 185, 129, 0.28)',
    kotlinPrimary: '0xFF10B981',
    kotlinSecondary: '0xFF34D399',
  },
  amber: {
    id: 'amber',
    name: 'Amber Thermal',
    primary: '#F59E0B',
    secondary: '#FBBF24',
    glow: 'rgba(245, 158, 11, 0.45)',
    border: 'rgba(245, 158, 11, 0.28)',
    kotlinPrimary: '0xFFF59E0B',
    kotlinSecondary: '0xFFFBBF24',
  }
};

// Axial Hex Grid Helpers (Simulating Uber H3 Resolution 10 on a 360x740 viewport)
const HEX_RADIUS = 14; // Pixels on screen representing ~65m H3 Res 10 edge
const SQRT_3 = Math.sqrt(3);

function pixelToAxial(x, y) {
  const q = ((SQRT_3 / 3) * x - (1 / 3) * y) / HEX_RADIUS;
  const r = ((2 / 3) * y) / HEX_RADIUS;
  return axialRound(q, r);
}

function axialToPixel(q, r) {
  const x = HEX_RADIUS * (SQRT_3 * q + (SQRT_3 / 2) * r);
  const y = HEX_RADIUS * ((3 / 2) * r);
  return { x, y };
}

function axialRound(q, r) {
  let x = q;
  let z = r;
  let y = -x - z;
  let rx = Math.round(x);
  let ry = Math.round(y);
  let rz = Math.round(z);

  const xDiff = Math.abs(rx - x);
  const yDiff = Math.abs(ry - y);
  const zDiff = Math.abs(rz - z);

  if (xDiff > yDiff && xDiff > zDiff) {
    rx = -ry - rz;
  } else if (yDiff > zDiff) {
    ry = -rx - rz;
  } else {
    rz = -rx - ry;
  }
  return { q: rx, r: rz };
}

function axialDistance(a, b) {
  return (Math.abs(a.q - b.q) + Math.abs(a.q + a.r - b.q - b.r) + Math.abs(a.r - b.r)) / 2;
}

function axialLerp(a, b, t) {
  return {
    q: a.q + (b.q - a.q) * t,
    r: a.r + (b.r - a.r) * t,
  };
}

// Simulates h3.gridPathCells(startHex, endHex)
function getGridPathCells(start, end) {
  const N = axialDistance(start, end);
  const results = [];
  for (let i = 0; i <= N; i++) {
    const t = N === 0 ? 0.0 : i / N;
    const lerped = axialLerp(start, end, t);
    const rounded = axialRound(lerped.q, lerped.r);
    results.push(rounded);
  }
  return results;
}

// Deterministic realistic 64-bit H3 Res 10 Hex String from (q, r)
function toH3IndexString(q, r) {
  const uQ = (q + 512) & 0xfff;
  const uR = (r + 512) & 0xfff;
  const combined = ((uQ << 12) | uR).toString(16).padStart(6, '0');
  return `8a618b${combined}fff`;
}

// Convert axial (q, r) to simulated Bengaluru Lat/Lng coordinates
function axialToLatLng(q, r) {
  const baseLat = 12.9716;
  const baseLng = 77.5946;
  const lat = baseLat - r * 0.00058;
  const lng = baseLng + (q + r * 0.5) * 0.00058;
  return { lat: lat.toFixed(5), lng: lng.toFixed(5) };
}

// Pre-defined Recon Ride Waypoints (Simulated Motorcycle / Walk Loop across city corridors)
const RECON_WAYPOINTS = [
  { x: 180, y: 380 },
  { x: 180, y: 310 },
  { x: 235, y: 260 },
  { x: 290, y: 215 },
  { x: 290, y: 140 },
  { x: 210, y: 115 },
  { x: 130, y: 145 },
  { x: 85, y: 220 },
  { x: 95, y: 315 },
  { x: 140, y: 410 },
  { x: 215, y: 465 },
  { x: 275, y: 420 },
  { x: 230, y: 365 },
  { x: 180, y: 380 },
];

// Historical Timeline.json Commute Corridors
const TIMELINE_CORRIDORS = [
  // Corridor 1: North-South Arterial
  [{ x: 60, y: 80 }, { x: 110, y: 180 }, { x: 165, y: 290 }, { x: 180, y: 380 }, { x: 195, y: 510 }, { x: 210, y: 610 }],
  // Corridor 2: East-West Tech Corridor
  [{ x: 35, y: 395 }, { x: 120, y: 385 }, { x: 180, y: 380 }, { x: 265, y: 345 }, { x: 335, y: 300 }],
  // Corridor 3: Park Loop & Coffee Run
  [{ x: 180, y: 380 }, { x: 145, y: 310 }, { x: 85, y: 280 }, { x: 65, y: 210 }, { x: 125, y: 175 }]
];

export default function App() {
  // --- STATE ---
  const [activeThemeKey, setActiveThemeKey] = useState('cyan');
  const theme = THEMES[activeThemeKey];

  // Set of unlocked hex keys "q,r"
  const [unlockedHexes, setUnlockedHexes] = useState(() => {
    const initial = new Set();
    // Unlock Home Base cluster around center (180, 380)
    const center = pixelToAxial(180, 380);
    for (let dq = -2; dq <= 2; dq++) {
      for (let dr = Math.max(-2, -dq - 2); dr <= Math.min(2, -dq + 2); dr++) {
        initial.add(`${center.q + dq},${center.r + dr}`);
      }
    }
    return initial;
  });

  const [fogOpacity, setFogOpacity] = useState(0.90); // 0.88 Ghost to 1.00 OLED Abyss
  const [interpolationEnabled, setInterpolationEnabled] = useState(true);
  const [showHexBorders, setShowHexBorders] = useState(true);
  const [isReconActive, setIsReconActive] = useState(true);
  const [isSimulatingRide, setIsSimulatingRide] = useState(false);
  const [drawerExpanded, setDrawerExpanded] = useState(false);

  // Import Timeline simulation state
  const [isImportingTimeline, setIsImportingTimeline] = useState(false);
  const [importProgress, setImportProgress] = useState(0);

  // Telemetry & Logs
  const [currentPos, setCurrentPos] = useState({ x: 180, y: 380 });
  const [lastHex, setLastHex] = useState(() => pixelToAxial(180, 380));
  const [lastInterpolatedPath, setLastInterpolatedPath] = useState([]);
  const [gpsAccuracy, setGpsAccuracy] = useState(4.2);
  const [gpsSpeedKmh, setGpsSpeedKmh] = useState(28.5);
  const [telemetryLogs, setTelemetryLogs] = useState([
    {
      id: 1,
      time: '13:24:01',
      status: 'ACCEPTED',
      h3: '8a618b208214fff',
      acc: '3.8m',
      interp: 1,
      msg: 'Home Base Sector Initialized (Res 10)'
    }
  ]);

  // Right Panel Tabs: 'telemetry' | 'code'
  const [rightTab, setRightTab] = useState('telemetry');
  const [selectedCodeFile, setSelectedCodeFile] = useState('FogOverlayCanvas.kt');
  const [copiedFile, setCopiedFile] = useState(null);
  const [highlightedSection, setHighlightedSection] = useState(null);

  // Canvas & Interaction Refs
  const mapCanvasRef = useRef(null);
  const isDraggingRef = useRef(false);
  const lastDragAxialRef = useRef(pixelToAxial(180, 380));
  const rideIndexRef = useRef(0);
  const rideProgressRef = useRef(0);

  // Total cells in 5km Local Sector (Simulated denominator for realistic % climb)
  const TOTAL_SECTOR_HEXES = 420;

  const exploredPercentage = useMemo(() => {
    const pct = (unlockedHexes.size / TOTAL_SECTOR_HEXES) * 100;
    return Math.min(100, pct).toFixed(1);
  }, [unlockedHexes.size]);

  const totalAreaKm2 = useMemo(() => {
    // 1 H3 Res 10 cell is ~0.015 km2
    return (unlockedHexes.size * 0.015).toFixed(2);
  }, [unlockedHexes.size]);

  // Helper to append a telemetry log entry
  const addLog = useCallback((status, h3, acc, interp, msg) => {
    const now = new Date();
    const timeStr = now.toTimeString().split(' ')[0];
    setTelemetryLogs((prev) => [
      {
        id: Date.now() + Math.random(),
        time: timeStr,
        status,
        h3,
        acc,
        interp,
        msg,
      },
      ...prev.slice(0, 14),
    ]);
  }, []);

  // Unlock cells with optional gridPathCells interpolation
  const unlockAtPixel = useCallback(
    (x, y, forceJump = false) => {
      if (!isReconActive) return;

      const targetAxial = pixelToAxial(x, y);
      const prevAxial = lastDragAxialRef.current;
      const dist = axialDistance(prevAxial, targetAxial);

      let cellsToUnlock = [targetAxial];
      if (interpolationEnabled && prevAxial && (dist > 1 || forceJump) && dist <= 25) {
        cellsToUnlock = getGridPathCells(prevAxial, targetAxial);
        setLastInterpolatedPath(cellsToUnlock);
      } else {
        setLastInterpolatedPath([targetAxial]);
      }

      setUnlockedHexes((prev) => {
        const next = new Set(prev);
        cellsToUnlock.forEach((c) => {
          next.add(`${c.q},${c.r}`);
          // Also unlock immediate 1-ring neighbor for 50m radius feel if walking/riding
          next.add(`${c.q + 1},${c.r}`);
          next.add(`${c.q},${c.r + 1}`);
        });
        return next;
      });

      lastDragAxialRef.current = targetAxial;
      setLastHex(targetAxial);
      setCurrentPos({ x, y });

      if (dist >= 1 || forceJump) {
        const h3Str = toH3IndexString(targetAxial.q, targetAxial.r);
        const simAcc = (3.2 + Math.random() * 4.5).toFixed(1);
        setGpsAccuracy(Number(simAcc));
        addLog(
          'ACCEPTED',
          h3Str,
          `±${simAcc}m`,
          cellsToUnlock.length,
          cellsToUnlock.length > 1
            ? `gridPathCells interpolated ${cellsToUnlock.length} hexes`
            : 'Direct GPS cell unlock'
        );
      }
    },
    [isReconActive, interpolationEnabled, addLog]
  );

  // --- SIMULATED RECON RIDE LOOP ---
  useEffect(() => {
    if (!isSimulatingRide || !isReconActive) return;

    const interval = setInterval(() => {
      const idx = rideIndexRef.current;
      const nextIdx = (idx + 1) % RECON_WAYPOINTS.length;
      const startPt = RECON_WAYPOINTS[idx];
      const endPt = RECON_WAYPOINTS[nextIdx];

      rideProgressRef.current += 0.25; // Jump 25% of segment per tick so interpolation is visible
      if (rideProgressRef.current >= 1) {
        rideProgressRef.current = 0;
        rideIndexRef.current = nextIdx;
      }

      const t = rideProgressRef.current;
      const curX = startPt.x + (endPt.x - startPt.x) * t;
      const curY = startPt.y + (endPt.y - startPt.y) * t;

      // Occasional simulated GPS drift spike (10% chance) to demonstrate filter
      if (Math.random() < 0.12) {
        const driftAcc = (34 + Math.random() * 35).toFixed(1);
        setGpsAccuracy(Number(driftAcc));
        const driftHex = pixelToAxial(curX + 45, curY - 45);
        addLog(
          'REJECTED',
          toH3IndexString(driftHex.q, driftHex.r),
          `±${driftAcc}m`,
          0,
          'Filtered: Accuracy > 25.0m (Anti-Drift Guard)'
        );
      } else {
        setGpsSpeedKmh(Number((24 + Math.random() * 18).toFixed(1)));
        unlockAtPixel(curX, curY);
      }
    }, 550);

    return () => clearInterval(interval);
  }, [isSimulatingRide, isReconActive, unlockAtPixel, addLog]);

  // --- SIMULATED TIMELINE.JSON STREAMING IMPORT ---
  const triggerTimelineImport = () => {
    if (isImportingTimeline) return;
    setIsImportingTimeline(true);
    setImportProgress(0);

    // Flatten all timeline segments into interpolated axial cells
    const allTimelineAxial = [];
    TIMELINE_CORRIDORS.forEach((corridor) => {
      for (let i = 0; i < corridor.length - 1; i++) {
        const a = pixelToAxial(corridor[i].x, corridor[i].y);
        const b = pixelToAxial(corridor[i + 1].x, corridor[i + 1].y);
        const path = getGridPathCells(a, b);
        allTimelineAxial.push(...path);
      }
    });

    let step = 0;
    const totalSteps = 10;
    const chunkSize = Math.ceil(allTimelineAxial.length / totalSteps);

    const timer = setInterval(() => {
      step++;
      const slice = allTimelineAxial.slice(0, step * chunkSize);
      setUnlockedHexes((prev) => {
        const next = new Set(prev);
        slice.forEach((c) => {
          next.add(`${c.q},${c.r}`);
          next.add(`${c.q - 1},${c.r}`);
          next.add(`${c.q},${c.r - 1}`);
        });
        return next;
      });

      const pct = Math.min(100, step * 10);
      setImportProgress(pct);

      if (step >= totalSteps) {
        clearInterval(timer);
        setIsImportingTimeline(false);
        addLog(
          'TIMELINE_SYNC',
          'BATCH_COMMIT',
          'JSON_STREAM',
          allTimelineAxial.length * 3,
          `Imported semanticSegments[] (${allTimelineAxial.length * 3} cells)`
        );
      }
    }, 180);
  };

  // --- EDGE CASE TEST TRIGGERS ---
  const injectDriftPing = () => {
    const fakeAcc = (52.4 + Math.random() * 25).toFixed(1);
    setGpsAccuracy(Number(fakeAcc));
    const jitterAxial = pixelToAxial(currentPos.x + 60, currentPos.y - 50);
    addLog(
      'REJECTED',
      toH3IndexString(jitterAxial.q, jitterAxial.r),
      `±${fakeAcc}m`,
      0,
      'Dropped indoor Wi-Fi/Cell drift (>25m threshold)'
    );
  };

  const triggerHighSpeedJump = () => {
    const targetX = Math.max(45, Math.min(315, currentPos.x + (Math.random() > 0.5 ? 95 : -95)));
    const targetY = Math.max(80, Math.min(540, currentPos.y + (Math.random() > 0.5 ? 110 : -110)));
    unlockAtPixel(targetX, targetY, true);
  };

  const resetFogMap = () => {
    setIsSimulatingRide(false);
    const center = pixelToAxial(180, 380);
    const initial = new Set();
    for (let dq = -1; dq <= 1; dq++) {
      for (let dr = Math.max(-1, -dq - 1); dr <= Math.min(1, -dq + 1); dr++) {
        initial.add(`${center.q + dq},${center.r + dr}`);
      }
    }
    setUnlockedHexes(initial);
    setLastInterpolatedPath([]);
    setCurrentPos({ x: 180, y: 380 });
    lastDragAxialRef.current = center;
    addLog('RESET', toH3IndexString(center.q, center.r), '±3.5m', 1, 'Cleared Room DB & reset fog mask');
  };

  // --- CANVAS RENDERING ENGINE (BASE VECTOR MAP + FOG + H3 OVERLAY) ---
  useEffect(() => {
    const canvas = mapCanvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    const width = canvas.width;
    const height = canvas.height;

    ctx.clearRect(0, 0, width, height);

    // 1. DRAW STYLIZED VECTOR DARK CITY MAP (UNDERNEATH THE FOG)
    ctx.fillStyle = '#070B12';
    ctx.fillRect(0, 0, width, height);

    // Subtle river / canal waterway
    ctx.strokeStyle = '#0B253A';
    ctx.lineWidth = 22;
    ctx.lineCap = 'round';
    ctx.beginPath();
    ctx.moveTo(-10, 160);
    ctx.bezierCurveTo(110, 190, 210, 110, 380, 240);
    ctx.stroke();

    ctx.strokeStyle = '#123A5A';
    ctx.lineWidth = 2;
    ctx.stroke();

    // City Park Polygons (Cubbon / Lalbagh vibe)
    ctx.fillStyle = '#081C18';
    ctx.strokeStyle = '#0F382E';
    ctx.lineWidth = 1;
    ctx.beginPath();
    ctx.roundRect(45, 220, 85, 110, 12);
    ctx.fill();
    ctx.stroke();

    ctx.beginPath();
    ctx.roundRect(225, 420, 95, 85, 14);
    ctx.fill();
    ctx.stroke();

    // Fine Secondary Street Grid
    ctx.strokeStyle = '#131C2B';
    ctx.lineWidth = 1;
    for (let x = 20; x < width; x += 24) {
      ctx.beginPath();
      ctx.moveTo(x, 0);
      ctx.lineTo(x, height);
      ctx.stroke();
    }
    for (let y = 20; y < height; y += 24) {
      ctx.beginPath();
      ctx.moveTo(0, y);
      ctx.lineTo(width, y);
      ctx.stroke();
    }

    // Building Footprints inside blocks
    ctx.fillStyle = '#0E1623';
    for (let bx = 26; bx < width - 24; bx += 24) {
      for (let by = 26; by < height - 24; by += 24) {
        if ((bx + by) % 7 !== 0) {
          ctx.fillRect(bx, by, 14, 14);
        }
      }
    }

    // Major Arterial Roads & Ring Corridors
    ctx.strokeStyle = '#24344D';
    ctx.lineWidth = 4.5;
    const arterials = [
      [[60, 0], [180, 380], [220, 740]],
      [[0, 400], [180, 380], [360, 280]],
      [[0, 130], [290, 215], [360, 215]],
      [[180, 0], [180, 740]],
    ];
    arterials.forEach((road) => {
      ctx.beginPath();
      road.forEach(([rx, ry], i) => {
        if (i === 0) ctx.moveTo(rx, ry);
        else ctx.lineTo(rx, ry);
      });
      ctx.stroke();
    });

    // Glowing Street Highlights on Revealed Map
    ctx.strokeStyle = theme.primary;
    ctx.globalAlpha = 0.22;
    ctx.lineWidth = 1.5;
    arterials.forEach((road) => {
      ctx.beginPath();
      road.forEach(([rx, ry], i) => {
        if (i === 0) ctx.moveTo(rx, ry);
        else ctx.lineTo(rx, ry);
      });
      ctx.stroke();
    });
    ctx.globalAlpha = 1.0;

    // 2. OFF-SCREEN FOG OF WAR COMPOSITING LAYER (Simulating Compose CompositingStrategy.Offscreen + BlendMode.Clear)
    const fogCanvas = document.createElement('canvas');
    fogCanvas.width = width;
    fogCanvas.height = height;
    const fogCtx = fogCanvas.getContext('2d');

    // Fill with OLED Abyss shroud (#000000 to #050508 with configurable opacity)
    fogCtx.fillStyle = `rgba(3, 5, 9, ${fogOpacity})`;
    fogCtx.fillRect(0, 0, width, height);

    // Subtle procedural hex wireframe texture inside the unvisited fog
    fogCtx.strokeStyle = 'rgba(255, 255, 255, 0.025)';
    fogCtx.lineWidth = 0.5;
    for (let r = -2; r < 42; r++) {
      for (let q = -15; q < 25; q++) {
        const center = axialToPixel(q, r);
        if (center.x < -20 || center.x > width + 20 || center.y < -20 || center.y > height + 20) continue;
        fogCtx.beginPath();
        for (let i = 0; i < 6; i++) {
          const angle = (Math.PI / 180) * (60 * i - 30);
          const vx = center.x + HEX_RADIUS * Math.cos(angle);
          const vy = center.y + HEX_RADIUS * Math.sin(angle);
          if (i === 0) fogCtx.moveTo(vx, vy);
          else fogCtx.lineTo(vx, vy);
        }
        fogCtx.closePath();
        fogCtx.stroke();
      }
    }

    // Punch out unlocked H3 cells using destination-out (BlendMode.Clear equivalent)
    fogCtx.globalCompositeOperation = 'destination-out';

    unlockedHexes.forEach((key) => {
      const [qStr, rStr] = key.split(',');
      const q = Number(qStr);
      const r = Number(rStr);
      const { x, y } = axialToPixel(q, r);

      // Soft radial gradient brush so adjacent hexes blend into smooth corridors
      const grad = fogCtx.createRadialGradient(x, y, HEX_RADIUS * 0.45, x, y, HEX_RADIUS * 1.65);
      grad.addColorStop(0, 'rgba(0, 0, 0, 1)');
      grad.addColorStop(0.65, 'rgba(0, 0, 0, 0.92)');
      grad.addColorStop(1, 'rgba(0, 0, 0, 0)');

      fogCtx.fillStyle = grad;
      fogCtx.beginPath();
      fogCtx.arc(x, y, HEX_RADIUS * 1.65, 0, Math.PI * 2);
      fogCtx.fill();
    });

    // Stamp the cut-out fog layer onto the main map canvas
    ctx.drawImage(fogCanvas, 0, 0);

    // 3. DRAW GLOWING H3 HEXAGON CELLS & INTERPOLATED CORRIDORS
    if (showHexBorders) {
      unlockedHexes.forEach((key) => {
        const [qStr, rStr] = key.split(',');
        const q = Number(qStr);
        const r = Number(rStr);
        const { x, y } = axialToPixel(q, r);

        ctx.beginPath();
        for (let i = 0; i < 6; i++) {
          const angle = (Math.PI / 180) * (60 * i - 30);
          const vx = x + (HEX_RADIUS - 1) * Math.cos(angle);
          const vy = y + (HEX_RADIUS - 1) * Math.sin(angle);
          if (i === 0) ctx.moveTo(vx, vy);
          else ctx.lineTo(vx, vy);
        }
        ctx.closePath();
        ctx.strokeStyle = theme.border;
        ctx.lineWidth = 1;
        ctx.stroke();
      });
    }

    // Highlight the most recent gridPathCells interpolation chain
    if (lastInterpolatedPath.length > 1) {
      ctx.beginPath();
      lastInterpolatedPath.forEach((cell, idx) => {
        const { x, y } = axialToPixel(cell.q, cell.r);
        if (idx === 0) ctx.moveTo(x, y);
        else ctx.lineTo(x, y);
      });
      ctx.strokeStyle = theme.primary;
      ctx.lineWidth = 2.5;
      ctx.setLineDash([4, 3]);
      ctx.stroke();
      ctx.setLineDash([]);
    }

    // 4. DRAW CURRENT GPS MARKER & 50M RECON RADIUS RING
    const { x: curX, y: curY } = currentPos;

    // Outer 50m Recon Radar Ring
    ctx.beginPath();
    ctx.arc(curX, curY, HEX_RADIUS * 1.9, 0, Math.PI * 2);
    ctx.strokeStyle = isReconActive ? theme.primary : '#64748B';
    ctx.lineWidth = 1.5;
    ctx.stroke();

    ctx.fillStyle = isReconActive ? theme.glow : 'rgba(100, 116, 139, 0.2)';
    ctx.beginPath();
    ctx.arc(curX, curY, HEX_RADIUS * 0.55, 0, Math.PI * 2);
    ctx.fill();

    // Solid Center GPS Dot
    ctx.fillStyle = '#FFFFFF';
    ctx.beginPath();
    ctx.arc(curX, curY, 4.5, 0, Math.PI * 2);
    ctx.fill();
  }, [unlockedHexes, fogOpacity, theme, showHexBorders, currentPos, isReconActive, lastInterpolatedPath]);

  // Pointer Events on the Pixel 10a Canvas
  const getCanvasCoords = (e) => {
    const canvas = mapCanvasRef.current;
    if (!canvas) return { x: 180, y: 380 };
    const rect = canvas.getBoundingClientRect();
    const clientX = e.touches ? e.touches[0].clientX : e.clientX;
    const clientY = e.touches ? e.touches[0].clientY : e.clientY;
    return {
      x: ((clientX - rect.left) / rect.width) * canvas.width,
      y: ((clientY - rect.top) / rect.height) * canvas.height,
    };
  };

  const handlePointerDown = (e) => {
    isDraggingRef.current = true;
    const { x, y } = getCanvasCoords(e);
    unlockAtPixel(x, y);
  };

  const handlePointerMove = (e) => {
    if (!isDraggingRef.current) return;
    const { x, y } = getCanvasCoords(e);
    unlockAtPixel(x, y);
  };

  const handlePointerUp = () => {
    isDraggingRef.current = false;
  };

  // --- JETPACK COMPOSE PRODUCTION CODE SNIPPETS ---
  const codeFiles = useMemo(() => {
    const fogAlphaHex = Math.round(fogOpacity * 255)
      .toString(16)
      .toUpperCase()
      .padStart(2, '0');

    return {
      'Color.kt & Theme.kt': `package com.fogofwar.explorer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// --- OLED ABYSS DESIGN TOKENS (Synced with Live Prototype) ---
val OledPitchBlack = Color(0xFF000000)
val AbyssShroudColor = Color(0x${fogAlphaHex}030509) // Dynamic ${(fogOpacity * 100).toFixed(0)}% Shroud Opacity
val GlassSlateSurface = Color(0xD90F141C) // 85% Translucent Slate

// Active Theme: ${theme.name}
val PrimaryAccent = Color(${theme.kotlinPrimary})
val SecondaryRecon = Color(${theme.kotlinSecondary})
val WarningDriftAmber = Color(0xFFF59E0B)
val HexGridBorder = PrimaryAccent.copy(alpha = 0.28f)

private val OledAbyssColorScheme = darkColorScheme(
    primary = PrimaryAccent,
    secondary = SecondaryRecon,
    background = OledPitchBlack,
    surface = GlassSlateSurface,
    onPrimary = OledPitchBlack,
    onBackground = Color(0xFFF1F5F9),
    onSurface = Color(0xFFE2E8F0)
)

@Composable
fun FogOfWarTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = OledAbyssColorScheme,
        content = content
    )
}`,
      'FogOverlayCanvas.kt': `package com.fogofwar.explorer.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import com.fogofwar.explorer.ui.theme.AbyssShroudColor
import com.fogofwar.explorer.ui.theme.HexGridBorder
import com.fogofwar.explorer.ui.theme.PrimaryAccent

/**
 * Renders the 60FPS Fog of War mask directly over MapLibreView.
 * Uses CompositingStrategy.Offscreen so BlendMode.Clear punches
 * smooth radial gradient holes through the OLED shroud.
 */
@Composable
fun FogOverlayCanvas(
    unlockedScreenCenters: List<Offset>,
    unlockedHexPolygons: List<Path>,
    hexRadiusPx: Float,
    showHexGrid: Boolean = ${showHexBorders},
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxSize()
            // CRITICAL: Offscreen buffer prevents BlendMode.Clear from punching to window black
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    ) {
        // 1. Draw the OLED Abyss Shroud (${(fogOpacity * 100).toFixed(0)}% opacity)
        drawRect(color = AbyssShroudColor)

        // 2. Carve feathered holes for every unlocked H3 Res 10 cell in viewport
        val clearRadius = hexRadiusPx * 1.65f
        unlockedScreenCenters.forEach { center ->
            val radialEraser = Brush.radialGradient(
                0.0f to Color.Black,
                0.65f to Color.Black.copy(alpha = 0.92f),
                1.0f to Color.Transparent,
                center = center,
                radius = clearRadius
            )
            drawCircle(
                brush = radialEraser,
                radius = clearRadius,
                center = center,
                blendMode = BlendMode.Clear
            )
        }

        // 3. Render glowing H3 Resolution 10 hexagonal boundaries
        if (showHexGrid) {
            unlockedHexPolygons.forEach { hexPath ->
                drawPath(
                    path = hexPath,
                    color = HexGridBorder,
                    style = Stroke(width = 1.dp.toPx())
                )
            }
        }
    }
}`,
      'H3TrackerEngine.kt': `package com.fogofwar.explorer.domain

import android.location.Location
import com.uber.h3core.H3Core

class H3TrackerEngine(private val h3: H3Core) {

    companion object {
        private const val H3_RESOLUTION = 10 // ~65m edge length
        private const val MAX_ACCURACY_METERS = 25.0f // Anti-drift indoor guard
        private const val MIN_DISPLACEMENT_METERS = 15.0f
        private const val MAX_INTERP_DISTANCE_METERS = 500.0f
        private const val MAX_SPEED_MS = 25.0f // 90 km/h cap
    }

    private var lastValidLocation: Location? = null
    private var lastH3Index: Long? = null

    /**
     * Filters out indoor Wi-Fi/Cell jitter and interpolates continuous
     * H3 hexagon corridors using gridPathCells when moving at speed.
     */
    fun processLocationPing(newLoc: Location): List<Long> {
        // 1. Strict Indoor GPS Drift Guard
        if (newLoc.accuracy > MAX_ACCURACY_METERS) return emptyList()
        if (newLoc.hasSpeed() && newLoc.speed > MAX_SPEED_MS) return emptyList()

        val prevLoc = lastValidLocation
        if (prevLoc != null && prevLoc.distanceTo(newLoc) < MIN_DISPLACEMENT_METERS) {
            return emptyList()
        }

        val currentHex = h3.latLngToCell(newLoc.latitude, newLoc.longitude, H3_RESOLUTION)
        val prevHex = lastH3Index

        val unlockedCorridor = if (
            ${interpolationEnabled} &&
            prevHex != null &&
            prevLoc != null &&
            prevLoc.distanceTo(newLoc) <= MAX_INTERP_DISTANCE_METERS
        ) {
            // 2. Fill breadcrumb gaps between batched GPS pings
            runCatching { h3.gridPathCells(prevHex, currentHex) }
                .getOrDefault(listOf(currentHex))
        } else {
            listOf(currentHex)
        }

        lastValidLocation = newLoc
        lastH3Index = currentHex
        return unlockedCorridor
    }
}`,
      'MapHudOverlay.kt': `package com.fogofwar.explorer.ui.hud

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.fogofwar.explorer.ui.theme.*

@Composable
fun MapHudOverlay(
    exploredPercent: Float,
    unlockedCount: Int,
    currentH3Hex: String,
    isReconActive: Boolean,
    onToggleRecon: () -> Unit,
    onImportTimelineJson: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = RoundedCornerShape(20.dp),
        color = GlassSlateSurface,
        border = BorderStroke(1.dp, HexGridBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "H3: 0x$currentH3Hex",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = PrimaryAccent
                )
                Button(
                    onClick = onToggleRecon,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isReconActive) SecondaryRecon else GlassSlateSurface
                    )
                ) {
                    Text(if (isReconActive) "RECON ACTIVE" else "RECON PAUSED")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "LOCAL ZONE EXPLORED: \${"%.1f".format(exploredPercent)}%",
                style = MaterialTheme.typography.titleMedium
            )
            LinearProgressIndicator(
                progress = { exploredPercent / 100f },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                color = PrimaryAccent
            )

            OutlinedButton(
                onClick = onImportTimelineJson,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                border = BorderStroke(1.dp, PrimaryAccent)
            ) {
                Text("IMPORT GOOGLE TIMELINE.JSON ($unlockedCount HEXES)")
            }
        }
    }
}`
    };
  }, [fogOpacity, theme, showHexBorders, interpolationEnabled]);

  const handleCopyCode = () => {
    navigator.clipboard.writeText(codeFiles[selectedCodeFile]);
    setCopiedFile(selectedCodeFile);
    setTimeout(() => setCopiedFile(null), 2000);
  };

  const inspectComposeComponent = (fileName, sectionLabel) => {
    setRightTab('code');
    setSelectedCodeFile(fileName);
    setHighlightedSection(sectionLabel);
  };

  const currentLatLng = axialToLatLng(lastHex.q, lastHex.r);
  const currentH3Hex = toH3IndexString(lastHex.q, lastHex.r);

  return (
    <div className="min-h-screen bg-[#030508] text-slate-100 font-sans selection:bg-[#00F5D4]/30 selection:text-[#00F5D4] flex flex-col">
      {/* TOP ARCHITECTURAL HEADER */}
      <header className="border-b border-slate-800/80 bg-[#05080F]/90 backdrop-blur-md sticky top-0 z-30 px-4 lg:px-8 py-3">
        <div className="max-w-7xl mx-auto flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <div
              className="w-9 h-9 rounded-xl flex items-center justify-center border"
              style={{
                backgroundColor: 'rgba(15, 20, 28, 0.9)',
                borderColor: theme.border,
                boxShadow: `0 0 15px ${theme.glow}`,
              }}
            >
              <Compass className="w-5 h-5" style={{ color: theme.primary }} />
            </div>
            <div>
              <div className="flex items-center gap-2">
                <h1 className="text-base sm:text-lg font-bold tracking-tight text-white">
                  FOG OF WAR
                </h1>
                <span
                  className="text-[10px] font-mono uppercase px-2 py-0.5 rounded-full border font-semibold"
                  style={{
                    color: theme.primary,
                    borderColor: theme.border,
                    backgroundColor: 'rgba(0, 245, 212, 0.08)',
                  }}
                >
                  Pixel 10a • Android 17
                </span>
              </div>
              <p className="text-xs text-slate-400">
                OLED Abyss Interactive Prototype • H3 Res 10 Engine & Jetpack Compose Inspector
              </p>
            </div>
          </div>

          {/* Quick Theme Switcher & Global Status */}
          <div className="flex items-center gap-2 sm:gap-3">
            <div className="flex items-center bg-[#0B101B] p-1 rounded-xl border border-slate-800">
              {Object.values(THEMES).map((t) => (
                <button
                  key={t.id}
                  onClick={() => setActiveThemeKey(t.id)}
                  className={`flex items-center gap-1.5 px-2.5 py-1 rounded-lg text-xs font-medium transition-all ${
                    activeThemeKey === t.id
                      ? 'bg-slate-800/90 text-white shadow-sm'
                      : 'text-slate-400 hover:text-slate-200'
                  }`}
                >
                  <span
                    className="w-2.5 h-2.5 rounded-full"
                    style={{
                      backgroundColor: t.primary,
                      boxShadow: activeThemeKey === t.id ? `0 0 8px ${t.primary}` : 'none',
                    }}
                  />
                  <span className="hidden md:inline">{t.name.split(' ')[1]}</span>
                </button>
              ))}
            </div>

            <button
              onClick={resetFogMap}
              className="flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-slate-900 hover:bg-slate-800 border border-slate-700/70 text-xs font-mono text-slate-300 transition"
              title="Reset Unlocked Hexagons"
            >
              <RotateCcw className="w-3.5 h-3.5" />
              <span>Reset Fog</span>
            </button>
          </div>
        </div>
      </header>

      {/* MAIN WORKSPACE GRID */}
      <main className="flex-1 max-w-7xl w-full mx-auto px-4 lg:px-8 py-6 grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
        
        {/* LEFT / CENTER STAGE: GOOGLE PIXEL 10a INTERACTIVE HARDWARE PROTOTYPE (5 Cols) */}
        <div className="lg:col-span-5 flex flex-col items-center">
          {/* Interactive Instruction Pill */}
          <div className="mb-3 flex items-center gap-2 px-3 py-1 rounded-full bg-slate-900/90 border border-slate-800 text-[11px] text-slate-300">
            <Sparkles className="w-3.5 h-3.5" style={{ color: theme.primary }} />
            <span>
              <strong>Click & Drag</strong> on the map to carve fog, or launch <strong>Auto Recon</strong>
            </span>
          </div>

          {/* PIXEL 10a BEZEL FRAME */}
          <div
            className="relative w-[364px] h-[748px] rounded-[50px] p-[11px] bg-gradient-to-b from-slate-700 via-slate-900 to-black shadow-2xl border border-slate-700/80 select-none"
            style={{
              boxShadow: `0 25px 70px -15px rgba(0,0,0,0.95), 0 0 35px -10px ${theme.glow}`,
            }}
          >
            {/* Pixel Hardware Volume & Power Buttons (Right Side) */}
            <div className="absolute -right-[3px] top-36 w-[3px] h-10 bg-slate-600 rounded-r" />
            <div className="absolute -right-[3px] top-52 w-[3px] h-20 bg-slate-600 rounded-r" />

            {/* INNER OLED SCREEN */}
            <div className="relative w-full h-full rounded-[40px] bg-black overflow-hidden flex flex-col border border-white/5">
              
              {/* ANDROID 17 STATUS BAR & CAMERA HOLE PUNCH */}
              <div className="absolute top-0 inset-x-0 h-10 px-6 flex items-center justify-between z-20 pointer-events-none text-[11px] font-mono text-slate-200 bg-gradient-to-b from-black/80 to-transparent">
                <span>13:25</span>
                {/* Center Hole-Punch Camera */}
                <div className="w-3.5 h-3.5 rounded-full bg-black border border-slate-800 shadow-inner" />
                <div className="flex items-center gap-1.5">
                  <span
                    className="w-1.5 h-1.5 rounded-full animate-pulse"
                    style={{ backgroundColor: isReconActive ? '#10B981' : '#64748B' }}
                  />
                  <span>5G</span>
                  <span className="text-emerald-400">94%</span>
                </div>
              </div>

              {/* TOP FLOATING TELEMETRY PILL (INSIDE PHONE) */}
              <div className="absolute top-11 inset-x-3 z-20 flex items-center justify-between gap-2 pointer-events-auto">
                <div
                  onClick={() => inspectComposeComponent('H3TrackerEngine.kt', 'Anti-Drift & H3 Indexing')}
                  className="cursor-pointer flex items-center gap-2 px-3 py-1.5 rounded-2xl backdrop-blur-md border transition hover:scale-[1.02]"
                  style={{
                    backgroundColor: 'rgba(12, 16, 23, 0.85)',
                    borderColor: theme.border,
                  }}
                  title="Click to inspect H3TrackerEngine.kt"
                >
                  <Radio
                    className={`w-3.5 h-3.5 ${isReconActive ? 'animate-pulse' : ''}`}
                    style={{ color: isReconActive ? theme.primary : '#64748B' }}
                  />
                  <div className="text-[10px] font-mono leading-tight">
                    <div className="text-slate-400">
                      H3 <span className="text-white font-semibold">0x{currentH3Hex.slice(0, 10)}…</span>
                    </div>
                    <div className="text-slate-400">
                      {currentLatLng.lat}°, {currentLatLng.lng}°
                    </div>
                  </div>
                </div>

                {/* GPS Accuracy Badge */}
                <div
                  className={`px-2.5 py-1.5 rounded-2xl backdrop-blur-md border text-[10px] font-mono font-semibold flex items-center gap-1 ${
                    gpsAccuracy <= 25
                      ? 'bg-emerald-950/80 border-emerald-500/40 text-emerald-300'
                      : 'bg-amber-950/90 border-amber-500/50 text-amber-300'
                  }`}
                >
                  {gpsAccuracy <= 25 ? (
                    <CheckCircle2 className="w-3 h-3 text-emerald-400" />
                  ) : (
                    <ShieldAlert className="w-3 h-3 text-amber-400" />
                  )}
                  <span>±{gpsAccuracy}m</span>
                </div>
              </div>

              {/* INTERACTIVE MAP + FOG OF WAR CANVAS */}
              <div className="relative flex-1 w-full h-full">
                <canvas
                  ref={mapCanvasRef}
                  width={342}
                  height={726}
                  onMouseDown={handlePointerDown}
                  onMouseMove={handlePointerMove}
                  onMouseUp={handlePointerUp}
                  onMouseLeave={handlePointerUp}
                  onTouchStart={handlePointerDown}
                  onTouchMove={handlePointerMove}
                  onTouchEnd={handlePointerUp}
                  className="w-full h-full block cursor-crosshair touch-none"
                />

                {/* Quick Map Floating Action Controls (Right Edge of Phone) */}
                <div className="absolute right-3 top-28 flex flex-col gap-2 z-20">
                  <button
                    onClick={() => setIsSimulatingRide((v) => !v)}
                    className={`w-9 h-9 rounded-2xl flex items-center justify-center backdrop-blur-md border transition shadow-lg ${
                      isSimulatingRide
                        ? 'bg-emerald-500 text-black border-emerald-300'
                        : 'bg-[#0F141C]/85 text-slate-200 border-slate-700/80 hover:border-cyan-400/50'
                    }`}
                    title="Simulate Motorcycle / Walk Recon"
                  >
                    {isSimulatingRide ? <Pause className="w-4 h-4" /> : <Play className="w-4 h-4" />}
                  </button>

                  <button
                    onClick={() => setShowHexBorders((v) => !v)}
                    className={`w-9 h-9 rounded-2xl flex items-center justify-center backdrop-blur-md border transition shadow-lg ${
                      showHexBorders
                        ? 'bg-[#0F141C]/90 text-cyan-300 border-cyan-500/40'
                        : 'bg-[#0F141C]/80 text-slate-400 border-slate-800'
                    }`}
                    title="Toggle H3 Hexagon Borders"
                  >
                    <Layers className="w-4 h-4" />
                  </button>

                  <button
                    onClick={() =>
                      setFogOpacity((prev) => (prev >= 0.99 ? 0.88 : 1.0))
                    }
                    className="w-9 h-9 rounded-2xl flex items-center justify-center backdrop-blur-md bg-[#0F141C]/85 border border-slate-700/80 text-slate-200 hover:border-cyan-400/50 transition shadow-lg"
                    title="Toggle 88% Ghost Streets vs 100% Pitch Black Abyss"
                  >
                    {fogOpacity >= 0.99 ? (
                      <EyeOff className="w-4 h-4 text-amber-400" />
                    ) : (
                      <Eye className="w-4 h-4 text-cyan-300" />
                    )}
                  </button>
                </div>
              </div>

              {/* BOTTOM FLOATING GLASSMORPHIC HUD & EXPANDABLE TIMELINE SYNC DRAWER */}
              <div
                className="absolute bottom-5 inset-x-3 z-20 rounded-3xl backdrop-blur-xl border transition-all duration-300 shadow-2xl overflow-hidden"
                style={{
                  backgroundColor: 'rgba(13, 18, 26, 0.90)',
                  borderColor: theme.border,
                }}
              >
                {/* Drawer Handle Bar */}
                <button
                  onClick={() => setDrawerExpanded((v) => !v)}
                  className="w-full pt-2 pb-1 flex flex-col items-center justify-center text-slate-400 hover:text-white transition"
                >
                  <div className="w-9 h-1 rounded-full bg-slate-600/80 mb-1" />
                  <div className="flex items-center gap-1 text-[10px] font-mono uppercase tracking-wider">
                    <span>{drawerExpanded ? 'Hide District Sheet' : 'District Stats & Timeline Sync'}</span>
                    {drawerExpanded ? <ChevronDown className="w-3 h-3" /> : <ChevronUp className="w-3 h-3" />}
                  </div>
                </button>

                <div className="px-4 pb-4 pt-1">
                  {/* Primary HUD Row: Local Zone % + Recon Service Toggle */}
                  <div className="flex items-center justify-between gap-2 mb-2">
                    <div
                      onClick={() => inspectComposeComponent('MapHudOverlay.kt', 'HUD Progress Metric')}
                      className="cursor-pointer group"
                    >
                      <div className="text-[10px] font-mono uppercase tracking-wider text-slate-400 flex items-center gap-1">
                        <span>LOCAL 5KM SECTOR</span>
                        <Code2 className="w-3 h-3 opacity-0 group-hover:opacity-100 transition text-cyan-400" />
                      </div>
                      <div className="text-xl font-bold tracking-tight text-white flex items-baseline gap-1.5">
                        <span style={{ color: theme.primary }}>{exploredPercentage}%</span>
                        <span className="text-xs font-mono font-normal text-slate-400">
                          ({unlockedHexes.size} hexes)
                        </span>
                      </div>
                    </div>

                    {/* Foreground Service Active / Paused Pill */}
                    <button
                      onClick={() => setIsReconActive((v) => !v)}
                      className={`px-3 py-1.5 rounded-full text-[10px] font-mono font-bold uppercase tracking-wider flex items-center gap-1.5 border transition ${
                        isReconActive
                          ? 'bg-emerald-500/20 text-emerald-300 border-emerald-400/50 shadow-[0_0_12px_rgba(16,185,129,0.3)]'
                          : 'bg-slate-800/80 text-slate-400 border-slate-700'
                      }`}
                    >
                      <span
                        className={`w-2 h-2 rounded-full ${
                          isReconActive ? 'bg-emerald-400 animate-ping' : 'bg-slate-500'
                        }`}
                      />
                      <span>{isReconActive ? 'RECON ACTIVE' : 'PAUSED'}</span>
                    </button>
                  </div>

                  {/* Progress Bar */}
                  <div className="w-full h-2 rounded-full bg-slate-900 overflow-hidden p-0.5 border border-slate-800">
                    <div
                      className="h-full rounded-full transition-all duration-300"
                      style={{
                        width: `${Math.max(4, Number(exploredPercentage))}%`,
                        backgroundColor: theme.primary,
                        boxShadow: `0 0 10px ${theme.primary}`,
                      }}
                    />
                  </div>

                  {/* EXPANDABLE DRAWER: 5KM GRIDDISK STATS & TIMELINE.JSON IMPORTER */}
                  {drawerExpanded && (
                    <div className="mt-3 pt-3 border-t border-slate-800/90 space-y-2.5 animate-fadeIn">
                      <div className="grid grid-cols-2 gap-2 text-[11px] font-mono">
                        <div className="p-2 rounded-xl bg-black/50 border border-slate-800/80">
                          <div className="text-slate-400 text-[9px]">AREA UNCOVERED</div>
                          <div className="text-white font-semibold text-sm">{totalAreaKm2} km²</div>
                          <div className="text-[9px] text-emerald-400">gridDisk(home, 80)</div>
                        </div>
                        <div className="p-2 rounded-xl bg-black/50 border border-slate-800/80">
                          <div className="text-slate-400 text-[9px]">INTERP ENGINE</div>
                          <div className="text-white font-semibold text-sm">
                            {interpolationEnabled ? 'gridPath ON' : 'RAW DOTS'}
                          </div>
                          <div className="text-[9px] text-cyan-400">{gpsSpeedKmh} km/h • Res 10</div>
                        </div>
                      </div>

                      {/* Simulate Timeline.json Import Button */}
                      <button
                        onClick={triggerTimelineImport}
                        disabled={isImportingTimeline}
                        className="w-full py-2 px-3 rounded-xl font-mono text-xs font-semibold flex items-center justify-center gap-2 border transition relative overflow-hidden"
                        style={{
                          borderColor: theme.primary,
                          backgroundColor: isImportingTimeline
                            ? 'rgba(0, 245, 212, 0.18)'
                            : 'rgba(0, 245, 212, 0.10)',
                          color: '#FFFFFF',
                        }}
                      >
                        <Upload className="w-3.5 h-3.5" style={{ color: theme.primary }} />
                        <span>
                          {isImportingTimeline
                            ? `Streaming Timeline.json (${importProgress}%)`
                            : 'Import Google Timeline.json'}
                        </span>
                      </button>
                    </div>
                  )}
                </div>
              </div>

              {/* ANDROID GESTURE NAVIGATION PILL */}
              <div className="absolute bottom-1.5 inset-x-0 flex justify-center pointer-events-none z-20">
                <div className="w-28 h-1 rounded-full bg-white/40" />
              </div>
            </div>
          </div>
        </div>

        {/* RIGHT STAGE: BLUEPRINT TELEMETRY CONTROLS & JETPACK COMPOSE CODE INSPECTOR (7 Cols) */}
        <div className="lg:col-span-7 flex flex-col gap-5">
          
          {/* STAGE SWITCHER TABS */}
          <div className="flex flex-wrap items-center justify-between gap-3 bg-[#090D16] p-1.5 rounded-2xl border border-slate-800/90">
            <div className="flex items-center gap-1">
              <button
                onClick={() => setRightTab('telemetry')}
                className={`flex items-center gap-2 px-4 py-2 rounded-xl text-xs font-mono font-semibold transition ${
                  rightTab === 'telemetry'
                    ? 'bg-slate-800 text-white shadow'
                    : 'text-slate-400 hover:text-slate-200'
                }`}
              >
                <Cpu className="w-4 h-4" style={{ color: theme.primary }} />
                <span>1. Spatial Engine & Telemetry Lab</span>
              </button>

              <button
                onClick={() => setRightTab('code')}
                className={`flex items-center gap-2 px-4 py-2 rounded-xl text-xs font-mono font-semibold transition ${
                  rightTab === 'code'
                    ? 'bg-slate-800 text-white shadow'
                    : 'text-slate-400 hover:text-slate-200'
                }`}
              >
                <Code2 className="w-4 h-4" style={{ color: theme.primary }} />
                <span>2. Jetpack Compose Code Inspector</span>
              </button>
            </div>

            <div className="hidden sm:flex items-center gap-2 pr-2 text-[11px] font-mono text-slate-400">
              <span className="w-2 h-2 rounded-full bg-emerald-400" />
              <span>60 FPS Offscreen Canvas</span>
            </div>
          </div>

          {rightTab === 'telemetry' ? (
            /* --- TAB 1: SPATIAL ENGINE & TELEMETRY INSPECTOR --- */
            <div className="space-y-5">
              
              {/* INTERACTIVE SIMULATION & SHROUD CONTROLS CARD */}
              <div className="p-5 rounded-3xl bg-[#090D16]/90 border border-slate-800/90 space-y-5">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div>
                    <h2 className="text-sm font-bold uppercase tracking-wider text-white flex items-center gap-2">
                      <Sliders className="w-4 h-4" style={{ color: theme.primary }} />
                      <span>Real-Time Recon & Shader Controls</span>
                    </h2>
                    <p className="text-xs text-slate-400 mt-0.5">
                      Stress-test the H3 Resolution 10 spatial indexer, line interpolation, and OLED shroud opacity.
                    </p>
                  </div>

                  <button
                    onClick={() => setIsSimulatingRide((v) => !v)}
                    className={`px-4 py-2 rounded-xl font-mono text-xs font-bold flex items-center gap-2 border transition ${
                      isSimulatingRide
                        ? 'bg-amber-500/20 border-amber-400 text-amber-300'
                        : 'bg-emerald-500/20 border-emerald-400/60 text-emerald-300 hover:bg-emerald-500/30'
                    }`}
                  >
                    {isSimulatingRide ? <Pause className="w-3.5 h-3.5" /> : <Play className="w-3.5 h-3.5" />}
                    <span>{isSimulatingRide ? 'Stop Recon Loop' : 'Simulate Motorcycle Recon'}</span>
                  </button>
                </div>

                {/* Controls Grid */}
                <div className="grid grid-cols-1 md:grid-cols-2 gap-4 pt-1">
                  {/* Fog Opacity Slider (88% Ghost Mode vs 100% OLED Abyss) */}
                  <div className="p-3.5 rounded-2xl bg-[#05080F] border border-slate-800/80 space-y-2">
                    <div className="flex items-center justify-between text-xs font-mono">
                      <span className="text-slate-300">FOG SHROUD OPACITY</span>
                      <span style={{ color: theme.primary }} className="font-bold">
                        {(fogOpacity * 100).toFixed(0)}%{' '}
                        {fogOpacity >= 0.99 ? '(OLED ABYSS)' : '(GHOST STREETS)'}
                      </span>
                    </div>
                    <input
                      type="range"
                      min="0.75"
                      max="1.00"
                      step="0.01"
                      value={fogOpacity}
                      onChange={(e) => setFogOpacity( parseFloat(e.target.value) )}
                      className="w-full accent-cyan-400 cursor-pointer"
                    />
                    <div className="flex justify-between text-[10px] font-mono text-slate-400">
                      <button onClick={() => setFogOpacity(0.88)} className="hover:text-white">
                        88% Cold-Start Ghost
                      </button>
                      <button onClick={() => setFogOpacity(1.0)} className="hover:text-white">
                        100% True #000000
                      </button>
                    </div>
                  </div>

                  {/* Line Interpolation Toggle (gridPathCells) */}
                  <div className="p-3.5 rounded-2xl bg-[#05080F] border border-slate-800/80 flex flex-col justify-between">
                    <div className="flex items-center justify-between">
                      <div>
                        <div className="text-xs font-mono text-slate-200 font-semibold">
                          H3 `gridPathCells` Interpolation
                        </div>
                        <p className="text-[11px] text-slate-400 mt-0.5">
                          Connects batched GPS jumps into continuous hex corridors.
                        </p>
                      </div>
                      <button
                        onClick={() => setInterpolationEnabled((v) => !v)}
                        className={`px-3 py-1.5 rounded-xl font-mono text-xs font-bold border transition ${
                          interpolationEnabled
                            ? 'bg-cyan-500/20 border-cyan-400/60 text-cyan-300'
                            : 'bg-slate-800 border-slate-700 text-slate-400'
                        }`}
                      >
                        {interpolationEnabled ? 'ENABLED' : 'OFF (DOTS)'}
                      </button>
                    </div>
                    <div className="mt-2 text-[10px] font-mono text-slate-400 flex items-center justify-between">
                      <span>Last Corridor Burst: {lastInterpolatedPath.length} hexes</span>
                      <button
                        onClick={() => inspectComposeComponent('H3TrackerEngine.kt', 'gridPathCells Interpolation')}
                        className="underline hover:text-cyan-300"
                      >
                        View Kotlin Logic →
                      </button>
                    </div>
                  </div>
                </div>

                {/* Edge-Case Stress-Test Action Buttons */}
                <div className="pt-1">
                  <div className="text-[11px] font-mono uppercase text-slate-400 mb-2">
                    Stress-Test Edge Cases & Ingestion Pipeline:
                  </div>
                  <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
                    <button
                      onClick={injectDriftPing}
                      className="p-2.5 rounded-xl bg-amber-950/30 hover:bg-amber-950/50 border border-amber-500/40 text-amber-300 text-xs font-mono flex items-center justify-center gap-1.5 transition"
                    >
                      <ShieldAlert className="w-4 h-4 shrink-0" />
                      <span>Inject Drift (Acc 65m)</span>
                    </button>

                    <button
                      onClick={triggerHighSpeedJump}
                      className="p-2.5 rounded-xl bg-cyan-950/30 hover:bg-cyan-950/50 border border-cyan-500/40 text-cyan-300 text-xs font-mono flex items-center justify-center gap-1.5 transition"
                    >
                      <Zap className="w-4 h-4 shrink-0" />
                      <span>High-Speed Jump (Interp)</span>
                    </button>

                    <button
                      onClick={triggerTimelineImport}
                      disabled={isImportingTimeline}
                      className="p-2.5 rounded-xl bg-emerald-950/30 hover:bg-emerald-950/50 border border-emerald-500/40 text-emerald-300 text-xs font-mono flex items-center justify-center gap-1.5 transition"
                    >
                      <FileJson className="w-4 h-4 shrink-0" />
                      <span>
                        {isImportingTimeline ? `Importing ${importProgress}%` : 'Stream Timeline.json'}
                      </span>
                    </button>
                  </div>
                </div>
              </div>

              {/* LIVE SPATIAL ENGINE TELEMETRY CARDS */}
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                <div className="p-3.5 rounded-2xl bg-[#090D16] border border-slate-800/90">
                  <div className="text-[10px] font-mono text-slate-400">LAST H3 INDEX (64-BIT)</div>
                  <div
                    className="text-xs font-mono font-bold mt-1 truncate"
                    style={{ color: theme.primary }}
                  >
                    0x{currentH3Hex}
                  </div>
                  <div className="text-[10px] font-mono text-slate-400 mt-1">Res 10 (~65m edge)</div>
                </div>

                <div className="p-3.5 rounded-2xl bg-[#090D16] border border-slate-800/90">
                  <div className="text-[10px] font-mono text-slate-400">ROOM DB UNLOCKED</div>
                  <div className="text-lg font-mono font-bold text-white mt-0.5">
                    {unlockedHexes.size} <span className="text-xs font-normal text-slate-400">cells</span>
                  </div>
                  <div className="text-[10px] font-mono text-emerald-400 mt-0.5">
                    {unlockedHexes.size * 6} GPU vertices
                  </div>
                </div>

                <div className="p-3.5 rounded-2xl bg-[#090D16] border border-slate-800/90">
                  <div className="text-[10px] font-mono text-slate-400">5KM HOME SECTOR</div>
                  <div className="text-lg font-mono font-bold text-white mt-0.5">
                    {exploredPercentage}%
                  </div>
                  <div className="text-[10px] font-mono text-slate-400 mt-0.5">
                    {totalAreaKm2} km² uncovered
                  </div>
                </div>

                <div className="p-3.5 rounded-2xl bg-[#090D16] border border-slate-800/90">
                  <div className="text-[10px] font-mono text-slate-400">ANTI-DRIFT FILTER</div>
                  <div
                    className={`text-sm font-mono font-bold mt-1 ${
                      gpsAccuracy <= 25 ? 'text-emerald-400' : 'text-amber-400'
                    }`}
                  >
                    {gpsAccuracy <= 25 ? 'PASS (<=25m)' : 'BLOCKED (>25m)'}
                  </div>
                  <div className="text-[10px] font-mono text-slate-400 mt-1">
                    Last Ping: ±{gpsAccuracy}m
                  </div>
                </div>
              </div>

              {/* LIVE STREAMING LOCATION & H3 FILTER CONSOLE LOG */}
              <div className="rounded-3xl bg-[#060911] border border-slate-800/90 overflow-hidden">
                <div className="px-4 py-2.5 bg-[#0B101B] border-b border-slate-800 flex items-center justify-between">
                  <div className="flex items-center gap-2 text-xs font-mono text-slate-300">
                    <Terminal className="w-3.5 h-3.5" style={{ color: theme.primary }} />
                    <span>FogTrackerService • Live H3 Spatial Ingestion Log</span>
                  </div>
                  <span className="text-[10px] font-mono text-slate-400">
                    FusedLocationProviderClient (API 35)
                  </span>
                </div>

                <div className="p-3 max-h-60 overflow-y-auto font-mono text-[11px] space-y-1.5">
                  {telemetryLogs.map((log) => (
                    <div
                      key={log.id}
                      className={`px-3 py-1.5 rounded-xl border flex flex-wrap items-center justify-between gap-2 ${
                        log.status === 'REJECTED'
                          ? 'bg-amber-950/25 border-amber-500/30 text-amber-200'
                          : log.status === 'TIMELINE_SYNC'
                          ? 'bg-cyan-950/30 border-cyan-500/40 text-cyan-200'
                          : 'bg-slate-900/60 border-slate-800/80 text-slate-300'
                      }`}
                    >
                      <div className="flex items-center gap-2">
                        <span className="text-slate-500">{log.time}</span>
                        <span
                          className={`px-1.5 py-0.5 rounded text-[9px] font-bold ${
                            log.status === 'REJECTED'
                              ? 'bg-amber-500/20 text-amber-300'
                              : log.status === 'TIMELINE_SYNC'
                              ? 'bg-cyan-500/20 text-cyan-300'
                              : 'bg-emerald-500/20 text-emerald-300'
                          }`}
                        >
                          {log.status}
                        </span>
                        <span className="text-white font-semibold">0x{log.h3}</span>
                        <span className="text-slate-400">({log.acc})</span>
                      </div>
                      <div className="text-slate-400 text-[10px]">{log.msg}</div>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          ) : (
            /* --- TAB 2: JETPACK COMPOSE THEME & PRODUCTION CODE INSPECTOR --- */
            <div className="rounded-3xl bg-[#070B12] border border-slate-800/90 overflow-hidden flex flex-col">
              {/* File Tabs Header */}
              <div className="px-3 pt-3 bg-[#0B101B] border-b border-slate-800 flex flex-wrap items-center justify-between gap-2">
                <div className="flex flex-wrap items-center gap-1">
                  {Object.keys(codeFiles).map((fileName) => (
                    <button
                      key={fileName}
                      onClick={() => setSelectedCodeFile(fileName)}
                      className={`px-3 py-2 rounded-t-xl font-mono text-xs font-medium border-t border-x transition ${
                        selectedCodeFile === fileName
                          ? 'bg-[#070B12] text-white border-slate-700'
                          : 'bg-transparent text-slate-400 border-transparent hover:text-slate-200'
                      }`}
                      style={{
                        color: selectedCodeFile === fileName ? theme.primary : undefined,
                      }}
                    >
                      {fileName}
                    </button>
                  ))}
                </div>

                <button
                  onClick={handleCopyCode}
                  className="mb-1.5 px-3 py-1.5 rounded-xl bg-slate-800 hover:bg-slate-700 text-xs font-mono text-slate-200 flex items-center gap-1.5 transition"
                >
                  {copiedFile === selectedCodeFile ? (
                    <>
                      <Check className="w-3.5 h-3.5 text-emerald-400" />
                      <span className="text-emerald-400">Copied!</span>
                    </>
                  ) : (
                    <>
                      <Copy className="w-3.5 h-3.5" />
                      <span>Copy Kotlin</span>
                    </>
                  )}
                </button>
              </div>

              {/* Dynamic Sync Banner */}
              <div className="px-4 py-2 bg-slate-900/70 border-b border-slate-800/80 flex flex-wrap items-center justify-between gap-2 text-[11px] font-mono text-slate-300">
                <div className="flex items-center gap-2">
                  <Activity className="w-3.5 h-3.5" style={{ color: theme.primary }} />
                  <span>
                    Live-bound to UI controls: Theme=<strong>{theme.name}</strong>, Shroud=
                    <strong>{(fogOpacity * 100).toFixed(0)}%</strong>, Interp=
                    <strong>{String(interpolationEnabled)}</strong>
                  </span>
                </div>
                {highlightedSection && (
                  <span className="text-cyan-400">Inspecting: {highlightedSection}</span>
                )}
              </div>

              {/* Code Content */}
              <pre className="p-5 text-xs font-mono leading-relaxed text-slate-200 overflow-x-auto max-h-[500px]">
                <code>{codeFiles[selectedCodeFile]}</code>
              </pre>
            </div>
          )}
        </div>
      </main>
    </div>
  );
}