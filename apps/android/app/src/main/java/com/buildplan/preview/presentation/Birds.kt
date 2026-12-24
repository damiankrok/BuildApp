package com.buildplan.preview.presentation

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Who flies here. [span]: from wing tip to wing tip, metres — half as much again as nature's, or a swallow would be a speck
 * from where a whole house is looked at. [speed] in metres and [beat] in strokes a second. [stay], [rest]: how long a
 * visit lasts and how long the sky is empty after it, seconds.
 */
internal enum class BirdKind(val most: Int, val span: Float, val speed: Float, val beat: Float, val bankDeg: Float, val climb: Float, val clear: Float, val stay: Float, val rest: Float) {
    SWALLOW(6, 0.62f, 8.6f, 6.4f, 62f, 6.5f, 0.75f, 80f, 16f),
    CROW(5, 1.22f, 6.8f, 3.1f, 34f, 5.2f, 1.0f, 75f, 28f),
    TIT(4, 0.46f, 5.4f, 9.5f, 46f, 4.6f, 0.45f, 90f, 14f),
    BUZZARD(1, 1.70f, 7.4f, 2.2f, 26f, 5.4f, 3.0f, 110f, 40f),
    OWL(1, 1.30f, 5.6f, 2.0f, 30f, 4.4f, 1.6f, 34f, 70f),
    BAT(2, 0.46f, 4.6f, 7.5f, 58f, 4.6f, 0.9f, 45f, 25f);

    companion object {
        /** How many of [kind] are out in this weather and at this hour; 0 sends them away. */
        fun wanted(kind: BirdKind, o: Outdoors): Int {
            if (o.rain > 0.6f || o.snowfall > 0.75f || o.wind > 0.9f) return 0
            val wet = o.rain > 0f || o.snowfall > 0.35f
            val day = o.dark < 0.4f
            return when (kind) {
                SWALLOW -> if (o.summer && o.inMonths(4..9) && o.dark < 0.6f) (if (wet) 3 else 6) else 0
                CROW -> if (!o.summer) (if (o.dark > 0.75f) 0 else if (wet) 3 else 5) else if (day && !wet) 2 else 0
                TIT -> if (!day) 0 else if (wet) 1 else if (o.summer) 3 else 4
                BUZZARD -> if (day && !wet && o.wind < 0.75f) 1 else 0
                OWL -> if (o.dark > 0.8f && !wet) 1 else 0
                BAT -> if (o.dark > 0.55f && o.crickets > 0.1f) 2 else 0
            }
        }
    }
}

/**
 * The birds round the house: loose flocks that cross and circle, a few that sit down on the ridge, the fence or a tree
 * and leave when they are touched. They go by the house's own clock in steps of [STEP_MS], from numbers fixed at the
 * start, so the same house on the same clock always has the same birds; nothing is allocated once they fly.
 *
 * Each has a heading, a speed and a height and can change none of them faster than a bird can: it banks into a turn, it
 * works its wings to climb and glides to sink. Where it may be is [BirdAir]'s word alone.
 */
internal class Birds {
    private enum class Doing { AWAY, FLYING, LANDING, SITTING }

    inner class Flock(val kind: BirdKind) {
        /** Three times four floats a bird, as `birds.mat` reads them: place and size; heading, pitch, bank, folded; wing, hand, tail. */
        val data = FloatArray(kind.most * FLOATS)
        /** The box round all that is drawn: middle and half-size, in the frame of the plot. */
        val box = FloatArray(6)
        var drawn = 0
            internal set
        internal val birds = Array(kind.most) { Bird(kind, it) }
        internal var here = false
        /** Seconds until this kind comes or goes. */
        internal var turn = 2f + 3.1f * kind.ordinal
        internal var visits = 0
    }

    internal inner class Bird(val kind: BirdKind, val number: Int) : Place {
        private var doing = Doing.AWAY
        override var x = 0f; override var y = 0f; override var z = 0f
        private var yaw = 0f; private var turnRate = 0f; private var speed = 0f; private var rise = 0f
        private var pitch = 0f; private var bank = 0f
        private var size = 0f
        private var phase = 0f; private var power = 0f; private var folded = 0f; private var gliding = 0f; private var tail = 0f
        // Where it is going, and for how long yet.
        private var wx = 0f; private var wy = 0f; private var wz = 0f; private var hold = 0f
        private var leaving = false
        var perch: Perch? = null; private set
        private var legs = 0
        private var sat = 0f; private var look = 0f; private var nextLook = 0f
        private var t = 0f; private var lasts = 1f
        private var sx = 0f; private var sy = 0f; private var sz = 0f; private var svx = 0f; private var svy = 0f; private var svz = 0f; private var fromYaw = 0f
        private var dice = 0
        private var circle = 0f

        val sitting get() = doing == Doing.SITTING
        val out get() = doing != Doing.AWAY

        private fun roll(): Float { dice++; return Scenery.hash01(dice * 7919 + number * 104729 + kind.ordinal * 1299709 + 17).toFloat() }

        /** In from beyond the rim, small and far, with the others of its kind. */
        fun come(air: BirdAir, bearing: Float) {
            val a = bearing + (roll() - 0.5f) * 0.25f
            val d = air.span * 1.55f + number * 1.1f
            x = d * sin(a); z = d * cos(a)
            y = max(air.floor(x, z) + kind.clear + 0.5f, cruise(air))
            yaw = a + PI.toFloat(); speed = kind.speed; rise = 0f; turnRate = 0f; bank = 0f; pitch = 0f
            size = 0f; folded = 0f; leaving = false; legs = 0
            circle = roll() * TAU
            doing = Doing.FLYING
            perch = null
            aim(air)
        }

        fun leave(air: BirdAir) {
            if (doing == Doing.AWAY || leaving) return
            if (doing == Doing.SITTING) rouse(roll() * 0.7f)
            leaving = true
            if (doing == Doing.FLYING) aim(air)
        }

        fun forget() { doing = Doing.AWAY; perch = null; size = 0f; homeSet = false }
        fun pick(among: Int) = (roll() * among).toInt().coerceAtMost(among - 1)

        /** Up and away from where it sits, after [wait] seconds: they do not all start at once. */
        fun rouse(wait: Float) { if (doing == Doing.SITTING) sat = min(sat, wait) }

        private fun cruise(air: BirdAir) = when (kind) {
            BirdKind.SWALLOW -> 1.6f + 6.5f * roll() * roll()
            BirdKind.CROW -> 8f + 3f * roll()
            BirdKind.TIT -> 2.2f + 2f * roll()
            BirdKind.BUZZARD -> 9f + 8f * roll()
            BirdKind.OWL -> 6f + 2.5f * roll()
            BirdKind.BAT -> 2.5f + 4f * roll()
        }

        /** The next place to fly through. */
        private fun aim(air: BirdAir) {
            legs++
            if (leaving) {
                val a = atan2(x, z)
                wx = air.span * 2.1f * sin(a); wz = air.span * 2.1f * cos(a)
                wy = max(y, air.floor(wx, wz) + 3f) + 2f
                hold = 60f
                return
            }
            val near = air.lawn
            when (kind) {
                // Low sweeps across the lawn and out over the rim, never straight back the way it came.
                BirdKind.SWALLOW, BirdKind.BAT -> {
                    val a = yaw + (roll() - 0.5f) * 2.6f
                    val far = if (kind == BirdKind.BAT) 0.5f + 0.35f * roll() else 0.55f + 0.75f * roll()
                    var px = x + sin(a) * near * far; var pz = z + cos(a) * near * far
                    val d = hypot(px, pz); val most = near * (if (kind == BirdKind.BAT) 0.95f else 1.25f)
                    if (d > most) { px *= most / d; pz *= most / d }
                    wx = px; wz = pz
                    hold = 2.2f + 2f * roll()
                }
                BirdKind.CROW, BirdKind.OWL -> {
                    val a = atan2(x, z) + (0.7f + 0.8f * roll())
                    val d = near * (0.55f + 0.6f * roll())
                    wx = d * sin(a); wz = d * cos(a)
                    hold = 7f
                }
                BirdKind.TIT -> { val a = roll() * TAU; val d = near * (0.4f + 0.5f * roll()); wx = d * sin(a); wz = d * cos(a); hold = 4f }
                BirdKind.BUZZARD -> hold = 0.4f
            }
            wy = max(cruise(air), air.floor(wx, wz) + kind.clear)
        }

        private fun rounds(air: BirdAir, dt: Float) {
            // Wide circles over the valley, drifting: the wing never quite still, the height never quite the same.
            circle += dt * kind.speed / 12f
            val c = 0.0021f * legs * 40f + number
            val cx = air.span * 1.12f * sin(1.1f + c); val cz = air.span * 1.12f * cos(1.1f + c)
            wx = cx + 12f * sin(circle + 0.55f); wz = cz + 12f * cos(circle + 0.55f)
            wy = max(12f + 4f * sin(circle * 0.21f), air.floor(wx, wz) + kind.clear)
        }

        fun step(air: BirdAir, dt: Float, flock: Array<Bird>, freePerch: (Bird) -> Perch?, tookOff: (Bird) -> Unit) {
            when (doing) {
                Doing.AWAY -> return
                Doing.SITTING -> { sit(air, dt, tookOff); size = min(1f, size + dt) }
                Doing.LANDING -> land(air, dt)
                Doing.FLYING -> fly(air, dt, flock, freePerch)
            }
        }

        private fun fly(air: BirdAir, dt: Float, flock: Array<Bird>, freePerch: (Bird) -> Perch?) {
            hold -= dt
            if (kind == BirdKind.BUZZARD && !leaving) { if (hold <= 0f) { hold = 5f; legs++ }; rounds(air, dt) }
            else if (hold <= 0f || hypot(wx - x, wz - z) < kind.speed * 0.45f) {
                // Every so often one looks for a place to sit; it needs a run at it, from above.
                val tired = !leaving && perch == null && (kind == BirdKind.TIT && legs > 1 + number % 2 || kind == BirdKind.CROW && legs > 3 + number || kind == BirdKind.SWALLOW && number < 2 && legs > 9 + 5 * number)
                val seat = if (tired) freePerch(this) else null
                if (seat != null) { perch = seat; legs = 0 } else aim(air)
            }
            val seat = perch
            if (seat != null) {
                val dx = x - seat.x; val dz = z - seat.z
                val d = hypot(dx, dz)
                // A line in to the perch from where it is now, first to a gate above and before it.
                val k = max(d, 0.01f)
                wx = seat.x + dx / k * 3.2f; wz = seat.z + dz / k * 3.2f; wy = seat.y + 2.2f
                if (leaving) { perch = null; aim(air) }
                else if (d < 5.5f && y > seat.y + 0.7f && y < seat.y + 6f) { begin(seat); land(air, dt); return }
                else if (d < 5.5f && y <= seat.y + 0.7f) { wx = x + sin(yaw) * 8f; wz = z + cos(yaw) * 8f; wy = seat.y + 3.4f }
            }

            // Towards the place, a little towards where the others go, and never into one of them.
            var gx = wx - x; var gz = wz - z
            var up = wy
            val g = max(hypot(gx, gz), 0.01f); gx /= g; gz /= g
            if (perch == null && kind.most > 2) {
                val lead = flock[0]
                if (this !== lead && lead.doing == Doing.FLYING && kind == BirdKind.CROW) {
                    // A crow follows the first one at its own distance and side.
                    val side = (if (number % 2 == 0) 1f else -1f) * (1.6f + 1.1f * number)
                    val back = 1.8f + 1.5f * number
                    val lx = lead.x - sin(lead.yaw) * back + cos(lead.yaw) * side; val lz = lead.z - cos(lead.yaw) * back - sin(lead.yaw) * side
                    val px = lx + sin(lead.yaw) * 7f - x; val pz = lz + cos(lead.yaw) * 7f - z
                    val p = max(hypot(px, pz), 0.01f)
                    gx = gx * 0.25f + px / p * 0.75f; gz = gz * 0.25f + pz / p * 0.75f
                    up = lead.y + 0.5f * sin(number * 2.3f + phase * 0.05f)
                }
                val room = kind.span * 2.6f
                for (o in flock) if (o !== this && o.doing == Doing.FLYING) {
                    val dx = x - o.x; val dy = y - o.y; val dz = z - o.z
                    val d = sqrt(dx * dx + dy * dy + dz * dz)
                    if (d < room && d > 0.01f) { val push = (1f - d / room) * 1.2f; gx += dx / d * push; gz += dz / d * push; up += dy / d * push }
                }
            }
            var off = atan2(gx, gz) - yaw
            while (off > PI) off -= TAU
            while (off < -PI) off += TAU
            val most = 9.81f * tan(kind.bankDeg * DEG) / max(speed, 2f)
            // The birds that hunt in the air are never on one course for long.
            val restless = if (kind == BirdKind.SWALLOW || kind == BirdKind.BAT) 0.55f * sin(phase * 0.11f + number * 1.7f) else 0f
            val wish = (off * 2.4f + restless).coerceIn(-most, most)
            turnRate += (wish - turnRate) * ease(dt, if (kind.span < 0.8f) 0.16f else 0.34f)
            yaw += turnRate * dt
            if (yaw > PI) yaw -= TAU else if (yaw < -PI) yaw += TAU

            // The ground ahead decides before it is reached.
            val vx = sin(yaw); val vz = cos(yaw)
            val ahead = max(air.floor(x + vx * speed * 0.45f, z + vz * speed * 0.45f), air.floor(x + vx * speed, z + vz * speed) - 0.35f * speed)
            val lowest = max(air.floor(x, z), ahead) + kind.clear
            val height = max(up, lowest)
            val want = ((height - y) * 1.15f).coerceIn(-kind.climb * 0.8f, kind.climb)
            rise += ((want - rise) * 3.2f).coerceIn(-9f, 14f) * dt
            speed += ((kind.speed * (if (leaving) 1.15f else 1f) - rise * 0.33f) - speed) * ease(dt, 0.7f)

            val y0 = y
            x += vx * speed * dt; z += vz * speed * dt; y += rise * dt
            val floor = floorHere(air)
            if (y < floor) { y = min(floor, y0 + kind.speed * 0.95f * dt); if (y < floor) y = floor; rise = max(rise, min((y - y0) / dt, kind.climb)) }

            wings(dt, rise + abs(turnRate) * 0.35f * speed * 0.2f, 0f)
            pitch += (atan2(rise, speed) * 0.85f - pitch) * ease(dt, 0.16f)
            bank += (atan2(turnRate * speed, 9.81f) - bank) * ease(dt, 0.12f)
            tail += ((abs(turnRate) / most * 0.6f).coerceAtMost(0.7f) - tail) * ease(dt, 0.2f)

            // Size stands for distance here: a bird joins and leaves the picture where it is a point.
            val d = hypot(x, z)
            if (leaving) { if (d > air.span * 1.35f) size -= dt * 0.55f; if (size <= 0f) { size = 0f; doing = Doing.AWAY } }
            else size = min(1f, size + dt * 0.7f)
        }

        /** Near its perch a bird may be as low as the perch; farther off the common floor holds. */
        private fun floorHere(air: BirdAir): Float {
            val all = air.floor(x, z) + kind.clear
            if (freed >= 1f) return all
            return homeY + (all - homeY) * freed
        }
        private var homeX = 0f; private var homeY = 0f; private var homeZ = 0f
        private val freed: Float get() = if (homeSet) (hypot(x - homeX, z - homeZ) / 3.2f).coerceIn(0f, 1f).also { if (it >= 1f) homeSet = false } else 1f
        private var homeSet = false

        private fun begin(seat: Perch) {
            doing = Doing.LANDING
            sx = x; sy = y; sz = z
            svx = sin(yaw) * speed; svy = rise; svz = cos(yaw) * speed
            fromYaw = yaw
            val d = sqrt((x - seat.x) * (x - seat.x) + (y - seat.y) * (y - seat.y) + (z - seat.z) * (z - seat.z))
            // Braked evenly from its speed to none it takes twice the way's time.
            lasts = (d / max(speed, 1f) * 1.9f).coerceIn(0.9f, 2.4f)
            t = 0f
        }

        private fun land(air: BirdAir, dt: Float) {
            val seat = perch ?: return
            t = min(1f, t + dt / lasts)
            // A cubic from its own speed to a stand: no corner where it begins, no knock where it ends.
            val a = 2 * t * t * t - 3 * t * t + 1; val b = t * t * t - 2 * t * t + t; val c = -2 * t * t * t + 3 * t * t; val e = t * t * t - t * t
            val nx = a * sx + b * svx * lasts + c * seat.x
            val nz = a * sz + b * svz * lasts + c * seat.z
            // The last of it is down onto the perch from a hand's breadth above.
            var ny = a * sy + b * svy * lasts + c * seat.y - e * 0.9f * lasts
            val far = (hypot(nx - seat.x, nz - seat.z) / 3.2f).coerceIn(0f, 1f)
            ny = max(ny, seat.y + (min(air.floor(nx, nz) + kind.clear, sy) - seat.y) * far)
            val dx = nx - x; val dz = nz - z
            if (hypot(dx, dz) > 0.2f * dt) { var off = atan2(dx, dz) - yaw; while (off > PI) off -= TAU; while (off < -PI) off += TAU; yaw += off * ease(dt, 0.12f) }
            rise = (ny - y) / dt
            x = nx; y = ny; z = nz
            val flare = smooth((t - 0.45f) / 0.35f)
            wings(dt, 3f * flare, smooth((t - 0.93f) / 0.07f) * 0.55f)
            pitch += (0.55f * flare * (1f - smooth((t - 0.88f) / 0.12f)) + STANDING * smooth((t - 0.9f) / 0.1f) - pitch) * ease(dt, 0.08f)
            bank += (0f - bank) * ease(dt, 0.15f)
            tail += (flare * (1f - smooth((t - 0.9f) / 0.1f)) - tail) * ease(dt, 0.08f)
            if (t >= 1f) {
                doing = Doing.SITTING
                x = seat.x; y = seat.y; z = seat.z
                speed = 0f; rise = 0f; turnRate = 0f
                sat = if (leaving) 0.4f else (if (kind == BirdKind.TIT) 5f else 14f) + roll() * (if (kind == BirdKind.TIT) 9f else 22f)
                look = yaw; nextLook = 1f
            }
        }

        private fun sit(air: BirdAir, dt: Float, tookOff: (Bird) -> Unit) {
            sat -= dt
            folded += (1f - folded) * ease(dt, 0.09f)
            power += (0f - power) * ease(dt, 0.05f)
            tail += (0f - tail) * ease(dt, 0.1f)
            // A bird at rest is still, then all at once it is looking the other way.
            nextLook -= dt
            if (nextLook <= 0f) { nextLook = 0.7f + 2.6f * roll(); look = yaw + (roll() - 0.5f) * 1.7f }
            yaw += (look - yaw) * ease(dt, 0.05f)
            pitch += (STANDING + 0.10f * sin(look * 9f) - pitch) * ease(dt, 0.09f)
            bank += (0f - bank) * ease(dt, 0.1f)
            if (sat > 0f) return
            val seat = perch
            homeX = x; homeY = y; homeZ = z; homeSet = true
            perch = null
            legs = 0
            // Off into the open, from a jump.
            if (seat != null) {
                val side = (roll() - 0.5f) * 1.2f
                val out = atan2(seat.outX, seat.outZ) + side
                var off = out - yaw; while (off > PI) off -= TAU; while (off < -PI) off += TAU
                turnRate = off * 2.4f
                wx = x + sin(out) * 11f; wz = z + cos(out) * 11f; wy = y + 3f; hold = 1.6f
            }
            speed = 1.4f; rise = 2.4f; power = 1f
            doing = Doing.FLYING
            if (leaving) aim(air)
            tookOff(this)
        }

        /** [work]: how hard the wings have to pull, in metres a second of climb. */
        private fun wings(dt: Float, work: Float, fold: Float) {
            folded += (fold - folded) * ease(dt, 0.07f)
            val slow = (1f - speed / kind.speed).coerceIn(0f, 1f)
            val pull = (work / kind.climb).coerceIn(0f, 1f) + slow * 1.2f
            gliding -= dt
            val beating = when (kind) {
                // A few quick strokes, then a long slide; a climb takes strokes all the way.
                BirdKind.SWALLOW -> { if (gliding < -0.55f - 0.5f * share(1)) gliding = 0.5f + 1.1f * share(2); if (gliding > 0f) 0.10f else 1f }
                BirdKind.CROW -> { if (gliding < -4f - 3f * share(1)) gliding = 0.9f; if (gliding > 0f) 0.12f else 0.85f }
                BirdKind.TIT -> { if (gliding < -0.45f) gliding = 0.24f; if (gliding > 0f) 0.05f else 1f }
                BirdKind.BUZZARD -> { if (gliding < -1.6f) gliding = 9f + 8f * share(1); if (gliding > 0f) 0.05f else 0.7f }
                BirdKind.OWL -> { if (gliding < -1.8f) gliding = 1.8f; if (gliding > 0f) 0.05f else 0.8f }
                BirdKind.BAT -> 0.9f
            }
            val aim = max(beating, min(pull * 1.3f, 1.15f)) * (1f - fold)
            power += (aim - power) * ease(dt, 0.10f)
            // Wings that hardly beat come to rest spread, not half-way through a stroke.
            phase += dt * TAU * kind.beat * (0.80f + 0.35f * min(pull, 1f)) * (0.96f + 0.08f * share(3)) * (if (power < 0.14f) 0.35f else 1f)
            if (phase > 1000f * TAU) phase -= 1000f * TAU
        }

        private fun share(i: Int) = Scenery.hash01(number * 31 + i * 7 + legs * 13).toFloat()

        fun write(to: FloatArray, at: Int, snow: Float) {
            // The perch is under the snow; the bird is on it.
            to[at] = x; to[at + 1] = y + 0.85f * snow * to01(folded); to[at + 2] = z; to[at + 3] = if (doing == Doing.AWAY) 0f else kind.span * smooth(size)
            to[at + 4] = yaw; to[at + 5] = pitch; to[at + 6] = bank; to[at + 7] = to01(folded)
            // The stroke goes farther down than up, the hand comes after the arm, and a glide is a shallow V.
            val s = sin(phase)
            val rest = when (kind) { BirdKind.BUZZARD -> 0.16f; BirdKind.SWALLOW -> 0.03f; else -> 0.07f }
            val swing = when (kind) { BirdKind.SWALLOW -> 0.72f; BirdKind.TIT -> 0.95f; BirdKind.BAT -> 0.85f; BirdKind.BUZZARD, BirdKind.OWL -> 0.60f; BirdKind.CROW -> 0.66f }
            val low = min(power, 1.15f)
            to[at + 8] = rest + swing * low * s
            to[at + 9] = rest * 0.6f + swing * low * (1.15f * sin(phase - 0.75f) - 0.10f)
            to[at + 10] = tail
            to[at + 11] = 0f
        }
    }

    val flocks = BirdKind.entries.map { Flock(it) }
    private var air: BirdAir? = null
    private var clock = -1L
    private var rest = 0L
    /** The last that flew up near by, for the ear: how often, and where. */
    var flushed = 0; private set
    var flushedX = 0f; private set
    var flushedZ = 0f; private set
    private var perchable = true
    private var snow = 0f

    val any: Boolean get() = flocks.any { it.drawn > 0 }

    /** Another plot or another house: whoever flew there is gone with it. */
    fun open(next: BirdAir?) {
        if (next === air) return
        val same = air?.let { it.centreX == next?.centreX && it.centreZ == next.centreZ && it.span == next.span } == true
        air = next
        if (same) { for (f in flocks) for (b in f.birds) if (b.sitting) b.rouse(0f); return }
        for (f in flocks) { f.here = false; f.drawn = 0; f.turn = 2f + 3.1f * f.kind.ordinal; for (b in f.birds) b.forget() }
        clock = -1
    }

    /**
     * Go on to [clockMs] of the house's clock. [welcome] is false while the house is being built or its plot is drawn
     * anew: they leave. [ridge]: whether the roof stands to be sat on. [snowM]: how deep the snow lies. True when a frame is needed.
     */
    fun update(clockMs: Long, o: Outdoors, welcome: Boolean, ridge: Boolean, snowM: Float = 0f): Boolean {
        val a = air ?: return false
        snow = snowM
        if (clock < 0 || clockMs < clock) { clock = clockMs; return false }
        val passed = clockMs - clock
        clock = clockMs
        if (passed == 0L) return false
        if (perchable && !ridge) for (f in flocks) for (b in f.birds) if (b.sitting && b.perch?.kind == Perch.Kind.RIDGE) b.rouse(0f)
        perchable = ridge
        rest += min(passed, 250L)
        var moved = false
        while (rest >= STEP_MS) { rest -= STEP_MS; if (step(a, o, welcome)) moved = true }
        if (moved) write()
        return moved
    }

    private fun step(a: BirdAir, o: Outdoors, welcome: Boolean): Boolean {
        val dt = STEP_MS / 1000f
        var any = false
        for (f in flocks) {
            val want = if (welcome) BirdKind.wanted(f.kind, o) else 0
            f.turn -= dt
            if (f.here && (want == 0 || f.turn <= 0f)) { f.here = false; f.turn = f.kind.rest * (0.7f + 0.6f * part(f)); for (b in f.birds) b.leave(a) }
            else if (!f.here && want > 0 && f.turn <= 0f && f.birds.none { it.out }) {
                f.here = true
                f.visits++
                f.turn = f.kind.stay * (0.75f + 0.5f * part(f))
                val bearing = part(f) * TAU
                for (b in f.birds) if (b.number < want) b.come(a, bearing)
            }
            for (b in f.birds) if (b.out) { any = true; b.step(a, dt, f.birds, ::seatFor, ::took) }
        }
        return any || flocks.any { it.drawn > 0 }
    }

    private fun part(f: Flock) = Scenery.hash01(f.visits * 57 + f.kind.ordinal * 911 + 5).toFloat()

    private fun seatFor(b: Bird): Perch? {
        val a = air ?: return null
        val all = if (b.kind == BirdKind.CROW) a.ridge else if (b.kind == BirdKind.SWALLOW) a.ridge else a.small
        if (all.isEmpty() || !perchable && all === a.ridge) return null
        // Not the nearest: that is under it, and it would have to fall. One in front and a few wing-beats away.
        val from = b.pick(all.size)
        for (k in all.indices) {
            val p = all[(from + k) % all.size]
            val d = hypot(p.x - b.x, p.z - b.z)
            if (d < 7f || d > 45f) continue
            if (flocks.all { f -> f.birds.all { o -> o.perch.let { q -> q == null || q !== p && hypot(q.x - p.x, q.z - p.z) > 0.8f } } }) return p
        }
        return null
    }

    /** The bird out there whose voice [voice] is and that is nearest to the ear at ([ex], [ey], [ez]); null when none of its kind is out. */
    fun singer(voice: BirdVoice, ex: Float, ey: Float, ez: Float): Place? {
        val kind = when (voice) {
            BirdVoice.SWALLOW -> BirdKind.SWALLOW
            BirdVoice.CROW -> BirdKind.CROW
            BirdVoice.BUZZARD -> BirdKind.BUZZARD
            BirdVoice.OWL -> BirdKind.OWL
            BirdVoice.GREAT_TIT, BirdVoice.TIT_WINTER, BirdVoice.SPARROW, BirdVoice.CHAFFINCH -> BirdKind.TIT
            BirdVoice.BLACKBIRD, BirdVoice.WINGS -> return null
        }
        var best: Bird? = null
        var least = Float.MAX_VALUE
        for (b in flocks[kind.ordinal].birds) if (b.out) {
            val d = (b.x - ex) * (b.x - ex) + (b.y - ey) * (b.y - ey) + (b.z - ez) * (b.z - ez)
            if (d < least) { least = d; best = b }
        }
        return best
    }

    private fun took(b: Bird) { flushed++; flushedX = b.x; flushedZ = b.z }

    /** Somebody sat down there or knocked: all within [reach] metres of ([x], [z]) fly up. */
    fun startle(x: Float, z: Float, reach: Float): Boolean {
        var any = false
        for (f in flocks) for (b in f.birds) if (b.sitting && hypot(b.x - x, b.z - z) < reach) { b.rouse(0.05f + 0.3f * hypot(b.x - x, b.z - z) / reach); any = true }
        return any
    }

    /** The roof moves: nobody stays on it. */
    fun startleRidge() { for (f in flocks) for (b in f.birds) if (b.sitting && b.perch?.kind == Perch.Kind.RIDGE) b.rouse(0.02f + 0.07f * b.number) }

    /** Where birds sit now, for whoever wants to know what a finger is near. */
    fun seats(): List<Perch> = flocks.flatMap { f -> f.birds.mapNotNull { b -> b.perch.takeIf { b.sitting } } }

    private fun write() {
        for (f in flocks) {
            var x0 = 1e9f; var y0 = 1e9f; var z0 = 1e9f; var x1 = -1e9f; var y1 = -1e9f; var z1 = -1e9f
            var n = 0
            for (b in f.birds) {
                b.write(f.data, b.number * FLOATS, snow)
                if (!b.out) continue
                n++
                x0 = min(x0, b.x); y0 = min(y0, b.y); z0 = min(z0, b.z); x1 = max(x1, b.x); y1 = max(y1, b.y); z1 = max(z1, b.z)
            }
            f.drawn = n
            if (n == 0) continue
            val r = f.kind.span
            f.box[0] = (x0 + x1) / 2; f.box[1] = (y0 + y1) / 2; f.box[2] = (z0 + z1) / 2
            f.box[3] = (x1 - x0) / 2 + r; f.box[4] = (y1 - y0) / 2 + r; f.box[5] = (z1 - z0) / 2 + r
        }
    }

    companion object {
        const val STEP_MS = 33L
        const val FLOATS = 12
        private const val TAU = (2 * PI).toFloat()
        private const val DEG = (PI / 180).toFloat()
        /** How upright a sitting bird holds itself. */
        const val STANDING = 0.52f

        /** The share of the way to go in [dt] for something that follows within [seconds]. */
        private fun ease(dt: Float, seconds: Float) = 1f - exp(-dt / seconds)
        private fun to01(t: Float) = if (t < 1e-3f) 0f else smooth(t)
        private fun smooth(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    }
}
