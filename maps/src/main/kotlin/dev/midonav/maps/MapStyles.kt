package dev.midonav.maps

/**
 * MapLibre style generation for MidoNav.
 *
 * Two modes:
 *  1. Online base style (OpenFreeMap "liberty") — a real, keyless OSM vector
 *     style used only while no downloaded region is present.
 *  2. Offline pack style — built locally for a downloaded .mbtiles region
 *     (OpenMapTiles schema). Renders from the device only. Colors roads by
 *     class (motorways amber, arterials white/yellow casing), parks and
 *     forests green, residential areas warm grey, like modern map apps.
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
        val forest: String,
        val grass: String,
        val sand: String,
        val park: String,
        val residential: String,
        val road: String,
        val roadCasing: String,
        val motorway: String,
        val trunk: String,
        val arterial: String,
        val building: String,
        val boundary: String,
        val label: String,
        val labelHalo: String,
    )

    private val DAY = Palette(
        background = "#eef1f4", water = "#a9cdf0", land = "#f6f3ec",
        forest = "#cfe5c4", grass = "#e6f0d4", sand = "#f2e4b8", park = "#d9ecc6",
        residential = "#ece7de",
        road = "#ffffff", roadCasing = "#c7cdd6",
        motorway = "#f5a623", trunk = "#f08a4b", arterial = "#ffd76e",
        building = "#ddd6c9", boundary = "#b3b8c4",
        label = "#33415c", labelHalo = "#ffffff",
    )
    private val NIGHT = Palette(
        background = "#0b1220", water = "#14375c", land = "#111a2a",
        forest = "#16301f", grass = "#182a1d", sand = "#2a281a", park = "#17301f",
        residential = "#1a2334",
        road = "#7d8aa3", roadCasing = "#2c3a52",
        motorway = "#c98a2e", trunk = "#c0763e", arterial = "#8a7a45",
        building = "#26334a", boundary = "#33415c",
        label = "#d7e5f7", labelHalo = "#0b1220",
    )

    /**
     * Builds a MapLibre style JSON (OpenMapTiles schema) whose tile source is
     * [tilesTemplate] (e.g. an mbtiles:// URL for a downloaded region pack).
     */
    fun packStyle(tilesTemplate: String, dark: Boolean, maxZoom: Int = 14): String {
        val p = if (dark) NIGHT else DAY
        // The source maxzoom must equal the downloaded zoom: MapLibre then
        // overzooms those tiles at street level instead of requesting tiles
        // that were never downloaded (which left the map empty when zooming).
        val sourceMaxZoom = if (maxZoom in 1..14) maxZoom else 14
        fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        // Match expression on the OpenMapTiles "class" property:
        // ["match",["get","class"],"a",<outA>,"b",<outB>,<default>]
        fun classMatch(vararg pairs: String, default: String): String {
            val sb = StringBuilder("[\"match\",[\"get\",\"class\"]")
            for (pair in pairs) {
                val parts = pair.split("|")
                sb.append(',').append(q(parts[0])).append(',').append(parts[1])
            }
            sb.append(',').append(default).append(']')
            return sb.toString()
        }
        val landcoverColor = classMatch(
            "wood|${q(p.forest)}", "forest|${q(p.forest)}",
            "grass|${q(p.grass)}", "meadow|${q(p.grass)}", "scrub|${q(p.grass)}",
            "sand|${q(p.sand)}", "beach|${q(p.sand)}",
            default = q(p.land),
        )
        val landuseColor = classMatch(
            "residential|${q(p.residential)}", "retail|${q(p.residential)}",
            "commercial|${q(p.residential)}", "industrial|${q(p.residential)}",
            "cemetery|${q(p.park)}", "park|${q(p.park)}", "grass|${q(p.grass)}",
            default = q(p.land),
        )
        val roadColor = classMatch(
            "motorway|${q(p.motorway)}",
            "trunk|${q(p.trunk)}",
            "primary|${q(p.arterial)}", "secondary|${q(p.arterial)}", "tertiary|${q(p.arterial)}",
            default = q(p.road),
        )
        fun roadLayer(id: String, color: String, widthStops: String, minzoom: Int = 0): String =
            "{\"id\":\"$id\",\"type\":\"line\",\"source\":\"openmaptiles\",\"source-layer\":\"transportation\"," +
                "\"minzoom\":$minzoom,\"paint\":{\"line-color\":$color," +
                "\"line-width\":[\"interpolate\",[\"linear\"],[\"zoom\"],$widthStops]}}"

        return """
        {
          "version": 8,
          "name": "MidoNav ${if (dark) "night" else "day"}",
          "glyphs": "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
          "sources": {
            "openmaptiles": {
              "type": "vector",
              "scheme": "xyz",
              "tiles": [${q(tilesTemplate)}],
              "minzoom": 0,
              "maxzoom": $sourceMaxZoom
            }
          },
          "layers": [
            {"id":"background","type":"background","paint":{"background-color":${q(p.background)}}},
            {"id":"landcover","type":"fill","source":"openmaptiles","source-layer":"landcover","paint":{"fill-color":$landcoverColor}},
            {"id":"landuse","type":"fill","source":"openmaptiles","source-layer":"landuse","paint":{"fill-color":$landuseColor,"fill-opacity":0.75}},
            {"id":"park","type":"fill","source":"openmaptiles","source-layer":"park","paint":{"fill-color":${q(p.park)},"fill-opacity":0.85}},
            {"id":"water","type":"fill","source":"openmaptiles","source-layer":"water","paint":{"fill-color":${q(p.water)}}},
            {"id":"waterway","type":"line","source":"openmaptiles","source-layer":"waterway","paint":{"line-color":${q(p.water)},"line-width":["interpolate",["linear"],["zoom"],10,0.6,16,2.4]}},
            {"id":"boundary","type":"line","source":"openmaptiles","source-layer":"boundary","paint":{"line-color":${q(p.boundary)},"line-width":["interpolate",["linear"],["zoom"],3,0.5,10,1.4],"line-dasharray":[2,1.5]}},
            {"id":"roads-casing","type":"line","source":"openmaptiles","source-layer":"transportation","paint":{"line-color":${q(p.roadCasing)},"line-width":["interpolate",["linear"],["zoom"],8,0.8,14,5.2]}},
            ${roadLayer("roads", roadColor, "8,0.6,12,2.2,14,4.4")},
            {"id":"buildings","type":"fill","source":"openmaptiles","source-layer":"building","minzoom":13,"paint":{"fill-color":${q(p.building)},"fill-opacity":0.9}},
            {"id":"place-labels","type":"symbol","source":"openmaptiles","source-layer":"place","minzoom":8,"layout":{"text-field":["get","name:latin"],"text-font":["Noto Sans Regular"],"text-size":["interpolate",["linear"],["zoom"],8,10,12,13,16,18],"text-max-width":8},"paint":{"text-color":${q(p.label)},"text-halo-color":${q(p.labelHalo)},"text-halo-width":1.4}},
            {"id":"road-labels","type":"symbol","source":"openmaptiles","source-layer":"transportation_name","minzoom":11,"layout":{"text-field":["get","name:latin"],"text-font":["Noto Sans Regular"],"text-size":["interpolate",["linear"],["zoom"],11,9,16,12],"text-rotation-alignment":"map","text-ignore-placement":true},"paint":{"text-color":${q(p.label)},"text-halo-color":${q(p.labelHalo)},"text-halo-width":1.2}}
          ]
        }
        """.trimIndent()
    }
}
