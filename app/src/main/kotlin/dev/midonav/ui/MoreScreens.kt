package dev.midonav.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Text(tabLabel(uiLanguage, "more"), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.size(16.dp))
        MoreRow(
            icon = Icons.Filled.Favorite, tint = Color(0xFFE5487E),
            title = l(uiLanguage, "Favoriten", "Favorites"),
            subtitle = l(uiLanguage, "Gespeicherte Orte auf diesem Gerät", "Places you saved on this device"),
        ) { onOpen("favorites") }
        MoreRow(
            icon = Icons.Filled.Navigation, tint = MaterialTheme.colorScheme.primary,
            title = l(uiLanguage, "Gespeicherte Routen", "Saved routes"),
            subtitle = l(uiLanguage, "Mehrstopp-Routen lokal gespeichert", "Multi-stop routes stored locally"),
        ) { onOpen("saved") }
        MoreRow(
            icon = Icons.Filled.Refresh, tint = Color(0xFF2E7CF6),
            title = l(uiLanguage, "Updates", "Updates"),
            subtitle = l(uiLanguage, "Software automatisch über WLAN prüfen", "Automatic software checks over Wi-Fi"),
        ) { onOpen("updates") }
        MoreRow(
            icon = Icons.Filled.Timeline, tint = Color(0xFFF2A93B),
            title = l(uiLanguage, "Statistik", "Statistics"),
            subtitle = l(uiLanguage, "Fahrten und Strecken (nur lokal)", "Trips and distances (local only)"),
        ) { onOpen("stats") }
        MoreRow(
            icon = Icons.Filled.Settings, tint = Color(0xFF7A8AA0),
            title = l(uiLanguage, "Einstellungen", "Settings"),
            subtitle = l(uiLanguage, "Sprache, Stimme, Modi und Profile", "Language, voice, modes and profiles"),
        ) { onOpen("settings") }
        MoreRow(
            icon = Icons.Filled.ReportProblem, tint = Color(0xFFFF7A45),
            title = l(uiLanguage, "Problem melden", "Report a problem"),
            subtitle = l(uiLanguage, "Hinweis an OpenStreetMap-Freiwillige senden", "Send a note to OpenStreetMap volunteers"),
        ) { onOpen("report") }

        Spacer(Modifier.size(26.dp))
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    l(uiLanguage, "Über MidoNav", "About MidoNav"),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    "${MapStyles.ATTRIBUTION}\n" +
                        l(
                            uiLanguage,
                            "Open Source (GPL-3.0). Karten-Rendering: MapLibre Native (BSD-2-Clause). Kartendaten: OpenStreetMap (ODbL). Kein Konto, kein Tracking.",
                            "Open source (GPL-3.0). Map rendering: MapLibre Native (BSD-2-Clause). Map data: OpenStreetMap (ODbL). No account, no tracking.",
                        ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.size(20.dp))
    }
}

@Composable
private fun MoreRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Card(
        Modifier.fillMaxWidth().padding(top = 8.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(46.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = tint)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    subtitle, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Page header used by all "Mehr" sub-pages. */
@Composable
private fun PageHeader(title: String, subtitle: String? = null) {
    Text(title, style = MaterialTheme.typography.headlineMedium)
    if (subtitle != null) {
        Spacer(Modifier.size(4.dp))
        Text(
            subtitle, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun modernCard(): RoundedCornerShape = RoundedCornerShape(22.dp)

@Composable
fun FavoritesScreen(vm: AppViewModel) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val favorites by vm.favorites.collectAsState()
    val location by vm.location.collectAsState()
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        PageHeader(l(lang, "Favoriten", "Favorites"))
        Spacer(Modifier.size(12.dp))
        OutlinedButton(
            onClick = { location?.let { vm.addFavorite(l(lang, "Aktueller Standort", "Current location"), it.position, "place") } },
            enabled = location != null,
            shape = RoundedCornerShape(22.dp),
        ) {
            Icon(Icons.Filled.Favorite, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(l(lang, "Aktuellen Standort speichern", "Save current location"))
        }
        if (favorites.isEmpty()) {
            Spacer(Modifier.size(20.dp))
            Text(
                l(lang, "Noch keine Favoriten. Tippe in der Suche aufs Herz.", "No favorites yet. Tap the heart in search."),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        for (fav in favorites) {
            Card(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                shape = modernCard(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(42.dp).clip(CircleShape)
                            .background(Color(0xFFE5487E).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Favorite, contentDescription = null, tint = Color(0xFFE5487E))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(fav.name, style = MaterialTheme.typography.titleSmall)
                        Text("${fav.lat}, ${fav.lon} · ${fav.category}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { vm.removeFavorite(fav) }) {
                        Icon(Icons.Filled.Delete, contentDescription = l(lang, "Löschen", "Delete"))
                    }
                }
            }
        }
    }
}

@Composable
fun SavedRoutesScreen(vm: AppViewModel) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val routes by vm.savedRoutes.collectAsState()
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        PageHeader(l(lang, "Gespeicherte Routen", "Saved routes"))
        if (routes.isEmpty()) {
            Spacer(Modifier.size(16.dp))
            Text(
                l(lang, "Noch keine Routen gespeichert.", "No saved routes yet."),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        for (route in routes) {
            val stops = SavedRoutesRepository.decodeWaypoints(route.waypoints)
            Card(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                shape = modernCard(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(route.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${route.mode} · ${formatKm(route.distanceMeters)} km · ${formatDuration(route.durationSeconds)} · ${stops.size} ${l(lang, "Stopps", "stops")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun UpdatesScreen(vm: AppViewModel) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val context = LocalContext.current
    val softwareUpdate by vm.softwareUpdate.collectAsState()
    val pendingApk by vm.pendingApk.collectAsState()
    val lastCheck by vm.preferences.lastUpdateCheck.collectAsState(initial = 0L)
    val autoSoftware by vm.preferences.autoUpdateSoftware.collectAsState(initial = true)
    val autoMaps by vm.preferences.autoUpdateMaps.collectAsState(initial = true)
    val autoContent by vm.preferences.autoUpdateContent.collectAsState(initial = true)
    val onMobile by vm.preferences.downloadOnMobile.collectAsState(initial = false)

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        PageHeader(
            l(lang, "Updates", "Updates"),
            l(
                lang,
                "Software-Prüfung automatisch über WLAN. APK-Installation immer über den Android-Bestätigungsdialog.",
                "Software checks automatically over Wi-Fi. APK installation always uses Android's confirmation dialog.",
            ),
        )
        if (lastCheck > 0) {
            Spacer(Modifier.size(8.dp))
            Text(
                "${l(lang, "Letzte Prüfung", "Last check")}: ${DateFormat.getDateTimeInstance().format(Date(lastCheck))}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (softwareUpdate != null) {
            Card(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                shape = modernCard(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        l(lang, "Neue Version ${softwareUpdate!!.first} verfügbar", "New version ${softwareUpdate!!.first} available"),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Spacer(Modifier.size(10.dp))
                    Button(onClick = { vm.downloadSoftwareUpdate() }, shape = RoundedCornerShape(22.dp)) {
                        Text(l(lang, "Geprüftes Update laden", "Download verified update"))
                    }
                }
            }
        }
        if (pendingApk != null) {
            Card(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                shape = modernCard(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        l(lang, "Update ${pendingApk!!.second} geladen & geprüft", "Update ${pendingApk!!.second} downloaded & verified"),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Spacer(Modifier.size(10.dp))
                    Button(onClick = { vm.installPendingApk() }, shape = RoundedCornerShape(22.dp)) {
                        Text(l(lang, "Update installieren", "Install update"))
                    }
                }
            }
        }
        Spacer(Modifier.size(16.dp))
        Button(
            onClick = {
                vm.checkForSoftwareUpdateManually()
                UpdateScheduler.checkNow(context)
            },
            shape = RoundedCornerShape(24.dp),
        ) {
            Icon(Icons.Filled.Refresh, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(l(lang, "Jetzt prüfen", "Check now"), fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.size(22.dp))
        Text(l(lang, "Automatische Updates", "Automatic updates"), style = MaterialTheme.typography.titleMedium)
        Card(
            Modifier.fillMaxWidth().padding(top = 10.dp),
            shape = modernCard(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                SettingSwitchRow(l(lang, "Software-Updates", "Software updates"), autoSoftware) { vm.preferences.setAutoUpdateSoftware(it) }
                SettingSwitchRow(l(lang, "Karten-Updates", "Map updates"), autoMaps) { vm.preferences.setAutoUpdateMaps(it) }
                SettingSwitchRow(l(lang, "Inhalts-Updates", "Content updates"), autoContent) { vm.preferences.setAutoUpdateContent(it) }
                SettingSwitchRow(l(lang, "Downloads über Mobilfunk erlauben", "Allow downloads on mobile data"), onMobile) { vm.preferences.setDownloadOnMobile(it) }
            }
        }
    }
}

@Composable
fun StatsScreen(vm: AppViewModel) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val trips by vm.trips.collectAsState()
    val totalDistance by vm.totalDistance.collectAsState()
    val totalDuration by vm.totalDuration.collectAsState()
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        PageHeader(l(lang, "Statistik", "Statistics"), l(lang, "Nur lokal auf diesem Gerät gespeichert.", "Stored locally on this device only."))
        Spacer(Modifier.size(14.dp))
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        ) {
            Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                StatColumn(l(lang, "Fahrten", "Trips"), trips.size.toString())
                StatColumn(l(lang, "Distanz", "Distance"), "${formatKm(totalDistance)} km")
                StatColumn(l(lang, "Zeit", "Time"), formatDuration(totalDuration))
            }
        }
        for (trip in trips.take(20)) {
            Card(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                shape = modernCard(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Text(
                    "${DateFormat.getDateTimeInstance().format(Date(trip.startedAt))} · ${trip.mode} · ${formatKm(trip.distanceMeters)} km · ${formatDuration(trip.durationSeconds)}",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }
        Spacer(Modifier.size(16.dp))
        OutlinedButton(onClick = { vm.clearTrips() }, shape = RoundedCornerShape(22.dp)) {
            Icon(Icons.Filled.Delete, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(l(lang, "Gesamte Statistik löschen", "Delete all statistics"))
        }
    }
}

@Composable
private fun StatColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel) {
    val scope = rememberCoroutineScope()
    val prefs = vm.preferences
    val lang by prefs.uiLanguage.collectAsState(initial = AppLanguage.EN)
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

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        PageHeader(l(lang, "Einstellungen", "Settings"))

        SectionTitle(l(lang, "App-Sprache", "App language"))
        ChipRow(AppLanguage.entries.map { it.displayName }) { index ->
            scope.launch { prefs.setUiLanguage(AppLanguage.entries[index]) }
        }
        Text("${l(lang, "Aktuell", "Current")}: ${lang.displayName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        SectionTitle(l(lang, "Sprachführung (Stimme)", "Voice guidance language"))
        ChipRow(AppLanguage.entries.map { it.displayName }) { index ->
            scope.launch { prefs.setVoiceLanguage(AppLanguage.entries[index]) }
        }
        Text("${l(lang, "Aktuell", "Current")}: ${voiceLanguage.displayName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Spacer(Modifier.size(16.dp))
        Card(
            Modifier.fillMaxWidth(),
            shape = modernCard(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                SettingSwitchRow(l(lang, "Sprachführung aktiv", "Voice guidance"), voiceEnabled) { prefs.setVoiceEnabled(it) }
                SettingSwitchRow("Photon " + l(lang, "Online-Suche (Fallback)", "online search fallback"), onlineSearch) { prefs.setOnlineSearch(it) }
            }
        }
        Spacer(Modifier.size(12.dp))
        Text("${l(lang, "Stimm-Lautstärke", "Voice volume")}: $voiceVolume%", style = MaterialTheme.typography.labelLarge)
        Slider(
            value = voiceVolume.toFloat(),
            onValueChange = { scope.launch { prefs.setVoiceVolume(it.toInt()) } },
            valueRange = 0f..100f,
        )

        SectionTitle(l(lang, "Tag / Nacht", "Day / night"))
        ChipRow(listOf("Auto", l(lang, "Tag", "Day"), l(lang, "Nacht", "Night"))) { index ->
            scope.launch { prefs.setNightMode(listOf("auto", "day", "night")[index]) }
        }
        Text("${l(lang, "Aktuell", "Current")}: $nightMode", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        SectionTitle(l(lang, "Einheit", "Distance unit"))
        ChipRow(listOf("metric", "imperial")) { index ->
            scope.launch { prefs.setDistanceUnit(listOf("metric", "imperial")[index]) }
        }
        Text("${l(lang, "Aktuell", "Current")}: $distanceUnit · ${l(lang, "Kartenstil", "Map style")}: $mapStyle", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        SectionTitle(l(lang, "Profile (ohne Konto)", "Profiles (no account needed)"))
        for (profile in profiles) {
            ProfileRow(vm, profile)
        }
        Spacer(Modifier.size(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = profileName,
                onValueChange = { profileName = it },
                label = { Text(l(lang, "Neuer Profilname", "New profile name")) },
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.weight(1f),
                singleLine = true,
            )
            Button(
                onClick = { if (profileName.isNotBlank()) vm.saveProfile(profileName) },
                shape = RoundedCornerShape(22.dp),
            ) { Text(l(lang, "Aktuelles speichern", "Save current")) }
        }

        SectionTitle(l(lang, "Datenschutz", "Privacy"))
        Text(
            l(
                lang,
                "Kein Konto, kein Tracking, kein eigener Server. Der Standort wird auf dem Gerät verarbeitet. Meldungen gehen nur raus, wenn du sie absendest.",
                "No account, no tracking, no server of our own. Location is processed on-device. Reports are only sent when you submit them.",
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(10.dp))
        OutlinedButton(onClick = { confirmDelete = true }, shape = RoundedCornerShape(22.dp)) {
            Icon(Icons.Filled.Delete, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(l(lang, "Alle persönlichen Daten löschen", "Delete personal data"))
        }
        Text(
            l(lang, "Entfernt Favoriten, Suchverlauf, gespeicherte Routen und Statistik. Heruntergeladene Regionen bleiben.", "Removes favorites, search history, saved routes and statistics. Downloaded regions stay."),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
        Spacer(Modifier.size(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "MidoNav · offline-first · ${MapStyles.ATTRIBUTION}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(24.dp))
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(l(lang, "Persönliche Daten löschen?", "Delete personal data?")) },
            text = {
                Text(l(
                    lang,
                    "Favoriten, Suchverlauf, gespeicherte Routen und Statistik auf diesem Gerät werden endgültig gelöscht.",
                    "Favorites, history, saved routes and statistics on this device will be permanently deleted.",
                ))
            },
            confirmButton = {
                TextButton(onClick = { vm.deletePersonalData(); confirmDelete = false }) {
                    Text(l(lang, "Löschen", "Delete"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(l(lang, "Abbrechen", "Cancel")) }
            },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Spacer(Modifier.size(20.dp))
    Text(text, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.size(8.dp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChipRow(labels: List<String>, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEachIndexed { index, label ->
            AssistChip(onClick = { onSelect(index) }, label = { Text(label) }, shape = RoundedCornerShape(18.dp))
        }
    }
    Spacer(Modifier.size(6.dp))
}

@Composable
private fun ProfileRow(vm: AppViewModel, profile: NavigationProfile) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    Card(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        shape = modernCard(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Star, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(profile.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${profile.mode} · ${l(lang, "Stimme", "voice")} ${if (profile.voiceEnabled) "on" else "off"} · ${profile.voiceLanguage}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { vm.applyProfile(profile) }) { Text(l(lang, "Anwenden", "Apply")) }
            IconButton(onClick = { vm.deleteProfile(profile) }) {
                Icon(Icons.Filled.Delete, contentDescription = l(lang, "Löschen", "Delete"))
            }
        }
    }
}

@Composable
fun ReportScreen(vm: AppViewModel) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val location by vm.location.collectAsState()
    var text by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        PageHeader(
            l(lang, "Problem melden", "Report a problem"),
            l(
                lang,
                "Sendet einen Hinweis an OpenStreetMap-Freiwillige (ohne Konto). Ein Hinweis ist ein Prüfvorschlag, kein verifiziertes Faktum.",
                "Sends a note to OpenStreetMap volunteers (no account needed). A report is a hint for review, not a verified fact.",
            ),
        )
        Spacer(Modifier.size(14.dp))
        Text(
            "${l(lang, "Standort", "Location")}: ${location?.let { "${it.position.latitude}, ${it.position.longitude}" } ?: l(lang, "warte auf GPS …", "waiting for GPS …")}",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.size(10.dp))
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(l(lang, "Problem beschreiben (Baustelle, Sperrung, falsches Schild …)", "Describe the problem (roadworks, closure, wrong sign …)")) },
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth(),
            minLines = 3,
        )
        Spacer(Modifier.size(12.dp))
        Button(
            onClick = {
                val fix = location ?: return@Button
                vm.sendReport(fix.position.latitude, fix.position.longitude, text)
                text = ""
            },
            enabled = location != null && text.trim().length >= 10,
            shape = RoundedCornerShape(24.dp),
        ) { Text(l(lang, "Meldung senden", "Send report"), fontWeight = FontWeight.SemiBold) }
    }
}
