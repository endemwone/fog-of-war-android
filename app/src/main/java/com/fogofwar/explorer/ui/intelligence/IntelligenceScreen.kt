package com.fogofwar.explorer.ui.intelligence

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fogofwar.explorer.data.ExplorationRepository
import com.fogofwar.explorer.data.UnlockedCellEntity
import com.fogofwar.explorer.domain.RankCalculator
import com.fogofwar.explorer.domain.SectorStats
import com.fogofwar.explorer.domain.SectorMetricsCalculator
import com.fogofwar.explorer.ui.theme.MatrixCyan
import com.fogofwar.explorer.ui.theme.NeonEmerald
import com.fogofwar.explorer.ui.theme.OledPitchBlack
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun IntelligenceScreen(
    repository: ExplorationRepository,
    homeBaseLat: Double,
    homeBaseLng: Double,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val unlockedCells by repository.unlockedCells.collectAsState()
    val totalHexes = unlockedCells.size

    val metricsCalculator = remember { SectorMetricsCalculator(repository.spatialIndexer) }
    var sectorStats by remember { mutableStateOf<SectorStats?>(null) }
    var allCells by remember { mutableStateOf<List<UnlockedCellEntity>>(emptyList()) }

    var timeLapseProgress by remember { mutableFloatStateOf(1.0f) }
    var isPlaying by remember { mutableStateOf(false) }

    LaunchedEffect(unlockedCells.size, homeBaseLat, homeBaseLng) {
        sectorStats = metricsCalculator.computeStats(
            homeLat = homeBaseLat,
            homeLng = homeBaseLng,
            unlockedCellIds = unlockedCells
        )
        allCells = repository.getAllPersistedCells()
    }

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            while (isPlaying && timeLapseProgress < 1.0f) {
                delay(100)
                timeLapseProgress = (timeLapseProgress + 0.02f).coerceAtMost(1.0f)
                if (timeLapseProgress >= 1.0f) {
                    isPlaying = false
                }
            }
        }
    }

    val rank = remember(totalHexes) {
        RankCalculator.calculateRankFromHexes(totalHexes)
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
            text = "TACTICAL INTELLIGENCE",
            color = MatrixCyan,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.sp
        )
        Text(
            text = "Exploration ranks, sector ledger & time-lapse",
            color = Color.LightGray,
            fontSize = 12.sp
        )

        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Rank Tier Card
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(rank.badgeColorHex).copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF141419)),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "EXPLORATION TIER: LVL ${rank.level}",
                                    color = Color(rank.badgeColorHex),
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = rank.title,
                                    color = Color.White,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(Color(rank.badgeColorHex).copy(alpha = 0.15f))
                                    .border(1.dp, Color(rank.badgeColorHex), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.EmojiEvents,
                                    contentDescription = null,
                                    tint = Color(rank.badgeColorHex),
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }

                        Text(
                            text = rank.description,
                            color = Color.LightGray,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        LinearProgressIndicator(
                            progress = { rank.progressPercent },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = Color(rank.badgeColorHex),
                            trackColor = Color(0xFF262626)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "%.2f km² cleared".format(totalHexes * 0.015),
                                color = Color.Gray,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = if (rank.nextLevelAreaKm2 != null) {
                                    "Next: %.1f km²".format(rank.nextLevelAreaKm2)
                                } else {
                                    "MAX TIER"
                                },
                                color = Color.Gray,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }

            // Sector Analytics Breakdown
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
                            text = "LOCAL 5KM SECTOR LEDGER",
                            color = MatrixCyan,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            MetricBlock(
                                label = "5KM SECTOR",
                                value = "%.1f%%".format(sectorStats?.sectorExploredPercent ?: 0f)
                            )
                            MetricBlock(
                                label = "LOCAL HEXES",
                                value = "${sectorStats?.homeSectorUnlockedCells ?: 0} / 5,236"
                            )
                            MetricBlock(
                                label = "TOTAL AREA",
                                value = "%.2f km²".format(totalHexes * 0.015)
                            )
                        }
                    }
                }
            }

            // Time-Lapse Chronicle Player
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0x3300E676), RoundedCornerShape(14.dp)),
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
                                text = "HISTORICAL TIME-LAPSE",
                                color = NeonEmerald,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(
                                onClick = {
                                    if (timeLapseProgress >= 1.0f) timeLapseProgress = 0.0f
                                    isPlaying = !isPlaying
                                },
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF202026))
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "Play Time Lapse",
                                    tint = NeonEmerald
                                )
                            }
                        }

                        val visibleCount = if (allCells.isNotEmpty()) {
                            (allCells.size * timeLapseProgress).toInt().coerceIn(0, allCells.size)
                        } else {
                            0
                        }

                        val currentTimestamp = if (allCells.isNotEmpty() && visibleCount > 0) {
                            allCells[(visibleCount - 1).coerceAtMost(allCells.size - 1)].unlockedAtTimestamp
                        } else {
                            System.currentTimeMillis()
                        }

                        val dateStr = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault())
                            .format(Date(currentTimestamp))

                        Text(
                            text = "Historical Snapshot: $dateStr",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 8.dp)
                        )

                        Text(
                            text = "$visibleCount / ${allCells.size} hexes uncovered at this point",
                            color = Color.LightGray,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Slider(
                            value = timeLapseProgress,
                            onValueChange = {
                                isPlaying = false
                                timeLapseProgress = it
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = NeonEmerald,
                                activeTrackColor = NeonEmerald,
                                inactiveTrackColor = Color(0xFF262626)
                            )
                        )
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(80.dp))
            }
        }
    }
}

@Composable
fun MetricBlock(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = label,
            color = Color.Gray,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace
        )
        Text(
            text = value,
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}
