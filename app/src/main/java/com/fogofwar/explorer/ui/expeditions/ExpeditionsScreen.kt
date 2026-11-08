package com.fogofwar.explorer.ui.expeditions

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLocation
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fogofwar.explorer.data.ExplorationRepository
import com.fogofwar.explorer.data.FogRelicEntity
import com.fogofwar.explorer.domain.ExpeditionEngine
import com.fogofwar.explorer.domain.UnchartedQuest
import com.fogofwar.explorer.ui.theme.MatrixCyan
import com.fogofwar.explorer.ui.theme.NeonEmerald
import com.fogofwar.explorer.ui.theme.OledPitchBlack
import kotlinx.coroutines.launch

@Composable
fun ExpeditionsScreen(
    repository: ExplorationRepository,
    currentLat: Double,
    currentLng: Double,
    onTrackOnMap: (Double, Double) -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val engine = remember { ExpeditionEngine(repository.spatialIndexer) }
    var quests by remember { mutableStateOf<List<UnchartedQuest>>(emptyList()) }
    var relics by remember { mutableStateOf<List<FogRelicEntity>>(emptyList()) }

    fun refreshQuests() {
        coroutineScope.launch {
            val unlocked = repository.unlockedCells.value
            val found = engine.findUnchartedPockets(currentLat, currentLng, unlocked, limit = 5)
            quests = found
        }
    }

    LaunchedEffect(currentLat, currentLng) {
        refreshQuests()
        repository.fogRelics.collect {
            relics = it
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(OledPitchBlack)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "EXPEDITION RADAR",
                    color = MatrixCyan,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "Uncharted corners & discoverable beacons",
                    color = Color.LightGray,
                    fontSize = 12.sp
                )
            }
            IconButton(
                onClick = { refreshQuests() },
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xFF141419))
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh Quests",
                    tint = MatrixCyan
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Radar Banner
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0x3300F2FE), RoundedCornerShape(12.dp)),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF141419)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        listOf(MatrixCyan.copy(alpha = 0.4f), Color.Transparent)
                                    )
                                )
                                .border(1.dp, MatrixCyan, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Explore,
                                contentDescription = null,
                                tint = MatrixCyan,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        Spacer(modifier = Modifier.size(16.dp))

                        Column {
                            Text(
                                text = "PROXIMITY RADAR: 2.5 KM",
                                color = MatrixCyan,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${quests.size} uncharted fog pockets detected nearby",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Quests Section Title
            item {
                Text(
                    text = "ACTIVE RECON TARGETS",
                    color = Color.Gray,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            if (quests.isEmpty()) {
                item {
                    Text(
                        text = "No edge pockets detected within immediate radius. Walk or cycle outward to reveal more territory!",
                        color = Color.LightGray,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                }
            } else {
                items(quests) { quest ->
                    QuestCard(
                        quest = quest,
                        onTrack = { onTrackOnMap(quest.latitude, quest.longitude) },
                        onDropBeacon = {
                            coroutineScope.launch {
                                val relic = engine.convertQuestToRelic(quest)
                                repository.addRelics(listOf(relic))
                            }
                        }
                    )
                }
            }

            // Discovered Relics Section
            if (relics.isNotEmpty()) {
                item {
                    Text(
                        text = "EXPLORATION RELICS (${relics.size})",
                        color = Color.Gray,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 16.dp)
                    )
                }

                items(relics) { relic ->
                    RelicCard(relic = relic)
                }
            }

            item {
                Spacer(modifier = Modifier.height(80.dp))
            }
        }
    }
}

@Composable
fun QuestCard(
    quest: UnchartedQuest,
    onTrack: () -> Unit,
    onDropBeacon: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, Color(0x2200E676), RoundedCornerShape(12.dp)),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF141419)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = quest.title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "+${quest.estimatedRewardXp} XP",
                    color = NeonEmerald,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Navigation,
                    contentDescription = null,
                    tint = MatrixCyan,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.size(4.dp))
                Text(
                    text = "%.0f meters %s".format(quest.distanceMeters, quest.compassBearing),
                    color = Color.LightGray,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                OutlinedButton(
                    onClick = onDropBeacon,
                    modifier = Modifier.height(34.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Yellow)
                ) {
                    Icon(imageVector = Icons.Default.Flag, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.size(4.dp))
                    Text(text = "Pin Beacon", fontSize = 11.sp)
                }

                Spacer(modifier = Modifier.size(8.dp))

                Button(
                    onClick = onTrack,
                    modifier = Modifier.height(34.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MatrixCyan, contentColor = Color.Black)
                ) {
                    Icon(imageVector = Icons.Default.AddLocation, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.size(4.dp))
                    Text(text = "Show on Map", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun RelicCard(relic: FogRelicEntity, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, Color(0x22FFD600), RoundedCornerShape(10.dp)),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF141419)),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = relic.title,
                    color = Color(0xFFFFD600),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Category: ${relic.category}",
                    color = Color.Gray,
                    fontSize = 11.sp
                )
            }
            Text(
                text = if (relic.discoveredAtTimestamp != null) "CLEARED" else "SHROUDED",
                color = if (relic.discoveredAtTimestamp != null) NeonEmerald else Color.LightGray,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
