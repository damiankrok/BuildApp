package com.buildplan.preview

import com.buildplan.preview.photos.CaptureDesk
import com.buildplan.preview.photos.FrameSource
import com.buildplan.preview.photos.HousePhoto
import com.buildplan.preview.photos.JpegSize
import com.buildplan.preview.photos.LineKind
import com.buildplan.preview.photos.Marks
import com.buildplan.preview.photos.PhotoBook
import com.buildplan.preview.photos.PhotoFrame
import com.buildplan.preview.photos.PhotoImport
import com.buildplan.preview.photos.PhotoKind
import com.buildplan.preview.photos.PhotoLine
import com.buildplan.preview.photos.PhotoLoad
import com.buildplan.preview.photos.PhotoPlace
import com.buildplan.preview.photos.PhotoSave
import com.buildplan.preview.photos.PhotoSide
import com.buildplan.preview.photos.PhotoStore
import com.buildplan.preview.photos.PhotoTurn
import com.buildplan.preview.photos.Spot
import com.buildplan.preview.progress.HouseId
import java.io.File
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PhotoStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val root by lazy { tmp.newFolder("photos") }
    private val house = HouseId("m-house")
    private val key = "house-v2"

    /** The headers of a JPEG of this size, and nothing after them. */
    private fun jpeg(w: Int, h: Int): ByteArray = listOf(
        0xFF, 0xD8, 0xFF, 0xE0, 0, 4, 1, 2,
        0xFF, 0xC0, 0, 11, 8, h shr 8, h and 255, w shr 8, w and 255, 1, 1, 0x11, 0,
        0xFF, 0xDA, 0, 2,
    ).map { it.toByte() }.toByteArray()

    private fun picture(name: String, w: Int = 40, h: Int = 30, k: String = key): File =
        PhotoStore(root).picture(k, name).apply { parentFile!!.mkdirs(); writeBytes(jpeg(w, h)) }

    private val full = HousePhoto(
        "p1", "p1.jpg", 3000, 2250, 1_700_000_000_000, 1_700_000_100_000,
        PhotoPlace("wall-1", PhotoSide.ROOM, "room-2", 90.0, "Ściana wewnętrzna, Salon"),
        setOf(PhotoKind.WATER, PhotoKind.ELECTRIC), "puszka nad blatem",
        PhotoFrame(Marks.START, 4.1, 2.72, 0.0, 0.0, FrameSource.WALL, null, 0.12, 4.1),
        listOf(PhotoLine("l1", LineKind.ELECTRIC, listOf(Spot(0.42, 1.1), Spot(0.42, 2.7)), "kuchenka")),
    )
    private val plain = HousePhoto("p2", "p2.jpg", 100, 200, null, 1_700_000_200_000, PhotoPlace("slab-1"))
    private val book get() = PhotoBook(house, key, listOf(full, plain))

    @Test
    fun `a book comes back as it was saved, and equal books are equal bytes`() {
        val store = PhotoStore(root)
        assertEquals(PhotoLoad.Missing, store.load(key, house))
        assertEquals(PhotoSave.Saved, store.save(book))
        assertEquals(book, (PhotoStore(root).load(key, house) as PhotoLoad.Loaded).book)
        assertEquals(PhotoStore.encode(book), File(store.folder(key), PhotoStore.RECORD).readText())
        assertFalse(File(store.folder(key), "photos.json.tmp").exists())
        assertTrue("the folder is the scene key", File(root, key).isDirectory)
    }

    @Test
    fun `a damaged record is set aside and every picture stays`() {
        val store = PhotoStore(root)
        store.save(book)
        picture("p1.jpg", 3000, 2250); picture("p2.jpg", 100, 200)
        val record = File(store.folder(key), PhotoStore.RECORD)
        val torn = record.readText().take(300)
        record.writeText(torn)
        val found = PhotoStore(root).load(key, house) as PhotoLoad.Rebuilt
        assertEquals(torn, found.keptAs!!.readText())
        assertEquals(listOf("p1.jpg" to 3000, "p2.jpg" to 100), found.book.photos.map { it.file to it.width })
        assertTrue(found.book.photos.all { it.place.objectId == null })
        assertFalse(record.exists())
    }

    @Test
    fun `pictures without any record are found too`() {
        picture("a.jpg")
        val found = PhotoStore(root).load(key, house) as PhotoLoad.Rebuilt
        assertNull(found.keptAs)
        assertEquals("a", found.book.photos.single().id)
    }

    @Test
    fun `one broken entry costs only its words, and the record is copied aside first`() {
        val store = PhotoStore(root)
        store.save(book)
        picture("p1.jpg"); picture("p2.jpg", 100, 200)
        val record = File(store.folder(key), PhotoStore.RECORD)
        record.writeText(record.readText().replace("\"width\": 100", "\"width\": \"wide\""))
        val before = record.readText()
        val again = PhotoStore(root)
        val r = again.load(key, house) as PhotoLoad.Loaded
        assertEquals(1, r.dropped)
        assertEquals(before, r.keptAs!!.readText())
        assertEquals(full, r.book.photos[0])
        assertEquals("p2.jpg", r.book.photos[1].file)
        assertEquals(PhotoSave.Saved, again.save(r.book))
    }

    @Test
    fun `broken marks are left out and said, the photo stays`() {
        val store = PhotoStore(root)
        store.save(book)
        val record = File(store.folder(key), PhotoStore.RECORD)
        record.writeText(record.readText().replace("\"widthM\": 4.1", "\"widthM\": -4.1"))
        val r = PhotoStore(root).load(key, house) as PhotoLoad.Loaded
        assertEquals(1, r.dropped)
        assertNotNull(r.keptAs)
        assertNull(r.book.photo("p1")!!.frame)
        assertEquals("puszka nad blatem", r.book.photo("p1")!!.note)
    }

    @Test
    fun `a newer record is neither read nor overwritten, nor is one that changed underneath`() {
        val store = PhotoStore(root)
        store.save(book)
        val record = File(store.folder(key), PhotoStore.RECORD)
        record.writeText(record.readText().replace("\"schemaVersion\": 1", "\"schemaVersion\": 7"))
        assertTrue("changed since", store.save(book) is PhotoSave.Failed)
        val fresh = PhotoStore(root)
        assertEquals(PhotoLoad.Unsupported(7), fresh.load(key, house))
        assertTrue(fresh.save(book) is PhotoSave.Failed)
        assertTrue(record.readText().contains(": 7"))
        assertTrue("never read, never written", PhotoStore(root).save(book) is PhotoSave.Failed)
    }

    @Test
    fun `another house's record under this key is set aside`() {
        PhotoStore(root).save(PhotoBook(HouseId("m-other"), key, listOf(plain)))
        assertTrue((PhotoStore(root).load(key, house) as PhotoLoad.Rebuilt).keptAs!!.isFile)
    }

    @Test
    fun `sweeping takes what unfinished imports left and nothing a photo uses`() {
        val store = PhotoStore(root)
        store.save(book)
        picture("p1.jpg"); picture("p2.jpg"); picture("gone.jpg"); picture("undo.jpg")
        File(store.folder(key), "x.part").writeText("half"); File(store.folder(key), "x.raw.part").writeText("half")
        assertEquals(3, store.sweep(book, keep = setOf("undo.jpg")))
        assertEquals(setOf("p1.jpg", "p2.jpg", "undo.jpg", "photos.json"), store.folder(key).list()!!.toSet())
    }

    @Test
    fun `a house delivered anew brings its photos along, a living one keeps its own`() {
        val store = PhotoStore(root)
        store.save(book.copy(sceneKey = "house-v1"))
        picture("p1.jpg", k = "house-v1")
        assertFalse("the old one can still be opened", store.adopt(key, house, setOf("house-v1", key)))
        assertFalse("another house's", store.adopt(key, HouseId("m-other"), setOf(key)))
        assertTrue(store.adopt(key, house, setOf(key)))
        val r = store.load(key, house) as PhotoLoad.Loaded
        assertEquals(listOf(full, plain), r.book.photos)
        assertEquals(key, r.book.sceneKey)
        assertTrue(store.picture(key, "p1.jpg").isFile)
        assertFalse("never over photos that are already here", store.adopt(key, house, setOf(key)))
    }

    @Test
    fun `a key no folder can carry gets a safe one`() {
        assertEquals("marcowki-c-v35501", PhotoStore.folderName("marcowki-c-v35501"))
        for (k in listOf("../up", "a/b", "", ".hidden", "ż ó", "x".repeat(200))) assertTrue(k, Regex("[a-z0-9-]{1,64}").matches(PhotoStore.folderName(k)))
        assertTrue(PhotoStore.folderName("a/b") != PhotoStore.folderName("a-b"))
    }

    @Test
    fun `a full phone is told apart`() {
        assertTrue(PhotoStore.saysFull(java.io.IOException("write failed", java.io.IOException("ENOSPC (No space left on device)"))))
        assertFalse(PhotoStore.saysFull(java.io.IOException("denied")))
    }

    @Test
    fun `removing and putting back leaves the book as it was`() {
        val b = book.remove("p1")
        assertEquals(listOf(plain), b.photos)
        assertEquals(book, b.insert(0, full))
        assertEquals(listOf(full), book.loose { it == "slab-1" })
        assertEquals(listOf(full), book.of("wall-1"))
    }

    @Test
    fun `the camera's note survives the app, and half a picture is no picture`() {
        val dir = File(root, "camera")
        val place = PhotoPlace("wall-1", PhotoSide.ROOM, "room-2", 90.0, "Ściana")
        val (pending, file) = CaptureDesk(dir).begin(key, house.value, place)
        assertNull("the camera has written nothing", CaptureDesk(dir).taken())
        file.writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
        assertNull(CaptureDesk(dir).taken())
        file.writeBytes(jpeg(4000, 3000))
        assertEquals(pending, CaptureDesk(dir).taken())
        assertEquals(place, CaptureDesk(dir).taken()!!.place)
        CaptureDesk(dir).begin(key, house.value, place)
        assertFalse("one camera, one picture", file.exists())
        CaptureDesk(dir).clear()
        assertNull(CaptureDesk(dir).pending())
        assertEquals(0, dir.list()!!.size)
    }

    @Test
    fun `a jpeg says its size, anything else says nothing`() {
        assertEquals(4000 to 3000, JpegSize.of(tmp.newFile().apply { writeBytes(jpeg(4000, 3000)) }))
        assertNull(JpegSize.of(tmp.newFile().apply { writeText("hello, not a picture") }))
        assertNull(JpegSize.of(tmp.newFile()))
    }

    @Test
    fun `the eight ways a phone can be held`() {
        assertEquals(listOf(0, 0, 180, 180, 270, 90, 90, 270), (1..8).map { PhotoTurn.of(it).degrees })
        assertEquals(listOf(2, 4, 5, 7), (1..8).filter { PhotoTurn.of(it).mirrored })
        assertEquals(listOf(5, 6, 7, 8), (1..8).filter { PhotoTurn.of(it).sideways })
        assertEquals(PhotoTurn.NONE, PhotoTurn.of(0)); assertEquals(PhotoTurn.NONE, PhotoTurn.of(77))
        assertEquals(1, PhotoTurn.sample(4000, 3000, 3000))
        assertEquals(4, PhotoTurn.sample(16320, 12240, 3000))
        assertEquals(2, PhotoTurn.sample(6000, 1000, 3000))
    }

    @Test
    fun `when it was taken, in the phone's own time unless the picture says otherwise`() {
        val zone = ZoneId.of("Europe/Warsaw")
        assertEquals(Instant.parse("2026-05-03T10:15:00Z").toEpochMilli(), PhotoImport.takenAt("2026:05:03 12:15:00", null, zone))
        assertEquals(Instant.parse("2026-05-03T02:15:00Z").toEpochMilli(), PhotoImport.takenAt("2026:05:03 12:15:00", "+10:00", zone))
        for (bad in listOf(null, "", "0000:00:00 00:00:00", "yesterday", "2026:13:45 12:00:00")) assertNull(PhotoImport.takenAt(bad, null, zone))
    }
}
