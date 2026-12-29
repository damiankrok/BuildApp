package com.buildplan.preview

import com.buildplan.preview.photos.FaceOpening
import com.buildplan.preview.photos.FrameSource
import com.buildplan.preview.photos.Homography
import com.buildplan.preview.photos.HousePhoto
import com.buildplan.preview.photos.LineKind
import com.buildplan.preview.photos.MarkProblem
import com.buildplan.preview.photos.Marks
import com.buildplan.preview.photos.PhotoFrame
import com.buildplan.preview.photos.PhotoLine
import com.buildplan.preview.photos.PhotoPlace
import com.buildplan.preview.photos.PhotoReading
import com.buildplan.preview.photos.PhotoRuler
import com.buildplan.preview.photos.Rectify
import com.buildplan.preview.photos.Spot
import com.buildplan.preview.photos.WallFace
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoRulerTest {
    /** A phone held before a wall: [dx] to the side, [dy] up, [away] back, turned [yaw] and tipped [pitch] degrees. */
    private class Phone(val dx: Double, val dy: Double, val away: Double, yaw: Double, pitch: Double, val w: Int = 3000, val h: Int = 2250) {
        private val y = Math.toRadians(yaw); private val p = Math.toRadians(pitch)
        private val f = w / 2 / tan(Math.toRadians(35.0))
        fun see(s: Spot): Spot {
            val x = s.x - dx; val v = s.y - dy
            val x1 = x * cos(y) - away * sin(y); val z1 = x * sin(y) + away * cos(y)
            val y2 = v * cos(p) - z1 * sin(p); val z2 = v * sin(p) + z1 * cos(p)
            return Spot((w / 2 + f * x1 / z2) / w, (h / 2 - f * y2 / z2) / h)
        }
        fun frame(width: Double, height: Double, left: Double? = 0.0, bottom: Double? = 0.0, source: FrameSource = FrameSource.WALL, wall: Double? = width, rise: Double = 0.0): PhotoFrame {
            val x = left ?: 0.0; val b = bottom ?: 0.0
            return PhotoFrame(listOf(Spot(x, b + height), Spot(x + width, b + height), Spot(x + width, b), Spot(x, b)).map(::see), width, height, left, bottom, source, null, rise, wall)
        }
    }

    private val phones = listOf(Phone(2.0, 1.5, 4.0, 0.0, 0.0), Phone(1.0, 1.6, 4.5, 14.0, 6.0), Phone(3.6, 1.4, 5.0, -22.0, -5.0), Phone(2.1, 1.7, 6.0, 5.0, 10.0, 2250, 3000))

    @Test
    fun `any touch on a slanted photo gives back the metres it was made of`() {
        for (phone in phones) {
            val ruler = PhotoRuler.of(phone.frame(4.0, 2.7), phone.w, phone.h)!!
            for (u in listOf(0.0, 0.42, 1.9, 4.0)) for (v in listOf(0.0, 1.1, 2.7)) {
                val at = ruler.wall(phone.see(Spot(u, v)))!!
                assertEquals(u, at.x, 1e-6)
                assertEquals(v, at.y, 1e-6)
                val back = ruler.photo(Spot(u, v))!!
                assertTrue(hypot(back.x - phone.see(Spot(u, v)).x, back.y - phone.see(Spot(u, v)).y) < 1e-9)
            }
        }
    }

    @Test
    fun `round trips on the faces of real houses`() {
        var tried = 0
        for (e in TestScenes.index.filter { it.key in TestScenes.houses }) {
            val scene = TestScenes.scene(e.key)
            for (wall in scene.objects.filter { it.kind == "wall" }) for (face in WallFace.of(wall, scene)) {
                val height = face.height?.takeIf { it < face.width * 6 } ?: continue
                val phone = Phone(face.width * 0.4, 1.5, maxOf(face.width, height) * 1.3 + 0.6, 9.0, 3.0)
                val ruler = PhotoRuler.of(phone.frame(face.width, height), phone.w, phone.h)
                assertNotNull("${e.key} ${wall.id} ${face.width} x $height", ruler)
                val at = Spot(face.width * 0.3, height * 0.6)
                val r = ruler!!.read(phone.see(at), face.openings)!!
                assertEquals(at.x, r.fromLeft, 1e-6)
                assertEquals(face.width - at.x, r.fromRight!!, 1e-6)
                assertEquals(at.y, r.fromFloor, 1e-6)
                assertFalse(r.outside)
                assertEquals(face.openings.isEmpty(), r.opening == null)
                assertTrue("${e.key} ${wall.id} ${r.error}", r.error in 0.02..0.4)
                tried++
            }
        }
        assertTrue("$tried", tried > 150)
    }

    @Test
    fun `the nearest corner is the one that is nearer`() {
        val phone = phones[1]
        val ruler = PhotoRuler.of(phone.frame(4.0, 2.7), phone.w, phone.h)!!
        val left = ruler.read(phone.see(Spot(0.42, 1.1)))!!
        assertTrue(left.nearLeft)
        assertEquals(0.42, left.fromCorner, 1e-6)
        assertEquals(1.10, left.fromFloor, 1e-6)
        val right = ruler.read(phone.see(Spot(3.65, 1.1)))!!
        assertFalse(right.nearLeft)
        assertEquals(0.35, right.fromCorner, 1e-6)
    }

    @Test
    fun `the nearest opening, beside it, over it, in it`() {
        val window = FaceOpening("w", "window", 1.0, 0.9, 1.2, 1.4)
        val door = FaceOpening("d", "door", 3.0, 0.0, 0.9, 2.1)
        val near = { x: Double, y: Double -> PhotoRuler.nearest(Spot(x, y), listOf(window, door))!! }
        assertEquals("w", near(0.8, 1.2).opening.objectId)
        assertEquals(-0.2, near(0.8, 1.2).across, 1e-9)
        assertEquals(0.0, near(0.8, 1.2).up, 1e-9)
        assertEquals(0.3, near(1.5, 2.6).up, 1e-9)
        assertEquals("d", near(2.8, 1.0).opening.objectId)
        assertTrue(near(1.5, 1.5).inside)
        assertNull(PhotoRuler.nearest(Spot(0.0, 0.0), emptyList()))
    }

    @Test
    fun `marks on a window know the wall, marks on a typed rectangle only themselves`() {
        val phone = phones[1]
        val window = PhotoRuler.of(phone.frame(1.2, 1.4, 1.0, 0.9, FrameSource.OPENING, 4.0), phone.w, phone.h)!!
        val r = window.read(phone.see(Spot(0.4, 1.1)))!!
        assertEquals(0.4, r.fromLeft, 1e-6)
        assertEquals(3.6, r.fromRight!!, 1e-6)
        assertTrue(r.outside)
        val inside = window.read(phone.see(Spot(1.5, 1.5)))!!
        assertTrue("less sure away from the marks", window.read(phone.see(Spot(3.9, 0.1)))!!.error > inside.error)
        val typed = PhotoRuler.of(phone.frame(1.0, 1.0, null, null, FrameSource.TYPED, null), phone.w, phone.h)!!
        val t = typed.read(phone.see(Spot(0.3, 0.2)), listOf(FaceOpening("w", "window", 1.0, 0.9, 1.2, 1.4)))!!
        assertEquals(0.3, t.fromCorner, 1e-6)
        assertEquals(0.7, t.fromRight!!, 1e-6)
        assertNull("its place on the wall is not known, so neither is the window's", t.opening)
    }

    @Test
    fun `the floor laid later is taken off`() {
        val phone = phones[0]
        val ruler = PhotoRuler.of(phone.frame(4.0, 2.85, rise = 0.15), phone.w, phone.h)!!
        val r = ruler.read(phone.see(Spot(0.42, 1.25)), listOf(FaceOpening("w", "window", 1.0, 0.9, 1.2, 1.4)))!!
        assertEquals(1.10, r.fromFloor, 1e-6)
        assertEquals("the sill is 90 cm over the finished floor", 0.0, r.opening!!.up, 1e-9)
        assertEquals(-0.05, ruler.read(phone.see(Spot(1.5, 1.0)), listOf(FaceOpening("w", "window", 1.0, 0.9, 1.2, 1.4)))!!.opening!!.up, 1e-6)
    }

    @Test
    fun `a mark missed by a finger moves the answer less than the error said`() {
        for (phone in phones) {
            val frame = phone.frame(4.0, 2.7)
            val ruler = PhotoRuler.of(frame, phone.w, phone.h)!!
            val said = ruler.read(phone.see(Spot(0.6, 1.1)))!!
            assertTrue("${said.error}", said.error in 0.02..PhotoReading.LOOSE)
            for (i in 0..3) for (d in listOf(Spot(0.0025, 0.0), Spot(-0.0025, 0.0), Spot(0.0, 0.0025), Spot(0.0, -0.0025))) {
                val off = PhotoRuler.of(frame.copy(corners = frame.corners.mapIndexed { k, c -> if (k == i) Spot(c.x + d.x, c.y + d.y) else c }), phone.w, phone.h)!!
                val r = off.read(phone.see(Spot(0.6, 1.1)))!!
                assertTrue(hypot(r.at.x - 0.6, r.at.y - 1.1) <= said.error)
            }
        }
    }

    @Test
    fun `small marks on a big wall say they are loose`() {
        val phone = Phone(4.0, 1.5, 9.0, 12.0, 0.0)
        val ruler = PhotoRuler.of(phone.frame(1.0, 1.2, 5.6, 1.0, FrameSource.OPENING, 8.0), phone.w, phone.h)!!
        assertTrue(ruler.read(phone.see(Spot(0.5, 0.3)))!!.loose)
    }

    @Test
    fun `badly placed marks are refused, each with its reason`() {
        val good = Marks.START
        assertNull(Marks.problem(good, 4 / 3.0))
        assertNull(Marks.problem(good, 3 / 4.0))
        val (a, b, c, d) = good
        assertEquals("two swapped", MarkProblem.CROSSED, Marks.problem(listOf(b, a, c, d), 4 / 3.0))
        assertEquals("crossed the other way", MarkProblem.CROSSED, Marks.problem(listOf(a, c, b, d), 4 / 3.0))
        assertEquals("the photo's mirror", MarkProblem.CROSSED, Marks.problem(listOf(b, a, d, c), 4 / 3.0))
        assertEquals("upside down is a photo turned over, not a mistake", null, Marks.problem(listOf(c, d, a, b), 4 / 3.0))
        assertEquals(MarkProblem.IN_LINE, Marks.problem(listOf(Spot(0.1, 0.1), Spot(0.5, 0.11), Spot(0.9, 0.12), Spot(0.1, 0.8)), 4 / 3.0))
        assertEquals("all in one line", MarkProblem.IN_LINE, Marks.problem(listOf(Spot(0.1, 0.5), Spot(0.35, 0.5), Spot(0.6, 0.5), Spot(0.9, 0.5)), 1.0))
        assertEquals(MarkProblem.TOO_SMALL, Marks.problem(listOf(Spot(0.5, 0.5), Spot(0.52, 0.5), Spot(0.52, 0.52), Spot(0.5, 0.52)), 1.0))
        assertEquals("one on another", MarkProblem.TOO_SMALL, Marks.problem(listOf(a, a, c, d), 1.0))
        assertEquals("one inside the others", MarkProblem.CROSSED, Marks.problem(listOf(a, b, Spot(0.4, 0.3), d), 1.0))
        assertEquals(MarkProblem.OUTSIDE, Marks.problem(listOf(Spot(-2.0, 0.1), b, c, d), 1.0))
        assertEquals(MarkProblem.OUTSIDE, Marks.problem(listOf(Spot(Double.NaN, 0.1), b, c, d), 1.0))
        val frame = PhotoFrame(listOf(b, a, c, d), 4.0, 2.7, 0.0, 0.0, FrameSource.WALL)
        assertNull("nothing is measured with them", PhotoRuler.of(frame, 4000, 3000))
        assertNull(PhotoRuler.of(frame.copy(corners = good), 0, 0))
        assertNull(Homography.of(List(4) { a }, good))
    }

    @Test
    fun `a line's distance, and the line nearest to a touch`() {
        val power = PhotoLine("a", LineKind.ELECTRIC, listOf(Spot(1.0, 0.3), Spot(1.0, 2.5)))
        val water = PhotoLine("b", LineKind.WATER, listOf(Spot(0.0, 0.5), Spot(3.0, 0.5)))
        assertEquals(0.25, power.distance(Spot(1.25, 1.0))!!, 1e-9)
        assertEquals(0.5, power.distance(Spot(1.3, 2.9))!!, 1e-9)
        val phone = phones[1]
        val r = PhotoRuler.of(phone.frame(4.0, 2.7), phone.w, phone.h)!!.read(phone.see(Spot(1.2, 1.4)), emptyList(), listOf(water, power))!!
        assertEquals("a", r.line!!.line.id)
        assertEquals(0.2, r.line!!.distance, 1e-6)
    }

    @Test
    fun `new marks keep the drawn lines on the photo`() {
        val phone = phones[1]
        val line = PhotoLine("a", LineKind.ELECTRIC, listOf(Spot(1.0, 0.3), Spot(1.0, 2.5)))
        val photo = HousePhoto("p", "p.jpg", phone.w, phone.h, null, 1, PhotoPlace("w"), frame = phone.frame(4.0, 2.7), lines = listOf(line))
        val where = line.points.map { photo.ruler()!!.photo(it)!! }
        // The owner took a tape measure to the wall: it is 4,20 m long.
        val longer = photo.framed(photo.frame!!.copy(widthM = 4.2, wallM = 4.2))
        assertEquals(1.05, longer.lines.single().points[0].x, 1e-6)
        longer.lines.single().points.forEachIndexed { i, p -> longer.ruler()!!.photo(p)!!.let { assertTrue(hypot(it.x - where[i].x, it.y - where[i].y) < 1e-9) } }
        assertTrue(photo.framed(null).lines.isEmpty())
        assertEquals("refused marks change nothing", photo, photo.framed(photo.frame!!.copy(corners = photo.frame!!.corners.let { listOf(it[1], it[0], it[2], it[3]) })))
    }

    @Test
    fun `a straightened photo is the wall seen straight on`() {
        val phone = Phone(2.0, 1.4, 4.0, 18.0, 4.0, 600, 450)
        val ruler = PhotoRuler.of(phone.frame(4.0, 2.7), phone.w, phone.h)!!
        // Paint the photo by what the wall has there: red to the left of 1 m, green above 1.5 m.
        val pixels = IntArray(phone.w * phone.h) { i ->
            val at = ruler.wall(Spot((i % phone.w + 0.5) / phone.w, (i / phone.w + 0.5) / phone.h))
            if (at == null) 0 else (0xFF shl 24) or (if (at.x < 1.0) 0xFF0000 else 0) or (if (at.y > 1.5) 0x00FF00 else 0)
        }
        val s = Rectify.of(pixels, phone.w, phone.h, ruler, 0.0, 4.0, 0.0, 2.7, 400)!!
        assertEquals(400, s.width)
        assertEquals(270, s.height)
        fun at(u: Double, v: Double) = s.pixels[((2.7 - v) / 2.7 * s.height).toInt() * s.width + (u / 4.0 * s.width).toInt()] and 0xFFFFFF
        assertEquals(0xFF0000, at(0.9, 1.4))
        assertEquals(0xFFFF00, at(0.9, 1.6))
        assertEquals(0x00FF00, at(1.1, 1.6))
        assertEquals(0x000000, at(1.1, 1.4))
        val beyond = Rectify.of(pixels, phone.w, phone.h, ruler, -30.0, 4.0, 0.0, 2.7, 400)!!
        assertEquals("the photo does not reach there", 0, beyond.pixels[beyond.width * (beyond.height / 2)])
        assertTrue(abs(beyond.pixels.last()) != 0)
    }
}
