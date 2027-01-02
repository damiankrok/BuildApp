@file:Suppress("unused")
@file:OptIn(ExperimentalNativeApi::class)
package java.nio

import kotlin.experimental.ExperimentalNativeApi

class BufferUnderflowException : RuntimeException()
enum class ByteOrder { LITTLE_ENDIAN, BIG_ENDIAN; companion object { fun nativeOrder() = LITTLE_ENDIAN } }

abstract class Buffer(protected val cap: Int) {
    protected var at = 0; protected var end = cap
    fun capacity() = cap; fun position() = at; fun limit() = end; fun remaining() = end - at; fun hasRemaining() = at < end
    fun position(p: Int): Buffer { at = p; return this }
    fun limit(l: Int): Buffer { end = l; if (at > l) at = l; return this }
    fun rewind(): Buffer { at = 0; return this }
    fun clear(): Buffer { at = 0; end = cap; return this }
    fun flip(): Buffer { end = at; at = 0; return this }
}

/**
 * Bytes of our own memory. What goes to the renderer is copied on the way over, so nothing has to stay pinned; `get` and
 * `put` go straight to the memory, as the phone and the files are both little-endian.
 */
class ByteBuffer private constructor(val bytes: ByteArray, val base: Int, cap: Int) : Buffer(cap) {
    private var little = false
    fun order(o: ByteOrder): ByteBuffer { little = o == ByteOrder.LITTLE_ENDIAN; return this }
    fun order() = if (little) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
    private fun take(n: Int): Int { if (at + n > end) throw BufferUnderflowException(); val p = base + at; at += n; return p }
    private fun i(p: Int) = bytes.getIntAt(p).let { if (little) it else it.reversed() }
    private fun Int.reversed() = (this ushr 24) or ((this ushr 8) and 0xff00) or ((this shl 8) and 0xff0000) or (this shl 24)
    private fun set(p: Int, v: Int) = bytes.setIntAt(p, if (little) v else v.reversed())
    fun get(): Byte = bytes[take(1)]
    fun get(i: Int): Byte = bytes[base + i]
    fun get(out: ByteArray): ByteBuffer = get(out, 0, out.size)
    fun get(out: ByteArray, off: Int, n: Int): ByteBuffer { val p = take(n); bytes.copyInto(out, off, p, p + n); return this }
    fun getInt() = i(take(4)); fun getInt(i: Int) = i(base + i)
    val int: Int get() = getInt()
    val float: Float get() = getFloat()
    val short: Short get() = getShort()
    fun getFloat() = Float.fromBits(getInt()); fun getFloat(i: Int) = Float.fromBits(getInt(i))
    fun getShort(): Short = s(take(2)); fun getShort(i: Int): Short = s(base + i)
    private fun s(p: Int): Short { val a = bytes[p].toInt() and 255; val b = bytes[p + 1].toInt() and 255; return (if (little) a or (b shl 8) else b or (a shl 8)).toShort() }
    fun getLong(): Long { val a = getInt().toLong() and 0xffffffffL; val b = getInt().toLong() and 0xffffffffL; return if (little) a or (b shl 32) else b or (a shl 32) }
    fun getLong(i: Int): Long { val a = getInt(i).toLong() and 0xffffffffL; val b = getInt(i + 4).toLong() and 0xffffffffL; return if (little) a or (b shl 32) else b or (a shl 32) }
    val double: Double get() = Double.fromBits(getLong())
    val long: Long get() = getLong()
    fun putDouble(v: Double): ByteBuffer = putLong(v.toRawBits())
    fun put(v: Byte): ByteBuffer { bytes[take(1)] = v; return this }
    fun put(i: Int, v: Byte): ByteBuffer { bytes[base + i] = v; return this }
    fun put(b: ByteArray): ByteBuffer = put(b, 0, b.size)
    fun put(b: ByteArray, off: Int, n: Int): ByteBuffer { val p = take(n); b.copyInto(bytes, p, off, off + n); return this }
    fun put(b: ByteBuffer): ByteBuffer { val n = b.remaining(); put(b.bytes, b.base + b.position(), n); b.position(b.limit()); return this }
    fun putInt(v: Int): ByteBuffer { set(take(4), v); return this }
    fun putInt(i: Int, v: Int): ByteBuffer { set(base + i, v); return this }
    fun putFloat(v: Float): ByteBuffer = putInt(v.toRawBits())
    fun putFloat(i: Int, v: Float): ByteBuffer = putInt(i, v.toRawBits())
    fun putShort(v: Short): ByteBuffer { s(take(2), v.toInt()); return this }
    fun putShort(i: Int, v: Short): ByteBuffer { s(base + i, v.toInt()); return this }
    private fun s(p: Int, v: Int) { bytes[if (little) p else p + 1] = v.toByte(); bytes[if (little) p + 1 else p] = (v shr 8).toByte() }
    fun putLong(v: Long): ByteBuffer { if (little) { putInt(v.toInt()); putInt((v ushr 32).toInt()) } else { putInt((v ushr 32).toInt()); putInt(v.toInt()) }; return this }
    fun slice() = ByteBuffer(bytes, base + at, end - at)
    fun duplicate() = ByteBuffer(bytes, base, cap).also { it.at = at; it.end = end; it.little = little }
    fun asReadOnlyBuffer() = duplicate().also { it.little = false }
    fun array() = bytes
    fun arrayOffset() = base
    fun hasArray() = true
    val isDirect get() = true
    fun asFloatBuffer() = FloatBuffer(this, at, (end - at) / 4)
    fun asIntBuffer() = IntBuffer(this, at, (end - at) / 4)
    fun asShortBuffer() = ShortBuffer(this, at, (end - at) / 2)
    companion object {
        fun allocate(n: Int) = ByteBuffer(ByteArray(n), 0, n)
        fun allocateDirect(n: Int) = allocate(n)
        fun wrap(b: ByteArray) = ByteBuffer(b, 0, b.size)
        fun wrap(b: ByteArray, off: Int, n: Int) = ByteBuffer(b, 0, b.size).also { it.at = off; it.end = off + n }
    }
}
class FloatBuffer(val of: ByteBuffer, private val from: Int, n: Int) : Buffer(n) {
    private fun p(i: Int) = of.base + from + i * 4
    fun get() = of.bytes.getFloatAt(p(at++)); fun get(i: Int) = of.bytes.getFloatAt(p(i))
    fun get(out: FloatArray): FloatBuffer = get(out, 0, out.size)
    fun get(out: FloatArray, off: Int, n: Int): FloatBuffer { if (n > remaining()) throw BufferUnderflowException(); for (i in 0 until n) out[off + i] = of.bytes.getFloatAt(p(at + i)); at += n; return this }
    fun put(v: Float): FloatBuffer { of.bytes.setFloatAt(p(at++), v); return this }
    fun put(i: Int, v: Float): FloatBuffer { of.bytes.setFloatAt(p(i), v); return this }
    fun put(a: FloatArray): FloatBuffer = put(a, 0, a.size)
    fun put(a: FloatArray, off: Int, n: Int): FloatBuffer { for (i in 0 until n) of.bytes.setFloatAt(p(at + i), a[off + i]); at += n; return this }
    val bytes get() = of.bytes; val start get() = p(at); val size get() = remaining() * 4
    companion object { fun allocate(n: Int) = ByteBuffer.allocate(n * 4).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer(); fun wrap(a: FloatArray) = allocate(a.size).also { it.put(a); it.rewind() } }
}
class IntBuffer(val of: ByteBuffer, private val from: Int, n: Int) : Buffer(n) {
    private fun p(i: Int) = of.base + from + i * 4
    fun get() = of.bytes.getIntAt(p(at++)); fun get(i: Int) = of.bytes.getIntAt(p(i))
    fun get(out: IntArray): IntBuffer { for (i in out.indices) out[i] = get(); return this }
    fun put(v: Int): IntBuffer { of.bytes.setIntAt(p(at++), v); return this }
    fun put(i: Int, v: Int): IntBuffer { of.bytes.setIntAt(p(i), v); return this }
    fun put(a: IntArray): IntBuffer = put(a, 0, a.size)
    fun put(a: IntArray, off: Int, n: Int): IntBuffer { for (i in 0 until n) of.bytes.setIntAt(p(at + i), a[off + i]); at += n; return this }
    val bytes get() = of.bytes; val start get() = p(at); val size get() = remaining() * 4
    companion object { fun allocate(n: Int) = ByteBuffer.allocate(n * 4).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer(); fun wrap(a: IntArray) = allocate(a.size).also { it.put(a); it.rewind() } }
}
class ShortBuffer(val of: ByteBuffer, private val from: Int, n: Int) : Buffer(n) {
    private fun p(i: Int) = of.base + from + i * 2
    fun get() = of.bytes.getShortAt(p(at++)); fun get(i: Int) = of.bytes.getShortAt(p(i))
    fun get(out: ShortArray): ShortBuffer { for (i in out.indices) out[i] = get(); return this }
    fun put(v: Short): ShortBuffer { of.bytes.setShortAt(p(at++), v); return this }
    fun put(a: ShortArray): ShortBuffer = put(a, 0, a.size)
    fun put(a: ShortArray, off: Int, n: Int): ShortBuffer { for (i in 0 until n) of.bytes.setShortAt(p(at + i), a[off + i]); at += n; return this }
    val bytes get() = of.bytes; val start get() = p(at); val size get() = remaining() * 2
}
