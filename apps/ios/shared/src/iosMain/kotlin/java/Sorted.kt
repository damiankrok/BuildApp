package java.util
/** Kept in the order of its keys; sorted again when it is next read after a change. */
class TreeMap<K, V>(private val by: Comparator<in K>) : AbstractMutableMap<K, V>() {
    private val inner = HashMap<K, V>(); private var order: List<K>? = null
    private fun sorted() = order ?: inner.keys.sortedWith(by).also { order = it }
    override val size get() = inner.size
    override fun get(key: K) = inner[key]
    override fun containsKey(key: K) = inner.containsKey(key)
    override fun put(key: K, value: V): V? { if (!inner.containsKey(key)) order = null; return inner.put(key, value) }
    override fun remove(key: K): V? { order = null; return inner.remove(key) }
    override fun clear() { order = null; inner.clear() }
    fun firstKey() = sorted().first(); fun lastKey() = sorted().last()
    private inner class One(override val key: K) : MutableMap.MutableEntry<K, V> {
        @Suppress("UNCHECKED_CAST") override val value get() = inner[key] as V
        override fun setValue(newValue: V): V { val old = value; inner[key] = newValue; return old }
    }
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> = object : AbstractMutableSet<MutableMap.MutableEntry<K, V>>() {
        override val size get() = inner.size
        override fun add(element: MutableMap.MutableEntry<K, V>): Boolean { put(element.key, element.value); return true }
        override fun iterator() = object : MutableIterator<MutableMap.MutableEntry<K, V>> {
            private val at = sorted().iterator(); private var last: K? = null
            override fun hasNext() = at.hasNext()
            override fun next(): MutableMap.MutableEntry<K, V> = at.next().let { last = it; One(it) }
            @Suppress("UNCHECKED_CAST") override fun remove() { this@TreeMap.remove(last as K) }
        }
    }
}
class TreeSet<T>(by: Comparator<in T>) : AbstractMutableSet<T>() {
    private val inner = TreeMap<T, Boolean>(by)
    override val size get() = inner.size
    override fun add(element: T) = inner.put(element, true) == null
    override fun remove(element: T) = inner.remove(element) != null
    override fun contains(element: T) = inner.containsKey(element)
    override fun clear() = inner.clear()
    override fun iterator(): MutableIterator<T> { val at = inner.entries.iterator(); return object : MutableIterator<T> { override fun hasNext() = at.hasNext(); override fun next() = at.next().key; override fun remove() = at.remove() } }
}
typealias SortedMap<K, V> = TreeMap<K, V>
typealias SortedSet<T> = TreeSet<T>
fun <K : Comparable<K>, V> sortedMapOf(vararg p: Pair<K, V>) = TreeMap<K, V>(naturalOrder()).apply { p.forEach { (k, v) -> put(k, v) } }
fun <T : Comparable<T>> sortedSetOf(vararg t: T) = TreeSet<T>(naturalOrder()).apply { addAll(t) }
fun <K : Comparable<K>, V> Map<K, V>.toSortedMap() = TreeMap<K, V>(naturalOrder()).also { it.putAll(this) }
fun <K, V> Map<K, V>.toSortedMap(by: Comparator<in K>) = TreeMap<K, V>(by).also { it.putAll(this) }
fun <T : Comparable<T>> Iterable<T>.toSortedSet() = TreeSet<T>(naturalOrder()).also { it.addAll(this) }
fun <K, V : Any> MutableMap<K, V>.merge(k: K, v: V, how: (V, V) -> V?): V? { val n = this[k]?.let { how(it, v) ?: run { remove(k); return null } } ?: v; this[k] = n; return n }
fun <K, V : Any> MutableMap<K, V>.putIfAbsent(k: K, v: V): V? { val old = this[k]; if (old == null) this[k] = v; return old }
class WeakHashMap<K, V> : MutableMap<K, V> by LinkedHashMap()
