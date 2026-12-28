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
import dev.midonav.routing.RoutePlanner
import dev.midonav.routing.RouteResult
import dev.midonav.routing.loader.CompactGraphFormat
import dev.midonav.routing.model.RoadGraph
import dev.midonav.routing.model.RouteStrategy
import dev.midonav.routing.model.VehicleProfile
import dev.midonav.routing.model.VehicleType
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val db = MidoNavDatabase.get(app)
    val preferences = AppPreferences(app)
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    val regionManager = RegionManager(app, OkHttpDownloadClient(http), db.regions())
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

    private val _routes = MutableStateFlow<List<RouteResult>>(emptyList())
    val routes: StateFlow<List<RouteResult>> = _routes

    private val _activeRoute = MutableStateFlow<RouteResult?>(null)
    val activeRoute: StateFlow<RouteResult?> = _activeRoute

    private val _downloadProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloadProgress: StateFlow<Map<String, Float>> = _downloadProgress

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

    init {
        viewModelScope.launch {
            locationProvider.flow().collect { fix ->
                _location.value = fix
                maybeReroute(fix)
            }
        }
        loadLastKnownLocation()
        refreshPendingApk()
    }

    private fun loadLastKnownLocation() {
        locationProvider.lastKnown()?.let { _location.value = it }
    }

    fun consumeMessage() {
        _message.value = null
    }

    // ---------- offline data ----------

    private suspend fun ensureGraphFor(point: LatLng): RoadGraph? = withContext(Dispatchers.IO) {
        val meta = regionManager.regionFor(point.latitude, point.longitude)
            ?: regionManager.installedMetas().singleOrNull()
            ?: return@withContext null
        graphCache[meta.regionId]?.let { return@withContext it }
        val file = regionManager.graphFile(meta.regionId) ?: return@withContext null
        runCatching { CompactGraphFormat.toGraph(file.readText()) }
            .getOrElse { _message.value = "Route data error: ${it.message}"; null }
            .also { if (it != null) graphCache[meta.regionId] = it }
    }

    private suspend fun ensurePlaceIndex(): OfflinePlaceIndex? = withContext(Dispatchers.IO) {
        val meta = _location.value?.let { regionManager.regionFor(it.position.latitude, it.position.longitude) }
            ?: regionManager.installedMetas().firstOrNull()
            ?: return@withContext null
        if (placeIndexRegionId == meta.regionId) return@withContext placeIndex
        val file = regionManager.placesFile(meta.regionId) ?: return@withContext null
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

    fun downloadRegion(entry: RegionCatalogEntry) {
        if (_downloadProgress.value.containsKey(entry.id)) return
        viewModelScope.launch {
            _downloadProgress.value = _downloadProgress.value + (entry.id to 0f)
            regionManager.downloadRegion(entry).collect { progress ->
                when (progress) {
                    is DownloadProgress.Running ->
                        _downloadProgress.value = _downloadProgress.value + (entry.id to progress.fraction)
                    is DownloadProgress.Done -> {
                        _downloadProgress.value = _downloadProgress.value - entry.id
                        graphCache.remove(entry.id)
                        placeIndexRegionId = null
                        _message.value = "${entry.name} downloaded"
                    }
                    is DownloadProgress.Failed -> {
                        _downloadProgress.value = _downloadProgress.value - entry.id
                        _message.value = "Download failed: ${progress.error.message}"
                    }
                }
            }
        }
    }

    fun deleteRegion(entry: RegionCatalogEntry) {
        viewModelScope.launch {
            regionManager.deleteRegion(entry.id)
            graphCache.remove(entry.id)
            placeIndexRegionId = null
            _message.value = "${entry.name} deleted"
        }
    }

    // ---------- search ----------

    fun search(query: String, category: String? = null) {
        viewModelScope.launch {
            val index = ensurePlaceIndex()
            val photon = runCatching { PhotonFactory.create(http) }.getOrNull()
            val service = SearchService({ index }, photon)
            val near = _location.value?.position
            val onlineEnabled = preferences.onlineSearch.first() &&
                (isOnWifi() || preferences.downloadOnMobile.first())
            val lang = preferences.uiLanguage.first().code
            _searchResults.value = service.search(query, near, category, null, onlineEnabled, lang)
            if (query.isNotBlank()) historyRepo.record(query, near)
        }
    }

    private fun isOnWifi(): Boolean = runCatching {
        dev.midonav.core.connectivity.ConnectivityMonitor(getApplication()).current().isWifi
    }.getOrDefault(false)

    fun clearSearchResults() {
        _searchResults.value = emptyList()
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
            val graph = ensureGraphFor(from)
            if (graph == null) {
                _routes.value = emptyList()
                _message.value = "No route data for this area — download a region first"
                return@launch
            }
            val lang = preferences.voiceLanguage.first()
            val profile = VehicleProfile.forVehicle(
                vehicleType(mode),
                preferences.avoidHighways.first(),
                preferences.avoidTolls.first(),
                preferences.avoidFerries.first(),
            )
            val planner = RoutePlanner(graph)
            val allStops = listOf(from) + stops
            val loadedIndex = if (includeChargingStop) ensurePlaceIndex() else null

            val results = withContext(Dispatchers.Default) {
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
            _routes.value = results
            _activeRoute.value = results.firstOrNull()
            if (results.isEmpty()) _message.value = "No route found"
            else _message.value = "Route with ${results.size} option(s) ready"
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

    fun saveCurrentRoute(name: String, mode: String, waypoints: List<LatLng>) {
        val route = _activeRoute.value ?: return
        viewModelScope.launch {
            savedRoutesRepo.save(name.ifBlank { "Route" }, mode, waypoints, route.distanceMeters, route.durationSeconds)
            _message.value = "Route saved"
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

    private suspend fun maybeReroute(fix: LocationFix) {
        val route = NavigationController.activeRoute ?: return
        val state = NavigationController.currentState() ?: return
        if (!state.offRoute) return
        val now = System.currentTimeMillis()
        if (now - lastRerouteAt < 20_000) return
        lastRerouteAt = now
        val goal = route.points.lastOrNull() ?: return
        val graph = ensureGraphFor(fix.position) ?: return
        val lang = preferences.voiceLanguage.first()
        val profile = VehicleProfile.forVehicle(vehicleType(NavigationController.mode))
        val replanned = withContext(Dispatchers.Default) {
            RoutePlanner(graph).route(fix.position, goal, profile, RouteStrategy.FASTEST, lang)
        } ?: return
        NavigationController.begin(replanned, NavigationController.mode)
        _activeRoute.value = replanned
        _message.value = "Route recalculated"
    }

    // ---------- favorites/history ----------

    fun addFavorite(name: String, point: LatLng, category: String = "place") {
        viewModelScope.launch {
            favoritesRepo.add(name, point, category)
            _message.value = "Favorite saved"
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
            _message.value = "Statistics deleted"
        }
    }

    fun deletePersonalData() {
        viewModelScope.launch {
            clearAllPersonalData(db)
            _message.value = "Personal data deleted"
        }
    }

    // ---------- profiles ----------

    fun applyProfile(profile: NavigationProfile) {
        viewModelScope.launch {
            profileManager.apply(profile)
            _message.value = "Profile applied: ${profile.name}"
        }
    }

    fun saveProfile(name: String) {
        viewModelScope.launch {
            profileManager.save(profileManager.snapshot(name))
            _message.value = "Profile saved"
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
            _message.value = "Update check finished"
        }
    }

    private suspend fun runcatchingCheck(checker: UpdateChecker) {
        runCatching { checker.checkSoftware() }
            .onSuccess { update ->
                _softwareUpdate.value = update?.let { it.versionName to it.apkUrl }
                if (update != null) _message.value = "New version ${update.versionName} available"
            }
            .onFailure { _message.value = "Update check failed: ${it.message}" }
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
                if (progress is DownloadProgress.Failed) _message.value = "Update download failed"
            }
            if (ok) {
                getApplication<Application>().getSharedPreferences(UpdateKit.PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(UpdateKit.KEY_APK_PATH, apk.absolutePath)
                    .putString(UpdateKit.KEY_APK_VERSION, target.first)
                    .apply()
                refreshPendingApk()
                _message.value = "Update downloaded and verified — tap Install"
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
        }.onFailure { _message.value = "Could not open installer: ${it.message}" }
    }

    fun sendReport(lat: Double, lon: Double, text: String) {
        viewModelScope.launch {
            val result = OsmNotesReporter(http).fileReport(lat, lon, text)
            _message.value = when (result) {
                is OsmNotesReporter.Result.Sent -> "Report sent (OSM note #${result.noteId})"
                is OsmNotesReporter.Result.Rejected -> result.reason
                is OsmNotesReporter.Result.Failed -> "Report failed: ${result.message}"
            }
        }
    }

    fun openWebStyle(): String = MapStyles.ONLINE_STYLE_URL
}
