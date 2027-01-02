@file:Suppress("unused")
package java.util.concurrent

import java.lang.Thread
import java.lang.synchronized
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSCondition
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSinceNow

/** A map with one lock: right, and quick enough for the handful of small ones the app keeps. */
class ConcurrentHashMap<K, V> : AbstractMutableMap<K, V>() {
    private val inner = LinkedHashMap<K, V>()
    override val size get() = synchronized(this) { inner.size }
    override fun get(key: K): V? = synchronized(this) { inner[key] }
    override fun containsKey(key: K) = synchronized(this) { inner.containsKey(key) }
    override fun put(key: K, value: V): V? = synchronized(this) { inner.put(key, value) }
    override fun remove(key: K): V? = synchronized(this) { inner.remove(key) }
    override fun clear() = synchronized(this) { inner.clear() }
    fun putIfAbsent(key: K, value: V): V? = synchronized(this) { inner[key] ?: run { inner[key] = value; null } }
    fun computeIfAbsent(key: K, make: (K) -> V): V = synchronized(this) { inner.getOrPut(key) { make(key) } }
    fun getOrPut(key: K, make: () -> V): V = synchronized(this) { inner[key] ?: make().also { inner[key] = it } }
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> get() = synchronized(this) { LinkedHashMap(inner) }.entries
    companion object { fun <T> newKeySet(): MutableSet<T> = Kept(ConcurrentHashMap()) }
    private class Kept<T>(val map: ConcurrentHashMap<T, Boolean>) : AbstractMutableSet<T>() {
        override val size get() = map.size
        override fun add(element: T) = map.put(element, true) == null
        override fun remove(element: T) = map.remove(element) != null
        override fun contains(element: T) = map.containsKey(element)
        override fun iterator() = map.keys.toMutableSet().iterator()
    }
}

open class ExecutionException(cause: Throwable?) : Exception(cause)
fun interface Callable<T> { fun call(): T }
enum class TimeUnit(val millis: Double) { NANOSECONDS(1e-6), MICROSECONDS(1e-3), MILLISECONDS(1.0), SECONDS(1000.0), MINUTES(60_000.0); fun toMillis(n: Long) = (n * millis).toLong() }

class Future<T>(private val job: kotlinx.coroutines.CompletableDeferred<T>) {
    fun get(): T = try { runBlocking { job.await() } } catch (e: Throwable) { throw ExecutionException(e) }
    val isDone: Boolean get() = job.isCompleted
    fun cancel(interrupt: Boolean): Boolean { job.cancel(); return true }
}

class ExecutorService(threads: Int, private val name: (Int) -> Thread? = { null }, make: ((java.lang.Runnable) -> Thread)? = null) {
    private val gate = NSCondition(); private val queue = ArrayDeque<() -> Unit>(); private var closed = false
    init {
        repeat(threads) {
            val loop = java.lang.Runnable { while (true) { val t = next() ?: break; try { t() } catch (e: Throwable) { println("executor: ${e.message}") } } }
            (make?.invoke(loop) ?: Thread(loop, "pool")).start()
        }
    }
    private fun next(): (() -> Unit)? {
        gate.lock()
        try { while (queue.isEmpty()) { if (closed) return null; gate.wait() }; return queue.removeFirst() } finally { gate.unlock() }
    }
    fun execute(task: () -> Unit) { gate.lock(); if (!closed) queue.addLast(task); gate.signal(); gate.unlock() }
    fun execute(task: java.lang.Runnable) = execute { task.run() }
    fun <T> submit(task: Callable<T>): Future<T> {
        val d = kotlinx.coroutines.CompletableDeferred<T>()
        execute { try { d.complete(task.call()) } catch (e: Throwable) { d.completeExceptionally(e) } }
        return Future(d)
    }
    fun submit(task: () -> Unit): Future<Unit> = submit(Callable { task() })
    fun shutdown() { gate.lock(); closed = true; gate.broadcast(); gate.unlock() }
    fun shutdownNow() { gate.lock(); closed = true; queue.clear(); gate.broadcast(); gate.unlock() }
}
typealias Executor = ExecutorService
object Executors {
    fun newSingleThreadExecutor(make: ((java.lang.Runnable) -> Thread)? = null) = ExecutorService(1, make = make)
    fun newFixedThreadPool(n: Int, make: ((java.lang.Runnable) -> Thread)? = null) = ExecutorService(n, make = make)
}

class CountDownLatch(private var n: Int) {
    private val gate = NSCondition()
    fun countDown() { gate.lock(); if (n > 0) n -= 1; gate.broadcast(); gate.unlock() }
    fun await() { gate.lock(); while (n > 0) gate.wait(); gate.unlock() }
    fun await(time: Long, unit: TimeUnit): Boolean {
        val until = NSDate.dateWithTimeIntervalSinceNow(time * unit.millis / 1000.0)
        gate.lock(); while (n > 0) if (!gate.waitUntilDate(until)) break
        val ok = n == 0; gate.unlock(); return ok
    }
}
