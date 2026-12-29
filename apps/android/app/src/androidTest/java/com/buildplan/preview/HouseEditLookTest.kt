package com.buildplan.preview

import android.content.Intent
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.IdlingPolicies
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.buildplan.preview.edit.EditorStatus
import com.buildplan.preview.ui.edit.EditPage
import com.buildplan.preview.ui.edit.EditSession
import com.buildplan.preview.ui.edit.EditTab
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The house taken in hand part by part, and every page of the glass over it (1433). */
@RunWith(AndroidJUnit4::class)
class HouseEditLookTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val evidence = Evidence(compose, "ui-evidence", "edit")
    private var scenario: ActivityScenario<MainActivity>? = null

    @After
    fun tearDown() {
        evidence.writeManifest()
        scenario?.close()
    }

    @Test
    fun aFrameIsTakenByItsLegsAndNothingLiesBeyondTheGlass() {
        IdlingPolicies.setMasterPolicyTimeout(SLOW_MS, TimeUnit.MILLISECONDS)
        IdlingPolicies.setIdlingResourceTimeout(SLOW_MS, TimeUnit.MILLISECONDS)
        evidence.forgetOpenHouse()
        com.buildplan.preview.edit.EditorPatience.usual = com.buildplan.preview.edit.EditorPatience(300_000, 600_000, 600_000, 400_000)
        val scenario = ActivityScenario.launch<MainActivity>(Intent(evidence.app, MainActivity::class.java)).also { this.scenario = it }
        val preview = evidence.preview(scenario)
        compose.waitUntil(SLOW_MS) { preview.scene != null }
        awaited(evidence.menuButton())
        compose.runOnIdle { preview.editFlat = false; preview.beginHouseEdit() }
        compose.waitUntil(SLOW_MS) { preview.houseEdit?.session?.status is EditorStatus.Ready }
        val session: EditSession = preview.houseEdit!!.session
        evidence.drawn(scenario, "00-nothing")
        fun take(id: String) {
            compose.runOnIdle { session.choose(id) }
            compose.waitUntil(SLOW_MS) { session.sheet?.target == id }
        }
        fun tab(t: EditTab) = compose.runOnIdle { session.open(t) }
        val frame = preview.scene!!.objects.first { it.id.endsWith("gable-frame-min-z") }.id
        val leg = "leg:end:$frame"
        take(leg)
        tab(EditTab.SIZE)
        evidence.drawn(scenario, "01-leg")
        compose.runOnIdle { session.set("depth", kotlinx.serialization.json.JsonPrimitive(2.4)) }
        compose.waitUntil(SLOW_MS) { preview.scene!!.objectById("$frame:reach-end") != null && !session.working }
        evidence.drawn(scenario, "02-leg-longer")
        tab(EditTab.LOOK)
        evidence.drawn(scenario, "03-leg-look")
        compose.runOnIdle { session.offer() }
        compose.waitUntil(SLOW_MS) { (session.page as? EditPage.Add)?.plot?.isNotEmpty() == true }
        evidence.drawn(scenario, "04-add")
        compose.runOnIdle { session.home() }
        val window = preview.scene!!.objects.first { it.kind == "window" }.id
        take(window)
        for (t in session.tabs) { tab(t); evidence.drawn(scenario, "05-window-${t.name.lowercase()}") }
        val choice = EditTab.params(session.sheet!!, EditTab.SHAPE).firstOrNull { it.type == "CHOICE" }
        if (choice != null) { compose.runOnIdle { session.options(choice.key) }; evidence.drawn(scenario, "06-options"); compose.runOnIdle { session.home() } }
        compose.runOnIdle { session.lie(true) }
        evidence.drawn(scenario, "07-above")
        compose.runOnIdle { session.lie(false); session.reset() }
        compose.waitUntil(SLOW_MS) { !session.working && session.state?.editCount == 0 }
        assertEquals("the house is as it was", 0, session.state?.editCount)
    }

    private fun awaited(what: SemanticsMatcher) = compose.waitUntil(SLOW_MS) { compose.onAllNodes(what).fetchSemanticsNodes().isNotEmpty() }

    private companion object { const val SLOW_MS = 600_000L }
}
