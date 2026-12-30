package com.buildplan.preview.render

import android.os.SystemClock
import android.util.Log

/** How long each part of opening a house took, in one line of the log: what the loading mark was waiting for. */
internal class OpeningTimes {
    private var last = 0L
    private val said = StringBuilder()

    fun begin() { last = SystemClock.elapsedRealtime(); said.setLength(0) }

    fun step(name: String) {
        val now = SystemClock.elapsedRealtime()
        said.append(name).append(' ').append(now - last).append(" ms, ")
        last = now
    }

    fun end() { Log.i(RenderDiagnostics.TAG, "house opened: ${said.removeSuffix(", ")}") }
}
