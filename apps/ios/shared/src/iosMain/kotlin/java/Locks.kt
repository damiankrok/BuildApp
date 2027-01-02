package java.util.concurrent.locks

import platform.Foundation.NSCondition

/** A lock its holder may take again, and the news waited for under it. */
class ReentrantLock {
    private val l = platform.Foundation.NSRecursiveLock()
    fun lock() = l.lock()
    fun unlock() = l.unlock()
    fun tryLock() = l.tryLock()
    fun newCondition() = Condition(this)
}
/** Waits with the lock open. Held once by whoever waits. */
class Condition internal constructor(private val of: ReentrantLock) {
    private val c = NSCondition(); private var news = 0L
    fun await() { c.lock(); val seen = news; of.unlock(); while (news == seen) c.wait(); c.unlock(); of.lock() }
    fun signalAll() { c.lock(); news++; c.broadcast(); c.unlock() }
}
inline fun <T> ReentrantLock.withLock(block: () -> T): T { lock(); try { return block() } finally { unlock() } }
