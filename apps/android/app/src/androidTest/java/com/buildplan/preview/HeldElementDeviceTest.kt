package com.buildplan.preview

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.IdlingPolicies
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A wall held: a photo pasted onto it, seen on it, thrown out again, and its cost written down (1432). */
@RunWith(AndroidJUnit4::class)
class HeldElementDeviceTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val evidence = Evidence(compose, "ui-evidence", "held")
    private var scenario: ActivityScenario<MainActivity>? = null

    @After
    fun tearDown() {
        evidence.writeManifest()
        scenario?.close()
    }

    @Test
    fun aWallTakesAPhotoAndACost() {
        IdlingPolicies.setMasterPolicyTimeout(SLOW_MS, TimeUnit.MILLISECONDS)
        IdlingPolicies.setIdlingResourceTimeout(SLOW_MS, TimeUnit.MILLISECONDS)
        evidence.forgetOpenHouse()
        val scenario = ActivityScenario.launch<MainActivity>(Intent(evidence.app, MainActivity::class.java)).also { this.scenario = it }
        val preview = evidence.preview(scenario)
        compose.waitUntil(LOADED_MS) { preview.scene != null }
        awaited(evidence.menuButton())
        evidence.drawn(scenario, "00-house")

        evidence.openAddHouse(compose)
        evidence.drawn(scenario, "01-add-house")
        back()
        awaited(hasText(evidence.string(R.string.house_add_action)) and hasClickAction())
        evidence.drawn(scenario, "02-menu")
        back()

        copyPicture()
        val wall = checkNotNull(preview.scene).objects.first { it.kind == "wall" }.id
        fun hold() = compose.runOnIdle { preview.openElement(wall, null, System.currentTimeMillis()) }
        val photo = hasText(evidence.string(R.string.photo_add)) and hasClickAction()
        val cost = hasText(evidence.string(R.string.costs_menu_add)) and hasClickAction()
        hold()
        awaited(photo)
        awaited(cost)
        val gone = hasContentDescription(evidence.string(R.string.photo_delete)) and hasClickAction()
        fun hung() = compose.onAllNodes(gone).fetchSemanticsNodes().size
        // photos stay on the phone, so an earlier run may have left some
        val before = hung()
        evidence.drawn(scenario, "03-wall")
        compose.onNode(photo).performClick()
        val paste = hasText(evidence.string(R.string.photo_way_paste)) and hasClickAction()
        awaited(paste)
        evidence.drawn(scenario, "04-ways")
        compose.onNode(paste).performClick()
        // it opens to be described; done with that, it hangs in the wall's own panel
        val about = hasText(evidence.string(R.string.photo_about))
        awaited(about)
        evidence.drawn(scenario, "05-photo")
        back()
        compose.waitUntil(SLOW_MS) { compose.onAllNodes(about).fetchSemanticsNodes().isEmpty() }
        back()
        awaited(photo)
        evidence.drawn(scenario, "06-hung")
        compose.waitUntil(SLOW_MS) { hung() == before + 1 }

        // held anew, it is still there; thrown out, it is not
        compose.runOnIdle { preview.clearSelection() }
        compose.waitUntil(SLOW_MS) { hung() == 0 }
        hold()
        compose.waitUntil(SLOW_MS) { hung() == before + 1 }
        compose.onAllNodes(gone)[0].performClick()
        val yes = hasText(evidence.string(R.string.photo_delete)) and hasClickAction()
        awaited(yes)
        compose.onNode(yes).performClick()
        compose.waitUntil(SLOW_MS) { hung() == before }

        // the shelf has the same words: the panel's is the one inside it
        val adds = compose.onAllNodes(cost).fetchSemanticsNodes().size
        compose.onAllNodes(cost)[adds - 1].performClick()
        compose.waitUntil(SLOW_MS) { preview.selected == null }
        awaited(hasText(evidence.string(R.string.costs_save)))
        evidence.drawn(scenario, "07-cost")
        assertTrue(preview.selected == null)
        evidence.fact("result", "PASS")
    }

    private fun awaited(what: SemanticsMatcher) = evidence.awaitNode(what, timeoutMs = SLOW_MS)

    /** Straight to the window: Espresso gives up on one that a slow emulator keeps laying out. */
    private fun back() = checkNotNull(scenario).onActivity { it.onBackPressedDispatcher.onBackPressed() }

    private companion object {
        const val SLOW_MS = 180_000L

        /** An emulator that draws the house by its processor alone takes minutes to put it up. */
        const val LOADED_MS = 900_000L
    }

    private fun copyPicture() {
        val app = evidence.app
        val file = File(app.filesDir, "photo-camera").apply { mkdirs() }.resolve("copied.png")
        Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(70, 110, 160)) }
            .let { b -> file.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData("copied", arrayOf("image/png"), ClipData.Item(FileProvider.getUriForFile(app, app.packageName + ".photos", file))))
        }
    }
}
