package com.buildplan.preview

import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.espresso.IdlingPolicies
import com.buildplan.preview.camera.OrbitPose
import com.buildplan.preview.progress.BuildEvidence
import com.buildplan.preview.progress.BuildPhase
import com.buildplan.preview.progress.FacadeFinish
import com.buildplan.preview.ui.ProgressViewModel
import com.buildplan.preview.ui.PreviewViewModel
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What the plot, the stages, the lawn and the world around look like (1433): the pictures are the evidence, the asserts only that the house stood. */
@RunWith(AndroidJUnit4::class)
class WorldLookTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val evidence = Evidence(compose, "ui-evidence", "world")
    private var scenario: ActivityScenario<MainActivity>? = null
    private var home: OrbitPose? = null

    @After fun tearDown() { evidence.writeManifest(); scenario?.close() }

    private fun open(): Pair<PreviewViewModel, ProgressViewModel> {
        IdlingPolicies.setMasterPolicyTimeout(SLOW_MS, TimeUnit.MILLISECONDS)
        IdlingPolicies.setIdlingResourceTimeout(SLOW_MS, TimeUnit.MILLISECONDS)
        evidence.forgetOpenHouse()
        val scenario = ActivityScenario.launch<MainActivity>(Intent(evidence.app, MainActivity::class.java)).also { this.scenario = it }
        val preview = evidence.preview(scenario)
        compose.waitUntil(SLOW_MS) { preview.scene != null && preview.loadPercent >= 100 }
        evidence.awaitRenderer(preview, "the house")
        evidence.capture("00-first")
        compose.runOnIdle { preview.stepsSeen = true; home = preview.pose }
        return preview to evidence.progress(scenario)
    }

    private fun PreviewViewModel.look(name: String, yaw: Double, pitch: Double, near: Double) {
        compose.runOnIdle { orbit(yaw - pose.yawDeg, pitch - pose.pitchDeg); zoom(home!!.distance * near / pose.distance) }
        evidence.settleFrames(renderDiagnostics!!, 4)
        evidence.capture(name)
    }

    @Test
    fun theStagesOfTheGround() {
        val (preview, progress) = open()
        for ((name, stage) in listOf(
            "10-rough" to BuildEvidence(BuildPhase.SITE),
            "11-footings" to BuildEvidence(BuildPhase.FOOTINGS),
            "12-floor" to BuildEvidence(BuildPhase.FLOOR_SLAB),
            "13-roof-slab" to BuildEvidence(BuildPhase.ROOF_SLAB),
            "14-levelled" to BuildEvidence(BuildPhase.JOINERY, facade = FacadeFinish.DONE, levelled = true),
        )) {
            compose.runOnIdle { progress.setPaid(stage) }
            compose.waitUntil(SLOW_MS) { preview.viewer.build?.structure == stage.structure && preview.viewer.build?.levelled == stage.levelled }
            preview.look(name, 28.0, 32.0, 0.9)
        }
        assertTrue(preview.scene != null)
    }

    @Test
    fun theLawnAndTheWorld() {
        val (preview, progress) = open()
        compose.runOnIdle { progress.setPaid(BuildEvidence(BuildPhase.JOINERY, facade = FacadeFinish.DONE, lawn = true, fence = true, levelled = true, mower = true)) }
        compose.waitUntil(SLOW_MS) { preview.viewer.build?.mower == true }
        preview.look("20-home", 28.0, 22.0, 1.0)
        preview.look("21-lawn", 28.0, 14.0, 0.55)
        preview.look("22-above", 28.0, 58.0, 1.0)
        for (yaw in listOf(0, 90, 180, 270)) preview.look("23-far-$yaw", yaw.toDouble(), 5.0, 1.35)
        val care = evidence.care(scenario!!)
        compose.runOnIdle { care.open = true }
        evidence.capture("30-care")
        compose.runOnIdle { care.open = false }
        val costs = evidence.costs(scenario!!)
        compose.runOnIdle { costs.startNew() }
        evidence.capture("31-bill")
        compose.runOnIdle { costs.closeDraft() }
        assertTrue(preview.scene != null)
    }

    private companion object { const val SLOW_MS = 600_000L }
}
