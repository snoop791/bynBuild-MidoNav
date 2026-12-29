package dev.midonav.offline

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.StatFs
import dev.midonav.core.model.LatLng
import dev.midonav.core.model.distanceTo
import dev.midonav.core.network.DownloadClient
import dev.midonav.core.network.DownloadProgress
import dev.midonav.core.security.Hashing
import dev.midonav.core.security.SignatureVerifier
import dev.midonav.core.security.checksumMatches
import dev.midonav.storage.InstalledRegion
import dev.midonav.storage.RegionDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipInputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Progress snapshot emitted while a tile region is being downloaded. */
data class TileDownloadProgress(
    val doneTiles: Int,
    val totalTiles: Int,
    val downloadedBytes: Long,
) {
    val fraction: Float get() = if (totalTiles > 0) doneTiles.toFloat() / totalTiles else 0f
}

/** Metadata of an installed region pack (stored in <region>/installed-meta.json). */
data class PackMeta(
    val regionId: String,
    val version: String,
    val dataDate: String,
    val sha256: String,
    val sizeBytes: Long,
    val tilesFileName: String?,
    val minLat: Double,
    val minLon: Double,
    val maxLat: Double,
    val maxLon: Double,
    /** Highest zoom level included (tile downloads); 0 for legacy zip packs. */
    val maxZoom: Int = 0,
    /** Number of tiles stored in the pack (tile downloads); 0 if unknown. */
    val tileCount: Int = 0,
) {
    fun contains(lat: Double, lon: Double): Boolean =
        lat in minLat..maxLat && lon in minLon..maxLon

    val area: Double get() = (maxLat - minLat) * (maxLon - minLon)
}

/**
 * Downloads, verifies and atomically installs offline region packs.
 *
 * Safety properties:
 *  - resumable downloads (HTTP Range via [DownloadClient]),
 *  - SHA-256 verification of the pack file before anything is installed,
 *  - optional RSA signature verification with the public key bundled in the
 *    APK assets (never a network-fetched key),
 *  - zip-slip protection, required-file validation,
 *  - atomic directory swap: a failed update keeps the previous version
 *    intact (rollback), and the Room row is only updated after success.
 */
class RegionManager(
    private val context: Context,
    private val downloadClient: DownloadClient,
    private val regionDao: RegionDao,
    private val http: OkHttpClient = OkHttpClient(),
) {
    val regionsRoot: File = File(context.filesDir, "regions").apply { mkdirs() }

    fun regionDir(id: String): File = File(regionsRoot, id)
    fun isInstalled(id: String): Boolean = File(regionDir(id), INSTALLED_META).isFile

    fun installedMeta(id: String): PackMeta? {
        val metaFile = File(regionDir(id), INSTALLED_META)
        if (!metaFile.isFile) return null
        return runCatching {
            val o = JSONObject(metaFile.readText())
            PackMeta(
                regionId = o.getString("regionId"),
                version = o.getString("version"),
                dataDate = o.optString("dataDate", ""),
                sha256 = o.optString("sha256", ""),
                sizeBytes = o.optLong("sizeBytes", 0L),
                tilesFileName = o.optString("tilesFileName", "").ifBlank { null },
                minLat = o.getDouble("minLat"), minLon = o.getDouble("minLon"),
                maxLat = o.getDouble("maxLat"), maxLon = o.getDouble("maxLon"),
                maxZoom = o.optInt("maxZoom", 0),
                tileCount = o.optInt("tileCount", 0),
            )
        }.getOrNull()
    }

    fun installedMetas(): List<PackMeta> =
        regionsRoot.listFiles().orEmpty().mapNotNull { dir -> if (dir.isDirectory) installedMeta(dir.name) else null }

    /** Smallest installed region covering the point (most specific wins). */
    fun regionFor(lat: Double, lon: Double): PackMeta? =
        installedMetas().filter { it.contains(lat, lon) }.minByOrNull { it.area }

    fun graphFile(regionId: String): File? =
        File(regionDir(regionId), "graph.json").takeIf { it.isFile }

    fun placesFile(regionId: String): File? =
        File(regionDir(regionId), "places.json").takeIf { it.isFile }

    fun tilesFile(regionId: String): File? {
        val meta = installedMeta(regionId)
        val preferred = meta?.tilesFileName?.let { File(regionDir(regionId), it) }
        if (preferred != null && preferred.isFile) return preferred
        return listOf("tiles.mbtiles", "tiles.pmtiles").map { File(regionDir(regionId), it) }.firstOrNull { it.isFile }
    }

    fun totalInstalledBytes(): Long =
        regionsRoot.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun freeBytes(): Long = runCatching {
        val stat = StatFs(context.filesDir.path)
        stat.availableBytes
    }.getOrDefault(0L)

    /**
     * Downloads the pack for [entry] (resumable), verifies it and installs it
     * atomically. Emits progress; a [DownloadProgress.Done] means the region
     * is live on disk and recorded in Room.
     */
    fun downloadRegion(
        entry: RegionCatalogEntry,
        baseUrl: String = RegionCatalog.DEFAULT_PACK_BASE_URL,
    ): Flow<DownloadProgress> = flow {
        val target = partFile(entry)
        downloadClient.download(entry.packUrl(baseUrl), target, entry.sha256).collect { progress ->
            when (progress) {
                is DownloadProgress.Running -> emit(progress)
                is DownloadProgress.Failed -> emit(progress)
                is DownloadProgress.Done -> {
                    installPackZip(target, entry)
                    emit(DownloadProgress.Done(regionDir(entry.id), target.length()))
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    // ---------------------------------------------------------------
    // On-device tile pack builder (the working offline download path)
    // ---------------------------------------------------------------

    private data class PlanetTiles(
        val template: String,
        val version: String,
        val vectorLayersJson: String?,
    )

    /**
     * Downloads every vector tile of [entry] up to [maxZoom] from the live
     * OpenFreeMap planet tileset and assembles a standard .mbtiles file on
     * the device. This replaces the old publisher-ZIP download, whose
     * default base URL pointed at a repository that does not exist, so
     * downloads always failed.
     *
     * Resumable: tiles already present in the staging .mbtiles are kept
     * (cancelling and restarting continues where it stopped). The finished
     * pack is activated atomically; a failed attempt never touches a
     * previously installed region.
     */
    suspend fun downloadRegionTiles(
        entry: RegionCatalogEntry,
        maxZoom: Int,
        onProgress: (TileDownloadProgress) -> Unit = {},
    ): PackMeta = withContext(Dispatchers.IO) {
        val zoom = maxZoom.coerceIn(TileMath.MIN_ZOOM, TileMath.MAX_SUPPORTED_ZOOM)
        val planet = fetchPlanetTiles()
        val tiles = TileMath.tiles(entry, zoom)
        require(tiles.isNotEmpty()) { "Region ${entry.name} contains no tiles" }

        val staging = File(regionsRoot, "${entry.id}.staging").apply { mkdirs() }
        val dbFile = File(staging, "tiles.mbtiles")
        val db = openOrCreateMbTiles(dbFile, entry, zoom, planet)
        val done = AtomicInteger(0)
        val bytes = AtomicLong(0)
        try {
            onProgress(TileDownloadProgress(0, tiles.size, 0L))
            for (chunk in tiles.chunked(4)) {
                currentCoroutineContext().ensureActive()
                // Resume support: skip tiles already stored in the staging file.
                val missing = ArrayList<TileCoord>(chunk.size)
                for (tile in chunk) {
                    if (tileExists(db, tile)) done.incrementAndGet() else missing.add(tile)
                }
                val fetched: Map<TileCoord, ByteArray?> = if (missing.isEmpty()) {
                    emptyMap()
                } else {
                    coroutineScope {
                        missing.map { tile ->
                            async { tile to fetchTileBytes(planet.template, tile) }
                        }.awaitAll().toMap()
                    }
                }
                db.beginTransaction()
                try {
                    for ((tile, data) in fetched) {
                        if (data != null && data.isNotEmpty()) {
                            insertTile(db, tile, data)
                            bytes.addAndGet(data.size.toLong())
                        }
                        done.incrementAndGet()
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
                onProgress(TileDownloadProgress(done.get(), tiles.size, bytes.get()))
            }
        } catch (t: Throwable) {
            runCatching { db.close() }
            throw t
        }
        db.close()

        // Tiles alone make a map to look at, not to navigate with. Small and
        // medium regions therefore also fetch their offline search index and
        // routing graph (Overpass) during the same download. Large
        // states/countries would exceed Overpass time/memory limits; they
        // stay tiles-only and rely on the online search/routing services.
        // A failure here must never fail the tile download itself.
        if (bboxAreaKm2(entry) <= 2000.0) {
            runCatching { fetchPlaces(entry)?.let { File(staging, "places.json").writeText(it.toString()) } }
            runCatching { fetchGraph(entry)?.let { File(staging, "graph.json").writeText(it.toString()) } }
        }
        if (!File(staging, "places.json").isFile && bboxAreaKm2(entry) > 2000.0) {
            // Large regions: stream the catalog's Geofabrik PBF extract and
            // pull the search index straight out of it (single HTTPS stream,
            // no temp file). This is what makes offline search work after
            // downloading a whole state/country, not just the surroundings.
            runCatching { fetchPlacesFromPbf(entry, staging) }
        }
        if (!File(staging, "places.json").isFile) {
            // Last resort: derive places from the vector tiles just downloaded.
            runCatching { buildPlacesFromMvt(dbFile, staging) }
        }

        val sha = Hashing.sha256(dbFile)
        val meta = PackMeta(
            regionId = entry.id,
            version = planet.version,
            dataDate = entry.dataDate,
            sha256 = sha,
            sizeBytes = dbFile.length(),
            tilesFileName = "tiles.mbtiles",
            minLat = entry.minLat, minLon = entry.minLon,
            maxLat = entry.maxLat, maxLon = entry.maxLon,
            maxZoom = zoom,
            tileCount = tiles.size,
        )
        writeInstalledMeta(staging, meta)
        activateStaging(staging, entry.id)
        regionDao.upsert(
            InstalledRegion(
                regionId = entry.id, name = entry.name, version = planet.version,
                dataDate = entry.dataDate, packSha256 = sha, sizeBytes = dbFile.length(),
            ),
        )
        meta
    }

    // ---------------------------------------------------------------
    // Offline search + routing data via Overpass (small/medium regions)
    // ---------------------------------------------------------------

    private fun bboxAreaKm2(entry: RegionCatalogEntry): Double {
        val midLatRad = Math.toRadians((entry.minLat + entry.maxLat) / 2.0)
        val widthKm = (entry.maxLon - entry.minLon) * 111.32 * kotlin.math.cos(midLatRad)
        val heightKm = (entry.maxLat - entry.minLat) * 110.57
        return widthKm * heightKm
    }

    private fun bboxString(entry: RegionCatalogEntry): String = String.format(
        java.util.Locale.US, "%.6f,%.6f,%.6f,%.6f",
        entry.minLat, entry.minLon, entry.maxLat, entry.maxLon,
    )

    private suspend fun fetchOverpass(query: String): JSONObject = withContext(Dispatchers.IO) {
        val body = FormBody.Builder().add("data", query).build()
        val request = Request.Builder()
            .url("https://overpass-api.de/api/interpreter")
            .header("User-Agent", "MidoNav/1.1.0 (Android offline data builder)")
            .post(body)
            .build()
        val call = http.newCall(request)
        call.timeout().timeout(240_000, TimeUnit.MILLISECONDS)
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) throw IOException("Overpass HTTP ${response.code}")
                val text = response.body?.string() ?: throw IOException("Overpass empty answer")
                JSONObject(text)
            }
        } catch (e: Exception) {
            call.cancel()
            throw e
        }
    }

    private suspend fun fetchPlaces(entry: RegionCatalogEntry): JSONArray? {
        val bbox = bboxString(entry)
        val query = "[out:json][timeout:150];(" +
            "nwr[\"addr:street\"][\"addr:housenumber\"]($bbox);" +
            "nwr[\"amenity\"~\"fuel|parking|restaurant|cafe|hospital|pharmacy|charging_station\"]($bbox);" +
            "nwr[\"tourism\"=\"hotel\"]($bbox);" +
            "nwr[\"railway\"=\"station\"]($bbox);" +
            "nwr[\"aeroway\"=\"aerodrome\"]($bbox);" +
            "nwr[\"shop\"][\"name\"]($bbox);" +
            ");out center tags 100000;"
        val elements = fetchOverpass(query).optJSONArray("elements") ?: return null
        if (elements.length() > 150_000) return null
        val places = JSONArray()
        for (i in 0 until elements.length()) {
            if (places.length() >= 100_000) break
            val el = elements.optJSONObject(i) ?: continue
            val center = el.optJSONObject("center")
            val lat = if (center != null) center.optDouble("lat", Double.NaN) else el.optDouble("lat", Double.NaN)
            val lon = if (center != null) center.optDouble("lon", Double.NaN) else el.optDouble("lon", Double.NaN)
            if (lat.isNaN() || lon.isNaN()) continue
            val tagsJson = el.optJSONObject("tags") ?: continue
            val tags = HashMap<String, String>()
            tagsJson.keys().forEach { k -> tags[k] = tagsJson.optString(k) }
            placeJson("${el.optString("type")}/${el.optLong("id")}", lat, lon, tags)?.let { places.put(it) }
        }
        return places.takeIf { it.length() > 0 }
    }

    private fun placeJson(id: String, lat: Double, lon: Double, tags: Map<String, String>): JSONObject? {
        fun tag(key: String): String = tags[key] ?: ""
        val street = tag("addr:street").takeIf { it.isNotBlank() }
        val houseNumber = tag("addr:housenumber").takeIf { it.isNotBlank() }
        val name = tag("name").ifBlank {
            listOfNotNull(street, houseNumber).joinToString(" ")
        }.ifBlank { tag("operator") }
        if (name.isBlank()) return null
        val place = JSONObject()
            .put("id", id)
            .put("name", name)
            .put("category", categoryOf(tags))
            .put("lat", lat)
            .put("lon", lon)
        street?.let { place.put("street", it) }
        houseNumber?.let { place.put("houseNumber", it) }
        listOf("addr:city", "addr:town", "addr:village")
            .firstNotNullOfOrNull { tag(it).takeIf { s -> s.isNotBlank() } }
            ?.let { place.put("city", it) }
        tag("addr:postcode").takeIf { it.isNotBlank() }?.let { place.put("postcode", it) }
        tag("operator").takeIf { it.isNotBlank() }?.let { place.put("operator", it) }
        tag("phone").ifBlank { tag("contact:phone") }.takeIf { it.isNotBlank() }?.let { place.put("phone", it) }
        tag("website").ifBlank { tag("contact:website") }.takeIf { it.isNotBlank() }?.let { place.put("website", it) }
        return place
    }

    private fun categoryOf(tags: Map<String, String>): String = when (tags["amenity"]) {
        "fuel" -> "fuel"
        "parking" -> "parking"
        "restaurant", "fast_food" -> "restaurant"
        "cafe" -> "cafe"
        "hospital" -> "hospital"
        "pharmacy" -> "pharmacy"
        "charging_station" -> "charging_station"
        else -> when {
            tags["tourism"] == "hotel" -> "hotel"
            tags["railway"] == "station" -> "station"
            tags["aeroway"] == "aerodrome" -> "airport"
            !tags["shop"].isNullOrBlank() -> "shop"
            else -> "address"
        }
    }

    private suspend fun fetchGraph(entry: RegionCatalogEntry): JSONObject? {
        val bbox = bboxString(entry)
        val query = "[out:json][timeout:180];way[\"highway\"]($bbox);out body;>;out skel qt;"
        val elements = fetchOverpass(query).optJSONArray("elements") ?: return null
        if (elements.length() > 1_200_000) return null
        val nodes = HashMap<Long, LatLng>()
        val ways = ArrayList<JSONObject>()
        for (i in 0 until elements.length()) {
            val el = elements.optJSONObject(i) ?: continue
            when (el.optString("type")) {
                "node" -> nodes[el.optLong("id")] = LatLng(el.optDouble("lat"), el.optDouble("lon"))
                "way" -> ways.add(el)
            }
        }
        val edges = JSONArray()
        val usedNodes = LinkedHashSet<Long>()
        var edgeId = 1L
        for (way in ways) {
            if (edges.length() > 500_000) return null
            val tags = way.optJSONObject("tags") ?: continue
            val highway = tags.optString("highway")
            val cls = roadClassOf(highway) ?: continue
            val access = accessOf(tags, highway, cls)
            if (access.isEmpty()) continue
            val ids = way.optJSONArray("nodes") ?: continue
            val onewayRaw = tags.optString("oneway")
            val reversed = onewayRaw == "-1"
            val oneway = onewayRaw == "yes" || onewayRaw == "true" || reversed ||
                tags.optString("junction") == "roundabout"
            val maxSpeed = maxSpeedOf(tags.optString("maxspeed"))
            val name = tags.optString("name")
            val accJson = JSONArray()
            access.forEach { accJson.put(it) }
            for (j in 0 until ids.length() - 1) {
                val a = ids.optLong(j)
                val b = ids.optLong(j + 1)
                val pa = nodes[a] ?: continue
                val pb = nodes[b] ?: continue
                val dist = pa.distanceTo(pb)
                if (dist < 0.5) continue
                val edge = JSONObject()
                    .put("id", edgeId++)
                    .put("from", if (reversed) b else a)
                    .put("to", if (reversed) a else b)
                    .put("dist", kotlin.math.round(dist * 10) / 10.0)
                    .put("cls", cls)
                    .put("max", maxSpeed)
                    .put("oneway", oneway)
                    .put("acc", accJson)
                    .put("toll", tags.optString("toll") == "yes")
                    .put("ferry", false)
                    .put("name", if (name.isNotBlank()) JSONObject().put("de", name) else JSONObject())
                edges.put(edge)
                usedNodes.add(a)
                usedNodes.add(b)
            }
        }
        if (edges.length() == 0) return null
        val nodesJson = JSONArray()
        for (id in usedNodes) {
            val p = nodes[id] ?: continue
            nodesJson.put(
                JSONObject().put("id", id).put("lat", p.latitude).put("lon", p.longitude).put("r", false),
            )
        }
        return JSONObject()
            .put("region", entry.id)
            .put("generator", "midonav-overpass/1.0")
            .put("nodes", nodesJson)
            .put("edges", edges)
            .put("restrictions", JSONArray())
    }

    private fun roadClassOf(highway: String): String? = when (highway) {
        "motorway", "motorway_link" -> "MOTORWAY"
        "trunk", "trunk_link" -> "TRUNK"
        "primary", "primary_link" -> "PRIMARY"
        "secondary", "secondary_link" -> "SECONDARY"
        "tertiary", "tertiary_link" -> "TERTIARY"
        "residential" -> "RESIDENTIAL"
        "living_street" -> "LIVING_STREET"
        "service" -> "SERVICE"
        "unclassified" -> "UNCLASSIFIED"
        "track" -> "TRACK"
        "pedestrian" -> "PEDESTRIAN"
        "footway", "path", "cycleway", "steps", "corridor", "bridleway", "crossing" -> "PATH"
        else -> null
    }

    private fun accessOf(tags: JSONObject, highway: String, cls: String): List<String> {
        fun tag(key: String): String = tags.optString(key)
        if (tag("access") == "no" || tag("access") == "private") return emptyList()
        val acc = mutableSetOf<String>()
        when (highway) {
            "cycleway" -> acc += listOf("bike", "foot")
            "footway", "pedestrian", "steps", "corridor", "bridleway", "crossing" -> acc += listOf("foot", "hiking")
            "path" -> acc += listOf("foot", "hiking", "bike")
            else -> when (cls) {
                "MOTORWAY", "TRUNK" -> acc += listOf("car", "motorcycle")
                "TRACK" -> acc += listOf("foot", "hiking", "bike")
                "PEDESTRIAN" -> acc += listOf("foot", "hiking")
                else -> acc += listOf("car", "motorcycle", "bike", "foot")
            }
        }
        if (tag("motor_vehicle") == "no") { acc.remove("car"); acc.remove("motorcycle") }
        if (tag("motorcycle") == "no") acc.remove("motorcycle")
        if (tag("bicycle") == "no") acc.remove("bike")
        if (tag("foot") == "no") acc.remove("foot")
        if (tag("hiking") == "no") acc.remove("hiking")
        if (tag("vehicle") == "no") { acc.remove("car"); acc.remove("motorcycle"); acc.remove("bike") }
        return acc.toList()
    }

    private fun maxSpeedOf(raw: String): Double = when (raw) {
        "DE:motorway" -> 130.0
        "DE:rural" -> 100.0
        "DE:urban" -> 50.0
        "walk" -> 5.0
        else -> raw.toDoubleOrNull() ?: 0.0
    }

    /**
     * Streams the catalog entry's Geofabrik PBF extract and extracts a search
     * index (places.json) for large regions where Overpass would be too big.
     */
    private suspend fun fetchPlacesFromPbf(entry: RegionCatalogEntry, stagingDir: File): Boolean =
        withContext(Dispatchers.IO) {
            if (entry.sourcePbfUrl.isBlank()) return@withContext false
            val request = Request.Builder()
                .url(entry.sourcePbfUrl)
                .header("User-Agent", "MidoNav/1.1.0 (Android offline data builder)")
                .build()
            val parentJob = coroutineContext[Job]
            val places = http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("PBF HTTP ${response.code}")
                val stream = response.body?.byteStream()?.buffered()
                    ?: throw IOException("PBF empty answer")
                OsmPbfParser.parsePlaces(stream, maxPlaces = 150_000) {
                    parentJob?.isActive == true
                }
            }
            if (places.isEmpty()) return@withContext false
            val arr = JSONArray()
            places.forEachIndexed { idx, p ->
                placeJson("pbf/$idx", p.lat, p.lon, p.tags)?.let { arr.put(it) }
            }
            if (arr.length() == 0) return@withContext false
            File(stagingDir, "places.json").writeText(arr.toString())
            true
        }

    /**
     * Builds (or rebuilds) places.json for an installed region from its
     * downloaded vector tiles. Used lazily on first offline search for
     * regions that were downloaded as tiles only.
     */
    suspend fun buildPlacesFromTilesIfMissing(regionId: String): Boolean = withContext(Dispatchers.IO) {
        if (placesFile(regionId) != null) return@withContext true
        val tiles = tilesFile(regionId) ?: return@withContext false
        buildPlacesFromMvt(tiles, regionDir(regionId))
    }

    private suspend fun buildPlacesFromMvt(dbFile: File, outDir: File): Boolean = withContext(Dispatchers.IO) {
        if (!dbFile.isFile) return@withContext false
        val db = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)
        try {
            var maxZoom = -1
            db.rawQuery("SELECT MAX(zoom_level) FROM tiles", null).use { c ->
                if (c.moveToFirst()) maxZoom = c.getInt(0)
            }
            if (maxZoom < 0) return@withContext false
            val seen = HashSet<String>()
            val arr = JSONArray()
            db.rawQuery(
                "SELECT tile_column, tile_row, tile_data FROM tiles WHERE zoom_level = ?",
                arrayOf(maxZoom.toString()),
            ).use { cursor ->
                while (cursor.moveToNext() && arr.length() < 80_000) {
                    val tx = cursor.getInt(0)
                    val tmsRow = cursor.getInt(1)
                    val ty = (1 shl maxZoom) - 1 - tmsRow
                    val data = cursor.getBlob(2) ?: continue
                    for (p in MvtParser.parseTilePlaces(data, maxZoom, tx, ty)) {
                        val key = "${p.name.lowercase()}|" +
                            "${kotlin.math.round(p.lat * 10000)}|${kotlin.math.round(p.lon * 10000)}"
                        if (!seen.add(key)) continue
                        val o = JSONObject()
                            .put("id", "mvt/${seen.size}")
                            .put("name", p.name)
                            .put("category", p.category)
                            .put("lat", p.lat)
                            .put("lon", p.lon)
                        p.street?.let { o.put("street", it) }
                        p.houseNumber?.let { o.put("houseNumber", it) }
                        arr.put(o)
                        if (arr.length() >= 80_000) break
                    }
                }
            }
            if (arr.length() == 0) return@withContext false
            File(outDir, "places.json").writeText(arr.toString())
            true
        } finally {
            db.close()
        }
    }

    private fun fetchPlanetTiles(): PlanetTiles {
        val request = Request.Builder()
            .url(RegionCatalog.TILEJSON_URL)
            .header("User-Agent", "MidoNav/1.0 (Android offline map builder)")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Map tile service answered HTTP ${response.code}")
            }
            val body = response.body?.string()
                ?: throw IOException("Map tile service returned an empty answer")
            val json = JSONObject(body)
            val tiles = json.optJSONArray("tiles")
                ?: throw IOException("Map tile service returned no tile URL")
            val template = tiles.optString(0).takeIf { it.isNotBlank() }
                ?: throw IOException("Map tile service returned no tile URL")
            val segments = template.split('/')
            val planetIndex = segments.indexOf("planet")
            val version = segments.getOrNull(planetIndex + 1)?.takeIf { it.isNotBlank() } ?: "live"
            val vectorLayers = json.optJSONArray("vector_layers")?.toString()
            return PlanetTiles(template, version, vectorLayers)
        }
    }

    private suspend fun fetchTileBytes(template: String, tile: TileCoord): ByteArray? =
        suspendCancellableCoroutine { cont ->
            val url = template
                .replace("{z}", tile.z.toString())
                .replace("{x}", tile.x.toString())
                .replace("{y}", tile.y.toString())
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "MidoNav/1.0 (Android offline map builder)")
                .build()
            val call = http.newCall(request)
            call.timeout().timeout(30_000, TimeUnit.MILLISECONDS)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    response.use { resp ->
                        when {
                            resp.code == 404 -> if (cont.isActive) cont.resume(null)
                            !resp.isSuccessful -> if (cont.isActive) {
                                cont.resumeWithException(
                                    IOException("HTTP ${resp.code} for tile ${tile.z}/${tile.x}/${tile.y}"),
                                )
                            }
                            else -> if (cont.isActive) cont.resume(resp.body?.bytes())
                        }
                    }
                }
            })
        }

    private fun openOrCreateMbTiles(
        file: File,
        entry: RegionCatalogEntry,
        maxZoom: Int,
        planet: PlanetTiles,
    ): SQLiteDatabase {
        if (file.isFile && file.length() > 0) {
            val existing = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE)
            val storedVersion = runCatching {
                existing.rawQuery("SELECT value FROM metadata WHERE name='planet_version'", null).use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull()
            if (storedVersion == planet.version) return existing
            existing.close()
            file.delete()
        }
        val db = SQLiteDatabase.openOrCreateDatabase(file.path, null)
        db.execSQL("CREATE TABLE IF NOT EXISTS metadata (name TEXT, value TEXT)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS tiles " +
                "(zoom_level INTEGER, tile_column INTEGER, tile_row INTEGER, tile_data BLOB)",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS tile_index " +
                "ON tiles (zoom_level, tile_column, tile_row)",
        )
        fun meta(name: String, value: String) {
            db.execSQL("INSERT OR REPLACE INTO metadata VALUES (?,?)", arrayOf(name, value))
        }
        meta("name", entry.name)
        meta("format", "pbf")
        meta("bounds", "${entry.minLon},${entry.minLat},${entry.maxLon},${entry.maxLat}")
        meta(
            "center",
            "${(entry.minLon + entry.maxLon) / 2},${(entry.minLat + entry.maxLat) / 2},$maxZoom",
        )
        meta("minzoom", "0")
        meta("maxzoom", maxZoom.toString())
        meta("planet_version", planet.version)
        planet.vectorLayersJson?.let { meta("json", it) }
        return db
    }

    private fun tileExists(db: SQLiteDatabase, tile: TileCoord): Boolean =
        db.rawQuery(
            "SELECT 1 FROM tiles WHERE zoom_level=? AND tile_column=? AND tile_row=? LIMIT 1",
            arrayOf(tile.z.toString(), tile.x.toString(), TileMath.tmsRow(tile.y, tile.z).toString()),
        ).use { it.moveToFirst() }

    private fun insertTile(db: SQLiteDatabase, tile: TileCoord, data: ByteArray) {
        val values = ContentValues().apply {
            put("zoom_level", tile.z)
            put("tile_column", tile.x)
            put("tile_row", TileMath.tmsRow(tile.y, tile.z))
            put("tile_data", data)
        }
        db.insertWithOnConflict("tiles", null, values, SQLiteDatabase.CONFLICT_IGNORE)
    }

    private fun writeInstalledMeta(dir: File, meta: PackMeta) {
        File(dir, INSTALLED_META).writeText(
            JSONObject()
                .put("regionId", meta.regionId).put("version", meta.version)
                .put("dataDate", meta.dataDate).put("sha256", meta.sha256)
                .put("sizeBytes", meta.sizeBytes).put("tilesFileName", meta.tilesFileName)
                .put("minLat", meta.minLat).put("minLon", meta.minLon)
                .put("maxLat", meta.maxLat).put("maxLon", meta.maxLon)
                .put("maxZoom", meta.maxZoom).put("tileCount", meta.tileCount)
                .toString(),
        )
    }

    private fun activateStaging(staging: File, regionId: String) {
        val live = regionDir(regionId)
        val backup = File(regionsRoot, "$regionId.backup")
        backup.deleteRecursively()
        val hadPrevious = live.exists()
        try {
            if (hadPrevious) check(live.renameTo(backup)) { "could not stash previous region" }
            check(staging.renameTo(live)) { "could not activate new region" }
            backup.deleteRecursively()
        } catch (t: Throwable) {
            if (hadPrevious && backup.exists() && !live.exists()) backup.renameTo(live)
            staging.deleteRecursively()
            throw t
        }
    }

    private fun partFile(entry: RegionCatalogEntry): File {
        val dir = File(context.cacheDir, "packs").apply { mkdirs() }
        return File(dir, "${entry.id}-${entry.version}.zip.part")
    }

    /** Verifies and installs a downloaded pack zip. Throws on any problem. */
    suspend fun installPackZip(zip: File, entry: RegionCatalogEntry): PackMeta = withContext(Dispatchers.IO) {
        require(zip.isFile && zip.length() > 0) { "pack file missing or empty" }
        val sha = Hashing.sha256(zip)
        entry.sha256?.let { expected ->
            require(checksumMatches(expected, sha)) { "pack SHA-256 mismatch" }
        }
        verifySignature(zip, entry)

        val staging = File(regionsRoot, "${entry.id}.staging")
        staging.deleteRecursively()
        staging.mkdirs()
        unzipInto(zip, staging)

        // Required pack contents (see PIPELINE.md). Fail before touching live data.
        require(File(staging, "graph.json").isFile) { "pack has no graph.json" }
        require(File(staging, "places.json").isFile) { "pack has no places.json" }
        val tiles = listOf("tiles.mbtiles", "tiles.pmtiles").map { File(staging, it) }.firstOrNull { it.isFile }
        require(tiles != null) { "pack has no tiles.mbtiles/tiles.pmtiles" }

        val packMeta = readPackMeta(staging, entry)
        val meta = PackMeta(
            regionId = entry.id,
            version = entry.version,
            dataDate = entry.dataDate,
            sha256 = sha,
            sizeBytes = zip.length(),
            tilesFileName = tiles.name,
            minLat = packMeta?.optDouble("minLat", entry.minLat) ?: entry.minLat,
            minLon = packMeta?.optDouble("minLon", entry.minLon) ?: entry.minLon,
            maxLat = packMeta?.optDouble("maxLat", entry.maxLat) ?: entry.maxLat,
            maxLon = packMeta?.optDouble("maxLon", entry.maxLon) ?: entry.maxLon,
        )
        File(staging, INSTALLED_META).writeText(
            JSONObject()
                .put("regionId", meta.regionId).put("version", meta.version)
                .put("dataDate", meta.dataDate).put("sha256", meta.sha256)
                .put("sizeBytes", meta.sizeBytes).put("tilesFileName", meta.tilesFileName)
                .put("minLat", meta.minLat).put("minLon", meta.minLon)
                .put("maxLat", meta.maxLat).put("maxLon", meta.maxLon)
                .toString(),
        )

        // Atomic swap with rollback to the previous working version.
        val live = regionDir(entry.id)
        val backup = File(regionsRoot, "${entry.id}.backup")
        backup.deleteRecursively()
        val hadPrevious = live.exists()
        try {
            if (hadPrevious) check(live.renameTo(backup)) { "could not stash previous region" }
            check(staging.renameTo(live)) { "could not activate new region" }
            backup.deleteRecursively()
        } catch (t: Throwable) {
            if (hadPrevious && backup.exists() && !live.exists()) backup.renameTo(live)
            staging.deleteRecursively()
            throw t
        }

        regionDao.upsert(
            InstalledRegion(
                regionId = entry.id, name = entry.name, version = entry.version,
                dataDate = entry.dataDate, packSha256 = sha, sizeBytes = zip.length(),
            ),
        )
        meta
    }

    suspend fun deleteRegion(id: String) {
        withContext(Dispatchers.IO) { regionDir(id).deleteRecursively() }
        regionDao.delete(id)
    }

    private fun verifySignature(zip: File, entry: RegionCatalogEntry) {
        val signature = entry.signatureBase64 ?: return // checksum-only packs are allowed
        val pem = runCatching {
            context.assets.open("update_public_key.pem").bufferedReader().readText()
        }.getOrElse {
            throw IllegalStateException("pack is signed but the bundled update key is missing")
        }
        val verifier = SignatureVerifier(SignatureVerifier.fromPem(pem))
        zip.inputStream().use { stream ->
            require(verifier.verify(stream, signature)) { "pack signature verification failed" }
        }
    }

    private fun readPackMeta(dir: File, entry: RegionCatalogEntry): JSONObject? {
        val file = File(dir, "meta.json")
        if (!file.isFile) return null
        return runCatching { JSONObject(file.readText()) }.getOrNull()
            ?: error("invalid meta.json in pack ${entry.id}")
    }

    private fun unzipInto(zip: File, destDir: File) {
        val destCanonical = destDir.canonicalPath
        ZipInputStream(zip.inputStream()).use { zis ->
            var entry = zis.nextEntry
            val buffer = ByteArray(64 * 1024)
            while (entry != null) {
                val outFile = File(destDir, entry.name)
                require(outFile.canonicalPath.startsWith(destCanonical)) { "unsafe zip entry: ${entry.name}" }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { out ->
                        var read: Int
                        while (zis.read(buffer).also { read = it } != -1) out.write(buffer, 0, read)
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    companion object {
        const val INSTALLED_META = "installed-meta.json"
    }
}
