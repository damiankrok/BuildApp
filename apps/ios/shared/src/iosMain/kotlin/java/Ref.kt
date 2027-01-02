package java.lang.ref

class WeakReference<T : Any>(of: T?) { private val ref = of?.let { kotlin.native.ref.WeakReference(it) }; fun get(): T? = ref?.get() }
