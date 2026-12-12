package com.buildplan.preview

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.WallServices
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.ScenePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WallServicesTest {
    @Test fun `showcase floor cutaways have repeatable cap runs at the wall elevation`() {
        val scene = TestScenes.scene("lucernie-v3630")
        val runs = WallServices.of(scene)
        assertEquals(scene.levels.map { it.id }.toSet(), runs.keys)
        assertEquals(runs, WallServices.of(scene))
        for ((level, walls) in runs) {
            val hosts = scene.objects.filter { it.kind == "wall" && it.levelId == level }
            assertTrue(walls.size <= 6 && walls.size * 2 < hosts.size)
            assertTrue(walls.any { it.pipe } && walls.any { !it.pipe })
            for (i in walls.indices) for (other in walls.drop(i + 1)) {
                val d = walls[i].start - other.start
                assertTrue(kotlin.math.hypot(d.x, d.z) >= 1.6)
            }
            val shapes = com.buildplan.preview.render.serviceGeometry(walls)
            assertEquals(5, shapes.size)
            for (triangles in shapes.values) {
                for ((a, b, c) in triangles.chunked(3)) assertTrue(((b - a) cross (c - a)).length > 1e-10)
            }
            assertTrue(walls.all { run -> hosts.any { wall ->
                listOf(run.start).all { p ->
                    p.y in (wall.bounds.min.y - 0.001)..(wall.bounds.max.y + 0.001) &&
                        p.x in (wall.bounds.min.x - 0.001)..(wall.bounds.max.x + 0.001) &&
                        p.z in (wall.bounds.min.z - 0.001)..(wall.bounds.max.z + 0.001)
                }
            } })
            assertTrue(walls.all { it.end.y - it.start.y in 0.19..0.36 })
            assertTrue(walls.all { kotlin.math.hypot(it.end.x - it.start.x, it.end.z - it.start.z) < 0.036 })
        }
    }

    @Test fun `disconnected caps leave an opening empty and a vertical face gets no service`() {
        val scene = TestScenes.marcowki
        val positions = floatArrayOf(0f,2f,0f, 2f,2f,0.2f, 2f,2f,0f,
            3f,2f,0f, 5f,2f,0.2f, 5f,2f,0f)
        fun withWall(vertices: FloatArray): ModelScene {
            val part = ScenePart(GeometryPart.WALL, "WALL", null, 0, vertices.size / 3)
            val wall = SceneObject("wall", "wall", "floor", vertices, FloatArray(0), listOf(part),
                Bounds(Vec3.ZERO, Vec3(5.0, 2.0, 0.2)), vertices.size / 9, null)
            return ModelScene(scene.key, scene.title, scene.subtitle, scene.bundle, listOf(wall), scene.levels, scene.bounds, scene.materials)
        }
        val run = WallServices.of(withWall(positions)).getValue("floor").single()
        assertTrue(maxOf(run.start.x, run.end.x) < 2.0 || minOf(run.start.x, run.end.x) > 3.0)
        assertTrue(WallServices.of(withWall(floatArrayOf(0f,0f,0f, 0f,2f,0f, 2f,2f,0f))).isEmpty())
    }
}
