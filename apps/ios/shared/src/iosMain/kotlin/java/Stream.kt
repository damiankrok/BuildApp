package java.util.stream
import platform.darwin.*
class IntStream private constructor(private val from: Int, private val to: Int) {
    fun parallel() = this
    fun forEach(each: (Int) -> Unit) = dispatch_apply((to - from).coerceAtLeast(0).toULong(), dispatch_get_global_queue(platform.posix.QOS_CLASS_USER_INITIATED.toLong(), 0u)) { each(from + it.toInt()) }
    companion object { fun range(a: Int, b: Int) = IntStream(a, b) }
}
