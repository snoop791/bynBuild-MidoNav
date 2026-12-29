package dev.midonav.offline

import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.sinh

/** One searchable place extracted from a Mapbox Vector Tile. */
data class MvtPlace(
    val lat: Double,
    val lon: Double,
    val name: String,
    val category: String,
    val street: String? = null,
    val houseNumber: String? = null,
)

/**
 * Minimal Mapbox Vector Tile reader that extracts searchable places
 * (POIs, place labels, road/junction names) from tiles — i.e. from data the
 * app has already downloaded as an offline map. This makes offline search
 * work for every downloaded region without any extra download.
 *
 * Pure Kotlin/JVM (protobuf wire parsing by hand), unit-testable with a real
 * OpenFreeMap tile fixture.
 */
object MvtParser {

    private val SEARCH_LAYERS = setOf("poi", "place", "transportation_name", "park", "aerodrome_label", "water_name")

    fun parseTilePlaces(data: ByteArray, z: Int, x: Int, y: Int): List<MvtPlace> {
        val bytes = maybeGunzip(data)
        val out = ArrayList<MvtPlace>()
        val tile = ProtoCursor(bytes)
        tile.forEachField { field, _ ->
            if (field != 3) return@forEachField
            parseLayer(tile.slice(), z, x, y, out)
        }
        return out
    }

    private fun parseLayer(bytes: ByteArray, z: Int, x: Int, y: Int, out: MutableList<MvtPlace>) {
        var name = ""
        var extents = 4096
        val keys = ArrayList<String>()
        val values = ArrayList<Any?>()
        val featureBytes = ArrayList<ByteArray>()
        val cursor = ProtoCursor(bytes)
        cursor.forEachField { field, _ ->
            when (field) {
                1 -> name = String(cursor.slice(), Charsets.UTF_8)
                2 -> featureBytes.add(cursor.slice())
                3 -> keys.add(String(cursor.slice(), Charsets.UTF_8))
                4 -> values.add(parseValue(cursor.slice()))
                5 -> extents = cursor.value.toInt()
            }
        }
        if (name !in SEARCH_LAYERS) return
        for (feature in featureBytes) {
            parseFeature(feature, name, keys, values, extents, z, x, y)?.let(out::add)
        }
    }

    private fun parseFeature(
        bytes: ByteArray,
        layer: String,
        keys: List<String>,
        values: List<Any?>,
        extents: Int,
        z: Int,
        x: Int,
        y: Int,
    ): MvtPlace? {
        var tags: IntArray? = null
        var geometry: IntArray? = null
        val cursor = ProtoCursor(bytes)
        cursor.forEachField { field, _ ->
            when (field) {
                2 -> tags = packedInts(cursor.slice()).toIntArray()
                4 -> geometry = packedInts(cursor.slice()).toIntArray()
            }
        }
        val t = tags ?: return null
        val g = geometry ?: return null
        val props = HashMap<String, Any?>()
        var i = 0
        while (i + 1 < t.size) {
            val k = keys.getOrNull(t[i]) ?: break
            props[k] = values.getOrNull(t[i + 1])
            i += 2
        }
        val displayName = props["name:de"] as? String
            ?: props["name"] as? String
            ?: props["name_int"] as? String
            ?: props["name:latin"] as? String
            ?: props["name_en"] as? String
            ?: return null
        if (displayName.isBlank()) return null
        val firstPoint = firstPoint(g) ?: return null
        val lon = (x + firstPoint.first / extents.toDouble()) / (1 shl z) * 360.0 - 180.0
        val latRad = tileYToLat(y + firstPoint.second / extents.toDouble(), z)
        return when (layer) {
            "poi" -> MvtPlace(latRad, lon, displayName, poiCategory(props))
            "place" -> MvtPlace(latRad, lon, displayName, "place")
            "transportation_name" -> {
                val subclass = props["subclass"] as? String
                if (subclass == "junction") {
                    MvtPlace(latRad, lon, displayName, "place")
                } else {
                    MvtPlace(latRad, lon, displayName, "address", street = displayName)
                }
            }
            "aerodrome_label" -> MvtPlace(latRad, lon, displayName, "airport")
            else -> MvtPlace(latRad, lon, displayName, "place")
        }
    }

    private fun poiCategory(props: Map<String, Any?>): String {
        val subclass = props["subclass"] as? String ?: ""
        val clazz = props["class"] as? String ?: ""
        return when (subclass) {
            "fuel" -> "fuel"
            "parking" -> "parking"
            "restaurant", "fast_food" -> "restaurant"
            "cafe" -> "cafe"
            "hospital", "clinic" -> "hospital"
            "pharmacy" -> "pharmacy"
            "charging_station" -> "charging_station"
            else -> when {
                clazz == "transport" || subclass.endsWith("station") -> "station"
                clazz == "aeroway" -> "airport"
                else -> "place"
            }
        }
    }

    /** First MoveTo point (tile coordinates) from MVT geometry commands. */
    private fun firstPoint(geometry: IntArray): Pair<Double, Double>? {
        if (geometry.isEmpty()) return null
        var idx = 0
        val cmd = geometry[idx++]
        if (cmd and 0x7 != 1) return null // not a MoveTo
        val count = cmd ushr 3
        if (count < 1 || idx + 1 >= geometry.size) return null
        val dx = zigzagToInt(geometry[idx++])
        val dy = zigzagToInt(geometry[idx])
        return dx.toDouble() to dy.toDouble()
    }

    private fun tileYToLat(ty: Double, z: Int): Double {
        val n = (1 shl z).toDouble()
        val rad = PI * (1.0 - 2.0 * ty / n)
        return Math.toDegrees(atan(sinh(rad)))
    }

    private fun zigzagToInt(v: Int): Int = (v ushr 1) xor -(v and 1)

    private fun parseValue(bytes: ByteArray): Any? {
        val cursor = ProtoCursor(bytes)
        var result: Any? = null
        cursor.forEachField { field, wire ->
            result = when (field) {
                1 -> String(cursor.slice(), Charsets.UTF_8)
                2 -> Float.fromBits(cursor.int32Bits)
                3 -> Double.fromBits(cursor.int64Bits)
                4 -> cursor.value
                5 -> cursor.value
                6 -> (cursor.value ushr 1) xor -(cursor.value and 1L)
                7 -> cursor.value != 0L
                else -> null
            }
            wire // unused, kept for clarity
        }
        return result
    }

    private fun maybeGunzip(data: ByteArray): ByteArray {
        if (data.size < 2 || data[0] != 0x1f.toByte() || data[1] != 0x8b.toByte()) return data
        return runCatching {
            GZIPInputStream(ByteArrayInputStream(data)).use { it.readBytes() }
        }.getOrDefault(data)
    }

    private fun packedInts(bytes: ByteArray): List<Int> {
        val cursor = ProtoCursor(bytes)
        val out = ArrayList<Int>()
        while (cursor.pos < cursor.end) out.add(cursor.readVarint().toInt())
        return out
    }

    /** Minimal protobuf cursor (same wire rules as OsmPbfParser). */
    private class ProtoCursor(val bytes: ByteArray) {
        var pos: Int = 0
        val end: Int = bytes.size
        var value: Long = 0
        var int32Bits: Int = 0
        var int64Bits: Long = 0
        private var sliceStart = 0
        private var sliceLen = 0

        fun slice(): ByteArray = bytes.copyOfRange(sliceStart, sliceStart + sliceLen)

        fun readVarint(): Long {
            var result = 0L
            var shift = 0
            while (pos < end) {
                val b = bytes[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) break
                shift += 7
            }
            return result
        }

        inline fun forEachField(block: (field: Int, wireType: Int) -> Unit) {
            while (pos < end) {
                val key = readVarint()
                val field = (key shr 3).toInt()
                val wire = (key and 7L).toInt()
                when (wire) {
                    0 -> value = readVarint()
                    2 -> {
                        sliceLen = readVarint().toInt()
                        sliceStart = pos
                        pos += sliceLen
                    }
                    5 -> {
                        int32Bits = (bytes[pos].toInt() and 0xFF) or
                            ((bytes[pos + 1].toInt() and 0xFF) shl 8) or
                            ((bytes[pos + 2].toInt() and 0xFF) shl 16) or
                            ((bytes[pos + 3].toInt() and 0xFF) shl 24)
                        pos += 4
                    }
                    1 -> {
                        var v = 0L
                        for (j in 0..7) v = v or ((bytes[pos + j].toLong() and 0xFF) shl (8 * j))
                        int64Bits = v
                        pos += 8
                    }
                    else -> return
                }
                block(field, wire)
            }
        }
    }
}
