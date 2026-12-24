package com.buildplan.preview.sound

import com.buildplan.preview.presentation.BirdVoice

/** Which of the owner's two volumes a sound follows. */
internal enum class SoundSide { WORLD, TOUCH }

/**
 * Every short sound of the app, `assets/sound/<file>_<n>.ogg`, made by `tools/sounds`. All files of a kind are equally
 * loud; [level] is where the sound stands among the others, and it is said here once.
 *
 * [gapMs]: two of them never begin closer together than this. A hundred tiles are work going on, not a hundred clicks.
 */
internal enum class Sfx(val file: String, val variants: Int, val level: Float, val gapMs: Int = 90, val side: SoundSide = SoundSide.WORLD) {
    TILES("tiles", 6, 0.46f, 125),
    TILES_SNOW("tiles_snow", 3, 0.44f, 100),
    TILES_WET("tiles_wet", 4, 0.48f, 100),
    /** The boards of a terrace, under the wave a touch sends over them. */
    BOARDS("boards", 5, 0.46f, 120),
    SLUMP("slump", 3, 0.55f, 260),
    SPLASH("splash", 3, 0.42f, 220),

    TILE_LAID("tile_laid", 4, 0.40f, 95),
    TIMBER("timber", 3, 0.46f, 170),
    BATTEN("batten", 4, 0.40f, 110),
    BOARD("board", 4, 0.46f, 130),
    BLOCK("block", 5, 0.50f, 115),
    SLAB("slab", 2, 0.52f, 260),
    DIGGING("digging", 2, 0.55f, 700),
    FILLING("filling", 2, 0.50f, 700),
    POURING("pouring", 2, 0.50f, 450),
    PLASTER("plaster", 2, 0.42f, 420),
    LAWN("lawn", 1, 0.40f, 800),
    PANE("pane", 3, 0.40f, 130),
    RAIL("rail", 4, 0.34f, 105),

    WINDOW_OPEN("window_open", 2, 0.55f), WINDOW_CLOSE("window_close", 2, 0.55f),
    DOOR_OPEN("door_open", 2, 0.58f), DOOR_CLOSE("door_close", 2, 0.58f),
    GARAGE_OPEN("garage_open", 1, 0.50f), GARAGE_CLOSE("garage_close", 1, 0.52f),
    GATE_OPEN("gate_open", 1, 0.48f), GATE_CLOSE("gate_close", 1, 0.50f),
    WICKET_OPEN("wicket_open", 1, 0.46f), WICKET_CLOSE("wicket_close", 1, 0.50f),
    /** What is left of a door's sound when it does not swing but is simply open: animations are off. */
    LATCH("latch", 2, 0.45f),

    PLANT_LIFT("plant_lift", 2, 0.50f), PLANT_DOWN("plant_down", 3, 0.60f), PLANT_GONE("plant_gone", 2, 0.50f),
    RATCHET("ratchet", 3, 0.34f, 85),

    REST("ui_rest", 2, 0.42f, side = SoundSide.TOUCH),
    LOOK("ui_look", 1, 0.40f, 200, SoundSide.TOUCH),
    SNAP("ui_snap", 2, 0.46f, 60, SoundSide.TOUCH),
    KEY("ui_key", 4, 0.34f, 28, SoundSide.TOUCH),
    SAVED("ui_saved", 1, 0.50f, 400, SoundSide.TOUCH),
    UNDO("ui_undo", 1, 0.42f, 90, SoundSide.TOUCH),
    REFUSED("ui_refused", 1, 0.50f, 200, SoundSide.TOUCH),
    SWITCH("ui_switch", 2, 0.40f, 60, SoundSide.TOUCH),
    ;

    fun path(variant: Int) = "sound/${file}_$variant.ogg"
}

/** The world's loops, mono; the mixer makes the room out of one of them (see [WorldMixer]). [seconds]: one turn, exactly. */
internal enum class Bed(val file: String, val seconds: Int) {
    WIND("bed_wind", 18), EDGE("bed_edge", 16), RAIN("bed_rain", 14), SHOWER("bed_shower", 12), FALLS("bed_falls", 12), CRICKETS("bed_crickets", 16);

    val path get() = "sound/$file.ogg"
}

/** All of it is written at this rate. */
internal const val SOUND_RATE = 32_000

internal fun BirdVoice.path(variant: Int) = "sound/voice_${file}_$variant.ogg"
