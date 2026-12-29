package dev.midonav.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Hiking
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.midonav.core.locale.AppLanguage
import dev.midonav.core.model.LatLng
import dev.midonav.offline.RegionCatalogEntry
import dev.midonav.routing.model.RouteStrategy
import dev.midonav.search.PlaceCategory
import dev.midonav.search.SearchHit
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.HorizontalDivider
import android.speech.RecognizerIntent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Added for live suggestions, GPS-state handling and the sticky route CTA.
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import java.util.Locale

// ------------------------------------------------------------------ Search

@Composable
fun SearchScreen(
    vm: AppViewModel,
    initialCategory: String? = null,
    nonce: Int = 0,
    onOpenRoute: () -> Unit = {},
    onBack: () -> Unit = {},
    onOpenFavorites: () -> Unit = {},
) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(initialCategory) }
    val results by vm.searchResults.collectAsState()
    val history by vm.history.collectAsState()
    val installed by vm.installedRegions.collectAsState()
    val location by vm.location.collectAsState()
    val hasOfflinePlaces = remember(installed) {
        // Places either exist already or can be built from the downloaded tiles.
        vm.regionManager.installedMetas().any {
            vm.regionManager.placesFile(it.regionId) != null || vm.regionManager.tilesFile(it.regionId) != null
        }
    }

    LaunchedEffect(nonce) {
        if (initialCategory != null) category = initialCategory
    }

    val searchBusy by vm.searchBusy.collectAsState()
    val homePlace by vm.homePlace.collectAsState()
    val workPlace by vm.workPlace.collectAsState()

    fun onHitChosen(hit: SearchHit) {
        val pending = vm.pendingHomeWork.value
        if (pending != null) {
            vm.saveHomeWork(pending, hit.place.position, hit.place.fullLabel)
        } else {
            vm.setRouteDestination(hit.place.position, hit.place.fullLabel)
            onOpenRoute()
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!text.isNullOrBlank()) {
            query = text
            vm.search(text, category)
        }
    }
    fun startVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PROMPT, l(lang, "Ziel eingeben …", "Enter destination …"))
        }
        runCatching { voiceLauncher.launch(intent) }
            .onFailure { vm.showMessage(l(lang, "Spracheingabe nicht verfügbar", "Voice input not available")) }
    }

    // Live suggestions while typing (debounced); also works online on mobile data.
    LaunchedEffect(query, category) {
        val q = query.trim()
        if (q.length >= 2) {
            delay(350)
            if (query.trim() == q) vm.search(q, category)
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Spacer(Modifier.size(2.dp))
        Text(
            when {
                installed.isNotEmpty() && hasOfflinePlaces -> l(
                    lang,
                    "${installed.size} Offline-Region(en) verfügbar — Suche funktioniert auch ohne Netz.",
                    "${installed.size} offline region(s) available — search also works offline.",
                )
                installed.isNotEmpty() -> l(
                    lang,
                    "Karte offline geladen — Suche und Routing laufen online (für volle Offline-Suche Umgebung laden).",
                    "Map downloaded for offline view — search and routing use online services (download surroundings for full offline search).",
                )
                location != null -> l(lang, "Online-Suche in deiner Nähe aktiv.", "Online search near you is active.")
                else -> l(lang, "Warte auf GPS-Position …", "Waiting for GPS position …")
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.size(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(l(lang, "Ziel eingeben …", "Enter destination …")) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotBlank()) {
                        IconButton(onClick = { query = ""; vm.clearSearchResults() }) {
                            Icon(Icons.Filled.Close, contentDescription = l(lang, "Leeren", "Clear"))
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { vm.search(query.trim(), category) }),
                shape = RoundedCornerShape(28.dp),
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                ),
            )
            IconButton(onClick = { startVoiceSearch() }) {
                Icon(Icons.Filled.Mic, contentDescription = l(lang, "Spracheingabe", "Voice input"))
            }
            Button(
                onClick = { vm.search(query, category) },
                shape = CircleShape,
                modifier = Modifier.size(52.dp),
                contentPadding = PaddingValues(0.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = l(lang, "Suchen", "Search"),
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        // Category quick tiles + home/work shortcuts
        Spacer(Modifier.size(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SearchSquareTile(
                Icons.Filled.Favorite, l(lang, "Favoriten", "Favorites"), Modifier.weight(1f),
            ) { onOpenFavorites() }
            SearchSquareTile(
                Icons.Filled.LocalParking, l(lang, "Parken", "Parking"), Modifier.weight(1f),
                selected = category == PlaceCategory.PARKING,
            ) {
                category = PlaceCategory.PARKING
                vm.searchNearbyCategory(PlaceCategory.PARKING)
            }
            SearchSquareTile(
                Icons.Filled.LocalGasStation, l(lang, "Tanken", "Fuel"), Modifier.weight(1f),
                selected = category == PlaceCategory.FUEL,
            ) {
                category = PlaceCategory.FUEL
                vm.searchNearbyCategory(PlaceCategory.FUEL)
            }
            SearchSquareTile(
                Icons.Filled.EvStation, l(lang, "Laden", "Charging"), Modifier.weight(1f),
                selected = category == PlaceCategory.CHARGING,
            ) {
                category = PlaceCategory.CHARGING
                vm.searchNearbyCategory(PlaceCategory.CHARGING)
            }
            SearchSquareTile(
                Icons.Filled.Apps, l(lang, "Alle", "All"), Modifier.weight(1f),
                selected = category == null,
            ) { category = null }
        }

        Spacer(Modifier.size(14.dp))
        HomeWorkRow(
            icon = Icons.Filled.Home,
            title = homePlace?.second?.takeIf { it.isNotBlank() }
                ?: l(lang, "Heimatadresse festlegen", "Set home address"),
            subtitle = if (homePlace != null) {
                l(lang, "Route nach Hause", "Route home")
            } else {
                l(lang, "Schnellste Route abrufen", "Get the fastest route")
            },
        ) {
            val home = homePlace
            if (home != null) {
                vm.setRouteDestination(home.first, home.second.ifBlank { l(lang, "Zuhause", "Home") })
                onOpenRoute()
            } else {
                vm.setPendingHomeWork("home")
            }
        }
        HomeWorkRow(
            icon = Icons.Filled.Work,
            title = workPlace?.second?.takeIf { it.isNotBlank() }
                ?: l(lang, "Firmenadresse festlegen", "Set work address"),
            subtitle = if (workPlace != null) {
                l(lang, "Route zur Arbeit", "Route to work")
            } else {
                l(lang, "Täglich entspannt pendeln", "Commute relaxed every day")
            },
        ) {
            val work = workPlace
            if (work != null) {
                vm.setRouteDestination(work.first, work.second.ifBlank { l(lang, "Arbeit", "Work") })
                onOpenRoute()
            } else {
                vm.setPendingHomeWork("work")
            }
        }

        if (searchBusy) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 12.dp),
            ) {
                CircularProgressIndicator(Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    l(lang, "Suche läuft …", "Searching …"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (results.isEmpty()) {
            if (query.isBlank() && category == null && history.isNotEmpty()) {
                Spacer(Modifier.size(22.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(l(lang, "Zuletzt gesucht", "Recent searches"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { vm.clearHistory() }) {
                        Text(l(lang, "Leeren", "Clear"))
                    }
                }
                for (entry in history.take(10)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { query = entry.query; vm.search(entry.query, category) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.History, contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(entry.query, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            } else if (query.isNotBlank() && !searchBusy) {
                Spacer(Modifier.size(28.dp))
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        Icons.Filled.SearchOff, contentDescription = null,
                        Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.outline,
                    )
                    Spacer(Modifier.size(10.dp))
                    Text(
                        l(lang, "Keine Ergebnisse — oder gerade kein Netz für die Online-Suche.", "No results — or no connection for online search right now."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (results.isEmpty() && query.isBlank() && history.isEmpty() && !searchBusy) {
            Spacer(Modifier.size(18.dp))
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        Icons.Filled.Info, contentDescription = null,
                        Modifier.size(44.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        l(lang, "Erkundung beginnen", "Start exploring"),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(
                        l(
                            lang,
                            "Deine letzten Suchanfragen werden hier angezeigt, damit du leicht darauf zugreifen kannst.",
                            "Your recent searches will appear here so you can reach them easily.",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }

        for (hit in results) {
            Card(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clickable { onHitChosen(hit) },
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(46.dp).clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            categoryIcon(hit.place.category), contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(hit.place.name, style = MaterialTheme.typography.titleSmall)
                        if (hit.place.displayAddress.isNotBlank()) {
                            Text(
                                hit.place.displayAddress,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val meta = listOfNotNull(
                            categoryLabel(lang, hit.place.category),
                            hit.place.operator,
                            hit.distanceMeters?.let { "${formatKm(it)} km" },
                            if (hit.source == "online") "online" else l(lang, "offline", "offline"),
                        ).joinToString(" · ")
                        Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = {
                        vm.addFavorite(hit.place.name, hit.place.position, hit.place.category)
                    }) {
                        Icon(Icons.Filled.Favorite, contentDescription = l(lang, "Favorit speichern", "Save favorite"))
                    }
                    IconButton(onClick = { onHitChosen(hit) }) {
                        Icon(
                            Icons.Filled.Directions, contentDescription = l(lang, "Route dorthin", "Route here"),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.size(24.dp))
    }
}

@Composable
private fun SearchSquareTile(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    Column(
        modifier.clickable(onClick = onClick).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(20.dp))
                .background(
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon, contentDescription = null, modifier = Modifier.size(30.dp),
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.size(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun HomeWorkRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(30.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
}

private fun categoryIcon(category: String): ImageVector = when (category) {
    PlaceCategory.FUEL -> Icons.Filled.LocalGasStation
    PlaceCategory.PARKING -> Icons.Filled.LocalParking
    PlaceCategory.CHARGING -> Icons.Filled.EvStation
    PlaceCategory.RESTAURANT -> Icons.Filled.Restaurant
    PlaceCategory.CAFE -> Icons.Filled.LocalCafe
    PlaceCategory.HOTEL -> Icons.Filled.Hotel
    PlaceCategory.STATION -> Icons.Filled.Train
    PlaceCategory.SHOP -> Icons.Filled.ShoppingBag
    else -> Icons.Filled.Search
}

internal fun categoryLabel(lang: AppLanguage, category: String): String = l(
    lang,
    when (category) {
        PlaceCategory.FUEL -> "Tanken"
        PlaceCategory.PARKING -> "Parken"
        PlaceCategory.CHARGING -> "Ladestation"
        PlaceCategory.RESTAURANT -> "Restaurant"
        PlaceCategory.CAFE -> "Café"
        PlaceCategory.HOSPITAL -> "Krankenhaus"
        PlaceCategory.PHARMACY -> "Apotheke"
        PlaceCategory.HOTEL -> "Hotel"
        PlaceCategory.STATION -> "Bahnhof"
        PlaceCategory.AIRPORT -> "Flughafen"
        PlaceCategory.ATTRACTION -> "Sehenswürdigkeit"
        PlaceCategory.SHOP -> "Shop"
        PlaceCategory.ADDRESS -> "Adresse"
        else -> "Ort"
    },
    when (category) {
        PlaceCategory.FUEL -> "Fuel"
        PlaceCategory.PARKING -> "Parking"
        PlaceCategory.CHARGING -> "EV charging"
        PlaceCategory.RESTAURANT -> "Restaurant"
        PlaceCategory.CAFE -> "Café"
        PlaceCategory.HOSPITAL -> "Hospital"
        PlaceCategory.PHARMACY -> "Pharmacy"
        PlaceCategory.HOTEL -> "Hotel"
        PlaceCategory.STATION -> "Station"
        PlaceCategory.AIRPORT -> "Airport"
        PlaceCategory.ATTRACTION -> "Attraction"
        PlaceCategory.SHOP -> "Shop"
        PlaceCategory.ADDRESS -> "Address"
        else -> "Place"
    },
)

// ------------------------------------------------------------ Route planning

private data class ModeOption(val value: String, val icon: ImageVector, val de: String, val en: String)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RouteScreen(vm: AppViewModel, onNavigate: () -> Unit) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val scope = rememberCoroutineScope()
    val location by vm.location.collectAsState()
    val routes by vm.routes.collectAsState()
    val activeRoute by vm.activeRoute.collectAsState()
    val results by vm.searchResults.collectAsState()
    val routingBusy by vm.routingBusy.collectAsState()
    val searchBusy by vm.searchBusy.collectAsState()
    val context = LocalContext.current

    // GPS prerequisite state (no permission / location off / still searching),
    // refreshed whenever the screen resumes so returning from Settings updates it.
    var prereqTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) prereqTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { prereqTick++ }
    val hasLocationPermission = remember(prereqTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }
    val gpsEnabled = remember(prereqTick) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lm?.isLocationEnabled == true
        } else {
            lm?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true ||
                lm?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true
        }
    }
    val handover by vm.routeDestination.collectAsState()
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
    val start = location?.position
    val goal = destination

    LaunchedEffect(handover) {
        val (point, label) = handover ?: return@LaunchedEffect
        destination = point
        destinationLabel = label
        searchText = label
        vm.clearRouteDestination()
    }

    // Live suggestions while typing (debounced; skipped once a goal is picked).
    LaunchedEffect(searchText) {
        val q = searchText.trim()
        if (destination == null) {
            if (q.length >= 2) {
                delay(400)
                if (searchText.trim() == q && destination == null) vm.search(q)
            } else if (q.isEmpty()) {
                vm.clearSearchResults()
            }
        }
    }

    val modes = listOf(
        ModeOption("car", Icons.Filled.DirectionsCar, "Auto", "Car"),
        ModeOption("motorcycle", Icons.Filled.TwoWheeler, "Motorrad", "Motorcycle"),
        ModeOption("bike", Icons.AutoMirrored.Filled.DirectionsBike, "Fahrrad", "Bike"),
        ModeOption("foot", Icons.AutoMirrored.Filled.DirectionsWalk, "Zu Fuß", "Walking"),
        ModeOption("hiking", Icons.Filled.Hiking, "Wandern", "Hiking"),
        ModeOption("transit", Icons.Filled.DirectionsBus, "ÖPNV (Auto)", "Transit (car)"),
    )

    Column(Modifier.fillMaxSize()) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Text(l(lang, "Route planen", "Plan route"), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.size(16.dp))

        // From / To card with connecting dots
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(12.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(l(lang, "Start", "From"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            location?.let { "${l(lang, "Aktueller Standort", "Current location")} (${formatCoords(it.position)})" }
                                ?: l(lang, "Standort wird gesucht … (GPS aktivieren)", "Waiting for GPS … (enable location)"),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Spacer(Modifier.size(8.dp))
                Box(Modifier.padding(start = 5.dp)) {
                    Box(
                        Modifier
                            .width(2.dp)
                            .size(width = 2.dp, height = 22.dp)
                            .background(MaterialTheme.colorScheme.outline),
                    )
                }
                Spacer(Modifier.size(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(12.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(l(lang, "Ziel", "To"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            destinationLabel.ifBlank { l(lang, "Ziel unten suchen und antippen", "Search below and tap a result") },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.size(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = searchText,
                onValueChange = { searchText = it },
                placeholder = { Text(l(lang, "Zieladresse suchen …", "Search destination …")) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchText.isNotBlank()) {
                        IconButton(onClick = {
                            searchText = ""
                            destination = null
                            destinationLabel = ""
                            vm.clearSearchResults()
                        }) {
                            Icon(Icons.Filled.Close, contentDescription = l(lang, "Leeren", "Clear"))
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { vm.search(searchText.trim()) }),
                shape = RoundedCornerShape(28.dp),
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                ),
            )
            Button(onClick = { vm.search(searchText) }, shape = RoundedCornerShape(28.dp)) {
                Text(l(lang, "Finden", "Find"), fontWeight = FontWeight.SemiBold)
            }
        }
        for (hit in results.take(8)) {
            val selectedHit = destination == hit.place.position
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        destination = hit.place.position
                        destinationLabel = hit.place.fullLabel
                        searchText = hit.place.fullLabel
                    }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Search, contentDescription = null,
                    tint = if (selectedHit) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(hit.place.fullLabel, style = MaterialTheme.typography.bodyMedium)
                    val meta = listOfNotNull(
                        hit.distanceMeters?.let { "${formatKm(it)} km" },
                        if (hit.source == "online") "online" else l(lang, "offline", "offline"),
                    ).joinToString(" · ")
                    Text(
                        meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (selectedHit) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (searchBusy) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 6.dp),
            ) {
                CircularProgressIndicator(Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    l(lang, "Suche läuft …", "Searching …"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (destination == null && searchText.trim().length >= 2 && results.isEmpty()) {
            Text(
                l(lang, "Keine Treffer — Schreibweise prüfen oder Internetverbindung.", "No results — check spelling or connection."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        waypoints.forEachIndexed { index, point ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 4.dp),
            ) {
                Text(
                    "${l(lang, "Zwischenstopp", "Stop")} ${index + 1}: ${formatCoords(point)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { waypoints.removeAt(index) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = l(lang, "Zwischenstopp entfernen", "Remove stop"))
                }
            }
        }
        OutlinedButton(
            onClick = {
                destination?.let {
                    waypoints.add(it)
                    destination = null
                    destinationLabel = ""
                    searchText = ""
                    vm.clearSearchResults()
                }
            },
            enabled = destination != null,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(l(lang, "Ziel als Zwischenstopp merken", "Add destination as stop"))
        }

        // Vehicle picker
        Spacer(Modifier.size(20.dp))
        Text(l(lang, "Fahrzeug", "Vehicle"), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.size(10.dp))
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (option in modes) {
                val selected = mode == option.value
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.clickable {
                        mode = option.value
                        scope.launch { vm.preferences.setPreferredMode(option.value) }
                    },
                ) {
                    Column(
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            option.icon, contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.size(4.dp))
                        Text(
                            l(lang, option.de, option.en),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.size(18.dp))
        Text(l(lang, "Routenart", "Route type"), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.size(8.dp))
        // Only optimization strategies here; avoid-highway/toll/ferry live in the
        // switches below (same flags, one clear place only).
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (s in listOf(RouteStrategy.FASTEST, RouteStrategy.SHORTEST, RouteStrategy.ECO)) {
                FilterChip(
                    selected = strategy == s,
                    onClick = { strategy = s },
                    label = { Text(strategyLabel(lang, s)) },
                    shape = RoundedCornerShape(20.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                )
            }
        }

        Spacer(Modifier.size(18.dp))
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                SettingSwitchRow(l(lang, "Mautstraßen vermeiden", "Avoid tolls"), avoidTolls) { vm.preferences.setAvoidTolls(it) }
                SettingSwitchRow(l(lang, "Autobahnen vermeiden", "Avoid highways"), avoidHighways) { vm.preferences.setAvoidHighways(it) }
                SettingSwitchRow(l(lang, "Fähren vermeiden", "Avoid ferries"), avoidFerries) { vm.preferences.setAvoidFerries(it) }
                SettingSwitchRow(l(lang, "Ladestopp einfügen (E-Auto)", "Insert EV charging stop"), includeCharging) { includeCharging = it }
            }
        }

        Spacer(Modifier.size(18.dp))

        for (route in routes) {
            val selected = route === activeRoute
            Card(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .border(
                        width = if (selected) 2.dp else 0.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        shape = RoundedCornerShape(24.dp),
                    )
                    .clickable { vm.selectRoute(route) },
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selected) {
                            Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            "${formatDuration(route.durationSeconds)} · ${formatKm(route.distanceMeters)} km · ETA ${formatEta(route)}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    Spacer(Modifier.size(4.dp))
                    Text(
                        route.instructions.take(4).joinToString(" → ") { it.streetName ?: it.modifier?.name ?: it.type.name },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (activeRoute != null) {
            Spacer(Modifier.size(14.dp))
            Button(
                onClick = {
                    activeRoute?.let { vm.startNavigation(it, mode) }
                    onNavigate()
                },
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(l(lang, "Navigation starten", "Start navigation"), style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.size(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = routeName,
                    onValueChange = { routeName = it },
                    label = { Text(l(lang, "Routenname", "Route name")) },
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
                OutlinedButton(
                    onClick = {
                        val pts = listOfNotNull(location?.position) + waypoints + listOfNotNull(goal)
                        scope.launch { vm.saveCurrentRoute(routeName.ifBlank { destinationLabel }, mode, pts) }
                    },
                    shape = RoundedCornerShape(24.dp),
                ) { Text(l(lang, "Speichern", "Save")) }
            }
        }
        Spacer(Modifier.size(28.dp))
    }

    // Sticky bottom bar: the calculate button is always visible and explains
    // exactly what is missing (permission / GPS off / no destination yet).
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
            when {
                routingBusy -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        l(lang, "Route wird berechnet …", "Calculating route …"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                start == null && !hasLocationPermission -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        l(lang, "Standortfreigabe fehlt für die Routenplanung.", "Location permission is needed for routing."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        permissionLauncher.launch(
                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                        )
                    }) { Text(l(lang, "Erlauben", "Allow")) }
                }
                start == null && !gpsEnabled -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        l(lang, "GPS ist ausgeschaltet.", "GPS is turned off."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    }) { Text(l(lang, "GPS an", "Turn GPS on")) }
                }
                start == null -> Text(
                    l(lang, "GPS wird gesucht … (GPS aktivieren)", "Waiting for GPS … (enable location)"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                goal == null -> Text(
                    l(lang, "Wähle ein Ziel aus den Vorschlägen oder halte es auf der Karte gedrückt.", "Pick a destination from the suggestions or long-press it on the map."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.size(8.dp))
            Button(
                onClick = {
                    if (start != null && goal != null) {
                        vm.planRoute(start, waypoints + goal, mode, strategy, includeCharging)
                    }
                },
                enabled = start != null && goal != null && !routingBusy,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (routingBusy) {
                    CircularProgressIndicator(
                        Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Icon(Icons.Filled.Directions, contentDescription = null)
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    if (routingBusy) {
                        l(lang, "Route wird berechnet …", "Calculating route …")
                    } else {
                        l(lang, "Route berechnen", "Calculate route")
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        }
    }
    }
}

internal fun formatCoords(point: LatLng): String =
    String.format(Locale.getDefault(), "%.5f, %.5f", point.latitude, point.longitude)

private fun strategyLabel(lang: AppLanguage, s: RouteStrategy): String = l(
    lang,
    when (s) {
        RouteStrategy.FASTEST -> "Schnellste"
        RouteStrategy.SHORTEST -> "Kürzeste"
        RouteStrategy.AVOID_HIGHWAYS -> "Ohne Autobahn"
        RouteStrategy.AVOID_TOLLS -> "Ohne Maut"
        RouteStrategy.AVOID_FERRIES -> "Ohne Fähren"
        RouteStrategy.ECO -> "Sparsam"
    },
    when (s) {
        RouteStrategy.FASTEST -> "Fastest"
        RouteStrategy.SHORTEST -> "Shortest"
        RouteStrategy.AVOID_HIGHWAYS -> "Avoid highways"
        RouteStrategy.AVOID_TOLLS -> "Avoid tolls"
        RouteStrategy.AVOID_FERRIES -> "Avoid ferries"
        RouteStrategy.ECO -> "Eco"
    },
)

// -------------------------------------------------------------- Offline maps

@Composable
fun OfflineScreen(vm: AppViewModel, onBack: (() -> Unit)? = null) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    var filter by remember { mutableStateOf("") }
    var showFilter by remember { mutableStateOf(false) }
    var continent by remember { mutableStateOf<String?>(null) }
    var confirmDeleteId by remember { mutableStateOf<String?>(null) }
    val installed by vm.installedRegions.collectAsState()
    val downloads by vm.tileDownloads.collectAsState()
    val installedIds = installed.map { it.regionId }.toSet()
    val location by vm.location.collectAsState()
    val surroundings = vm.surroundingsEntry()

    val usedBytes = remember(installed) { vm.installedBytes() }
    val freeBytes = remember(installed) { vm.freeBytes() }
    val totalBytes = usedBytes + freeBytes
    val usedFraction = if (totalBytes > 0) usedBytes.toFloat() / totalBytes else 0f

    val entries = vm.catalog().filter {
        (continent == null || it.continent == continent) &&
            (filter.isBlank() || it.name.contains(filter, true) || it.country.contains(filter, true))
    }

    Column(Modifier.fillMaxSize()) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                }
            }
            Text(
                l(lang, "Offline-Karten hinzufügen", "Add offline maps"),
                style = MaterialTheme.typography.titleLarge,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { showFilter = !showFilter }) {
                Icon(Icons.Filled.Search, contentDescription = l(lang, "Suchen", "Search"))
            }
        }

        Spacer(Modifier.size(12.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val continents = listOf<String?>(null) + vm.catalog().map { it.continent }.distinct()
            continents.forEach { cont ->
                val selected = continent == cont
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { continent = cont }.padding(4.dp),
                ) {
                    Box(
                        Modifier
                            .size(92.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Public, contentDescription = null,
                            Modifier.size(52.dp),
                            tint = if (selected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.size(6.dp))
                    Text(cont ?: l(lang, "Alle", "All"), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        if (showFilter) {
            Spacer(Modifier.size(12.dp))
            OutlinedTextField(
                value = filter,
                onValueChange = { filter = it },
                placeholder = { Text(l(lang, "Region oder Land suchen …", "Search region or country …")) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                shape = RoundedCornerShape(28.dp),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        }

        // Current surroundings (fastest win: the area around the user)
        Spacer(Modifier.size(18.dp))
        Text(l(lang, "Schnellstart", "Quick start"), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.size(8.dp))
        if (surroundings != null) {
            RegionCard(
                vm = vm,
                entry = surroundings,
                installedMeta = remember(installedIds) { vm.installedMeta("umgebung") },
                installed = installedIds.contains("umgebung"),
                download = downloads["umgebung"],
                onDeleteRequest = { confirmDeleteId = "umgebung" },
            )
        } else {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.MyLocation, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        l(lang, "Standort wird gesucht — aktiviere GPS, dann kannst du deine Umgebung herunterladen.", "Waiting for GPS — enable location to download your surroundings."),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        if (location == null && surroundings == null) {
            Spacer(Modifier.size(4.dp))
        }

        Spacer(Modifier.size(20.dp))
        Text(l(lang, "Regionen", "Regions"), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.size(10.dp))
        // (Filterfeld oben über das Lupen-Symbol)

        if (entries.isEmpty()) {
            Spacer(Modifier.size(16.dp))
            Text(
                l(lang, "Keine Regionen gefunden — Filter zurücksetzen?", "No regions found — reset the filter?"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        for ((country, countryEntries) in entries.groupBy { it.country }) {
            Spacer(Modifier.size(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(countryCode(country), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(10.dp))
                Text(country, style = MaterialTheme.typography.titleMedium)
            }
            for (entry in countryEntries) {
                RegionCard(
                    vm = vm,
                    entry = entry,
                    installedMeta = remember(entry.id, installedIds) { vm.installedMeta(entry.id) },
                    installed = installedIds.contains(entry.id),
                    download = downloads[entry.id],
                    onDeleteRequest = { confirmDeleteId = entry.id },
                )
            }
        }
        Spacer(Modifier.size(10.dp))
        Text(
            "© OpenStreetMap contributors (ODbL) · Tiles: OpenFreeMap",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(20.dp))
    }

    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "${formatBytes(freeBytes)} ${l(lang, "freier Speicherplatz", "free space")} · ${formatBytes(usedBytes)} ${l(lang, "belegt", "used")}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(6.dp))
            LinearProgressIndicator(
                progress = { usedFraction },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
        }
    }
    }

    confirmDeleteId?.let { id ->
        val entry = vm.catalog().firstOrNull { it.id == id }
            ?: vm.surroundingsEntry()?.takeIf { it.id == id }
        AlertDialog(
            onDismissRequest = { confirmDeleteId = null },
            title = { Text(l(lang, "Offline-Karte löschen?", "Delete offline map?")) },
            text = {
                Text(
                    l(
                        lang,
                        "${entry?.name ?: id} wird von diesem Gerät entfernt. Die Karte steht danach nur noch online zur Verfügung.",
                        "${entry?.name ?: id} will be removed from this device. The map will then only be available online.",
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteId = null
                    entry?.let { vm.deleteRegion(it) }
                }) { Text(l(lang, "Löschen", "Delete"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteId = null }) { Text(l(lang, "Abbrechen", "Cancel")) }
            },
        )
    }
}

private fun countryCode(country: String): String = when (country) {
    "Deutschland" -> "DE"
    "Österreich" -> "AT"
    "Schweiz" -> "CH"
    "Niederlande" -> "NL"
    "Frankreich" -> "FR"
    "Polen" -> "PL"
    "United Kingdom" -> "GB"
    "Belgien" -> "BE"
    "Luxemburg" -> "LU"
    "Dänemark" -> "DK"
    "Irland" -> "IE"
    "Italien" -> "IT"
    "Spanien" -> "ES"
    "Portugal" -> "PT"
    "Tschechien" -> "CZ"
    "Slowakei" -> "SK"
    "Slowenien" -> "SI"
    "Ungarn" -> "HU"
    "Kroatien" -> "HR"
    "Rumänien" -> "RO"
    "Bulgarien" -> "BG"
    "Serbien" -> "RS"
    "Griechenland" -> "GR"
    "Schweden" -> "SE"
    "Norwegen" -> "NO"
    "Finnland" -> "FI"
    "Ukraine" -> "UA"
    else -> country.take(2).uppercase()
}

private fun zoomOptionsFor(vm: AppViewModel, entry: RegionCatalogEntry): List<Int> {
    val suggested = vm.suggestedZoom(entry).coerceIn(10, 14)
    return listOf(suggested - 1, suggested, suggested + 1)
        .map { it.coerceIn(10, 14) }
        .distinct()
        .sorted()
}

@Composable
private fun RegionCard(
    vm: AppViewModel,
    entry: RegionCatalogEntry,
    installedMeta: dev.midonav.offline.PackMeta?,
    installed: Boolean,
    download: TileDownloadUi?,
    onDeleteRequest: () -> Unit,
) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val zoomOptions = remember(entry.id) { zoomOptionsFor(vm, entry) }
    var selectedZoom by remember(entry.id) {
        mutableIntStateOf(zoomOptions.getOrNull(zoomOptions.size / 2) ?: zoomOptions.lastOrNull() ?: 12)
    }
    if (selectedZoom !in zoomOptions) {
        selectedZoom = zoomOptions.getOrNull(zoomOptions.size / 2) ?: zoomOptions.lastOrNull() ?: 12
    }
    val tileCount = vm.tileCount(entry, selectedZoom)
    val estBytes = vm.estimatedBytes(entry, selectedZoom)
    val isInstalledAtZoom = installed && installedMeta != null && installedMeta.maxZoom >= selectedZoom

    Card(
        Modifier.fillMaxWidth().padding(top = 10.dp),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(46.dp).clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Map, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(entry.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${entry.country} · ${formatCount(tileCount)} ${l(lang, "Kacheln", "tiles")} · ca. ${formatBytes(estBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (installed) {
                        Text(
                            l(
                                lang,
                                "Installiert · Zoom bis ${installedMeta?.maxZoom ?: "?"} · ${formatBytes(installedMeta?.sizeBytes ?: 0)}",
                                "Installed · zoom up to ${installedMeta?.maxZoom ?: "?"} · ${formatBytes(installedMeta?.sizeBytes ?: 0)}",
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            if (download != null) {
                Spacer(Modifier.size(14.dp))
                LinearProgressIndicator(
                    progress = { download.fraction },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.size(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${l(lang, "Lade", "Downloading")} ${formatCount(download.doneTiles)} / ${formatCount(download.totalTiles)} · " +
                            "${formatBytes(download.downloadedBytes)} · ${(download.fraction * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(
                        onClick = { vm.cancelDownload(entry.id) },
                        shape = RoundedCornerShape(18.dp),
                    ) {
                        Text(l(lang, "Abbrechen", "Cancel"), color = MaterialTheme.colorScheme.error)
                    }
                }
                Text(
                    l(lang, "Der Rest wird beim nächsten Start automatisch nachgeladen.", "The rest will resume automatically next time you start."),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                // Detail level selector
                Spacer(Modifier.size(12.dp))
                Text(
                    l(lang, "Detailstufe", "Detail level"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (z in zoomOptions) {
                        val hasBetter = installedMeta != null && installedMeta.maxZoom >= z
                        FilterChip(
                            selected = selectedZoom == z,
                            onClick = { selectedZoom = z },
                            label = {
                                Text(
                                    buildString {
                                        append("Z$z")
                                        if (hasBetter) append(" ✓")
                                    },
                                )
                            },
                            shape = RoundedCornerShape(18.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                        )
                    }
                }
                Spacer(Modifier.size(10.dp))
                Text(
                    l(
                        lang,
                        "Zoom $selectedZoom: ca. ${formatBytes(estBytes)} (${formatCount(tileCount)} Kacheln). Höher = schärfer, aber größer.",
                        "Zoom $selectedZoom: approx. ${formatBytes(estBytes)} (${formatCount(tileCount)} tiles). Higher = sharper but larger.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!installed) {
                        Button(
                            onClick = { vm.startTileDownload(entry, selectedZoom) },
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(l(lang, "Herunterladen", "Download"), fontWeight = FontWeight.SemiBold)
                        }
                    } else if (!isInstalledAtZoom) {
                        Button(
                            onClick = { vm.startTileDownload(entry, selectedZoom) },
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                l(lang, "Auf Zoom $selectedZoom aktualisieren", "Update to zoom $selectedZoom"),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        IconButton(onClick = onDeleteRequest) {
                            Icon(Icons.Filled.Delete, contentDescription = l(lang, "Löschen", "Delete"), tint = MaterialTheme.colorScheme.error)
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.weight(1f),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Filled.Check, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    l(lang, "Bereit für Offline-Navigation", "Ready for offline navigation"),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                        IconButton(onClick = onDeleteRequest) {
                            Icon(Icons.Filled.Delete, contentDescription = l(lang, "Löschen", "Delete"), tint = MaterialTheme.colorScheme.error)
                        }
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
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = { value -> scope.launch { onChange(value) } })
    }
}
