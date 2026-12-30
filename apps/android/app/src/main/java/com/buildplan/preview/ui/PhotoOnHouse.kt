package com.buildplan.preview.ui

import android.graphics.Matrix
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.photos.Spot
import kotlin.math.roundToInt

/**
 * The badges where photos hang: only while the owner asks for them. Each reads its place on the glass while it is laid
 * out, so a camera at rest costs nothing and a moving one no recomposition.
 */
@Composable
internal fun PhotoPins(model: PreviewViewModel, house: HousePhotos) {
    val photos = house.photos
    val held = model.viewer.selectedObjectId
    // A photo with marked corners lies on its wall itself; a badge stands for what has no place there yet.
    val lying = photos.laid.mapTo(HashSet()) { it.objectId }
    val pins = photos.pins.filter { it.objectId !in lying && (photos.pinsOn || it.objectId == held) && model.viewer.isVisible(house.scene, it.objectId) }
    if (pins.isEmpty()) return
    FollowTheHouse(model)
    Box(Modifier.fillMaxSize()) {
        for (pin in pins) androidx.compose.runtime.key(pin.objectId) {
            // No early way out of here: a non-local return from an inline composable cannot be packed into the APK.
            val place = house.scene.objectById(pin.objectId)?.let { house.placeWords(it) }.orEmpty()
            val words = pluralStringResource(R.plurals.photo_pin, pin.count, pin.count, place)
            val half = Sizes.touch / 2
            Box(
                Modifier.offset {
                    val p = model.statisticsProjection(model.viewportWidthPx, model.viewportHeightPx).project(pin.at)
                    if (p == null) IntOffset(-10_000, 0) else IntOffset((p.x - half.toPx()).roundToInt(), (p.y - half.toPx()).roundToInt())
                }.size(Sizes.touch).clickable(interactionSource = null, indication = null, role = Role.Button) { photos.book?.of(pin.objectId)?.firstOrNull()?.let { photos.open(it.id) } }
                    .semantics { contentDescription = words },
                contentAlignment = Alignment.Center,
            ) {
                Row(Modifier.background(Color(0xE0101419), CircleShape).padding(horizontal = if (pin.count > 1) 7.dp else 5.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon(CostIcons.camera, null, tint = Color.White, modifier = Modifier.size(15.dp))
                    if (pin.count > 1) Text("${pin.count}", color = Color.White, style = Measure.numeral)
                }
            }
        }
    }
}

/** While this stands, the overlays are drawn with the pose the renderer drew the house with. */
@Composable
private fun FollowTheHouse(model: PreviewViewModel) {
    DisposableEffect(model) {
        model.followHouse(true)
        onDispose { model.followHouse(false) }
    }
}

/**
 * "Prześwietl ścianę": the house steps into the dark and the photo comes up on its wall, straightened, with the cables
 * drawn on it. Drawn over the picture of the house and following its corners, so a wall behind others is seen too —
 * that is the point of seeing through. Redrawn only when the camera moves.
 */
@Composable
internal fun BoxScope.PhotoThrough(model: PreviewViewModel, house: HousePhotos) {
    val photos = house.photos
    if (photos.shown !is PhotoPlaceShown.Through) return
    val motion = LocalMotionPolicy.current
    BackHandler { photos.close() }
    FollowTheHouse(model)
    val it = photos.through
    val strength = remember { Animatable(0f) }
    LaunchedEffect(it?.photo?.id) {
        if (it == null) return@LaunchedEffect
        model.lookAt(it.face.bounds, it.face.facingDeg, System.currentTimeMillis())
        // First the way there, then the wall opens.
        strength.snapTo(0f)
        if (motion.reduced) strength.snapTo(1f) else strength.animateTo(1f, tween(900, delayMillis = 450, easing = MotionPolicy.Standard))
    }
    if (it != null) ThroughPicture(model, it) { strength.value }
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    GlassSurface(
        Modifier.align(Alignment.BottomCenter).windowInsetsPadding(bars).padding(Space.m).widthIn(max = 520.dp).fillMaxWidth(),
        shape = RoundedCornerShape(Radius.panel), tint = Palette.GlassNight, depth = Depth.panel, reading = true,
    ) {
        Row(Modifier.padding(start = Space.l, end = Space.xs, top = Space.s, bottom = Space.s), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(it?.let { t -> house.titleOf(t.photo) } ?: stringResource(R.string.photo_through_wait), color = glassInk(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(if (it?.photo?.frame?.stale(it.face) == true) R.string.photo_wall_changed else R.string.photo_through_note), color = glassMuted(), style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            if (it != null) TextButton(onClick = { photos.open(it.photo.id) }) { Text(stringResource(R.string.photo_through_open), color = glassAccent(), style = MaterialTheme.typography.labelLarge, maxLines = 1) }
            IconButton(onClick = photos::close, modifier = Modifier.size(Sizes.touch)) { Icon(ShellIcons.close, stringResource(R.string.photo_close), tint = glassMuted(), modifier = Modifier.size(Sizes.iconSmall)) }
        }
    }
}

@Composable
private fun ThroughPicture(model: PreviewViewModel, t: ThroughWall, strength: () -> Float) {
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelMedium.copy(color = Color.White)
    val words = t.photo.lines.map { it.name ?: stringResource(it.kind.label()) }
    val matrix = remember { Matrix() }
    val paint = remember { android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG) }
    val lines = remember(t) { t.photo.lines.map { l -> l.points.map { t.face.point(t.onFace(it), 0.02) } } }
    val corners = remember(t) { listOf(Spot(0.0, t.height), Spot(t.face.width, t.height), Spot(t.face.width, 0.0), Spot(0.0, 0.0)).map { t.face.point(it, 0.01) } }
    val holes = remember(t) { t.face.openings.map { o -> listOf(Spot(o.left, o.top), Spot(o.right, o.top), Spot(o.right, o.bottom), Spot(o.left, o.bottom)).map { t.face.point(it, 0.01) } } }
    val source = remember(t) { floatArrayOf(0f, 0f, t.picture.width.toFloat(), 0f, t.picture.width.toFloat(), t.picture.height.toFloat(), 0f, t.picture.height.toFloat()) }
    Canvas(Modifier.fillMaxSize().graphicsLayer()) {
        val s = strength()
        if (s <= 0.01f) return@Canvas
        drawRect(Palette.Scrim, alpha = 0.62f * s)
        val projection = model.statisticsProjection(size.width.roundToInt(), size.height.roundToInt())
        fun all(points: List<com.buildplan.preview.math.Vec3>): List<Offset>? = points.map { p -> projection.project(p)?.let { Offset(it.x, it.y) } ?: return null }
        val at = all(corners) ?: return@Canvas
        val edge = Path().apply { moveTo(at[0].x, at[0].y); for (p in at.drop(1)) lineTo(p.x, p.y); close() }
        val goal = FloatArray(8) { i -> if (i % 2 == 0) at[i / 2].x else at[i / 2].y }
        if (matrix.setPolyToPoly(source, 0, goal, 0, 4)) {
            paint.alpha = (255 * s).roundToInt().coerceIn(0, 255)
            clipPath(edge) { drawIntoCanvas { it.nativeCanvas.drawBitmap(t.picture, matrix, paint) } }
        }
        for (hole in holes) all(hole)?.let { h ->
            drawPath(Path().apply { moveTo(h[0].x, h[0].y); for (p in h.drop(1)) lineTo(p.x, p.y); close() }, Color.White, alpha = 0.55f * s, style = Stroke(1.dp.toPx()))
        }
        drawPath(edge, Color(0xff83ffe0), alpha = 0.16f * s, style = Stroke(9.dp.toPx(), join = StrokeJoin.Round))
        drawPath(edge, Color.White, alpha = 0.9f * s, style = Stroke(1.6.dp.toPx(), join = StrokeJoin.Round))
        if (s > 0.6f) lines.forEachIndexed { i, l ->
            val run = all(l) ?: return@forEachIndexed
            drawRun(run, t.photo.lines[i].kind.colour(), 3.5.dp.toPx())
            drawTag(measurer, words[i], label, run[run.size / 2])
        }
    }
}
