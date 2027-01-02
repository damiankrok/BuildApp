@file:Suppress("unused", "UNUSED_PARAMETER", "FunctionName")
package android.os

import kotlin.native.identityHashCode
import platform.Foundation.NSThread
import platform.Foundation.isLowPowerModeEnabled
import platform.Foundation.thermalState
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSEC_PER_MSEC
import platform.darwin.dispatch_after
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_queue_create
import platform.darwin.dispatch_queue_t
import platform.darwin.dispatch_time

object Build {
    val MODEL: String get() = platform.UIKit.UIDevice.currentDevice.model
    val MANUFACTURER = "Apple"
    val SUPPORTED_ABIS = arrayOf("arm64")
    val SUPPORTED_64_BIT_ABIS = arrayOf("arm64")
    /** As new as the newest the app asks about, so that it takes none of its roads for old phones. */
    object VERSION { const val SDK_INT = 35; val RELEASE: String get() = platform.UIKit.UIDevice.currentDevice.systemVersion }
    object VERSION_CODES { const val O = 26; const val P = 28; const val Q = 29; const val R = 30; const val S = 31; const val S_V2 = 32; const val TIRAMISU = 33; const val UPSIDE_DOWN_CAKE = 34; const val VANILLA_ICE_CREAM = 35 }
}

class Looper internal constructor(internal val queue: dispatch_queue_t, private val main: Boolean) {
    val isCurrentThread: Boolean get() = if (main) NSThread.isMainThread else false
    val thread: java.lang.Thread get() = java.lang.Thread.currentThread()
    fun quit() {}
    fun quitSafely() {}
    companion object {
        private val one = Looper(dispatch_get_main_queue(), true)
        fun getMainLooper() = one
        fun myLooper(): Looper? = if (NSThread.isMainThread) one else null
    }
}
class HandlerThread(name: String, priority: Int = 0) { val looper = Looper(dispatch_queue_create(name, null), false); fun start() {}; fun quitSafely() {}; fun quit() {} }

/** Notes left for a queue. A note can be taken back until it is read. */
open class Handler(val looper: Looper = Looper.getMainLooper()) {
    private class Note(val task: Any) { var gone = false }
    private val notes = ArrayList<Note>()
    private fun leave(task: Any, ms: Long, run: () -> Unit): Boolean {
        val note = Note(task)
        java.lang.synchronized(this) { notes.add(note) }
        val go = { val live = java.lang.synchronized(this) { notes.remove(note); !note.gone }; if (live) run() }
        if (ms <= 0) dispatch_async(looper.queue, go) else dispatch_after(dispatch_time(DISPATCH_TIME_NOW, ms * NSEC_PER_MSEC.toLong()), looper.queue, go)
        return true
    }
    fun post(task: () -> Unit) = leave(task, 0, task)
    fun post(task: java.lang.Runnable) = leave(task, 0) { task.run() }
    fun postDelayed(task: () -> Unit, ms: Long) = leave(task, ms, task)
    fun postDelayed(task: java.lang.Runnable, ms: Long) = leave(task, ms) { task.run() }
    fun removeCallbacks(task: Any) = java.lang.synchronized(this) { notes.forEach { if (it.task === task) it.gone = true } }
    fun removeCallbacksAndMessages(token: Any?) = java.lang.synchronized(this) { notes.forEach { it.gone = true } }
}

object SystemClock { fun elapsedRealtime() = java.lang.System.nanoTime() / 1_000_000; fun uptimeMillis() = elapsedRealtime(); fun elapsedRealtimeNanos() = java.lang.System.nanoTime(); fun sleep(ms: Long) = java.lang.Thread.sleep(ms) }
object Process { const val THREAD_PRIORITY_AUDIO = -16; const val THREAD_PRIORITY_BACKGROUND = 10; const val THREAD_PRIORITY_DISPLAY = -4; const val THREAD_PRIORITY_DEFAULT = 0; const val THREAD_PRIORITY_LESS_FAVORABLE = 1; const val THREAD_PRIORITY_MORE_FAVORABLE = -1; fun setThreadPriority(p: Int) {}; fun myPid() = platform.posix.getpid() }
class Bundle
class CancellationSignal { fun cancel() {} }
class PowerManager {
    fun interface OnThermalStatusChangedListener { fun onThermalStatusChanged(status: Int) }
    val currentThermalStatus: Int get() = when (platform.Foundation.NSProcessInfo.processInfo.thermalState) { platform.Foundation.NSProcessInfoThermalState.NSProcessInfoThermalStateNominal -> 0; platform.Foundation.NSProcessInfoThermalState.NSProcessInfoThermalStateFair -> 1; else -> 3 }
    fun addThermalStatusListener(l: OnThermalStatusChangedListener) { heat[l] = platform.Foundation.NSNotificationCenter.defaultCenter.addObserverForName(platform.Foundation.NSProcessInfoThermalStateDidChangeNotification, null, platform.Foundation.NSOperationQueue.mainQueue) { l.onThermalStatusChanged(currentThermalStatus) } }
    fun removeThermalStatusListener(l: OnThermalStatusChangedListener) { heat.remove(l)?.let { platform.Foundation.NSNotificationCenter.defaultCenter.removeObserver(it) } } val isPowerSaveMode: Boolean get() = platform.Foundation.NSProcessInfo.processInfo.isLowPowerModeEnabled(); companion object { const val ACTION_POWER_SAVE_MODE_CHANGED = "power"; const val THERMAL_STATUS_MODERATE = 2; const val THERMAL_STATUS_SEVERE = 3; private val heat = HashMap<OnThermalStatusChangedListener, platform.darwin.NSObjectProtocol>() } }
object Trace { fun beginSection(n: String) {}; fun endSection() {} }
object Debug { fun getNativeHeapAllocatedSize() = 0L }
