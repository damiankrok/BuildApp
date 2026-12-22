package com.buildplan.preview.render

import android.util.Log
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** Something worked out once off the UI thread, one after another, and asked for again until it is there. */
internal class Later<T : Any>(make: () -> T) {
    private val work: Future<T> = desk.submit(Callable { make() })
    private var made: T? = null
    private var failed = false

    /** Null until it is ready; for good when it could not be made, which is logged once. */
    fun get(): T? {
        if (made == null && !failed && work.isDone) try {
            made = work.get()
        } catch (e: ExecutionException) {
            failed = true
            Log.e(RenderDiagnostics.TAG, "a weather detail could not be made", e)
        }
        return made
    }

    fun drop() { work.cancel(false) }

    private companion object {
        val desk = Executors.newSingleThreadExecutor { r -> Thread(r, "weather-desk").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    }
}
