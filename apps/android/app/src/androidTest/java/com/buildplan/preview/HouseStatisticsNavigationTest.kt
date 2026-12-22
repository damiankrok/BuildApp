package com.buildplan.preview

import android.content.Intent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The amount grows into the statistics; the small section of the house and the trail move between their scopes. */
@RunWith(AndroidJUnit4::class)
class HouseStatisticsNavigationTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun theSectionAndTheTrailReachEveryScopeAndTheAmountComesBack() {
        val evidence = Evidence(compose, "ui-evidence", "stats-navigation")
        evidence.forgetOpenHouse()
        ActivityScenario.launch<MainActivity>(Intent(evidence.app, MainActivity::class.java)).use { activity ->
            val preview = evidence.preview(activity)
            evidence.awaitRenderer(preview, "statistics")
            val look = preview.viewer.presentation
            val total = evidence.hasClickLabel(evidence.string(R.string.stats_title))
            evidence.awaitNode(total)
            compose.onNode(total).performTouchInput { click() }

            fun part(name: String) = hasContentDescription(name + ",", substring = true) and
                SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
            val up = evidence.hasClickLabel(evidence.string(R.string.stats_up_to, evidence.string(R.string.stats_house)))
            for (id in listOf(R.string.costs_storey_ground, R.string.costs_storey_attic, R.string.costs_target_outside)) {
                val scope = part(evidence.string(id))
                evidence.awaitNode(scope)
                compose.onNode(scope).assertHeightIsAtLeast(androidx.compose.ui.unit.Dp(40f)).performTouchInput { click() }
                evidence.awaitNode(scope and isSelected())
                assertEquals("the look stays", look, preview.viewer.presentation)
                evidence.awaitNode(up)
                compose.onNode(up).performTouchInput { click() }
                evidence.awaitNode(scope and isNotSelected())
            }
            compose.onNodeWithContentDescription(evidence.string(R.string.stats_exit)).performTouchInput { click() }
            evidence.awaitNode(total)
            assertTrue(!preview.statisticsOpen)
        }
    }
}
