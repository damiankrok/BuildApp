package com.buildplan.preview

import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.IdlingPolicies
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.MowerRoute
import com.buildplan.preview.presentation.SceneryMotion
import com.buildplan.preview.camera.OrbitPose
import com.buildplan.preview.edit.EditorPatience
import com.buildplan.preview.edit.EditorStatus
import com.buildplan.preview.progress.BuildEvidence
import com.buildplan.preview.progress.BuildPhase
import com.buildplan.preview.progress.FacadeFinish
import com.buildplan.preview.ui.PreviewViewModel
import com.buildplan.preview.ui.edit.EditPage
import com.buildplan.preview.ui.edit.EditSession
import com.buildplan.preview.ui.edit.EditTab
import com.buildplan.preview.ui.edit.point
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What 1433 looks like: the world round the island, the lawn, the sheets of a finished house, the house taken in hand part
 * by part, the stages of the ground. The pictures are the evidence. One start serves them all: on an emulator that draws on
 * its processor the house alone takes minutes to come.
 */
@RunWith(AndroidJUnit4::class)
class LookTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val evidence = Evidence(compose, "ui-evidence", "look", SLOW_MS)
    private var home: OrbitPose? = null
    private val failed = ArrayList<String>()
    private lateinit var scenario: ActivityScenario<MainActivity>
    private lateinit var preview: PreviewViewModel

    @After fun tearDown() { evidence.writeManifest(); if (::scenario.isInitialized) scenario.close() }

    /** `-e parts edit,stages` asks for these alone. One part that fails does not take the others with it. */
    private fun part(name: String, what: () -> Unit) {
        val asked = InstrumentationRegistry.getArguments().getString("parts")?.split(',')
        if (asked != null && name !in asked) return
        try { what() } catch (e: Throwable) {
            failed += "$name: ${e.message}"
            runCatching { evidence.capture("failed-$name") }
            // The next part starts from the house as it is looked at.
            compose.runOnIdle { if (preview.houseEditing) preview.endHouseEdit() }
        }
    }

    private fun mower(): MowerRoute? = preview.garden?.scenery?.items?.firstNotNullOfOrNull { (it.motion as? SceneryMotion.Mow)?.way?.route }

    /** A house at rest draws nothing new: a hair of camera asks for the next frame. */
    private fun settle(frames: Int = 3) {
        val d = preview.renderDiagnostics!!
        val target = d.framesRendered.get() + frames
        var way = 0.01
        compose.waitUntil(SLOW_MS) { compose.runOnUiThread { preview.orbit(way, 0.0) }; way = -way; Thread.sleep(200); d.framesRendered.get() >= target }
    }

    private fun look(name: String, yaw: Double, pitch: Double, near: Double) {
        compose.runOnIdle { preview.run { orbit(yaw - pose.yawDeg, pitch - pose.pitchDeg); zoom(home!!.distance * near / pose.distance) } }
        settle()
        evidence.capture(name)
    }

    @Test
    fun everythingNew() {
        IdlingPolicies.setMasterPolicyTimeout(SLOW_MS, TimeUnit.MILLISECONDS)
        IdlingPolicies.setIdlingResourceTimeout(SLOW_MS, TimeUnit.MILLISECONDS)
        EditorPatience.usual = EditorPatience(300_000, 600_000, 600_000, 400_000)
        evidence.forgetOpenHouse()
        evidence.forgetEdits()
        scenario = ActivityScenario.launch(Intent(evidence.app, MainActivity::class.java))
        preview = evidence.preview(scenario)
        val progress = evidence.progress(scenario)
        compose.waitUntil(SLOW_MS) { preview.scene != null && preview.loadPercent >= 100 }
        compose.waitUntil(SLOW_MS) { preview.renderDiagnostics?.ready == true }
        settle()
        evidence.capture("00-first")
        compose.runOnIdle { preview.stepsSeen = true; home = preview.pose }

        part("world") {
            compose.runOnIdle { progress.previewPaid(BuildEvidence(BuildPhase.JOINERY, facade = FacadeFinish.DONE, lawn = true, fence = true, levelled = true, mower = true)) }
            compose.waitUntil(SLOW_MS) { preview.viewer.build?.mower == true }
            look("20-home", 28.0, 22.0, 1.0)
            look("21-lawn", 28.0, 14.0, 0.55)
            look("22-above", 28.0, 58.0, 1.0)
            // The mower on its plate, from in front of it.
            compose.waitUntil(SLOW_MS) { mower() != null }
            val dock = mower()!!.dock
            var right = 0.0; var up = 0.0
            compose.runOnIdle { preview.run {
                orbit(dock.yawDeg + 25.0 - pose.yawDeg, 24.0 - pose.pitchDeg)
                zoom(9.0 / pose.distance)
                val b = camera.basis(pose); val from = pose.target
                pan(-100.0, 0.0)
                val metres = ((pose.target - from) dot b.right) / 100
                val away = Vec3(dock.x, garden!!.scenery!!.groundY, dock.z) - from
                right = (away dot b.right) / metres; up = (away dot b.up) / metres
                pan(100.0 - right, up)
            } }
            settle()
            evidence.capture("24-mower")
            compose.runOnIdle { preview.pan(right, -up) }
            for (yaw in listOf(0, 90, 180, 270)) look("23-far-$yaw", yaw.toDouble(), 5.0, 1.35)
        }
        // 1435: the lawn from where its blades once lay in flat patches: low over it, and close.
        // 1440: a wall from near, in the finished house and while its inside is still bare blocks: no line may stand in it.
        part("walls") {
            look("29-wall-done", 20.0, 6.0, 0.45)
            compose.runOnIdle { progress.previewPaid(BuildEvidence(BuildPhase.JOINERY, facade = FacadeFinish.DONE, lawn = true, fence = true, levelled = true, mower = false)) }
            compose.waitUntil(SLOW_MS) { preview.viewer.build?.lawn == true }
            look("29-wall-site", 20.0, 6.0, 0.45)
        }
        part("lawn") {
            compose.runOnIdle { progress.previewPaid(BuildEvidence(BuildPhase.JOINERY, facade = FacadeFinish.DONE, lawn = true, fence = true, levelled = true, mower = true)) }
            compose.waitUntil(SLOW_MS) { preview.viewer.build?.lawn == true }
            look("25-lawn-low", 20.0, 6.0, 0.45)
            look("26-lawn-close", 55.0, 28.0, 0.3)
            look("27-lawn-above", 20.0, 70.0, 0.6)
            look("28-lawn-whole", 70.0, 84.0, 1.5)
        }
        compose.runOnIdle { progress.returnToNow() }
        part("stages") {
            for ((name, stage) in listOf(
                "10-rough" to BuildEvidence(BuildPhase.SITE),
                "11-footings" to BuildEvidence(BuildPhase.FOOTINGS),
                "12-floor" to BuildEvidence(BuildPhase.FLOOR_SLAB),
                "13-roof-slab" to BuildEvidence(BuildPhase.ROOF_SLAB),
                "14-levelled" to BuildEvidence(BuildPhase.JOINERY, facade = FacadeFinish.DONE, levelled = true),
            )) {
                compose.runOnIdle { progress.previewPaid(stage) }
                compose.waitUntil(SLOW_MS) { preview.viewer.build?.let { it.structure == stage.structure && (it.levelled || !stage.levelled) } == true }
                look(name, 28.0, 32.0, 0.9)
            }
        }
        compose.runOnIdle { progress.returnToNow() }
        part("sheets") {
            val care = evidence.care(scenario)
            compose.runOnIdle { care.open = true }
            evidence.capture("30-care")
            compose.runOnIdle { care.open = false }
            val costs = evidence.costs(scenario)
            compose.runOnIdle { costs.startNew() }
            evidence.capture("31-bill")
            compose.runOnIdle { costs.closeDraft() }
        }
        part("care") { care() }
        part("facade") { facade() }
        part("flow") { flow() }
        part("ways") { ways() }
        part("corner") {
            look("96-garage-corner", 55.0, 16.0, 0.5)
            look("96-garage-side", 90.0, 10.0, 0.6)
        }
        part("beam") { beam() }
        part("edit") { edit() }
        part("paper") { paper() }
        part("gizmo") { foot(whole = true) }
        part("foot") { foot(whole = false) }
        part("pair") { look("59-rear", 205.0, 14.0, 0.7); pair() }
        part("photo") { photo() }
        part("plot") { plot() }
        part("materials") { materials() }
        assertTrue(failed.joinToString("; "), failed.isEmpty())
    }

    /** 1435: what is looked after, in the glass of the cost card, and what the chimney's own panel says of it. */
    private fun care() {
        val care = evidence.care(scenario)
        compose.runOnIdle { care.open() }
        evidence.drawn(scenario, "60-care")
        compose.runOnIdle { care.writeNew(warranty = true, name = "Komin") }
        evidence.drawn(scenario, "61-care-warranty")
        compose.runOnIdle { care.leave(); care.open = false }
        val chimney = preview.scene!!.objects.first { it.kind == "chimney" }.id
        compose.runOnIdle { preview.openElement(chimney, null, System.currentTimeMillis()) }
        evidence.drawn(scenario, "62-chimney")
        compose.runOnIdle { preview.clearSelection() }
    }

    /** 1435: a wall is one surface: a coat over all of it, a part set off in it, the balcony drawn out, and the lawn under it all. */
    private fun facade() {
        compose.runOnIdle { preview.editFlat = false; preview.beginHouseEdit() }
        compose.waitUntil(SLOW_MS) { preview.houseEdit?.session?.status is EditorStatus.Ready }
        val session: EditSession = preview.houseEdit!!.session
        fun take(id: String) {
            compose.runOnIdle { session.choose(id) }
            compose.waitUntil(SLOW_MS) { session.sheet?.target == id }
        }
        fun done(what: () -> Unit) {
            val before = session.state?.editCount
            compose.runOnIdle(what)
            compose.waitUntil(SLOW_MS) { !session.working && session.state?.editCount != before }
            settle()
        }
        surfaces(session)
        val scene = preview.scene!!
        // The garage's front with its pillar, and the long side of the house.
        val front = scene.objects.filter { it.kind == "wall" && it.levelId == scene.groundLevelId && it.bounds.size.z < 1.0 && it.bounds.size.x > 2.0 }.maxBy { it.bounds.max.z }.id
        val flank = scene.objects.filter { it.kind == "wall" && it.levelId == scene.groundLevelId && it.bounds.size.x < 1.0 && it.bounds.size.z > 3.0 }.maxBy { it.bounds.max.x }.id
        take(front); done { session.set("finish", JsonPrimitive("STONE")) }
        take(flank); done { session.set("finish", JsonPrimitive("BRICK")) }
        look("70-one-surface", 38.0, 12.0, 0.75)
        look("71-flank", 88.0, 8.0, 0.55)
        done { session.setOff("RECT") }
        evidence.drawn(scenario, "72-part")
        look("73-part", 80.0, 10.0, 0.6)
        val balcony = scene.objects.first { it.kind == "balcony" }.id
        take(balcony)
        val out = session.sheet!!.handles.first { it.shape == "MOVE" }.axes.first { it.param.startsWith("edge") }
        val now = session.sheet!!.params.first { it.key == out.param }.value!!.content.toDouble()
        look("74-balcony", 24.0, 14.0, 0.7)
        done { session.set(out.param, JsonPrimitive(now + 0.8)) }
        evidence.capture("75-balcony-out")
        compose.runOnIdle { session.reset() }
        compose.waitUntil(SLOW_MS) { !session.working && session.state?.editCount == 0 }
        compose.runOnIdle { preview.endHouseEdit() }
    }

    /** 1436: a finger on a pillar, on the band over the garage, on the balcony's front has the one wall they all are; a roof gets a real covering. */
    private fun surfaces(session: EditSession) {
        val scene = preview.scene!!
        val flat = scene.objects.first { o -> o.parts.any { it.part == com.buildplan.preview.scene.GeometryPart.ROOF_TRIM } }
        val band = flat.parts.filter { it.part == com.buildplan.preview.scene.GeometryPart.ROOF_TRIM }.flatMap { p -> (p.first until p.first + p.count).map { Vec3(flat.positions[it * 3].toDouble(), flat.positions[it * 3 + 1].toDouble(), flat.positions[it * 3 + 2].toDouble()) } }
            .fold(com.buildplan.preview.math.Bounds.EMPTY) { b, v -> b.union(com.buildplan.preview.math.Bounds.around(v)) }
        compose.runOnIdle { session.paintHouse(true) }
        fun finger(name: String, id: String, at: Vec3) {
            compose.runOnIdle {
                val p = preview.statisticsProjection(preview.viewportWidthPx, preview.viewportHeightPx).project(at)!!
                preview.houseEdit!!.tap(p.x, p.y, com.buildplan.preview.render.PickOutcome.Hit(id), 20f)
            }
            compose.waitUntil(SLOW_MS) { session.sheet?.outline?.isNotEmpty() == true }
            Thread.sleep(2_000)
            settle()
            evidence.capture(name)
            val s = session.sheet
            android.util.Log.i("LookTest", "$name: ${s?.target} ${s?.kind} loops ${s?.outline?.size}")
        }
        look("76-before", 24.0, 12.0, 0.7)
        finger("76-band", flat.id, Vec3((band.min.x + band.max.x) / 2, (band.min.y + band.max.y) / 2, band.max.z))
        look("77-before", 88.0, 8.0, 0.6)
        finger("77-flank", flat.id, Vec3(band.max.x, (band.min.y + band.max.y) / 2, (band.min.z + band.max.z) / 2))
        val roof = scene.objects.filter { o -> o.parts.any { it.part == com.buildplan.preview.scene.GeometryPart.ROOF || it.part == com.buildplan.preview.scene.GeometryPart.ROOF_PLANE } }.maxBy { it.bounds.max.y }.id
        fun laid(id: String, finish: String, colour: String?) {
            for ((key, value) in listOfNotNull(colour?.let { "colour" to it }, "finish" to finish)) {
                val before = session.state?.editCount
                compose.runOnIdle { session.set(key, JsonPrimitive(value)) }
                compose.waitUntil(SLOW_MS) { !session.working && session.state?.editCount != before }
            }
        }
        look("78-before", 40.0, 28.0, 0.6)
        for ((finish, colour) in listOf("METAL" to "#26282b", "STANDING_SEAM" to null, "TILE_PROFILED" to "#8a4a35", "TILE_FLAT" to null, "MEMBRANE" to null)) {
            compose.runOnIdle { session.choose(roof) }
            compose.waitUntil(SLOW_MS) { session.sheet?.target == roof }
            laid(roof, finish, colour)
            evidence.capture("78-${finish.lowercase()}-laying")
            Thread.sleep(6_000)
            settle(6)
            evidence.capture("79-${finish.lowercase()}")
        }
        compose.runOnIdle { session.choose(flat.id) }
        compose.waitUntil(SLOW_MS) { session.sheet?.target == flat.id }
        laid(flat.id, "STANDING_SEAM", null)
        Thread.sleep(6_000)
        settle(6)
        evidence.drawn(scenario, "79-flat")
        compose.runOnIdle { session.reset() }
        compose.waitUntil(SLOW_MS) { !session.working && session.state?.editCount == 0 }
        compose.runOnIdle { session.paintHouse(false) }
    }

    /** 1437: the house on its way from one shape to the next, held still in the middle of it. */
    private fun flow() {
        compose.runOnIdle { preview.editFlat = false; preview.beginHouseEdit() }
        compose.waitUntil(SLOW_MS) { preview.houseEdit?.session?.status is EditorStatus.Ready }
        val session: EditSession = preview.houseEdit!!.session
        val scene = preview.scene!!
        fun take(id: String) {
            compose.runOnIdle { session.choose(id) }
            compose.waitUntil(SLOW_MS) { session.sheet?.target == id }
        }
        /** Let go for a few frames at [pace], stopped there and seen as [name]: how fast the device is makes no difference. */
        fun held(name: String, id: String, pace: Double, after: Double = 1.0) {
            // Never `runOnIdle` here: it waits for the very movement this is about to be over.
            fun say(where: String) = compose.runOnUiThread {
                android.util.Log.i("LookTest", "$name $where: $id is seen in ${preview.seenIn(id)} and belongs in ${preview.scene?.objectById(id)?.bounds}")
            }
            settle(1)
            say("before")
            compose.runOnUiThread { preview.flowPace = pace }
            settle(4)
            compose.runOnUiThread { preview.flowPace = 0.0 }
            say("on its way")
            settle(1)
            evidence.capture(name, still = false)
            compose.runOnUiThread { preview.flowPace = after }
        }
        fun done(what: () -> Unit) {
            val stands = preview.scene
            compose.runOnIdle { what() }
            compose.waitUntil(SLOW_MS) { !session.working && preview.scene !== stands }
        }
        /** [what] is done, and seen as [name] a little way on: the house alone moves, on a device that asks for no motion. */
        fun onTheWay(name: String, id: String, pace: Double, after: Double = 1.0, what: () -> Unit) {
            done { preview.flowPace = 0.0; what() }
            held(name, id, pace, after)
        }
        val flank = scene.objects.filter { it.kind == "wall" && it.levelId == scene.groundLevelId && it.bounds.size.x < 1.0 && it.bounds.size.z > 3.0 }.maxBy { it.bounds.max.x }
        val balcony = scene.objects.first { it.kind == "balcony" }
        look("83-before", 60.0, 14.0, 0.7)
        take(flank.id)
        onTheWay("83-paint-way", flank.id, 0.1, after = 0.0) { session.set("colour", JsonPrimitive("#d9a441")) }
        held("83-paint-on", flank.id, 0.1)
        settle(8)
        evidence.capture("83-paint-there")
        look("80-before", 32.0, 14.0, 0.55)
        take(balcony.id)
        val out = session.sheet!!.handles.first { it.shape == "MOVE" }.axes.first { it.param.startsWith("edge") }
        val now = session.sheet!!.params.first { it.key == out.param }.value!!.content.toDouble()
        done { session.set(out.param, JsonPrimitive(now + 1.2)) }
        onTheWay("82-undo-way", balcony.id, 0.35) { session.undo() }
        // A window goes: it shrinks in its opening before the wall closes.
        val window = scene.objects.filter { it.kind == "window" && it.levelId == scene.groundLevelId }.maxBy { it.bounds.max.x + it.bounds.max.z }
        val c = window.bounds.center
        android.util.Log.i("LookTest", "window ${window.id} at $c")
        take(window.id)
        compose.runOnIdle { preview.flowPace = 0.0; session.removeNow(window.id) }
        held("84-window-goes", window.id, 0.25)
        compose.waitUntil(SLOW_MS) { !session.working && preview.scene!!.objectById(window.id) == null }
        onTheWay("85-window-back-way", window.id, 0.35) { session.undo() }
        settle(8)
        evidence.capture("85-window-back-there")
        compose.runOnIdle { session.reset() }
        compose.waitUntil(SLOW_MS) { !session.working && session.state?.editCount == 0 }
        compose.runOnIdle { preview.endHouseEdit() }
    }

    /** 1438: a balcony with sides of its own and turned, a chimney turned, a partition leant. */
    private fun ways() {
        compose.runOnIdle { preview.editFlat = false; preview.beginHouseEdit() }
        compose.waitUntil(SLOW_MS) { preview.houseEdit?.session?.status is EditorStatus.Ready }
        val session: EditSession = preview.houseEdit!!.session
        val scene = preview.scene!!
        fun take(id: String) {
            compose.runOnIdle { session.choose(id) }
            compose.waitUntil(SLOW_MS) { session.sheet?.target == id }
        }
        fun done(what: () -> Unit) {
            val stands = preview.scene
            compose.runOnIdle { what() }
            compose.waitUntil(SLOW_MS) { !session.working && preview.scene !== stands }
            settle(4)
            android.util.Log.i("LookTest", "${session.sheet?.target}: ${session.sheet?.params?.filter { it.value != null }?.joinToString { "${it.key}=${it.value}" }}")
        }
        val balcony = scene.objects.first { it.kind == "balcony" }
        look("91-before", 32.0, 24.0, 0.55)
        take(balcony.id)
        val out = session.sheet!!.handles.first { it.shape == "MOVE" }.axes.first { it.param.startsWith("edge") }
        val now = session.sheet!!.params.first { it.key == out.param }.value!!.content.toDouble()
        done { session.set(out.param, JsonPrimitive(now + 1.6)) }
        done { session.set("rotation", JsonPrimitive(12.0)) }
        compose.runOnIdle { session.open(EditTab.TURN) }
        evidence.capture("91-balcony-turned")
        compose.runOnIdle { session.open(EditTab.SHAPE) }
        evidence.capture("92-balcony-shape")
        done { session.set("rounding", JsonPrimitive(0.8)) }
        evidence.capture("93-balcony-round")
        look("94-before", 40.0, 38.0, 0.5)
        val stack = scene.objects.filter { it.kind == "chimney" }.maxBy { it.bounds.max.x }
        take(stack.id)
        done { session.set("rotation", JsonPrimitive(30.0)) }
        compose.runOnIdle { session.open(EditTab.TURN) }
        evidence.capture("94-chimney-turned")
        look("95-before", 32.0, 60.0, 0.5)
        val lean = scene.objects.filter { it.kind == "partition" || it.kind == "wall" && it.levelId == scene.groundLevelId }.map { it.id }.firstOrNull { id ->
            take(id)
            session.sheet?.params?.any { it.key == "lean" && (it.max ?: 0.0) >= 12.0 } == true
        }
        android.util.Log.i("LookTest", "leans: $lean")
        if (lean != null) {
            done { session.set("lean", JsonPrimitive(12.0)) }
            compose.runOnIdle { session.open(EditTab.TURN) }
            evidence.capture("95-partition-leant")
        }
        compose.runOnIdle { session.reset() }
        compose.waitUntil(SLOW_MS) { !session.working && session.state?.editCount == 0 }
        compose.runOnIdle { preview.endHouseEdit() }
    }

    /** 1439: the beam over the garage is a thing of its own and is drawn out where the balcony was; the sides of the house are one surface each. */
    private fun beam() {
        compose.runOnIdle { preview.editFlat = false; preview.beginHouseEdit() }
        compose.waitUntil(SLOW_MS) { preview.houseEdit?.session?.status is EditorStatus.Ready }
        val session: EditSession = preview.houseEdit!!.session
        look("97-before", 25.0, 18.0, 0.55)
        fun take(id: String) {
            compose.runOnIdle { session.choose(id) }
            compose.waitUntil(SLOW_MS) { session.sheet?.target == id }
        }
        val beam = preview.scene!!.objects.first { it.id.endsWith(":beam") }.id
        take(beam)
        evidence.capture("97-beam")
        for (balcony in preview.scene!!.objects.filter { it.kind == "balcony" }.map { it.id }) {
            take(balcony)
            val stands = preview.scene
            compose.runOnIdle { session.removeNow(balcony) }
            compose.waitUntil(SLOW_MS) { !session.working && preview.scene !== stands }
        }
        take(beam)
        val left = session.sheet!!.params.first { it.key == "edgeMinX" }
        android.util.Log.i("LookTest", "beam: ${left.value} up to ${left.max}")
        val stands = preview.scene
        compose.runOnIdle { session.set(left.key, JsonPrimitive(left.max!! * 0.8)) }
        compose.waitUntil(SLOW_MS) { !session.working && preview.scene !== stands }
        settle(4)
        evidence.capture("98-beam-longer")
        compose.runOnIdle { session.reset() }
        compose.waitUntil(SLOW_MS) { !session.working && session.state?.editCount == 0 }
        compose.runOnIdle { preview.endHouseEdit() }
    }

    /**
     * 1441: the gizmo whole, its tiles, and the flat side under the finger: the foot of the frame beside a balcony drawn in
     * aslant is touched from below and pulled down to the balcony's underside.
     */
    private fun foot(whole: Boolean) {
        compose.runOnIdle { preview.editFlat = false; preview.beginHouseEdit() }
        compose.waitUntil(SLOW_MS) { preview.houseEdit?.session?.status is EditorStatus.Ready }
        val session: EditSession = preview.houseEdit!!.session
        fun take(id: String) {
            compose.runOnIdle { session.choose(id) }
            compose.waitUntil(SLOW_MS) { session.sheet?.target == id }
        }
        fun done(what: () -> Unit) {
            val stands = preview.scene
            compose.runOnIdle { what() }
            compose.waitUntil(SLOW_MS) { !session.working && preview.scene !== stands }
            settle(6)
        }
        if (whole) look("70-before", 30.0, 20.0, 0.55)
        if (whole) take(preview.scene!!.objects.first { it.id.endsWith(":beam") }.id)
        if (whole) for ((t, name) in listOf(EditTab.MOVE to "70-beam-move", EditTab.SIZE to "71-beam-size")) {
            compose.runOnIdle { session.open(t) }
            settle(6)
            evidence.capture(name)
        }
        val frame = preview.scene!!.objects.first { it.id.endsWith("gable-frame-min-z") }.id
        val leg = "leg:end:$frame"
        take(leg)
        compose.runOnIdle { session.open(EditTab.SIZE) }
        if (whole) return evidence.capture("72-leg").let { compose.runOnIdle { preview.endHouseEdit() } }
        take("balcony-front-1")
        // The balcony's top is where the leg stands: its underside is as far down as it is thick.
        val thick = session.sheet!!.params.first { it.key == "thickness" }.value!!.toString().toDouble()
        done { session.set("corner2Along", JsonPrimitive(-0.6)) }
        look("73-below", 18.0, -4.0, 0.4)
        // Where the foot's middle is on the screen: the finger goes there.
        fun foot(): Vec3 = session.sheet!!.handles.first { it.key == "under" }.point
        take(leg)
        val spot = foot()
        var x = 0f; var y = 0f
        compose.runOnIdle { preview.statisticsProjection(preview.viewportWidthPx, preview.viewportHeightPx).project(spot, {}) { a, b -> x = a; y = b } }
        compose.runOnIdle {
            val ray = com.buildplan.preview.camera.TapRay.through(preview.camera, preview.pose, com.buildplan.preview.camera.ContentFrame.of(preview.viewportWidthPx, preview.viewportHeightPx, preview.contentInsets), x.toDouble(), y.toDouble(), preview.viewportWidthPx, preview.viewportHeightPx)
            session.touch(androidx.compose.ui.geometry.Offset(x, y), listOf(frame), 40f, part = spot, ray = ray)
        }
        compose.waitUntil(SLOW_MS) { session.face != null }
        settle(6)
        val grip = session.grips.lastOrNull { it.kind == com.buildplan.preview.ui.edit.Grip.Kind.FACE }
        android.util.Log.i("LookTest", "foot: ${session.sheet?.target} face ${session.face?.point} ${session.face?.normal} by ${grip?.handle?.key} at $x,$y")
        evidence.capture("73-foot-taken")
        val down = session.sheet!!.handles.first { it.key == "under" }.axes[0].guides.minBy { kotlin.math.abs(it.value - thick) }.value
        done { session.set("offsetBottom", JsonPrimitive(down)) }
        android.util.Log.i("LookTest", "foot down by $down: face ${session.face?.point}")
        evidence.capture("74-foot-down")
        compose.runOnIdle { session.reset() }
        compose.waitUntil(SLOW_MS) { !session.working && session.state?.editCount == 0 }
        compose.runOnIdle { preview.endHouseEdit() }
    }

    /** A gable frame by its leg, a window under every word, what can be added, the plan from above; then all of it back. */
    private fun edit() {
        compose.runOnIdle { preview.editFlat = false; preview.beginHouseEdit() }
        compose.waitUntil(SLOW_MS) { preview.houseEdit?.session?.status is EditorStatus.Ready }
        val session: EditSession = preview.houseEdit!!.session
        evidence.drawn(scenario, "edit-00-nothing")
        fun take(id: String) {
            compose.runOnIdle { session.choose(id) }
            compose.waitUntil(SLOW_MS) { session.sheet?.target == id }
        }
        fun tab(t: EditTab) = compose.runOnIdle { session.open(t) }
        val frame = preview.scene!!.objects.first { it.id.endsWith("gable-frame-min-z") }.id
        val leg = "leg:end:$frame"
        take(leg)
        tab(EditTab.SIZE)
        evidence.drawn(scenario, "edit-01-leg")
        compose.runOnIdle { session.set("depth", JsonPrimitive(2.4)) }
        compose.waitUntil(SLOW_MS) { preview.scene!!.objectById("$frame:reach-end") != null && !session.working }
        evidence.drawn(scenario, "edit-02-leg-longer")
        settle()
        evidence.capture("edit-02-leg-3d")
        tab(EditTab.LOOK)
        evidence.drawn(scenario, "edit-03-leg-look")
        compose.runOnIdle { session.offer() }
        compose.waitUntil(SLOW_MS) { (session.page as? EditPage.Add)?.plot?.isNotEmpty() == true }
        evidence.drawn(scenario, "edit-04-add")
        compose.runOnIdle { session.home() }
        val window = preview.scene!!.objects.first { it.kind == "window" }.id
        take(window)
        for (t in session.tabs) { tab(t); evidence.drawn(scenario, "edit-05-window-${t.name.lowercase()}") }
        val choice = EditTab.params(session.sheet!!, EditTab.SHAPE).firstOrNull { it.type == "CHOICE" }
        if (choice != null) { compose.runOnIdle { session.options(choice.key) }; evidence.drawn(scenario, "edit-06-options"); compose.runOnIdle { session.home() } }
        compose.runOnIdle { session.lie(true) }
        evidence.drawn(scenario, "edit-07-above")
        compose.runOnIdle { session.lie(false); session.reset() }
        compose.waitUntil(SLOW_MS) { !session.working && session.state?.editCount == 0 }
        compose.runOnIdle { preview.endHouseEdit() }
    }

    /** 1444: a storey on paper, the house's front and roof in one sheet, and the sheets a new house is approved on. */
    private fun paper() {
        compose.runOnIdle { preview.editFlat = true; preview.editSketch = true; preview.beginHouseEdit() }
        compose.waitUntil(SLOW_MS) { preview.houseEdit?.session?.status is EditorStatus.Ready }
        evidence.drawn(scenario, "paper-00-sketch")
        compose.runOnIdle { preview.houseEdit!!.session.lie(false); preview.houseEdit!!.session.front("minZ"); preview.lookAtSide("minZ") }
        compose.waitUntil(SLOW_MS) { preview.houseEdit!!.session.sheet?.target == "front:minZ" }
        evidence.drawn(scenario, "paper-01-front")
        compose.runOnIdle { preview.endHouseEdit() }
        compose.runOnIdle { preview.beginHouseEdit(draft = com.buildplan.preview.ui.edit.Draft.PLANS) }
        compose.waitUntil(SLOW_MS) { preview.houseEdit?.session?.status is EditorStatus.Ready }
        evidence.drawn(scenario, "paper-02-approve")
        compose.runOnIdle { preview.endHouseEdit() }
    }

    /** 1440: no number beside an arrow, the glass put down, the two windows of the rear gable as a mirrored pair. */
    private fun pair() {
        compose.runOnIdle { preview.editFlat = false; preview.beginHouseEdit() }
        compose.waitUntil(SLOW_MS) { preview.houseEdit?.session?.status is EditorStatus.Ready }
        val session: EditSession = preview.houseEdit!!.session
        val (one, other) = preview.scene!!.objects.filter { it.kind == "window" && "-rear-6-" in it.id }.map { it.id }.distinct().take(2)
        compose.runOnIdle { session.fold(false); session.choose(one) }
        compose.waitUntil(SLOW_MS) { session.sheet?.target == one }
        compose.runOnIdle { session.open(EditTab.SIZE) }
        settle(6)
        evidence.capture("60-window")
        compose.runOnIdle { session.fold(true) }
        settle(6)
        evidence.capture("61-down")
        compose.runOnIdle { session.fold(false); session.twin() }
        evidence.capture("62-which")
        compose.runOnIdle { session.pair(listOf(other)) }
        compose.waitUntil(SLOW_MS) { !session.working && session.sheet?.twin == other }
        compose.runOnIdle { session.set("width", JsonPrimitive(1.2)) }
        compose.waitUntil(SLOW_MS) { !session.working && session.state?.editCount == 2 }
        settle(6)
        evidence.capture("63-both")
        compose.runOnIdle { session.reset() }
        compose.waitUntil(SLOW_MS) { !session.working && session.state?.editCount == 0 }
        compose.runOnIdle { preview.endHouseEdit() }
    }

    /** 1434: the front of the house in brick, stone, boards and concrete, close enough for their relief; then all of it back. */
    private fun materials() {
        compose.runOnIdle { preview.editFlat = false; preview.beginHouseEdit() }
        compose.waitUntil(SLOW_MS) { preview.houseEdit?.session?.status is EditorStatus.Ready }
        val session: EditSession = preview.houseEdit!!.session
        compose.runOnIdle { session.paintHouse(true) }
        evidence.drawn(scenario, "50-paint")
        val wall = preview.scene!!.objects.filter { it.kind == "wall" && it.levelId == preview.scene!!.groundLevelId && it.bounds.max.z - it.bounds.min.z < 1.0 && it.bounds.max.x - it.bounds.min.x > 5.0 }.maxBy { it.bounds.max.z }.id
        compose.runOnIdle { session.choose(wall) }
        compose.waitUntil(SLOW_MS) { session.sheet?.target == wall }
        compose.runOnIdle { session.set("scope", JsonPrimitive("SIDE")) }
        for (finish in listOf("BRICK", "STONE", "TIMBER_VERTICAL", "CONCRETE")) {
            val before = session.state?.editCount
            compose.runOnIdle { session.set("finish", JsonPrimitive(finish)) }
            compose.waitUntil(SLOW_MS) { !session.working && session.state?.editCount != before }
            settle()
            evidence.capture("51-${finish.lowercase()}")
            look("52-${finish.lowercase()}-near", 20.0, 9.0, 0.38)
        }
        // The rail on the balcony: as long as it is wanted.
        val rail = preview.scene!!.objects.firstOrNull { it.kind == "railing" }?.id
        if (rail != null) {
            compose.runOnIdle { session.paintHouse(false); session.choose(rail) }
            compose.waitUntil(SLOW_MS) { session.sheet?.target == rail }
            settle(); evidence.capture("53-railing")
        }
        compose.runOnIdle { session.reset() }
        compose.waitUntil(SLOW_MS) { !session.working && session.state?.editCount == 0 }
        compose.runOnIdle { preview.endHouseEdit() }
    }

    /** 1434: a photo lies on its wall, corner to corner. */
    private fun photo() {
        val photos = evidence.photos(scenario)
        val file = java.io.File(evidence.app.cacheDir, "wall.jpg")
        val b = android.graphics.Bitmap.createBitmap(900, 420, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b); c.drawColor(0xFFB07A55.toInt())
        val p = android.graphics.Paint().apply { color = 0xFF2A5FA5.toInt(); strokeWidth = 12f; textSize = 90f }
        for (i in 0..8) c.drawLine(i * 112f, 0f, i * 112f, 420f, p)
        c.drawText("RURY", 300f, 240f, p)
        file.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        val scene = preview.scene!!
        val wall = scene.objects.filter { it.kind == "wall" && it.levelId == scene.groundLevelId && it.bounds.max.z - it.bounds.min.z < 1.0 && it.bounds.max.x - it.bounds.min.x > 5.0 }.maxBy { it.bounds.max.z }
        val book = photos.book!!
        compose.runOnIdle { photos.showPins(true); photos.add(listOf(android.net.Uri.fromFile(file)), com.buildplan.preview.photos.PhotoPlace(wall.id, com.buildplan.preview.photos.PhotoSide.OUTSIDE), book.sceneKey, book.houseId.value) }
        compose.waitUntil(SLOW_MS) { photos.book!!.photos.any { it.place.objectId == wall.id } }
        val id = photos.book!!.photos.first { it.place.objectId == wall.id }.id
        val whole = listOf(0.0 to 0.0, 1.0 to 0.0, 1.0 to 1.0, 0.0 to 1.0).map { (x, y) -> com.buildplan.preview.photos.Spot(x, y) }
        compose.runOnIdle { photos.frame(id, com.buildplan.preview.photos.PhotoFrame(whole, 3.6, 1.7, 0.4, 0.5, com.buildplan.preview.photos.FrameSource.TYPED)); photos.close() }
        compose.waitUntil(SLOW_MS) { photos.laid.isNotEmpty() }
        settle(6)
        look("55-photo", 20.0, 12.0, 0.7)
        compose.runOnIdle { photos.delete(id) }
    }

    /** 1434: the ground by hand, and where the ways begin. */
    private fun plot() {
        compose.runOnIdle { progressDone(); preview.beginPlot() }
        compose.waitUntil(SLOW_MS) { preview.plotSession != null }
        evidence.drawn(scenario, "57-plot")
        val session = preview.plotSession!!
        compose.runOnIdle {
            session.sculpt(com.buildplan.preview.presentation.Sculpt.Brush.FILL)
            val lot = preview.garden!!.scenery!!
            for (i in 0 until 40) session.rub(Vec3(-8.5, 0.0, 13.5), 0.05)
            session.rubbed()
        }
        settle(6)
        evidence.drawn(scenario, "58-sculpt")
        evidence.capture("58-sculpt-3d")
        compose.runOnIdle { preview.endPlot() }
    }

    private fun progressDone() = evidence.progress(scenario).previewPaid(BuildEvidence(BuildPhase.JOINERY, facade = FacadeFinish.DONE, lawn = true, fence = true, levelled = true, mower = true))

    private companion object { const val SLOW_MS = 600_000L }
}
