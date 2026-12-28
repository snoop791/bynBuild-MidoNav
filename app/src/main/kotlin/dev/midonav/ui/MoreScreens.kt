package dev.midonav.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.midonav.core.locale.AppLanguage
import dev.midonav.maps.MapStyles
import dev.midonav.settings.NavigationProfile
import dev.midonav.storage.SavedRoutesRepository
import dev.midonav.updates.UpdateScheduler
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun MoreScreen(uiLanguage: AppLanguage, onOpen: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(tabLabel(uiLanguage, "more"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        MoreRow("Favorites", "Places you saved on this device") { onOpen("favorites") }
        MoreRow("Saved routes", "Multi-stop routes stored locally") { onOpen("saved") }
        MoreRow("Updates", "Software, maps and content — automatic over Wi-Fi") { onOpen("updates") }
        MoreRow("Statistics", "Trips and distances (local only)") { onOpen("stats") }
        Text("Traffic", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
        Text(
            "No live traffic feed is connected in this build. MidoNav never invents congestion data; " +
                "when a licensed traffic source is configured it will appear here (see documentation).",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )
        MoreRow("Settings", "Language, voice, modes and profiles") { onOpen("settings") }
        MoreRow("Report a problem", "Send a note to OpenStreetMap volunteers") { onOpen("report") }
        Text("Licenses & attribution", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 20.dp))
        Text(
            "${MapStyles.ATTRIBUTION}\n" +
                "MidoNav is open source (GPL-3.0). Map rendering: MapLibre Native (BSD-2-Clause). " +
                "Routing data comes from OpenStreetMap under the ODbL.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun MoreRow(title: String, subtitle: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(top = 10.dp).clickable(onClick = onClick)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Star, contentDescription = null)
            Column(Modifier.padding(start = 12.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun FavoritesScreen(vm: AppViewModel) {
    val favorites by vm.favorites.collectAsState()
    val location by vm.location.collectAsState()
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Favorites", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        OutlinedButton(
            onClick = { location?.let { vm.addFavorite("Current location", it.position, "place") } },
            enabled = location != null,
            modifier = Modifier.padding(top = 12.dp),
        ) {
            Icon(Icons.Filled.Favorite, contentDescription = null)
            Text(" Save current location")
        }
        if (favorites.isEmpty()) {
            Text("No favorites yet.", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.bodyMedium)
        }
        for (fav in favorites) {
            Card(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(fav.name, fontWeight = FontWeight.SemiBold)
                        Text("${fav.lat}, ${fav.lon} · ${fav.category}", style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { vm.removeFavorite(fav) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete")
                    }
                }
            }
        }
    }
}

@Composable
fun SavedRoutesScreen(vm: AppViewModel) {
    val routes by vm.savedRoutes.collectAsState()
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Saved routes", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (routes.isEmpty()) Text("No saved routes yet.", Modifier.padding(top = 16.dp))
        for (route in routes) {
            val stops = SavedRoutesRepository.decodeWaypoints(route.waypoints)
            Card(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(route.name, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${route.mode} · ${formatKm(route.distanceMeters)} km · ${formatDuration(route.durationSeconds)} · ${stops.size} stops",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
fun UpdatesScreen(vm: AppViewModel) {
    val context = LocalContext.current
    val softwareUpdate by vm.softwareUpdate.collectAsState()
    val pendingApk by vm.pendingApk.collectAsState()
    val lastCheck by vm.preferences.lastUpdateCheck.collectAsState(initial = 0L)
    val autoSoftware by vm.preferences.autoUpdateSoftware.collectAsState(initial = true)
    val autoMaps by vm.preferences.autoUpdateMaps.collectAsState(initial = true)
    val autoContent by vm.preferences.autoUpdateContent.collectAsState(initial = true)
    val onMobile by vm.preferences.downloadOnMobile.collectAsState(initial = false)

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Updates", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "MidoNav checks for software, map and content updates automatically when online (Wi-Fi preferred). " +
                "Downloads are checksum-verified; APK installation always uses Android's confirmation dialog.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (lastCheck > 0) {
            Text("Last check: ${DateFormat.getDateTimeInstance().format(Date(lastCheck))}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
        }
        if (softwareUpdate != null) {
            Card(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("New version ${softwareUpdate!!.first} available", fontWeight = FontWeight.SemiBold)
                    Button(onClick = { vm.downloadSoftwareUpdate() }, modifier = Modifier.padding(top = 8.dp)) {
                        Text("Download verified update")
                    }
                }
            }
        }
        if (pendingApk != null) {
            Card(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Update ${pendingApk!!.second} downloaded & verified", fontWeight = FontWeight.SemiBold)
                    Button(onClick = { vm.installPendingApk() }, modifier = Modifier.padding(top = 8.dp)) {
                        Text("Install update")
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 16.dp)) {
            Button(onClick = {
                vm.checkForSoftwareUpdateManually()
                UpdateScheduler.checkNow(context)
            }) {
                Icon(Icons.Filled.Refresh, contentDescription = null)
                Text(" Check now")
            }
        }
        Text("Automatic updates", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 20.dp))
        SettingSwitchRow("Software updates", autoSoftware) { vm.preferences.setAutoUpdateSoftware(it) }
        SettingSwitchRow("Map updates", autoMaps) { vm.preferences.setAutoUpdateMaps(it) }
        SettingSwitchRow("Content updates", autoContent) { vm.preferences.setAutoUpdateContent(it) }
        SettingSwitchRow("Allow downloads on mobile data", onMobile) { vm.preferences.setDownloadOnMobile(it) }
        Text(
            "Previous map versions stay available until a newer, verified pack replaces them atomically.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
fun StatsScreen(vm: AppViewModel) {
    val trips by vm.trips.collectAsState()
    val totalDistance by vm.totalDistance.collectAsState()
    val totalDuration by vm.totalDuration.collectAsState()
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Statistics", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Stored locally on this device only.", style = MaterialTheme.typography.bodySmall)
        Card(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Column(Modifier.padding(14.dp)) {
                Text("Trips: ${trips.size}", fontWeight = FontWeight.SemiBold)
                Text("Total distance: ${formatKm(totalDistance)} km")
                Text("Total time: ${formatDuration(totalDuration)}")
            }
        }
        for (trip in trips.take(20)) {
            Text(
                "${DateFormat.getDateTimeInstance().format(Date(trip.startedAt))} · ${trip.mode} · ${formatKm(trip.distanceMeters)} km · ${formatDuration(trip.durationSeconds)}",
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        OutlinedButton(onClick = { vm.clearTrips() }, modifier = Modifier.padding(top = 16.dp)) {
            Icon(Icons.Filled.Delete, contentDescription = null)
            Text(" Delete all statistics")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel) {
    val scope = rememberCoroutineScope()
    val prefs = vm.preferences
    val uiLanguage by prefs.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val voiceLanguage by prefs.voiceLanguage.collectAsState(initial = AppLanguage.EN)
    val nightMode by prefs.nightMode.collectAsState(initial = "auto")
    val voiceEnabled by prefs.voiceEnabled.collectAsState(initial = true)
    val onlineSearch by prefs.onlineSearch.collectAsState(initial = true)
    val voiceVolume by prefs.voiceVolume.collectAsState(initial = 80)
    val mapStyle by prefs.mapStyle.collectAsState(initial = "default")
    val distanceUnit by prefs.distanceUnit.collectAsState(initial = "metric")
    val profiles by vm.profiles.collectAsState()
    var profileName by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        Text("App language", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (lang in AppLanguage.entries) {
                AssistChip(onClick = { scope.launch { prefs.setUiLanguage(lang) } }, label = { Text(lang.displayName) })
            }
        }
        Text("Current: ${uiLanguage.displayName}", style = MaterialTheme.typography.labelSmall)

        Text("Voice language", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (lang in AppLanguage.entries) {
                AssistChip(onClick = { scope.launch { prefs.setVoiceLanguage(lang) } }, label = { Text(lang.displayName) })
            }
        }
        Text("Current: ${voiceLanguage.displayName}", style = MaterialTheme.typography.labelSmall)

        SettingSwitchRow("Voice guidance", voiceEnabled) { prefs.setVoiceEnabled(it) }
        SettingSwitchRow("Online search fallback (Photon)", onlineSearch) { prefs.setOnlineSearch(it) }
        Text("Voice volume: $voiceVolume%", style = MaterialTheme.typography.labelMedium)
        Slider(
            value = voiceVolume.toFloat(),
            onValueChange = { scope.launch { prefs.setVoiceVolume(it.toInt()) } },
            valueRange = 0f..100f,
        )

        Text("Day / night", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((value, label) in listOf("auto" to "Auto", "day" to "Day", "night" to "Night")) {
                AssistChip(onClick = { scope.launch { prefs.setNightMode(value) } }, label = { Text(label) })
            }
        }
        Text("Current: $nightMode", style = MaterialTheme.typography.labelSmall)

        Text("Distance unit", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (unit in listOf("metric", "imperial")) {
                AssistChip(onClick = { scope.launch { prefs.setDistanceUnit(unit) } }, label = { Text(unit) })
            }
        }
        Text("Current: $distanceUnit · Map style: $mapStyle", style = MaterialTheme.typography.labelSmall)

        Text("Profiles (no account needed)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 20.dp))
        for (profile in profiles) {
            ProfileRow(vm, profile)
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = profileName,
                onValueChange = { profileName = it },
                label = { Text("New profile name") },
                modifier = Modifier.weight(1f),
                singleLine = true,
            )
            Button(onClick = { if (profileName.isNotBlank()) vm.saveProfile(profileName) }) { Text("Save current") }
        }

        Text("Privacy", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 24.dp))
        Text(
            "No account, no tracking, no server. Location is processed on-device. Reports are only sent when you submit them.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.padding(top = 10.dp)) {
            Icon(Icons.Filled.Delete, contentDescription = null)
            Text(" Delete personal data")
        }
        Text(
            "Removes favorites, search history, saved routes and statistics. Downloaded regions stay.",
            style = MaterialTheme.typography.labelSmall,
        )
        Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.padding(top = 16.dp))
        Text(
            "MidoNav · offline-first navigation with OpenStreetMap data (ODbL). ${MapStyles.ATTRIBUTION}",
            style = MaterialTheme.typography.bodySmall,
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete personal data?") },
            text = { Text("Favorites, history, saved routes and statistics on this device will be permanently deleted.") },
            confirmButton = {
                TextButton(onClick = { vm.deletePersonalData(); confirmDelete = false }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ProfileRow(vm: AppViewModel, profile: NavigationProfile) {
    Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(profile.name, fontWeight = FontWeight.SemiBold)
                Text(
                    "${profile.mode} · voice ${if (profile.voiceEnabled) "on" else "off"} · ${profile.voiceLanguage}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(onClick = { vm.applyProfile(profile) }) { Text("Apply") }
            IconButton(onClick = { vm.deleteProfile(profile) }) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete profile")
            }
        }
    }
}

@Composable
fun ReportScreen(vm: AppViewModel) {
    val location by vm.location.collectAsState()
    var text by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Report a problem", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Sends a note to OpenStreetMap volunteers (no account needed). A report is a hint for review, " +
                "not a confirmed fact, and is never shown as verified traffic data.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            "Location: ${location?.let { "${it.position.latitude}, ${it.position.longitude}" } ?: "waiting for GPS…"}",
            modifier = Modifier.padding(top = 12.dp),
        )
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Describe the problem (roadworks, closure, wrong sign…)") },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            minLines = 3,
        )
        Button(
            onClick = {
                val fix = location ?: return@Button
                vm.sendReport(fix.position.latitude, fix.position.longitude, text)
                text = ""
            },
            enabled = location != null && text.trim().length >= 10,
            modifier = Modifier.padding(top = 12.dp),
        ) { Text("Send report") }
    }
}
