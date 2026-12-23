package com.buildplan.preview.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.sound.Around
import com.buildplan.preview.sound.Sfx
import com.buildplan.preview.sound.SoundChoice
import com.buildplan.preview.sound.SoundSide
import kotlin.math.roundToInt

/** The page of the ⋮ menu behind "Dźwięki": the switch, and how loud each of the two kinds is. */
@Composable
internal fun SoundRows(senses: HouseSenses) {
    val sound = senses.sound
    val choice = sound.choice
    ToggleItem(stringResource(R.string.sound_title), ShellIcons.sound, choice.on) {
        sound.choose(choice.copy(on = !choice.on))
        if (!choice.on) senses.touch(Touch.SWITCH)
    }
    Column(Modifier.widthIn(max = 300.dp).padding(horizontal = Space.l, vertical = Space.xs)) {
        // Each slider answers with a sound of its own kind when it is let go.
        VolumeSlider(stringResource(R.string.sound_world), choice.world, choice.on, { sound.choose(choice.copy(world = it), done = false) }) { sound.choose(sound.choice); senses.sample(SoundSide.WORLD) }
        VolumeSlider(stringResource(R.string.sound_touch), choice.touch, choice.on, { sound.choose(choice.copy(touch = it), done = false) }) { sound.choose(sound.choice); senses.sample(SoundSide.TOUCH) }
        Text(stringResource(quietBecause(sound.around) ?: R.string.sound_hint), color = Palette.InkMutedOnGlass, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = Space.xs, bottom = Space.m))
    }
}

/** Why it is quiet although it is switched on; null when it need not be explained. */
internal fun quietBecause(a: Around): Int? = when {
    !a.ringer -> R.string.sound_quiet_ringer
    !a.loud -> R.string.sound_quiet_volume
    a.call -> R.string.sound_quiet_call
    a.music -> R.string.sound_quiet_music
    else -> null
}

@Composable
private fun VolumeSlider(title: String, value: Int, enabled: Boolean, onChange: (Int) -> Unit, onDone: () -> Unit) {
    val ink = if (enabled) Palette.Ink else Palette.InkMuted
    Row(Modifier.fillMaxWidth().padding(top = Space.xs), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = ink, style = MaterialTheme.typography.labelLarge)
        Text("$value%", color = if (enabled) Palette.Accent else Palette.InkMuted, style = MaterialTheme.typography.labelLarge)
    }
    Slider(
        value = value.toFloat(), valueRange = 0f..SoundChoice.MOST.toFloat(), enabled = enabled,
        onValueChange = { onChange(it.roundToInt()) }, onValueChangeFinished = onDone,
        modifier = Modifier.widthIn(min = 224.dp).semantics { contentDescription = title; stateDescription = "$value%" },
        colors = SliderDefaults.colors(thumbColor = Palette.Accent, activeTrackColor = Palette.Accent, inactiveTrackColor = Palette.RuleEmpty),
    )
}
