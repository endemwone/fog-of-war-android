package com.fogofwar.explorer.ui.settings

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fogofwar.explorer.data.CitadelZoneEntity
import com.fogofwar.explorer.data.ExplorationRepository
import com.fogofwar.explorer.data.preferences.MapVisualStyle
import com.fogofwar.explorer.data.preferences.ReconSettings
import com.fogofwar.explorer.data.preferences.ReconSettingsDataStore
import com.fogofwar.explorer.data.preferences.TrackingProfile
import com.fogofwar.explorer.domain.DetectedTimelineFile
import com.fogofwar.explorer.domain.TimelineAutomationManager
import com.fogofwar.explorer.service.ExportProgressState
import com.fogofwar.explorer.service.TimelineExportAccessibilityService
import com.fogofwar.explorer.ui.theme.MatrixCyan
import com.fogofwar.explorer.ui.theme.NeonEmerald
import com.fogofwar.explorer.ui.theme.OledPitchBlack
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    repository: ExplorationRepository,
    dataStore: ReconSettingsDataStore,
    onImportDetectedFile: (DetectedTimelineFile) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val settings by dataStore.settingsFlow.collectAsState(initial = ReconSettings())
    val automationManager = remember { TimelineAutomationManager(context) }
    var detectedFile by remember { mutableStateOf<DetectedTimelineFile?>(null) }
    var showPurgeDialog by remember { mutableStateOf(false) }

    val citadels by repository.citadelZones.collectAsState(initial = emptyList())
    val exportState by TimelineExportAccessibilityService.exportState.collectAsState()

    LaunchedEffect(Unit) {
        detectedFile = automationManager.findLatestTimelineFile()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(OledPitchBlack)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        // Header
        Text(
            text = "RECON CONFIGURATION",
            color = MatrixCyan,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.sp
        )
        Text(
            text = "Sensors, shader optics & privacy citadels",
            color = Color.LightGray,
            fontSize = 12.sp
        )

        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. TIMELINE AUTO-PILOT HUB
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0x3300F2FE), RoundedCornerShape(14.dp)),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF141419)),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "TIMELINE AUTO-PILOT",
                                color = MatrixCyan,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                            val isA11yEnabled = automationManager.isAccessibilityServiceEnabled()
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (isA11yEnabled) Color(0x3300E676) else Color(0x33FFD600))
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (isA11yEnabled) "ASSISTANT READY" else "ASSISTANT DISABLED",
                                    color = if (isA11yEnabled) NeonEmerald else Color(0xFFFFD600),
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = "Automates exporting on-device Timeline data directly from system settings into Fog of War.",
                            color = Color.LightGray,
                            fontSize = 12.sp
                        )

                        if (exportState != ExportProgressState.IDLE && exportState != ExportProgressState.COMPLETED) {
                            Text(
                                text = "Auto-Pilot Status: $exportState",
                                color = NeonEmerald,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!automationManager.isAccessibilityServiceEnabled()) {
                                Button(
                                    onClick = { automationManager.launchAccessibilitySettings() },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD600), contentColor = Color.Black)
                                ) {
                                    Icon(imageVector = Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text(text = "Enable Assistant", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Button(
                                    onClick = {
                                        val triggered = automationManager.triggerAutoExport()
                                        if (triggered) {
                                            Toast.makeText(context, "Auto-Pilot engaged! Navigating system settings...", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = MatrixCyan, contentColor = Color.Black)
                                ) {
                                    Icon(imageVector = Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text(text = "One-Tap Auto-Pilot", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            Button(
                                onClick = { automationManager.launchLocationSettings() },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF26262E), contentColor = Color.White)
                            ) {
                                Icon(imageVector = Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(text = "Location Settings", fontSize = 11.sp)
                            }
                        }

                        // Auto-detected file prompt
                        detectedFile?.let { file ->
                            Spacer(modifier = Modifier.height(12.dp))
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF1B261D))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "DETECTED: ${file.name}",
                                            color = NeonEmerald,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Size: ${file.sizeFormatted}",
                                            color = Color.LightGray,
                                            fontSize = 10.sp
                                        )
                                    }
                                    Button(
                                        onClick = { onImportDetectedFile(file) },
                                        colors = ButtonDefaults.buttonColors(containerColor = NeonEmerald, contentColor = Color.Black),
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Icon(imageVector = Icons.Default.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.size(4.dp))
                                        Text(text = "Import", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. GPS POWER & TELEMETRY PROFILES
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0x3300F2FE), RoundedCornerShape(14.dp)),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF141419)),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "GPS TELEMETRY PROFILE",
                            color = MatrixCyan,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        TrackingProfile.values().forEach { profile ->
                            val isSelected = settings.trackingProfile == profile
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        coroutineScope.launch {
                                            dataStore.updateTrackingProfile(profile)
                                        }
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = {
                                        coroutineScope.launch {
                                            dataStore.updateTrackingProfile(profile)
                                        }
                                    },
                                    colors = RadioButtonDefaults.colors(selectedColor = MatrixCyan)
                                )
                                Column(modifier = Modifier.padding(start = 8.dp)) {
                                    Text(
                                        text = profile.title,
                                        color = if (isSelected) Color.White else Color.LightGray,
                                        fontSize = 14.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    Text(
                                        text = profile.description,
                                        color = Color.Gray,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. MAPBOX VECTOR ENGINE & 3D OPTICS
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0x3300F2FE), RoundedCornerShape(14.dp)),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF141419)),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "MAP ENGINE & OPTICS STYLE",
                            color = MatrixCyan,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        MapVisualStyle.entries.forEach { style ->
                            val isSelected = settings.mapVisualStyle == style
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        coroutineScope.launch {
                                            dataStore.updateMapVisualStyle(style)
                                        }
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = {
                                        coroutineScope.launch {
                                            dataStore.updateMapVisualStyle(style)
                                        }
                                    },
                                    colors = RadioButtonDefaults.colors(selectedColor = MatrixCyan)
                                )
                                Column(modifier = Modifier.padding(start = 8.dp)) {
                                    Text(
                                        text = style.title,
                                        color = if (isSelected) Color.White else Color.LightGray,
                                        fontSize = 14.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    Text(
                                        text = when (style) {
                                            MapVisualStyle.STANDARD_3D_NIGHT -> "Dynamic 3D buildings, decluttered POIs, night lighting"
                                            MapVisualStyle.OLED_DARK_MATTER -> "Ultra-minimalist monochrome dark vector map"
                                            MapVisualStyle.SATELLITE_RECON_HYBRID -> "High-resolution satellite imagery under cleared fog"
                                        },
                                        color = Color.Gray,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Camera 3D Tilt Toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(text = "3D Tactical Pitch (40°)", color = Color.White, fontSize = 13.sp)
                                Text(text = "Perspective tilt with ellipse fog foreshortening", color = Color.Gray, fontSize = 11.sp)
                            }
                            Switch(
                                checked = settings.cameraPitchDegrees > 5f,
                                onCheckedChange = { isTilted ->
                                    coroutineScope.launch {
                                        dataStore.updateCameraPitch(if (isTilted) 40.0f else 0.0f)
                                    }
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = MatrixCyan, checkedTrackColor = Color(0x3300F2FE))
                            )
                        }
                    }
                }
            }

            // 4. FOG SHADER & OPTICS
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0x3300F2FE), RoundedCornerShape(14.dp)),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF141419)),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "FOG SHADER & OPTICS",
                            color = MatrixCyan,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // Fog Opacity
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = "Fog Opacity", color = Color.White, fontSize = 13.sp)
                            Text(
                                text = if (settings.fogOpacity >= 0.99f) "100% (Abyss Mode)" else "%.0f%% (Ghost Mode)".format(settings.fogOpacity * 100),
                                color = MatrixCyan,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Slider(
                            value = settings.fogOpacity,
                            onValueChange = { coroutineScope.launch { dataStore.updateFogOpacity(it) } },
                            valueRange = 0.50f..1.00f,
                            colors = SliderDefaults.colors(thumbColor = MatrixCyan, activeTrackColor = MatrixCyan)
                        )

                        // Feather Sharpness
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = "Edge Feather Softness", color = Color.White, fontSize = 13.sp)
                            Text(
                                text = "%.2f".format(settings.featherSharpness),
                                color = MatrixCyan,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Slider(
                            value = settings.featherSharpness,
                            onValueChange = { coroutineScope.launch { dataStore.updateFeatherSharpness(it) } },
                            valueRange = 0.30f..0.90f,
                            colors = SliderDefaults.colors(thumbColor = MatrixCyan, activeTrackColor = MatrixCyan)
                        )

                        // Hex Grid Toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(text = "H3 Res 10 Hex Grid", color = Color.White, fontSize = 13.sp)
                                Text(text = "Display glowing boundary polygons", color = Color.Gray, fontSize = 11.sp)
                            }
                            Switch(
                                checked = settings.showHexGrid,
                                onCheckedChange = { coroutineScope.launch { dataStore.updateShowHexGrid(it) } },
                                colors = SwitchDefaults.colors(checkedThumbColor = MatrixCyan, checkedTrackColor = Color(0x3300F2FE))
                            )
                        }
                    }
                }
            }

            // 4. PRIVACY CITADEL ZONES
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0x3300F2FE), RoundedCornerShape(14.dp)),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF141419)),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "PRIVACY CITADELS (${citadels.size})",
                                color = MatrixCyan,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                            Icon(imageVector = Icons.Default.Shield, contentDescription = null, tint = MatrixCyan, modifier = Modifier.size(18.dp))
                        }

                        Text(
                            text = "Citadel cloaks mask your exact home or workplace with a stylized security seal.",
                            color = Color.LightGray,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                        )

                        if (citadels.isEmpty()) {
                            Text(
                                text = "No active citadels. Long-press on the map to set a Privacy Citadel Cloak.",
                                color = Color.Gray,
                                fontSize = 11.sp
                            )
                        } else {
                            citadels.forEach { citadel ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(text = citadel.label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        Text(text = "Radius: %.0fm".format(citadel.radiusMeters), color = Color.Gray, fontSize = 10.sp)
                                    }
                                    Switch(
                                        checked = citadel.isCloakActive,
                                        onCheckedChange = { active ->
                                            coroutineScope.launch {
                                                repository.updateCitadel(citadel.copy(isCloakActive = active))
                                            }
                                        },
                                        colors = SwitchDefaults.colors(checkedThumbColor = MatrixCyan)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 5. DANGER ZONE: DATA PURGE
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0x33FF5252), RoundedCornerShape(14.dp)),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1F1414)),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "DANGER ZONE",
                            color = Color(0xFFFF5252),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Permanently reset all unlocked footprint cells, citadels, and relics.",
                            color = Color.LightGray,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                        Button(
                            onClick = { showPurgeDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252), contentColor = Color.White)
                        ) {
                            Icon(imageVector = Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(text = "Reset All Exploration Data", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(80.dp))
            }
        }
    }

    if (showPurgeDialog) {
        AlertDialog(
            onDismissRequest = { showPurgeDialog = false },
            title = { Text(text = "Confirm Full Data Reset", color = Color.White) },
            text = { Text(text = "Are you sure you want to delete all uncovered fog tiles? This action cannot be undone.", color = Color.LightGray) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPurgeDialog = false
                        repository.clearAll()
                        Toast.makeText(context, "All exploration footprints cleared", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text(text = "PURGE ALL", color = Color(0xFFFF5252), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPurgeDialog = false }) {
                    Text(text = "CANCEL", color = Color.White)
                }
            },
            containerColor = Color(0xFF141419)
        )
    }
}
