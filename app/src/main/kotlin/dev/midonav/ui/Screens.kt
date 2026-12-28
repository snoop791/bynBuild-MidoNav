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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.midonav.core.model.LatLng
import dev.midonav.offline.RegionCatalogEntry
import dev.midonav.routing.model.RouteStrategy
import dev.midonav.search.PlaceCategory
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- Search

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(vm: AppViewModel) {
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) }
    val results by vm.searchResults.collectAsState()
    val history by vm.history.collectAsState()
    val installed by vm.installedRegions.collectAsState()

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Search", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            if (installed.isEmpty()) "No region downloaded — online search only"
            else "${installed.size} region(s) available offline",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Place, address, postcode…") },
                modifier = Modifier.weight(1f),
                singleLine = true,
            )
            Button(onClick = { vm.search(query, category) }) { Text("Go") }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AssistChip(onClick = { category = null }, label = { Text("All") })
            for (c in PlaceCategory.all) {
                AssistChip(onClick = { category = c }, label = { Text(categoryLabel(c)) })
            }
        }

        if (query.isBlank() && results.isEmpty() && history.isNotEmpty()) {
            Text("Recent searches", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
            for (entry in history.take(10)) {
                Text(entry.query, Modifier.fillMaxWidth().clickable { query = entry.query }.padding(vertical = 6.dp))
            }
            OutlinedButton(onClick = { vm.clearHistory() }, modifier = Modifier.padding(top = 8.dp)) {
                Text("Clear history")
            }
        }

        for (hit in results) {
            Card(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(hit.place.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        if (hit.place.displayAddress.isNotBlank()) {
                            Text(hit.place.displayAddress, style = MaterialTheme.typography.bodySmall)
                        }
                        val meta = listOfNotNull(
                            categoryLabel(hit.place.category),
                            hit.place.operator,
                            hit.distanceMeters?.let { "${formatKm(it)} km" },
                            if (hit.source == "online") "online" else "offline",
                        ).joinToString(" · ")
                        Text(meta, style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = {
                        vm.addFavorite(hit.place.name, hit.place.position, hit.place.category)
                    }) {
                        Icon(Icons.Filled.Favorite, contentDescription = "Save as favorite")
                    }
                }
            }
        }
    }
}

internal fun categoryLabel(category: String): String = when (category) {
    PlaceCategory.FUEL -> "Fuel ⛽"
    PlaceCategory.PARKING -> "Parking 🅿"
    PlaceCategory.CHARGING -> "EV charging 🔌"
    PlaceCategory.RESTAURANT -> "Restaurant 🍽"
    PlaceCategory.CAFE -> "Café ☕"
    PlaceCategory.HOSPITAL -> "Hospital 🏥"
    PlaceCategory.PHARMACY -> "Pharmacy 💊"
    PlaceCategory.HOTEL -> "Hotel 🏨"
    PlaceCategory.STATION -> "Station 🚉"
    PlaceCategory.AIRPORT -> "Airport ✈"
    PlaceCategory.ATTRACTION -> "Attraction ⭐"
    PlaceCategory.SHOP -> "Shop 🛍"
    else -> category
}

// ---------------------------------------------------------------- Route planning

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouteScreen(vm: AppViewModel, onNavigate: () -> Unit) {
    val scope = rememberCoroutineScope()
    val location by vm.location.collectAsState()
    val routes by vm.routes.collectAsState()
    val activeRoute by vm.activeRoute.collectAsState()
    val results by vm.searchResults.collectAsState()
    val avoidTolls by vm.preferences.avoidTolls.collectAsState(initial = false)
    val avoidHighways by vm.preferences.avoidHighways.collectAsState(initial = false)
    val avoidFerries by vm.preferences.avoidFerries.collectAsState(initial = false)
    val preferredMode by vm.preferences.preferredMode.collectAsState(initial = "car")

    var destinationLabel by remember { mutableStateOf("") }
    var destination by remember { mutableStateOf<LatLng?>(null) }
    var searchText by remember { mutableStateOf("") }
    val waypoints = remember { mutableStateListOf<LatLng>() }
    var mode by remember { mutableStateOf(preferredMode) }
    var strategy by remember { mutableStateOf(RouteStrategy.FASTEST) }
    var includeCharging by remember { mutableStateOf(false) }
    var routeName by remember { mutableStateOf("") }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Plan route", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { /* start is the current GPS position */ }) {
                Text("From: " + (location?.let { "GPS ${it.position.latitude}, ${it.position.longitude}" } ?: "no GPS fix"))
            }
        }

        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = searchText,
                onValueChange = { searchText = it },
                label = { Text("Destination") },
                modifier = Modifier.weight(1f),
                singleLine = true,
            )
            Button(onClick = { vm.search(searchText) }) { Text("Find") }
        }
        if (destination != null) {
            Text("To: $destinationLabel", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium)
        }
        for (hit in results.take(5)) {
            Text(
                "• ${hit.place.name} — ${hit.place.displayAddress}",
                Modifier.fillMaxWidth().clickable {
                    destination = hit.place.position
                    destinationLabel = hit.place.name
                }.padding(vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        waypoints.forEachIndexed { index, point ->
            Text("Stop ${index + 1}: ${point.latitude}, ${point.longitude}", style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(
            onClick = { destination?.let { waypoints.add(it) } },
            enabled = destination != null,
            modifier = Modifier.padding(top = 8.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Text(" Add destination as stop")
        }

        Text("Vehicle", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((value, label) in listOf("car" to "Car 🚗", "motorcycle" to "Motorcycle 🏍", "bike" to "Bike 🚲", "foot" to "Walking 🚶", "hiking" to "Hiking 🥾", "transit" to "Transit 🚌")) {
                AssistChip(onClick = { mode = value }, label = { Text(label) })
            }
        }

        Text("Route type", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (s in RouteStrategy.entries) {
                AssistChip(onClick = { strategy = s }, label = { Text(strategyLabel(s)) })
            }
        }

        SettingSwitchRow("Avoid tolls", avoidTolls) { vm.preferences.setAvoidTolls(it) }
        SettingSwitchRow("Avoid highways", avoidHighways) { vm.preferences.setAvoidHighways(it) }
        SettingSwitchRow("Avoid ferries", avoidFerries) { vm.preferences.setAvoidFerries(it) }
        SettingSwitchRow("Insert EV charging stop", includeCharging) { includeCharging = it }
        Text("Selected vehicle: $mode · strategy: ${strategyLabel(strategy)}", style = MaterialTheme.typography.labelSmall)

        val start = location?.position
        val goal = destination
        Button(
            onClick = {
                if (start != null && goal != null) {
                    vm.planRoute(start, waypoints + goal, mode, strategy, includeCharging)
                }
            },
            enabled = start != null && goal != null,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        ) { Text("Calculate route") }

        for (route in routes) {
            val selected = route === activeRoute
            Card(
                Modifier.fillMaxWidth().padding(top = 10.dp).clickable { vm.selectRoute(route) },
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        if (selected) "★ ${formatKm(route.distanceMeters)} km · ${formatDuration(route.durationSeconds)} · ETA ${formatEta(route)}"
                        else "${formatKm(route.distanceMeters)} km · ${formatDuration(route.durationSeconds)} · ETA ${formatEta(route)}",
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        route.instructions.take(4).joinToString(" → ") { it.streetName ?: it.modifier?.name ?: it.type.name },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        if (activeRoute != null) {
            Button(
                onClick = {
                    activeRoute?.let { vm.startNavigation(it, mode) }
                    onNavigate()
                },
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text(" Start navigation")
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = routeName,
                    onValueChange = { routeName = it },
                    label = { Text("Route name") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
                OutlinedButton(onClick = {
                    val pts = listOfNotNull(start, goal).let { listOfNotNull(location?.position) + waypoints + listOfNotNull(goal) }
                    scope.launch { vm.saveCurrentRoute(routeName.ifBlank { destinationLabel }, mode, pts) }
                }) { Text("Save") }
            }
        }
    }
}

private fun strategyLabel(s: RouteStrategy): String = when (s) {
    RouteStrategy.FASTEST -> "Fastest"
    RouteStrategy.SHORTEST -> "Shortest"
    RouteStrategy.AVOID_HIGHWAYS -> "Avoid highways"
    RouteStrategy.AVOID_TOLLS -> "Avoid tolls"
    RouteStrategy.AVOID_FERRIES -> "Avoid ferries"
    RouteStrategy.ECO -> "Eco"
}

// ---------------------------------------------------------------- Offline maps

@Composable
fun OfflineScreen(vm: AppViewModel) {
    var filter by remember { mutableStateOf("") }
    val installed by vm.installedRegions.collectAsState()
    val progress by vm.downloadProgress.collectAsState()
    val installedIds = installed.map { it.regionId }.toSet()
    val entries = vm.catalog().filter {
        filter.isBlank() || it.name.contains(filter, true) || it.country.contains(filter, true)
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Offline maps", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Installed: ${vm.installedBytes() / (1024 * 1024)} MiB · Free: ${vm.freeBytes() / (1024 * 1024)} MiB",
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            "Maps, routing and search data are downloaded per region and verified before use. © OpenStreetMap contributors (ODbL).",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(top = 4.dp),
        )
        OutlinedTextField(
            value = filter,
            onValueChange = { filter = it },
            label = { Text("Search region or country") },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            singleLine = true,
        )
        for (entry in entries) {
            RegionCard(vm, entry, installed.entriesById()[entry.id], progress[entry.id])
        }
    }
}

private fun List<dev.midonav.storage.InstalledRegion>.entriesById(): Map<String, dev.midonav.storage.InstalledRegion> =
    associateBy { it.regionId }

@Composable
private fun RegionCard(
    vm: AppViewModel,
    entry: RegionCatalogEntry,
    installed: dev.midonav.storage.InstalledRegion?,
    fraction: Float?,
) {
    Card(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(entry.name, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${entry.country} · data ${entry.dataDate} · v${entry.version} · ~${entry.sizeMiBEstimate} MiB",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (installed != null) {
                        Text("Installed: v${installed.version}", style = MaterialTheme.typography.labelMedium)
                    }
                    Text(entry.sourcePbfUrl, style = MaterialTheme.typography.labelSmall)
                }
                if (fraction != null) {
                    Icon(Icons.Filled.Star, contentDescription = "Downloading")
                }
            }
            if (fraction != null) {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                Text("Downloading… ${(fraction * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
            } else if (installed == null) {
                Button(onClick = { vm.downloadRegion(entry) }, modifier = Modifier.padding(top = 8.dp)) {
                    Text("Download")
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    val meta = vm.installedMeta(entry.id)
                    val outdated = meta != null && meta.version != entry.version
                    if (outdated) {
                        Button(onClick = { vm.downloadRegion(entry) }) { Text("Update") }
                    }
                    OutlinedButton(onClick = { vm.deleteRegion(entry) }) {
                        Icon(Icons.Filled.Delete, contentDescription = null)
                        Text(" Delete")
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingSwitchRow(title: String, checked: Boolean, onChange: suspend (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title)
        Switch(checked = checked, onCheckedChange = { value -> scope.launch { onChange(value) } })
    }
}
