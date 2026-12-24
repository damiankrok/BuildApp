package com.buildplan.preview.sound

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.SoundPool
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.buildplan.preview.presentation.BirdVoice
import java.io.IOException
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * The app's ears and mouth on the phone. Two players, because there are two kinds of sound:
 *
 * The short ones go through a `SoundPool`: decoded once, started within a couple of frames of the touch, and costing
 * nothing between them. The world's loops go through one stream of our own ([WorldMixer]): a pool cannot fade a loop,
 * muffle it under snow or close it without a click, six looping players would be six wakeful tracks, and one deep-buffered
 * stream that sleeps as soon as it is quiet is next to nothing. A loop is decoded the first time it is wanted.
 *
 * No audio focus is ever asked for: asking would stop or turn down whatever the owner listens to. Instead the app
 * listens to who else plays ([SoundManners]) and steps back itself. Everything here runs on two threads of its own; the
 * main thread only leaves notes.
 */
internal class AppSound(context: Context, private val prefs: SharedPreferences) : Speaker {
    private val app = context.applicationContext
    private val audio = app.getSystemService(AudioManager::class.java)

    var choice by mutableStateOf(SoundChoice(prefs.getBoolean(KEY_ON, true), prefs.getInt(KEY_WORLD, SoundChoice.USUAL_WORLD), prefs.getInt(KEY_TOUCH, SoundChoice.USUAL_TOUCH)))
        private set

    /** Somebody else's music or a silent phone: said beside the switch, so quiet is never a riddle. */
    var around by mutableStateOf(Around())
        private set

    /** [done] is false while a finger is still on the slider: nothing is written until it lifts. */
    fun choose(next: SoundChoice, done: Boolean = true) {
        val turned = choice.on != next.on
        choice = next
        if (done) prefs.edit().putBoolean(KEY_ON, next.on).putInt(KEY_WORLD, next.world).putInt(KEY_TOUCH, next.touch).apply()
        // While it was off nobody was looking who else plays.
        if (turned) look() else apply()
    }

    // ---- who else is there ----------------------------------------------------------------------------------------

    private val main = Handler(Looper.getMainLooper())
    private var inFront = false

    private val ringer = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = look() }
    private val others = object : AudioManager.AudioPlaybackCallback() {
        // Called for every sound of our own too: only a change among the others is worth a look round.
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) { if (whoPlays(configs) != whoPlayed) look() }
    }

    /** The screen shows the house and it can be touched. */
    fun resume() {
        if (inFront || audio == null) return
        inFront = true
        androidx.core.content.ContextCompat.registerReceiver(app, ringer, IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        audio.registerAudioPlaybackCallback(others, main)
        main.removeCallbacks(tick)
        look()
    }

    fun pause() {
        if (!inFront) return
        inFront = false
        app.unregisterReceiver(ringer)
        audio?.unregisterAudioPlaybackCallback(others)
        main.removeCallbacks(tick)
        look()
    }

    /** What no callback tells of: a call answered while the app stays in front, the volume keys. */
    private val tick = Runnable { look() }

    private var whoPlayed = 0

    /** Music 1, a call or a ring 2, speech 4. The app's own sounds are a game's, so whatever plays as media is somebody else's. */
    private fun whoPlays(configs: List<AudioPlaybackConfiguration>): Int {
        var who = 0
        for (c in configs) who = who or when (c.audioAttributes.usage) {
            AudioAttributes.USAGE_MEDIA -> 1
            AudioAttributes.USAGE_VOICE_COMMUNICATION, AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING,
            AudioAttributes.USAGE_NOTIFICATION_RINGTONE, AudioAttributes.USAGE_ALARM -> 2
            AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY, AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, AudioAttributes.USAGE_ASSISTANT -> 4
            else -> 0
        }
        return who
    }

    private fun look() {
        val a = audio ?: return
        val who = if (inFront) whoPlays(a.activePlaybackConfigurations) else 0
        whoPlayed = who
        val now = Around(inFront, a.ringerMode == AudioManager.RINGER_MODE_NORMAL, a.mode != AudioManager.MODE_NORMAL || who and 2 != 0, who and 1 != 0, who and 4 != 0,
            a.getStreamVolume(AudioManager.STREAM_MUSIC) > 0)
        if (now != around) around = now
        apply()
        main.removeCallbacks(tick)
        if (inFront && choice.on) main.postDelayed(tick, TICK_MS)
    }

    private var touchVolume = 0f
    private var worldVolume = 0f

    private fun apply() {
        touchVolume = SoundManners.volume(SoundSide.TOUCH, choice, around)
        worldVolume = SoundManners.volume(SoundSide.WORLD, choice, around)
        if (touchVolume > 0f || worldVolume > 0f) pool.load()
        if (SoundManners.atOnce(around) || !choice.on) pool.hush()
        world.volume(worldVolume, SoundManners.atOnce(around))
    }

    /** Whether the house is worth watching for sounds at all now. */
    val worldHeard get() = worldVolume > 0f

    // ---- short sounds ---------------------------------------------------------------------------------------------

    override fun play(sound: Sfx, variant: Int, gain: Float, pan: Float, rate: Float): Int {
        val volume = gain * if (sound.side == SoundSide.TOUCH) touchVolume else worldVolume
        if (volume < 0.004f) return 0
        return pool.play(sound, variant, volume * (1f - pan.coerceAtLeast(0f) * 0.8f), volume * (1f + pan.coerceAtMost(0f) * 0.8f), rate)
    }

    override fun stop(playing: Int) = pool.stop(playing)

    private val pool = Pool()

    private inner class Pool {
        private var worker: Handler? = null
        private var pool: SoundPool? = null
        private val ids = Array(Sfx.entries.size) { IntArray(Sfx.entries[it].variants) }
        /** Loaded and playable. Like the pool itself it belongs to the worker. */
        private val ready = java.util.BitSet()
        private val streams = android.util.SparseIntArray()
        private var tickets = 0

        fun load() {
            if (worker != null) return
            val h = Handler(HandlerThread("sounds", Process.THREAD_PRIORITY_AUDIO).also { it.start() }.looper)
            worker = h
            h.post {
                val p = SoundPool.Builder().setMaxStreams(STREAMS).setAudioAttributes(ATTRIBUTES).build()
                p.setOnLoadCompleteListener { _, id, status -> if (status == 0) ready.set(id) else Log.w(TAG, "sound $id did not load: $status") }
                // The touches first: they may be wanted at once.
                for (s in Sfx.entries.sortedByDescending { it.side }) for (v in 0 until s.variants) try {
                    app.assets.openFd(s.path(v)).use { ids[s.ordinal][v] = p.load(it, 1) }
                } catch (e: IOException) {
                    Log.w(TAG, "no ${s.path(v)}", e)
                }
                pool = p
            }
        }

        fun play(sound: Sfx, variant: Int, left: Float, right: Float, rate: Float): Int {
            val h = worker ?: return 0
            val ticket = ++tickets
            h.post {
                val id = ids[sound.ordinal][variant]
                val p = pool
                if (p == null || !ready.get(id)) return@post
                val stream = p.play(id, left.coerceIn(0f, 1f), right.coerceIn(0f, 1f), if (sound.side == SoundSide.TOUCH) 2 else 1, 0, rate.coerceIn(0.5f, 2f))
                if (stream != 0) { if (streams.size() > 32) streams.removeAt(0); streams.put(ticket, stream) }
            }
            return ticket
        }

        fun stop(ticket: Int) {
            if (ticket != 0) worker?.post { val s = streams.get(ticket); if (s != 0) { fade(s, 1f); streams.delete(ticket) } }
        }

        /** Stopped dead a wave clicks; in three steps it does not. */
        private fun fade(stream: Int, from: Float) {
            val p = pool ?: return
            val next = from * 0.35f
            if (next < 0.05f) { p.stop(stream); return }
            p.setVolume(stream, next * 0.5f, next * 0.5f)
            worker?.postDelayed({ fade(stream, next) }, 12)
        }

        fun hush() { worker?.post { for (i in 0 until streams.size()) pool?.stop(streams.valueAt(i)); streams.clear() } }

        fun close() {
            val h = worker ?: return
            worker = null
            h.post { pool?.release(); pool = null; h.looper.quitSafely() }
        }
    }

    // ---- the world ------------------------------------------------------------------------------------------------

    /** Leave word of how the world should sound now. Cheap enough for every frame that changed something. */
    fun air(levels: WorldLevels) = world.air(levels)
    fun sing(song: Song) = world.sing(song)
    /** The bird of [song], a song now going on, is somewhere else. */
    fun aim(song: Song) = world.aim(song)

    private val world = World()

    private inner class World {
        private val lock = ReentrantLock()
        private val news = lock.newCondition()
        private val wanted = WorldLevels()
        private var volume = 0f
        private var cut = false
        private var song: Song? = null
        private var aimed: Song? = null
        private var fresh = false
        private var closed = false
        private var thread: Thread? = null
        /** What has been read meanwhile, handed to the mixer between two blocks: reading in its own thread would leave a hole in the wind. */
        private val arrived = ArrayDeque<(WorldMixer) -> Unit>()

        private fun fetch(what: () -> (WorldMixer) -> Unit) {
            Thread({ val done = what(); lock.withLock { arrived += done; fresh = true; news.signalAll() } }, "world-files").start()
        }

        fun volume(v: Float, atOnce: Boolean) { lock.withLock {
            if (v == volume) return
            volume = v
            if (atOnce) cut = true
            if (v > 0f && thread == null && !closed) thread = Thread(::run, "world").also { it.start() }
            fresh = true
            news.signalAll()
        } }

        fun air(levels: WorldLevels) = lock.withLock { wanted.copyFrom(levels); fresh = true; news.signalAll() }
        fun sing(next: Song) = lock.withLock { if (volume > 0f) { song = next; fresh = true; news.signalAll() } }
        fun aim(to: Song) = lock.withLock { if (volume > 0f) { aimed = to; fresh = true; news.signalAll() } }
        fun close() = lock.withLock { closed = true; news.signalAll() }

        private fun run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val mixer = WorldMixer()
            val birds = HashMap<String, ShortArray>()
            val asked = HashSet<String>()
            val block = ShortArray(WorldMixer.BLOCK * 2)
            var track: AudioTrack? = null
            var playing = false
            var broken = false
            try {
                while (true) {
                    var next: Song? = null
                    lock.withLock {
                        // Quiet: the stream sleeps, and so does this thread, until there is something to say.
                        while (!closed && !fresh && mixer.idle) {
                            if (playing) { track?.pause(); track?.flush(); playing = false }
                            news.await()
                        }
                        if (closed) return
                        if (fresh) {
                            mixer.target.copyFrom(wanted)
                            mixer.volume = if (volume > 0f) volume else mixer.volume
                            mixer.audible = volume > 0f
                            next = song; song = null
                            aimed?.let(mixer::aim); aimed = null
                            while (arrived.isNotEmpty()) arrived.removeFirst()(mixer)
                            fresh = false
                        }
                        if (cut) {
                            cut = false
                            mixer.cut()
                            if (playing) { track?.pause(); track?.flush(); playing = false }
                        }
                    }
                    if (broken) { lock.withLock { if (!closed && !fresh) news.await() }; continue }
                    if (mixer.audible) for (bed in Bed.entries) if (mixer.target.gain[bed.ordinal] > 0f && asked.add(bed.path)) fetch {
                        val turn = decode(bed.path)?.let { turnOf(it, bed.seconds * SOUND_RATE) }
                        if (turn == null) Log.w(TAG, "no ${bed.path}")
                        ({ m -> if (turn != null) m.put(bed, turn) })
                    }
                    next?.let { s ->
                        val path = s.voice.path(s.variant)
                        val known = birds[path]
                        if (known != null) mixer.sing(known, s)
                        else if (asked.add(path)) fetch { val data = decode(path); { m -> if (data != null) { birds[path] = data; m.sing(data, s) } } }
                    }
                    if (mixer.idle) continue
                    val t = track ?: open()?.also { track = it }
                    if (t == null) { broken = true; continue }
                    mixer.render(block, WorldMixer.BLOCK)
                    if (!playing) { t.play(); playing = true }
                    if (t.write(block, 0, block.size) < 0) {
                        // The way out has gone (headphones pulled, a new route): another stream next time round.
                        t.release(); track = null; playing = false
                    }
                }
            } finally {
                track?.release()
            }
        }

        private fun open(): AudioTrack? = try {
            val format = AudioFormat.Builder().setSampleRate(SOUND_RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
            val least = AudioTrack.getMinBufferSize(SOUND_RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
            AudioTrack.Builder().setAudioAttributes(ATTRIBUTES).setAudioFormat(format).setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(maxOf(least, WorldMixer.BLOCK * 4 * 2)).setPerformanceMode(AudioTrack.PERFORMANCE_MODE_POWER_SAVING).build()
                .takeIf { it.state == AudioTrack.STATE_INITIALIZED }
        } catch (e: UnsupportedOperationException) {
            Log.w(TAG, "no stream for the world", e)
            null
        }
    }

    /** The whole of one file as samples, or null when this phone cannot read it. */
    private fun decode(path: String): ShortArray? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            app.assets.openFd(path).use { extractor.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            val format = extractor.getTrackFormat(0)
            extractor.selectTrack(0)
            val c = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
            codec = c
            c.configure(format, null, null, 0)
            c.start()
            var out = ShortArray(SOUND_RATE * 4)
            var size = 0
            val info = MediaCodec.BufferInfo()
            var fed = false
            while (true) {
                if (!fed) {
                    val i = c.dequeueInputBuffer(WAIT_US)
                    if (i >= 0) {
                        val n = extractor.readSampleData(requireNotNull(c.getInputBuffer(i)), 0)
                        if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true }
                        else { c.queueInputBuffer(i, 0, n, extractor.sampleTime, 0); extractor.advance() }
                    }
                }
                val o = c.dequeueOutputBuffer(info, WAIT_US)
                if (o < 0) continue
                val pcm = requireNotNull(c.getOutputBuffer(o)).order(java.nio.ByteOrder.nativeOrder())
                pcm.position(info.offset).limit(info.offset + info.size)
                val n = info.size / 2
                if (size + n > out.size) out = out.copyOf(maxOf(out.size * 2, size + n))
                pcm.asShortBuffer().get(out, size, n)
                size += n
                c.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return out.copyOf(size)
            }
        } catch (e: IOException) {
            Log.w(TAG, "cannot read $path", e)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "cannot decode $path", e)
        } finally {
            codec?.release()
            extractor.release()
        }
        return null
    }

    fun close() {
        pause()
        world.close()
        pool.close()
    }

    companion object {
        private const val TAG = "BuildPlanSound"
        private const val KEY_ON = "sound.on"
        private const val KEY_WORLD = "sound.world"
        private const val KEY_TOUCH = "sound.touch"
        /** With the world's one stream this makes the eight voices a phone's speaker can still tell apart, less one. */
        private const val STREAMS = 6
        private const val TICK_MS = 1_500L
        private const val WAIT_US = 8_000L
        private val ATTRIBUTES: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    }
}
