package dev.midonav.ui

import dev.midonav.core.model.LatLng
import dev.midonav.routing.RouteResult
import dev.midonav.routing.instructions.Instruction
import dev.midonav.routing.instructions.InstructionType
import dev.midonav.routing.instructions.TurnModifier
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.Locale

/**
 * Online routing fallback via the public OpenStreetMap OSRM services.
 *
 * These are real, established OSM routing endpoints (no invented server):
 *  - car/motorcycle: router.project-osrm.org (OSRM demo, driving profile)
 *  - bicycle/foot:   routing.openstreetmap.de (OSMF community routing)
 * Transit has no OSRM profile, so it uses the driving profile — the route
 * screen labels that honestly instead of pretending to be a transit plan.
 *
 * Only used when no downloaded region graph covers the route and the user
 * is online; offline routing always wins when available.
 */
object OsrmRouter {

    private fun baseUrl(mode: String): String = when (mode) {
        "bike" -> "https://routing.openstreetmap.de/routed-bike/route/v1/driving"
        "foot", "hiking" -> "https://routing.openstreetmap.de/routed-foot/route/v1/driving"
        else -> "https://router.project-osrm.org/route/v1/driving"
    }

    /** Blocking call — invoke from an IO dispatcher. Null on any failure. */
    fun route(
        http: OkHttpClient,
        from: LatLng,
        to: LatLng,
        mode: String,
        avoidHighways: Boolean = false,
        avoidTolls: Boolean = false,
        avoidFerries: Boolean = false,
    ): RouteResult? = routeAlternatives(
        http, from, to, mode, avoidHighways, avoidTolls, avoidFerries, alternatives = false,
    ).firstOrNull()

    /** Blocking call — all distinct routes the server offers (usually 1..3). */
    fun routeAlternatives(
        http: OkHttpClient,
        from: LatLng,
        to: LatLng,
        mode: String,
        avoidHighways: Boolean = false,
        avoidTolls: Boolean = false,
        avoidFerries: Boolean = false,
        alternatives: Boolean = true,
    ): List<RouteResult> {
        val coords = String.format(
            Locale.US, "%f,%f;%f,%f",
            from.longitude, from.latitude, to.longitude, to.latitude,
        )
        val exclude = listOfNotNull(
            if (avoidHighways) "motorway" else null,
            if (avoidTolls) "toll" else null,
            if (avoidFerries) "ferry" else null,
        ).joinToString(",")
        val query = StringBuilder("overview=full&geometries=geojson&steps=true")
        if (alternatives) query.append("&alternatives=3")
        if (exclude.isNotBlank()) query.append("&exclude=$exclude")
        val url = "${baseUrl(mode)}/$coords?$query"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "MidoNav/1.0 (Android)")
            .build()
        return try {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body?.string() ?: return emptyList()
                parseAll(JSONObject(body))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun parseAll(root: JSONObject): List<RouteResult> {
        if (root.optString("code") != "Ok") return emptyList()
        val routes = root.optJSONArray("routes") ?: return emptyList()
        return (0 until routes.length()).mapNotNull { i ->
            routes.optJSONObject(i)?.let { parseRoute(it) }
        }
    }

    private fun parseRoute(route: JSONObject): RouteResult? {
        val geometry = route.optJSONObject("geometry") ?: return null
        val coords = geometry.optJSONArray("coordinates") ?: return null
        if (coords.length() < 2) return null

        val points = ArrayList<LatLng>(coords.length())
        for (i in 0 until coords.length()) {
            val c = coords.optJSONArray(i) ?: continue
            points.add(LatLng(c.optDouble(1), c.optDouble(0)))
        }
        if (points.size < 2) return null

        val legs = route.optJSONArray("legs") ?: return null
        val leg = legs.optJSONObject(0) ?: return null
        val steps = leg.optJSONArray("steps") ?: return null

        val instructions = ArrayList<Instruction>()
        for (i in 0 until steps.length()) {
            val step = steps.optJSONObject(i) ?: continue
            val maneuver = step.optJSONObject("maneuver") ?: continue
            val type = maneuver.optString("type")
            val modifier = modifierOf(maneuver.optString("modifier"))
            val instructionType = when (type) {
                "depart" -> InstructionType.DEPART
                "arrive" -> InstructionType.ARRIVE
                "roundabout", "rotary" -> InstructionType.ROUNDABOUT
                else -> InstructionType.TURN
            }
            val name = step.optString("name").takeIf { it.isNotBlank() }
            val loc = maneuver.optJSONArray("location")
            val nodeIndex = if (loc != null && loc.length() >= 2) {
                nearestPointIndex(points, loc.optDouble(1), loc.optDouble(0))
            } else {
                0
            }
            instructions.add(
                Instruction(
                    type = instructionType,
                    modifier = modifier,
                    distanceMeters = step.optDouble("distance", 0.0),
                    streetName = name,
                    nodeId = nodeIndex.toLong(),
                    position = points.getOrElse(nodeIndex) { points.first() },
                ),
            )
        }
        if (instructions.isEmpty()) {
            instructions.add(
                Instruction(InstructionType.DEPART, null, 0.0, null, 0L, points.first()),
            )
            instructions.add(
                Instruction(
                    InstructionType.ARRIVE, null, 0.0, null,
                    (points.lastIndex).toLong(), points.last(),
                ),
            )
        }

        return RouteResult(
            nodePath = points.indices.map { it.toLong() },
            points = points,
            edges = emptyList(),
            distanceMeters = route.optDouble("distance", 0.0),
            durationSeconds = route.optDouble("duration", 0.0),
            instructions = instructions,
        )
    }

    private fun modifierOf(raw: String): TurnModifier? = when (raw) {
        "left" -> TurnModifier.LEFT
        "right" -> TurnModifier.RIGHT
        "slight left" -> TurnModifier.SLIGHT_LEFT
        "slight right" -> TurnModifier.SLIGHT_RIGHT
        "sharp left" -> TurnModifier.SHARP_LEFT
        "sharp right" -> TurnModifier.SHARP_RIGHT
        "uturn" -> TurnModifier.UTURN
        "straight" -> TurnModifier.STRAIGHT
        else -> null
    }

    private fun nearestPointIndex(points: List<LatLng>, lat: Double, lon: Double): Int {
        var best = 0
        var bestDist = Double.MAX_VALUE
        for (i in points.indices) {
            val dLat = points[i].latitude - lat
            val dLon = points[i].longitude - lon
            val d = dLat * dLat + dLon * dLon
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return best
    }
}
