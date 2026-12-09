package com.buildplan.preview.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.buildplan.preview.costs.CostCatalog

/**
 * K1.9: a picture for every category of the catalogue (OWNER on APK 1394: "many things could be chosen with an emoji or
 * an icon instead of words"). The category field and the list show the picture beside the name; the row of recently
 * used categories shows only the picture, with the name for TalkBack. The owner's own categories, and a key the
 * catalogue does not know, take a label tag.
 *
 * Emoji, because each category is a concrete thing a builder knows at a glance (a brick, a plug, a bathtub), which a
 * line icon of 24 dp cannot draw. Most are Emoji 1.0 and render on every supported phone (API 26+); a few newer ones
 * (🧱, 🧽, 🧣 — Emoji 5.0/11) are checked at runtime and drawn as the receipt line icon where the phone's font has no
 * glyph ([CategoryGlyph]), never as an empty box.
 */
object CategoryIcons {
    private val byKey: Map<String, String> = mapOf(
        "formalities_design" to "📐", // 📐
        "groundworks_foundations" to "🚜", // 🚜
        "walls" to "🧱", // 🧱
        "floor_slab" to "🏗️", // 🏗️
        "roof" to "🏠", // 🏠
        "windows_doors_gate" to "🚪", // 🚪
        "electrical" to "🔌", // 🔌
        "water_sewage" to "🚰", // 🚰
        "heating" to "🔥", // 🔥
        "plastering" to "🧽", // 🧽
        "screed" to "〰️", // 〰️
        "drywall" to "📏", // 📏 (K1.9 device round: 🔲 read as an empty check box)
        "insulation_facade" to "🧣", // 🧣
        "flooring" to "👣", // 👣
        "bathroom_fixtures" to "🚿", // 🚿
        "painting" to "🖌️", // 🖌️
        "kitchen_fitted_furniture" to "🍳", // 🍳
        "garage" to "🚗", // 🚗
        "site_garden" to "🌱", // 🌱
        "equipment_tools" to "🛠️", // 🛠️
        "transport" to "🚚", // 🚚
        "site_utilities" to "🚧", // 🚧
    )

    /** The owner's own category, or a key the catalogue does not know: a label tag. */
    const val CUSTOM = "🏷️" // 🏷️

    /** "Drobne / akcesoria": a nut and bolt — the small things bought on the side. */
    const val MINOR = "🔩" // 🔩

    /** The picture of a category's [key]: the catalogue's own, else the label tag. */
    fun of(key: String): String = byKey[key] ?: CUSTOM

    /** Every built-in category has its own picture (a test keeps it so when the catalogue grows). */
    val catalogue: Map<String, String> get() = CostCatalog.BUILT_IN.associate { it.key to of(it.key) }
}

/**
 * An emoji drawn at [size] (the glyph's box), or the receipt line icon where the phone's font has no glyph for it. The
 * glyph is decoration: the words beside it, or the control's description, say what it is.
 */
@Composable
fun EmojiGlyph(emoji: String, size: Dp = 22.dp, modifier: Modifier = Modifier) {
    val renders = remember(emoji) { android.graphics.Paint().hasGlyph(emoji) }
    Box(modifier.size(size).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        if (renders) {
            // the emoji's box in sp from the dp size, so a larger font scale does not blow the glyph past its box
            val sp = with(LocalDensity.current) { (size * 0.82f).toSp() }
            Text(emoji, style = TextStyle(fontSize = sp, lineHeight = sp, color = Palette.Ink))
        } else {
            Icon(ShellIcons.receipt, contentDescription = null, tint = Palette.InkMutedOnGlass, modifier = Modifier.size(size * 0.82f))
        }
    }
}

/** A category's picture ([CategoryIcons]) at [size]. */
@Composable
fun CategoryGlyph(key: String, size: Dp = 22.dp, modifier: Modifier = Modifier) = EmojiGlyph(CategoryIcons.of(key), size, modifier)
