package dev.midonav.routing.loader

import dev.midonav.core.security.Hashing
import dev.midonav.routing.model.GraphEdge
import dev.midonav.routing.model.GraphNode
import dev.midonav.routing.model.RoadClass
import dev.midonav.routing.model.RoadGraph
import dev.midonav.routing.model.TurnRestrictionType
import dev.midonav.routing.model.VehicleType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Compact, human-readable road-graph format (JSON) that MidoNav loads per region.
 *
 * This is the on-device artifact. The heavy OSM PBF -> compact-graph conversion
 * is performed offline by a provided desktop tool (see documentation/BUILD.md,
 * "Map data pipeline") so the phone never needs to parse multi-GB PBF files.
 *
 * Example:
 * {
 *   "region": "nordrhein-westfalen",
 *   "generator": "midonav-import/1.0",
 *   "nodes": [ {"id":1,"lat":51.0,"lon":7.0,"r":false}, ... ],
 *   "edges": [ {"id":1,"from":1,"to":2,"dist":120.5,"cls":"secondary",
 *               "max":50,"oneway":false,"acc":["car","bike","foot"],
 *               "toll":false,"ferry":false,"name":{"de":"Hauptstraße"}}, ... ],
 *   "restrictions": [ {"at":3,"from":1,"to":2,"type":"no_left"}, ... ]
 * }
 */
@Serializable
data class CompactGraph(
    val region: String,
    val generator: String = "midonav",
    val nodes: List<NodeDto>,
    val edges: List<EdgeDto>,
    val restrictions: List<RestrictionDto> = emptyList(),
)

@Serializable
data class NodeDto(val id: Long, val lat: Double, val lon: Double, val r: Boolean = false)

@Serializable
data class EdgeDto(
    val id: Long,
    val from: Long,
    val to: Long,
    val dist: Double,
    val cls: String,
    val max: Double = 0.0,
    val oneway: Boolean = false,
    val acc: List<String> = listOf("car", "bike", "foot"),
    val toll: Boolean = false,
    val ferry: Boolean = false,
    val name: Map<String, String> = emptyMap(),
)

@Serializable
data class RestrictionDto(val at: Long, val from: Long, val to: Long, val type: String)

object CompactGraphFormat {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    fun parse(text: String): CompactGraph = json.decodeFromString<CompactGraph>(text)

    fun serialize(g: CompactGraph): String = json.encodeToString(CompactGraph.serializer(), g)

    /** Parse + validate + build a [RoadGraph]. */
    fun toGraph(text: String): RoadGraph {
        val cg = parse(text)
        require(cg.nodes.isNotEmpty()) { "graph has no nodes" }
        require(cg.edges.isNotEmpty()) { "graph has no edges" }
        val nodes = cg.nodes.map { GraphNode(it.id, it.lat, it.lon, it.r) }
        val edges = cg.edges.map { dto ->
            GraphEdge(
                id = dto.id,
                from = dto.from,
                to = dto.to,
                distanceMeters = dto.dist,
                roadClass = RoadClass.valueOf(dto.cls.uppercase()),
                maxSpeedKmh = dto.max,
                oneway = dto.oneway,
                access = dto.acc.mapNotNull { parseVehicleAlias(it) }.toSet(),
                toll = dto.toll,
                ferry = dto.ferry,
                names = dto.name,
            )
        }
        val restrictions = cg.restrictions.mapNotNull { dto ->
            runCatching {
                RoadGraph.TurnRestriction(
                    at = dto.at, fromEdge = dto.from, toEdge = dto.to,
                    type = TurnRestrictionType.valueOf(dto.type.uppercase()),
                )
            }.getOrNull()
        }
        return GraphBuilder.build(nodes, edges, restrictions)
    }

    /** Maps importer aliases ("bike", "walk", ...) onto [VehicleType]. */
    private fun parseVehicleAlias(raw: String): VehicleType? = when (raw.trim().lowercase()) {
        "car", "auto", "automobile" -> VehicleType.CAR
        "motorcycle", "moto", "motorbike" -> VehicleType.MOTORCYCLE
        "bicycle", "bike", "cycling" -> VehicleType.BICYCLE
        "foot", "walk", "walking", "pedestrian" -> VehicleType.FOOT
        "hiking", "hike" -> VehicleType.HIKING
        "transit", "public_transport", "bus", "tram", "train" -> VehicleType.TRANSIT
        else -> runCatching { VehicleType.valueOf(raw.uppercase()) }.getOrNull()
    }

    /** Lightweight integrity stamp for the raw text (used by the offline manager). */
    fun sha256(text: String): String = Hashing.sha256(text.toByteArray(Charsets.UTF_8))
}
