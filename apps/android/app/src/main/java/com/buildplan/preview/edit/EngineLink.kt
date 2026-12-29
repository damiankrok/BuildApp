package com.buildplan.preview.edit

import android.os.Build
import com.buildplan.preview.BuildConfig
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/** A running engine, as whoever started it holds it. */
interface EnginePort {
    /** One request, a JSON object on one line. Never waits; a line for an engine that is gone is lost. */
    fun send(line: String)

    /** End it now, whatever it is doing. Idempotent. */
    fun end()
}

interface EngineEvents {
    /** One line the engine wrote. On any thread, in order. */
    fun onLine(line: String)

    /** Nothing more will come: it ended, it died, or it never started. At most once. */
    fun onGone(reason: String)
}

/** Starts an engine. Throws [IOException] when it cannot even try. */
fun interface EngineLauncher {
    fun launch(events: EngineEvents): EnginePort
}

/** The engine died or went silent. What it had saved is saved. */
class EngineGone(message: String) : Exception(message)

/** Why an engine last fell, in the words it fell with: for the owner to pass on, never sent anywhere by itself. */
object EngineFault {
    @Volatile
    private var last: String? = null

    fun note(reason: String) { last = reason }

    fun words(): String = "BuildPlan ${BuildConfig.VERSION_CODE} · Android ${Build.VERSION.SDK_INT} · ${Build.MODEL}\n${last ?: "-"}"
}

/** An answer: [body] when it said yes, [refusal] when it said no. */
internal class EngineReply(val body: JsonObject, val refusal: EditRefusal?)

/**
 * The conversation with one engine process (`packages/editing/src/protocol.ts`): requests down one pipe, replies up
 * the other, one JSON object a line, matched by id. An engine that does not answer in time is as good as dead: it is
 * ended, and everyone who waits is told.
 */
internal class EngineLink(launcher: EngineLauncher) : EngineEvents {
    private val waiting = ConcurrentHashMap<Int, CompletableDeferred<EngineReply>>()
    private val ids = AtomicInteger()
    private val greeting = CompletableDeferred<Int>()
    private val over = AtomicBoolean(false)
    private val port: EnginePort = launcher.launch(this)

    val gone: Boolean get() = over.get()

    /** Wait for the engine's first line; the protocol it speaks. */
    suspend fun greeted(timeoutMs: Long): Int = withTimeoutOrNull(timeoutMs) { greeting.await() } ?: silence("the engine did not start")

    suspend fun ask(op: String, timeoutMs: Long, fields: Map<String, JsonElement> = emptyMap()): EngineReply {
        val id = ids.incrementAndGet()
        val answer = CompletableDeferred<EngineReply>()
        waiting[id] = answer
        if (gone) { waiting.remove(id); throw EngineGone("the engine is gone") }
        try {
            port.send(JsonObject(mapOf("id" to JsonPrimitive(id), "op" to JsonPrimitive(op)) + fields).toString())
            return withTimeoutOrNull(timeoutMs) { answer.await() } ?: silence("no answer to $op")
        } finally {
            waiting.remove(id)
        }
    }

    fun end() {
        port.end()
        onGone("ended")
    }

    private fun silence(what: String): Nothing {
        port.end()
        onGone(what)
        throw EngineGone(what)
    }

    override fun onLine(line: String) {
        val message = try {
            EDIT_JSON.parseToJsonElement(line) as? JsonObject
        } catch (e: SerializationException) {
            null
        } ?: return
        if ((message["ready"] as? JsonPrimitive)?.booleanOrNull == true) {
            greeting.complete((message["protocol"] as? JsonPrimitive)?.intOrNull ?: 0)
            return
        }
        val id = (message["id"] as? JsonPrimitive)?.intOrNull ?: return
        val answer = waiting[id] ?: return
        val ok = (message["ok"] as? JsonPrimitive)?.booleanOrNull == true
        answer.complete(EngineReply(message, if (ok) null else refusalOf(message)))
    }

    override fun onGone(reason: String) {
        if (!over.compareAndSet(false, true)) return
        val error = EngineGone(reason)
        greeting.completeExceptionally(error)
        for (answer in waiting.values) answer.completeExceptionally(error)
    }

    private fun refusalOf(message: JsonObject): EditRefusal = try {
        message["refusal"]?.let { EDIT_JSON.decodeFromJsonElement(EditRefusal.serializer(), it) }
    } catch (e: SerializationException) {
        null
    } ?: EditRefusal(INTERNAL)

    companion object {
        /** The engine's word for "something of my own went wrong". */
        const val INTERNAL = "INTERNAL"
    }
}

/** Every zero is written, no null is: to the engine a missing field and `null` are different things only inside `values`. */
internal val EDIT_JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false; coerceInputValues = true }
