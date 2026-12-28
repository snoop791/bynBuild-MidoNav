package dev.midonav.maps

/**
 * MapLibre style generation for MidoNav.
 *
 * Two modes:
 *  1. Online base style (OpenFreeMap "liberty") — a real, keyless OSM vector
 *     style used only while no downloaded region is present.
 *  2. Offline pack style — built locally from a downloaded region pack
 *     (OpenMapTiles schema in an .mbtiles/.pmtiles file, see the data
 *     pipeline in documentation/PIPELINE.md). Renders from the device only.
 *
 * OSM data © OpenStreetMap contributors, ODbL. Attribution is always shown
 * in the UI footer.
 */
object MapStyles {

    const val ATTRIBUTION = "© OpenStreetMap contributors (ODbL)"

    /** Real, public, keyless vector style (online convenience, never required). */
    const val ONLINE_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"

    private data class Palette(
        val background: String,
        val water: String,
        val land: String,
        val road: String,
        val roadCasing: String,
        val building: String,
    )

    private val DAY = Palette(
        background = "#eef1f4", water = "#a8c8e8", land = "#f7f5ef",
        road = "#ffffff", roadCasing = "#c9ced6", building = "#d8d3c8",
    )
    private val NIGHT = Palette(
        background = "#0b1220", water = "#12324f", land = "#101827",
        road = "#5b6b82", roadCasing = "#2a3648", building = "#1b2635",
    )

    /**
     * Builds a MapLibre style JSON (OpenMapTiles schema) whose tile source is
     * [tilesTemplate] (e.g. an mbtiles/pmtiles URL template shipped in the
     * region pack metadata).
     */
    fun packStyle(tilesTemplate: String, dark: Boolean): String {
        val p = if (dark) NIGHT else DAY
        fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        return """
        {
          "version": 8,
          "name": "MidoNav ${if (dark) "night" else "day"}",
          "sources": {
            "openmaptiles": {
              "type": "vector",
              "scheme": "xyz",
              "tiles": [${q(tilesTemplate)}],
              "minzoom": 0,
              "maxzoom": 14
            }
          },
          "layers": [
            {"id":"background","type":"background","paint":{"background-color":${q(p.background)}}},
            {"id":"water","type":"fill","source":"openmaptiles","source-layer":"water","paint":{"fill-color":${q(p.water)}}},
            {"id":"land","type":"fill","source":"openmaptiles","source-layer":"landcover","paint":{"fill-color":${q(p.land)},"fill-opacity":0.6}},
            {"id":"roads-casing","type":"line","source":"openmaptiles","source-layer":"transportation","paint":{"line-color":${q(p.roadCasing)},"line-width":["interpolate",["linear"],["zoom"],8,0.6,14,4.0]}},
            {"id":"roads","type":"line","source":"openmaptiles","source-layer":"transportation","paint":{"line-color":${q(p.road)},"line-width":["interpolate",["linear"],["zoom"],8,0.4,14,3.0]}},
            {"id":"buildings","type":"fill","source":"openmaptiles","source-layer":"building","minzoom":13,"paint":{"fill-color":${q(p.building)},"fill-opacity":0.85}}
          ]
        }
        """.trimIndent()
    }
}
