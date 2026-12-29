package com.buildplan.preview.analyzer.local

import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The embedded Node runtime: Node 26.14.0 as a shared library, started
 * through `libbuildapp_node_bridge.so` (`app/src/main/cpp/node_bridge.cpp`).
 *
 * Used ONLY inside a process of its own ([NodeProcessService]). Node can
 * be started once per process and cannot be stopped from outside except by
 * ending the process, which is exactly how the app uses it: one program, one
 * process, ended when the program is done with.
 */
object NodeRuntime {
    const val RUNTIME = "javet-node-android"
    const val NODE_VERSION = "26.14.0"
    const val LIBRARY = "libjavet-node-android.v.6.0.5.so"
    const val BRIDGE_LIBRARY = "libbuildapp_node_bridge.so"

    private val started = AtomicBoolean(false)

    @Volatile
    private var loadFailure: String? = null

    @Volatile
    private var loaded = false

    /** Load the bridge, which brings the runtime with it: loaded by its own name it would look for the Java classes of its publisher. The reason they could not be loaded, or null when they are loaded. */
    @Synchronized
    fun load(): String? {
        if (loaded) return null
        loadFailure?.let { return it }
        return try {
            System.loadLibrary("buildapp_node_bridge")
            loaded = true
            null
        } catch (e: UnsatisfiedLinkError) {
            Log.e(BRIDGE_LIBRARY, "the runtime was not loaded", e)
            "the embedded Node runtime could not be loaded: ${e.message}".also { loadFailure = it }
        }
    }

    /**
     * Run Node with `arguments` (argv, `node` first) and `environment`
     * (`KEY=VALUE`), on the calling thread, until the program ends. Returns
     * Node's exit code. A second call in the same process is refused.
     */
    fun runOnce(arguments: List<String>, environment: List<String>): Int {
        check(loaded) { "the runtime is not loaded" }
        check(started.compareAndSet(false, true)) { "Node has already run in this process" }
        return nativeStart(arguments.toTypedArray(), environment.toTypedArray())
    }

    val hasRun: Boolean get() = started.get()

    @JvmStatic
    private external fun nativeStart(arguments: Array<String>, environment: Array<String>): Int
}
