package com.buildplan.preview

import com.buildplan.preview.photos.FaceOpening
import com.buildplan.preview.photos.FrameSource
import com.buildplan.preview.photos.HousePhoto
import com.buildplan.preview.photos.LineKind
import com.buildplan.preview.photos.MarkDraft
import com.buildplan.preview.photos.MarkLack
import com.buildplan.preview.photos.MarkTarget
import com.buildplan.preview.photos.Marks
import com.buildplan.preview.photos.PhotoFrame
import com.buildplan.preview.photos.PhotoLine
import com.buildplan.preview.photos.PhotoPlace
import com.buildplan.preview.photos.PhotoReading
import com.buildplan.preview.photos.PhotoRuler
import com.buildplan.preview.photos.PhotoSide
import com.buildplan.preview.photos.Spot
import com.buildplan.preview.photos.WallFace
import com.buildplan.preview.photos.LineDistance
import com.buildplan.preview.ui.PhotoDistance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a touch on a photo is told as, and what the fields of the marks mean. */
class PhotoWordsTest {
    private fun reading(left: Double, right: Double?, floor: Double, line: LineDistance? = null, error: Double = 0.03) =
        PhotoReading(Spot(left, floor), left, right, floor, null, line, error, false)

    @Test
    fun `centimetres as on a tape, metres once there are many`() {
        assertEquals("42 cm", PhotoDistance.text(0.42))
        assertEquals("110 cm", PhotoDistance.text(1.1))
        assertEquals("299 cm", PhotoDistance.text(2.994))
        assertEquals("3,00 m", PhotoDistance.text(2.996))
        assertEquals("4,15 m", PhotoDistance.text(-4.151))
        assertEquals("0 cm", PhotoDistance.text(0.001))
    }

    @Test
    fun `the corner said is the nearer one`() {
        assertEquals(PhotoDistance.Figure(0.42, R.string.photo_from_left), PhotoDistance.corner(reading(0.42, 3.6, 1.1), true))
        assertEquals(PhotoDistance.Figure(0.35, R.string.photo_from_right), PhotoDistance.corner(reading(3.65, 0.35, 1.1), true))
        assertEquals(R.string.photo_from_left_marks, PhotoDistance.corner(reading(0.2, 0.8, 1.1), false).words)
        assertEquals(R.string.photo_from_right_marks, PhotoDistance.corner(reading(0.7, 0.3, 1.1), false).words)
        assertEquals("round the corner", R.string.photo_past_corner, PhotoDistance.corner(reading(-0.3, 4.3, 1.1), true).words)
        assertEquals(R.string.photo_past_corner, PhotoDistance.corner(reading(4.3, -0.3, 1.1), true).words)
        assertEquals("a finger's error is still the corner", R.string.photo_from_left, PhotoDistance.corner(reading(-0.01, 4.0, 1.1), true).words)
        assertEquals(PhotoDistance.Figure(1.1, R.string.photo_from_floor), PhotoDistance.floor(reading(0.4, 1.0, 1.1), true))
        assertEquals(R.string.photo_under_floor, PhotoDistance.floor(reading(0.4, 1.0, -0.2), true).words)
        assertEquals(R.string.photo_from_bottom_marks, PhotoDistance.floor(reading(0.4, 1.0, 0.2), false).words)
    }

    @Test
    fun `beside, over and under each kind of opening`() {
        fun said(kind: String, x: Double, y: Double) = PhotoDistance.opening(PhotoRuler.nearest(Spot(x, y), listOf(FaceOpening("o", kind, 1.0, 0.9, 1.2, 1.4)))!!)
        assertEquals(R.string.photo_left_of_window, said("window", 0.8, 1.0).words)
        assertEquals(0.2, -said("window", 0.8, 1.0).numbers.single(), 1e-9)
        assertEquals(R.string.photo_right_of_door, said("door", 2.5, 1.0).words)
        assertEquals(R.string.photo_over_opening, said("opening", 1.5, 2.5).words)
        assertEquals(R.string.photo_under_window, said("window", 1.5, 0.5).words)
        assertEquals(R.string.photo_in_door, said("door", 1.5, 1.5).words)
        assertEquals(R.string.photo_right_over_window, said("window", 2.5, 2.5).words)
        assertEquals(R.string.photo_left_under_door, said("door", 0.5, 0.5).words)
        assertEquals(2, said("window", 2.5, 2.5).numbers.size)
        assertEquals("half a centimetre is touching it", R.string.photo_in_window, said("window", 0.997, 1.0).words)
    }

    @Test
    fun `a line within the error and a hand's breadth is a warning`() {
        val line = PhotoLine("a", LineKind.ELECTRIC, listOf(Spot(0.0, 0.0), Spot(1.0, 0.0)))
        assertTrue(PhotoDistance.danger(reading(0.4, 1.0, 1.0, LineDistance(line, 0.07))))
        assertFalse(PhotoDistance.danger(reading(0.4, 1.0, 1.0, LineDistance(line, 0.09))))
        assertTrue("the less sure, the farther", PhotoDistance.danger(reading(0.4, 1.0, 1.0, LineDistance(line, 0.09), error = 0.06)))
        assertFalse(PhotoDistance.danger(reading(0.4, 1.0, 1.0)))
    }

    private val scene by lazy { TestScenes.scene(TestScenes.index.first { it.showcase != null }.key) }
    private val face: WallFace by lazy { scene.objects.asSequence().filter { it.kind == "wall" }.flatMap { WallFace.of(it, scene) }.first { it.side == PhotoSide.ROOM && it.height != null && it.openings.any { o -> o.kind == "window" } } }
    private val photo = HousePhoto("p", "p.jpg", 4000, 3000, null, 1, PhotoPlace("w"))

    @Test
    fun `a new draft starts with the wall as the model has it`() {
        val d = MarkDraft.of(photo, face)
        assertEquals(MarkTarget.Wall, d.target)
        assertNull(d.lack())
        val f = d.frame(face)!!
        assertEquals(face.width, f.widthM, 0.005)
        assertEquals(face.height!!, f.heightM, 0.005)
        assertTrue(f.placed)
        assertFalse(f.measured)
        assertEquals(1.0, f.toModel, 0.01)
        assertEquals("saved and opened again it says the same", d, MarkDraft.of(photo.copy(frame = f), face))
    }

    @Test
    fun `a tape measure is believed over the model, and laid on the model's wall all the same`() {
        val d = MarkDraft.of(photo, face).copy(width = "4,20", height = "270")
        val f = d.frame(face)!!
        assertEquals(4.2, f.widthM, 1e-9)
        assertEquals("centimetres are understood", 2.7, f.heightM, 1e-9)
        assertTrue(f.measured)
        assertEquals(face.width, 4.2 * f.toModel, 1e-9)
        assertFalse(f.stale(face))
        val a = PhotoRuler.of(f, 4000, 3000)!!.read(Spot(0.5, 0.5))!!
        val b = PhotoRuler.of(f.copy(measured = false), 4000, 3000)!!.read(Spot(0.5, 0.5))!!
        assertTrue("and it is surer", a.error <= b.error)
    }

    @Test
    fun `a raw floor makes the model's wall higher, a measured height is left alone`() {
        val d = MarkDraft.of(photo, face).copy(rawFloor = true)
        assertEquals(MarkLack.RISE, d.lack())
        assertNull(d.frame(face))
        val f = d.copy(rise = "12").frame(face)!!
        assertEquals(0.12, f.floorRiseM, 1e-9)
        assertEquals(face.height!! + 0.12, f.heightM, 0.005)
        assertEquals("the height shown is the model's again", d.copy(rise = "12"), MarkDraft.of(photo.copy(frame = f), face))
        assertEquals(2.9, d.copy(rise = "12", height = "2,90").frame(face)!!.heightM, 1e-9)
        assertEquals(MarkLack.RISE, d.copy(rise = "120").lack())
    }

    @Test
    fun `marks on a window take its place on the wall, on anything else what the owner says`() {
        val window = face.openings.first { it.kind == "window" }
        val d = MarkDraft.of(photo, face).aimedAt(MarkTarget.Opening(window.objectId), face)
        val f = d.frame(face)!!
        assertEquals(window.left, f.left!!, 1e-9)
        assertEquals(face.width, f.wallM!!, 1e-9)
        val other = d.aimedAt(MarkTarget.Other, face)
        assertEquals(MarkLack.WIDTH, other.lack())
        assertEquals(MarkLack.HEIGHT, other.copy(width = "1").lack())
        val loose = other.copy(width = "1", height = "0,8").frame(face)!!
        assertFalse(loose.placed)
        val placed = other.copy(width = "1", height = "0,8", left = "0,5", bottom = "0").frame(face)!!
        assertTrue(placed.placed)
        assertEquals(face.width, placed.wallM!!, 1e-9)
        assertFalse("without a wall there is nowhere to place it", other.copy(width = "1", height = "0,8", left = "0,5", bottom = "0").frame(null)!!.placed)
    }

    @Test
    fun `hung on another face the marks stay on the photo and count anew`() {
        val f = MarkDraft.of(photo, face).frame(face)!!
        val back = WallFace.of(scene.objectById(face.wallId)!!, scene).first { it.normal dot face.normal < 0 && it.height != null }
        assertEquals(back.width, f.on(back).wallM!!, 1e-9)
        val window = MarkDraft.of(photo, face).aimedAt(MarkTarget.Opening(face.openings.first { it.kind == "window" }.objectId), face).frame(face)!!
        assertEquals("the same window, from the garden", back.openings.first { it.objectId == window.openingId }.left, window.on(back).left!!, 1e-9)
        val nowhere = window.on(null)
        assertEquals(FrameSource.TYPED, nowhere.source)
        assertFalse(nowhere.placed)
        assertEquals(window.widthM, nowhere.widthM, 1e-9)
        assertEquals(window.corners, nowhere.corners)
    }

    @Test
    fun `a wall made longer since is noticed`() {
        val f = PhotoFrame(Marks.START, face.width, 2.7, 0.0, 0.0, FrameSource.WALL, null, 0.0, face.width, false, face.width)
        assertFalse(f.stale(face))
        assertTrue(f.copy(spanM = face.width - 0.3).stale(face))
        assertFalse(f.copy(spanM = face.width - 0.3).stale(null))
    }

    @Test
    fun `nonsense in a field is nothing`() {
        for (t in listOf("", "x", "-1", "0", "1e9", "NaN", ",")) assertNull(t, MarkDraft.size(t))
        assertEquals(2.7, MarkDraft.size(" 2.70 ")!!, 1e-9)
    }
}
