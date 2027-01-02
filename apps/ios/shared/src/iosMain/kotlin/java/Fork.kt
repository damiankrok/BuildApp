package java.util.concurrent
import platform.darwin.*
/** Work given to the phone's own threads; one that nobody has begun is done by whoever asks for it. */
class ForkJoinTask<T> internal constructor(private val work: Callable<T>) {
    private val begun = java.util.concurrent.atomic.AtomicBoolean(false); private val done = kotlinx.coroutines.CompletableDeferred<T>()
    internal fun run() { if (begun.compareAndSet(false, true)) try { done.complete(work.call()) } catch (e: Throwable) { done.completeExceptionally(e) } }
    fun get(): T { run(); return try { kotlinx.coroutines.runBlocking { done.await() } } catch (e: Throwable) { throw ExecutionException(e) } }
    fun join(): T = get()
    val isDone get() = done.isCompleted
}
class ForkJoinPool private constructor() {
    fun <T> submit(c: Callable<T>) = ForkJoinTask(c).also { t -> dispatch_async(dispatch_get_global_queue(platform.posix.QOS_CLASS_USER_INITIATED.toLong(), 0u)) { t.run() } }
    companion object { private val one = ForkJoinPool(); fun commonPool() = one }
}
