package com.buildplan.preview.render

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.ExteriorLighting
import com.buildplan.preview.presentation.Fixture
import com.buildplan.preview.presentation.FixtureKind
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
                    beams += Beam(p - up * 0.055, aim, 74_000f, 3.35f, 39.0)
                }
                FixtureKind.SCONCE -> {
                    val body = p - aim * 0.065
                    drum(body, 0.083, -0.148, 0.148)
                    for (sign in listOf(-1.0, 1.0)) {
                        val end = body + up * (0.159 * sign)
                        drum(end, 0.065, -0.011, 0.011, true)
                        beams += Beam(end - aim * 0.07, (up * sign + aim * 0.28).normalized(),
                            34_000f, 1.82f, 23.0)
                    }
                }
                FixtureKind.BOLLARD -> {
                    drum(p, 0.084, 0.0, 0.049)
                    drum(p, 0.061, 0.049, 0.52)
                    drum(p, 0.059, 0.52, 0.605, true)
                    drum(p, 0.074, 0.605, 0.645)
                    beams += Beam(p + up * 0.56 + aim * 0.09, aim, 16_000f, 2.05f, 58.0)
                }
                FixtureKind.UPLIGHT -> {
                    drum(p, 0.105, 0.0, 0.040)
                    drum(p, 0.083, 0.040, 0.052, true)
                    val side = Vec3(aim.z, 0.0, -aim.x).normalized()
                    tuft(p + side * 0.32 + aim * 0.05 - up * 0.05)
                    tuft(p - side * 0.35)
                    beams += Beam(p + up * 0.085, aim, 158_000f, 3.95f, 41.0)
                }
            }
        }
    }
}

/** Uploaded at first nightfall. Toggling light or opening a cutaway only changes scene membership. */
internal class ExteriorFixtures(private val fixtures: List<Fixture>) {
    private val mesh = ArrayList<StaticSurface>()
    private val lights = ArrayList<Int>()
    private var shown = false

    fun show(engine: Engine, scene: Scene, material: Material, on: Boolean): Boolean {
        if (shown == on || fixtures.isEmpty()) return false
        if (on && mesh.isEmpty()) {
            val geometry = FixtureMesh(fixtures)
            val rgb = Colors.cct(ExteriorLighting.KELVIN)
            mesh += staticTriangles(engine, material, geometry.graphite, 0.025f, 0.030f, 0.034f, 0.38f)
            mesh += staticTriangles(engine, material, geometry.luminous, 0.73f, 0.55f, 0.34f, 0f,
                FloatArray(3) { rgb[it] * 2.8f })
            if (geometry.blades.isNotEmpty())
                mesh += staticTriangles(engine, material, geometry.blades, 0.26f, 0.30f, 0.09f, 0f)
            for ((p, d, intensity, range, degrees) in geometry.beams) {
                val id = EntityManager.get().create()
                val angle = Math.toRadians(degrees).toFloat()
                LightManager.Builder(LightManager.Type.SPOT)
                    .position(p.x.toFloat(), p.y.toFloat(), p.z.toFloat())
                    .direction(d.x.toFloat(), d.y.toFloat(), d.z.toFloat())
                    .color(rgb[0], rgb[1], rgb[2])
                    .spotLightCone(angle * 0.49f, angle)
                    .intensityCandela(intensity)
                    .falloff(range)
                    .castShadows(false)
                    .build(engine, id)
                lights += id
            }
        }
        fun toggle(id: Int) {
            if (on) scene.addEntity(id) else scene.removeEntity(id)
        }
        for (surface in mesh) toggle(surface.entity)
        for (id in lights) toggle(id)
        shown = on
        return true
    }

    fun destroy(engine: Engine, scene: Scene) {
        for (surface in mesh) {
            if (shown) scene.removeEntity(surface.entity)
            surface.destroy(engine)
        }
        for (id in lights) {
            if (shown) scene.removeEntity(id)
            engine.lightManager.destroy(id)
            EntityManager.get().destroy(id)
        }
        mesh.clear()
        lights.clear()
        shown = false
    }
}
