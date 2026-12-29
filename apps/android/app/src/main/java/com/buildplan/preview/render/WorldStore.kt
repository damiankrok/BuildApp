package com.buildplan.preview.render

import com.buildplan.preview.presentation.Cascades
import com.buildplan.preview.presentation.CloudSea
import com.buildplan.preview.presentation.FarSights
import com.buildplan.preview.presentation.Massifs
import com.buildplan.preview.presentation.SiteTextures
import com.buildplan.preview.presentation.WorldTextures
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * What is the same round every house — the cloud deck, the rocks standing in it and the painted pictures — worked out
 * once at the desk and shipped as `assets/world/world.bin`. A phone that generated it at every start spent seconds of
 * all its cores on it. The generators stay the one source: `WorldStoreTest` bakes the file and fails when it no longer
 * is what they make.
 */
internal class WorldStore(
    val clouds: PackedMesh, val rocks: PackedMesh, val woods: PackedMesh,
    /** `Massifs.Group.clear` and `CloudSea`'s own tops. */
    val clear: DoubleArray, val tops: FloatArray,
    val pictures: List<SeaBuffers.Pictures.Levels>,
    val sights: Sights,
) {
    /** `FarSights` as bytes for the card. */
    class Sights(val built: PackedMesh, val leaves: PackedMesh, val sails: PackedMesh, val balloon: PackedMesh, val falls: List<Pair<Int, Cascades.Mesh>>, val hub: FloatArray, val joined: IntArray)

    fun write(out: OutputStream) = DataOutputStream(out.buffered()).run {
        writeInt(FORMAT)
        for (m in listOf(clouds, rocks, woods, sights.built, sights.leaves, sights.sails, sights.balloon)) {
            writeInt(m.vertexCount); writeInt(m.indexCount); writeBoolean(m.wide); writeBoolean(m.pictured)
            writeInt(m.starts.size); m.starts.forEach(::writeInt)
            for (b in m.boxes) b.forEach(::writeFloat)
            for (b in listOf(m.positions, m.attributes, m.indices)) bytes(b)
        }
        writeInt(clear.size); clear.forEach(::writeDouble)
        writeInt(tops.size); tops.forEach(::writeFloat)
        writeInt(pictures.size)
        for (p in pictures) { writeInt(p.size); writeInt(p.levels.size); p.levels.forEach { bytes(it) } }
        writeInt(sights.falls.size)
        for ((part, m) in sights.falls) { writeInt(part); writeInt(m.waterVertices); writeInt(m.waterCount); writeInt(m.sprayVertices); writeInt(m.sprayCount); for (b in listOf(m.water, m.waterIndices, m.spray, m.sprayIndices)) bytes(b) }
        sights.hub.forEach(::writeFloat)
        sights.joined.forEach(::writeInt)
        flush()
    }

    companion object {
        const val PATH = "world/world.bin"
        private const val FORMAT = 0x57310002

        private fun DataOutputStream.bytes(b: ByteBuffer) {
            val a = ByteArray(b.capacity()).also { b.duplicate().apply { clear() }.get(it) }
            writeInt(a.size); write(a)
        }

        /** Null when the file is of another format: the caller falls back to the generators. */
        fun read(input: InputStream): WorldStore? = DataInputStream(input.buffered(1 shl 16)).use { d ->
            val chunk = ByteArray(1 shl 16)
            fun bytes(): ByteBuffer {
                val b = ByteBuffer.allocateDirect(d.readInt()).order(ByteOrder.nativeOrder())
                while (b.hasRemaining()) { val n = minOf(chunk.size, b.remaining()); d.readFully(chunk, 0, n); b.put(chunk, 0, n) }
                b.rewind()
                return b
            }
            if (d.readInt() != FORMAT) return null
            val meshes = List(7) {
                val vertices = d.readInt(); val indices = d.readInt(); val wide = d.readBoolean(); val pictured = d.readBoolean()
                val starts = IntArray(d.readInt()) { d.readInt() }
                val boxes = Array(starts.size - 1) { FloatArray(6) { d.readFloat() } }
                PackedMesh(bytes(), bytes(), bytes(), vertices, indices, wide, pictured, starts, boxes)
            }
            val clear = DoubleArray(d.readInt()) { d.readDouble() }
            val tops = FloatArray(d.readInt()) { d.readFloat() }
            val pictures = List(d.readInt()) { val size = d.readInt(); SeaBuffers.Pictures.Levels(size, List(d.readInt()) { bytes() }) }
            val falls = List(d.readInt()) {
                val part = d.readInt(); val n = IntArray(4) { d.readInt() }
                val water = bytes(); val faces = bytes(); val spray = bytes(); val cards = bytes()
                part to Cascades.Mesh(water, faces, n[0], n[1], spray, cards, n[2], n[3])
            }
            val sights = Sights(meshes[3], meshes[4], meshes[5], meshes[6], falls, FloatArray(6) { d.readFloat() }, IntArray(2) { d.readInt() })
            WorldStore(meshes[0], meshes[1], meshes[2], clear, tops, pictures, sights)
        }

        /** The same by the generators: at the desk, and on a phone only when the file cannot be read. */
        fun make(): WorldStore {
            fun direct(p: WorldTextures.Picture) = SeaBuffers.Pictures.Levels(p.size, p.levels.map { ByteBuffer.allocateDirect(it.size).apply { put(it); rewind() } })
            val clouds = PackedMesh.of(CloudSea.clouds, CloudSea.slices)
            val all = Massifs.all
            val far = FarSights.build(all)
            val made = WorldStore(clouds, PackedMesh.of(all.rock, all.rockStarts), PackedMesh.of(all.leaves, all.leafStarts, pictured = true), all.clear, CloudSea.heights,
                listOf(direct(WorldTextures.stone()), direct(WorldTextures.leaves()), direct(WorldTextures.water()), direct(WorldTextures.billows()),
                    SiteTextures.clumps.let { SeaBuffers.Pictures.Levels(it.size, listOf(it.pixels)) }),
                Sights(PackedMesh.of(far.built, far.starts), PackedMesh.of(far.leaves, pictured = true), PackedMesh.of(far.sails), PackedMesh.of(far.balloon), far.falls, far.hub, far.joined))
            CloudSea.release()
            Massifs.release()
            return made
        }
    }
}
