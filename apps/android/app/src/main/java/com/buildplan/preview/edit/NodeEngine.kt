package com.buildplan.preview.edit

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.ParcelFileDescriptor
import com.buildplan.preview.analyzer.local.LocalAvailability
import com.buildplan.preview.analyzer.local.LocalProgram
import com.buildplan.preview.analyzer.local.LocalRunHandle
import com.buildplan.preview.analyzer.local.LocalRunListener
import com.buildplan.preview.analyzer.local.LocalRunRequest
import com.buildplan.preview.analyzer.local.LocalRuntimeFiles
import com.buildplan.preview.analyzer.local.NodePipes
import com.buildplan.preview.analyzer.local.NodeProcessService
import com.buildplan.preview.analyzer.local.ServiceRuntimeHost
import java.io.File
import java.io.IOException

/**
 * The engine in the embedded Node runtime: `apps/house-editor`, bundled into the APK, in a process of its own
 * (`:editor` for the open house, `:sketch` for a house being built of a drawing).
 *
 * The app keeps its own ends of the engine's two pipes and reads and writes them itself, so a line is as long as it
 * needs to be and none of it passes through the main thread.
 */
class NodeEngine private constructor(context: Context, private val files: LocalRuntimeFiles, service: Class<out NodeProcessService>) : EngineLauncher {
    private val host = ServiceRuntimeHost(context, service)
    private val main = Handler(Looper.getMainLooper())

    override fun launch(events: EngineEvents): EnginePort {
        val installed = files.install()
        val up = ParcelFileDescriptor.createPipe()
        val down = try {
            ParcelFileDescriptor.createPipe()
        } catch (e: IOException) {
            up.forEach { it.close() }
            throw e
        }
        val request = LocalRunRequest(installed.entry.absolutePath, emptyList(), listOf("NODE_ENV=production"), NodePipes(events = up[1], control = down[0]))
        return Running(events, up[0], down[1]).also { it.start(request) }
    }

    private inner class Running(private val events: EngineEvents, private val from: ParcelFileDescriptor, to: ParcelFileDescriptor) : EnginePort, LocalRunListener {
        private val out = ParcelFileDescriptor.AutoCloseOutputStream(to)
        /** Writing waits when the engine is busy and the pipe is full: never on a thread that draws. */
        private val desk = HandlerThread("editor-requests").apply { start() }
        private val writer = Handler(desk.looper)
        private var run: LocalRunHandle? = null
        private val ended = java.util.concurrent.atomic.AtomicBoolean(false)
        private var failed = false

        fun start(request: LocalRunRequest) {
            Thread({
                try {
                    ParcelFileDescriptor.AutoCloseInputStream(from).bufferedReader(Charsets.UTF_8).useLines { lines ->
                        for (text in lines) if (text.isNotBlank()) events.onLine(text)
                    }
                } catch (e: IOException) {
                    // The other end went with its process; said below.
                }
                events.onGone("the engine's pipe closed")
                end()
            }, "editor-replies").apply { isDaemon = true }.start()
            main.post { if (ended.get()) request.pipes?.close() else run = host.start(request, this) }
        }

        override fun send(line: String) {
            writer.post {
                try {
                    out.write((line + "\n").encodeToByteArray())
                    out.flush()
                } catch (e: IOException) {
                    // The engine is gone; the reader has seen it too.
                }
            }
        }

        override fun end() {
            if (!ended.compareAndSet(false, true)) return
            writer.post { try { out.close() } catch (e: IOException) { /* closed with its process */ } }
            desk.quitSafely()
            main.post { run?.terminate() }
        }

        override fun onStarted(pid: Int) { if (ended.get()) run?.terminate() }
        override fun onLine(line: String) = Unit
        /** Its last lines may still be in the pipe; the end of the pipe says the rest. */
        override fun onExited(code: Int) = Unit
        override fun onProcessGone() {
            if (!ended.get() && !failed) EngineFault.note("the engine's process is gone")
            main.postDelayed({ gone("the engine's process is gone") }, LAST_WORDS_MS)
        }
        override fun onStartFailed(code: String, message: String) {
            failed = true
            EngineFault.note("$code: $message")
            gone(message)
        }

        private fun gone(reason: String) {
            events.onGone(reason)
            end()
        }
    }

    companion object {
        private val PROGRAM = LocalProgram(assetDir = "house-editor", schema = "buildapp.house-editor-runtime", protocol = 1, bundle = "editor.mjs")
        private const val DIR = "house-editor"
        private const val LAST_WORDS_MS = 300L

        /**
         * The engine of this installation, or null: a build without it, or a processor it was not built for. Node starts
         * once in a process and a [service] has one process, so whoever needs an engine beside another's names its own.
         */
        fun of(context: Context, service: Class<out NodeProcessService> = HouseEditorService::class.java): NodeEngine? {
            val files = LocalRuntimeFiles(File(context.filesDir, DIR), PROGRAM) { name -> try { context.assets.open(name) } catch (e: IOException) { null } }
            return if (LocalAvailability.of(context, files).available) NodeEngine(context, files, service) else null
        }
    }
}
