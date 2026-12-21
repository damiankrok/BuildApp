package com.buildplan.preview

import com.buildplan.preview.render.RenderBudget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RenderBudgetTest {
    @Test
    fun `a 1080p phone rests at full resolution and a 1440p one within the budget, always at one fixed scale`() {
        assertEquals(RenderBudget(1f, 1f), RenderBudget.of(1080, 2340, moving = false))
        val large = RenderBudget.of(1440, 3120, moving = false)
        assertEquals("a still picture never pulses", large.min, large.max, 0f)
        assertTrue(1440 * 3120 * large.max * large.max <= RenderBudget.REST_PIXELS * 1.001f)
    }

    @Test
    fun `a moving picture may only get cheaper, never below the floor nor above the resting one`() {
        for ((w, h) in listOf(720 to 1600, 1080 to 2340, 1440 to 3120, 1840 to 2944, 0 to 0)) {
            val rest = RenderBudget.of(w, h, moving = false)
            val moving = RenderBudget.of(w, h, moving = true)
            assertTrue(moving.max <= rest.max)
            assertTrue(moving.min <= moving.max && moving.min > 0.3f)
        }
    }

    @Test
    fun `no hidden mode can take the costs and the house list away, and an old record of it is deleted`() {
        val ui = listOf("src/main/java/com/buildplan/preview/ui", "app/src/main/java/com/buildplan/preview/ui").map(::File).first { it.isDirectory }
        val sources = ui.listFiles { f: File -> f.extension == "kt" }.orEmpty().associate { it.name to it.readText() }
        for ((name, text) in sources) assertFalse(name, text.contains("guestMode") && !text.contains("remove(KEY_GUEST)"))
        assertTrue(sources.getValue("PreviewViewModel.kt").contains("remove(KEY_GUEST)"))
        assertFalse("the looks are a page of the logo's list", sources.values.any { it.contains("fun LooksSheet(") })
    }
}
