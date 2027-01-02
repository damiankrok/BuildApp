@file:OptIn(ExperimentalForeignApi::class)
package java.nio.channels

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.StandardOpenOption
import kotlinx.cinterop.*
import platform.posix.*

/** A file read and written at a place; of a folder there is nothing to push, as the phone journals the rename itself. */
class FileChannel private constructor(private val path: java.io.File, private val fd: Int) : AutoCloseable {
    enum class MapMode { READ_ONLY, PRIVATE, READ_WRITE }
    private var at = 0L
    fun force(meta: Boolean) { if (fd >= 0) fsync(fd) }
    fun position() = at
    fun position(p: Long): FileChannel { at = p; return this }
    fun size(): Long = path.length()
    fun write(b: ByteBuffer): Int = write(b, at).also { at += it }
    fun write(b: ByteBuffer, to: Long): Int {
        val n = b.remaining(); if (n == 0) return 0
        val done = b.bytes.usePinned { pwrite(fd, it.addressOf(b.base + b.position()), n.convert(), to) }
        if (done < 0) throw IOException("the file took nothing")
        b.position(b.position() + done.toInt()); return done.toInt()
    }
    fun map(mode: MapMode, from: Long, n: Long): ByteBuffer {
        val out = ByteArray(n.toInt()); var i = 0
        out.usePinned { p -> while (i < out.size) { val r = pread(fd, p.addressOf(i), (out.size - i).convert(), from + i); if (r <= 0) throw IOException("the file ends too soon"); i += r.toInt() } }
        return ByteBuffer.wrap(out)
    }
    override fun close() { if (fd >= 0) close(fd) }
    companion object {
        fun open(path: java.io.File, vararg how: StandardOpenOption): FileChannel {
            if (path.isDirectory) return FileChannel(path, -1)
            val w = StandardOpenOption.WRITE in how
            val flags = (if (w) O_RDWR else O_RDONLY) or (if (StandardOpenOption.CREATE in how) O_CREAT else 0) or (if (StandardOpenOption.TRUNCATE_EXISTING in how) O_TRUNC else 0)
            val fd = open(path.path, flags, 0x1A4)
            if (fd < 0) throw java.io.FileNotFoundException(path.path)
            return FileChannel(path, fd)
        }
    }
}
