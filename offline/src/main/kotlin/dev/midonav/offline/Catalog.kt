package dev.midonav.offline

import kotlinx.serialization.Serializable

/**
 * Region catalog for the offline map manager.
 *
 * Each entry describes one downloadable region *pack* (ZIP) produced by the
 * open data pipeline documented in documentation/PIPELINE.md:
 *   style.json (optional) + tiles.mbtiles/.pmtiles (vector tiles)
 *   + graph.json (compact routing graph, see routing module)
 *   + places.json (offline search index, see search module)
 *   + meta.json
 *
 * Packs are built from OpenStreetMap / Geofabrik extracts with open tools
 * (OpenMapTiles or Planetiler + tools/osm-import) and published as GitHub
 * Release assets of the companion data repository. The base URL is a build
 * setting that maintainers can point at any static HTTPS mirror — MidoNav
 * itself runs no server. [sourcePbfUrl] records the exact Geofabrik extract
 * each pack was built from, for provenance and ODbL compliance.
 *
 * Bundled entries ship without a hard-coded SHA-256 because checksums only
 * exist once a pack is actually published; the publisher-filled remote
 * catalog (fetched by the updates module) carries sha256 + signature for
 * every pack, and the manager verifies them before installing anything.
 */
@Serializable
data class RegionCatalogEntry(
    val id: String,
    val name: String,
    val country: String,
    val continent: String,
    val level: String, // continent | country | region | city
    val minLat: Double,
    val minLon: Double,
    val maxLat: Double,
    val maxLon: Double,
    /** Estimated pack size in MiB (shown before download; exact size probed live). */
    val sizeMiBEstimate: Int,
    val version: String,
    val dataDate: String,
    val sourcePbfUrl: String,
    val packFileName: String,
    val sha256: String? = null,
    val signatureBase64: String? = null,
) {
    fun contains(lat: Double, lon: Double): Boolean =
        lat in minLat..maxLat && lon in minLon..maxLon

    fun packUrl(baseUrl: String): String =
        baseUrl.trimEnd('/') + "/" + version + "/" + packFileName
}

object RegionCatalog {

    /** Default mirror for published region packs (maintainable in settings). */
    const val DEFAULT_PACK_BASE_URL =
        "https://github.com/snoop791/bynBuild-MidoNav/releases/download"

    /**
     * Live OpenFreeMap TileJSON document. The app reads the current planet
     * tile URL template from here (the path contains a rotating version
     * segment, so it must never be hard-coded) and assembles downloadable
     * offline regions tile by tile on the device. Real, public and keyless;
     * tiles are OpenMapTiles-schema vector tiles built from OSM data.
     */
    const val TILEJSON_URL = "https://tiles.openfreemap.org/planet"

    /** Synthetic catalog entry for "download my current surroundings". */
    fun surroundings(lat: Double, lon: Double): RegionCatalogEntry =
        RegionCatalogEntry(
            id = "umgebung",
            name = "Aktuelle Umgebung",
            country = "GPS",
            continent = "—",
            level = "region",
            minLat = lat - 0.30,
            minLon = lon - 0.45,
            maxLat = lat + 0.30,
            maxLon = lon + 0.45,
            sizeMiBEstimate = 90,
            version = "live",
            dataDate = "live",
            sourcePbfUrl = TILEJSON_URL,
            packFileName = "umgebung.mbtiles",
        )

    private fun de(id: String, name: String, size: Int, minLat: Double, minLon: Double, maxLat: Double, maxLon: Double, pbf: String) =
        RegionCatalogEntry(
            id = id, name = name, country = "Deutschland", continent = "Europa", level = "region",
            minLat = minLat, minLon = minLon, maxLat = maxLat, maxLon = maxLon,
            sizeMiBEstimate = size, version = "2026.01", dataDate = "2026-01",
            sourcePbfUrl = pbf, packFileName = "$id.zip",
        )

    val entries: List<RegionCatalogEntry> = listOf(
        de("deutschland", "Deutschland (komplett)", 1450, 47.27, 5.87, 55.06, 15.04,
            "https://download.geofabrik.de/europe/germany-latest.osm.pbf"),
        de("nordrhein-westfalen", "Nordrhein-Westfalen", 380, 50.32, 5.87, 52.6, 9.46,
            "https://download.geofabrik.de/europe/germany/nordrhein-westfalen-latest.osm.pbf"),
        de("bayern", "Bayern", 420, 47.27, 8.9, 50.6, 13.9,
            "https://download.geofabrik.de/europe/germany/bayern-latest.osm.pbf"),
        de("baden-wuerttemberg", "Baden-Württemberg", 300, 47.5, 7.5, 49.8, 10.6,
            "https://download.geofabrik.de/europe/germany/baden-wuertemberg-latest.osm.pbf"),
        de("niedersachsen", "Niedersachsen", 340, 51.2, 6.5, 53.9, 11.6,
            "https://download.geofabrik.de/europe/germany/niedersachsen-latest.osm.pbf"),
        de("hessen", "Hessen", 180, 49.3, 7.7, 51.7, 10.3,
            "https://download.geofabrik.de/europe/germany/hessen-latest.osm.pbf"),
        de("sachsen", "Sachsen", 180, 50.1, 11.8, 51.9, 15.1,
            "https://download.geofabrik.de/europe/germany/sachsen-latest.osm.pbf"),
        de("brandenburg", "Brandenburg", 150, 51.1, 11.6, 53.6, 14.8,
            "https://download.geofabrik.de/europe/germany/brandenburg-latest.osm.pbf"),
        de("berlin", "Berlin", 60, 52.33, 13.09, 52.68, 13.76,
            "https://download.geofabrik.de/europe/germany/berlin-latest.osm.pbf"),
        de("hamburg", "Hamburg", 45, 53.39, 9.73, 53.74, 10.33,
            "https://download.geofabrik.de/europe/germany/hamburg-latest.osm.pbf"),
        RegionCatalogEntry(
            id = "oesterreich", name = "Österreich", country = "Österreich", continent = "Europa", level = "country",
            minLat = 46.37, minLon = 9.53, maxLat = 49.02, maxLon = 17.16, sizeMiBEstimate = 260,
            version = "2026.01", dataDate = "2026-01",
            sourcePbfUrl = "https://download.geofabrik.de/europe/austria-latest.osm.pbf",
            packFileName = "oesterreich.zip",
        ),
        RegionCatalogEntry(
            id = "schweiz", name = "Schweiz", country = "Schweiz", continent = "Europa", level = "country",
            minLat = 45.82, minLon = 5.96, maxLat = 47.81, maxLon = 10.49, sizeMiBEstimate = 180,
            version = "2026.01", dataDate = "2026-01",
            sourcePbfUrl = "https://download.geofabrik.de/europe/switzerland-latest.osm.pbf",
            packFileName = "schweiz.zip",
        ),
        RegionCatalogEntry(
            id = "niederlande", name = "Niederlande", country = "Niederlande", continent = "Europa", level = "country",
            minLat = 50.75, minLon = 3.36, maxLat = 53.51, maxLon = 7.23, sizeMiBEstimate = 200,
            version = "2026.01", dataDate = "2026-01",
            sourcePbfUrl = "https://download.geofabrik.de/europe/netherlands-latest.osm.pbf",
            packFileName = "niederlande.zip",
        ),
        RegionCatalogEntry(
            id = "frankreich", name = "Frankreich", country = "Frankreich", continent = "Europa", level = "country",
            minLat = 41.33, minLon = -5.14, maxLat = 51.09, maxLon = 9.56, sizeMiBEstimate = 1100,
            version = "2026.01", dataDate = "2026-01",
            sourcePbfUrl = "https://download.geofabrik.de/europe/france-latest.osm.pbf",
            packFileName = "frankreich.zip",
        ),
        RegionCatalogEntry(
            id = "polen", name = "Polen", country = "Polen", continent = "Europa", level = "country",
            minLat = 49.0, minLon = 14.07, maxLat = 54.9, maxLon = 24.15, sizeMiBEstimate = 700,
            version = "2026.01", dataDate = "2026-01",
            sourcePbfUrl = "https://download.geofabrik.de/europe/poland-latest.osm.pbf",
            packFileName = "polen.zip",
        ),
        RegionCatalogEntry(
            id = "united-kingdom", name = "United Kingdom", country = "United Kingdom", continent = "Europa", level = "country",
            minLat = 49.96, minLon = -8.18, maxLat = 58.67, maxLon = 1.76, sizeMiBEstimate = 650,
            version = "2026.01", dataDate = "2026-01",
            sourcePbfUrl = "https://download.geofabrik.de/europe/united-kingdom-latest.osm.pbf",
            packFileName = "united-kingdom.zip",
        ),
    )

    fun byId(id: String): RegionCatalogEntry? = entries.firstOrNull { it.id == id }

    fun byCountry(): Map<String, List<RegionCatalogEntry>> = entries.groupBy { it.country }
}
