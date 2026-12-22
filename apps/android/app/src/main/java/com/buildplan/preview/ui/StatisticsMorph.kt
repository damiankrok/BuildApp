package com.buildplan.preview.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import com.buildplan.preview.camera.ContentInsets
import kotlin.math.roundToInt

/**
 * The statistics panel's place in the window, and what it leaves free for the house. By arithmetic from the window
 * alone: known before the panel is drawn, so the camera has its final target in the first frame of the flight, and
 * nothing the panel shows can move the house. The panel stands in the amount glass's own column, on its own foot:
 * it grows only upwards.
 */
internal data class StatisticsFrame(val panel: Rect, val insets: ContentInsets) {
    companion object {
        /** The panel's share of the window's height, and the least and the most it needs for its words (dp). */
        const val SHARE = 0.45f
        const val MIN_DP = 336f
        const val MAX_DP = 460f

        fun of(
            width: Float, height: Float, chrome: ContentInsets, margin: Float, gap: Float,
            columnMax: Float, side: Boolean, density: Float, fontScale: Float,
        ): StatisticsFrame {
            val freeW = width - chrome.left - chrome.right - 2 * margin
            val freeH = height - chrome.top - chrome.bottom - 2 * margin
            // The camera frames the house in at least half the window ([ContentFrame.of]): never more than half is the panel's.
            val w = if (side) minOf(freeW, columnMax, width / 2 - chrome.left - margin - gap) else minOf(freeW, columnMax)
            val left = chrome.left + margin + if (side) 0f else (freeW - w) / 2
            val foot = height - chrome.bottom - margin
            val least = MIN_DP * density * fontScale.coerceIn(1f, 1.3f)
            val h = if (side) freeH else minOf((height * SHARE).coerceIn(least, maxOf(least, MAX_DP * density)), height / 2 - chrome.bottom - margin - gap)
            val panel = Rect(left, foot - h, left + w, foot)
            val insets = if (side) {
                ContentInsets((panel.right + gap).roundToInt(), chrome.top, chrome.right, chrome.bottom)
            } else {
                ContentInsets(chrome.left, (chrome.top + gap).roundToInt(), chrome.right, (height - panel.top + gap).roundToInt())
            }
            return StatisticsFrame(panel, insets)
        }
    }
}

/**
 * The amount and the statistics as one glass: where the amount stands on the shelf, and how far its glass has
 * travelled. While it is away the shelf draws no second one.
 */
@Stable
internal class StatisticsLink {
    /** The amount's glass and the figure in it, in the root, as last placed on the shelf. */
    var glass by mutableStateOf(Rect.Zero)
    var number by mutableStateOf(Rect.Zero)

    var frame by mutableStateOf<StatisticsFrame?>(null)

    /** The statistics are on screen: growing, open or folding back. */
    var open by mutableStateOf(false)
    var leaving by mutableStateOf(false)

    /** Counts the touches that chose something, so the same place answers each time. */
    var touches by mutableIntStateOf(0)

    val progress = Animatable(0f)

    /** The panel stands: the chrome behind it is neither drawn nor touched. */
    val covers by derivedStateOf { open && !leaving && progress.value >= 1f }

    fun rect(to: Rect): Rect = if (glass.isEmpty) to else travel(glass, to, progress.value)

    companion object {
        /** All four edges on one straight way: at 0 exactly the amount's glass, at 1 exactly the panel. */
        fun travel(from: Rect, to: Rect, p: Float): Rect {
            val t = p.coerceIn(0f, 1f)
            return Rect(lerp(from.left, to.left, t), lerp(from.top, to.top, t), lerp(from.right, to.right, t), lerp(from.bottom, to.bottom, t))
        }

        /** The amount's own words leave early; the panel's arrive once the glass is about to hold them. */
        fun amountWords(p: Float): Float = 1f - smoothstep(p / 0.28f)
        fun panelWords(p: Float): Float = smoothstep((p - 0.45f) / 0.5f)
    }
}

/** The panel's words as they arrive in the glass, laid out once at their final place. */
internal fun Modifier.arriving(link: StatisticsLink): Modifier = graphicsLayer {
    alpha = StatisticsLink.panelWords(link.progress.value)
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

/**
 * The home chrome under the statistics: composed and measured all the time, so nothing is built when they close;
 * it fades as the glass travels and is not placed at all while the panel stands.
 */
internal fun Modifier.underStatistics(link: StatisticsLink): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) {
        if (!link.covers) placeable.placeWithLayer(0, 0) {
            alpha = 1f - smoothstep(link.progress.value / 0.6f)
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }
    }
}
