@file:OptIn(ExperimentalForeignApi::class)
package com.buildplan.preview.sound

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.lang.Thread
import java.util.concurrent.locks.ReentrantLock
import java.util.concurrent.locks.withLock
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.get
import kotlinx.cinterop.set
import platform.AVFAudio.*
import platform.Foundation.NSURL

/** The iPhone's [AppSound]: the same choices and the same mixer of the world, over the phone's own sound engine. The silent switch and other apps' music are kept to. */
internal class AppSound(context: Context, private val prefs: SharedPreferences) : Speaker {
    private val assets = context.assets
    private val session get() = AVAudioSession.sharedInstance()
    var choice by mutableStateOf(SoundChoice(prefs.getBoolean(KEY_ON, true), prefs.getInt(KEY_WORLD, SoundChoice.USUAL_WORLD), prefs.getInt(KEY_TOUCH, SoundChoice.USUAL_TOUCH)))
        private set
    var around by mutableStateOf(Around())
        private set
    fun choose(next: SoundChoice, done: Boolean = true) {
        choice = next
        if (done) prefs.edit().putBoolean(KEY_ON, next.on).putInt(KEY_WORLD, next.world).putInt(KEY_TOUCH, next.touch).apply()
        look()
    }
    private val main = Handler(Looper.getMainLooper())
    private var inFront = false
    private val tick = java.lang.Runnable { look() }
    fun resume() { if (!inFront) { inFront = true; look() } }
    fun pause() { if (inFront) { inFront = false; look() } }
    private fun look() {
        val now = Around(inFront, true, false, inFront && session.isOtherAudioPlaying(), inFront && session.secondaryAudioShouldBeSilencedHint, session.outputVolume > 0f)
        if (now != around) around = now
        touchVolume = SoundManners.volume(SoundSide.TOUCH, choice, around); worldVolume = SoundManners.volume(SoundSide.WORLD, choice, around)
        val t = touchVolume; val w = worldVolume; val cut = SoundManners.atOnce(around) || !choice.on
        desk.post { if (t > 0f || w > 0f) start() else if (cut) hush(); levels(w, SoundManners.atOnce(around)) }
        main.removeCallbacks(tick); if (inFront && choice.on) main.postDelayed(tick, 1_500)
    }
    private var touchVolume = 0f
    private var worldVolume = 0f
    val worldHeard get() = worldVolume > 0f

    private val desk = Handler(HandlerThread("sounds").looper)
    private val engine = AVAudioEngine()
    private val wide = AVAudioFormat(standardFormatWithSampleRate = SOUND_RATE.toDouble(), channels = 2u)
    private val narrow = AVAudioFormat(standardFormatWithSampleRate = SOUND_RATE.toDouble(), channels = 1u)
    private inner class Voice { val node = AVAudioPlayerNode(); val speed = AVAudioUnitVarispeed(); var ticket = 0; init { engine.attachNode(node); engine.attachNode(speed); engine.connect(node, speed, narrow); engine.connect(speed, engine.mainMixerNode, narrow) } }
    private var voices = emptyList<Voice>()
    private val world = AVAudioPlayerNode()
    private val short = HashMap<String, AVAudioPCMBuffer?>()
    private var tickets = 0

    private fun start() {
        if (voices.isEmpty()) {
            session.setCategory(AVAudioSessionCategoryAmbient, null)
            voices = List(STREAMS) { Voice() }
            engine.attachNode(world); engine.connect(world, engine.mainMixerNode, wide)
        }
        if (!engine.isRunning()) { session.setActive(true, null); engine.prepare(); if (!engine.startAndReturnError(null)) Log.w(TAG, "the sound engine did not start") else { voices.forEach { it.node.play() }; world.play() } }
    }
    private fun hush() { voices.forEach { it.node.stop() }; world.stop(); engine.pause() }

    override fun play(sound: Sfx, variant: Int, gain: Float, pan: Float, rate: Float): Int {
        val volume = gain * if (sound.side == SoundSide.TOUCH) touchVolume else worldVolume
        if (volume < 0.004f) return 0
        val ticket = ++tickets
        desk.post {
            if (!engine.isRunning()) return@post
            val data = short.getOrPut(sound.path(variant)) { read(sound.path(variant)) } ?: return@post
            val v = voices.minBy { it.ticket }
            v.ticket = ticket; v.node.stop(); v.node.volume = volume.coerceIn(0f, 1f); v.node.pan = pan.coerceIn(-1f, 1f); v.speed.rate = rate.coerceIn(0.5f, 2f)
            v.node.scheduleBuffer(data, null); v.node.play()
        }
        return ticket
    }
    override fun stop(playing: Int) { if (playing != 0) desk.post { voices.firstOrNull { it.ticket == playing }?.let { fade(it, playing) } } }
    private fun fade(v: Voice, ticket: Int) {
        if (v.ticket != ticket) return
        v.node.volume *= 0.35f
        if (v.node.volume < 0.02f) v.node.stop() else desk.postDelayed({ fade(v, ticket) }, 12)
    }

    /** One file as the engine plays it; the app carries them in a kind the phone reads. */
    private fun read(path: String): AVAudioPCMBuffer? {
        val at = assets.file("sound/" + path.removePrefix("sound/").removeSuffix(".ogg").replace('/', '_') + ".m4a")
        val file = AVAudioFile(forReading = NSURL.fileURLWithPath(at.path), error = null)
        val out = AVAudioPCMBuffer(pCMFormat = file.processingFormat, frameCapacity = file.length.toUInt())
        return out.takeIf { at.isFile && file.readIntoBuffer(it, null) } ?: null.also { Log.w(TAG, "no $path") }
    }
    private fun decode(path: String): ShortArray? = read(path)?.let { b -> val from = b.floatChannelData?.get(0) ?: return null; ShortArray(b.frameLength.toInt()) { (from[it] * 32767f).toInt().coerceIn(-32768, 32767).toShort() } }

    // ---- the world: its mixer fills a few blocks ahead, on a thread of its own ------------------------------------
    private val lock = ReentrantLock()
    private val news = lock.newCondition()
    private val wanted = WorldLevels()
    private var volume = 0f
    private var cut = false
    private var song: Song? = null
    private var aimed: Song? = null
    private var fresh = false
    private var closed = false
    private var ahead = 0
    private var thread: Thread? = null
    private fun levels(v: Float, atOnce: Boolean) = lock.withLock {
        if (v == volume) return@withLock
        volume = v; if (atOnce) cut = true
        if (v > 0f && thread == null && !closed) thread = Thread({ run() }, "world").also { it.start() }
        fresh = true; news.signalAll()
    }
    fun air(levels: WorldLevels) = lock.withLock { wanted.copyFrom(levels); fresh = true; news.signalAll() }
    fun sing(next: Song) = lock.withLock { if (volume > 0f) { song = next; fresh = true; news.signalAll() } }
    fun aim(to: Song) = lock.withLock { if (volume > 0f) { aimed = to; fresh = true; news.signalAll() } }
    private fun run() {
        val mixer = WorldMixer(); val birds = HashMap<String, ShortArray?>(); val asked = HashSet<String>(); val block = ShortArray(WorldMixer.BLOCK * 2)
        while (true) {
            var next: Song? = null
            lock.withLock {
                while (!closed && !fresh && (mixer.idle || ahead >= AHEAD)) news.await()
                if (closed) return
                if (fresh) {
                    mixer.target.copyFrom(wanted); if (volume > 0f) mixer.volume = volume; mixer.audible = volume > 0f
                    next = song; song = null; aimed?.let(mixer::aim); aimed = null; fresh = false
                }
                if (cut) { cut = false; mixer.cut() }
            }
            if (mixer.audible) for (bed in Bed.entries) if (mixer.target.gain[bed.ordinal] > 0f && asked.add(bed.path)) decode(bed.path)?.let { turnOf(it, bed.seconds * SOUND_RATE) }?.let { mixer.put(bed, it) }
            next?.let { s -> val path = s.voice.path(s.variant); birds.getOrPut(path) { decode(path) }?.let { mixer.sing(it, s) } }
            if (mixer.idle || lock.withLock { ahead >= AHEAD }) continue
            mixer.render(block, WorldMixer.BLOCK)
            val out = AVAudioPCMBuffer(pCMFormat = wide, frameCapacity = WorldMixer.BLOCK.toUInt()).apply { frameLength = WorldMixer.BLOCK.toUInt() }
            val l = out.floatChannelData?.get(0) ?: return; val r = out.floatChannelData?.get(1) ?: return
            for (i in 0 until WorldMixer.BLOCK) { l[i] = block[2 * i] / 32768f; r[i] = block[2 * i + 1] / 32768f }
            lock.withLock { ahead++ }
            world.scheduleBuffer(out) { lock.withLock { ahead--; news.signalAll() } }
        }
    }
    fun close() { pause(); lock.withLock { closed = true; news.signalAll() }; desk.post { engine.stop() } }
    private companion object { const val TAG = "BuildPlanSound"; const val KEY_ON = "sound.on"; const val KEY_WORLD = "sound.world"; const val KEY_TOUCH = "sound.touch"; const val STREAMS = 6; const val AHEAD = 3 }
}
