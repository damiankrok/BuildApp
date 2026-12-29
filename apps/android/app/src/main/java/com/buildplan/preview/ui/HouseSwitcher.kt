package com.buildplan.preview.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.analyzer.AnalysisState
import com.buildplan.preview.scene.SceneEntry
import com.buildplan.preview.ui.brand.BrandMarkPose
import com.buildplan.preview.ui.brand.drawBrandMark
import kotlin.math.roundToInt

/*
 * The bare mark stays in the header. The list opens below it and moves up only
 * when a short window or the keyboard would leave no room for an editable field.
 */

/** Cache the transparent, tightly cropped brand vector at the actual display size. */
@Composable
internal fun AppLogo(modifier: Modifier = Modifier) {
    Box(
        modifier
            .clearAndSetSemantics { }
            .drawWithCache {
                val w = size.width.roundToInt().coerceAtLeast(1)
                val h = size.height.roundToInt().coerceAtLeast(1)
                val image = ImageBitmap(w, h)
                CanvasDrawScope().draw(this, layoutDirection, Canvas(image), size) {
                    inset(size.minDimension * LOGO_PAD) { drawBrandMark(BrandMarkPose(), LOGO_ART_BOX, Offset.Zero) }
                }
                onDrawBehind { drawImage(image) }
            },
    )
}

/**
 * Where the house list hangs open, by arithmetic: from the pill's own top-left corner, as wide as the space allows up
 * to [maxWidth] (never narrower than the pill), down to [footClear] above the foot of the space (the dock's row stays
 * in view, so the list never covers the whole screen) and never past the keyboard. Pure, so the rule is a unit test.
 */
internal object SwitcherLayout {
    /**
     * [pill]: the pill in the host's pixels. [spaceRight] / [spaceBottom]: the edges of the space the chrome may use
     * (inside the system bars and the margin). [keyboardTop]: the keyboard's top edge in the same pixels, null when it
     * is down. [maxHeight]: the tallest the list may be on a tall window.
     */
    fun anchor(top: Float, header: Float, bottom: Float, density: Float): Float =
        if (bottom - top - header >= 160f * density) top + header else top

    fun frame(
        pill: Rect,
        spaceRight: Float,
        spaceBottom: Float,
        maxWidth: Float,
        maxHeight: Float,
        footClear: Float,
        gap: Float,
        keyboardTop: Float?,
    ): PanelFrame {
        val width = minOf(spaceRight - pill.left, maxWidth).coerceAtLeast(pill.width)
        var bottom = spaceBottom - footClear
        if (keyboardTop != null) bottom = minOf(bottom, keyboardTop - gap)
        bottom = minOf(bottom, pill.top + maxHeight)
        // A window too short for a list still gets the pill's own glass, never a negative one.
        bottom = maxOf(bottom, pill.bottom)
        return PanelFrame(x = pill.left, bottom = bottom, width = width, maxHeight = bottom - pill.top, hangs = true)
    }
}

/**
 * The shade under the open list: light, so the house stays in view, but it takes every gesture, and a tap on it
 * closes the list. Drawn by the list's own progress; it answers the finger only while the list is asked for.
 */
@Composable
internal fun SwitcherShade(morph: Animatable<Float, *>, asked: Boolean, onBack: () -> Unit, onClose: (Offset) -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { drawRect(Palette.Scrim, alpha = SWITCHER_SHADE_ALPHA * morph.value.coerceIn(0f, 1f)) }
            .then(
                if (!asked) {
                    Modifier
                } else {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            do {
                                val event = awaitPointerEvent()
                                event.changes.forEach { it.consume() }
                            } while (event.changes.any { it.pressed })
                            onClose(down.position)
                        }
                    }
                },
            )
            .clearAndSetSemantics { },
    )
    // Back closes the list before anything under it (a selection, a panel): composed only while it is asked for,
    // so its handler is the newest and answers first.
    if (asked) BackHandler(onBack = onBack)
}

/** Two pages of one glass: the old words leave first, then the new ones arrive while the glass takes its new height. */
internal fun <T> AnimatedContentTransitionScope<T>.pageChange(motion: MotionPolicy, forward: Int): ContentTransform {
    if (motion.reduced) return EnterTransition.None togetherWith ExitTransition.None
    return (fadeIn(motion.enterDelayed()) + slideInHorizontally(motion.enterDelayed()) { it / 12 * forward }) togetherWith
        fadeOut(motion.quickExit()) using SizeTransform(clip = false) { _, _ -> motion.enter() }
}

/** The logo's one glass: the houses, and the ways to a new one. The heading stays in reach while the body scrolls above the keyboard. */
@Composable
internal fun HouseSwitcherPanel(
    preview: PreviewViewModel,
    modifier: Modifier,
    compactHeader: Boolean,
    analyzer: AnalyzerViewModel,
    onPick: (SceneEntry) -> Unit,
    onOpenSheet: (Sheet) -> Unit,
    adding: AddHouseActions,
    /** What the glass is asked to show; null while it leaves, and it leaves with the page it had. */
    page: Sheet?,
    onClose: () -> Unit,
) {
    val motion = LocalMotionPolicy.current
    var shown by remember { mutableStateOf(page == Sheet.ADD) }
    if (page == Sheet.ADD || page == Sheet.MENU) shown = page == Sheet.ADD
    AnimatedContent(shown, modifier, transitionSpec = { pageChange(motion, if (targetState) 1 else -1) }, label = "house glass") { add ->
        val title = stringResource(if (add) R.string.add_house_title else R.string.house_saved_heading)
        Column(Modifier.fillMaxWidth().semantics { paneTitle = title }) {
            if (!compactHeader) Row(
                Modifier.fillMaxWidth().heightIn(min = Sizes.touch).padding(start = if (add) Space.xxs else Space.s, end = Space.xxs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (add) {
                    val back = stringResource(R.string.add_house_back)
                    IconButton(onClick = { onOpenSheet(Sheet.MENU) }, modifier = Modifier.size(Sizes.touch).semantics { contentDescription = back }) {
                        Icon(ShellIcons.back, contentDescription = null, tint = glassInk(), modifier = Modifier.size(Sizes.icon))
                    }
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = glassInk(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = if (add) Space.xs else Space.s).semantics { heading() },
                )
                val close = stringResource(R.string.switcher_close)
                IconButton(onClick = onClose, modifier = Modifier.size(Sizes.touch).semantics { contentDescription = close }) {
                    Icon(ShellIcons.close, contentDescription = null, tint = glassMuted(), modifier = Modifier.size(Sizes.iconSmall))
                }
            }
            if (!compactHeader) Box(Modifier.fillMaxWidth().height(1.dp).background(glassLine()))
            val scroll = rememberScrollState()
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .fadeContentBelowFold(scroll, alsoAbove = true)
                    .verticalScroll(scroll),
            ) {
                if (add) AddHousePage(analyzer, adding) else {
                    AddRow { onOpenSheet(Sheet.ADD) }
                    if (analyzer.isRunning || analyzer.state is AnalysisState.Failed) Box(Modifier.padding(start = Space.m, end = Space.m, bottom = Space.s)) { AnalysisLine(analyzer) { onOpenSheet(Sheet.ADD) } }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(glassLine()))
                    HouseRows(preview, analyzer, onPick)
                    GalleryRow(preview, onOpenSheet)
                    // Only a house from a link has a record to read and to delete; the showcase needs neither row (1414).
                    val open = preview.scene?.key
                    if (analyzer.downloads.any { it.key == open }) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(glassLine()))
                        MenuRow(ShellIcons.page, stringResource(R.string.menu_source), onClick = { onOpenSheet(Sheet.SOURCE) })
                    }
                }
            }
        }
    }
}

/** "Dodaj dom": the same glass turns to the ways to a new house. */
@Composable
private fun AddRow(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = Space.m),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        Icon(CostIcons.plus, null, tint = glassAccent(), modifier = Modifier.size(Sizes.icon))
        Text(stringResource(R.string.house_add_action), style = MaterialTheme.typography.titleMedium, color = glassAccent(), modifier = Modifier.weight(1f))
        Icon(ShellIcons.chevronRight, null, tint = glassMuted(), modifier = Modifier.size(Sizes.iconSmall))
    }
}

/** Mark shown on the standalone analyzer. */
internal val LOGO_SIZE: Dp = 42.dp

/** The widest the house list may be. */
internal val SWITCHER_MAX_WIDTH: Dp = 420.dp

/** The tallest the house list may be, on a tall window. */
internal val SWITCHER_MAX_HEIGHT: Dp = 640.dp

/** The shade under the open list: the house stays in view. */
private const val SWITCHER_SHADE_ALPHA = 0.16f

/** The logo tile: its corner and the margin round the mark, as shares of its side. */
private const val LOGO_PAD = 0.025f

/** The mark's own box in the art's coordinates: the roof's ends and ridge, the chimney, the shadow under the house. */
private val LOGO_ART_BOX = floatArrayOf(212f, 228f, 1034f, 958f)

/** The launcher's night blue, top to bottom, and the tile's lit edge. */
