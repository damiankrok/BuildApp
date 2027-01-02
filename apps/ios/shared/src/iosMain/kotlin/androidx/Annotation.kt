package androidx.annotation
annotation class StringRes
annotation class ArrayRes
annotation class PluralsRes
annotation class DrawableRes
annotation class RequiresApi(val value: Int = 0, val api: Int = 0)
annotation class VisibleForTesting
annotation class WorkerThread
annotation class MainThread
annotation class AnyThread
annotation class FloatRange(val from: Double = 0.0, val to: Double = 0.0)
annotation class IntRange(val from: Long = 0, val to: Long = 0)
