@file:Suppress("unused")
package android.util

object Log {
    private fun say(l: String, tag: String, m: String, e: Throwable?): Int { platform.Foundation.NSLog("%@", "$l/$tag: $m" + (e?.let { "\n" + it.stackTraceToString() } ?: "")); return 0 }
    fun d(tag: String, m: String, e: Throwable? = null) = say("D", tag, m, e)
    fun i(tag: String, m: String, e: Throwable? = null) = say("I", tag, m, e)
    fun w(tag: String, m: String, e: Throwable? = null) = say("W", tag, m, e)
    fun w(tag: String, e: Throwable) = say("W", tag, "", e)
    fun e(tag: String, m: String, e: Throwable? = null) = say("E", tag, m, e)
}
open class LruCache<K : Any, V : Any>(private val most: Int) {
    private val kept = LinkedHashMap<K, V>()
    protected open fun sizeOf(key: K, value: V) = 1
    operator fun get(key: K): V? = java.lang.synchronized(this) { kept.remove(key)?.also { kept[key] = it } }
    fun put(key: K, value: V): V? = java.lang.synchronized(this) { val old = kept.remove(key); kept[key] = value; while (kept.entries.sumOf { sizeOf(it.key, it.value) } > most && kept.size > 1) kept.remove(kept.keys.first()); old }
    fun remove(key: K): V? = java.lang.synchronized(this) { kept.remove(key) }
    fun evictAll() = java.lang.synchronized(this) { kept.clear() }
    fun snapshot(): Map<K, V> = java.lang.synchronized(this) { LinkedHashMap(kept) }
}
