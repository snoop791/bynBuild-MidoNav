package dev.midonav.offline

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.Inflater

/** One searchable place extracted from OSM data (node or way centroid). */
data class OsmPlace(
    val lat: Double,
    val lon: Double,
    val tags: Map<String, String>,
)

/**
 * Streaming OSM PBF reader (protobuf wire format + zlib) used to extract a
 * search index from the Geofabrik extracts named in [RegionCatalogEntry.sourcePbfUrl].
 *
 * The file is processed block by block; only matching places are kept in
 * memory, everything else is discarded per block, so even a state-sized
 * extract (~700 MB) works on a phone. Pure Kotlin/JVM — unit-testable with
 * a small real-world PBF fixture.
 */
object OsmPbfParser {

    /**
     * Parses [input] until EOF, cancellation ([shouldContinue] returns false),
     * or [maxPlaces] places were collected. Returns places with full OSM tags.
     */
    fun parsePlaces(
        input: InputStream,
        maxPlaces: Int = 150_000,
        shouldContinue: () -> Boolean = { true },
    ): List<OsmPlace> {
        val out = ArrayList<OsmPlace>()
        val reader = BlockReader(input)
        while (out.size < maxPlaces) {
            val block = reader.nextBlock() ?: break
            if (block.first != "OSMData" || block.second.isEmpty()) continue
            if (!shouldContinue()) break
            processBlock(block.second, out, maxPlaces)
        }
        return out
    }

    /** True when a tag set describes a searchable place (address or POI). */
    internal fun isPlaceWorthy(tags: Map<String, String>): Boolean {
        if (tags["addr:street"] != null && tags["addr:housenumber"] != null) return true
        return when (tags["amenity"]) {
            "fuel", "parking", "restaurant", "fast_food", "cafe", "hospital",
            "pharmacy", "charging_station" -> true
            else -> tags["tourism"] == "hotel" ||
                tags["railway"] == "station" ||
                tags["aeroway"] == "aerodrome" ||
                (tags["shop"] != null && tags["name"] != null)
        }
    }

    private fun processBlock(raw: ByteArray, out: MutableList<OsmPlace>, maxPlaces: Int) {
        val cursor = ProtoCursor(raw)
        var stringTable: List<String> = emptyList()
        var granularity = 100L
        var latOffset = 0L
        var lonOffset = 0L
        val groups = ArrayList<ByteArray>()
        cursor.forEachField { field, _ ->
            when (field) {
                1 -> stringTable = parseStringTable(cursor.slice())
                2 -> groups.add(cursor.slice())
                17 -> granularity = cursor.value
                19 -> latOffset = cursor.value
                20 -> lonOffset = cursor.value
            }
        }
        // Coordinates of this block's nodes (needed for way centroids).
        val nodeCoords = HashMap<Long, LongArray>()
        for (groupBytes in groups) {
            val group = ProtoCursor(groupBytes)
            val nodeSlices = ArrayList<ByteArray>()
            val denseSlices = ArrayList<ByteArray>()
            val waySlices = ArrayList<ByteArray>()
            group.forEachField { field, _ ->
                when (field) {
                    1 -> nodeSlices.add(group.slice())
                    2 -> denseSlices.add(group.slice())
                    3 -> waySlices.add(group.slice())
                }
            }
            for (slice in nodeSlices) {
                parseNode(slice, stringTable, granularity, latOffset, lonOffset, nodeCoords, out, maxPlaces)
                if (out.size >= maxPlaces) return
            }
            for (slice in denseSlices) {
                parseDenseNodes(slice, stringTable, granularity, latOffset, lonOffset, nodeCoords, out, maxPlaces)
                if (out.size >= maxPlaces) return
            }
            for (slice in waySlices) {
                parseWay(slice, stringTable, granularity, latOffset, lonOffset, nodeCoords, out, maxPlaces)
                if (out.size >= maxPlaces) return
            }
        }
    }

    private fun parseStringTable(bytes: ByteArray): List<String> {
        val cursor = ProtoCursor(bytes)
        val table = ArrayList<String>()
        cursor.forEachField { field, _ ->
            if (field == 1) table.add(String(cursor.slice(), Charsets.UTF_8))
        }
        return table
    }

    private fun parseNode(
        bytes: ByteArray,
        stringTable: List<String>,
        granularity: Long,
        latOffset: Long,
        lonOffset: Long,
        nodeCoords: MutableMap<Long, LongArray>,
        out: MutableList<OsmPlace>,
        maxPlaces: Int,
    ) {
        var id = 0L
        var latRaw = 0L
        var lonRaw = 0L
        var keys: IntArray? = null
        var vals: IntArray? = null
        val cursor = ProtoCursor(bytes)
        cursor.forEachField { field, _ ->
            when (field) {
                1 -> id = zigzag(cursor.value)
                2 -> keys = packedInts(cursor.slice())
                3 -> vals = packedInts(cursor.slice())
                4 -> latRaw = zigzag(cursor.value)
                5 -> lonRaw = zigzag(cursor.value)
            }
        }
        val lat = (latOffset + granularity * latRaw) / 1e9
        val lon = (lonOffset + granularity * lonRaw) / 1e9
        nodeCoords[id] = longArrayOf(latRaw, lonRaw)
        val k = keys ?: return
        val v = vals ?: return
        val tags = buildTags(k, v, stringTable)
        if (isPlaceWorthy(tags) && out.size < maxPlaces) {
            out.add(OsmPlace(lat, lon, tags))
        }
    }

    private fun parseDenseNodes(
        bytes: ByteArray,
        stringTable: List<String>,
        granularity: Long,
        latOffset: Long,
        lonOffset: Long,
        nodeCoords: MutableMap<Long, LongArray>,
        out: MutableList<OsmPlace>,
        maxPlaces: Int,
    ) {
        var idsPacked: ByteArray? = null
        var keysValsPacked: ByteArray? = null
        var latPacked: ByteArray? = null
        var lonPacked: ByteArray? = null
        val cursor = ProtoCursor(bytes)
        cursor.forEachField { field, _ ->
            when (field) {
                1 -> idsPacked = cursor.slice()
                10 -> keysValsPacked = cursor.slice()
                8 -> latPacked = cursor.slice()
                9 -> lonPacked = cursor.slice()
            }
        }
        val ids = idsPacked?.let { packedLongs(it) } ?: return
        val lats = latPacked?.let { packedLongs(it) } ?: return
        val lons = lonPacked?.let { packedLongs(it) } ?: return
        val count = minOf(ids.size, lats.size, lons.size)
        val absIds = LongArray(count)
        val absLats = LongArray(count)
        val absLons = LongArray(count)
        var idAcc = 0L
        var latAcc = 0L
        var lonAcc = 0L
        for (i in 0 until count) {
            idAcc += zigzag(ids[i])
            latAcc += zigzag(lats[i])
            lonAcc += zigzag(lons[i])
            absIds[i] = idAcc
            absLats[i] = latAcc
            absLons[i] = lonAcc
            nodeCoords[idAcc] = longArrayOf(latAcc, lonAcc)
        }
        val kv = keysValsPacked?.let { packedInts(it) } ?: return
        var kvIndex = 0
        var nodeIndex = 0
        while (kvIndex < kv.size && nodeIndex < count) {
            val start = kvIndex
            while (kvIndex < kv.size && kv[kvIndex] != 0) kvIndex++
            // kv[start until kvIndex] = key,val,key,val... for this node
            if (kvIndex > start) {
                val tags = buildTagsFromSlice(kv, start, kvIndex, stringTable)
                if (isPlaceWorthy(tags) && out.size < maxPlaces) {
                    val lat = (latOffset + granularity * absLats[nodeIndex]) / 1e9
                    val lon = (lonOffset + granularity * absLons[nodeIndex]) / 1e9
                    out.add(OsmPlace(lat, lon, tags))
                    if (out.size >= maxPlaces) return
                }
            }
            kvIndex++ // skip the 0 terminator (also advances past nodes without tags)
            nodeIndex++
        }
    }

    private fun parseWay(
        bytes: ByteArray,
        stringTable: List<String>,
        granularity: Long,
        latOffset: Long,
        lonOffset: Long,
        nodeCoords: Map<Long, LongArray>,
        out: MutableList<OsmPlace>,
        maxPlaces: Int,
    ) {
        var keys: IntArray? = null
        var vals: IntArray? = null
        var nodeIdsPacked: ByteArray? = null
        val cursor = ProtoCursor(bytes)
        cursor.forEachField { field, _ ->
            when (field) {
                2 -> keys = packedInts(cursor.slice())
                3 -> vals = packedInts(cursor.slice())
                5 -> nodeIdsPacked = cursor.slice()
            }
        }
        val k = keys ?: return
        val v = vals ?: return
        val tags = buildTags(k, v, stringTable)
        if (!isPlaceWorthy(tags) || out.size >= maxPlaces) return
        val packed = nodeIdsPacked?.let { packedLongs(it) } ?: return
        var acc = 0L
        var latSum = 0.0
        var lonSum = 0.0
        var used = 0
        for (rawId in packed) {
            acc += zigzag(rawId)
            val coord = nodeCoords[acc] ?: continue
            latSum += coord[0].toDouble()
            lonSum += coord[1].toDouble()
            used++
        }
        if (used == 0) return
        // Raw scaled ints -> degrees (linear, so averaging raw values first is exact).
        val lat = (latOffset + granularity * (latSum / used)) / 1e9
        val lon = (lonOffset + granularity * (lonSum / used)) / 1e9
        out.add(OsmPlace(lat, lon, tags))
    }

    private fun buildTags(keys: IntArray, vals: IntArray, stringTable: List<String>): Map<String, String> {
        if (keys.isEmpty()) return emptyMap()
        val map = HashMap<String, String>(keys.size * 2)
        for (i in keys.indices) {
            val k = keys[i]
            val v = vals.getOrNull(i) ?: break
            if (k in stringTable.indices && v in stringTable.indices) {
                map[stringTable[k]] = stringTable[v]
            }
        }
        return map
    }

    private fun buildTagsFromSlice(
        kv: IntArray,
        from: Int,
        until: Int,
        stringTable: List<String>,
    ): Map<String, String> {
        val map = HashMap<String, String>()
        var i = from
        while (i + 1 < until) {
            val k = kv[i]
            val v = kv[i + 1]
            if (k in stringTable.indices && v in stringTable.indices) {
                map[stringTable[k]] = stringTable[v]
            }
            i += 2
        }
        return map
    }

    private fun zigzag(v: Long): Long = (v ushr 1) xor -(v and 1L)

    private fun packedLongs(bytes: ByteArray): LongArray {
        val cursor = ProtoCursor(bytes)
        // Upper bound: every varint needs at least one byte.
        val out = LongArray(bytes.size.coerceAtLeast(1))
        var size = 0
        while (cursor.pos < cursor.end) {
            val v = cursor.readVarint()
            if (size == out.size) break
            out[size++] = v
        }
        return out.copyOf(size)
    }

    private fun packedInts(bytes: ByteArray): IntArray {
        val longs = packedLongs(bytes)
        return IntArray(longs.size) { longs[it].toInt() }
    }

    // -----------------------------------------------------------------------
    // Low-level protobuf + PBF framing
    // -----------------------------------------------------------------------

    private class ProtoCursor(val bytes: ByteArray) {
        var pos: Int = 0
        val end: Int = bytes.size
        var value: Long = 0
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

        /** Iterates fields; [block] receives (fieldNumber, wireType) with [value]/slice ready. */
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
                    5 -> pos += 4
                    1 -> pos += 8
                    else -> return
                }
                block(field, wire)
            }
        }
    }

    private class BlockReader(private val input: InputStream) {
        private val lenBuf = ByteArray(4)

        /** Returns (type, decompressedBytes) or null at EOF / truncated stream. */
        fun nextBlock(): Pair<String, ByteArray>? {
            if (!readFully(lenBuf)) return null
            val headerLen = (lenBuf[0].toInt() and 0xFF shl 24) or
                (lenBuf[1].toInt() and 0xFF shl 16) or
                (lenBuf[2].toInt() and 0xFF shl 8) or
                (lenBuf[3].toInt() and 0xFF)
            if (headerLen <= 0 || headerLen > 1_000_000) return null
            val headerBytes = ByteArray(headerLen)
            if (!readFully(headerBytes)) return null
            var type = ""
            var dataSize = 0
            val hc = ProtoCursor(headerBytes)
            hc.forEachField { field, _ ->
                when (field) {
                    1 -> type = String(hc.slice(), Charsets.UTF_8)
                    3 -> dataSize = hc.value.toInt()
                }
            }
            if (dataSize <= 0) return null
            val blobBytes = ByteArray(dataSize)
            if (!readFully(blobBytes)) return null
            var raw: ByteArray? = null
            var rawSize = 0
            var zlibData: ByteArray? = null
            val bc = ProtoCursor(blobBytes)
            bc.forEachField { field, _ ->
                when (field) {
                    1 -> raw = bc.slice()
                    2 -> rawSize = bc.value.toInt()
                    3 -> zlibData = bc.slice()
                }
            }
            val decompressed = raw ?: zlibData?.let { inflate(it, rawSize) } ?: ByteArray(0)
            return type to decompressed
        }

        private fun readFully(buf: ByteArray): Boolean {
            var read = 0
            while (read < buf.size) {
                val n = input.read(buf, read, buf.size - read)
                if (n < 0) return false
                read += n
            }
            return true
        }

        private fun inflate(data: ByteArray, expectedSize: Int): ByteArray {
            val inflater = Inflater()
            inflater.setInput(data)
            val out = ByteArrayOutputStream(if (expectedSize > 0) expectedSize else 1 shl 20)
            val buf = ByteArray(64 * 1024)
            try {
                while (!inflater.finished()) {
                    val n = inflater.inflate(buf)
                    if (n == 0) break
                    out.write(buf, 0, n)
                }
            } catch (e: Exception) {
                // Corrupt/truncated block: return what we have.
            } finally {
                inflater.end()
            }
            return out.toByteArray()
        }
    }
}
