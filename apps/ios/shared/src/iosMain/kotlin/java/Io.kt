@file:Suppress("unused")
package java.io

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import platform.Foundation.NSFileManager
import platform.posix.FILE
import platform.posix.S_IFDIR
import platform.posix.S_IFMT
import platform.posix.fclose
import platform.posix.fflush
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fsync
import platform.posix.fwrite
import platform.posix.mkdir
import platform.posix.remove
import platform.posix.rename
import platform.posix.stat

open class IOException(message: String? = null, cause: Throwable? = null) : Exception(message, cause) { constructor(cause: Throwable) : this(cause.message, cause) }
open class FileNotFoundException(message: String? = null) : IOException(message)
open class EOFException(message: String? = null) : IOException(message)
open class UncheckedIOException(cause: IOException) : RuntimeException(cause)
typealias Closeable = AutoCloseable

class File(raw: String) : Comparable<File> {
    constructor(parent: File?, child: String) : this(if (parent == null) child else "${parent.path}/$child")
    constructor(parent: String?, child: String) : this(if (parent == null) child else "$parent/$child")
    val path: String = raw.replace(Regex("/+"), "/").let { if (it.length > 1) it.removeSuffix("/") else it }
    val name: String get() = path.substringAfterLast('/')
    val absolutePath: String get() = if (path.startsWith("/")) path else "${NSFileManager.defaultManager.currentDirectoryPath}/$path"
    val absoluteFile: File get() = File(absolutePath)
    val canonicalPath: String get() = normal(absolutePath)
    val canonicalFile: File get() = File(canonicalPath)
    val parentFile: File? get() = path.substringBeforeLast('/', "").let { if (it.isEmpty()) (if (path.startsWith("/") && path != "/") File("/") else null) else File(it) }
    val parent: String? get() = parentFile?.path
    val extension: String get() = name.substringAfterLast('.', "")
    val nameWithoutExtension: String get() = name.substringBeforeLast('.')

    private fun <T> status(read: (stat) -> T): T? = memScoped { val s = alloc<stat>(); if (stat(path, s.ptr) == 0) read(s) else null }
    fun exists() = status { true } == true
    val isDirectory: Boolean get() = status { it.st_mode.toInt() and S_IFMT == S_IFDIR } == true
    val isFile: Boolean get() = status { it.st_mode.toInt() and S_IFMT != S_IFDIR } == true
    fun length(): Long = status { it.st_size } ?: 0L
    fun lastModified(): Long = status { it.st_mtimespec.tv_sec * 1000L + it.st_mtimespec.tv_nsec / 1_000_000L } ?: 0L
    fun setLastModified(ms: Long): Boolean = memScoped {
        val t = alloc<platform.posix.utimbuf>(); t.actime = ms / 1000; t.modtime = ms / 1000; platform.posix.utime(path, t.ptr) == 0
    }
    fun canRead() = exists()
    fun mkdir(): Boolean = mkdir(path, 0x1EDu.convert()) == 0
    fun mkdirs(): Boolean { if (exists()) return false; parentFile?.let { if (!it.exists()) it.mkdirs() }; return mkdir() }
    fun delete(): Boolean = remove(path) == 0
    fun renameTo(to: File): Boolean = rename(path, to.path) == 0
    fun createNewFile(): Boolean { if (exists()) return false; FileOutputStream(this).close(); return true }
    fun list(): Array<String>? = if (!isDirectory) null else NSFileManager.defaultManager.contentsOfDirectoryAtPath(path, null)?.map { it.toString() }?.toTypedArray()
    fun listFiles(): Array<File>? = list()?.map { File(this, it) }?.toTypedArray()
    fun listFiles(keep: (File) -> Boolean): Array<File>? = listFiles()?.filter(keep)?.toTypedArray()
    fun listFiles(keep: (File, String) -> Boolean): Array<File>? = listFiles()?.filter { keep(this, it.name) }?.toTypedArray()
    fun resolve(child: String) = if (child.startsWith("/")) File(child) else File(this, child)
    val isAbsolute get() = path.startsWith("/")
    val invariantSeparatorsPath get() = path
    fun normalize() = if (isAbsolute) File(normal(path)) else this
    fun toPath(): File = this
    fun toFile(): File = this
    fun deleteOnExit() {}
    val usableSpace: Long get() = (NSFileManager.defaultManager.attributesOfFileSystemForPath(path, null)?.get("NSFileSystemFreeSize") as? platform.Foundation.NSNumber)?.longLongValue ?: 0L

    fun inputStream() = FileInputStream(this)
    fun outputStream() = FileOutputStream(this)
    fun readBytes(): ByteArray = inputStream().use { it.readBytes() }
    fun writeBytes(b: ByteArray) = outputStream().use { it.write(b) }
    fun appendBytes(b: ByteArray) = FileOutputStream(this, true).use { it.write(b) }
    fun readText(charset: Charset = Charsets.UTF_8): String = charset.decode(readBytes())
    fun writeText(t: String, charset: Charset = Charsets.UTF_8) = writeBytes(t.encodeToByteArray())
    fun appendText(t: String) = appendBytes(t.encodeToByteArray())
    fun readLines(): List<String> = readText().lines().let { if (it.lastOrNull() == "") it.dropLast(1) else it }
    fun forEachLine(each: (String) -> Unit) = readLines().forEach(each)
    fun <T> useLines(block: (Sequence<String>) -> T): T = block(readLines().asSequence())
    fun bufferedReader() = BufferedReader(readText())
    fun walkTopDown(): Sequence<File> = sequence { yield(this@File); listFiles()?.sorted()?.forEach { if (it.isDirectory) yieldAll(it.walkTopDown()) else yield(it) } }
    fun walkBottomUp(): Sequence<File> = sequence { listFiles()?.sorted()?.forEach { if (it.isDirectory) yieldAll(it.walkBottomUp()) else yield(it) }; yield(this@File) }
    fun walk() = walkTopDown()
    fun deleteRecursively(): Boolean = walkBottomUp().toList().fold(true) { ok, f -> (f.delete() || !f.exists()) && ok }
    fun copyTo(to: File, overwrite: Boolean = false): File {
        if (to.exists() && !overwrite) throw IOException("$to is there already")
        to.parentFile?.mkdirs(); inputStream().use { i -> to.outputStream().use { o -> i.copyTo(o) } }; return to
    }
    fun copyRecursively(to: File, overwrite: Boolean = false): Boolean { walkTopDown().forEach { val t = File(to, it.relativeTo(this).path); if (it.isDirectory) t.mkdirs() else it.copyTo(t, overwrite) }; return true }
    fun relativeTo(base: File) = File(path.removePrefix(base.path).removePrefix("/"))
    fun startsWith(other: File) = path == other.path || path.startsWith(other.path + "/")
    override fun compareTo(other: File) = path.compareTo(other.path)
    override fun toString() = path
    override fun equals(other: Any?) = other is File && other.path == path
    override fun hashCode() = path.hashCode()

    companion object {
        const val separatorChar = '/'
        const val separator = "/"
        fun createTempFile(prefix: String, suffix: String?, dir: File? = null): File =
            File(dir ?: File(platform.Foundation.NSTemporaryDirectory()), prefix + java.util.UUID.randomUUID() + (suffix ?: ".tmp")).also { it.createNewFile() }
        private fun normal(p: String): String {
            val out = ArrayList<String>()
            p.split('/').forEach { when (it) { "", "." -> {}; ".." -> out.removeLastOrNull(); else -> out.add(it) } }
            return "/" + out.joinToString("/")
        }
    }
}

class Charset(val name: String) {
    fun name() = name
    fun decode(b: ByteArray, at: Int = 0, n: Int = b.size - at): String =
        if (name == "ISO-8859-1" || name == "US-ASCII") CharArray(n) { (b[at + it].toInt() and 0xff).toChar() }.concatToString() else b.decodeToString(at, at + n)
}
object Charsets { val UTF_8 = Charset("UTF-8"); val ISO_8859_1 = Charset("ISO-8859-1"); val US_ASCII = Charset("US-ASCII") }

abstract class InputStream : AutoCloseable {
    abstract fun read(b: ByteArray, off: Int, len: Int): Int
    open fun read(b: ByteArray): Int = read(b, 0, b.size)
    open fun read(): Int { val one = ByteArray(1); return if (read(one, 0, 1) <= 0) -1 else one[0].toInt() and 0xff }
    open fun available(): Int = 0
    open fun skip(n: Long): Long { var left = n; val t = ByteArray(8192); while (left > 0) { val r = read(t, 0, minOf(left, 8192L).toInt()); if (r <= 0) break; left -= r }; return n - left }
    override fun close() {}
    fun readBytes(): ByteArray { val o = ByteArrayOutputStream(); copyTo(o); return o.toByteArray() }
    fun readNBytes(n: Int): ByteArray { val o = ByteArray(n); var at = 0; while (at < n) { val r = read(o, at, n - at); if (r <= 0) break; at += r }; return o.copyOf(at) }
    fun copyTo(out: OutputStream, size: Int = 65536): Long { val t = ByteArray(size); var all = 0L; while (true) { val r = read(t, 0, size); if (r <= 0) return all; out.write(t, 0, r); all += r } }
    fun buffered(size: Int = 8192): InputStream = this
    fun bufferedReader(charset: Charset = Charsets.UTF_8) = BufferedReader(charset.decode(readBytes()))
    fun reader(charset: Charset = Charsets.UTF_8) = bufferedReader(charset)
}
typealias BufferedInputStream = InputStream
abstract class OutputStream : AutoCloseable {
    abstract fun write(b: ByteArray, off: Int, len: Int)
    open fun write(b: ByteArray) = write(b, 0, b.size)
    open fun write(v: Int) = write(byteArrayOf(v.toByte()), 0, 1)
    open fun flush() {}
    override fun close() {}
    fun buffered(size: Int = 8192): OutputStream = Buffered(this, size)
    fun bufferedWriter(charset: Charset = Charsets.UTF_8) = Writer(this)
    fun writer(charset: Charset = Charsets.UTF_8) = Writer(this)
}
private class Buffered(val to: OutputStream, size: Int) : OutputStream() {
    private val b = ByteArray(size); private var n = 0
    override fun write(b: ByteArray, off: Int, len: Int) { if (len >= this.b.size) { drain(); to.write(b, off, len); return }; if (n + len > this.b.size) drain(); b.copyInto(this.b, n, off, off + len); n += len }
    override fun write(v: Int) { if (n == b.size) drain(); b[n++] = v.toByte() }
    private fun drain() { if (n > 0) { to.write(b, 0, n); n = 0 } }
    override fun flush() { drain(); to.flush() }
    override fun close() { flush(); to.close() }
}
class Writer(private val to: OutputStream) : AutoCloseable, Appendable {
    fun write(t: String) = to.write(t.encodeToByteArray())
    fun newLine() = write("\n")
    override fun append(value: Char): Writer { write(value.toString()); return this }
    override fun append(value: CharSequence?): Writer { write(value.toString()); return this }
    override fun append(value: CharSequence?, startIndex: Int, endIndex: Int): Writer { write(value.toString().substring(startIndex, endIndex)); return this }
    fun flush() = to.flush()
    override fun close() = to.close()
}
class BufferedReader(text: String) : AutoCloseable {
    private val all = text; private var at = 0
    fun readLine(): String? { if (at >= all.length) return null; val e = all.indexOf('\n', at).let { if (it < 0) all.length else it }; val l = all.substring(at, e).removeSuffix("\r"); at = e + 1; return l }
    fun readText(): String = all.substring(minOf(at, all.length)).also { at = all.length }
    fun lineSequence() = generateSequence { readLine() }
    fun readLines() = lineSequence().toList()
    override fun close() {}
}
fun BufferedReader.forEachLine(each: (String) -> Unit) = lineSequence().forEach(each)

class FileInputStream(f: File) : InputStream() {
    private var h: CPointer<FILE>? = (if (f.isDirectory) null else fopen(f.path, "rb")) ?: throw FileNotFoundException(f.path)
    private val size = f.length(); private var at = 0L
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        val n = b.usePinned { fread(it.addressOf(off), 1u, len.convert(), h ?: throw IOException("closed")).toInt() }
        at += n; return if (n == 0) -1 else n
    }
    override fun available() = (size - at).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
    override fun close() { h?.let { fclose(it) }; h = null }
}
class FileDescriptor internal constructor(private val h: () -> CPointer<FILE>?) { fun sync() { h()?.let { fflush(it); fsync(platform.posix.fileno(it)) } } }
open class FileOutputStream(f: File, append: Boolean = false) : OutputStream() {
    private var h: CPointer<FILE>? = fopen(f.path, if (append) "ab" else "wb") ?: throw FileNotFoundException(f.path)
    val fd = FileDescriptor { h }
    override fun write(b: ByteArray, off: Int, len: Int) {
        if (len == 0) return
        val n = b.usePinned { fwrite(it.addressOf(off), 1u, len.convert(), h ?: throw IOException("closed")).toInt() }
        if (n != len) throw IOException("the disk took $n of $len bytes")
    }
    override fun flush() { h?.let { fflush(it) } }
    override fun close() { h?.let { if (fclose(it) != 0) throw IOException("close") }; h = null }
}
class ByteArrayInputStream(private val b: ByteArray, private var at: Int = 0, n: Int = b.size - at) : InputStream() {
    private val end = at + n
    override fun read(b: ByteArray, off: Int, len: Int): Int { if (at >= end) return -1; val n = minOf(len, end - at); this.b.copyInto(b, off, at, at + n); at += n; return n }
    override fun available() = end - at
}
class ByteArrayOutputStream(size: Int = 1024) : OutputStream() {
    private var b = ByteArray(maxOf(size, 16)); private var n = 0
    override fun write(b: ByteArray, off: Int, len: Int) { if (n + len > this.b.size) this.b = this.b.copyOf(maxOf(this.b.size * 2, n + len)); b.copyInto(this.b, n, off, off + len); n += len }
    fun toByteArray() = b.copyOf(n); fun size() = n; fun reset() { n = 0 }
    override fun toString() = b.decodeToString(0, n)
    fun toString(charset: Charset) = charset.decode(b, 0, n)
}
fun ByteArray.inputStream() = ByteArrayInputStream(this)
fun String.byteInputStream() = ByteArrayInputStream(encodeToByteArray())

/** Big-endian numbers, as the JVM writes them. */
class DataOutputStream(private val to: OutputStream) : OutputStream() {
    override fun write(b: ByteArray, off: Int, len: Int) = to.write(b, off, len)
    override fun write(v: Int) = to.write(v)
    fun writeByte(v: Int) = to.write(v)
    fun writeBoolean(v: Boolean) = to.write(if (v) 1 else 0)
    fun writeShort(v: Int) { to.write(v shr 8); to.write(v) }
    fun writeInt(v: Int) { to.write(byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())) }
    fun writeLong(v: Long) { writeInt((v ushr 32).toInt()); writeInt(v.toInt()) }
    fun writeFloat(v: Float) = writeInt(v.toBits()); fun writeDouble(v: Double) = writeLong(v.toBits())
    fun writeUTF(t: String) { val b = t.encodeToByteArray(); writeShort(b.size); to.write(b) }
    override fun flush() = to.flush(); override fun close() = to.close()
}
class DataInputStream(private val from: InputStream) : InputStream() {
    override fun read(b: ByteArray, off: Int, len: Int) = from.read(b, off, len)
    override fun read() = from.read()
    fun skipBytes(n: Int): Int { var i = 0; val b = ByteArray(4096); while (i < n) { val r = from.read(b, 0, minOf(b.size, n - i)); if (r <= 0) break; i += r }; return i }
    fun readFully(b: ByteArray, off: Int = 0, len: Int = b.size) { var at = off; while (at < off + len) { val r = from.read(b, at, off + len - at); if (r <= 0) throw EOFException(); at += r } }
    fun readUnsignedByte() = from.read().also { if (it < 0) throw EOFException() }
    fun readByte() = readUnsignedByte().toByte(); fun readBoolean() = readUnsignedByte() != 0
    fun readUnsignedShort() = (readUnsignedByte() shl 8) or readUnsignedByte(); fun readShort() = readUnsignedShort().toShort()
    fun readInt(): Int { val b = ByteArray(4); readFully(b); return (b[0].toInt() shl 24) or ((b[1].toInt() and 255) shl 16) or ((b[2].toInt() and 255) shl 8) or (b[3].toInt() and 255) }
    fun readLong() = (readInt().toLong() shl 32) or (readInt().toLong() and 0xffffffffL)
    fun readFloat() = Float.fromBits(readInt()); fun readDouble() = Double.fromBits(readLong())
    fun readUTF(): String { val b = ByteArray(readUnsignedShort()); readFully(b); return b.decodeToString() }
    override fun close() = from.close()
}

interface Serializable
fun String.toByteArray(c: Charset = Charsets.UTF_8): ByteArray = if (c === Charsets.UTF_8) encodeToByteArray() else ByteArray(length) { val v = this[it].code; (if (v > (if (c === Charsets.US_ASCII) 127 else 255)) 63 else v).toByte() }
fun ByteArray.toString(c: Charset): String = c.decode(this)
fun String(b: ByteArray, off: Int, n: Int, c: Charset): String = c.decode(b, off, n)
fun String(b: ByteArray, c: Charset = Charsets.UTF_8): String = c.decode(b)
fun String(c: CharArray): String = c.concatToString()
