package com.buildplan.preview

import com.buildplan.preview.ui.edit.EditDrawings
import com.buildplan.preview.ui.edit.EditWords
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every code the house editor's engine may use has a Polish word on the screen, and no word is left over. */
class HouseEditWordsTest {
    private fun file(vararg from: String) = from.map(::File).firstOrNull { it.exists() } ?: error("not found: ${from.toList()}")
    private val vocabulary = Json.parseToJsonElement(file("../../../packages/editing/src/vocabulary.json", "packages/editing/src/vocabulary.json").readText()).jsonObject
    private val values = file("src/main/res/values", "app/src/main/res/values", "apps/android/app/src/main/res/values")
    private val strings = values.listFiles { f -> f.extension == "xml" }!!.flatMap { f ->
        Regex("""<string name="([^"]+)"[^>]*>([^<]*)</string>""").findAll(f.readText()).map { it.groupValues[1] to it.groupValues[2] }
    }.toMap()

    /** Codes by the string's name: `edit_<group>_<code>`, an option as `edit_options_<param>_<code>`. */
    private val codes = vocabulary.flatMap { (group, v) ->
        when (v) {
            is JsonArray -> v.map { "edit_${group}_${it.jsonPrimitive.content}" }
            is JsonObject -> v.flatMap { (param, options) -> options.jsonArray.map { "edit_${group}_${param}_${it.jsonPrimitive.content}" } }
            else -> error(group)
        }
    }

    @Test fun everyCodeHasAWord() {
        assertEquals(emptyList<String>(), codes.filter { strings[it].isNullOrBlank() })
        assertEquals("left over", emptyList<String>(), strings.keys.filter { Regex("edit_(kinds|groups|params|options|additions|actions|refusals|notices)_.*").matches(it) } - codes.toSet())
    }

    @Test fun theScreenKnowsEveryWord() {
        val known = mapOf("kinds" to EditWords.kinds, "groups" to EditWords.groups, "params" to EditWords.params, "additions" to EditWords.additions,
            "actions" to EditWords.actions, "refusals" to EditWords.refusals, "notices" to EditWords.notices)
        for ((group, map) in known) for (code in vocabulary.getValue(group).jsonArray.map { it.jsonPrimitive.content })
            assertEquals("$group.$code", R.string::class.java.getField("edit_${group}_$code").getInt(null), map[code])
        for ((param, options) in vocabulary.getValue("options").jsonObject) for (o in options.jsonArray.map { it.jsonPrimitive.content })
            assertEquals("$param.$o", R.string::class.java.getField("edit_options_${param}_$o").getInt(null), EditWords.options["$param.$o"])
    }

    @Test fun whatIsAddedAndChosenHasAPicture() {
        val additions = vocabulary.getValue("additions").jsonArray.map { it.jsonPrimitive.content }
        assertEquals(emptyList<String>(), additions - EditDrawings.drawnAdditions)
        val options = vocabulary.getValue("options").jsonObject.filterKeys { it != "finish" }.flatMap { (p, o) -> o.jsonArray.map { "$p.${it.jsonPrimitive.content}" } }
        assertEquals(emptyList<String>(), options - EditDrawings.drawnOptions)
    }

    @Test fun whyNotIsOneShortSentence() {
        for (code in codes.filter { it.startsWith("edit_refusals_") || it.startsWith("edit_notices_") }) {
            val words = strings.getValue(code)
            assertTrue("$code: $words", words.length <= 62 && words.endsWith("."))
        }
    }

    @Test fun aCodeNobodyKnowsStillReadsAsWords() {
        assertEquals("Some new size", EditWords.plain("someNewSize"))
        assertEquals("Winter garden", EditWords.plain("WINTER_GARDEN"))
    }
}
