package com.buildplan.preview.sound

import kotlin.math.pow

/**
 * When the app may be heard. Two rules stand above the owner's own switch: a phone on silent stays silent, and somebody
 * else's sound — a call, a song, a voice reading the screen — is never covered, stopped or turned down.
 */
internal data class Around(
    /** The app is in front and the screen is on. */
    val inFront: Boolean = false,
    /** The ringer is on: neither silent nor vibrating. */
    val ringer: Boolean = true,
    /** A call, or something ringing for one, or an alarm. */
    val call: Boolean = false,
    /** Another app plays music or a film. */
    val music: Boolean = false,
    /** A voice is speaking to the owner: TalkBack, an assistant, navigation. */
    val speech: Boolean = false,
    /** The phone's own media volume is not at zero. */
    val loud: Boolean = true,
)

internal data class SoundChoice(val on: Boolean = true, val world: Int = USUAL_WORLD, val touch: Int = USUAL_TOUCH) {
    companion object {
        /** On, and low. */
        const val USUAL_WORLD = 45
        const val USUAL_TOUCH = 45
        const val MOST = 100
    }
}

internal object SoundManners {
    /** How loud [side] may be now, 0..1; 0 is silence, and then nothing is even loaded. */
    fun volume(side: SoundSide, choice: SoundChoice, a: Around): Float {
        if (!choice.on || !a.inFront || !a.ringer || a.call || !a.loud) return 0f
        if (side == SoundSide.TOUCH) return curve(choice.touch)
        if (a.music) return 0f
        return curve(choice.world) * if (a.speech) 0.3f else 1f
    }

    /** A little steeper than the number, as an ear counts. */
    fun curve(percent: Int): Float = (percent.coerceIn(0, SoundChoice.MOST) / 100f).toDouble().pow(1.2).toFloat()

    /** Whether whatever is sounding must stop this instant rather than fade. */
    fun atOnce(a: Around) = a.call || !a.ringer || !a.inFront
}
