package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelScene
import java.io.File
import java.io.IOException
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.zip.CRC32

/**
 * OWNER (1435): "Zrób zapamiętywanie przeliczonego domu między uruchomieniami."
 *
 * What takes longest to work out of a house on its plot, kept in [dir] from one start of the app to the next: the lines,
 * the tiles, the blocks and floors, the site with its trenches, the lie of the lawn and its long grass. One file a house
 * on a plot, under a name made of [build] and of everything the work was done from, so what another version of the app
 * or another shape of the house left behind is never read, only cleared away. The derivations stay the one source: a
 * file that is not whole is as good as none, and nothing here is backed up.
 */
internal class KeptHouse(private val dir: File, private val build: String) {
    /** The derived parts, exactly as they were made. */
    class Parts(
        val edges: FeatureEdgeSet, val covers: List<RoofCoverBatch>, val bricks: WallBricks, val floors: List<FloorCast>,
        val site: BuildSite?, val land: GroundMap.Kept?, val fringe: Turf.Blades?,
    )

    private fun file(scene: ModelScene, plot: Plot) = File(dir, name("house", print(scene), plot.encode()) + END)

    fun read(scene: ModelScene, plot: Plot): Parts? {
        val f = file(scene, plot)
        val from = KeptBytes.read(f) ?: return null
        // The newest are the ones kept.
        f.setLastModified(System.currentTimeMillis())
        return from.whole { parts() }
    }

    /** [garden]: the one that stands now, which may be newer than [p]'s own. Called off the main thread. */
    fun write(scene: ModelScene, p: ScenePresentation, garden: Garden?) {
        val plot = garden?.spec ?: return
        val f = file(scene, plot)
        if (f.isFile) return
        KeptBytes.write(f) { parts(Parts(p.edges, p.roofCovers, p.bricks, p.floors, garden.site, garden.land?.kept, garden.fringe)) }
        prune()
    }

    /** The two pictures every ground is painted with, the same for any house. */
    fun picture(which: String, make: () -> SiteTextures.Picture): SiteTextures.Picture {
        val f = File(dir, name("picture", which) + END)
        KeptBytes.read(f)?.whole { SiteTextures.Picture(int(), buffer()) }?.let { return it }
        return make().also { p -> KeptBytes.write(f) { int(p.size); buffer(p.pixels) } }
    }

    /** Only the last few houses and plots, and nothing of another version of the app. */
    private fun prune() {
        val all = dir.listFiles().orEmpty().filter { it.name.endsWith(END) }
        val mine = all.filter { it.name.startsWith(tag) }
        val old = mine.filter { "-house-" in it.name }.sortedByDescending { it.lastModified() }.drop(MOST)
        // What was being written when the app was ended.
        val broken = dir.listFiles().orEmpty().filter { it.name.endsWith(KeptBytes.PART) && it.lastModified() < System.currentTimeMillis() - 3_600_000 }
        for (f in all - mine.toSet() + old + broken) f.delete()
    }

    private val tag = "%08x".format(java.util.Locale.ROOT, CRC32().apply { update("$FORMAT $build".toByteArray()) }.value)

    private fun name(what: String, vararg of: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        for (s in of) { digest.update(s.toByteArray()); digest.update(0) }
        return "$tag-$what-" + digest.digest().take(12).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
    }

    companion object {
        private const val FORMAT = 1
        private const val END = ".kept"
        private const val MOST = 4

        /** Told apart by all a scene is made of: its triangles, their parts and everything said of them. */
        internal fun print(scene: ModelScene): String {
            val crc = CRC32()
            val chunk = ByteBuffer.allocate(1 shl 16).order(ByteOrder.LITTLE_ENDIAN)
            fun add(a: FloatArray) {
                val floats = chunk.asFloatBuffer()
                var at = 0
                while (at < a.size) {
                    val n = minOf(floats.capacity(), a.size - at)
                    floats.clear(); floats.put(a, at, n)
                    crc.update(chunk.array(), 0, n * 4)
                    at += n
                }
            }
            fun add(s: String) = crc.update(s.toByteArray())
            val said = StringBuilder()
            for (o in scene.objects) {
                add(o.positions); add(o.tangents)
                said.append(o.id).append(o.kind).append(o.levelId)
                for (p in o.parts + o.moduleParts) said.append(p.rawPart).append(p.materialId).append(p.first).append(':').append(p.count).append(p.semanticGroup)
                said.append(o.metadata)
            }
            said.append(scene.levels).append(scene.site).append(scene.materials.values)
            val triangles = crc.value
            crc.reset(); add(said.toString())
            return "%s %08x %08x %d".format(java.util.Locale.ROOT, scene.key, triangles, crc.value, said.length)
        }
    }
}

/** A file read whole or not at all: its length and a sum of its bytes stand at its head, and it takes its place in one move. */
internal object KeptBytes {
    private const val HEAD = 16
    const val PART = ".part"

    fun write(file: File, body: Out.() -> Unit) {
        val part = File(file.path + PART)
        try {
            file.parentFile?.mkdirs()
            FileChannel.open(part.toPath(), StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE).use { ch ->
                ch.position(HEAD.toLong())
                val out = Out(ch).apply(body).also { it.flush() }
                val head = ByteBuffer.allocate(HEAD).order(ByteOrder.LITTLE_ENDIAN).putLong(ch.position()).putLong(out.sum).apply { flip() }
                while (head.hasRemaining()) ch.write(head, head.position().toLong())
            }
            Files.move(part.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: IOException) {
            // No room, or the system is clearing its cache: the next start works it out again.
            android.util.Log.w("BuildPlan", "a derived house was not kept: ${e.message}")
            part.delete()
        }
    }

    /** Null when there is none, or when it is not all there. The buffers handed out go on lying in the file's own memory. */
    fun read(file: File): In? {
        if (!file.isFile) return null
        try {
            FileChannel.open(file.toPath(), StandardOpenOption.READ, StandardOpenOption.WRITE).use { ch ->
                val size = ch.size()
                if (size < HEAD || size > Int.MAX_VALUE) return null
                val all = ch.map(FileChannel.MapMode.PRIVATE, 0, size).order(ByteOrder.LITTLE_ENDIAN)
                if (all.getLong(0) != size) return null
                all.position(HEAD)
                if (all.getLong(8) != CRC32().apply { update(all.duplicate()) }.value) return null
                return In(all)
            }
        } catch (e: IOException) {
            android.util.Log.w("BuildPlan", "a kept house cannot be read: ${e.message}")
            return null
        }
    }

    class Out(private val ch: FileChannel) {
        private val crc = CRC32()
        private val chunk = ByteBuffer.allocateDirect(1 shl 16).order(ByteOrder.LITTLE_ENDIAN)
        val sum get() = crc.value

        fun flush() {
            chunk.flip()
            crc.update(chunk.duplicate())
            while (chunk.hasRemaining()) ch.write(chunk)
            chunk.clear()
        }

        private fun room(n: Int) = chunk.also { if (it.remaining() < n) flush() }
        fun int(v: Int) { room(4).putInt(v) }
        fun double(v: Double) { room(8).putDouble(v) }
        fun float(v: Float) { room(4).putFloat(v) }
        fun flag(v: Boolean) = int(if (v) 1 else 0)
        fun text(v: String) = bytes(v.toByteArray())
        fun bytes(v: ByteArray) { int(v.size); raw(ByteBuffer.wrap(v)) }
        fun floats(v: FloatArray) { int(v.size); for (f in v) float(f) }
        fun ints(v: IntArray) { int(v.size); for (i in v) int(i) }
        /** All of it, wherever its reader has got to. On a boundary of eight, so it can be used where it lies. */
        fun buffer(v: ByteBuffer) {
            int(v.capacity())
            flush()
            repeat(((8 - ch.position() % 8) % 8).toInt()) { chunk.put(0) }
            raw(v.duplicate().apply { clear() })
        }
        fun <T> list(v: Collection<T>, one: (T) -> Unit) { int(v.size); v.forEach(one) }
        fun <T : Any> maybe(v: T?, one: (T) -> Unit) { flag(v != null); v?.let(one) }

        private fun raw(v: ByteBuffer) {
            while (v.hasRemaining()) {
                if (!chunk.hasRemaining()) flush()
                val n = minOf(chunk.remaining(), v.remaining())
                chunk.put(v.duplicate().apply { limit(position() + n) })
                v.position(v.position() + n)
            }
        }
    }

    class In(private val b: ByteBuffer) {
        fun int() = b.int
        fun double() = b.double
        fun float() = b.float
        fun flag() = b.int != 0
        fun text() = String(bytes())
        fun bytes() = ByteArray(b.int).also { b.get(it) }
        fun floats(): FloatArray { val a = FloatArray(b.int); b.asFloatBuffer().get(a); b.position(b.position() + a.size * 4); return a }
        fun ints(): IntArray { val a = IntArray(b.int); b.asIntBuffer().get(a); b.position(b.position() + a.size * 4); return a }
        fun buffer(): ByteBuffer {
            val n = b.int
            b.position((b.position() + 7) / 8 * 8)
            val at = b.position()
            b.position(at + n)
            return b.duplicate().apply { limit(at + n); position(at) }.slice().order(ByteOrder.nativeOrder())
        }
        fun <T> list(one: () -> T): List<T> = List(b.int) { one() }
        fun <T : Any> maybe(one: () -> T): T? = if (flag()) one() else null

        /** What [read] makes of all of it, or null when it is not what was expected there. */
        fun <T> whole(read: In.() -> T): T? = try {
            read().takeIf { !b.hasRemaining() }
        } catch (e: BufferUnderflowException) { null } catch (e: IllegalArgumentException) { null } catch (e: IndexOutOfBoundsException) { null }
    }
}

// ---- the parts, one after another; a change here or in one of the classes comes with a new version of the app

private fun KeptBytes.Out.parts(p: KeptHouse.Parts) {
    list(p.edges.groups) { g ->
        text(g.objectId); text(g.visibilityClass); int(g.tier.ordinal); list(g.partnerClasses, ::text); list(g.partners, ::text); flag(g.over); floats(g.positions)
    }
    list(p.edges.counts.entries) { int(it.key.ordinal); int(it.value) }
    list(p.covers) { c ->
        text(c.objectId); floats(c.positions); floats(c.tangents); ints(c.indices); int(c.tileCount); int(c.cutCount); int(c.planeCount); box(c.bounds)
        list(c.dropped.entries) { int(it.key.ordinal); int(it.value) }
        floats(c.tileData)
        maybe(c.structure) { s -> floats(s.positions); floats(s.tangents); ints(s.indices); floats(s.pieceData); int(s.rafterIndexCount); int(s.battenCount); int(s.rafterCount) }
        maybe(c.flashing) { f -> floats(f.positions); floats(f.tangents); ints(f.indices); int(f.pieceCount) }
    }
    p.bricks.keep(this)
    list(p.floors) { it.keep(this) }
    maybe(p.site) { it.keep(this) }
    maybe(p.land) { bytes(it.pixels); float(it.laneX); float(it.laneZ) }
    maybe(p.fringe) { f -> buffer(f.vertices); buffer(f.indices); int(f.vertexCount); int(f.indexCount); flag(f.rooted); floats(f.low); floats(f.high) }
}

private fun KeptBytes.In.parts(): KeptHouse.Parts {
    val groups = list { val id = text(); val kind = text(); val tier = EdgeTier.entries[int()]; val a = list(::text); val b = list(::text); val over = flag(); EdgeGroup(id, kind, tier, a, b, floats(), over) }
    val edges = FeatureEdgeSet(groups, list { EdgeClass.entries[int()] to int() }.toMap())
    val covers = list {
        val id = text(); val p = floats(); val t = floats(); val i = ints(); val tiles = int(); val cut = int(); val planes = int(); val box = box()
        val dropped = list { TileDrop.entries[int()] to int() }.toMap()
        val data = floats()
        val timber = maybe { val sp = floats(); val st = floats(); val si = ints(); val sd = floats(); val n = int(); val battens = int(); RoofStructureMesh(sp, st, si, sd, n, battens, int()) }
        val sheet = maybe { val sp = floats(); val st = floats(); val si = ints(); RoofFlashingMesh(sp, st, si, int()) }
        RoofCoverBatch(id, p, t, i, tiles, cut, planes, box, dropped, data, timber, sheet)
    }
    val bricks = WallBricks.kept(this)
    val floors = list { FloorCast.kept(this) }
    val site = maybe { BuildSite.kept(this) }
    val land = maybe { val px = bytes(); val x = float(); GroundMap.Kept(px, x, float()) }
    val fringe = maybe { val v = buffer(); val i = buffer(); val n = int(); val m = int(); val rooted = flag(); val low = floats(); Turf.Blades(v, i, n, m, rooted, low, floats()) }
    return KeptHouse.Parts(edges, covers, bricks, floors, site, land, fringe)
}

internal fun KeptBytes.Out.point(p: Vec3) { double(p.x); double(p.y); double(p.z) }
internal fun KeptBytes.In.point(): Vec3 { val x = double(); val y = double(); return Vec3(x, y, double()) }
internal fun KeptBytes.Out.box(b: Bounds) { point(b.min); point(b.max) }
internal fun KeptBytes.In.box(): Bounds { val a = point(); return Bounds(a, point()) }
