package com.buildplan.preview.presentation

import com.buildplan.preview.costs.FloorPlans
import com.buildplan.preview.costs.PlanPoint
import com.buildplan.preview.costs.PlanRegion
import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.BundleMotion
import com.buildplan.preview.scene.ChainLink
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.ScenePart
import com.buildplan.preview.scene.Standing
import com.buildplan.preview.scene.TangentFrames
import com.buildplan.preview.scene.Visibility
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * OWNER (1426): "jak jest strop lany, to powyżej betonu nie ma ścian … powinno być w jednym z pokoi otwierane schody
 * składane na poddasze z piętra".
 *
 * A house with concrete under its roof ([RoofSlab]) has a ceiling, so its walls end there. What stands inside the house
 * is cut at the ceiling for good; what carries the gables goes on up to the roof and is cut only while the roof is off
 * ([Standing]). And the attic over the ceiling is reached by a folding stair in the ceiling of one of the rooms, which
 * opens to a tap as a door does. Read from the scene as the compiler made it, once, before anything else looks at it;
 * the model on the disk and the editor's own are not touched.
 */
/*
 * OWNER (1427): "jak zostaje parter, to dom powinien się przyciąć do parteru, czyli te wystające daszki nie powinny być
 * pokazane". What the model puts on the lowest storey and lets rise through the house — the frames round the gables, the
 * chimneys — is cut at the floor of the next storey while only the lowest is shown ([SceneObject.storey]).
 */
internal object AtticStory {
    const val STAIR = "atticStair"
    const val STAIR_ID = "attic-stair"
    private const val PROUD = 0.05
    /** What ends this near the next floor, a parapet or a landing's rail, is the storey's own. */
    private const val RISES = 0.5
    private val BODY = setOf("wall", "wallPanel", "surfaceRegion", "linearSolid", "opening")

    /** As much of [o] as stands under the height [h], closed on top. */
    fun under(o: SceneObject, h: Double): SceneObject = Cut(o, h, null).inside()

    fun of(scene: ModelScene): ModelScene = ceiled(scene).let { house ->
        val at = storeyTop(house) ?: return@let house
        val kept = house.objects.filter { Visibility.isRoof(it) && it.hasGeometry && it.levelId == house.groundLevelId }.map { it.bounds }
        var any = false
        val objects = house.objects.map { o ->
            val b = o.bounds
            if ((o.kind !in BODY && o.kind != "chimney") || !o.hasGeometry || o.levelId != null && o.levelId != house.groundLevelId || Visibility.isRoof(o) || o.moduleParts.isNotEmpty() ||
                o.parts.any { it.part.isTranslucent || it.motion != null } || b.max.y < at + RISES || b.min.y > at - RISES ||
                // A wing of one storey keeps its roof, and all that stands under it.
                kept.any { r -> r.max.y > b.max.y - 0.1 && b.center.x in r.min.x..r.max.x && b.center.z in r.min.z..r.max.z }) return@map o
            any = true
            Cut(o, at, null).storey()
        }
        if (any) house.with(objects) else house
    }

    /** Where the storey over the lowest begins; null for a house of one. */
    private fun storeyTop(scene: ModelScene): Double? {
        val ground = scene.levels.firstOrNull { it.id == scene.groundLevelId }?.elevation ?: return null
        return scene.levels.map { it.elevation }.filter { it > ground + 1.8 }.minOrNull()
    }

    private fun ceiled(scene: ModelScene): ModelScene {
        val frames = WallFrame.all(scene)
        val slabs = scene.objects.mapNotNull { o -> RoofSlab.of(o, scene, frames)?.takeIf { !it.ceiling.isInfinite() }?.let { o to it } }
        if (slabs.isEmpty()) return scene
        val objects = scene.objects.map { o ->
            val b = o.bounds
            val (roof, slab) = slabs.firstOrNull { (r, s) ->
                o.kind in BODY && o.hasGeometry && !Visibility.isRoof(o) && o.parts.none { it.part.isTranslucent || it.motion != null } && b.max.y > s.ceiling + PROUD + 0.02 &&
                    b.min.y < s.ceiling && b.center.x in r.bounds.min.x..r.bounds.max.x && b.center.z in r.bounds.min.z..r.bounds.max.z && b.max.y <= r.bounds.max.y + 0.1
            } ?: return@map o
            val frame = frames[o.id]
            if (frame != null && !frame.exterior) Cut(o, slab.ceiling + PROUD, frame).inside() else Cut(o, slab.ceiling + PROUD, frame).gable(roof.id)
        }
        val cut = scene.with(objects)
        val stair = slabs.firstNotNullOfOrNull { (_, s) -> AtticStair.of(cut, s) } ?: return cut
        return scene.with(objects + stair)
    }

    private fun ModelScene.with(objects: List<SceneObject>) = ModelScene(key, title, subtitle, bundle, objects, levels, bounds, materials, site)
}

/** Triangles for a [SceneObject], each vertex with its frame. */
internal class SolidMesh {
    val positions = ArrayList<Float>(); val tangents = ArrayList<Float>()
    val size get() = positions.size / 3
    fun put(p: Vec3, q: FloatArray) { positions += p.x.toFloat(); positions += p.y.toFloat(); positions += p.z.toFloat(); for (c in q) tangents += c }
    fun quad(a: Vec3, b: Vec3, c: Vec3, d: Vec3, out: Vec3) {
        val q = TangentFrames.fromNormal(out)
        val turned = ((b - a) cross (c - a)) dot out < 0
        for (p in if (turned) listOf(a, c, b, a, d, c) else listOf(a, b, c, a, c, d)) put(p, q)
    }
    /** A box between two corners of the frame [at] maps to the world. */
    fun box(x0: Double, x1: Double, y0: Double, y1: Double, z0: Double, z1: Double, at: (Double, Double, Double) -> Vec3) {
        val mid = at((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2)
        fun face(a: Vec3, b: Vec3, c: Vec3, d: Vec3) { val n = ((b - a) cross (c - a)).normalized(); quad(a, b, c, d, if (n dot (a - mid) < 0) n * -1.0 else n) }
        for (x in doubleArrayOf(x0, x1)) face(at(x, y0, z0), at(x, y1, z0), at(x, y1, z1), at(x, y0, z1))
        for (y in doubleArrayOf(y0, y1)) face(at(x0, y, z0), at(x1, y, z0), at(x1, y, z1), at(x0, y, z1))
        for (z in doubleArrayOf(z0, z1)) face(at(x0, y0, z), at(x1, y0, z), at(x1, y1, z), at(x0, y1, z))
    }
}

/** One element parted at the height [h]. */
private class Cut(private val o: SceneObject, private val h: Double, private val frame: WallFrame?) {
    private val alongX = o.bounds.size.x >= o.bounds.size.z
    private val along = frame?.let { Vec3(it.dirX, 0.0, it.dirZ) } ?: if (alongX) Vec3(1.0, 0.0, 0.0) else Vec3(0.0, 0.0, 1.0)
    private val across = Vec3(-along.z, 0.0, along.x)

    private class Halves(val low: SolidMesh, val high: SolidMesh, val section: List<Pair<Vec3, Vec3>>)

    private fun part(p: ScenePart): Halves {
        val low = SolidMesh(); val high = SolidMesh(); val section = ArrayList<Pair<Vec3, Vec3>>()
        for (v in p.first until p.first + p.count - 2 step 3) {
            val t = (0..2).map { k -> Vec3(o.positions[(v + k) * 3].toDouble(), o.positions[(v + k) * 3 + 1].toDouble(), o.positions[(v + k) * 3 + 2].toDouble()) }
            val q = FloatArray(4) { o.tangents[v * 4 + it] }
            if (t.all { it.y <= h + 1e-6 }) { for (c in t) low.put(c, q); continue }
            if (t.all { it.y >= h - 1e-6 }) { for (c in t) high.put(c, q); continue }
            val under = ArrayList<Vec3>(); val over = ArrayList<Vec3>(); val on = ArrayList<Vec3>()
            for (i in 0..2) {
                val a = t[i]; val b = t[(i + 1) % 3]
                if (a.y <= h) under += a
                if (a.y >= h) over += a
                if ((a.y - h) * (b.y - h) < 0) {
                    // From the lower end always, so that both faces of a side meet it at the same point.
                    val (d, u) = if (a.y < b.y) a to b else b to a
                    val k = (h - d.y) / (u.y - d.y)
                    val m = Vec3(d.x + (u.x - d.x) * k, h, d.z + (u.z - d.z) * k)
                    under += m; over += m; on += m
                } else if (a.y == h) on += a
            }
            for (i in 1 until under.size - 1) { low.put(under[0], q); low.put(under[i], q); low.put(under[i + 1], q) }
            for (i in 1 until over.size - 1) { high.put(over[0], q); high.put(over[i], q); high.put(over[i + 1], q) }
            if (on.size == 2) section += on[0] to on[1]
        }
        return Halves(low, high, section)
    }

    /** The face the cut leaves, looking up: as long as the element's own sides are there, as deep as it is. */
    private fun lid(section: List<Pair<Vec3, Vec3>>): SolidMesh {
        val out = SolidMesh()
        if (section.isEmpty()) return out
        val points = section.flatMap { listOf(it.first, it.second) }
        val v0 = points.minOf { it dot across }; val v1 = points.maxOf { it dot across }
        val runs = ArrayList<DoubleArray>()
        for ((a, b) in section.filter { (a, b) -> val d = b - a; d.length > 1e-4 && abs(d dot along) > 0.9 * d.length }.map { (a, b) -> min(a dot along, b dot along) to max(a dot along, b dot along) }.sortedBy { it.first }) {
            val last = runs.lastOrNull()
            if (last != null && a <= last[1] + 2e-3) last[1] = max(last[1], b) else runs += doubleArrayOf(a, b)
        }
        fun at(u: Double, v: Double) = along * u + across * v + Vec3.UP * h
        for ((a, b) in runs.map { it[0] to it[1] }) if (b - a > 0.01 && v1 - v0 > 0.005) out.quad(at(a, v0), at(b, v0), at(b, v1), at(a, v1), Vec3.UP)
        return out
    }

    private fun build(meshes: List<SolidMesh>, parts: List<ScenePart>, standing: Standing?, bounds: Bounds, storey: Standing? = null): SceneObject {
        val positions = FloatArray(meshes.sumOf { it.positions.size }); val tangents = FloatArray(meshes.sumOf { it.tangents.size })
        var p = 0; var t = 0
        for (m in meshes) { for (f in m.positions) positions[p++] = f; for (f in m.tangents) tangents[t++] = f }
        return SceneObject(o.id, o.kind, o.levelId, positions, tangents, parts, bounds, parts.sumOf { it.count } / 3, o.metadata, o.moduleParts, standing, storey)
    }

    private fun ScenePart.at(first: Int, count: Int) = ScenePart(part, rawPart, materialId, first, count, semanticGroup, rawSemanticGroup, motion)

    /** The object as it is, and behind its own vertices once more as much of each part as stands under the cut. */
    fun storey(): SceneObject {
        val halves = o.parts.map(::part)
        val top = lid(halves.flatMap { it.section })
        val nothing = SolidMesh().also { m -> repeat(3) { m.put(o.bounds.min, TangentFrames.fromNormal(Vec3.UP)) } }
        val whole = SolidMesh().also { m -> for (f in o.positions) m.positions += f; for (f in o.tangents) m.tangents += f }
        val meshes = arrayListOf(whole, nothing)
        var at = whole.size + nothing.size
        val first = IntArray(o.parts.size) { whole.size }; val count = IntArray(o.parts.size) { 3 }
        for ((i, half) in halves.withIndex()) {
            val n = half.low.size + if (i == 0) top.size else 0
            if (n == 0) continue
            if (i == 0) meshes += top
            meshes += half.low
            first[i] = at; count[i] = n; at += n
        }
        return build(meshes, o.parts, o.standing, o.bounds, Standing("", h, first, count))
    }

    /** Inside the house nothing is left over the ceiling. */
    fun inside(): SceneObject {
        if (o.moduleParts.isNotEmpty()) return o
        val halves = o.parts.map(::part)
        val top = lid(halves.flatMap { it.section })
        val meshes = ArrayList<SolidMesh>(); val parts = ArrayList<ScenePart>()
        var at = 0
        for ((i, p) in o.parts.withIndex()) {
            val low = halves[i].low
            val own = if (i == 0) low.size + top.size else low.size
            if (own == 0) continue
            meshes += low; if (i == 0) meshes += top
            parts += p.at(at, own); at += own
        }
        return build(meshes, parts, null, Bounds(o.bounds.min, Vec3(o.bounds.max.x, h, o.bounds.max.z)))
    }

    /** Whole under its roof; without it as much as stands under the ceiling. Both are runs of the same vertices. */
    fun gable(roofId: String): SceneObject {
        if (o.moduleParts.isNotEmpty()) return o
        val halves = o.parts.map(::part)
        val top = lid(halves.flatMap { it.section })
        // Three points in one place, for a part of which nothing stands.
        val nothing = SolidMesh().also { m -> repeat(3) { m.put(o.bounds.min, TangentFrames.fromNormal(Vec3.UP)) } }
        val meshes = arrayListOf(nothing); val parts = ArrayList<ScenePart>()
        val first = IntArray(o.parts.size); val count = IntArray(o.parts.size)
        var at = nothing.size
        for ((i, p) in o.parts.withIndex()) {
            val (low, high) = halves[i].low to halves[i].high
            val lid = if (i == 0) top.size else 0
            if (i == 0) meshes += top
            meshes += low; meshes += high
            if (lid + low.size == 0) { first[i] = 0; count[i] = 3 } else { first[i] = at; count[i] = lid + low.size }
            parts += p.at(at + lid, low.size + high.size)
            at += lid + low.size + high.size
        }
        return build(meshes, parts, Standing(roofId, h, first, count), o.bounds)
    }
}

/**
 * The folding stair: a frame in the ceiling, a lid hung at one end of it and three lengths of ladder folded on the lid.
 * DISPLAY ASSUMPTION, all of its measures; where it stands is chosen from the plan ([place]).
 */
internal object AtticStair {
    private const val WIDE = 0.62
    private const val RIM = 0.04
    private const val PITCH = 66.0
    private const val RAIL = 0.075
    private const val LAY = 0.022
    private const val STEP = 0.012

    class Place(val hinge: Vec3, val dir: Vec3, val room: PlanRegion)

    fun of(scene: ModelScene, slab: RoofSlab): SceneObject? {
        val rise = slab.ceiling - slab.floor
        val angle = Math.toRadians(PITCH)
        val length = rise / sin(angle) / 3
        val hatch = length + 0.05
        val place = place(scene, slab, hatch, rise / kotlin.math.tan(angle)) ?: return null
        val d = place.dir; val side = d cross Vec3.UP
        fun at(x: Double, y: Double, z: Double) = place.hinge + d * x + Vec3.UP * y + side * z
        val half = WIDE / 2
        val meshes = ArrayList<SolidMesh>(); val parts = ArrayList<ScenePart>()
        val leaf = scene.objects.firstOrNull { it.kind == "door" && it.levelId == place.room.levelId }?.parts?.firstOrNull { it.part == GeometryPart.DOOR_LEAF }
        var from = 0
        fun add(mesh: SolidMesh, part: GeometryPart, material: String?, group: Int?, chain: List<ChainLink>) {
            meshes += mesh
            parts += ScenePart(part, part.name, material, from, mesh.size, motion = group?.let { BundleMotion(group = it, operation = "FOLDING_STAIR", chain = chain) })
            from += mesh.size
        }
        // The frame goes through the concrete.
        add(SolidMesh().also { m ->
            val low = -0.02; val high = RoofSlab.THICK + 0.02
            for (s in doubleArrayOf(-half - RIM, half)) m.box(-RIM, hatch + RIM, low, high, s, s + RIM, ::at)
            for (x in doubleArrayOf(-RIM, hatch)) m.box(x, x + RIM, low, high, -half, half, ::at)
        }, GeometryPart.DOOR_FRAME, leaf?.materialId, null, emptyList())
        val down = side * -1.0
        val lid = ChainLink(at(0.0, 0.0, 0.0), down, PITCH, 0f, 0.46f)
        val second = ChainLink(at(length, LAY + RAIL + 0.004, 0.0), down, 180.0, 0.36f, 0.72f)
        val third = ChainLink(at(0.0, LAY + 2 * RAIL + 0.012, 0.0), side, 180.0, 0.62f, 1f)
        add(SolidMesh().also { it.box(0.0, hatch, -0.018, 0.012, -half, half, ::at) }, GeometryPart.DOOR_LEAF, leaf?.materialId, 0, listOf(lid))
        // Each length is drawn where it is in the unfolded ladder and folded back from there: half a turn about its hinges.
        val h2 = LAY + RAIL + 0.004; val h3 = LAY + 2 * RAIL + 0.012
        val lean = Math.toRadians(PITCH)
        for (n in 0..2) {
            fun fold(x: Double, y: Double, z: Double): Vec3 = when (n) {
                0 -> at(x, y, z)
                1 -> at(2 * length - x, 2 * h2 - y, z)
                else -> at(x - 2 * length, y + 2 * (h3 - h2), z)
            }
            val x0 = n * length + 0.004; val x1 = (n + 1) * length - 0.004
            val m = SolidMesh()
            // The lowest feet are cut to the floor by standing on it.
            for (s in doubleArrayOf(-half + 0.08, half - 0.08 - 0.028)) m.box(x0, x1, LAY, LAY + RAIL, s, s + 0.028, ::fold)
            val steps = max(3, Math.round((x1 - x0) * sin(lean) / 0.25).toInt())
            for (k in 0 until steps) {
                val c = x0 + (x1 - x0) * (k + 0.5) / steps; val y = LAY + RAIL / 2
                // Level once the ladder leans.
                fun level(a: Double, b: Double, z: Double): Vec3 = fold(c + a * kotlin.math.cos(lean) - b * sin(lean), y + a * sin(lean) + b * kotlin.math.cos(lean), z)
                m.box(-RAIL / 2 / sin(lean) , RAIL / 2 / sin(lean), -STEP, STEP, -half + 0.108, half - 0.108, ::level)
            }
            add(m, GeometryPart.DOOR_LEAF, leaf?.materialId, n + 1, listOf(lid, second, third).take(n + 1))
        }
        val positions = FloatArray(from * 3); val tangents = FloatArray(from * 4)
        var p = 0; var t = 0
        for (m in meshes) { for (f in m.positions) positions[p++] = f; for (f in m.tangents) tangents[t++] = f }
        var box = Bounds.EMPTY
        for (i in 0 until from) box = box.union(Bounds.around(Vec3(positions[i * 3].toDouble(), positions[i * 3 + 1].toDouble(), positions[i * 3 + 2].toDouble())))
        return SceneObject(AtticStory.STAIR_ID, AtticStory.STAIR, place.room.levelId, positions, tangents, parts, box, from / 3, null)
    }

    /**
     * A room under the level part of the ceiling with a floor to stand on where the ladder comes down. The one with the
     * most doors is where everybody passes, so it goes first; in it the hatch keeps to a wall.
     */
    fun place(scene: ModelScene, slab: RoofSlab, hatch: Double, reach: Double): Place? {
        val level = scene.levels.firstOrNull { abs(it.elevation - slab.floor) < 0.01 }?.id ?: return null
        val floors = scene.objects.filter { it.kind == "slab" && it.hasGeometry && abs(it.bounds.max.y - slab.floor) < 0.05 }.map { FloorCast.Plan(it) }
        val doors = scene.objects.filter { it.kind == "door" && it.levelId == level && it.hasGeometry }.map { it.bounds }
        val half = WIDE / 2 + RIM
        var best: Place? = null; var most = Double.NEGATIVE_INFINITY
        for (room in FloorPlans.of(scene).flatMap { it.regions }.filter { it.levelId == level }) {
            fun free(x: Double, z: Double) = room.contains(PlanPoint(x, z))
            val ways = doors.count { b -> val c = b.center; val r = 0.35; free(c.x - r, c.z) || free(c.x + r, c.z) || free(c.x, c.z - r) || free(c.x, c.z + r) }
            val b = room.bounds
            for (dir in listOf(Vec3(1.0, 0.0, 0.0), Vec3(-1.0, 0.0, 0.0), Vec3(0.0, 0.0, 1.0), Vec3(0.0, 0.0, -1.0))) {
                val side = dir cross Vec3.UP
                var x = b.minX
                while (x <= b.maxX) {
                    var z = b.minZ
                    while (z <= b.maxZ) {
                        fun p(u: Double, v: Double) = Vec3(x, 0.0, z) + dir * u + side * v
                        val edge = doubleArrayOf(-half - 0.04, 0.0, half + 0.04)
                        val fits = edge.all { v ->
                            doubleArrayOf(-0.1, hatch / 2, hatch + 0.1).all { u -> p(u, v).let { free(it.x, it.z) && slab.level(it.x, it.z) } } &&
                                doubleArrayOf(reach * 0.5, reach + 0.1, reach + 0.6).all { u -> p(u, v).let { q -> free(q.x, q.z) && (floors.isEmpty() || floors.any { it.inside(q.x, q.z) }) } }
                        }
                        if (fits) {
                            // How near the walls beside and behind it are: the less it hangs in the middle, the better.
                            val near = room.edges.minOf { e -> e.distanceTo(p(hatch / 2, 0.0).let { PlanPoint(it.x, it.z) }) }
                            val behind = room.edges.minOf { e -> e.distanceTo(p(0.0, 0.0).let { PlanPoint(it.x, it.z) }) }
                            val foot = p(reach, 0.0)
                            val door = doors.minOfOrNull { kotlin.math.hypot(it.center.x - foot.x, it.center.z - foot.z) } ?: 9.0
                            val score = ways * 2.0 - near - behind * 0.3 + min(door, 1.2)
                            if (score > most) { most = score; best = Place(Vec3(x, slab.ceiling, z), dir, room) }
                        }
                        z += 0.1
                    }
                    x += 0.1
                }
            }
        }
        return best
    }
}
