package com.buildplan.preview

import com.buildplan.preview.presentation.RoofCover
import com.buildplan.preview.scene.Visibility
import com.buildplan.preview.scene.VisibilityMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stage H7: a dormer is ONE insert of the ONE roof. The synthetic fixture `h7-dormer-one-roof` is a 10 × 8 m storey
 * under a 40° gable restated as its two planes, with a gable dormer cut in the front slope (the analysis service's
 * ADD_DORMER path, compiled and bundled by the current code).
 */
class DormerRoofTest {

    private val scene = TestScenes.fixture("h7-dormer-one-roof")

    @Test
    fun `the dormer's own roof is the roof's - one roof object, its planes covered with the rest`() {
        val roofs = scene.objects.filter { it.kind == "roof" }
        assertEquals(listOf("roof"), roofs.map { it.id })
        val batches = RoofCover.of(scene)
        assertEquals("one batch for the one roof", listOf("roof"), batches.map { it.objectId })
        // two slopes and the dormer's two planes
        assertEquals(4, batches.single().planeCount)
        assertTrue(batches.single().tileCount > 0)
    }

    @Test
    fun `Bez dachu takes the dormer with the roof - its front, cheeks, opening and window go, the storey stays`() {
        val all = Visibility.visibleObjectIds(scene, VisibilityMode.ALL)
        val off = Visibility.visibleObjectIds(scene, VisibilityMode.ROOF_OFF)
        for (id in listOf("dormer-a-front", "dormer-a-cheek-l", "dormer-a-cheek-r", "dormer-a-window", "dormer-a-cut", "roof")) {
            assertTrue("$id is drawn with the roof on", id in all)
            assertFalse("$id goes with the roof", id in off)
        }
        for (id in listOf("g-w0", "g-w1", "g-w2", "g-w3")) assertTrue("$id is the storey's, not the roof's", id in off)
    }
}
