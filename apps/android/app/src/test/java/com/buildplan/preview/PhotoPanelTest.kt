package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.photos.FaceOpening
import com.buildplan.preview.photos.FrameSource
import com.buildplan.preview.photos.PhotoFrame
import com.buildplan.preview.photos.PhotoPanel
import com.buildplan.preview.photos.PhotoSide
import com.buildplan.preview.photos.Spot
import com.buildplan.preview.photos.WallFace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** A photo lies where its corners were set, before the wall, and leaves the windows free (OWNER, 1434). */
class PhotoPanelTest {
    private val window = FaceOpening("w1", "window", 2.0, 0.9, 1.5, 1.2)
    private val face = WallFace("wall", PhotoSide.OUTSIDE, null, Vec3(4.0, 0.0, 6.0), Vec3(1.0, 0.0, 0.0), Vec3(0.0, 0.0, 1.0), 6.0, 2.8, 2.8, listOf(window))
    private val marks = listOf(Spot(0.1, 0.1), Spot(0.9, 0.1), Spot(0.9, 0.9), Spot(0.1, 0.9))

    private fun frame(left: Double?, bottom: Double?, w: Double, h: Double, source: FrameSource = FrameSource.WALL, rise: Double = 0.0) =
        PhotoFrame(marks, w, h, left, bottom, source, openingId = if (source == FrameSource.OPENING) "w1" else null, floorRiseM = rise, wallM = 6.0, spanM = 6.0)

    private fun PhotoPanel.places() = List(vertices.size / 5) { i -> List(5) { vertices[i * 5 + it].toDouble() } }
    /** Twice the area of each triangle in the wall's plane, positive where it looks out of the wall. */
    private fun PhotoPanel.turns(): List<Double> = places().let { all -> (indices.indices step 3).map { i ->
        val (a, b, c) = List(3) { all[indices[i + it].toInt()] }
        (b[0] - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (b[1] - a[1])
    } }
    private fun PhotoPanel.area() = turns().sum() / 2

    @Test fun `a photo of the whole wall covers it up to the ceiling but for the window`() {
        val p = PhotoPanel.of(frame(0.0, 0.0, 6.0, 2.8), face)!!
        assertEquals(6.0 * 2.8 - 1.5 * 1.2, p.area(), 1e-4)
        assertTrue(p.turns().all { it > 0 })
        assertEquals(4.0, p.places().minOf { it[0] }, 1e-5)
        assertEquals(10.0, p.places().maxOf { it[0] }, 1e-5)
        assertTrue(p.places().all { abs(it[2] - 6.0 - PhotoPanel.LIFT) < 1e-5 })
        // The picture's first row is the top of the wall.
        assertEquals(0.0, p.places().first { abs(it[1] - 2.8) < 1e-5 }[4], 1e-6)
        assertEquals(1.0, p.places().first { abs(it[1]) < 1e-5 }[4], 1e-6)
    }

    @Test fun `a piece of the wall is covered where its corners were set and nowhere else`() {
        val p = PhotoPanel.of(frame(4.0, 0.5, 1.0, 1.0), face)!!
        assertEquals(1.0, p.area(), 1e-5)
        assertEquals(8.0, p.places().minOf { it[0] }, 1e-5)
        assertEquals(0.5, p.places().minOf { it[1] }, 1e-5)
        assertEquals(4.0, p.left, 1e-9); assertEquals(5.0, p.right, 1e-9)
    }

    @Test fun `marked by its window the photo is of the wall round it`() {
        val p = PhotoPanel.of(frame(2.0, 0.9, 1.5, 1.2, FrameSource.OPENING), face)!!
        assertEquals(6.0 * 2.8 - 1.5 * 1.2, p.area(), 1e-4)
    }

    @Test fun `the floor of the photo lies lower than the finished one`() {
        val p = PhotoPanel.of(frame(0.0, 0.0, 6.0, 2.9, rise = 0.1), face)!!
        assertEquals(0.0, p.places().minOf { it[1] }, 1e-5)
        assertEquals(0.1, p.bottom, 1e-9)
    }

    @Test fun `without a place on the wall there is nothing to lay`() {
        assertNull(PhotoPanel.of(frame(null, null, 1.0, 1.0, FrameSource.TYPED), face))
        // Marks on a wall that has since become shorter.
        assertNull(PhotoPanel.of(frame(6.5, 0.0, 1.0, 1.0), face))
    }

    @Test fun `an older photo of the same place gives way`() {
        val whole = PhotoPanel.of(frame(0.0, 0.0, 6.0, 2.8), face)!!
        val piece = PhotoPanel.of(frame(4.0, 0.5, 1.0, 1.0), face)!!
        assertTrue(whole.covers(piece))
        assertFalse(piece.covers(whole))
    }
}
