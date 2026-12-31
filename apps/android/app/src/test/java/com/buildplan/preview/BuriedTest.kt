package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.Buried
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelFrame
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.TangentFrames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** 1435: where two walls are one plane, the faces they turn to each other never show at the edge between them. */
class BuriedTest {
    private val scene by lazy { TestScenes.scene("dom-w-mystkowie") }
    /** An older house, whose finishes are still plates before its walls (1439 made them a part of the wall's face). */
    private val plated by lazy { TestScenes.scene("marcowki-c-v35423") }

    @Test
    fun `a finish of a wall is a part of its face`() {
        // (the houses sealed before finishes were seated keep their plates)
        for (key in listOf("dom-w-mystkowie", "marcowki-c-v35501", "bakopy-g2e-v3620", "lucernie-v3630")) {
            val house = TestScenes.scene(key)
            val walls = house.objects.filter { it.kind == "wall" }.map { it.id }.toSet()
            for (m in house.bundle.scene.meshes) if (m.part == "SURFACE_REGION") assertTrue("$key ${m.solidId}", ":reveal:" in m.solidId)
            assertTrue(key, house.objects.any { o -> o.id in walls && o.parts.count { it.part == GeometryPart.WALL } > 1 })
        }
    }

    private fun middle(o: SceneObject, t: Int): Vec3 = o.positions.let { p -> val i = t * 9
        Vec3((p[i] + p[i + 3] + p[i + 6]) / 3.0, (p[i + 1] + p[i + 4] + p[i + 7]) / 3.0, (p[i + 2] + p[i + 5] + p[i + 8]) / 3.0) }

    private fun holds(o: SceneObject, t: Int, q: Vec3): Boolean {
        val p = o.positions; val i = t * 9
        val n = ModelFrame.triangleNormal(p, t)
        val c = List(3) { Vec3(p[i + it * 3].toDouble(), p[i + it * 3 + 1].toDouble(), p[i + it * 3 + 2].toDouble()) }
        return (0..2).all { ((c[(it + 1) % 3] - c[it]) cross (q - c[it])) dot n >= -1e-6 }
    }

    @Test
    fun `the end of a wall against the next one is marked, and its face is not`() {
        val walls = scene.objects.filter { it.kind == "wall" }
        var ends = 0; var faces = 0
        for (w in walls) for (p in w.parts.filter { it.part == GeometryPart.WALL }) for (t in p.first / 3 until (p.first + p.count) / 3) {
            val n = ModelFrame.triangleNormal(w.positions, t); val at = middle(w, t)
            val against = walls.any { o -> o !== w && o.parts.any { q -> q.part == GeometryPart.WALL && (q.first / 3 until (q.first + q.count) / 3).any { s ->
                val m = ModelFrame.triangleNormal(o.positions, s)
                (m dot n) < -0.9999 && abs((middle(o, s) - at) dot n) < 0.002 && holds(o, s, at)
            } } }
            if (against && abs(n.y) > 0.99 && area(w.positions, t) > 1e-5) { ends++; assertTrue("${w.id} $t", Buried.isMarked(w, t)) }
            if (abs(n.y) < 0.01 && !Buried.isMarked(w, t)) faces++
        }
        assertTrue("$ends", ends > 10)
        assertTrue("$faces", faces > 300)
    }

    @Test
    fun `a wall under a coat of paint of its own thickness is marked`() {
        val scene = plated
        val wall = scene.objects.single { it.id == "ring-main-0-w0" }
        val paint = scene.objects.filter { it.parts.any { p -> p.part == GeometryPart.SURFACE_REGION } }.filter { it.bounds.max.z > wall.bounds.max.z }
        var under = 0
        for (t in 0 until wall.triangleCount) if (ModelFrame.triangleNormal(wall.positions, t).z > 0.99 && area(wall.positions, t) > 1e-3) {
            val at = middle(wall, t)
            val front = paint.any { o -> (0 until o.triangleCount).any { s -> ModelFrame.triangleNormal(o.positions, s).z > 0.99 && holds(o, s, at) } }
            if (front) { under++; assertTrue("$t at $at", Buried.isMarked(wall, t)) }
        }
        assertTrue("$under", under > 3)
    }

    @Test
    fun `the rim of a coat of paint is lit as the face it belongs to`() {
        val scene = plated
        val coats = scene.objects.flatMap { o -> o.parts.filter { it.part == GeometryPart.SURFACE_REGION }.map { o to it } }
        var thin = 0; var rims = 0
        for ((o, p) in coats) {
            val of = p.first / 3 until (p.first + p.count) / 3
            fun span(k: Int) = (p.first until p.first + p.count).map { o.positions[it * 3 + k] }.let { it.max() - it.min() }
            val way = if (span(0) < 0.012f) Vec3(1.0, 0.0, 0.0) else if (span(2) < 0.012f) Vec3(0.0, 0.0, 1.0) else continue
            val great = of.filter { abs(ModelFrame.triangleNormal(o.positions, it) dot way) > 0.99 && !Buried.isMarked(o, it) && area(o.positions, it) > 1e-3 }
            // (a strip that stands free in a reveal is seen from both sides)
            if (great.map { ModelFrame.triangleNormal(o.positions, it) dot way > 0 }.distinct().size != 1) continue
            thin++
            val front = great.first()
            for (t in of) if (abs(ModelFrame.triangleNormal(o.positions, t) dot way) < 0.5) {
                rims++
                val sign = if (Buried.isMarked(o, t)) -1 else 1
                for (v in 0..2) for (k in 0..3) assertEquals("${o.id} $t", o.tangents[front * 12 + k], o.tangents[t * 12 + v * 4 + k] * sign, 2e-4f)
            }
        }
        assertTrue("$thin coats, $rims rims", thin > 5 && rims > 40)
        // a cladding is a thing with sides of its own
        val board = this.scene.objects.first { it.parts.all { p -> p.part == GeometryPart.SURFACE_REGION } && it.bounds.size.let { s -> minOf(s.x, s.z) } > 0.05 }
        assertTrue((0 until board.triangleCount).map { t -> List(4) { k -> (abs(board.tangents[t * 12 + k]) * 100).toInt() } }.distinct().size > 2)
    }

    @Test
    fun `nothing seen from outside is marked`() {
        val far = scene.objects.filter { it.kind == "wall" }.maxOf { it.bounds.max.x }
        for (w in scene.objects.filter { it.kind == "wall" }) for (p in w.parts.filter { it.part == GeometryPart.WALL }) for (t in p.first / 3 until (p.first + p.count) / 3) {
            val at = middle(w, t); val n = ModelFrame.triangleNormal(w.positions, t)
            // the two long sides of the house stand free, up to the sheet metal lapped over their tops
            if (abs(at.x - far) < 0.001 && n.x > 0.99 && at.y < 3.0) assertTrue("${w.id} $t", !Buried.isMarked(w, t))
        }
    }

    @Test
    fun `a mark is the same turn`() {
        // (a triangle of a few square millimetres does not tell its own direction so exactly; the rim of a coat has its face's)
        for (o in scene.objects) for (p in o.parts) if (p.part != GeometryPart.SURFACE_REGION) for (t in p.first / 3 until (p.first + p.count) / 3) if (area(o.positions, t) > 1e-4) {
            val q = FloatArray(4) { o.tangents[t * 12 + it] }
            val n = ModelFrame.triangleNormal(o.positions, t)
            assertEquals(0.0, (TangentFrames.rotate(q, Vec3(0.0, 0.0, 1.0)) - n).length, 2e-3)
        }
    }

    /** What the bundle says, before anything is cut: every triangle of [id] and [part], render frame. */
    private fun stated(id: String, part: String): FloatArray =
        scene.bundle.scene.meshes.filter { it.objectId == id && it.part == part }.map { ModelFrame.renderPositions(it.positions) }
            .fold(FloatArray(0)) { a, b -> a + b }

    private fun area(p: FloatArray, t: Int): Double { val i = t * 9
        val c = List(3) { Vec3(p[i + it * 3].toDouble(), p[i + it * 3 + 1].toDouble(), p[i + it * 3 + 2].toDouble()) }
        return ((c[1] - c[0]) cross (c[2] - c[0])).length / 2 }

    @Test
    fun `cutting changes no surface`() {
        var more = 0
        for (o in scene.objects) for ((part, runs) in o.parts.groupBy { it.rawPart }) {
            val before = stated(o.id, part)
            var sum = 0.0
            for (p in runs) for (t in p.first / 3 until (p.first + p.count) / 3) sum += area(o.positions, t)
            val was = (0 until before.size / 9).sumOf { area(before, it) }
            assertEquals("${o.id} $part", was, sum, 1e-3 * (1 + was))
            more += runs.sumOf { it.count } / 3 - before.size / 9
        }
        assertTrue("$more", more in 500..9_000)
    }

    @Test
    fun `a piece is covered or it is not`() {
        // the faces standing walls turn to each other: every piece that is marked has another solid's face on it everywhere
        class Tri(val o: SceneObject, val t: Int, val n: Vec3)
        val solids = scene.objects.flatMap { o -> o.parts.filter { it.motion == null && (it.part == GeometryPart.ROOF || it.part.name in setOf("WALL", "SURFACE_REGION", "WALL_PANEL", "SLAB", "CHIMNEY", "LINEAR_SOLID", "ROOF_TRIM", "BALCONY")) }
            .flatMap { p -> (p.first / 3 until (p.first + p.count) / 3).map { Tri(o, it, ModelFrame.triangleNormal(o.positions, it)) } } }
        val byNormal = solids.groupBy { Triple(Math.round(it.n.x * 20), Math.round(it.n.y * 20), Math.round(it.n.z * 20)) }
        var marked = 0; var seen = 0; var wrong = 0
        for (f in solids.filter { it.o.kind == "wall" && area(it.o.positions, it.t) > 1e-3 }) {
            val at = middle(f.o, f.t)
            val back = byNormal[Triple(Math.round(-f.n.x * 20), Math.round(-f.n.y * 20), Math.round(-f.n.z * 20))].orEmpty()
                .filter { g -> (middle(g.o, g.t) - at).dot(f.n) in -0.095..0.0025 && holds(g.o, g.t, at) }.map { it to (middle(it.o, it.t) - at).dot(f.n) }
            val same = byNormal[Triple(Math.round(f.n.x * 20), Math.round(f.n.y * 20), Math.round(f.n.z * 20))].orEmpty()
                .filter { g -> g.o !== f.o && back.any { it.first.o === g.o } && holds(g.o, g.t, at) }.map { it to (middle(it.o, it.t) - at).dot(f.n) }
            // another solid stands against it, or begins behind it and ends before it
            val against = back.any { (g, far) -> far > -0.0004 || g.o !== f.o && same.any { it.first.o === g.o && it.second > 0.0005 } &&
                same.none { it.first.o === g.o && it.second < 0.0 && it.second > far } }
            if (Buried.isMarked(f.o, f.t)) { marked++; if (!against) wrong++ } else { seen++; if (against) wrong++ }
        }
        assertTrue("$marked marked, $seen seen", marked > 100 && seen > 300)
        assertTrue("$wrong of ${marked + seen}", wrong * 200 < marked + seen)
    }
}
