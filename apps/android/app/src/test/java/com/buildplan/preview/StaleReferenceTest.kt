package com.buildplan.preview

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * OWNER (1415): after "Mgła" the slider would not go back to "Śnieg". The gesture kept calling the function of the
 * composition the panel was opened in, which still thought the slider stood on snow.
 */
class StaleReferenceTest {
    private fun at(i: Int): () -> Int {
        fun stop() = i
        return ::stop
    }

    /** Why: a state that holds such a reference sees no change, and keeps the old one with what it captured. */
    @Test fun referencesToALocalFunctionAreEqualWhateverTheyCaptured() {
        val opened = at(3); val now = at(4)
        assertEquals(opened, now)
        assertNotEquals(opened(), now())
    }

    @Test fun noGestureKeepsAReferenceToALocalFunction() {
        val bad = File("src/main/java").walk().filter { it.extension == "kt" }.flatMap { f ->
            Regex("""rememberUpdatedState\(\s*::\w+""").findAll(f.readText()).map { "${f.name}: ${it.value}" }
        }.toList()
        assertEquals(emptyList<String>(), bad)
    }
}
