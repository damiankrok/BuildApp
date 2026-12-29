package com.buildplan.preview.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import com.buildplan.preview.R
import com.buildplan.preview.edit.EngineFault

/** Where the engine fell: its own words, for the owner to pass on. */
@Composable
internal fun CopyFault() {
    val clipboard = LocalClipboardManager.current
    TextButton(onClick = { clipboard.setText(AnnotatedString(EngineFault.words())) }) {
        Text(stringResource(R.string.engine_copy_problem), color = Palette.Accent, style = MaterialTheme.typography.labelLarge)
    }
}
