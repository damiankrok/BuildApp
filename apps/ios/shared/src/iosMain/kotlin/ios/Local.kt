package com.buildplan.preview.analyzer.local

import android.content.Context

// The analyzer reads plans with a runtime an iPhone does not let an app carry; the screen says so and offers the houses in the app.
data class LocalRunRequest(val program: String, val arguments: List<String>, val environment: List<String>)
interface LocalRunListener { fun onStarted(pid: Int); fun onLine(line: String); fun onExited(code: Int); fun onProcessGone(); fun onStartFailed(code: String, message: String) }
interface LocalRunHandle { fun cancel(); fun terminate() }
interface LocalRuntimeHost { fun start(request: LocalRunRequest, listener: LocalRunListener): LocalRunHandle }
class ServiceRuntimeHost(context: Context) : LocalRuntimeHost {
    override fun start(request: LocalRunRequest, listener: LocalRunListener): LocalRunHandle {
        listener.onStartFailed("NOT_HERE", "no local runtime on this phone")
        return object : LocalRunHandle { override fun cancel() {}; override fun terminate() {} }
    }
}
object NodeRuntime { const val RUNTIME = ""; const val NODE_VERSION = ""; const val LIBRARY = "none"; const val BRIDGE_LIBRARY = "none" }
