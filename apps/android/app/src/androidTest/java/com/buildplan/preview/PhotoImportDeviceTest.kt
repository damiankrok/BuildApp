package com.buildplan.preview

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.buildplan.preview.photos.CaptureDesk
import com.buildplan.preview.photos.ImportResult
import com.buildplan.preview.photos.PhotoImport
import com.buildplan.preview.photos.PhotoPlace
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What only the phone's own decoder and file provider can show: a picture comes in upright, small enough and without its place. */
@RunWith(AndroidJUnit4::class)
class PhotoImportDeviceTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(app.cacheDir, "photo-import-test").apply { deleteRecursively(); mkdirs() }
    private val folder = File(dir, "house")

    @After fun clean() { dir.deleteRecursively() }

    /** Red at the left top of the picture as the sensor wrote it. */
    private fun taken(width: Int, height: Int, orientation: Int): File {
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(b).apply { drawColor(Color.BLUE); drawRect(0f, 0f, width / 4f, height / 4f, Paint().apply { color = Color.RED }) }
        val f = File(dir, "taken-$orientation.jpg")
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        ExifInterface(f.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, "$orientation")
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:05:03 12:15:00")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "50/1,3/1,0/1"); setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "19/1,56/1,0/1"); setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "E")
            setAttribute(ExifInterface.TAG_MODEL, "a phone")
            saveAttributes()
        }
        return f
    }

    private fun bring(f: File) = PhotoImport.run(folder) { f.inputStream() }

    @Test fun aSidewaysPictureStandsUprightAndForgetsWhereItWas() {
        val p = (bring(taken(4000, 3000, 6)) as ImportResult.Done).picture
        assertEquals("a quarter turn, its long side 3000", 2250 to 3000, p.width to p.height)
        val b = BitmapFactory.decodeFile(p.file.path)
        assertEquals(p.width to p.height, b.width to b.height)
        // Turned clockwise the left top corner has become the right top one.
        assertTrue(Color.red(b.getPixel(b.width - 100, 100)) > 200 && Color.blue(b.getPixel(b.width - 100, 100)) < 60)
        assertTrue(Color.blue(b.getPixel(100, 100)) > 200)
        val exif = ExifInterface(p.file.path)
        assertFalse(exif.getLatLong(FloatArray(2)))
        for (tag in listOf(ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_MODEL, ExifInterface.TAG_DATETIME_ORIGINAL)) assertNull(tag, exif.getAttribute(tag))
        assertEquals(LocalDateTime.of(2026, 5, 3, 12, 15).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), p.takenAtMs)
        assertEquals("nothing half-done beside it", listOf(p.file.name), folder.list()!!.toList())
    }

    @Test fun aSmallUprightPictureKeepsItsSizeButNotItsPlace() {
        val p = (bring(taken(800, 600, 1)) as ImportResult.Done).picture
        assertEquals(800 to 600, p.width to p.height)
        assertNull(ExifInterface(p.file.path).getAttribute(ExifInterface.TAG_GPS_LATITUDE))
    }

    @Test fun whatIsNoPictureLeavesNothing() {
        val f = File(dir, "note.txt").apply { writeText("not a picture") }
        assertEquals(ImportResult.Failed.NOT_A_PICTURE, bring(f))
        assertEquals(0, folder.list()!!.size)
        assertEquals(ImportResult.Failed.UNREADABLE, PhotoImport.run(folder) { null })
    }

    @Test fun theCameraIsGivenOneFileItCanWrite() {
        val desk = CaptureDesk(File(app.filesDir, "photo-camera"))
        val (_, file) = desk.begin("house", "m-house", PhotoPlace("wall"))
        try {
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.photos", file)
            app.contentResolver.openOutputStream(uri)!!.use { taken(400, 300, 1).inputStream().copyTo(it) }
            assertEquals("wall", desk.taken()!!.objectId)
        } finally {
            desk.clear()
        }
    }
}
