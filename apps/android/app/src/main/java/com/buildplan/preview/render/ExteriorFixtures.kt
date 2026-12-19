package com.buildplan.preview.render

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.LampTint
import com.buildplan.preview.presentation.LampLevels
import com.buildplan.preview.presentation.Circuit
import com.buildplan.preview.presentation.Fixture
import com.buildplan.preview.presentation.FixtureKind
import com.buildplan.preview.presentation.Strip
import com.google.android.filament.*
import kotlin.math.*

internal data class Beam(
    val origin: Vec3, val direction: Vec3, val candela: Float, val range: Float, val outerDegrees: Double,
)

/** Static housings, diffusers and tufts share three batches. Positions and distances are metres. */
internal class FixtureMesh(fixtures: List<Fixture>) {
    val graphite = ArrayList<Vec3>()
    val luminous = ArrayList<Vec3>()
    val blades = ArrayList<Vec3>()
    val beams = ArrayList<Beam>()
    private val up = Vec3(0.0, 1.0, 0.0)

    private fun drum(at: Vec3, r: Double, low: Double, high: Double, lit: Boolean = false) {
        val out = if (lit) luminous else graphite
        val floor = at + up * low
        val top = at + up * high
        fun rim(i: Int) = Vec3(r * cos(i * PI / 6), 0.0, r * sin(i * PI / 6))
        for (i in 0 until 12) {
            val a = rim(i)
            val b = rim(i + 1)
            out.addAll(listOf(floor + a, top + a, floor + b, floor + b, top + a, top + b,
                floor, floor + a, floor + b, top, top + b, top + a))
        }
    }

    /** A narrow opal profile on the underside, with width along Z. */
    fun strip(segment: Strip) {
        val a = segment.start
        val b = segment.end
        val across = Vec3(0.0, 0.0, 0.037)
        val rise = up * 0.033
        fun face(l: Vec3, r: Vec3, u: Vec3) {
            luminous.addAll(listOf(l, r, r + u, l, r + u, l + u))
        }
        face(a - across, b - across, across * 2.0)
        face(a + across, b + across, rise)
        face(b - across, a - across, rise)
        face(a - across, a + across, rise)
        face(b + across, b - across, rise)
    }

    private fun tuft(at: Vec3) {
        for (i in 0 until 14) {
            val angle = i * 2.4
            val out = Vec3(cos(angle), 0.0, sin(angle))
            val across = Vec3(-out.z, 0.0, out.x) * 0.029
            val base = at + out * 0.08
            val tip = at + out * (0.13 + (i % 3) * 0.065) + up * (0.24 + (i % 5) * 0.07)
            blades.addAll(listOf(base - across, base + across, tip, base + across, base - across, tip))
        }
    }

    init {
        for (fixture in fixtures) {
            val p = fixture.mount
            val aim = fixture.aim
            when (fixture.kind) {
                FixtureKind.DOWNLIGHT -> {
                    drum(p, 0.077, -0.024, 0.0)
                    drum(p, 0.061, -0.032, -0.024, true)
                    beams += Beam(p - up * 0.055, aim, 93_000f, 3.35f, 39.0)
                }
                FixtureKind.SCONCE -> {
                    val body = p - aim * 0.065
                    drum(body, 0.083, -0.148, 0.148)
                    for (sign in listOf(-1.0, 1.0)) {
                        val end = body + up * (0.159 * sign)
                        drum(end, 0.065, -0.011, 0.011, true)
                        // The cones themselves are evaluated on exterior receivers in technical.mat.
                    }
                }
                FixtureKind.BOLLARD -> {
                    drum(p, 0.084, 0.0, 0.049)
                    drum(p, 0.061, 0.049, 0.52)
                    drum(p, 0.059, 0.52, 0.605, true)
                    drum(p, 0.074, 0.605, 0.645)
                    beams += Beam(p + up * 0.56 + aim * 0.09, aim, 20_000f, 2.05f, 58.0)
                }
                FixtureKind.UPLIGHT -> {
                    drum(p, 0.105, 0.0, 0.040)
                    drum(p, 0.083, 0.040, 0.052, true)
                    val side = Vec3(aim.z, 0.0, -aim.x).normalized()
                    tuft(p + side * 0.32 + aim * 0.05 - up * 0.05)
                    tuft(p - side * 0.35)
                    beams += Beam(p + up * 0.085, aim, 185_000f, 3.95f, 41.0)
                }
            }
        }
    }
}

/** Uploaded at first nightfall. Toggling light or opening a cutaway only changes scene membership. */
internal class ExteriorFixtures(private val circuit: Circuit, private val fixtures: List<Fixture>, private val strips: List<Strip>) {
    private var colour = LampTint.AMBER
    private var levels = LampLevels()
    private val beams = ArrayList<Beam>()
    private val power get() = levels.power(circuit.garden)

    fun adjust(engine: Engine, next: LampLevels) {
        if (levels == next) return
        val before = power
        levels = next
        if (power == before) return
        tint(engine, colour)
        val lm = engine.lightManager
        for (i in lights.indices) {
            val lamp = lm.getInstance(lights[i])
            lm.setIntensityCandela(lamp, beams[i].candela * power)
            lm.setFalloff(lamp, beams[i].range * next.range(circuit.garden))
        }
    }

    fun tint(engine: Engine, next: LampTint) {
        colour = next
        val multiplier = power * (if (strips.isEmpty()) 3.2f else 2.15f)
        glow = floatArrayOf(next.red * multiplier, next.green * multiplier, next.blue * multiplier)
        if (lit) diffuser?.setEmission(glow)
        val lm = engine.lightManager
        for (id in lights) lm.setColor(lm.getInstance(id), next.red, next.green, next.blue)
    }

    private var diffuser: StaticSurface? = null
    private var glow = FloatArray(3)
    private var lit = false
    private val mesh = ArrayList<StaticSurface>()
    private val lights = ArrayList<Int>()
    var shown = false
        private set

    fun hit(id: Int) = shown && (diffuser?.entity == id || housing?.entity == id)
    private var housing: StaticSurface? = null

    fun show(engine: Engine, scene: Scene, material: Material, on: Boolean, powered: Boolean): Boolean {
        val light = on && powered && power > 0f
        if (shown == on && lit == light) return false
        if (on && mesh.isEmpty()) {
            val geometry = FixtureMesh(fixtures)
            val rgb = floatArrayOf(colour.red, colour.green, colour.blue)
            // The wall receives baked light. Broad, low-power Filament sources also reach
            // projecting details, movable leaves and paving, with no additional shadow maps.
            for ((i, strip) in strips.withIndex()) {
                geometry.strip(strip)
                if (i >= 2) continue
                val front = circuit == Circuit.FRONT_BALCONY || circuit == Circuit.FRONT_GABLE
                val slope = abs(strip.start.y - strip.end.y) > 0.1
                val aim = Vec3(0.0, -1.0, if (front) -0.22 else 0.22).normalized()
                val centre = (strip.start + strip.end) * 0.5
                geometry.beams += Beam(centre + aim * 0.06, aim, if (slope) 29_000f else 41_000f,
                    if (slope) 4.3f else 3.8f, 68.0)
            }
            if (geometry.graphite.isNotEmpty()) {
                housing = staticTriangles(engine, material, geometry.graphite, 0.025f, 0.030f, 0.034f, 0.38f).also(mesh::add)
            }
            tint(engine, colour)
            diffuser = staticTriangles(engine, material, geometry.luminous, 0.25f, 0.23f, 0.20f, 0f).also(mesh::add)
            if (geometry.blades.isNotEmpty())
                mesh += staticTriangles(engine, material, geometry.blades, 0.26f, 0.30f, 0.09f, 0f)
            beams.addAll(geometry.beams)
            for ((p, d, intensity, range, degrees) in beams) {
                val id = EntityManager.get().create()
                val angle = Math.toRadians(degrees).toFloat()
                // Decorative spill belongs to the garden and projecting platforms.
                // The building envelope receives the occlusion-aware baked wash.
                LightManager.Builder(LightManager.Type.SPOT)
                    .lightChannel(0, false).lightChannel(1, true)
                    .position(p.x.toFloat(), p.y.toFloat(), p.z.toFloat())
                    .direction(d.x.toFloat(), d.y.toFloat(), d.z.toFloat())
                    .color(rgb[0], rgb[1], rgb[2])
                    .spotLightCone(angle * 0.49f, angle)
                    .intensityCandela(intensity * power)
                    .falloff(range * levels.range(circuit.garden))
                    .castShadows(false)
                    .build(engine, id)
                lights += id
            }
        }
        if (shown != on) for (surface in mesh) {
            if (on) scene.addEntity(surface.entity) else scene.removeEntity(surface.entity)
        }
        if (lit != light) {
            diffuser?.setEmission(if (light) glow else null)
            for (id in lights) {
                if (light) scene.addEntity(id) else scene.removeEntity(id)
            }
            lit = light
        }
        shown = on
        return true
    }

    fun destroy(engine: Engine, scene: Scene) {
        for (surface in mesh) {
            if (shown) scene.removeEntity(surface.entity)
            surface.destroy(engine)
        }
        for (id in lights) {
            if (lit) scene.removeEntity(id)
            engine.lightManager.destroy(id)
            EntityManager.get().destroy(id)
        }
        mesh.clear()
        lights.clear()
        beams.clear()
        housing = null
        diffuser = null
        lit = false
        shown = false
    }
}
