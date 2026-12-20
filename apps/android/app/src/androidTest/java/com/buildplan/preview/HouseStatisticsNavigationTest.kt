package com.buildplan.preview

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HouseStatisticsNavigationTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun tappingTotalAndReturningFromBothFloorsWithoutBack() {
        val evidence = Evidence(compose, "ui-evidence", "stats-navigation")
        evidence.forgetOpenHouse()
        ActivityScenario.launch<MainActivity>(Intent(evidence.app, MainActivity::class.java)).use { activity ->
            evidence.awaitRenderer(evidence.preview(activity), "statistics")
            val total = evidence.hasClickLabel(evidence.string(R.string.stats_title))
            evidence.awaitNode(total)
            compose.onNode(total).performTouchInput { click() }
            val label = evidence.string(R.string.stats_house)
            val home = (hasText(label) or hasContentDescription(label)) and hasClickAction()
            evidence.awaitNode(home)
            for (id in listOf(R.string.costs_storey_ground, R.string.costs_storey_attic)) {
                val floor = compose.onNode(hasText(evidence.string(id)) and hasClickAction())
                floor.performScrollTo().performTouchInput { click() }
                floor.assertIsSelected()
                compose.onNode(home).assertIsDisplayed().performTouchInput { click() }
                compose.onNode(home).assertIsSelected()
            }
        }
    }
}
