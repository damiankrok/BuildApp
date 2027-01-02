@file:OptIn(BetaInteropApi::class, ExperimentalForeignApi::class)
package com.buildplan.preview.edit

import android.content.Context
import com.buildplan.ios.toByteArray
import com.buildplan.ios.toData
import java.io.File
import java.io.IOException
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSBundle
import platform.Foundation.NSError
import platform.Foundation.NSURL
import platform.Foundation.base64EncodedStringWithOptions
import platform.WebKit.*
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

class HouseEditorService
class SketchEngineService

/**
 * The editor's engine on an iPhone: the same program, in a web view nobody sees, which is a process of its own and the
 * only place where the phone compiles a script to its own code. Lines go in by a call and come out as messages; the
 * engine's files are read and written here, in the folder of the app, by the one question a page can wait on.
 */
class NodeEngine private constructor(private val page: File) : EngineLauncher {
    override fun launch(events: EngineEvents): EnginePort = Running(events).also { r -> dispatch_async(dispatch_get_main_queue()) { r.start() } }

    private inner class Running(private val events: EngineEvents) : EnginePort {
        private val ears = Ears(::heard, ::gone, ::answer)
        private var web: WKWebView? = null
        private var open = false; private var ended = false
        private val waiting = ArrayDeque<String>()
        fun start() {
            if (ended) return
            val how = WKWebViewConfiguration().apply { userContentController.addScriptMessageHandler(ears, "line"); websiteDataStore = WKWebsiteDataStore.nonPersistentDataStore() }
            val w = WKWebView(CGRectMake(0.0, 0.0, 1.0, 1.0), how)
            w.UIDelegate = ears; w.navigationDelegate = ears; w.alpha = 0.01; w.userInteractionEnabled = false
            // Outside a window the phone puts a page to sleep.
            platform.UIKit.UIApplication.sharedApplication.keyWindow?.insertSubview(w, 0)
            web = w
            val at = NSURL.fileURLWithPath(page.path)
            w.loadFileURL(at, requireNotNull(at.URLByDeletingLastPathComponent))
        }
        override fun send(line: String) = dispatch_async(dispatch_get_main_queue()) { if (!ended) { if (open) say(line) else waiting.addLast(line) } }
        private fun say(line: String) { web?.evaluateJavaScript("houseEditor(${JsonPrimitive(line)})", null) }
        override fun end() = dispatch_async(dispatch_get_main_queue()) { close() }
        private fun close(): Boolean {
            if (ended) return false
            ended = true
            web?.let { it.configuration.userContentController.removeAllScriptMessageHandlers(); it.stopLoading(); it.removeFromSuperview() }; web = null
            return true
        }
        private fun gone(why: String) { if (close()) { EngineFault.note(why); events.onGone(why) } }

        private fun heard(line: String) {
            if (!open) { open = true; while (waiting.isNotEmpty()) say(waiting.removeFirst()) }
            events.onLine(line)
        }
    }

    /** `[what, path, …]`; "+" and the answer, or "-" and why not. */
    private fun answer(question: String): String = try {
        val q = Json.parseToJsonElement(question).jsonArray.map { it.jsonPrimitive.content }
        val f = File(if (q[0] == "room") HOME else q[1])
        if (!f.path.startsWith(HOME)) throw IOException("outside the app")
        "+" + when (q[0]) {
            "room" -> q[1].length.toString()
            "has" -> if (f.exists()) "1" else ""
            "read" -> f.readText()
            "bytes" -> f.readBytes().toData().base64EncodedStringWithOptions(0u)
            "write" -> { f.writeText(q[2]); "" }
            "more" -> { java.io.FileOutputStream(f, true).use { it.write(q[2].encodeToByteArray()) }; "" }
            "folder" -> { if (!f.isDirectory && !f.mkdirs()) throw IOException("no folder ${f.name}"); "" }
            "move" -> { if (!f.renameTo(File(q[2]))) throw IOException("cannot move ${f.name}"); "" }
            "drop" -> { f.delete(); "" }
            else -> throw IOException("unknown question")
        }
    } catch (e: IOException) { "-" + e.message } catch (e: IllegalArgumentException) { "-" + e.message }

    companion object {
        private val HOME = platform.Foundation.NSHomeDirectory()
        fun of(context: Context, service: Any? = null): NodeEngine? = File(NSBundle.mainBundle.resourcePath + "/engine/index.html").takeIf { it.isFile }?.let { NodeEngine(it) }
    }
}

/** What the phone's page says back. */
private class Ears(private val heard: (String) -> Unit, private val gone: (String) -> Unit, private val answer: (String) -> String) : NSObject(), WKScriptMessageHandlerProtocol, WKUIDelegateProtocol, WKNavigationDelegateProtocol {
    override fun userContentController(userContentController: WKUserContentController, didReceiveScriptMessage: WKScriptMessage) { (didReceiveScriptMessage.body as? String)?.let(heard) }
    override fun webViewWebContentProcessDidTerminate(webView: WKWebView) = gone("the engine's process is gone")
    @ObjCSignatureOverride override fun webView(webView: WKWebView, didFailNavigation: WKNavigation?, withError: NSError) = gone(withError.localizedDescription)
    @ObjCSignatureOverride override fun webView(webView: WKWebView, didFailProvisionalNavigation: WKNavigation?, withError: NSError) = gone(withError.localizedDescription)
    override fun webView(webView: WKWebView, runJavaScriptTextInputPanelWithPrompt: String, defaultText: String?, initiatedByFrame: WKFrameInfo, completionHandler: (String?) -> Unit) =
        completionHandler(answer(runJavaScriptTextInputPanelWithPrompt))
}
