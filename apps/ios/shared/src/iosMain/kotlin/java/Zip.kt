@file:OptIn(ExperimentalForeignApi::class)
package java.util.zip

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.cinterop.*
import platform.zlib.*

class ZipException(m: String) : IOException(m)
class CRC32 {
    private var c = 0uL
    val value: Long get() = c.toLong()
    fun reset() { c = 0uL }
    fun update(b: ByteArray, off: Int = 0, n: Int = b.size - off) { if (n > 0) b.usePinned { c = crc32(c, it.addressOf(off).reinterpret(), n.convert()) } }
    fun update(b: java.nio.ByteBuffer) { update(b.bytes, b.base + b.position(), b.remaining()); b.position(b.limit()) }
}
class ZipEntry(val name: String) { val isDirectory get() = name.endsWith("/"); var time = 0L; var size = -1L; internal var crc = 0L; internal var packed = 0L; internal var at = 0L }

private fun le(v: Long, n: Int) = ByteArray(n) { (v ushr (8 * it)).toByte() }
private fun ByteArray.num(at: Int, n: Int): Long { var v = 0L; for (i in n - 1 downTo 0) v = (v shl 8) or (this[at + i].toLong() and 255); return v }

/** One pass of zlib over pieces; the state lives on the native heap until [close]. */
private class Flow(private val packing: Boolean) {
    private val z = nativeHeap.alloc<z_stream>().also { platform.posix.memset(it.ptr, 0, sizeOf<z_stream>().convert()) }
    private val room = ByteArray(1 shl 16)
    private var open = true
    init {
        val r = if (packing) deflateInit2_(z.ptr, 6, Z_DEFLATED, -15, 8, Z_DEFAULT_STRATEGY, ZLIB_VERSION, sizeOf<z_stream>().toInt()) else inflateInit2_(z.ptr, -15, ZLIB_VERSION, sizeOf<z_stream>().toInt())
        if (r != Z_OK) throw ZipException("zlib $r")
    }
    var over = false; private set
    /** Takes from [b], gives what came of it; answers how much of [b] was used. */
    fun run(b: ByteArray, off: Int, n: Int, last: Boolean, out: (ByteArray, Int) -> Unit): Int {
        val source = if (b.isEmpty()) ByteArray(1) else b
        return source.usePinned { s -> room.usePinned { o ->
            z.next_in = s.addressOf(minOf(off, source.size - 1)).reinterpret(); z.avail_in = n.convert()
            while (true) {
                z.next_out = o.addressOf(0).reinterpret(); z.avail_out = room.size.convert()
                val r = if (packing) deflate(z.ptr, if (last) Z_FINISH else Z_NO_FLUSH) else inflate(z.ptr, Z_NO_FLUSH)
                val made = room.size - z.avail_out.toInt()
                if (made > 0) out(room, made)
                if (r == Z_STREAM_END) { over = true; break }
                if (r != Z_OK && r != Z_BUF_ERROR) throw ZipException("zlib $r")
                if (z.avail_out > 0u && (z.avail_in == 0u)) break
                if (r == Z_BUF_ERROR && made == 0) break
            }
            n - z.avail_in.toInt()
        } }
    }
    fun close() { if (open) { open = false; if (packing) deflateEnd(z.ptr) else inflateEnd(z.ptr); nativeHeap.free(z.rawPtr) } }
}

class ZipOutputStream(private val to: OutputStream) : OutputStream() {
    private val all = ArrayList<ZipEntry>(); private var now: ZipEntry? = null; private var flow: Flow? = null; private var crc = CRC32(); private var at = 0L; private var over = false
    private fun out(b: ByteArray, n: Int = b.size) { to.write(b, 0, n); at += n }
    fun setLevel(l: Int) {}
    fun putNextEntry(e: ZipEntry) {
        closeEntry(); e.at = at; e.size = 0; all.add(e); now = e; crc = CRC32(); flow = Flow(true)
        val name = e.name.encodeToByteArray()
        // Sizes come after the data (bit 3), names are UTF-8 (bit 11).
        out(le(0x04034b50, 4) + le(20, 2) + le(0x0808, 2) + le(8, 2) + le(0, 2) + le(0x21, 2) + ByteArray(12) + le(name.size.toLong(), 2) + le(0, 2) + name)
    }
    override fun write(b: ByteArray, off: Int, len: Int) {
        val e = now ?: throw ZipException("no entry"); if (len == 0) return
        crc.update(b, off, len); e.size += len
        requireNotNull(flow).run(b, off, len, false) { p, n -> out(p, n); e.packed += n }
    }
    fun closeEntry() {
        val e = now ?: return; now = null
        flow?.run { run(ByteArray(0), 0, 0, true) { p, n -> out(p, n); e.packed += n }; close() }; flow = null
        e.crc = crc.value
        out(le(0x08074b50, 4) + le(e.crc, 4) + le(e.packed, 4) + le(e.size, 4))
    }
    fun finish() {
        if (over) return
        closeEntry(); over = true; val start = at
        for (e in all) { val name = e.name.encodeToByteArray()
            out(le(0x02014b50, 4) + le(20, 2) + le(20, 2) + le(0x0808, 2) + le(8, 2) + le(0, 2) + le(0x21, 2) + le(e.crc, 4) + le(e.packed, 4) + le(e.size, 4) + le(name.size.toLong(), 2) + ByteArray(12) + le(e.at, 4) + name) }
        val size = at - start
        out(le(0x06054b50, 4) + ByteArray(4) + le(all.size.toLong(), 2) + le(all.size.toLong(), 2) + le(size, 4) + le(start, 4) + ByteArray(2)); to.flush()
    }
    override fun flush() = to.flush()
    override fun close() { finish(); to.close() }
}

/** Reads entry after entry as they lie, like the JVM's own: names come from the local headers. */
class ZipInputStream(private val from: InputStream) : InputStream() {
    private var held = ByteArray(1 shl 16); private var at = 0; private var end = 0
    private var flow: Flow? = null; private var left = 0L; private var stored = false; private var trailer = false; private var open = false
    private var crc = CRC32(); private var said = 0L
    private val ready = java.io.ByteArrayOutputStream(); private var spare = ByteArray(0); private var spareAt = 0
    private fun more(): Boolean { if (at < end) return true; val n = from.read(held, 0, held.size); at = 0; end = maxOf(n, 0); return n > 0 }
    private fun take(n: Int): ByteArray { val b = ByteArray(n); var i = 0; while (i < n) { if (!more()) throw EOFException("the zip ends too soon"); val k = minOf(n - i, end - at); held.copyInto(b, i, at, at + k); at += k; i += k }; return b }
    val nextEntry: ZipEntry? get() {
        if (open) { val b = ByteArray(8192); while (read(b, 0, b.size) >= 0) Unit }
        if (!more()) return null
        val mark = take(4).num(0, 4)
        if (mark != 0x04034b50L) return null
        val h = take(26); val flags = h.num(2, 2).toInt(); val kind = h.num(4, 2).toInt()
        val name = take(h.num(22, 2).toInt()).decodeToString(); take(h.num(24, 2).toInt())
        if (flags and 1 != 0) throw ZipException("locked")
        trailer = flags and 8 != 0; said = h.num(10, 4); left = h.num(14, 4); stored = kind == 0; crc = CRC32(); open = true; spare = ByteArray(0); spareAt = 0
        if (kind != 0 && kind != 8 || stored && trailer) throw ZipException("a kind of zip this cannot read")
        flow = if (stored) null else Flow(false)
        return ZipEntry(name)
    }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (!open) return -1
        if (len == 0) return 0
        if (stored) {
            if (left == 0L) return done()
            if (!more()) throw EOFException("the zip ends too soon")
            val n = minOf(len.toLong(), left, (end - at).toLong()).toInt(); held.copyInto(b, off, at, at + n); at += n; left -= n; crc.update(b, off, n); return n
        }
        while (spareAt == spare.size) {
            val f = requireNotNull(flow); if (f.over) return done()
            if (!more()) throw EOFException("the zip ends too soon")
            ready.reset(); at += f.run(held, at, minOf(end - at, 8192), false) { p, n -> ready.write(p, 0, n) }; spare = ready.toByteArray(); spareAt = 0
        }
        val n = minOf(len, spare.size - spareAt); spare.copyInto(b, off, spareAt, spareAt + n); spareAt += n; crc.update(b, off, n); return n
    }
    private fun done(): Int {
        open = false; flow?.close(); flow = null
        if (trailer) { var t = take(4).num(0, 4); if (t == 0x08074b50L) t = take(4).num(0, 4); take(8); said = t }
        if (said != crc.value) throw ZipException("an entry is broken")
        return -1
    }
    fun closeEntry() { if (open) { val b = ByteArray(8192); while (read(b, 0, b.size) >= 0) Unit } }
    override fun close() { flow?.close(); flow = null; from.close() }
}
