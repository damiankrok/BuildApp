@file:Suppress("unused")
package java.util

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlin.native.identityHashCode
import platform.Foundation.NSUUID

class Locale private constructor(val language: String, val country: String) {
    constructor(language: String) : this(language, "")
    fun toLanguageTag() = if (country.isEmpty()) language else "$language-$country"
    override fun toString() = toLanguageTag()
    companion object {
        val ROOT = Locale("", ""); val US = Locale("en", "US"); val ENGLISH = Locale("en", ""); val UK = Locale("en", "GB")
        private val PL = Locale("pl", "PL")
        // The app speaks Polish alone, whatever the phone speaks, and so do its numbers.
        fun getDefault() = PL
        fun forLanguageTag(tag: String) = tag.split('-').let { Locale(it[0], it.getOrElse(1) { "" }) }
    }
}

class UUID(private val text: String) {
    override fun toString() = text
    override fun equals(other: Any?) = other is UUID && other.text == text
    override fun hashCode() = text.hashCode()
    companion object { fun randomUUID() = UUID(NSUUID().UUIDString.lowercase()) }
}

/** The JVM's own generator: the same seed must plant the same garden on both phones. */
class Random(seed: Long = kotlin.random.Random.nextLong()) {
    private var s = (seed xor 0x5DEECE66DL) and MASK
    private fun next(bits: Int): Int { s = (s * 0x5DEECE66DL + 0xBL) and MASK; return (s ushr (48 - bits)).toInt() }
    fun nextInt(): Int = next(32)
    fun nextInt(bound: Int): Int {
        var r = next(31); val m = bound - 1
        if (bound and m == 0) return ((bound * r.toLong()) shr 31).toInt()
        var u = r; r = u % bound
        while (u - r + m < 0) { u = next(31); r = u % bound }
        return r
    }
    fun nextLong(): Long = (next(32).toLong() shl 32) + next(32)
    fun nextDouble(): Double = ((next(26).toLong() shl 27) + next(27)) * (1.0 / (1L shl 53))
    fun nextFloat(): Float = next(24) / (1 shl 24).toFloat()
    fun nextBoolean(): Boolean = next(1) != 0
    private var spare = Double.NaN
    fun nextGaussian(): Double {
        if (!spare.isNaN()) { val g = spare; spare = Double.NaN; return g }
        while (true) {
            val a = 2 * nextDouble() - 1; val b = 2 * nextDouble() - 1; val q = a * a + b * b
            if (q < 1 && q != 0.0) { val m = kotlin.math.sqrt(-2 * kotlin.math.ln(q) / q); spare = b * m; return a * m }
        }
    }
    private companion object { const val MASK = (1L shl 48) - 1 }
}

class Date(val time: Long = java.lang.System.currentTimeMillis())

object Base64 {
    class Encoder(private val bare: Boolean = false) { fun withoutPadding() = Encoder(true); @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class) fun encodeToString(b: ByteArray) = kotlin.io.encoding.Base64.encode(b).let { if (bare) it.trimEnd('=') else it } }
    class Decoder { @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class) fun decode(s: String) = kotlin.io.encoding.Base64.decode(s) }
    fun getEncoder() = Encoder(); fun getDecoder() = Decoder()
}

object Arrays {
    fun fill(a: FloatArray, v: Float) = a.fill(v)
    fun fill(a: IntArray, v: Int) = a.fill(v)
    fun fill(a: DoubleArray, v: Double) = a.fill(v)
    fun fill(a: FloatArray, from: Int, to: Int, v: Float) = a.fill(v, from, to)
    fun fill(a: IntArray, from: Int, to: Int, v: Int) = a.fill(v, from, to)
    fun hashCode(a: FloatArray) = a.contentHashCode()
    fun hashCode(a: IntArray) = a.contentHashCode()
    fun equals(a: ByteArray, b: ByteArray) = a.contentEquals(b)
    fun binarySearch(a: IntArray, v: Int): Int { var l = 0; var h = a.size - 1; while (l <= h) { val m = (l + h) ushr 1; if (a[m] < v) l = m + 1 else if (a[m] > v) h = m - 1 else return m }; return -(l + 1) }
}

typealias ConcurrentModificationException = kotlin.ConcurrentModificationException
typealias NoSuchElementException = kotlin.NoSuchElementException

object Collections {
    fun <T> shuffle(l: MutableList<T>, by: Random) { for (i in l.size downTo 2) { val j = by.nextInt(i); val t = l[i - 1]; l[i - 1] = l[j]; l[j] = t } }
    fun <K, V> synchronizedMap(m: MutableMap<K, V>): MutableMap<K, V> = java.util.concurrent.ConcurrentHashMap<K, V>().apply { putAll(m) }
    fun <T> unmodifiableList(l: List<T>): List<T> = l
    fun <T> emptyList(): List<T> = kotlin.collections.emptyList()
}

open class IdentityHashMap<K, V> : AbstractMutableMap<K, V>() {
    private class Key<K>(val of: K) { override fun hashCode() = of?.let { it.identityHashCode() } ?: 0; override fun equals(other: Any?) = other is Key<*> && other.of === of }
    private val inner = LinkedHashMap<Key<K>, V>()
    override val size get() = inner.size
    override fun get(key: K): V? = inner[Key(key)]
    override fun containsKey(key: K) = inner.containsKey(Key(key))
    override fun put(key: K, value: V): V? = inner.put(Key(key), value)
    override fun remove(key: K): V? = inner.remove(Key(key))
    override fun clear() = inner.clear()
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> get() = inner.entries.mapTo(LinkedHashSet()) { e -> object : MutableMap.MutableEntry<K, V> {
        override val key = e.key.of; override val value get() = e.value; override fun setValue(newValue: V) = e.setValue(newValue) } }
}
fun DoubleArray.binarySearch(v: Double): Int { var l = 0; var h = size - 1; while (l <= h) { val m = (l + h) ushr 1; val c = this[m].compareTo(v); if (c < 0) l = m + 1 else if (c > 0) h = m - 1 else return m }; return -(l + 1) }
fun FloatArray.binarySearch(v: Float): Int { var l = 0; var h = size - 1; while (l <= h) { val m = (l + h) ushr 1; val c = this[m].compareTo(v); if (c < 0) l = m + 1 else if (c > 0) h = m - 1 else return m }; return -(l + 1) }
fun IntArray.binarySearch(v: Int): Int = Arrays.binarySearch(this, v)
