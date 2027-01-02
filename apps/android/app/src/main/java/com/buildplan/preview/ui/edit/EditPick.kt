package com.buildplan.preview.ui.edit

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.buildplan.preview.camera.TapRay
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import kotlin.math.max

/** What one touch on the house may mean, nearest first; the same spot touched again goes on to the next. */
internal object EditPick {
    /** Before a side of the whole house, by the way it looks: its front and the roof over it in one sheet. */
    const val FRONT = "front:"
    const val FRONT_SIDE = "minZ"
    /** The sides, and where the camera stands for each: a little aside, so what stands out of it is seen to. */
    private val YAWS = linkedMapOf(FRONT_SIDE to 25.0, "maxX" to 115.0, "maxZ" to 205.0, "minX" to 295.0)
    val SIDES: Collection<String> get() = YAWS.keys
    fun yawOf(side: String): Double? = YAWS[side]
    fun sideOf(id: String?): String? = id?.takeIf { it.startsWith(FRONT) }?.removePrefix(FRONT)

    /**
     * @param picked what the renderer found under the finger
     * @param shown the elements in the picture
     * @param boxOf an element's box on the screen
     * @param reach how near a small thing a finger may land and still mean it, px
     * @param seen whether a small thing beside the finger is in sight there: a chimney's box goes on under the tiles
     */
    fun candidates(
        at: Offset, picked: String?, scene: ModelScene, shown: Collection<SceneObject>, ray: TapRay.Ray, boxOf: (SceneObject) -> Rect?, reach: Float,
        seen: (SceneObject) -> Boolean = { true },
    ): List<String> {
        val hits = shown.filter { it.hasGeometry && HandleSight.meets(it.bounds, ray.origin, ray.direction * FAR) }
            .mapNotNull { o -> TapRay.hit(o, ray)?.let { o to it } }.sortedBy { it.second }
        val front = picked?.let { scene.objectById(it) } ?: hits.firstOrNull()?.first
        val face = front?.let { f -> hits.firstOrNull { it.first === f }?.second }
        val out = LinkedHashSet<String>()
        // A wall is first of all the whole side of the house it is in, then itself.
        fun add(o: SceneObject?) { if (o != null) meant(o, scene).let { m -> if (isOutside(m)) out += FACE + m.id; out += m.id } }

        // A window's glass and whatever else the ray meets before the wall the renderer saw.
        // Under a roof's tiles or a floor there is nothing to be meant: only into a wall one looks a hand deep.
        val deep = if (front?.kind == WALL || front?.kind == COAT) REVEAL else 0.0
        if (face != null) hits.filter { it.second <= face + deep && it.first !== front && small(it.first) }.forEach { add(it.first) }
        // A small thing beside the finger, on the face the finger touched or before it. One that is easily hit is meant only when it is hit.
        shown.asSequence().filter { it.hasGeometry && small(it) && it.id !in out }.mapNotNull { o ->
            val b = boxOf(o)?.takeIf { max(it.width, it.height) > 0f } ?: return@mapNotNull null
            if (minOf(b.width, b.height) > 2 * reach || max(b.width, b.height) > 4 * reach) return@mapNotNull null
            val near = distance(at, b, reach) ?: return@mapNotNull null
            if (face != null && (o.bounds.center - ray.origin).length > face + o.bounds.radius + BESIDE) null else o to near
        }.sortedBy { it.second }.filter { seen(it.first) }.take(2).forEach { add(it.first) }
        // A coat over most of a wall is the wall to whoever touches it; a patch on it is the patch.
        if (front != null && front.kind == COAT) hosts(front.id, scene).firstOrNull()?.let(scene::objectById)?.takeIf { face(front) >= face(it) * 0.5 }?.let(::add)
        add(front)
        // What holds the first of them, step by step: the window's wall, the wall's storey.
        out.firstOrNull { !it.startsWith(FACE) }?.let { first -> hosts(first, scene).forEach { id -> scene.objectById(id)?.let(::add) ?: out.add(id) } }
        // And what stands behind.
        for ((o, _) in hits) if (o !== front) add(o)
        return out.toList()
    }

    /** Whether [o] is what the eye meets at one of the points about the finger, [reach] pixels round it. */
    fun beside(o: SceneObject, at: Offset, reach: Float, shown: Collection<SceneObject>, rayAt: (Offset) -> TapRay.Ray): Boolean {
        for (share in floatArrayOf(0.35f, 0.7f, 1f)) for (k in 0 until 8) {
            val a = Math.PI * (k + if (share == 0.7f) 0.5 else 0.0) / 4
            val ray = rayAt(at + Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat()) * (reach * share))
            if (!HandleSight.meets(o.bounds, ray.origin, ray.direction * FAR)) continue
            val own = TapRay.hit(o, ray) ?: continue
            if (shown.none { it !== o && it.hasGeometry && it.kind !in HOLLOW && HandleSight.meets(it.bounds, ray.origin, ray.direction * own) && TapRay.hit(it, ray)?.let { t -> t < own - REVEAL } == true }) return true
        }
        return false
    }

    /** What holds [id], the nearest first; the storey last. */
    fun hosts(id: String, scene: ModelScene): List<String> {
        val out = LinkedHashSet<String>()
        // A whole side stands in no storey.
        if (id.startsWith(FACE)) return emptyList()
        // A part stands in its whole.
        if (isPart(id)) return objectOf(id).let { listOf(it) + hosts(it, scene) }
        var at = scene.objectById(id)
        while (at != null) {
            val o = at
            val next = o.metadata?.relations.orEmpty().firstOrNull { r -> HOLDS.any { r.role == it } && r.targetId != o.id }?.targetId
            if (next == null || next in out || next == id) break
            out += next
            at = scene.objectById(next)
        }
        val level = scene.objectById(id)?.levelId ?: out.firstNotNullOfOrNull { scene.objectById(it)?.levelId }
        if (level != null && scene.levels.any { it.id == level }) out += level
        return out.toList()
    }

    /** An opening is only the hole: the owner means what stands in it, where something does. */
    fun meant(o: SceneObject, scene: ModelScene): SceneObject = com.buildplan.preview.ui.ElementMeasures.subject(o, scene)

    /** What one stands on and draws a wall across. */
    fun isFloor(o: SceneObject): Boolean = o.kind in FLOORS

    fun isOutside(o: SceneObject): Boolean = o.kind == WALL && o.metadata?.facts.orEmpty().any { it.label == "Type" && it.value == "Exterior" }

    /** The object of the scene [id] speaks of: a side of the house by any of its walls, a part of a frame by the frame. */
    fun objectOf(id: String): String = id.removePrefix(FACE).replace(PART, "")

    /** One of the things a larger one is made of (`leg:` of the engine's protocol), which the scene draws in one. */
    fun isPart(id: String): Boolean = PART.containsMatchIn(id)

    private val PART = Regex("^leg:(start|end):")

    /**
     * Where a wall drawn across the floors begins or ends. The finger is on what the eye sees: on a wall it is that wall,
     * inside it and on its own storey's floor; roofs and whatever stands about are looked through.
     */
    fun footing(ray: TapRay.Ray, scene: ModelScene, shown: Collection<SceneObject>): EditSpot? {
        val (o, t) = shown.filter { it.hasGeometry && (it.kind == WALL || isFloor(it)) && HandleSight.meets(it.bounds, ray.origin, ray.direction * FAR) }
            .mapNotNull { o -> TapRay.hit(o, ray)?.let { o to it } }.minByOrNull { it.second } ?: return null
        val at = ray.origin + ray.direction * t
        if (o.kind != WALL) return EditSpot(o.id, at)
        val level = Vec3(ray.direction.x, 0.0, ray.direction.z)
        val into = if (level.length < 1e-3) at else at + level.normalized() * INTO
        return EditSpot(o.id, Vec3(into.x.coerceIn(o.bounds.min.x, o.bounds.max.x), scene.levels.firstOrNull { it.id == o.levelId }?.elevation ?: o.bounds.min.y, into.z.coerceIn(o.bounds.min.z, o.bounds.max.z)))
    }

    /** The point of [o] under the ray; null when the ray misses it. */
    fun point(o: SceneObject, ray: TapRay.Ray): Vec3? = TapRay.hit(o, ray)?.let { ray.origin + ray.direction * it }

    /** The area of its largest side. */
    private fun face(o: SceneObject): Double = o.bounds.size.let { s -> maxOf(s.x * s.y, s.y * s.z, s.x * s.z) }

    /** Before a wall's id: the whole side of the house it is in (`face:` of the engine's protocol). */
    const val FACE = "face:"
    private const val WALL = "wall"
    private const val INTO = 0.03
    private const val COAT = "surfaceRegion"
    private fun small(o: SceneObject) = o.kind !in LARGE

    /**
     * How far a finger at [p] is from [b]; null when it is not meant. A box lends itself only as much around as it lacks to be a
     * finger wide, 2 × [reach]: a window that is wide enough takes nothing from its wall.
     */
    private fun distance(p: Offset, b: Rect, reach: Float): Float? {
        val dx = max(0f, max(b.left - p.x, p.x - b.right))
        val dy = max(0f, max(b.top - p.y, p.y - b.bottom))
        return if (dx > max(0f, reach - b.width / 2) || dy > max(0f, reach - b.height / 2)) null else kotlin.math.hypot(dx, dy)
    }

    // The flashing along a roof's edge is the roof, however thin it is drawn.
    private val LARGE = setOf("linearSolid", "wall", COAT, "roof", "roofPlane", "slab", "room", "terrace", "stair")
    /** Only holes: nothing of them stands before anything. */
    private val HOLLOW = setOf("opening", "roofOpening", "room")
    private val FLOORS = setOf("room", "slab", "terrace", "platform", "balcony")
    private val HOLDS = listOf("hosting wall", "hosting roof", "on wall", "guards")
    private const val FAR = 1000.0
    private const val REVEAL = 0.06
    private const val BESIDE = 0.8
}
