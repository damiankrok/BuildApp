package com.buildplan.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.window.ComposeUIViewController
import androidx.lifecycle.viewmodel.compose.viewModel
import com.buildplan.preview.kept.KeptChoices
import com.buildplan.preview.kept.KeptData
import com.buildplan.preview.scene.BundledScenes
import com.buildplan.preview.ui.*
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.create
import platform.posix.memcpy

/** What `MainActivity` is on Android. */
@OptIn(kotlin.experimental.ExperimentalObjCName::class)
@kotlin.native.ObjCName("SharedApp", exact = true)
object Start {
    fun make(graphics: Gpu): platform.UIKit.UIViewController = buildPlan(graphics)
}
private fun buildPlan(graphics: Gpu): platform.UIKit.UIViewController {
    gpu = graphics
    val app = android.content.Context.one
    Phone.learnNotes()
    KeptData(app.filesDir).install { KeptChoices.write(app, it) }
    KeptChoices.moveFormer(app, BundledScenes.fromAssets(app.assets).index())
    return ComposeUIViewController {
        val window = LocalWindowInfo.current.containerSize; val density = LocalDensity.current
        val now = android.content.res.Configuration((window.width / density.density).toInt(), (window.height / density.density).toInt(), density.fontScale)
        CompositionLocalProvider(LocalConfiguration provides now) {
            PreviewTheme { AppShell(preview = viewModel(), analyzer = viewModel(), progress = viewModel(), costs = viewModel(), initial = ShellState()) }
        }
    }
}

@OptIn(ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
internal fun ByteArray.toData(): NSData = if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.convert()) }
@OptIn(ExperimentalForeignApi::class)
internal fun NSData.toByteArray(): ByteArray = ByteArray(length.toInt()).also { b -> if (b.isNotEmpty()) b.usePinned { memcpy(it.addressOf(0), bytes, length) } }
