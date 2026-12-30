package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SemanticGroup
import kotlin.math.*

/** Geometry stays batched by finish throughout construction, including the lights. */
internal class Garden private constructor(val spec: Plot, val scenery: Scenery, exterior: ExteriorLighting) {
    /** The lights. Those under the trees go with the trees, so an edited garden brings its own. */
    @Volatile var exterior = exterior
        private set
    /** Where something can stand on this plot. */
    lateinit var ground: PlantGround
        private set
    /** What grows here: the owner's garden, fitted to this plot, or the automatic planting. */
    @Volatile var plants = scenery.planting
        private set

    val panels = ArrayList<Vec3>()
    val caps = ArrayList<Vec3>()
    val paving = ArrayList<Vec3>()
    val inlays = ArrayList<Vec3>()
    val gate = ArrayList<Vec3>()
    /** The leaf in the opening of the footpath, closed. */
    val wicket = ArrayList<Vec3>()
    val posts = ArrayList<Vec3>()
    val panelSteps = ArrayList<FenceBuild.Section>()
    val capSteps = ArrayList<FenceBuild.Section>()
    val driveSteps = ArrayList<FenceBuild.Section>()
    val inlaySteps = ArrayList<FenceBuild.Section>()
    val gateSteps = ArrayList<FenceBuild.Section>()
    val wicketSteps = ArrayList<FenceBuild.Section>()
    private var hinge = Vec3.ZERO
    private var turn = 0.0
    /** The post the wicket hangs on, with the length of the leaf for a height: what it may sweep. */
    var swing: Vec3? = null
        private set
    lateinit var postField: PostField
        private set
    var slide = Vec3(0.0, 0.0, 0.0)
        private set

    /** Between two cuts there may be no run to slide along: the slats fold down to the threshold instead. */
    var folds = false
        private set

    /** Every batch ready for upload, assembly times included: nothing is left to work out on the main thread. */
    class Packed(lot: Garden) {
        private val run = FenceBuild(lot.posts.size, lot.gate.isNotEmpty() || lot.wicket.isNotEmpty())
        private fun mesh(points: List<Vec3>, steps: List<FenceBuild.Section>) =
            if (points.isEmpty()) null else PackedTriangles(points, run.attributes(points, steps))
        val panels = mesh(lot.panels, lot.panelSteps)
        val caps = mesh(lot.caps, lot.capSteps)
        val paving = mesh(lot.paving, lot.driveSteps)
        val inlays = mesh(lot.inlays, lot.inlaySteps)
        val gate = mesh(lot.gate, lot.gateSteps)
        val wicket = mesh(lot.wicket, lot.wicketSteps)
    }
    lateinit var packed: Packed
        private set
    /** The plot before the garden: bare earth, the pit and the foundations. Made beside the house; whoever asks before it is done waits for the rest of it. */
    val site: BuildSite get() = siteMade.result()
    val siteReady: Boolean get() = siteMade.isDone
    private lateinit var siteMade: java.util.concurrent.ForkJoinTask<BuildSite>

    /** What happened to this ground, and the grass no mower reaches: null for a garden put together by hand. */
    var land: GroundMap? = null
        private set
    var fringe: Turf.Blades? = null
        private set

    /** The fence has risen once. Going back to this plot shows it standing, without the assembly wave. */
    var built = false

    /** A circular fence has a concentric track. A single straight translation
     * would push the open gate through the boundary, off the edge of the lawn. */
    fun placeGate(u: Float, out: FloatArray) {
        if (folds) {
            out[5] = 1f - FOLD * u
            out[13] = ((scenery.groundY + gateLift) * FOLD * u).toFloat()
            return
        }
        if (!spec.round) {
            out[12] = slide.x.toFloat() * u
            out[14] = slide.z.toFloat() * u
            return
        }
        val theta = slideAngle * u
        val cs = cos(theta)
        val sn = sin(theta)
        val ratio = (spec.width/2-FenceLine.RIM)/(spec.depth/2-FenceLine.RIM)
        val x = scenery.centreX + spec.offsetX
        val z = scenery.centreZ + spec.offsetZ
        out[0] = cs.toFloat()
        out[2] = (sn/ratio).toFloat()
        out[8] = (-sn*ratio).toFloat()
        out[10] = cs.toFloat()
        out[12] = (x*(1-cs) + z*sn*ratio).toFloat()
        out[14] = (z*(1-cs) - x*sn/ratio).toFloat()
    }
    private var slideAngle = 0.0

    /** How much higher or lower the gate's leaf and the wicket's stand than on level ground. */
    private var gateLift = 0.0

    /**
     * The fence and the paving were laid out on the level: here they are carried to the ground as it lies (1423). A post
     * goes up and down whole and stays upright, a bay runs straight from post to post, paving bends with the ground, and a
     * leaf stands level at the height of its opening.
     */
    private fun bend(terrain: Terrain) {
        fun high(p: Vec3) = terrain.at(p.x, p.z)
        fun carry(points: ArrayList<Vec3>, steps: ArrayList<FenceBuild.Section>, by: (FenceBuild.Section) -> (Vec3) -> Double) {
            var at = 0
            for ((n, s) in steps.withIndex()) {
                val lift = by(s)
                while (at < s.end) { points[at] = points[at].let { it + up * lift(it) }; at++ }
                steps[n] = FenceBuild.Section(s.end, s.foot + up * lift(s.foot), s.kind, s.index)
            }
        }
        val heights = posts.map(::high)
        fun bay(s: FenceBuild.Section): (Vec3) -> Double {
            if (s.kind == FenceBuild.Kind.POST) { val h = high(s.foot); return { h } }
            val a = posts[s.index]; val b = posts[(s.index + 1) % posts.size]
            val run = Vec3(b.x - a.x, 0.0, b.z - a.z)
            if (run.length > 3.2) return ::high
            val from = heights[s.index]; val to = heights[(s.index + 1) % posts.size]
            return { p -> from + (to - from) * (((p.x - a.x) * run.x + (p.z - a.z) * run.z) / (run dot run)).coerceIn(-0.05, 1.05) }
        }
        carry(panels, panelSteps, ::bay)
        carry(caps, capSteps, ::bay)
        carry(paving, driveSteps) { ::high }
        carry(inlays, inlaySteps) { ::high }
        fun whole(leaf: List<Vec3>) = if (leaf.isEmpty()) 0.0 else high(Vec3((leaf.minOf { it.x } + leaf.maxOf { it.x }) / 2, 0.0, (leaf.minOf { it.z } + leaf.maxOf { it.z }) / 2))
        gateLift = whole(gate)
        val wicketLift = whole(wicket)
        carry(gate, gateSteps) { { gateLift } }
        carry(wicket, wicketSteps) { { wicketLift } }
        for (i in posts.indices) posts[i] = posts[i] + up * heights[i]
    }

    /** The wicket turns on its post, always into the plot: over the lawn, never over the rim of the island. */
    fun placeWicket(u: Float, out: FloatArray) {
        val cs = cos(turn * u)
        val sn = sin(turn * u)
        out[0] = cs.toFloat()
        out[2] = (-sn).toFloat()
        out[8] = sn.toFloat()
        out[10] = cs.toFloat()
        out[12] = (hinge.x - cs * hinge.x - sn * hinge.z).toFloat()
        out[14] = (hinge.z + sn * hinge.x - cs * hinge.z).toFloat()
    }

    /** Slats as on the car gate, between two stiles, with a lever on both faces. */
    private fun hang(first: Vec3, last: Vec3, along: Vec3) {
        // On the post from which it swings clear of the fence, near a corner the farther one.
        val c = Vec3(scenery.centreX, 0.0, scenery.centreZ)
        fun free(p: Vec3, q: Vec3): Boolean {
            val v = (q - p) * 0.92
            val s = if (v.z * -along.x - v.x * -along.z > 0) 1.0 else -1.0
            return (2..7).all { k -> (WICKET_TURN * k / 7 * s).let { t -> p + Vec3(v.x * cos(t) - v.z * sin(t), 0.0, v.x * sin(t) + v.z * cos(t)) - c }.let { spec.inside(it.x, it.z, FenceLine.RIM + 0.05) } }
        }
        val turned = !free(first, last) && free(last, first)
        val a = if (turned) last else first
        val b = if (turned) first else last
        val v = (b - a).normalized()
        val left = a + v * 0.085
        val right = b - v * 0.085
        if ((right - left).length < 0.35) return
        for (end in listOf(left, right)) beam(wicket, end + up * 0.70 - v * 0.022, end + up * 0.70 + v * 0.022, 0.05, 1.20)
        for (i in 0..8) beam(wicket, left + v * 0.022 + up * (0.17 + i * 0.133), right - v * 0.022 + up * (0.17 + i * 0.133), 0.034, 0.112)
        val lever = right + up * 0.98
        for (side in listOf(-1.0, 1.0)) {
            val out = along * (side * 0.055)
            beam(wicket, lever, lever + out, 0.022, 0.022)
            beam(wicket, lever + out + v * 0.011, lever + out - v * 0.13, 0.020, 0.024)
        }
        hinge = left
        swing = Vec3(left.x, (right - left).length, left.z)
        // The free end moves along (dz, -dx) as the leaf begins to turn.
        turn = if (v.z * -along.x - v.x * -along.z > 0) WICKET_TURN else -WICKET_TURN
        wicketSteps += FenceBuild.Section(wicket.size, left, FenceBuild.Kind.GATE, 0)
    }

    /** Another planting on the same lot: no lawn, fence or rock is touched. */
    fun plant(bed: PlantBed) { plants = bed }

    /** The mower's round over the lawn as it is planted now. */
    fun mow(scene: ModelScene) {
        val map = land ?: return
        val drive = Plot.driveway(scene, spec); val path = scenery.path
        val b = scene.bounds
        val half = Plot.drivewayHalf(scene)
        // Over the drive and the path, but not through the gate, nor up to the doors they lead to.
        fun crossed(x: Double, z: Double): Boolean {
            if (!spec.inside(x - scenery.centreX, z - scenery.centreZ, 0.6)) return false
            fun on(way: PathAxis?, wide: Double) = way != null && way.distanceTo(x, z) < wide && way.locate(x, z) { along, _ -> along > 0.7 }
            return on(drive, half + 0.3) || on(path, 0.9)
        }
        scenery.mower?.route = MowerRoute.of(map, scenery, plants, posts, (b.min.x + b.max.x) / 2, (b.min.z + b.max.z) / 2,
            { x, z -> min((drive?.distanceTo(x, z) ?: 99.0) - half, path?.distanceTo(x, z) ?: 99.0) }, ::crossed)
    }

    /** The lights under the trees as they stand now. */
    fun relight(scene: ModelScene) { exterior = ExteriorLighting.of(scene, scenery, plants) }

    private class Gap(val a: Vec3, val b: Vec3)

    companion object {
        private val up = Vec3.UP
        private const val FOLD = 0.94f
        /** The pavers are laid from the house to the gate in this time, milliseconds. */
        private const val LAY_MS = 540
        private const val WICKET_TURN = 96.0 * PI / 180
        fun build(scene: ModelScene, spec: Plot, base: Scenery? = Scenery.of(scene, spec), saved: PlantBed? = null, kept: KeptHouse.Parts? = null): Garden? {
            val result = Garden(spec, base ?: return null, ExteriorLighting.of(scene, base))
            // What a building site makes of the plot asks for nothing of the garden but the way it lies.
            result.siteMade = aside { kept?.site ?: BuildSite.of(scene, spec, base) }
            result.layout(scene)
            result.bend(base.terrain)
            // It reads only what stands by now: done beside the rest.
            val land = aside { GroundMap(scene, spec, base, result.posts, result.swing, kept?.land).let { it to (kept?.fringe ?: Turf.fringe(it, base.groundY, base.terrain)) } }
            result.ground = PlantGround(scene, result)
            // What the owner planted, and what the automatic planting has left under a house that has grown, finds its place.
            (saved ?: base.planting.takeIf { scene.site != scene.bounds })?.let { result.plant(result.ground.settle(it)); result.relight(scene) }
            val shapes = aside { PlantShapes.warm(result.plants.plants) }
            result.packed = Packed(result)
            result.scenery.items.forEach { item -> item.meshes.forEach { it.tangents } }
            result.postField = PostField(spec, result.scenery.centreX, result.scenery.centreZ, result.posts)
            land.result().let { (map, blades) -> result.land = map; result.fringe = blades }
            result.mow(scene)
            shapes.result()
            return result
        }

        /** Horizontal beam, centred vertically on its end points. [cutA], [cutB]: how much longer than its middle line it is on its left at either end, for a mitre. */
        fun beam(out: MutableList<Vec3>, a: Vec3, b: Vec3, width: Double, height: Double, cutA: Double = 0.0, cutB: Double = 0.0) {
            if ((b - a).length < 0.001) return
            val d = (b - a).normalized()
            val v = ((b - a) cross up).normalized() * (width * 0.5)
            val h = up * (height * 0.5)
            fun face(p: Vec3, q: Vec3, r: Vec3, s: Vec3) {
                out.add(p); out.add(q); out.add(r); out.add(p); out.add(r); out.add(s)
            }
            // The side of -v is the left one, seen along the beam.
            val sa = v + d * cutA; val sb = v - d * cutB
            val a0 = a - h - sa
            val a1 = a - h + sa
            val b0 = b - h - sb
            val b1 = b - h + sb
            val a2 = a + h - sa
            val a3 = a + h + sa
            val b2 = b + h - sb
            val b3 = b + h + sb
            face(a0,b0,b1,a1)
            face(a2,a3,b3,b2)
            face(a0,a2,b2,b0)
            face(a1,b1,b3,a3)
            face(a0,a1,a3,a2)
            face(b0,b2,b3,b1)
        }

        /** A flat block over four corners in plan, taken round. */
        fun block(out: MutableList<Vec3>, a: Vec3, b: Vec3, c: Vec3, d: Vec3, low: Double, high: Double) {
            val o = if (((b - a) cross (c - a)).y > 0) listOf(a, b, c, d) else listOf(d, c, b, a)
            fun face(p: Vec3, q: Vec3, r: Vec3, s: Vec3) { out.add(p); out.add(q); out.add(r); out.add(p); out.add(r); out.add(s) }
            val t = o.map { it + up * high }; val u = o.map { it + up * low }
            face(t[0], t[1], t[2], t[3])
            face(u[3], u[2], u[1], u[0])
            for (i in 0..3) { val j = (i + 1) % 4; face(u[i], u[j], t[j], t[i]) }
        }

        fun post(out: MutableList<Vec3>, foot: Vec3, width: Double, height: Double, way: Vec3 = Vec3(1.0, 0.0, 0.0)) {
            val axis = way * (width * 0.5)
            val middle = foot + up * (height * 0.5)
            beam(out, middle - axis, middle + axis, width, height)
        }
    }

    private fun layout(scene: ModelScene) {
        val c = Vec3(scenery.centreX, scenery.groundY, scenery.centreZ)
        val inset = FenceLine.RIM
        val rx = spec.width/2 - inset
        val rz = spec.depth/2 - inset
        fun angle(p: Vec3) = atan2((p.z-c.z-spec.offsetZ)/rz, (p.x-c.x-spec.offsetX)/rx)
        val gaps = mutableListOf<Gap>()
        val ways = FenceWays.of(scene, spec)
        val anchors = ways.anchors.map { (a, b) -> c + a to c + b }
        // The post axes of a straight sided plot, corner by corner. The oval is followed by its angle instead.
        val ring = spec.corners.map { c + it }
        fun openCar(way: FenceWays.Way) {
            val a = c + way.a
            val b = c + way.b
            val half = (b - a).length / 2
            gaps += Gap(a, b)
            val dir = (b - a).normalized()
            val centre = (a + b) * 0.5
            val travel = (b-a).length + 0.17
            val drive = ways.drive
            val footpath = scenery.path?.let { p -> drive?.let { Vec3(p.startX - it.startX, 0.0, p.startZ - it.startZ) } }
            val prefer = if (((footpath ?: (centre - c)) dot dir) > 0) -1.0 else 1.0
            // Metres of straight fence on the side the leaf would slide to; a sharp corner takes some of them.
            fun room(sign: Double): Double {
                if (spec.round) return Double.POSITIVE_INFINITY
                val towardsB = sign > 0
                val free = if (towardsB) way.before else way.after
                val corner = spec.angle(if (towardsB) way.side else way.side + 1)
                return free - if (corner < 88) 0.20 / tan(Math.toRadians(corner)) else 0.0
            }
            val preferred = room(prefer)
            val opposite = room(-prefer)
            val reverse = preferred < travel + half + 0.06 && opposite > preferred
            val direction = if (reverse) -prefer else prefer
            val rail = if (reverse) opposite else preferred
            val allowed = if (spec.round) travel else min(travel, max(0.0,rail-(b-a).length*0.5-0.06))
            folds = spec.irregular && allowed < travel * 0.8
            slide = if (folds) Vec3.ZERO else dir * (direction * allowed)
            if (spec.round) {
                val arc = angle(b) - angle(a)
                slideAngle = direction * atan2(sin(arc), cos(arc)) * (1.0 + 0.18/(b-a).length)
            }
            val track = ((a - b) cross up).normalized() * 0.14
            for (i in 0..8) {
                val lift = up * (0.17 + i * 0.133) + track
                beam(gate, a + lift, b + lift, 0.075, 0.112)
            }
            gateSteps += FenceBuild.Section(gate.size, a + track, FenceBuild.Kind.GATE, 0)
            if (drive != null) pave(scene, drive, way, if (way.straight) half * (dir dot Vec3(drive.acrossX, 0.0, drive.acrossZ)).absoluteValue else Plot.drivewayHalf(scene))
        }
        ways.gate?.let(::openCar)
        ways.wicket?.let { gaps += Gap(c + it.a, c + it.b); hang(c + it.a, c + it.b, it.out) }
        for ((a,b) in anchors) gaps += Gap(a,b)
        // Every post is a place along the edge: an angle on the oval, metres from the first corner otherwise. An
        // irregular plot turns back on itself, so its posts cannot be put in order by their bearing.
        val period = ways.track.period
        fun place(p: Vec3) = if (spec.round) angle(p) else ways.track.place(p - c)
        val points = gaps.flatMap { listOf(it.a, it.b) }.toMutableList()
        if (!spec.round) points += ring
        else if (points.isEmpty()) {
            points += c + spec.oval(0.0, inset)
            points += c + spec.oval(PI, inset)
        }
        points.sortBy(::place)
        for (i in points.lastIndex downTo 1) if ((points[i]-points[i-1]).length < 0.002) points.removeAt(i)
        if (points.size>2 && (points.first()-points.last()).length<0.002) points.removeAt(points.lastIndex)
        /** Half the turn of the fence at a corner, as the tangent a mitre is cut by; none where it runs on. */
        fun mitre(p: Vec3): Double {
            val i = ring.indices.firstOrNull { (ring[it] - p).length < 0.002 } ?: return 0.0
            return 1 / tan(Math.toRadians(spec.angle(i) / 2))
        }
        /** How a post stands: along the fence, at a corner halfway between its two sides, as near as a square post can. */
        fun stands(p: Vec3, along: Vec3): Vec3 {
            val i = ring.indices.firstOrNull { (ring[it] - p).length < 0.002 } ?: return along
            val turn = 180 - spec.angle(i)
            val lean = Math.toRadians(((turn + 45).mod(90.0) - 45) / 2)
            val u = spec.along(i - 1)
            return Vec3(u.x * cos(lean) - u.z * sin(lean), 0.0, u.x * sin(lean) + u.z * cos(lean))
        }
        for ((i, a) in points.withIndex()) {
            val b = points[(i + 1) % points.size]
            val sweep = (place(b) - place(a) + 2 * period) % period
            val gap = gaps.firstOrNull { ((a-it.a).length<0.002 && (b-it.b).length<0.002 || (a-it.b).length<0.002 && (b-it.a).length<0.002) && sweep < period/2 }
            val radius = max(rx,rz)
            val len = if (spec.round) radius * sweep else (b - a).length
            val n = if (gap != null) 1 else ceil(len / 2.45).toInt().coerceIn(1, 120)
            // Square to the house the posts are square to it too, as they are all round an oval.
            val along = (b - a).normalized().let { if (spec.round || abs(it.x) < 1e-6 || abs(it.z) < 1e-6) Vec3(1.0, 0.0, 0.0) else it }
            val startCut = mitre(a) * 0.018
            val endCut = mitre(b) * 0.018
            fun point(k: Int): Vec3 {
                val f = k.toDouble() / n
                if (!spec.round) return a + (b - a) * f
                val theta = angle(a) + f * sweep
                return c + spec.oval(theta, inset)
            }
            for (k in 0 until n) {
                val p = point(k)
                val way = if (k == 0 && !spec.square) stands(p, along) else along
                posts += p
                post(panels, p, 0.119, 1.29, way)
                post(caps, p + up * 1.29, 0.134, 0.075, way)
                post(panels, p + up * 1.365, 0.147, 0.035, way)
                val index = posts.lastIndex
                panelSteps += FenceBuild.Section(panels.size, p, FenceBuild.Kind.POST, index)
                capSteps += FenceBuild.Section(caps.size, p, FenceBuild.Kind.POST, index)
                if (gap != null) continue
                val q = point(k + 1)
                for (y in listOf(0.17,0.68,1.19)) beam(panels, p + up * y, q + up * y, 0.036, 0.042, if (k == 0) startCut else 0.0, if (k == n - 1) endCut else 0.0)
                val rods = ceil((q - p).length / 0.18).toInt()
                for (j in 1 until rods) post(panels, p + (q - p) * (j.toDouble()/rods) + up * 0.11, 0.018, 1.115, along)
                panelSteps += FenceBuild.Section(panels.size, p, FenceBuild.Kind.SPAN, index)
            }
        }
    }

    /** How the pavers lie for the wave over them ([WayRipple]); null without a drive. */
    var laid: WayRipple.Laid? = null
        private set

    /** Eight strips of paving from the garage to the gate, each ending against the fence by itself. */
    private fun pave(scene: ModelScene, drive: PathAxis, way: FenceWays.Way, half: Double) {
        val start = Vec3(drive.startX, scenery.groundY, drive.startZ)
        val along = Vec3(drive.dirX, 0.0, drive.dirZ)
        val across = Vec3(drive.acrossX, 0.0, drive.acrossZ)
        // Leave the existing apron uncovered.
        val apron = scene.objects.filter { it.kind == "terrace" && it.hasGeometry }.maxOfOrNull {
            val box = it.bounds
            val inLane = if (along.z != 0.0) start.x in box.min.x..box.max.x else start.z in box.min.z..box.max.z
            val offset = (box.center - start) dot along
            val reach = abs(along.x) * box.size.x / 2 + abs(along.z) * box.size.z / 2
            if (inLane && offset - reach < 0.6 && offset + reach > 0) offset + reach else 0.0
        } ?: 0.0
        val width = (2 * half - 0.18) / 8
        fun end(side: Double): Double {
            if (drive.bent) return drive.length
            val p = start + across * side
            return spec.reach(p.x - scenery.centreX, p.z - scenery.centreZ, drive.dirX, drive.dirZ, FenceLine.RIM)
        }
        // Where the lawn's edge is an oval or runs aslant the strips end at different lengths; round a bend they keep step.
        val ends = List(8) { end((it - 3.5) * width) }
        laid = WayRipple.Laid((ends.average() - apron) / LAY_MS, apron + 0.39, atan2(along.z, along.x).toFloat())
        for (lane in 0..7) {
            val side = (lane - 3.5) * width
            val length = ends[lane]
            val count = ceil((length - apron) / 0.78).toInt().coerceIn(1, 90)
            val step = (length - apron) / count
            if (step < 0.055) continue
            val origin = start + across * side + up * 0.017
            for (i in 0 until count) {
                val startMs = LAY_MS * i / count + 12 * abs(lane - 3)
                val from = apron + step * i
                val centre: Vec3
                if (!drive.bent) {
                    val p = origin + along * from
                    beam(paving, p + along * 0.006, p + along * (step - 0.006), width - 0.012, 0.034)
                    centre = p + along * (step * 0.5)
                } else {
                    val h = width / 2 - 0.006
                    fun at(s: Double, t: Double) = drive.at(s, t).let { Vec3(it.x, start.y, it.z) }
                    block(paving, at(from + 0.006, side - h), at(from + 0.006, side + h), at(from + step - 0.006, side + h), at(from + step - 0.006, side - h), 0.0, 0.034)
                    centre = at(from + step / 2, side) + up * 0.017
                }
                driveSteps += FenceBuild.Section(paving.size, centre, FenceBuild.Kind.PAVING, startMs)
                if ((lane == 0 || lane == 7) && i % 2 == 0) {
                    val at = centre + up * 0.021
                    val v = drive.way(from + step / 2)
                    beam(inlays, at - v * 0.055, at + v * 0.055, 0.11, 0.012)
                    inlaySteps += FenceBuild.Section(inlays.size, centre, FenceBuild.Kind.PAVING, startMs)
                }
            }
        }
    }
}
