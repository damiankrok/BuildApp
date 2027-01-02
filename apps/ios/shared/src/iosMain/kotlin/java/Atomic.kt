@file:Suppress("unused")
@file:OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)
package java.util.concurrent.atomic

class AtomicBoolean(v: Boolean = false) {
    private val a = kotlin.concurrent.atomics.AtomicBoolean(v)
    fun get() = a.load(); fun set(v: Boolean) = a.store(v); fun getAndSet(v: Boolean) = a.exchange(v)
    fun compareAndSet(e: Boolean, v: Boolean) = a.compareAndSet(e, v)
}
class AtomicInteger(v: Int = 0) {
    private val a = kotlin.concurrent.atomics.AtomicInt(v)
    fun get() = a.load(); fun set(v: Int) = a.store(v); fun getAndSet(v: Int) = a.exchange(v)
    fun incrementAndGet() = a.addAndFetch(1); fun getAndIncrement() = a.fetchAndAdd(1); fun decrementAndGet() = a.addAndFetch(-1); fun addAndGet(d: Int) = a.addAndFetch(d)
    fun compareAndSet(e: Int, v: Int) = a.compareAndSet(e, v)
}
class AtomicLong(v: Long = 0) {
    private val a = kotlin.concurrent.atomics.AtomicLong(v)
    fun get() = a.load(); fun set(v: Long) = a.store(v); fun incrementAndGet() = a.addAndFetch(1L); fun getAndIncrement() = a.fetchAndAdd(1L); fun addAndGet(d: Long) = a.addAndFetch(d)
}
class AtomicReference<T>(v: T) {
    private val a = kotlin.concurrent.atomics.AtomicReference(v)
    fun get(): T = a.load(); fun set(v: T) = a.store(v); fun getAndSet(v: T): T = a.exchange(v); fun compareAndSet(e: T, v: T) = a.compareAndSet(e, v)
}
fun <T> AtomicReference(): AtomicReference<T?> = AtomicReference(null as T?)
