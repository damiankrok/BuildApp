package com.buildplan.preview.sketch

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.round
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Metres on the plan: x to the right, z from the street into the house (up the sheet). */
@Serializable
data class SketchPoint(val x: Double, val z: Double) {
    operator fun plus(o: SketchPoint) = SketchPoint(x + o.x, z + o.z)
    operator fun minus(o: SketchPoint) = SketchPoint(x - o.x, z - o.z)
    operator fun times(k: Double) = SketchPoint(x * k, z * k)
    infix fun dot(o: SketchPoint) = x * o.x + z * o.z
    infix fun cross(o: SketchPoint) = x * o.z - z * o.x
    val length: Double get() = hypot(x, z)
}

/** A wall inside, by its middle line. */
@Serializable
data class SketchWall(val a: SketchPoint, val b: SketchPoint, val thickness: Double? = null)

/** What stands in a wall: [width] as put, [outside]/[within] the walls it may stand in. */
enum class SketchHole(val width: Double, val outside: Boolean, val within: Boolean) {
    WINDOW(1.5, true, false),
    BALCONY_DOOR(2.4, true, false),
    DOOR(0.9, true, true),
    GARAGE_DOOR(2.75, true, false),
    PASSAGE(1.2, false, true),
}

@Serializable
data class SketchOpening(val kind: SketchHole, val at: SketchPoint, val width: Double = kind.width)

/** [direction] is the engine's: `PLUS_X`, `PLUS_Z`, `MINUS_X`, `MINUS_Z`. */
@Serializable
data class SketchStair(val at: SketchPoint, val direction: String = "PLUS_Z")

/** One storey: the outside walls' outer faces, and what stands inside them. */
@Serializable
data class SketchLevel(
    val outline: List<SketchPoint>,
    val walls: List<SketchWall> = emptyList(),
    val openings: List<SketchOpening> = emptyList(),
    /** Up to the storey above, or to the attic. */
    val stair: SketchStair? = null,
    /** The picture of an upper storey's own plan; the ground floor's is the draft's. */
    val picture: SketchPicture? = null,
)

enum class SketchRoof(val pitch: Int, val pitches: IntRange) { GABLE(38, 15..55), HIP(28, 12..50), SHED(12, 3..35), FLAT(0, 0..0) }

/** The picture of a plan under the drawing: its lower left corner stands at ([x], [z]) once it is turned back by [turned] degrees about its middle. */
@Serializable
data class SketchPicture(val width: Int, val height: Int, val metresPerPixel: Double, val x: Double, val z: Double, val turned: Double = 0.0) {
    fun scaled(by: Double) = copy(metresPerPixel = metresPerPixel * by, x = x * by, z = z * by)
}

/** A house as its owner draws it. Everything the engine is not told it takes as usual and calls an assumption. */
@Serializable
data class SketchDraft(
    val id: String,
    val name: String = "",
    val levels: List<SketchLevel> = listOf(SketchLevel(SketchShapes.RECTANGLE)),
    val roof: SketchRoof = SketchRoof.GABLE,
    val pitch: Int = roof.pitch,
    /** Which way the ridge runs, `X` or `Z`; null: as the plan has it. */
    val ridge: String? = null,
    /** A lean-to's high side: `MIN_X`, `MAX_X`, `MIN_Z`, `MAX_Z`. */
    val high: String? = null,
    /** Rooms under the roof: how high their outside walls stand. */
    val knee: Double? = null,
    val picture: SketchPicture? = null,
) {
    /** The engine's words (`packages/editing/src/sketch.ts`). */
    fun toJson(fallbackName: String): JsonObject = buildJsonObject {
        put("schema", "buildapp.house-sketch")
        put("schemaVersion", 1)
        put("id", id)
        put("name", name.trim().ifEmpty { fallbackName })
        putJsonArray("storeys") {
            for ((i, l) in levels.withIndex()) addJsonObject {
                putJsonArray("outline") { for (p in l.outline) add(point(p)) }
                putJsonArray("partitions") { for (w in l.walls) addJsonObject { put("a", point(w.a)); put("b", point(w.b)); w.thickness?.let { put("thickness", tidy(it)) } } }
                putJsonArray("openings") { for (o in l.openings) addJsonObject { put("kind", o.kind.name); put("at", point(o.at)); put("width", tidy(o.width)) } }
                if (l.stair != null && (i < levels.lastIndex || attic)) putJsonObject("stair") { put("at", point(l.stair.at)); put("direction", l.stair.direction) }
            }
        }
        if (attic) putJsonObject("attic") { put("knee", tidy(knee!!)) }
        putJsonObject("roof") {
            put("kind", roof.name)
            if (roof != SketchRoof.FLAT) put("pitch", pitch)
            if (roof == SketchRoof.GABLE && ridge != null) put("ridge", ridge)
            if (roof == SketchRoof.SHED && high != null) put("high", high)
        }
    }

    fun pictureOf(storey: Int): SketchPicture? = if (storey == 0) picture else levels.getOrNull(storey)?.picture

    val attic: Boolean get() = knee != null && roof != SketchRoof.FLAT

    /** Everything drawn made [by] times as large: one length of a plan is known, so all are. */
    fun scaled(by: Double): SketchDraft {
        fun s(p: SketchPoint) = p * by
        return copy(
            levels = levels.map { l -> l.copy(outline = l.outline.map(::s), walls = l.walls.map { SketchWall(s(it.a), s(it.b), it.thickness?.times(by)) }, openings = l.openings.map { it.copy(at = s(it.at), width = it.width * by) }, stair = l.stair?.let { it.copy(at = s(it.at)) }, picture = l.picture?.scaled(by)) },
            picture = picture?.scaled(by),
        )
    }

    private fun point(p: SketchPoint) = buildJsonObject { put("x", tidy(p.x)); put("z", tidy(p.z)) }

    private fun JsonObjectBuilder.put(key: String, element: JsonObject) { put(key, element as kotlinx.serialization.json.JsonElement) }

}

private fun tidy(v: Double) = round(v * 1000) / 1000

object SketchShapes {
    private fun of(vararg v: Double) = v.toList().chunked(2) { SketchPoint(it[0], it[1]) }
    val RECTANGLE = of(0.0, 0.0, 12.0, 0.0, 12.0, 9.0, 0.0, 9.0)
    val ANGLE = of(0.0, 0.0, 14.0, 0.0, 14.0, 8.0, 7.0, 8.0, 7.0, 13.0, 0.0, 13.0)
    val T = of(0.0, 5.0, 5.0, 5.0, 5.0, 0.0, 11.0, 0.0, 11.0, 5.0, 16.0, 5.0, 16.0, 13.0, 0.0, 13.0)
    val U = of(0.0, 0.0, 16.0, 0.0, 16.0, 12.0, 11.0, 12.0, 11.0, 7.0, 5.0, 7.0, 5.0, 12.0, 0.0, 12.0)
    val all = listOf(RECTANGLE, ANGLE, T, U)
}

/** Which part of a drawn storey the finger is on. */
sealed interface SketchPart {
    data class Corner(val i: Int) : SketchPart
    /** From corner [i] to the next one. */
    data class Side(val i: Int) : SketchPart
    data class Wall(val i: Int) : SketchPart
    data class WallEnd(val i: Int, val end: Boolean) : SketchPart
    data class Opening(val i: Int) : SketchPart
    data object Stair : SketchPart
}

/**
 * What a finger does to a drawn storey. Every function gives a storey back that can be a house, or the one it was given:
 * walls that ended on a side go with it, and what stands in a wall stays in it.
 */
object SketchHand {
    const val WALL_M = 0.42
    private const val INNER_M = 0.12
    /** What is this near a line is meant to be on it. */
    private const val NEAR_M = 0.35

    private class Host(val a: SketchPoint, val b: SketchPoint, val outside: Boolean) {
        val length = (b - a).length
        val u = if (length < 1e-9) SketchPoint(1.0, 0.0) else (b - a) * (1 / length)
        fun along(p: SketchPoint) = (p - a) dot u
        fun off(p: SketchPoint) = abs(u cross (p - a))
        fun distance(p: SketchPoint): Double = (p - (a + u * along(p).coerceIn(0.0, length))).length
    }

    /** The outside walls by their middle lines, then the ones inside. */
    private fun hosts(l: SketchLevel): List<Host> {
        val turn = if (area(l.outline) >= 0) 1.0 else -1.0
        return l.outline.indices.map { i ->
            val h = Host(l.outline[i], l.outline[(i + 1) % l.outline.size], true)
            val inward = SketchPoint(-h.u.z, h.u.x) * (turn * WALL_M / 2)
            Host(h.a + inward, h.b + inward, true)
        } + l.walls.map { Host(it.a, it.b, false) }
    }

    fun area(ring: List<SketchPoint>): Double = ring.indices.sumOf { ring[it] cross ring[(it + 1) % ring.size] } / 2

    /** The middle of an opening's wall there, and the wall's direction. */
    fun standing(l: SketchLevel, o: SketchOpening): Pair<SketchPoint, SketchPoint>? {
        val h = hosts(l).filter { if (it.outside) o.kind.outside else o.kind.within }.minByOrNull { it.distance(o.at) } ?: return null
        return (h.a + h.u * h.along(o.at)) to h.u
    }

    fun outward(l: SketchLevel, side: Int): SketchPoint {
        val a = l.outline[side]
        val d = l.outline[(side + 1) % l.outline.size] - a
        val k = (if (area(l.outline) >= 0) 1.0 else -1.0) / d.length.coerceAtLeast(1e-9)
        return SketchPoint(d.z * k, -d.x * k)
    }

    fun sideLength(l: SketchLevel, side: Int) = (l.outline[(side + 1) % l.outline.size] - l.outline[side]).length

    fun inside(ring: List<SketchPoint>, p: SketchPoint): Boolean {
        var hit = false
        for (i in ring.indices) {
            val a = ring[i]; val b = ring[(i + 1) % ring.size]
            if ((a.z > p.z) != (b.z > p.z) && p.x < (b.x - a.x) * (p.z - a.z) / (b.z - a.z) + a.x) hit = !hit
        }
        return hit
    }

    /** No side shorter than a wall's corner needs, none crossing or lying on another, and room for a room. */
    fun canStand(ring: List<SketchPoint>): Boolean {
        val n = ring.size
        if (n < 3 || abs(area(ring)) < 8 || ring.maxOf { it.x } - ring.minOf { it.x } > 60 || ring.maxOf { it.z } - ring.minOf { it.z } > 60) return false
        for (i in 0 until n) {
            val a = ring[i]; val b = ring[(i + 1) % n]
            if ((b - a).length < 0.5) return false
            for (j in i + 2 until n) {
                if (i == 0 && j == n - 1) continue
                val c = ring[j]; val d = ring[(j + 1) % n]
                if (apart(a, b, c, d) < 2 * WALL_M) return false
            }
        }
        return true
    }

    /** How far two lines are from one another; 0 where they cross. */
    private fun apart(a: SketchPoint, b: SketchPoint, c: SketchPoint, d: SketchPoint): Double {
        val u = b - a; val v = d - c
        val s1 = u cross (c - a); val s2 = u cross (d - a); val s3 = v cross (a - c); val s4 = v cross (b - c)
        if (s1 * s2 < 0 && s3 * s4 < 0) return 0.0
        val p = Host(a, b, false); val q = Host(c, d, false)
        return minOf(p.distance(c), p.distance(d), q.distance(a), q.distance(b))
    }

    fun snapped(v: Double, others: List<Double> = emptyList(), near: Double = 0.18): Double =
        others.minByOrNull { abs(it - v) }?.takeIf { abs(it - v) < near } ?: (round(v * 10) / 10)

    // --- moving -----------------------------------------------------------------------------------------------------

    /** The storey with its corners at [ring], one for one: the walls on a side go with it, what is in a wall stays in it. */
    private fun reshaped(l: SketchLevel, ring: List<SketchPoint>): SketchLevel {
        if (!canStand(ring)) return l
        val was = l.outline.indices.map { Host(l.outline[it], l.outline[(it + 1) % l.outline.size], true) }
        val now = ring.indices.map { Host(ring[it], ring[(it + 1) % ring.size], true) }
        val carried = { p: SketchPoint, along: SketchPoint ->
            // the side the end stood at, and where the wall's own way meets it now
            val i = was.indices.filter { was[it].distance(p) < WALL_M + NEAR_M && abs(was[it].u cross along) > 0.5 }.minByOrNull { was[it].distance(p) }
            if (i == null) p else {
                val off = was[i].u cross (p - was[i].a)
                val h = now[i]
                val d = h.u cross along
                if (abs(d) < 0.2) p else p + along * ((off - (h.u cross (p - h.a))) / d)
            }
        }
        val walls = l.walls.map { w ->
            val along = (w.b - w.a) * (1 / (w.b - w.a).length.coerceAtLeast(1e-9))
            w.copy(a = carried(w.a, along), b = carried(w.b, along))
        }
        return kept(l, l.copy(outline = ring, walls = walls))
    }

    /** Openings of [from] in the same walls of [to], as far along them. */
    private fun kept(from: SketchLevel, to: SketchLevel): SketchLevel {
        val was = hosts(from); val now = hosts(to)
        if (was.size != now.size) return to
        return to.copy(openings = from.openings.map { o ->
            val i = was.indices.filter { if (was[it].outside) o.kind.outside else o.kind.within }.minByOrNull { was[it].distance(o.at) } ?: return@map o
            // from the end that stayed
            val ended = (now[i].b - was[i].b).length < (now[i].a - was[i].a).length
            val along = if (ended) now[i].length - (was[i].length - was[i].along(o.at)) else was[i].along(o.at)
            o.copy(at = now[i].a + now[i].u * room(along, o.width, now[i]))
        })
    }

    private fun room(along: Double, width: Double, h: Host): Double {
        val edge = width / 2 + if (h.outside) 0.5 else 0.1
        return if (h.length < 2 * edge) h.length / 2 else along.coerceIn(edge, h.length - edge)
    }

    fun moveCorner(l: SketchLevel, i: Int, to: SketchPoint): SketchLevel {
        val others = l.outline.filterIndexed { j, _ -> j != i }
        val p = SketchPoint(snapped(to.x, others.map { it.x }), snapped(to.z, others.map { it.z }))
        return reshaped(l, l.outline.mapIndexed { j, q -> if (j == i) p else q })
    }

    /** Side [i] pushed so that it runs through [to]; its neighbours grow or shrink along their own ways. */
    fun moveSide(l: SketchLevel, i: Int, to: SketchPoint): SketchLevel {
        val n = l.outline.size
        val a = l.outline[i]; val b = l.outline[(i + 1) % n]
        val u = (b - a) * (1 / (b - a).length)
        val m = SketchPoint(-u.z, u.x)
        val raw = (to - a) dot m
        val lines = l.outline.filterIndexed { j, _ -> j != i && j != (i + 1) % n }.map { (it - a) dot m }.filter { abs(it) > 0.6 }
        val by = when {
            abs(u.x) < 1e-6 -> { val x = snapped(a.x + m.x * raw, lines.map { a.x + m.x * it }); (x - a.x) * m.x }
            abs(u.z) < 1e-6 -> { val z = snapped(a.z + m.z * raw, lines.map { a.z + m.z * it }); (z - a.z) * m.z }
            else -> snapped(raw, lines)
        }
        return pushed(l, i, by)
    }

    private fun pushed(l: SketchLevel, i: Int, by: Double): SketchLevel {
        val n = l.outline.size
        val a = l.outline[i]; val b = l.outline[(i + 1) % n]
        val u = (b - a) * (1 / (b - a).length)
        val m = SketchPoint(-u.z, u.x)
        fun slide(p: SketchPoint, next: SketchPoint): SketchPoint {
            val way = (p - next) * (1 / (p - next).length)
            val d = way dot m
            return if (abs(d) < 0.3) p + m * by else p + way * (by / d)
        }
        return reshaped(l, l.outline.mapIndexed { j, p -> when (j) { i -> slide(p, l.outline[(i - 1 + n) % n]); (i + 1) % n -> slide(p, l.outline[(i + 2) % n]); else -> p } })
    }

    /** Side [i] made [length] long: the side after it goes along. */
    fun setSide(l: SketchLevel, i: Int, length: Double): SketchLevel {
        val n = l.outline.size
        val a = l.outline[i]; val b = l.outline[(i + 1) % n]
        val u = (b - a) * (1 / (b - a).length)
        val by = length - (b - a).length
        val next = (i + 1) % n
        val c = l.outline[(next + 1) % n]
        val v = (c - b) * (1 / (c - b).length)
        val across = SketchPoint(-v.z, v.x) dot u
        return if (abs(across) < 0.5) reshaped(l, l.outline.mapIndexed { j, p -> if (j == next) b + u * by else p }) else pushed(l, next, by * across)
    }

    /** Side [i] in two, the second half standing out by [by]: a bay, or the start of a wing. */
    fun stepIn(l: SketchLevel, i: Int, by: Double = 1.5): SketchLevel {
        val n = l.outline.size
        val a = l.outline[i]; val b = l.outline[(i + 1) % n]
        val m = SketchPoint(snapped((a.x + b.x) / 2), snapped((a.z + b.z) / 2)).let { q -> val h = Host(a, b, true); a + h.u * h.along(q) }
        for (k in listOf(by, -by)) {
            val out = outward(l, i) * k
            val ring = l.outline.flatMapIndexed { j, p -> if (j == i) listOf(p, m, m + out) else if (j == (i + 1) % n) listOf(p + out) else listOf(p) }
            if (canStand(ring)) return replaced(l, ring)
        }
        return l
    }

    fun removeCorner(l: SketchLevel, i: Int): SketchLevel {
        val ring = l.outline.filterIndexed { j, _ -> j != i }
        return if (canStand(ring)) replaced(l, ring) else l
    }

    /** Another shape altogether: what no longer stands in it goes. */
    fun replaced(l: SketchLevel, ring: List<SketchPoint>): SketchLevel {
        val walls = l.walls.filter { inside(ring, (it.a + it.b) * 0.5) }
        val next = l.copy(outline = ring, walls = walls)
        val hosts = hosts(next)
        return next.copy(
            openings = l.openings.mapNotNull { o ->
                val h = hosts.filter { if (it.outside) o.kind.outside else o.kind.within }.minByOrNull { it.distance(o.at) }
                if (h == null || h.distance(o.at) > 1 || h.length < o.width + 0.4) null else o.copy(at = h.a + h.u * room(h.along(o.at), o.width, h))
            },
            stair = l.stair?.takeIf { inside(ring, it.at) },
        )
    }

    // --- walls ------------------------------------------------------------------------------------------------------

    /** A point as a wall's end: on the wall it is near, else on the raster. */
    private fun end(l: SketchLevel, p: SketchPoint, but: Int = -1): SketchPoint {
        val on = hosts(l).filterIndexed { i, _ -> i != but + l.outline.size || but < 0 }.filter { it.distance(p) < NEAR_M + if (it.outside) WALL_M / 2 else 0.0 }.minByOrNull { it.distance(p) }
        if (on == null) return SketchPoint(snapped(p.x), snapped(p.z))
        val q = on.a + on.u * on.along(p).coerceIn(0.0, on.length)
        return SketchPoint(if (abs(on.u.z) < 1e-6) snapped(q.x) else q.x, if (abs(on.u.x) < 1e-6) snapped(q.z) else q.z)
    }

    /** The wall a finger drew from [from] to [to]: straight where it is nearly so, up to the walls it nearly reaches. Null: too short, or out of the house. */
    fun drawnWall(l: SketchLevel, from: SketchPoint, to: SketchPoint, but: Int = -1): SketchWall? {
        val a = end(l, from, but)
        val d = to - a
        if (d.length < 0.4) return null
        val straight = when {
            abs(d.z) < abs(d.x) * 0.18 -> SketchPoint(to.x, a.z)
            abs(d.x) < abs(d.z) * 0.18 -> SketchPoint(a.x, to.z)
            else -> to
        }
        var b = end(l, straight, but)
        // the end's own snapping must not bend a straight wall
        if (straight.z == a.z) b = SketchPoint(b.x, a.z) else if (straight.x == a.x) b = SketchPoint(a.x, b.z)
        if ((b - a).length < 0.6 || !inside(l.outline, (a + b) * 0.5)) return null
        return SketchWall(a, b)
    }

    fun addWall(l: SketchLevel, w: SketchWall) = l.copy(walls = l.walls + w)

    /** Without wall [i], and without what stood in it. */
    fun removeWall(l: SketchLevel, i: Int): SketchLevel {
        val all = hosts(l)
        val gone = all[l.outline.size + i]
        return l.copy(walls = l.walls.filterIndexed { j, _ -> j != i }, openings = l.openings.filterNot { o -> o.kind.within && all.filter { if (it.outside) o.kind.outside else true }.minByOrNull { it.distance(o.at) } === gone })
    }

    /** Wall [i] across itself to [to]; the walls that ended on it follow. */
    fun moveWall(l: SketchLevel, i: Int, to: SketchPoint): SketchLevel {
        val w = l.walls[i]
        val h = Host(w.a, w.b, false)
        val m = SketchPoint(-h.u.z, h.u.x)
        val at = when {
            abs(h.u.x) < 1e-6 -> SketchPoint(snapped(to.x, l.walls.filterIndexed { j, _ -> j != i }.map { it.a.x }), w.a.z)
            abs(h.u.z) < 1e-6 -> SketchPoint(w.a.x, snapped(to.z, l.walls.filterIndexed { j, _ -> j != i }.map { it.a.z }))
            else -> to
        }
        val by = m * ((at - w.a) dot m)
        val moved = SketchWall(w.a + by, w.b + by, w.thickness)
        if (!inside(l.outline, (moved.a + moved.b) * 0.5)) return l
        val walls = l.walls.mapIndexed { j, x ->
            if (j == i) return@mapIndexed moved
            fun follow(p: SketchPoint, other: SketchPoint): SketchPoint = if (h.distance(p) < 0.12 && abs(((other - p) * (1 / (other - p).length.coerceAtLeast(1e-9))) cross h.u) > 0.5) p + by else p
            val next = x.copy(a = follow(x.a, x.b), b = follow(x.b, x.a))
            if ((next.b - next.a).length < 0.4) x else next
        }
        return kept(l, l.copy(walls = walls))
    }

    fun moveWallEnd(l: SketchLevel, i: Int, second: Boolean, to: SketchPoint): SketchLevel {
        val w = l.walls[i]
        val next = (if (second) drawnWall(l, w.a, to, i) else drawnWall(l, w.b, to, i)?.let { SketchWall(it.b, it.a) }) ?: return l
        // the end that was not touched stays where it is
        return kept(l, l.copy(walls = l.walls.mapIndexed { j, x -> if (j == i) next.copy(thickness = w.thickness).let { if (second) it.copy(a = w.a) else it.copy(b = w.b) } else x }))
    }

    // --- openings ---------------------------------------------------------------------------------------------------

    /** An opening where the finger is: in the nearest wall that takes one of its kind. Null: none is near. */
    fun opening(l: SketchLevel, kind: SketchHole, at: SketchPoint, width: Double = kind.width, reach: Double = 1.0): SketchOpening? {
        val h = hosts(l).filter { (if (it.outside) kind.outside else kind.within) && it.length > 0.9 }.minByOrNull { it.distance(at) }?.takeIf { it.distance(at) <= reach } ?: return null
        val w = minOf(width, h.length - if (h.outside) 1.0 else 0.2)
        // in the middle of the wall when nearly there, else on the raster along it
        val along = h.along(at).let { if (abs(it - h.length / 2) < 0.2) h.length / 2 else snapped(it) }
        return SketchOpening(kind, h.a + h.u * room(along, w, h), w)
    }

    fun moveOpening(l: SketchLevel, i: Int, to: SketchPoint): SketchLevel {
        val o = l.openings[i]
        val next = opening(l, o.kind, to, o.width, reach = 1.5) ?: return l
        return l.copy(openings = l.openings.mapIndexed { j, x -> if (j == i) next else x })
    }

    fun setWidth(l: SketchLevel, i: Int, width: Double): SketchLevel {
        val o = l.openings[i]
        val next = opening(l, o.kind, o.at, width, reach = 1.0) ?: return l
        return l.copy(openings = l.openings.mapIndexed { j, x -> if (j == i) next else x })
    }

    // --- the finger -------------------------------------------------------------------------------------------------

    /** What of [l] is within [reach] of [p]: a small thing before the wall it is in. */
    fun partAt(l: SketchLevel, p: SketchPoint, reach: Double, stairs: Boolean): SketchPart? {
        l.openings.indices.map { i -> i to ((standing(l, l.openings[i])?.first ?: l.openings[i].at) - p).length - l.openings[i].width / 3 }.minByOrNull { it.second }?.takeIf { it.second < reach }?.let { return SketchPart.Opening(it.first) }
        l.outline.indices.minByOrNull { (l.outline[it] - p).length }?.takeIf { (l.outline[it] - p).length < reach }?.let { return SketchPart.Corner(it) }
        for ((i, w) in l.walls.withIndex()) for (e in listOf(false, true)) if (((if (e) w.b else w.a) - p).length < reach * 0.7) return SketchPart.WallEnd(i, e)
        if (stairs) l.stair?.let { s -> if (stairBox(s).let { (a, b) -> p.x in a.x - reach / 3..b.x + reach / 3 && p.z in a.z - reach / 3..b.z + reach / 3 }) return SketchPart.Stair }
        val h = hosts(l)
        return h.indices.minByOrNull { h[it].distance(p) }?.takeIf { h[it].distance(p) < reach * 0.8 + if (h[it].outside) WALL_M / 2 else INNER_M / 2 }
            ?.let { if (it < l.outline.size) SketchPart.Side(it) else SketchPart.Wall(it - l.outline.size) }
    }

    fun stairMiddle(s: SketchStair): SketchPoint = stairBox(s).let { (a, b) -> (a + b) * 0.5 }

    /** Stairs with their middle at [middle], as near as the outside walls let them. */
    fun stairAt(l: SketchLevel, middle: SketchPoint, direction: String): SketchStair {
        val zero = SketchStair(SketchPoint(0.0, 0.0), direction)
        val raw = middle - stairMiddle(zero)
        val (a, b) = stairBox(zero)
        val edge = WALL_M + 0.03
        fun held(v: Double, low: Double, high: Double): Double = if (low > high) (low + high) / 2 else snapped(v).coerceIn(low, high)
        val x = held(raw.x, l.outline.minOf { it.x } + edge - a.x, l.outline.maxOf { it.x } - edge - b.x)
        val z = held(raw.z, l.outline.minOf { it.z } + edge - a.z, l.outline.maxOf { it.z } - edge - b.z)
        return SketchStair(SketchPoint(x, z), direction)
    }

    /** A quarter turn about their own middle. */
    fun stairTurned(l: SketchLevel, s: SketchStair): SketchStair =
        stairAt(l, stairMiddle(s), when (s.direction) { "PLUS_Z" -> "PLUS_X"; "PLUS_X" -> "MINUS_Z"; "MINUS_Z" -> "MINUS_X"; else -> "PLUS_Z" })

    /** The ground the stairs take, roughly as the engine lays them: two flights side by side with a turn. */
    fun stairBox(s: SketchStair): Pair<SketchPoint, SketchPoint> {
        val (w, d) = 1.9 to 2.57
        return when (s.direction) {
            "PLUS_X" -> s.at + SketchPoint(0.0, -w) to s.at + SketchPoint(d, 0.0)
            "MINUS_X" -> s.at + SketchPoint(-d, 0.0) to s.at + SketchPoint(0.0, w)
            "MINUS_Z" -> s.at + SketchPoint(-w, -d) to s.at
            else -> s.at to s.at + SketchPoint(w, d)
        }
    }
}
