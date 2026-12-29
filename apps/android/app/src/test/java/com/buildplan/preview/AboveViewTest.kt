package com.buildplan.preview

import com.buildplan.preview.camera.ContentFrame
import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.camera.OrbitCamera
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.ui.StoreyCut
import com.buildplan.preview.ui.edit.Over
import com.buildplan.preview.ui.edit.Tops
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The camera over the open storey of every shipped house, as a Galaxy S25 Ultra has it. */
class AboveViewTest {
    private val w = 1440; private val h = 3120; private val d = 3.75f
    private val insets = ContentInsets(top = (150 * d).toInt(), bottom = (270 * d).toInt())

    @Test fun `every storey stands whole in the free place, and a finger comes back to what it touched`() {
        val repository = com.buildplan.preview.scene.SceneRepository(com.buildplan.preview.scene.BundledScenes(TestScenes::text))
        for (entry in repository.entries().filter { it.key in TestScenes.houses }) {
            val scene = (repository.open(entry) as com.buildplan.preview.scene.SceneLoadResult.Ok).scene
            val camera = OrbitCamera(scene.bounds)
            val span = ContentFrame.fitSpan(w, h, insets)
            var before: Double? = null
            for (level in scene.levels) {
                val box = StoreyCut.footprint(scene, level.elevation)
                val pose = camera.overStorey(camera.home(), box, span)
                assertTrue("${scene.title}: the same picture of every storey", before == null || abs(before!! - pose.distance) < 0.01)
                before = pose.distance
                val over = Over(SceneProjection(camera, pose, w, h, insets))
                val seen = box.corners().map { requireNotNull(over.at(it)) }
                assertTrue("${scene.title} ${level.id}: $seen", seen.all { it.x in 0f..w.toFloat() && it.y in insets.top.toFloat()..(h - insets.bottom).toFloat() })
                assertTrue("${scene.title}: it fills the width or the height", seen.maxOf { it.x } - seen.minOf { it.x } > w * 0.7f || seen.maxOf { it.y } - seen.minOf { it.y } > (h - insets.top - insets.bottom) * 0.7f)
                // Cut as the renderer cuts it: at the next floor, or at the ceiling once the roof is off.
                val off = StoreyCut.liftedOff(scene, level.id)
                val tops = Tops(scene, level.id) { id -> scene.objectById(id)?.let { o -> (if (scene.levels.size > 1 && level.id == scene.groundLevelId) o.storey?.at else null) ?: o.standing?.takeIf { it.roofId in off }?.at } }
                println("${scene.title} ${level.id}: " + scene.objects.filter { it.kind == "wall" && it.levelId == level.id && it.hasGeometry }.groupingBy { "%.2f".format(tops.of(it.id) - level.elevation) }.eachCount().toSortedMap() + " from ${"%.0f".format(pose.distance)} m")
                val p = Vec3(box.center.x + 1, tops.usual, box.center.z - 2)
                val back = over.on(over.at(p)!!, tops.usual)!!
                assertTrue((back - p).length < 0.01)
                // To the right is to the right, and the front of the house is at the foot.
                assertTrue(over.at(p + Vec3(1.0, 0.0, 0.0))!!.x > over.at(p)!!.x && over.at(p + Vec3(0.0, 0.0, 1.0))!!.y > over.at(p)!!.y)
                // A wall's top and its foot are nearly one place, so its floor is seen on both sides of it.
                val foot = over.at(Vec3(p.x, level.elevation, p.z))!! - over.at(p)!!
                val lean = foot.getDistance() / over.scale(p) / (tops.usual - level.elevation)
                assertTrue("${scene.title}: a wall leans by $lean of its height", lean < 0.2)
            }
        }
    }
}
