package dev.midonav.routing.instructions

import dev.midonav.core.locale.AppLanguage
import dev.midonav.core.model.LatLng
import dev.midonav.core.model.bearingTo
import dev.midonav.routing.model.GraphEdge
import dev.midonav.routing.model.RoadGraph
import dev.midonav.routing.algorithm.Router
import kotlin.math.abs

/**
 * Turn / manouver description produced from a computed route geometry.
 * Kept language-neutral; [InstructionLocalizer] renders it per voice language.
 */
enum class InstructionType { DEPART, TURN, ROUNDABOUT, ARRIVE }

enum class TurnModifier {
    STRAIGHT, SLIGHT_LEFT, SLIGHT_RIGHT, LEFT, RIGHT, SHARP_LEFT, SHARP_RIGHT, UTURN,
}

data class Instruction(
    val type: InstructionType,
    val modifier: TurnModifier? = null,
    /** Distance from the previous instruction to this one (meters). */
    val distanceMeters: Double,
    /** Name of the road to follow after this instruction. */
    val streetName: String?,
    val nodeId: Long,
    val position: LatLng,
)

/**
 * Walks a route geometry and emits human-readable manouvers. Pure Kotlin,
 * fully offline, no Android dependencies -> unit-testable on the JVM.
 */
object InstructionGenerator {

    fun generate(graph: RoadGraph, route: Router.Route, lang: String): List<Instruction> {
        val nodes = route.nodePath
        if (nodes.size <= 1) return emptyList()
        val instructions = mutableListOf<Instruction>()

        // Prefix distance (meters) from the start node to every node on the route.
        val prefix = DoubleArray(nodes.size)
        for (i in 1 until nodes.size) {
            val edgeDistance = route.edgePath.getOrNull(i - 1)
                ?.let { graph.edges[it]?.distanceMeters } ?: 0.0
            prefix[i] = prefix[i - 1] + edgeDistance
        }

        val startName = firstEdgeName(graph, route.edgePath, lang)
        instructions.add(
            Instruction(
                InstructionType.DEPART, null, 0.0, startName,
                nodes.first(), graph.nodes[nodes.first()]!!.position,
            ),
        )

        var lastInstructionIndex = 0
        for (i in 1 until nodes.size - 1) {
            val prev = graph.nodes[nodes[i - 1]]!!.position
            val cur = graph.nodes[nodes[i]]!!.position
            val next = graph.nodes[nodes[i + 1]]!!.position
            val inBearing = prev.bearingTo(cur)
            val outBearing = cur.bearingTo(next)
            val angle = normalizeAngle(outBearing - inBearing)
            val node = graph.nodes[nodes[i]]!!

            val (type, modifier) = classify(node.roundabout, angle)
            val edgeAfter = edgeBetween(graph, nodes[i], nodes[i + 1], route.edgePath)
            val name = edgeAfter?.name(lang) ?: startName
            instructions.add(
                Instruction(
                    type, modifier,
                    distanceMeters = prefix[i] - prefix[lastInstructionIndex],
                    streetName = name, nodeId = nodes[i], position = cur,
                ),
            )
            lastInstructionIndex = i
        }

        instructions.add(
            Instruction(
                InstructionType.ARRIVE, null,
                distanceMeters = prefix[nodes.lastIndex] - prefix[lastInstructionIndex],
                streetName = null,
                nodeId = nodes.last(),
                position = graph.nodes[nodes.last()]!!.position,
            ),
        )
        return instructions
    }

    private fun classify(roundabout: Boolean, angle: Double): Pair<InstructionType, TurnModifier?> {
        // Bearing increases clockwise (0 = north). A positive delta (out - in)
        // is a clockwise (right) turn; negative is a left turn.
        val m = when {
            abs(angle) <= 20 -> TurnModifier.STRAIGHT
            angle in 20.0..50.0 -> TurnModifier.SLIGHT_RIGHT
            angle in -50.0..-20.0 -> TurnModifier.SLIGHT_LEFT
            angle in 50.0..110.0 -> TurnModifier.RIGHT
            angle in -110.0..-50.0 -> TurnModifier.LEFT
            angle in 110.0..160.0 -> TurnModifier.SHARP_RIGHT
            angle in -160.0..-110.0 -> TurnModifier.SHARP_LEFT
            else -> TurnModifier.UTURN
        }
        return if (roundabout && m != TurnModifier.STRAIGHT) {
            InstructionType.ROUNDABOUT to m
        } else {
            InstructionType.TURN to m
        }
    }

    private fun normalizeAngle(a: Double): Double {
        var x = a % 360.0
        if (x > 180.0) x -= 360.0
        if (x < -180.0) x += 360.0
        return x
    }

    private fun firstEdgeName(graph: RoadGraph, edgePath: List<Long>, lang: String): String? {
        val e = edgePath.firstOrNull()?.let { graph.edges[it] }
        return e?.name(lang)
    }

    private fun edgeBetween(graph: RoadGraph, a: Long, b: Long, edgePath: List<Long>): GraphEdge? {
        // Find an edge in the route connecting a->b in either direction.
        for (eid in edgePath) {
            val e = graph.edges[eid] ?: continue
            if ((e.from == a && e.to == b) || (e.from == b && e.to == a)) return e
        }
        return null
    }
}

/**
 * Renders [Instruction]s into spoken/written navigation prompts in any of the
 * 14 supported languages. No network, no external TTS voices required — the
 * strings are bundled; Android TTS then speaks them offline.
 */
object InstructionLocalizer {

    // Keyed phrase tables. {dist} = formatted distance, {street} = road name.
    private val PHRASES: Map<String, Map<String, String>> = mapOf(
        "de" to mapOf(
            "depart" to "Abfahrt auf {street}", "arrive" to "Sie haben Ihr Ziel erreicht",
            "straight" to "Geradeaus auf {street}", "slight_left" to "Leicht links auf {street}",
            "slight_right" to "Leicht rechts auf {street}", "left" to "Links abbiegen auf {street}",
            "right" to "Rechts abbiegen auf {street}", "sharp_left" to "Scharf links auf {street}",
            "sharp_right" to "Scharf rechts auf {street}", "uturn" to "Umkehren",
            "roundabout" to "Im Kreisverkehr {street}",
        ),
        "en" to mapOf(
            "depart" to "Depart on {street}", "arrive" to "You have arrived at your destination",
            "straight" to "Continue on {street}", "slight_left" to "Slight left onto {street}",
            "slight_right" to "Slight right onto {street}", "left" to "Turn left onto {street}",
            "right" to "Turn right onto {street}", "sharp_left" to "Sharp left onto {street}",
            "sharp_right" to "Sharp right onto {street}", "uturn" to "Make a U-turn",
            "roundabout" to "Take the roundabout to {street}",
        ),
        "fr" to mapOf(
            "depart" to "Départ sur {street}", "arrive" to "Vous êtes arrivé à destination",
            "straight" to "Continuez sur {street}", "slight_left" to "Légèrement à gauche vers {street}",
            "slight_right" to "Légèrement à droite vers {street}", "left" to "Tournez à gauche vers {street}",
            "right" to "Tournez à droite vers {street}", "sharp_left" to "Fortement à gauche vers {street}",
            "sharp_right" to "Fortement à droite vers {street}", "uturn" to "Faites demi-tour",
            "roundabout" to "Prenez le rond-point vers {street}",
        ),
        "es" to mapOf(
            "depart" to "Salida por {street}", "arrive" to "Ha llegado a su destino",
            "straight" to "Continúe por {street}", "slight_left" to "Giro suave a la izquierda a {street}",
            "slight_right" to "Giro suave a la derecha a {street}", "left" to "Gire a la izquierda a {street}",
            "right" to "Gire a la derecha a {street}", "sharp_left" to "Giro cerrado a la izquierda a {street}",
            "sharp_right" to "Giro cerrado a la derecha a {street}", "uturn" to "Demi vuelta",
            "roundabout" to "Tome la rotonda hacia {street}",
        ),
        "it" to mapOf(
            "depart" to "Partenza su {street}", "arrive" to "Siete arrivati a destinazione",
            "straight" to "Continua su {street}", "slight_left" to "Leggermente a sinistra su {street}",
            "slight_right" to "Leggermente a destra su {street}", "left" to "Svolta a sinistra su {street}",
            "right" to "Svolta a destra su {street}", "sharp_left" to "Svolta secca a sinistra su {street}",
            "sharp_right" to "Svolta secca a destra su {street}", "uturn" to "Fai inversione a U",
            "roundabout" to "Prendi la rotatoria per {street}",
        ),
        "nl" to mapOf(
            "depart" to "Vertrek op {street}", "arrive" to "U heeft uw bestemming bereikt",
            "straight" to "Rij rechtdoor op {street}", "slight_left" to "Licht naar links naar {street}",
            "slight_right" to "Licht naar rechts naar {street}", "left" to "Sla links af naar {street}",
            "right" to "Sla rechts af naar {street}", "sharp_left" to "Scherp links naar {street}",
            "sharp_right" to "Scherp rechts naar {street}", "uturn" to "Keer om",
            "roundabout" to "Neem de rotonde naar {street}",
        ),
        "pt" to mapOf(
            "depart" to "Partida em {street}", "arrive" to "Você chegou ao destino",
            "straight" to "Continue em {street}", "slight_left" to "Levemente à esquerda para {street}",
            "slight_right" to "Levemente à direita para {street}", "left" to "Vire à esquerda para {street}",
            "right" to "Vire à direita para {street}", "sharp_left" to "Giro fechado à esquerda para {street}",
            "sharp_right" to "Giro fechado à direita para {street}", "uturn" to "Faça retorno",
            "roundabout" to "Pegue a rotatória para {street}",
        ),
        "tr" to mapOf(
            "depart" to "{street} üzerinden çıkış", "arrive" to "Varış noktanıza ulaştınız",
            "straight" to "{street} üzerinde devam edin", "slight_left" to "Hafif sola {street}",
            "slight_right" to "Hafif sağa {street}", "left" to "Sola dön {street}",
            "right" to "Sağa dön {street}", "sharp_left" to "Sert sola {street}",
            "sharp_right" to "Sert sağa {street}", "uturn" to "U dönüşü yapın",
            "roundabout" to "Kavşağı kullanarak {street}",
        ),
        "pl" to mapOf(
            "depart" to "Wyjazd z {street}", "arrive" to "Dotarłeś do celu",
            "straight" to "Jedź prosto po {street}", "slight_left" to "Lekko w lewo na {street}",
            "slight_right" to "Lekko w prawo na {street}", "left" to "Skręć w lewo na {street}",
            "right" to "Skręć w prawo na {street}", "sharp_left" to "Ostry skręt w lewo na {street}",
            "sharp_right" to "Ostry skręt w prawo na {street}", "uturn" to "Zawróć",
            "roundabout" to "Wjedź na rondo w kierunku {street}",
        ),
        "ru" to mapOf(
            "depart" to "Старт по {street}", "arrive" to "Вы прибыли к месту назначения",
            "straight" to "Продолжайте по {street}", "slight_left" to "Слегка налево на {street}",
            "slight_right" to "Слегка направо на {street}", "left" to "Поворот налево на {street}",
            "right" to "Поворот направо на {street}", "sharp_left" to "Резкий поворот налево на {street}",
            "sharp_right" to "Резкий поворот направо на {street}", "uturn" to "Развернитесь",
            "roundabout" to "На кольце к {street}",
        ),
        "ar" to mapOf(
            "depart" to "الانطلاق عبر {street}", "arrive" to "لقد وصلت إلى وجهتك",
            "straight" to "استمر على {street}", "slight_left" to "انعطف قليلاً يساراً إلى {street}",
            "slight_right" to "انعطف قليلاً يميناً إلى {street}", "left" to "انعطف يساراً إلى {street}",
            "right" to "انعطف يميناً إلى {street}", "sharp_left" to "انعطاف حاد يساراً إلى {street}",
            "sharp_right" to "انعطاف حاد يميناً إلى {street}", "uturn" to "دور في مكانك",
            "roundabout" to "خذ الدوار إلى {street}",
        ),
        "zh" to mapOf(
            "depart" to "从 {street} 出发", "arrive" to "您已到达目的地",
            "straight" to "直行进入 {street}", "slight_left" to "稍向左转进入 {street}",
            "slight_right" to "稍向右转进入 {street}", "left" to "左转进入 {street}",
            "right" to "右转进入 {street}", "sharp_left" to "急左转进入 {street}",
            "sharp_right" to "急右转进入 {street}", "uturn" to "掉头",
            "roundabout" to "驶入环岛前往 {street}",
        ),
        "ja" to mapOf(
            "depart" to "{street} を出発", "arrive" to "目的地に到着しました",
            "straight" to "{street} を直進", "slight_left" to "やや左へ {street}",
            "slight_right" to "やや右へ {street}", "left" to "左折して {street}",
            "right" to "右折して {street}", "sharp_left" to "急左折して {street}",
            "sharp_right" to "急右折して {street}", "uturn" to "Uターンしてください",
            "roundabout" to "ラウンドアバウトへ {street}",
        ),
    )

    fun localize(instruction: Instruction, lang: AppLanguage, distanceMeters: Double? = null): String {
        val table = PHRASES[lang.code] ?: PHRASES["en"]!!
        val key = when (instruction.type) {
            InstructionType.DEPART -> "depart"
            InstructionType.ARRIVE -> "arrive"
            InstructionType.ROUNDABOUT -> "roundabout"
            InstructionType.TURN -> instruction.modifier?.name?.lowercase() ?: "straight"
        }
        val template = table[key] ?: table["straight"]!!
        val dist = distanceMeters?.let { formatDistance(it, lang) } ?: ""
        return template
            .replace("{street}", instruction.streetName ?: "")
            .replace("{dist}", dist)
            .trim()
    }

    fun formatDistance(meters: Double, lang: AppLanguage): String {
        return if (meters >= 1000) {
            String.format(java.util.Locale(lang.code), "%.1f km", meters / 1000.0)
        } else {
            String.format(java.util.Locale(lang.code), "%.0f m", meters)
        }
    }
}
