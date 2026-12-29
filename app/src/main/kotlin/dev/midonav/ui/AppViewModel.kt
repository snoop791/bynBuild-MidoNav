package dev.midonav.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.midonav.core.locale.AppLanguage
import dev.midonav.core.model.LatLng
import dev.midonav.core.model.bearingTo
import dev.midonav.core.model.distanceTo
import dev.midonav.core.network.DownloadProgress
import dev.midonav.core.network.OkHttpDownloadClient
import dev.midonav.core.prefs.AppPreferences
import dev.midonav.maps.MapStyles
import dev.midonav.navigation.GpsLocationProvider
import dev.midonav.navigation.LocationFix
import dev.midonav.navigation.NavigationController
import dev.midonav.navigation.NavigationService
import dev.midonav.offline.OsmNotesReporter
import dev.midonav.offline.RegionCatalog
import dev.midonav.offline.RegionCatalogEntry
import dev.midonav.offline.RegionManager
import dev.midonav.offline.TileMath
import dev.midonav.routing.RoutePlanner
import dev.midonav.routing.RouteResult
import dev.midonav.routing.loader.CompactGraphFormat
import dev.midonav.routing.model.RoadGraph
import dev.midonav.routing.model.RouteStrategy
import dev.midonav.routing.model.VehicleProfile
import dev.midonav.routing.model.VehicleType
import dev.midonav.search.NominatimFactory
import dev.midonav.search.OfflinePlaceIndex
import dev.midonav.search.PhotonFactory
import dev.midonav.search.Place
import dev.midonav.search.PlaceCategory
import dev.midonav.search.SearchHit
import dev.midonav.search.SearchService
import dev.midonav.settings.NavigationProfile
import dev.midonav.settings.ProfileManager
import dev.midonav.storage.FavoritePlace
import dev.midonav.storage.FavoritesRepository
import dev.midonav.storage.MidoNavDatabase
import dev.midonav.storage.SavedRoutesRepository
import dev.midonav.storage.SearchHistoryEntry
import dev.midonav.storage.SearchHistoryRepository
import dev.midonav.storage.TripRepository
import dev.midonav.storage.clearAllPersonalData
import dev.midonav.updates.UpdateChecker
import dev.midonav.updates.UpdateKit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** UI state of one running tile-region download. */
data class TileDownloadUi(
    val fraction: Float,
    val doneTiles: Int,
    val totalTiles: Int,
    val downloadedBytes: Long,
    val maxZoom: Int,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val db = MidoNavDatabase.get(app)
    val preferences = AppPreferences(app)
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    val regionManager = RegionManager(app, OkHttpDownloadClient(http), db.regions(), http)
    private val locationProvider = GpsLocationProvider(app)
    private val favoritesRepo = FavoritesRepository(db.favorites())
    private val historyRepo = SearchHistoryRepository(db.history())
    private val savedRoutesRepo = SavedRoutesRepository(db.savedRoutes())
    val tripRepo = TripRepository(db.trips())
    val profileManager = ProfileManager(app)

    val favorites: StateFlow<List<FavoritePlace>> = favoritesRepo.all()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val history: StateFlow<List<SearchHistoryEntry>> = historyRepo.recent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val savedRoutes = savedRoutesRepo.all()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val profiles: StateFlow<List<NavigationProfile>> = profileManager.profiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val trips = tripRepo.all()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val totalDistance = tripRepo.totalDistance()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)
    val totalDuration = tripRepo.totalDuration()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)
    val installedRegions = db.regions().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _location = MutableStateFlow<LocationFix?>(null)
    val location: StateFlow<LocationFix?> = _location

    val navState: StateFlow<dev.midonav.navigation.NavState?> = NavigationController.state

    private val _searchResults = MutableStateFlow<List<SearchHit>>(emptyList())
    val searchResults: StateFlow<List<SearchHit>> = _searchResults

    /** True while a search (live suggestions) runs — drives progress UI. */
    private val _searchBusy = MutableStateFlow(false)
    val searchBusy: StateFlow<Boolean> = _searchBusy

    /** True while a route calculation runs — disables the button, shows progress. */
    private val _routingBusy = MutableStateFlow(false)
    val routingBusy: StateFlow<Boolean> = _routingBusy

    private var searchJob: Job? = null

    /** UI language cached synchronously so one-shot messages can localize. */
    val uiLanguageState: StateFlow<AppLanguage> = preferences.uiLanguage
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppLanguage.EN)

    private fun tr(de: String, en: String): String =
        if (uiLanguageState.value == AppLanguage.DE) de else en

    val distanceUnitState: StateFlow<String> = preferences.distanceUnit
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "metric")

    // ----- Home / work places (set from search, routed to from the map) -----

    private val homeWorkPrefs = app.getSharedPreferences("midonav_home_work", Context.MODE_PRIVATE)

    private fun loadHomeWork(kind: String): Pair<LatLng, String>? {
        val lat = homeWorkPrefs.getString("${kind}_lat", null)?.toDoubleOrNull() ?: return null
        val lon = homeWorkPrefs.getString("${kind}_lon", null)?.toDoubleOrNull() ?: return null
        return LatLng(lat, lon) to (homeWorkPrefs.getString("${kind}_label", "") ?: "")
    }

    private val _homePlace = MutableStateFlow(loadHomeWork("home"))
    val homePlace: StateFlow<Pair<LatLng, String>?> = _homePlace
    private val _workPlace = MutableStateFlow(loadHomeWork("work"))
    val workPlace: StateFlow<Pair<LatLng, String>?> = _workPlace

    /** Next search result is saved as home/work instead of becoming a route goal. */
    private val _pendingHomeWork = MutableStateFlow<String?>(null)
    val pendingHomeWork: StateFlow<String?> = _pendingHomeWork

    fun setPendingHomeWork(kind: String?) {
        _pendingHomeWork.value = kind
    }

    fun saveHomeWork(kind: String, point: LatLng, label: String) {
        homeWorkPrefs.edit()
            .putString("${kind}_lat", point.latitude.toString())
            .putString("${kind}_lon", point.longitude.toString())
            .putString("${kind}_label", label)
            .apply()
        if (kind == "home") _homePlace.value = point to label else _workPlace.value = point to label
        _pendingHomeWork.value = null
        _message.value = tr(
            if (kind == "home") "Zuhause gespeichert" else "Arbeit gespeichert",
            if (kind == "home") "Home saved" else "Work saved",
        )
    }

    fun clearHomeWork(kind: String) {
        homeWorkPrefs.edit().remove("${kind}_lat").remove("${kind}_lon").remove("${kind}_label").apply()
        if (kind == "home") _homePlace.value = null else _workPlace.value = null
    }

    private val _routes = MutableStateFlow<List<RouteResult>>(emptyList())
    val routes: StateFlow<List<RouteResult>> = _routes

    private val _activeRoute = MutableStateFlow<RouteResult?>(null)
    val activeRoute: StateFlow<RouteResult?> = _activeRoute

    /** Destination handed over from search/map to the route planner. */
    private val _routeDestination = MutableStateFlow<Pair<LatLng, String>?>(null)
    val routeDestination: StateFlow<Pair<LatLng, String>?> = _routeDestination

    fun setRouteDestination(point: LatLng, label: String) {
        _routeDestination.value = point to label
    }

    /** Clears a handed-over destination so the route tab does not replay it. */
    fun clearRouteDestination() {
        _routeDestination.value = null
    }

    private val _tileDownloads = MutableStateFlow<Map<String, TileDownloadUi>>(emptyMap())
    val tileDownloads: StateFlow<Map<String, TileDownloadUi>> = _tileDownloads

    private val downloadJobs = mutableMapOf<String, Job>()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val _softwareUpdate = MutableStateFlow<Pair<String, String>?>(null)
    val softwareUpdate: StateFlow<Pair<String, String>?> = _softwareUpdate

    private val _pendingApk = MutableStateFlow<Pair<File, String>?>(null)
    val pendingApk: StateFlow<Pair<File, String>?> = _pendingApk

    private val graphCache = mutableMapOf<String, RoadGraph>()
    private var placeIndex: OfflinePlaceIndex? = null
    private var placeIndexRegionId: String? = null

    private var lastRerouteAt: Long = 0L

    private var locationJob: Job? = null

    init {
        restartLocation()
        refreshPendingApk()
    }

    /**
     * (Re)starts GPS collection. Called on init, when the permission dialog
     * returns, and on every resume — a flow started before permission was
     * granted (or while GPS was off) registers no listener and would
     * otherwise stay silent forever, leaving the UI stuck on "searching".
     */
    fun restartLocation() {
        locationJob?.cancel()
        loadLastKnownLocation()
        locationJob = viewModelScope.launch {
            locationProvider.flow().collect { fix ->
                _location.value = fix
                checkWrongWay(fix)
                maybeReroute(fix)
            }
        }
    }

    private fun loadLastKnownLocation() {
        locationProvider.lastKnown()?.let { _location.value = it }
    }

    fun consumeMessage() {
        _message.value = null
    }

    fun showMessage(text: String) {
        _message.value = text
    }

    // ---------- offline data ----------

    private suspend fun ensureGraphFor(point: LatLng): RoadGraph? = withContext(Dispatchers.IO) {
        val meta = regionManager.regionFor(point.latitude, point.longitude)
            ?: regionManager.installedMetas().singleOrNull()
            ?: return@withContext null
        graphCache[meta.regionId]?.let { return@withContext it }
        val file = regionManager.graphFile(meta.regionId) ?: return@withContext null
        runCatching { CompactGraphFormat.toGraph(file.readText()) }
            .getOrElse { _message.value = "${tr("Routendaten-Fehler", "Route data error")}: ${it.message}"; null }
            .also { if (it != null) graphCache[meta.regionId] = it }
    }

    private suspend fun ensurePlaceIndex(): OfflinePlaceIndex? = withContext(Dispatchers.IO) {
        val meta = _location.value?.let { regionManager.regionFor(it.position.latitude, it.position.longitude) }
            ?: regionManager.installedMetas().firstOrNull()
            ?: return@withContext null
        if (placeIndexRegionId == meta.regionId) return@withContext placeIndex
        var file = regionManager.placesFile(meta.regionId)
        if (file == null) {
            // Region was downloaded as tiles only (e.g. a whole state):
            // build the search index from the downloaded tiles themselves.
            try {
                regionManager.buildPlacesFromTilesIfMissing(meta.regionId)
            } catch (e: Exception) {
                // fall through to the null check below
            }
            file = regionManager.placesFile(meta.regionId)
        }
        if (file == null) return@withContext null
        val places = runCatching {
            Json { ignoreUnknownKeys = true }.decodeFromString<List<Place>>(file.readText())
        }.getOrDefault(emptyList())
        OfflinePlaceIndex(places).also {
            placeIndex = it
            placeIndexRegionId = meta.regionId
        }
    }

    fun catalog(): List<RegionCatalogEntry> = RegionCatalog.entries
    fun installedMeta(id: String) = regionManager.installedMeta(id)
    fun freeBytes(): Long = regionManager.freeBytes()
    fun installedBytes(): Long = regionManager.totalInstalledBytes()
    fun installedStyleUrl(): String? {
        val meta = regionManager.installedMetas()
            .minByOrNull { it.area } ?: return null
        val tiles = regionManager.tilesFile(meta.regionId) ?: return null
        return tiles.absolutePath
    }

    // ---------- downloads ----------

    // --- tile region downloads (assembled on-device from OpenFreeMap) ---

    fun tileCount(entry: RegionCatalogEntry, maxZoom: Int): Int = TileMath.count(entry, maxZoom)
    fun suggestedZoom(entry: RegionCatalogEntry): Int = TileMath.suggestedMaxZoom(entry)
    fun estimatedBytes(entry: RegionCatalogEntry, maxZoom: Int): Long =
        TileMath.estimateBytes(TileMath.count(entry, maxZoom))

    fun surroundingsEntry(): RegionCatalogEntry? =
        _location.value?.position?.let { RegionCatalog.surroundings(it.latitude, it.longitude) }

    fun downloadRegion(entry: RegionCatalogEntry) =
        startTileDownload(entry, suggestedZoom(entry))

    fun startTileDownload(entry: RegionCatalogEntry, maxZoom: Int) {
        if (downloadJobs[entry.id]?.isActive == true) return
        val job = viewModelScope.launch {
            val german = preferences.uiLanguage.first() == AppLanguage.DE
            _tileDownloads.value = _tileDownloads.value + (
                entry.id to TileDownloadUi(
                    fraction = 0f, doneTiles = 0,
                    totalTiles = TileMath.count(entry, maxZoom),
                    downloadedBytes = 0L, maxZoom = maxZoom,
                )
                )
            try {
                val meta = regionManager.downloadRegionTiles(entry, maxZoom) { p ->
                    _tileDownloads.value = _tileDownloads.value + (
                        entry.id to TileDownloadUi(
                            fraction = p.fraction, doneTiles = p.doneTiles,
                            totalTiles = p.totalTiles, downloadedBytes = p.downloadedBytes,
                            maxZoom = maxZoom,
                        )
                        )
                }
                graphCache.remove(entry.id)
                placeIndexRegionId = null
                _message.value = if (german) {
                    "${entry.name} heruntergeladen (${meta.tileCount} Kacheln, Zoom bis ${meta.maxZoom}) — Offline-Karte aktiv"
                } else {
                    "${entry.name} downloaded (${meta.tileCount} tiles, zoom up to ${meta.maxZoom}) — offline map active"
                }
            } catch (e: CancellationException) {
                _message.value = if (german) {
                    "Download von ${entry.name} pausiert — erneut starten lädt nur den Rest"
                } else {
                    "Download of ${entry.name} paused — restart to fetch the remainder"
                }
                throw e
            } catch (e: Exception) {
                _message.value = if (german) {
                    "Download fehlgeschlagen: ${e.message}"
                } else {
                    "Download failed: ${e.message}"
                }
            } finally {
                _tileDownloads.value = _tileDownloads.value - entry.id
                downloadJobs.remove(entry.id)
            }
        }
        downloadJobs[entry.id] = job
    }

    fun cancelDownload(regionId: String) {
        downloadJobs[regionId]?.cancel()
    }

    fun deleteRegion(entry: RegionCatalogEntry) {
        downloadJobs[entry.id]?.cancel()
        viewModelScope.launch {
            regionManager.deleteRegion(entry.id)
            graphCache.remove(entry.id)
            placeIndexRegionId = null
            _message.value = tr("${entry.name} gelöscht", "${entry.name} deleted")
        }
    }

    // ---------- search ----------

    fun search(query: String, category: String? = null) {
        // Cancel the previous (possibly still running) search so a slow older
        // query can never overwrite the results of a newer one (live typing).
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _searchBusy.value = true
            try {
                val index = ensurePlaceIndex()
                val photon = runCatching { PhotonFactory.create(http) }.getOrNull()
                val nominatim = runCatching { NominatimFactory.create(http) }.getOrNull()
                val service = SearchService({ index }, photon, nominatim)
                val near = _location.value?.position
                // Online suggestions are tiny requests: allow them on any
                // connection (not just Wi-Fi) when online search is enabled.
                // The Wi-Fi-only rule still applies to large map downloads.
                val onlineEnabled = preferences.onlineSearch.first() && isOnline()
                val lang = preferences.uiLanguage.first().code
                _searchResults.value = service.search(query, near, category, null, onlineEnabled, lang)
                if (query.isNotBlank()) historyRepo.record(query, near)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _searchResults.value = emptyList()
                _message.value = tr("Suche fehlgeschlagen: ${e.message}", "Search failed: ${e.message}")
            } finally {
                _searchBusy.value = false
            }
        }
    }

    private fun isOnline(): Boolean = runCatching {
        dev.midonav.core.connectivity.ConnectivityMonitor(getApplication()).current().available
    }.getOrDefault(false)

    /** Online routing/search data may only flow over unmetered links unless the user opted into mobile downloads. */
    private suspend fun onlineRoutingAllowed(): Boolean {
        val state = runCatching {
            dev.midonav.core.connectivity.ConnectivityMonitor(getApplication()).current()
        }.getOrNull() ?: return false
        if (!state.available) return false
        return !state.isMetered || preferences.downloadOnMobile.first()
    }

    fun clearSearchResults() {
        _searchResults.value = emptyList()
    }

    /**
     * Category quick-search from the map screen chips (fuel, parking, …).
     * Uses the offline index when present; otherwise asks Photon with a
     * localized category keyword near the current position.
     */
    fun searchNearbyCategory(category: String) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _searchBusy.value = true
            try {
            val near = _location.value?.position
            val index = ensurePlaceIndex()
            val photon = runCatching { PhotonFactory.create(http) }.getOrNull()
            val nominatim = runCatching { NominatimFactory.create(http) }.getOrNull()
            val lang = preferences.uiLanguage.first().code
            val onlineEnabled = preferences.onlineSearch.first() && isOnline()
            _searchResults.value = if (index != null) {
                SearchService({ index }, photon, nominatim)
                    .search("", near, category, null, onlineEnabled, lang)
            } else {
                SearchService({ null }, photon, nominatim)
                    .search(categoryKeyword(category), near, null, null, onlineEnabled, lang)
            }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _searchResults.value = emptyList()
            } finally {
                _searchBusy.value = false
            }
        }
    }

    private fun categoryKeyword(category: String): String = when (category) {
        PlaceCategory.FUEL -> "Tankstelle"
        PlaceCategory.PARKING -> "Parkplatz"
        PlaceCategory.CHARGING -> "Elektroauto Ladestation"
        PlaceCategory.RESTAURANT -> "Restaurant"
        PlaceCategory.CAFE -> "Café"
        PlaceCategory.HOSPITAL -> "Krankenhaus"
        PlaceCategory.PHARMACY -> "Apotheke"
        PlaceCategory.HOTEL -> "Hotel"
        PlaceCategory.STATION -> "Bahnhof"
        PlaceCategory.AIRPORT -> "Flughafen"
        PlaceCategory.ATTRACTION -> "Sehenswürdigkeit"
        PlaceCategory.SHOP -> "Geschäft"
        else -> category
    }

    // ---------- routing ----------

    private fun vehicleType(mode: String): VehicleType = when (mode) {
        "bike" -> VehicleType.BICYCLE
        "foot" -> VehicleType.FOOT
        "hiking" -> VehicleType.HIKING
        "motorcycle" -> VehicleType.MOTORCYCLE
        "transit" -> VehicleType.TRANSIT
        else -> VehicleType.CAR
    }

    fun planRoute(
        from: LatLng,
        stops: List<LatLng>,
        mode: String,
        strategy: RouteStrategy,
        includeChargingStop: Boolean,
    ) {
        viewModelScope.launch {
          try {
            _routingBusy.value = true
            val german = preferences.uiLanguage.first() == AppLanguage.DE
            val graph = ensureGraphFor(from)
            val lang = preferences.voiceLanguage.first()
            val profile = VehicleProfile.forVehicle(
                vehicleType(mode),
                preferences.avoidHighways.first(),
                preferences.avoidTolls.first(),
                preferences.avoidFerries.first(),
            )
            val loadedIndex = if (includeChargingStop) ensurePlaceIndex() else null
            var usedOnlineRouting = false

            val results: List<RouteResult> = if (graph != null) {
                // Offline routing from the downloaded region graph (preferred).
                val planner = RoutePlanner(graph)
                val allStops = listOf(from) + stops
                withContext(Dispatchers.Default) {
                    if (includeChargingStop && allStops.size >= 2) {
                        // EV: insert the charging station nearest the route midpoint.
                        val mid = allStops[allStops.size / 2]
                        val charger = loadedIndex?.nearby(PlaceCategory.CHARGING, mid, 30_000.0)?.firstOrNull()
                        val withCharger = if (charger != null) {
                            allStops.dropLast(1) + charger.position + allStops.last()
                        } else {
                            allStops
                        }
                        planLegsOrNull(planner, withCharger, profile, strategy, lang)
                            ?.let { listOf(combineLegs(it)) } ?: emptyList()
                    } else if (allStops.size == 2) {
                        planner.alternatives(allStops[0], allStops[1], profile, strategy, lang, count = 2)
                    } else {
                        planLegsOrNull(planner, allStops, profile, strategy, lang)
                            ?.let { listOf(combineLegs(it)) } ?: emptyList()
                    }
                }
            } else if (onlineRoutingAllowed()) {
                // Online fallback via public OSM/OSRM services so routing also
                // works before any region pack has been downloaded.
                usedOnlineRouting = true
                val allStops = (listOf(from) + stops).toMutableList()
                if (includeChargingStop && allStops.size >= 2) {
                    val mid = allStops[allStops.size / 2]
                    val charger = loadedIndex?.nearby(PlaceCategory.CHARGING, mid, 30_000.0)?.firstOrNull()
                    if (charger != null) {
                        allStops.add(allStops.lastIndex, charger.position)
                    }
                }
                withContext(Dispatchers.IO) {
                    // Online routing now honours the same strategy + avoid
                    // toggles as offline routing (passed as OSRM excludes).
                    val prof = strategy.toProfile(profile)
                    val legs = mutableListOf<RouteResult>()
                    var failed = false
                    for (i in 0 until allStops.size - 1) {
                        val leg = OsrmRouter.route(
                            http, allStops[i], allStops[i + 1], mode,
                            prof.avoidHighways, prof.avoidTolls, prof.avoidFerries,
                        )
                        if (leg == null) {
                            failed = true
                            break
                        }
                        legs.add(leg)
                    }
                    if (failed || legs.isEmpty()) emptyList()
                    else if (legs.size == 1 && allStops.size == 2) {
                        // Offer the server's alternative routes too, like offline.
                        val alts = OsrmRouter.routeAlternatives(
                            http, allStops[0], allStops[1], mode,
                            prof.avoidHighways, prof.avoidTolls, prof.avoidFerries,
                        )
                        if (alts.isEmpty()) legs else alts
                    } else listOf(combineLegs(legs))
                }
            } else {
                _routes.value = emptyList()
                _activeRoute.value = null
                _message.value = if (german) {
                    "Keine Routendaten für dieses Gebiet — lade eine Region herunter oder gehe online"
                } else {
                    "No route data for this area — download a region first or go online"
                }
                return@launch
            }
            _routes.value = results
            _activeRoute.value = results.firstOrNull()
            if (results.isEmpty()) {
                _message.value = if (usedOnlineRouting) {
                    if (german) "Online-Routenberechnung fehlgeschlagen — Verbindung prüfen"
                    else "Online route calculation failed — check your connection"
                } else if (german) {
                    "Keine Route gefunden"
                } else {
                    "No route found"
                }
            } else {
                _message.value = if (german) {
                    "Route gefunden: ${results.size} Option(en)${if (usedOnlineRouting) " (online berechnet)" else ""}"
                } else {
                    "Route with ${results.size} option(s) ready${if (usedOnlineRouting) " (calculated online)" else ""}"
                }
            }
          } finally {
            _routingBusy.value = false
          }
        }
    }

    private fun planLegsOrNull(
        planner: RoutePlanner,
        stops: List<LatLng>,
        profile: VehicleProfile,
        strategy: RouteStrategy,
        lang: AppLanguage,
    ): List<RouteResult>? {
        val legs = mutableListOf<RouteResult>()
        for (i in 0 until stops.size - 1) {
            legs.add(planner.route(stops[i], stops[i + 1], profile, strategy, lang) ?: return null)
        }
        return legs
    }

    private fun combineLegs(legs: List<RouteResult>): RouteResult {
        if (legs.size == 1) return legs.first()
        val points = legs.flatMapIndexed { index, leg ->
            if (index == 0) leg.points else leg.points.drop(1)
        }
        val nodePath = legs.flatMapIndexed { index, leg ->
            if (index == 0) leg.nodePath else leg.nodePath.drop(1)
        }
        val instructions = legs.flatMapIndexed { index, leg ->
            if (index == legs.lastIndex) leg.instructions
            else leg.instructions.filterNot { it.type == dev.midonav.routing.instructions.InstructionType.ARRIVE }
        }
        return RouteResult(
            nodePath = nodePath,
            points = points,
            edges = legs.flatMap { it.edges },
            distanceMeters = legs.sumOf { it.distanceMeters },
            durationSeconds = legs.sumOf { it.durationSeconds },
            instructions = instructions,
        )
    }

    fun selectRoute(route: RouteResult) {
        _activeRoute.value = route
    }

    fun clearActiveRoute() {
        _activeRoute.value = null
        _routes.value = emptyList()
    }

    fun saveCurrentRoute(name: String, mode: String, waypoints: List<LatLng>) {
        val route = _activeRoute.value ?: return
        viewModelScope.launch {
            savedRoutesRepo.save(name.ifBlank { "Route" }, mode, waypoints, route.distanceMeters, route.durationSeconds)
            _message.value = tr("Route gespeichert", "Route saved")
        }
    }

    // ---------- navigation ----------

    fun startNavigation(route: RouteResult, mode: String) {
        viewModelScope.launch {
            NavigationController.voiceLanguage = preferences.voiceLanguage.first()
            NavigationController.voiceEnabled = preferences.voiceEnabled.first()
            NavigationController.voiceVolumePercent = preferences.voiceVolume.first()
            NavigationController.begin(route, mode)
            NavigationService.start(getApplication(), NavigationController.voiceLanguage)
        }
    }

    fun stopNavigation() {
        NavigationService.stop(getApplication())
    }

    private var lastWrongWayAt = 0L

    /** Warns when driving against the route direction (optional setting). */
    private suspend fun checkWrongWay(fix: LocationFix) {
        if (!preferences.wrongWayWarning.first()) return
        val route = NavigationController.activeRoute ?: return
        val speed = fix.speedMps ?: return
        if (speed < 8.0) return
        val bearing = fix.bearingDeg ?: return
        var bestIdx = 0
        var bestDist = Double.MAX_VALUE
        route.points.forEachIndexed { idx, p ->
            val d = p.distanceTo(fix.position)
            if (d < bestDist) {
                bestDist = d
                bestIdx = idx
            }
        }
        if (bestDist > 60.0) return
        val next = route.points.getOrNull(bestIdx + 1) ?: route.points.getOrNull(bestIdx - 1) ?: return
        var diff = kotlin.math.abs(bearing - fix.position.bearingTo(next)) % 360.0
        if (diff > 180.0) diff = 360.0 - diff
        val now = System.currentTimeMillis()
        if (diff > 140.0 && now - lastWrongWayAt > 30_000) {
            lastWrongWayAt = now
            _message.value = tr("Achtung: Falsche Fahrtrichtung!", "Warning: wrong way!")
        }
    }

    private suspend fun maybeReroute(fix: LocationFix) {
        val route = NavigationController.activeRoute ?: return
        val state = NavigationController.currentState() ?: return
        if (!state.offRoute) return
        val now = System.currentTimeMillis()
        if (now - lastRerouteAt < 20_000) return
        lastRerouteAt = now
        val goal = route.points.lastOrNull() ?: return
        val lang = preferences.voiceLanguage.first()
        val profile = VehicleProfile.forVehicle(
            vehicleType(NavigationController.mode),
            preferences.avoidHighways.first(),
            preferences.avoidTolls.first(),
            preferences.avoidFerries.first(),
        )
        val graph = ensureGraphFor(fix.position)
        val replanned = (if (graph != null) {
            withContext(Dispatchers.Default) {
                RoutePlanner(graph).route(fix.position, goal, profile, RouteStrategy.FASTEST, lang)
            }
        } else if (onlineRoutingAllowed()) {
            withContext(Dispatchers.IO) {
                OsrmRouter.route(
                    http, fix.position, goal, NavigationController.mode,
                    profile.avoidHighways, profile.avoidTolls, profile.avoidFerries,
                )
            }
        } else {
            null
        }) ?: return
        NavigationController.begin(replanned, NavigationController.mode)
        _activeRoute.value = replanned
        _message.value = tr("Route neu berechnet", "Route recalculated")
    }

    // ---------- favorites/history ----------

    fun addFavorite(name: String, point: LatLng, category: String = "place") {
        viewModelScope.launch {
            favoritesRepo.add(name, point, category)
            _message.value = tr("Favorit gespeichert", "Favorite saved")
        }
    }

    fun removeFavorite(place: FavoritePlace) {
        viewModelScope.launch { favoritesRepo.remove(place) }
    }

    fun clearHistory() {
        viewModelScope.launch { historyRepo.clear() }
    }

    fun clearTrips() {
        viewModelScope.launch {
            tripRepo.clearAll()
            _message.value = tr("Statistik gelöscht", "Statistics deleted")
        }
    }

    fun deletePersonalData() {
        viewModelScope.launch {
            clearAllPersonalData(db)
            _message.value = tr("Persönliche Daten gelöscht", "Personal data deleted")
        }
    }

    // ---------- profiles ----------

    fun applyProfile(profile: NavigationProfile) {
        viewModelScope.launch {
            profileManager.apply(profile)
            _message.value = tr("Profil angewendet: ${profile.name}", "Profile applied: ${profile.name}")
        }
    }

    fun saveProfile(name: String) {
        viewModelScope.launch {
            profileManager.save(profileManager.snapshot(name))
            _message.value = tr("Profil gespeichert", "Profile saved")
        }
    }

    fun deleteProfile(profile: NavigationProfile) {
        viewModelScope.launch { profileManager.delete(profile.id) }
    }

    // ---------- updates & reports ----------

    fun checkForSoftwareUpdateManually() {
        viewModelScope.launch {
            val checker = UpdateChecker(getApplication(), http)
            runcatchingCheck(checker)
            _message.value = tr("Update-Prüfung abgeschlossen", "Update check finished")
        }
    }

    private suspend fun runcatchingCheck(checker: UpdateChecker) {
        runCatching { checker.checkSoftware() }
            .onSuccess { update ->
                _softwareUpdate.value = update?.let { it.versionName to it.apkUrl }
                if (update != null) _message.value = tr("Neue Version ${update.versionName} verfügbar", "New version ${update.versionName} available")
            }
            .onFailure { _message.value = "${tr("Update-Prüfung fehlgeschlagen", "Update check failed")}: ${it.message}" }
    }

    fun downloadSoftwareUpdate() {
        val target = _softwareUpdate.value ?: return
        viewModelScope.launch {
            val url = target.second
            val dir = File(getApplication<Application>().cacheDir, "updates").apply { mkdirs() }
            val apk = File(dir, "midonav-${target.first}.apk")
            var ok = false
            OkHttpDownloadClient(http).download(url, apk).collect { progress ->
                if (progress is DownloadProgress.Done) ok = true
                if (progress is DownloadProgress.Failed) _message.value = tr("Update-Download fehlgeschlagen", "Update download failed")
            }
            if (ok) {
                getApplication<Application>().getSharedPreferences(UpdateKit.PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(UpdateKit.KEY_APK_PATH, apk.absolutePath)
                    .putString(UpdateKit.KEY_APK_VERSION, target.first)
                    .apply()
                refreshPendingApk()
                _message.value = tr("Update heruntergeladen und geprüft — tippe auf Installieren", "Update downloaded and verified — tap Install")
            }
        }
    }

    private fun refreshPendingApk() {
        val prefs = getApplication<Application>()
            .getSharedPreferences(UpdateKit.PREFS_NAME, Context.MODE_PRIVATE)
        val path = prefs.getString(UpdateKit.KEY_APK_PATH, null)
        val version = prefs.getString(UpdateKit.KEY_APK_VERSION, null)
        _pendingApk.value = if (path != null && version != null && File(path).exists()) {
            File(path) to version
        } else {
            null
        }
    }

    fun installPendingApk() {
        val (file, _) = _pendingApk.value ?: return
        runCatching {
            val uri: Uri = FileProvider.getUriForFile(
                getApplication(), "dev.midonav.fileprovider", file,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            getApplication<Application>().startActivity(intent)
        }.onFailure { _message.value = "${tr("Installer konnte nicht geöffnet werden", "Could not open installer")}: ${it.message}" }
    }

    fun sendReport(lat: Double, lon: Double, text: String) {
        viewModelScope.launch {
            val result = OsmNotesReporter(http).fileReport(lat, lon, text)
            _message.value = when (result) {
                is OsmNotesReporter.Result.Sent -> tr("Meldung gesendet (OSM-Notiz #${result.noteId})", "Report sent (OSM note #${result.noteId})")
                is OsmNotesReporter.Result.Rejected -> result.reason
                is OsmNotesReporter.Result.Failed -> "${tr("Meldung fehlgeschlagen", "Report failed")}: ${result.message}"
            }
        }
    }

    fun openWebStyle(): String = MapStyles.ONLINE_STYLE_URL

    fun resetDefaults() {
        viewModelScope.launch {
            preferences.resetAll()
            _message.value = tr("Einstellungen zurückgesetzt", "Settings reset to defaults")
        }
    }

    // ---------- backup & restore (favorites, routes, profiles, fuel log) ----------

    suspend fun buildBackupJson(): String {
        val root = JSONObject()
            .put("app", "MidoNav")
            .put("version", 1)
            .put("exportedAt", System.currentTimeMillis())
        val favs = JSONArray()
        favorites.value.forEach { fav ->
            favs.put(
                JSONObject()
                    .put("name", fav.name).put("lat", fav.lat).put("lon", fav.lon)
                    .put("category", fav.category).put("note", fav.note),
            )
        }
        root.put("favorites", favs)
        val routes = JSONArray()
        savedRoutes.value.forEach { r ->
            routes.put(
                JSONObject()
                    .put("name", r.name).put("mode", r.mode).put("waypoints", r.waypoints)
                    .put("distanceMeters", r.distanceMeters).put("durationSeconds", r.durationSeconds),
            )
        }
        root.put("savedRoutes", routes)
        val profiles = JSONArray()
        profileManager.profiles.first().forEach { p ->
            profiles.put(
                JSONObject()
                    .put("id", p.id).put("name", p.name).put("mode", p.mode)
                    .put("avoidTolls", p.avoidTolls).put("avoidHighways", p.avoidHighways)
                    .put("avoidFerries", p.avoidFerries).put("voiceEnabled", p.voiceEnabled)
                    .put("voiceLanguage", p.voiceLanguage).put("uiLanguage", p.uiLanguage)
                    .put("mapStyle", p.mapStyle).put("nightMode", p.nightMode)
                    .put("downloadOnMobile", p.downloadOnMobile)
                    .put("fuelType", p.fuelType).put("rangeKm", p.rangeKm)
                    .put("emissionClass", p.emissionClass).put("firstRegistration", p.firstRegistration)
                    .put("maxSpeedKmh", p.maxSpeedKmh),
            )
        }
        root.put("profiles", profiles)
        root.put("fuelEntries", FuelLogStore.loadRaw(getApplication()))
        return root.toString(2)
    }

    /** Restores a backup created by [buildBackupJson]; returns a user message. */
    suspend fun importBackupJson(text: String): String {
        return try {
            val root = JSONObject(text)
            var favCount = 0
            root.optJSONArray("favorites")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    favoritesRepo.add(
                        o.optString("name").ifBlank { "Favorit" },
                        LatLng(o.optDouble("lat"), o.optDouble("lon")),
                        o.optString("category", "place"),
                        o.optString("note", ""),
                    )
                    favCount++
                }
            }
            var routeCount = 0
            root.optJSONArray("savedRoutes")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    savedRoutesRepo.save(
                        o.optString("name").ifBlank { "Route" },
                        o.optString("mode", "car"),
                        SavedRoutesRepository.decodeWaypoints(o.optString("waypoints")),
                        o.optDouble("distanceMeters"),
                        o.optDouble("durationSeconds"),
                    )
                    routeCount++
                }
            }
            root.optJSONArray("profiles")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    profileManager.save(
                        NavigationProfile(
                            id = o.optString("id").ifBlank { "profile-${System.currentTimeMillis()}-$i" },
                            name = o.optString("name").ifBlank { "Profil" },
                            mode = o.optString("mode", "car"),
                            avoidTolls = o.optBoolean("avoidTolls"),
                            avoidHighways = o.optBoolean("avoidHighways"),
                            avoidFerries = o.optBoolean("avoidFerries"),
                            voiceEnabled = o.optBoolean("voiceEnabled", true),
                            voiceLanguage = o.optString("voiceLanguage", "en"),
                            uiLanguage = o.optString("uiLanguage", "en"),
                            mapStyle = o.optString("mapStyle", "default"),
                            nightMode = o.optString("nightMode", "auto"),
                            downloadOnMobile = o.optBoolean("downloadOnMobile"),
                            fuelType = o.optString("fuelType", "Benzin"),
                            rangeKm = o.optInt("rangeKm"),
                            emissionClass = o.optString("emissionClass", ""),
                            firstRegistration = o.optInt("firstRegistration"),
                            maxSpeedKmh = o.optInt("maxSpeedKmh"),
                        ),
                    )
                }
            }
            root.optJSONArray("fuelEntries")?.let { FuelLogStore.saveRaw(getApplication(), it) }
            tr(
                "$favCount Favoriten und $routeCount Routen wiederhergestellt",
                "$favCount favorites and $routeCount routes restored",
            )
        } catch (e: Exception) {
            tr("Import fehlgeschlagen: ${e.message}", "Import failed: ${e.message}")
        }
    }
}
