package com.buildplan.preview.presentation

import kotlin.math.*

/** The plant under the finger: where it would stand, whether it may, and whether it is over the basket. */
internal data class HeldPlant(val plant: Plant, val allowed: Boolean = true, val leaving: Boolean = false)

/**
 * How one plant moves while the garden is edited: it follows the finger a little late, lifted and leaning, lands with a
 * squash, glides home from a place where it may not stand, grows in and shrinks away. At rest it does nothing at all.
 */
internal class PlantBody(var plant: Plant, new: Boolean, private var wait: Long = 0L) {
    var x = plant.x
        private set
    var z = plant.z
        private set
    private var lift = 0.0
    private var squash = 0.0
    private var squashV = 0.0
    private var grow = if (new) 0.0 else 1.0
    private var growV = 0.0
    private var size = plant.size
    private var turn = plant.turnDeg
    private var leanX = 0.0
    private var leanZ = 0.0
    var held = false
        private set
    private var leaving = false
    var gone = false
        private set
    /** Taken out of the garden: it shrinks, then it is over. */
    val over get() = gone && grow <= 0.0
    var moving = new
        private set
    val shown get() = grow * if (leaving) 0.55 else 1.0

    fun put(next: Plant, inHand: HeldPlant?) {
        if (next == plant && !gone && held == (inHand != null) && leaving == (inHand?.leaving == true)) return
        if (held && inHand == null) squashV = -LANDING
        plant = next
        held = inHand != null
        leaving = inHand?.leaving == true
        gone = false
        moving = true
    }

    fun remove() {
        if (gone) return
        gone = true
        held = false
        moving = true
    }

    /** A step of [ms]. True when the plant stands otherwise than before. */
    fun step(ms: Long, instant: Boolean): Boolean {
        if (!moving) return false
        if (instant) {
            x = plant.x; z = plant.z; size = plant.size; turn = plant.turnDeg
            lift = if (held) high() else 0.0
            squash = 0.0; squashV = 0.0; leanX = 0.0; leanZ = 0.0; growV = 0.0
            grow = if (gone) 0.0 else 1.0
            moving = false
            return true
        }
        if (wait > 0) { wait -= ms; return true }
        val dt = ms.coerceIn(1, 50) / 1000.0
        fun near(tau: Double) = 1 - exp(-dt / tau)
        val follow = near(if (held) 0.045 else 0.11)
        val fromX = x
        val fromZ = z
        x += (plant.x - x) * follow
        z += (plant.z - z) * follow
        size += (plant.size - size) * near(0.06)
        turn += ((plant.turnDeg - turn + 540).mod(360.0) - 180) * near(0.08)
        lift += ((if (held) high() else 0.0) - lift) * near(if (held) 0.07 else 0.045)
        // It leans back from the way it is carried, like something with a soft crown.
        val swing = if (held) near(0.09) else near(0.07)
        val vx = if (held) (x - fromX) / dt else 0.0
        val vz = if (held) (z - fromZ) / dt else 0.0
        leanX += ((-vx * 0.035).coerceIn(-LEAN, LEAN) - leanX) * swing
        leanZ += ((-vz * 0.035).coerceIn(-LEAN, LEAN) - leanZ) * swing
        // Two small steps keep the springs true at 30 frames a second.
        repeat(2) {
            val h = dt / 2
            if (lift < 0.05 || held) squashV += (-squash * 480 - squashV * 17) * h
            if (lift < 0.05 || held) squash += squashV * h
            if (gone) grow = (grow - h / 0.16).coerceAtLeast(0.0) else {
                growV += ((1 - grow) * 210 - growV * 19) * h
                grow = (grow + growV * h).coerceAtLeast(0.0)
            }
        }
        moving = if (gone) grow > 0 else held && hypot(plant.x - x, plant.z - z) > 0.002 || abs(lift - if (held) high() else 0.0) > 0.002 || !held && hypot(plant.x - x, plant.z - z) > 0.002 ||
            abs(squash) > 0.002 || abs(squashV) > 0.03 || abs(grow - 1) > 0.002 || abs(growV) > 0.03 || abs(plant.size - size) > 0.002 || abs((plant.turnDeg - turn + 540).mod(360.0) - 180) > 0.2 ||
            abs(leanX) > 0.002 || abs(leanZ) > 0.002
        if (!moving && !gone) {
            x = plant.x; z = plant.z; size = plant.size; turn = plant.turnDeg
            lift = if (held) high() else 0.0
            squash = 0.0; squashV = 0.0; grow = 1.0; growV = 0.0; leanX = 0.0; leanZ = 0.0
        }
        return true
    }

    private fun high() = 0.16 + 0.05 * plant.height

    /** Where it stands, as a column-major 4×4 into [out]. */
    fun place(groundY: Double, cx: Double, cz: Double, out: FloatArray) {
        val a = turn * PI / 180
        val s = size * shown
        val wide = s * (1 - squash * 0.5)
        val tall = s * (1 + squash)
        val c = cos(a)
        val n = sin(a)
        out[0] = (c * wide).toFloat(); out[1] = 0f; out[2] = (-n * wide).toFloat(); out[3] = 0f
        out[4] = (leanX * tall).toFloat(); out[5] = tall.toFloat(); out[6] = (leanZ * tall).toFloat(); out[7] = 0f
        out[8] = (n * wide).toFloat(); out[9] = 0f; out[10] = (c * wide).toFloat(); out[11] = 0f
        out[12] = (cx + x).toFloat(); out[13] = (groundY + lift).toFloat(); out[14] = (cz + z).toFloat(); out[15] = 1f
    }

    /** The ring that says "this can be taken", round the plant's own outline, flat on the lawn. */
    fun ring(groundY: Double, cx: Double, cz: Double, out: FloatArray) {
        val a = turn * PI / 180
        val k = plant.kind
        val rx = (if (k.row > 0) k.row + k.foot + 0.14 else k.spread * 0.94 + 0.08) * size * grow
        val rz = (if (k.row > 0) k.foot + 0.20 else k.spread * 0.94 + 0.08) * size * grow
        out[0] = (cos(a) * rx).toFloat(); out[1] = 0f; out[2] = (-sin(a) * rx).toFloat(); out[3] = 0f
        out[4] = 0f; out[5] = 1f; out[6] = 0f; out[7] = 0f
        out[8] = (sin(a) * rz).toFloat(); out[9] = 0f; out[10] = (cos(a) * rz).toFloat(); out[11] = 0f
        out[12] = (cx + x).toFloat(); out[13] = (groundY + 0.022).toFloat(); out[14] = (cz + z).toFloat(); out[15] = 1f
    }

    private companion object {
        const val LANDING = 3.1
        const val LEAN = 0.24
    }
}

/** The dog's way round what has been planted on its run: a bow past each trunk, always by the same side of it. */
internal object DogWay {
    /** Where the dog is, given where it would be now and in a moment. */
    fun around(run: SceneryMotion, base: SceneryPlacement, next: SceneryPlacement, cx: Double, cz: Double, solids: FloatArray): SceneryPlacement {
        val a = bow(run, base, cx, cz, solids) ?: return base
        val b = bow(run, next, cx, cz, solids) ?: next
        val dx = b.x - a.x
        val dz = b.z - a.z
        return if (hypot(dx, dz) < 1e-4) a else a.copy(yawDeg = Math.toDegrees(atan2(dx, dz)))
    }

    /** Everything solid as x, z, radius and the side to pass it on: 1 away from the house, -1 towards it. */
    fun solids(bed: PlantBed, lot: Scenery): FloatArray {
        val run = lot.items.firstOrNull { it.kind == SceneryKind.DOG }?.motion ?: return FloatArray(0)
        val out = ArrayList<Float>()
        for (p in bed.plants) p.everyFoot { x, z ->
            val beyond = when (run) {
                is SceneryMotion.Loop -> hypot((lot.centreX + x - run.cx) / run.rx, (lot.centreZ + z - run.cz) / run.rz) > 1
                // Along a side of the house: further out than the line it walks.
                is SceneryMotion.Walk -> if (run.ax == run.bx) abs(x) > abs(run.ax - lot.centreX) else abs(z) > abs(run.az - lot.centreZ)
                else -> false
            }
            out += (lot.centreX + x).toFloat(); out += (lot.centreZ + z).toFloat()
            out += ((if (p.kind.tree) p.kind.foot * 0.8 else p.kind.foot * 1.1) * p.size + 0.24).toFloat()
            out += if (beyond) -1f else 1f
            true
        }
        return out.toFloatArray()
    }

    private fun bow(run: SceneryMotion, p: SceneryPlacement, cx: Double, cz: Double, solids: FloatArray): SceneryPlacement? {
        // Along the run itself: the dog also turns on the spot at the ends of a straight one.
        val a = if (run is SceneryMotion.Walk) atan2(run.bx - run.ax, run.bz - run.az) else Math.toRadians(p.yawDeg)
        val fx = sin(a); val fz = cos(a)
        // Across the way it goes, away from the house.
        val away = if ((p.x - cx) * fz - (p.z - cz) * fx >= 0) 1 else -1
        val ox = fz * away; val oz = -fx * away
        var lo = 0.0
        var hi = 0.0
        for (i in solids.indices step 4) {
            val dx = solids[i] - p.x; val dz = solids[i + 1] - p.z
            val r = solids[i + 2].toDouble()
            val along = dx * fx + dz * fz
            val reach = r * 2.8
            if (abs(along) >= reach) continue
            val side = dx * ox + dz * oz
            val w = cos(along / reach * PI / 2).let { min(1.0, 1.35 * it * it) }
            if (solids[i + 3] > 0) hi = max(hi, (min(side, 0.0) + r) * w)
            // On a bend what is outside may lie a little within the straight line ahead. Across the house it is nobody's business.
            else lo = min(lo, (if (side >= 0) side - r else -r * (1 + side / 1.5).coerceAtLeast(0.0)) * w)
        }
        // Between two it goes down the middle.
        val o = lo + hi
        return if (o == 0.0) null else p.copy(x = p.x + ox * o, z = p.z + oz * o)
    }
}
