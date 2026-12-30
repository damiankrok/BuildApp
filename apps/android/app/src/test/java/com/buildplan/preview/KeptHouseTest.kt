package com.buildplan.preview

import com.buildplan.preview.presentation.*
import com.buildplan.preview.scene.ModelScene
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A house and its plot are derived once and read from then on, bit by bit as they were made. */
class KeptHouseTest {
    @get:Rule val temp = TemporaryFolder()
    private val scene by lazy { TestScenes.scene("marcowki-c-v35501") }
    private val plot by lazy { FenceLine(scene).preset() }

    private fun bytes(b: ByteBuffer?) = b?.let { ByteArray(it.capacity()).also { a -> it.duplicate().apply { clear() }.get(a) }.toList() }
    private fun mesh(m: BuildSite.Mesh?) = m?.let { listOf(it.positions.toList(), it.vertexCount, it.indexCount, it.bounds, bytes(it.vertices), bytes(it.triangles), bytes(it.moments), it.seconds) }

    private fun said(p: ScenePresentation): Map<String, Any?> {
        val g = p.garden!!
        return mapOf(
            "edges" to p.edges.groups.map { listOf(it.objectId, it.visibilityClass, it.tier, it.partnerClasses, it.partners, it.positions.toList(), it.over) } + p.edges.counts,
            "covers" to p.roofCovers.map { c ->
                listOf(c.objectId, c.positions.toList(), c.tangents.toList(), c.indices.toList(), c.tileCount, c.cutCount, c.planeCount, c.bounds, c.dropped, c.tileData.toList(),
                    c.structure?.let { listOf(it.positions.toList(), it.tangents.toList(), it.indices.toList(), it.pieceData.toList(), it.rafterIndexCount, it.battenCount, it.rafterCount) },
                    c.flashing?.let { listOf(it.positions.toList(), it.tangents.toList(), it.indices.toList(), it.pieceCount) })
            },
            "bricks" to p.bricks.walls.map { w ->
                val f = w.frame
                listOf(w.id, f.id, f.originX, f.originZ, f.dirX, f.dirZ, f.length, f.thickness, f.base, f.top, f.exterior, f.openings, w.first, w.end, w.count, w.bounds, w.vertexCount, w.indexCount, bytes(w.vertices), bytes(w.indices))
            } + p.bricks.hidden(p.bricks.byId.keys),
            "floors" to p.floors.map { f -> listOf(f.id, f.foot, f.underside, f.top, f.onGround) + listOf(f.props, f.boards, f.steel, f.upper, f.under).map(::mesh) },
            "site" to g.site.let { s -> listOf(s.ground, s.pit, s.mouth, s.rough, s.heap, s.cages, s.footings, s.shutters, s.insulation, s.slab).map(::mesh) + listOf(s.groundY, s.floorY, s.footingTop, s.slabBottom, s.edges) },
            "land" to g.land!!.let { listOf(it.pixels.toList(), it.laneX, it.laneZ, it.west, it.rear) },
            "fringe" to g.fringe!!.let { listOf(bytes(it.vertices), bytes(it.indices), it.vertexCount, it.indexCount, it.rooted, it.low.toList(), it.high.toList()) },
            "rest" to p.stats(scene),
        )
    }

    @Test
    fun `what is read is what was made, and nothing of it is made again`() {
        val dir = File(temp.root, "house"); val store = KeptHouse(dir, "1")
        assertNull(store.read(scene, plot))
        val fresh = ScenePresentation.kept(scene, store, savedPlot = plot.encode())
        store.write(scene, fresh, fresh.garden)
        val file = dir.listFiles()!!.single()
        val again = ScenePresentation.kept(scene, KeptHouse(dir, "1"), savedPlot = plot.encode())
        val (a, b) = said(fresh) to said(again)
        for (k in a.keys) assertTrue(k, a[k] == b[k])
        // Its buffers lie in the file's own memory: they are direct, and go on being there without the file.
        assertTrue(again.bricks.walls.first().vertices.isDirect && file.delete() && bytes(again.bricks.walls.first().vertices) == bytes(fresh.bricks.walls.first().vertices))
    }

    @Test
    fun `another house, plot or version of the app is worked out anew, and so is what is damaged`() {
        val dir = File(temp.root, "house"); val store = KeptHouse(dir, "1")
        val fresh = ScenePresentation.of(scene, savedPlot = plot.encode())
        store.write(scene, fresh, fresh.garden)
        assertNotNull(store.read(scene, plot))
        assertNull(store.read(scene, plot.copy(west = plot.west + 1)))
        val o = scene.objects.first { it.hasGeometry }
        o.positions[0] += 0.01f
        assertNull(store.read(scene, plot))
        o.positions[0] = ModelScene.from(scene.bundle, scene.key, scene.title, scene.subtitle).objectById(o.id)!!.positions[0]
        assertNotNull(store.read(scene, plot))
        val file = dir.listFiles()!!.single(); val whole = file.readBytes()
        RandomAccessFile(file, "rw").use { it.seek(whole.size / 2L); it.write(whole[whole.size / 2] + 1) }
        assertNull(store.read(scene, plot))
        file.writeBytes(whole.copyOf(whole.size / 3))
        assertNull(store.read(scene, plot))
        file.writeBytes(ByteArray(0))
        assertNull(store.read(scene, plot))
        file.writeBytes(whole)
        assertNotNull(store.read(scene, plot))
        // The next version of the app reads nothing of it and clears it away with its own first write.
        val next = KeptHouse(dir, "2")
        assertNull(next.read(scene, plot))
        next.write(scene, fresh, fresh.garden)
        assertEquals(1, dir.listFiles()!!.size)
        assertNull(store.read(scene, plot))
    }

    @Test
    fun `a picture is painted once`() {
        val store = KeptHouse(File(temp.root, "house"), "1")
        var made = 0
        val make = { made++; SiteTextures.Picture(2, ByteBuffer.allocateDirect(16).also { b -> repeat(16) { b.put(it.toByte()) }; b.rewind() }) }
        val first = store.picture("turf", make); val second = store.picture("turf", make)
        assertEquals(1, made)
        assertEquals(bytes(first.pixels), bytes(second.pixels))
        assertEquals(0, second.pixels.position())
        store.picture("earth", make)
        assertEquals(2, made)
    }
}
