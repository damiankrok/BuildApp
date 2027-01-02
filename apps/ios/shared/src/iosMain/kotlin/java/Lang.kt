@file:Suppress("unused", "NOTHING_TO_INLINE")
package java.lang

import kotlin.math.absoluteValue
import kotlin.math.pow
import kotlin.native.identityHashCode
import kotlin.math.round
import kotlin.native.concurrent.ObsoleteWorkersApi
import kotlin.time.TimeSource
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSThread
import platform.posix.nanosleep

// What java.lang gives every file without asking. Only what the app uses.

object Math {
    const val PI = kotlin.math.PI
    const val E = kotlin.math.E
    inline fun toRadians(d: Double) = d / 180.0 * PI
    inline fun toDegrees(r: Double) = r * 180.0 / PI
    inline fun floorMod(a: Int, b: Int) = a.mod(b)
    inline fun floorMod(a: Long, b: Long) = a.mod(b)
    inline fun floorDiv(a: Int, b: Int) = a.floorDiv(b)
    inline fun floorDiv(a: Long, b: Long) = a.floorDiv(b)
    inline fun sin(a: Double) = kotlin.math.sin(a)
    inline fun cos(a: Double) = kotlin.math.cos(a)
    inline fun tan(a: Double) = kotlin.math.tan(a)
    inline fun atan2(a: Double, b: Double) = kotlin.math.atan2(a, b)
    inline fun sqrt(a: Double) = kotlin.math.sqrt(a)
    inline fun hypot(a: Double, b: Double) = kotlin.math.hypot(a, b)
    inline fun pow(a: Double, b: Double) = a.pow(b)
    inline fun abs(a: Double) = a.absoluteValue
    inline fun abs(a: Int) = a.absoluteValue
    inline fun max(a: Double, b: Double) = kotlin.math.max(a, b)
    inline fun min(a: Double, b: Double) = kotlin.math.min(a, b)
    inline fun max(a: Int, b: Int) = kotlin.math.max(a, b)
    inline fun min(a: Int, b: Int) = kotlin.math.min(a, b)
    inline fun floor(a: Double) = kotlin.math.floor(a)
    inline fun ceil(a: Double) = kotlin.math.ceil(a)
    fun addExact(a: Long, b: Long): Long { val r = a + b; if ((a xor r) and (b xor r) < 0) throw ArithmeticException("long overflow"); return r }
    fun subtractExact(a: Long, b: Long): Long { val r = a - b; if ((a xor b) and (a xor r) < 0) throw ArithmeticException("long overflow"); return r }
    fun negateExact(a: Long): Long { if (a == Long.MIN_VALUE) throw ArithmeticException("long overflow"); return -a }
    fun multiplyExact(a: Long, b: Long): Long { val r = a * b; if (a != 0L && (r / a != b || a == -1L && b == Long.MIN_VALUE)) throw ArithmeticException("long overflow"); return r }
    fun scalb(a: kotlin.Float, n: Int): kotlin.Float = (a * 2.0.pow(n)).toFloat()
    fun round(a: Double): Long = kotlin.math.floor(a + 0.5).toLong()
    fun round(a: kotlin.Float): Int = kotlin.math.floor(a.toDouble() + 0.5).toInt()
}

object System {
    private val start = TimeSource.Monotonic.markNow()
    fun nanoTime(): Long = start.elapsedNow().inWholeNanoseconds
    fun currentTimeMillis(): Long = (platform.Foundation.NSDate().timeIntervalSinceReferenceDate * 1000.0).toLong() + 978_307_200_000L
    fun getProperty(name: String): String? = null
    fun arraycopy(src: FloatArray, at: Int, dst: FloatArray, to: Int, n: Int) { src.copyInto(dst, to, at, at + n) }
    fun arraycopy(src: IntArray, at: Int, dst: IntArray, to: Int, n: Int) { src.copyInto(dst, to, at, at + n) }
    fun arraycopy(src: DoubleArray, at: Int, dst: DoubleArray, to: Int, n: Int) { src.copyInto(dst, to, at, at + n) }
    fun arraycopy(src: ByteArray, at: Int, dst: ByteArray, to: Int, n: Int) { src.copyInto(dst, to, at, at + n) }
    fun arraycopy(src: ShortArray, at: Int, dst: ShortArray, to: Int, n: Int) { src.copyInto(dst, to, at, at + n) }
}

open class InterruptedException(message: String? = null) : Exception(message)
open class SecurityException(message: String? = null, cause: Throwable? = null) : RuntimeException(message, cause)
typealias StackOverflowError = OutOfMemoryError
interface Runnable { fun run() }
fun Runnable(block: () -> Unit): Runnable = object : Runnable { override fun run() = block() }

/** A thread of its own, for work the app starts by hand. */
@OptIn(ObsoleteWorkersApi::class)
open class Thread(private val task: Runnable? = null, var name: String = "app") {
    constructor(task: () -> Unit, name: String = "app") : this(Runnable(task), name)
    var isDaemon = false
    var priority = NORM_PRIORITY
    private var thread: NSThread? = null
    private val done = kotlinx.coroutines.CompletableDeferred<Unit>()
    open fun run() { task?.run() }
    fun start() {
        val t = NSThread { try { run() } finally { done.complete(Unit) } }
        t.name = name; t.stackSize = 8uL * 1024uL * 1024uL
        thread = t; t.start()
    }
    fun join(millis: Long = 0) = kotlinx.coroutines.runBlocking { if (millis <= 0) done.await() else kotlinx.coroutines.withTimeoutOrNull(millis) { done.await() } ?: Unit }
    fun interrupt() { thread?.cancel() }
    val isAlive: Boolean get() = thread != null && !done.isCompleted
    val isInterrupted: Boolean get() = thread?.isCancelled() == true
    companion object {
        const val MIN_PRIORITY = 1
        const val NORM_PRIORITY = 5
        const val MAX_PRIORITY = 10
        fun interrupted(): Boolean = NSThread.currentThread.isCancelled()
        fun sleep(millis: Long) { NSThread.sleepForTimeInterval(millis / 1000.0) }
        fun yield() { NSThread.sleepForTimeInterval(0.0) }
        fun currentThread(): Thread = Thread(null as Runnable?, NSThread.currentThread.name ?: "main").also { it.thread = NSThread.currentThread }
    }
}

// The JVM locks on any object; here a lock is kept beside the object for as long as somebody holds it.
private val lockOfLocks = NSRecursiveLock()
private class Held(val lock: NSRecursiveLock = NSRecursiveLock(), var users: Int = 0)
private class Same(val of: Any) {
    private val hash = of.identityHashCode()
    override fun hashCode() = hash
    override fun equals(other: Any?) = other is Same && other.of === of
}
private val locks = HashMap<Same, Held>()

@PublishedApi internal fun enter(on: Any) {
    lockOfLocks.lock(); val h = locks.getOrPut(Same(on)) { Held() }; h.users += 1; lockOfLocks.unlock()
    h.lock.lock()
}
@PublishedApi internal fun leave(on: Any) {
    lockOfLocks.lock(); val key = Same(on); val h = locks.getValue(key); h.users -= 1; if (h.users == 0) locks.remove(key); lockOfLocks.unlock()
    h.lock.unlock()
}
inline fun <R> synchronized(on: Any, block: () -> R): R { enter(on); try { return block() } finally { leave(on) } }

// ---- text -----------------------------------------------------------------------------------------------------------

/** `%d %02d %.2f %,d %s %x %%` and `%1$s`, which is all of `String.format` that the app's words and logs ask for. */
fun formatted(locale: java.util.Locale?, pattern: String, args: Array<out Any?>): String {
    val out = StringBuilder(); var i = 0; var next = 0
    while (i < pattern.length) {
        val c = pattern[i]
        if (c != '%') { out.append(c); i += 1; continue }
        val m = SPEC.matchAt(pattern, i) ?: error("format: $pattern at $i")
        i = m.range.last + 1
        val (index, flags, width, precision, kind) = m.destructured
        if (kind == "%") { out.append('%'); continue }
        if (kind == "n") { out.append('\n'); continue }
        val arg = if (index.isNotEmpty()) args[index.toInt() - 1] else args[next++]
        val comma = locale?.language == "pl"
        var text = when (kind) {
            "s" -> arg.toString().let { if (precision.isNotEmpty()) it.take(precision.toInt()) else it }
            "S" -> arg.toString().uppercase()
            "b" -> (arg as? Boolean ?: (arg != null)).toString()
            "c" -> arg.toString()
            "d" -> group(arg.toString(), flags, comma)
            "x" -> hex(arg)
            "X" -> hex(arg).uppercase()
            "f" -> fixed((arg as Number).toDouble(), precision.ifEmpty { "6" }.toInt()).let { t ->
                if (!t.first().isDigit() && t.first() != '-') return@let t
                val whole = group(t.substringBefore('.'), flags, comma)
                if ('.' in t) whole + (if (comma) ',' else '.') + t.substringAfter('.') else whole
            }
            "e", "g" -> arg.toString()
            else -> error("format: %$kind")
        }
        if ('+' in flags && !text.startsWith("-")) text = "+$text"
        val w = width.toIntOrNull() ?: 0
        if (text.length < w) text = when {
            '-' in flags -> text.padEnd(w)
            '0' in flags -> { val sign = text.takeWhile { it == '-' || it == '+' }; sign + text.drop(sign.length).padStart(w - sign.length, '0') }
            else -> text.padStart(w)
        }
        out.append(text)
    }
    return out.toString()
}
private val SPEC = Regex("%(?:(\\d+)\\$)?([-+, 0#]*)(\\d+)?(?:\\.(\\d+))?([a-zA-Z%])")
private fun group(t: String, flags: String, pl: Boolean): String {
    if (',' !in flags) return t
    val sign = if (t.startsWith("-")) "-" else ""
    return sign + t.removePrefix("-").reversed().chunked(3).joinToString(if (pl) "\u00a0" else ",").reversed()
}
private fun hex(v: Any?) = when (v) { is Byte -> v.toUByte().toString(16); is Int -> v.toUInt().toString(16); is Long -> v.toULong().toString(16); else -> v.hashCode().toUInt().toString(16) }

/** The number with exactly [digits] after the point, half away from zero as the JVM rounds. */
fun fixed(v: Double, digits: Int): String {
    if (v.isNaN()) return "NaN"
    if (v.isInfinite()) return if (v > 0) "Infinity" else "-Infinity"
    return java.math.BigDecimal(v.toString()).setScale(digits, java.math.RoundingMode.HALF_UP).toPlainString().let { if (v < 0 && !it.startsWith("-")) "-$it" else it }
}

fun String.format(vararg args: Any?): String = formatted(java.util.Locale.getDefault(), this, args)
fun String.format(locale: java.util.Locale?, vararg args: Any?): String = formatted(locale, this, args)
fun String.Companion.format(pattern: String, vararg args: Any?): String = formatted(java.util.Locale.getDefault(), pattern, args)
fun String.Companion.format(locale: java.util.Locale?, pattern: String, vararg args: Any?): String = formatted(locale, pattern, args)
fun String.lowercase(locale: java.util.Locale): String = lowercase()
fun String.uppercase(locale: java.util.Locale): String = uppercase()
fun Char.titlecase(locale: java.util.Locale): String = titlecase()
fun Char.uppercase(locale: java.util.Locale): String = uppercase()
fun Char.lowercase(locale: java.util.Locale): String = lowercase()

object Integer {
    fun numberOfTrailingZeros(v: Int) = v.countTrailingZeroBits()
    fun toHexString(v: Int) = v.toUInt().toString(16)
    fun parseInt(s: String, radix: Int = 10) = s.toInt(radix)
    fun bitCount(v: Int) = v.countOneBits()
    fun numberOfLeadingZeros(v: Int) = v.countLeadingZeroBits()
    fun highestOneBit(v: Int) = v.takeHighestOneBit()
    fun compare(a: Int, b: Int) = a.compareTo(b)
}
object Float { fun floatToIntBits(v: kotlin.Float) = v.toBits(); fun floatToRawIntBits(v: kotlin.Float) = v.toRawBits(); fun intBitsToFloat(v: Int) = kotlin.Float.fromBits(v) }

val <T : Any> T.javaClass: kotlin.reflect.KClass<out T> get() = this::class
val <T : Any> kotlin.reflect.KClass<T>.java: kotlin.reflect.KClass<T> get() = this
val <T : Any> kotlin.reflect.KClass<T>.name: String get() = qualifiedName ?: simpleName ?: "?"

class Runtime private constructor() {
    fun exit(code: Int): Nothing = kotlin.system.exitProcess(code)
    fun availableProcessors(): Int = platform.Foundation.NSProcessInfo.processInfo.activeProcessorCount.toInt()
    fun totalMemory(): Long = 0L
    fun freeMemory(): Long = 0L
    fun maxMemory(): Long = platform.Foundation.NSProcessInfo.processInfo.physicalMemory.toLong()
    fun gc() {}
    companion object { private val one = Runtime(); fun getRuntime() = one }
}
