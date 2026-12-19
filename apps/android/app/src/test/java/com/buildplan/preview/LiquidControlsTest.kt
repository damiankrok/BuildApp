package com.buildplan.preview

import com.buildplan.preview.ui.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.ceil

class LiquidControlsTest {
    @Test fun stageRailMapsEveryStopAndClampsDragsOutsideTheTrack() {
        for (width in listOf(128f, 280f, 412f, 1440f)) for (density in listOf(1f, 2.75f, 4f)) {
            for (count in listOf(2, 8, 18, 30)) {
                for (i in 0..(count - 1) * 2) {
                    val stop = i / 2f
                    assertEquals(stop, railStop(railX(stop, width, count, density), width, count, density), 0.0001f)
                }
                assertEquals(0f, railStop(-2f, width, count, density), 0f)
                assertEquals(count - 1f, railStop(width + 2f, width, count, density), 0f)
            }
        }
        assertEquals(0f, railStop(3f, 0f, 1, 2f), 0f)
    }

    @Test fun keyboardOnShortScreensLeavesRoomForLinkEntry() {
        assertEquals(104f, SwitcherLayout.anchor(34f, 70f, 560f, 1f), 0f)
        assertEquals(34f, SwitcherLayout.anchor(34f, 70f, 180f, 1f), 0f)
    }

    @Test fun dayPanelsRemainReadableOverAllGreyBackgrounds() {
        for (grey in 0..255) for (ink in listOf(Palette.GlassInk, Palette.GlassMuted, Palette.GlassAccent)) {
            assertTrue(contrastOver(ink, Palette.GlassReading, grey) >= 4.5f)
        }
    }

    @Test fun blurAllocatesLessThanHalfThePreviousAreaOnADenseScreenIncludingPadding() {
        fun area(s: Float): Int {
            val margin = 2 * ceil(3 * 5 * 3 * s).toInt()
            return (ceil(1020 * s).toInt() + margin) * (ceil(396 * s).toInt() + margin)
        }
        assertEquals(0.5f, glassScale(1.5f), 0f)
        assertEquals(135664, area(0.5f))
        assertEquals(59940, area(glassScale(3f)))
    }
}
