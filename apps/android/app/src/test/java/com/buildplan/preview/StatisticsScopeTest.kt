package com.buildplan.preview

import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.costs.*
import com.buildplan.preview.presentation.Circuit
import com.buildplan.preview.presentation.Garden
import com.buildplan.preview.presentation.Plot
import com.buildplan.preview.presentation.PlotShape
import com.buildplan.preview.presentation.StoreyExposure
import com.buildplan.preview.render.PickOutcome
import com.buildplan.preview.scene.ViewerState
import com.buildplan.preview.scene.Visibility
import com.buildplan.preview.ui.*
import org.junit.Assert.*
import org.junit.Test

/** The statistics' scopes: chosen by touching the house, framed before the panel is drawn, opened without a jump. */
class StatisticsScopeTest {
    private val scene = TestScenes.scene("marcowki-c-v35501")
    private val table = RoomTable.of(TestScenes.index.single { it.key == "marcowki-c-v35501" }.roomTable)
    private val plan = CostPlan.of(FloorPlans.of(scene), table)
    private val choices = CostTargetChoices.of(table, emptyList(), plan)
    private val garden = requireNotNull(Garden.build(scene, Plot.preset(scene.bounds, PlotShape.RECTANGLE)))
    private val yard = Yard(scene, garden)
    private val ground = plan.storeys.minBy { it.levelIndex }
    private val attic = plan.storeys.maxBy { it.levelIndex }

    private fun obj(test: (com.buildplan.preview.scene.SceneObject) -> Boolean) = PickOutcome.Hit(scene.objects.first { it.hasGeometry && test(it) }.id)
    private fun tap(from: StatisticsFocus, picked: PickOutcome, onFloor: PlanPoint? = null, onGround: PlanPoint? = null) =
        StatisticsTouch.scope(from, scene, choices, yard, picked, onFloor, onGround)

    @Test
    fun `from the whole house a wall or the roof is its storey and the lawn is the yard`() {
        val whole = StatisticsFocus()
        assertEquals(StatisticsFocus(ground.levelId), tap(whole, obj { it.kind == "wall" && it.levelId == ground.levelId }))
        assertEquals(StatisticsFocus(attic.levelId), tap(whole, obj { it.kind == "wall" && it.levelId == attic.levelId }))
        assertEquals(StatisticsFocus(attic.levelId), tap(whole, obj { it.id == "roof-main" }))
        val b = scene.bounds
        assertEquals(StatisticsFocus(yard = true), tap(whole, PickOutcome.Empty, onGround = PlanPoint(b.center.x, b.max.z + 2)))
        assertEquals(StatisticsFocus(yard = true), tap(whole, PickOutcome.Gate(1)))
        assertEquals(StatisticsFocus(yard = true), tap(whole, PickOutcome.Light(Circuit.PATH)))
        assertNull("the clouds are nothing", tap(whole, PickOutcome.Empty, onGround = PlanPoint(b.center.x, b.max.z + 400)))
        assertNull("the sky is nothing", tap(whole, PickOutcome.Empty))
    }

    @Test
    fun `inside a storey a floor is the room and a wall is the whole storey again`() {
        val open = StatisticsFocus(ground.levelId)
        val room = plan.regionsOn(ground.levelId).first()
        val at = room.region.labelAt
        val inRoom = StatisticsFocus(ground.levelId, room.id)
        assertEquals(inRoom, tap(open, obj { it.kind == "slab" && it.levelId == ground.levelId }, onFloor = at))
        assertEquals(inRoom, tap(open, PickOutcome.Empty, onFloor = at))
        assertEquals(open, tap(inRoom, obj { it.kind == "wall" && it.levelId == ground.levelId }, onFloor = at))
        assertEquals(StatisticsFocus(yard = true), tap(inRoom, PickOutcome.Empty,
            onFloor = PlanPoint(scene.bounds.center.x, scene.bounds.max.z + 3), onGround = PlanPoint(scene.bounds.center.x, scene.bounds.max.z + 3)))
        // The lower storey stands under an open attic, and answers for itself.
        val upstairs = StatisticsFocus(attic.levelId)
        val lower = obj { it.kind == "wall" && it.levelId == ground.levelId }
        assertEquals(open, tap(upstairs, lower, onFloor = PlanPoint(-40.0, -40.0)))
        val above = plan.regionsOn(attic.levelId).first()
        assertEquals("what shows through a room is the room", StatisticsFocus(attic.levelId, above.id), tap(upstairs, lower, onFloor = above.region.labelAt))
    }

    @Test
    fun `the yard is a scope of its own, counted in the whole and never on a floor`() {
        val focus = StatisticsFocus(yard = true)
        assertEquals(CostTarget.Outside, focus.target(choices))
        assertEquals(StatisticsFocus(), focus.parent())
        assertFalse(focus.whole)
        assertEquals(CostTarget.Outside, focus.preset(choices, CostBook(requireNotNull(com.buildplan.preview.progress.HouseId.of(scene))), Breakdown.CATEGORY, "site_garden")?.target)
    }

    @Test
    fun `opening a storey takes off what is over it and leaves the house it stands on`() {
        val overGround = StoreyCut.liftedOff(scene, ground.levelId)
        val overAttic = StoreyCut.liftedOff(scene, attic.levelId)
        for (o in scene.objects) {
            if (o.levelId == attic.levelId) assertTrue(o.id, o.id in overGround)
            if (o.levelId == ground.levelId && o.kind == "wall") {
                assertFalse(o.id, o.id in overGround)
                assertFalse(o.id, o.id in overAttic)
            }
            if (o.levelId == attic.levelId && Visibility.isRoof(o)) assertTrue(o.id, o.id in overAttic)
            if (o.levelId == attic.levelId && o.kind in setOf("wall", "door", "window", "slab", "room")) assertFalse(o.id, o.id in overAttic)
            if (o.kind == "chimney" || "gable-frame" in o.id) assertTrue(o.id, o.id in overAttic && o.id in overGround)
        }
        assertTrue("a chimney through the open ceiling", overGround.containsAll(scene.objects.filter { it.kind == "chimney" }.map { it.id }))
        assertTrue("the garage's own roof stays under an open attic", "roof-attached-0" in overGround && "roof-attached-0" !in overAttic)
    }

    @Test
    fun `a storey turns round in mid-air without a jump and ends exactly`() {
        val e = StoreyExposure()
        val top = { id: String -> if (id == "roof") 8.0 else 3.0 }
        e.aim(setOf("roof", "wall"), top, 0, false)
        assertTrue(e.running)
        assertTrue("nothing leaves the scene before it is gone from sight", e.gone.isEmpty())
        val roof = e.presence("roof", 400)
        assertTrue(roof in 0.01f..0.99f)
        assertTrue("the highest goes first", roof < e.presence("wall", 400))
        e.aim(emptySet(), top, 400, false)
        assertEquals(roof, e.presence("roof", 400), 1e-6f)
        assertFalse(e.settle(500))
        assertTrue(e.settle(400 + StoreyExposure.DURATION_MS))
        assertFalse(e.running)
        assertEquals(1f, e.presence("roof", 5000))
        e.aim(setOf("roof"), top, 6000, false)
        assertTrue(e.settle(6000 + StoreyExposure.DURATION_MS))
        assertEquals(setOf("roof"), e.gone)
        e.aim(emptySet(), top, 9000, true)
        assertTrue(e.gone.isEmpty() && !e.running)
        assertNull(StoreyExposure.lift(1f))
        for (i in 0..10) assertEquals("nothing flashes", 0f, StoreyExposure.lift(i / 10.5f)!!.glow)
    }

    @Test
    fun `an opened storey keeps the garden and the lamps, a house being built does not have them yet`() {
        assertFalse(ViewerState().underConstruction)
        assertTrue(ViewerState(construction = emptySet()).underConstruction)
        assertFalse(ViewerState(construction = emptySet(), cutaway = true).underConstruction)
    }

    @Test
    fun `the ring stays on the front lawn, clear of the house and the fence`() {
        val lawn = yard.frontLawnM
        for (pie in listOf(StatisticsFocus().pie(scene, choices, yard), StatisticsFocus(yard = true).pie(scene, choices, yard))) {
            assertTrue(pie.center.z - pie.radius > scene.bounds.max.z)
            assertTrue(pie.center.z + pie.radius < scene.bounds.max.z + lawn)
            assertTrue(yard.contains(PlanPoint(pie.center.x, pie.center.z)))
            // On the ground as it lies: level, over the highest trace of unevenness under it (1423).
            assertTrue("${pie.center.y - yard.groundY}", pie.center.y - yard.groundY in 0.0..0.05)
        }
        assertTrue(SpendingPiePosition.beside(scene.bounds, 3.0).radius <= 0.9 + 1e-9)
    }

    @Test
    fun `the panel stands on the amount's foot and the free space above it is known from the window alone`() {
        for ((w, h, side) in listOf(Triple(1440f, 3120f, false), Triple(1080f, 2340f, false), Triple(720f, 1280f, false), Triple(2340f, 1080f, true))) {
            for (font in listOf(1f, 1.3f)) {
                val d = w.coerceAtMost(h) / 400f
                val chrome = ContentInsets(top = 100, bottom = 60)
                val f = StatisticsFrame.of(w, h, chrome, 12 * d, 8 * d, 440 * d, side, d, font)
                assertEquals(h - 60 - 12 * d, f.panel.bottom, 0.5f)
                assertTrue(f.panel.top >= 100 && f.panel.left >= 0 && f.panel.right <= w)
                if (side) assertTrue(f.insets.left >= f.panel.right && f.insets.bottom == 60)
                else {
                    assertTrue(h - f.insets.bottom <= f.panel.top)
                    assertTrue("the camera frames no less than half the window", f.insets.bottom <= h / 2 + 1)
                }
            }
        }
        val from = androidx.compose.ui.geometry.Rect(10f, 900f, 300f, 980f)
        val to = androidx.compose.ui.geometry.Rect(8f, 500f, 302f, 980f)
        assertEquals(from, StatisticsLink.travel(from, to, 0f))
        assertEquals(to, StatisticsLink.travel(from, to, 1f))
        assertEquals("only upwards", 980f, StatisticsLink.travel(from, to, 0.4f).bottom, 0f)
    }

    @Test
    fun `in every scope the whole ring lies in the free space over the panel`() {
        val camera = com.buildplan.preview.camera.OrbitCamera(scene.bounds)
        val scopes = listOf(StatisticsFocus(), StatisticsFocus(yard = true)) + plan.storeys.flatMap { s ->
            listOf(StatisticsFocus(s.levelId)) + plan.regionsOn(s.levelId).map { StatisticsFocus(s.levelId, it.id) }
        }
        // The emulator, a Galaxy S25 Ultra at its two resolutions, each with three-button navigation.
        for ((w, h, d) in listOf(Triple(720, 1600, 1.75f), Triple(1440, 3120, 3.75f), Triple(1080, 2340, 2.8125f))) {
            val chrome = ContentInsets(top = (32 * d).toInt(), bottom = (48 * d).toInt())
            for (font in listOf(1f, 1.3f)) {
                val f = StatisticsFrame.of(w.toFloat(), h.toFloat(), chrome, 12 * d, 8 * d, 440 * d, false, d, font)
                for (focus in scopes) {
                    val shot = focus.shot(scene, choices, yard)
                    val span = com.buildplan.preview.camera.ContentFrame.fitSpan(w, h, f.insets)
                    val pose = camera.frameBox(camera.home(), shot.frame, shot.yawDeg, shot.pitchDeg, span, shot.margin)
                    val projection = com.buildplan.preview.camera.SceneProjection(camera, pose, w, h, f.insets)
                    val pie = focus.pie(scene, choices, yard)
                    for (i in 0 until 24) {
                        val p = requireNotNull(projection.project(pie.at(i * Math.PI / 12)))
                        assertTrue("$focus $w font $font: ${p.y} over ${f.panel.top}", p.y in f.insets.top.toFloat()..f.panel.top && p.x in 0f..w.toFloat())
                    }
                }
            }
        }
    }
}
