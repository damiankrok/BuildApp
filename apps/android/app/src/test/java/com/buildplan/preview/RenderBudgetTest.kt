package com.buildplan.preview

import com.buildplan.preview.render.RenderBudget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RenderBudgetTest {
    @Test
    fun `a 1080p phone is drawn at full resolution and a larger window within the budget`() {
        assertEquals(1f, RenderBudget.scale(1080, 2340), 0f)
        for ((w, h) in listOf(1440 to 3120, 1840 to 2944)) {
            val s = RenderBudget.scale(w, h)
            assertTrue(s in 0.6f..0.99f)
            assertEquals(RenderBudget.PIXELS, w * h * s * s, RenderBudget.PIXELS * 0.001f)
        }
        assertEquals("a window not yet measured", 1f, RenderBudget.scale(0, 0), 0f)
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
