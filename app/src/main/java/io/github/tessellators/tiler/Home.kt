package io.github.tessellators.tiler

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

private val GAP = 8.dp

@Composable
fun HomeScreen(model: Model, onOpen: (Tile, Offset) -> Unit, onAdd: () -> Unit, onAllow: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).prismGlow(darkSurface)
            .windowInsetsPadding(stableInsets).padding(horizontal = 16.dp),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BrandMark(32.dp)
            Text(
                headline(model), Modifier.weight(1f).padding(horizontal = 12.dp).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            IconButton({ model.settingsOpen = true }) { Glyph(R.drawable.ic_settings, stringResource(R.string.settings)) }
            IconButton(onAdd) { Glyph(R.drawable.ic_add, stringResource(R.string.add_page), tint = MaterialTheme.colorScheme.primary) }
        }
        if (!model.localAllowed && model.tiles.any { needsLocalAccess(it.url) }) {
            Surface(Modifier.fillMaxWidth().padding(bottom = 12.dp), RoundedCornerShape(16.dp), MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.network_blocked), style = MaterialTheme.typography.bodyLarge)
                    FilledTonalButton(onAllow, Modifier.padding(top = 12.dp)) { Text(stringResource(R.string.allow)) }
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            if (model.tiles.isEmpty()) Empty(onAdd) else {
                // Wide windows gain columns, never larger tiles.
                val columns = if (model.asList) (maxWidth / 420.dp).toInt().coerceAtLeast(1) else columnsFor(model.tileSize, maxWidth)
                val cell = (maxWidth - GAP * (columns - 1)) / columns
                Pages(model, columns, cell, if (model.asList) rowHeight() else tileHeight(model.tileSize), onOpen)
            }
        }
    }
}

@Composable
private fun headline(model: Model): String {
    val total = model.tiles.size
    val known = model.tiles.mapNotNull { model.online[it.id] }
    val up = known.count { it }
    return when {
        total == 0 -> stringResource(R.string.app_name)
        !model.atHome && up == 0 -> stringResource(R.string.status_away)
        known.size < total -> stringResource(R.string.status_checking)
        up == total -> stringResource(R.string.status_all_online)
        up == 0 -> stringResource(R.string.status_none_online)
        else -> stringResource(R.string.status_some_online, up, total)
    }
}

@Composable
private fun Empty(onAdd: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        BrandMark(96.dp)
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.empty_body), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Button(onAdd, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.add_page)) }
    }
}

/** Large text gets fewer and wider tiles, so names stay readable. */
@Composable
fun columnsFor(size: TileSize, width: Dp): Int {
    val text = if (size.showName) 1 + (LocalDensity.current.fontScale - 1).coerceAtLeast(0f) * 0.8f else 1f
    return (size.columns * (width / 380.dp).coerceAtLeast(1f) / text).roundToInt().coerceAtLeast(1)
}

private fun nameLines(size: TileSize) = if (size == TileSize.Largest) 1 else 2

/** Tall enough for the text at the size the user reads it. */
@Composable
fun tileHeight(size: TileSize): Dp = with(LocalDensity.current) {
    val name = if (size.showName) 4.dp + 18.sp.toDp() * nameLines(size) else 0.dp
    val host = if (size.showHost) 4.dp + 20.sp.toDp() else 0.dp
    size.icon.dp + 24.dp + name + host
}

@Composable
private fun rowHeight(): Dp = with(LocalDensity.current) { 24.dp + (24.sp.toDp() + 20.sp.toDp()).coerceAtLeast(40.dp) }

/** Tiles or rows. Hold one to move it, or let go in place to edit it. */
@Composable
private fun Pages(model: Model, columns: Int, cell: Dp, height: Dp, onOpen: (Tile, Offset) -> Unit) {
    val density = LocalDensity.current
    val stepX = with(density) { (cell + GAP).toPx() }
    val stepY = with(density) { (height + GAP).toPx() }
    val rows = (model.tiles.size + columns - 1) / columns
    val haptic = LocalHapticFeedback.current
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragAt by remember { mutableStateOf(Offset.Zero) }
    val scroll: ScrollState = rememberScrollState()

    fun slot(i: Int) = Offset(i % columns * stepX, i / columns * stepY)

    Box(Modifier.fillMaxSize(), if (model.fromTop) Alignment.TopStart else Alignment.BottomStart) {
        Box(Modifier.fillMaxWidth().verticalScroll(scroll)) {
            Box(Modifier.fillMaxWidth().height((height + GAP) * rows)) {
                model.tiles.forEachIndexed { index, tile ->
                    key(tile.id) {
                        val held = dragging == tile.id
                        val spot = remember { Animatable(slot(index), Offset.VectorConverter) }
                        LaunchedEffect(index, held, columns, stepX, stepY) { if (!held) spot.animateTo(slot(index), spring(0.85f, 600f)) }
                        LaunchedEffect(held) { if (held) snapshotFlow { dragAt }.collect { spot.snapTo(it) } }
                        val lift by animateFloatAsState(if (held) 1.05f else 1f, tween(Motion.FAST), label = "lift")
                        var centre by remember { mutableStateOf(Offset.Zero) }
                        val currentIndex by rememberUpdatedState(index)
                        val gestures = Modifier.pointerInput(tile.id, columns, stepX, stepY) {
                            var start = Offset.Zero
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    start = slot(currentIndex); dragAt = start; dragging = tile.id
                                },
                                onDragCancel = { dragging = null },
                                onDragEnd = {
                                    val still = (dragAt - start).getDistance() < 12.dp.toPx()
                                    dragging = null
                                    if (still) model.editing = model.tiles.firstOrNull { it.id == tile.id }
                                },
                            ) { change, by ->
                                change.consume()
                                dragAt += by
                                val col = (dragAt.x / stepX).roundToInt().coerceIn(0, columns - 1)
                                val row = (dragAt.y / stepY).roundToInt().coerceAtLeast(0)
                                val to = (row * columns + col).coerceIn(0, model.tiles.lastIndex)
                                if (to != currentIndex) {
                                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    model.move(currentIndex, to)
                                }
                            }
                        }
                        val state = stringResource(when (model.online[tile.id]) {
                            true -> R.string.tile_online; false -> R.string.tile_offline; null -> R.string.status_checking
                        })
                        val actions = listOf(
                            CustomAccessibilityAction(stringResource(R.string.tile_edit)) { model.editing = tile; true },
                            CustomAccessibilityAction(stringResource(R.string.tile_earlier)) { model.move(index, index - 1); true },
                            CustomAccessibilityAction(stringResource(R.string.tile_later)) { model.move(index, index + 1); true },
                        )
                        val shape = RoundedCornerShape(16.dp)
                        Box(
                            Modifier.zIndex(if (held) 1f else 0f)
                                .offset { spot.value.let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) } }
                                .size(cell, height)
                                .graphicsLayer { scaleX = lift; scaleY = lift }
                                .onGloballyPositioned { centre = it.boundsInRoot().center }
                                .clip(shape)
                                .clickable(role = Role.Button) { onOpen(tile, centre) }
                                .then(gestures)
                                .semantics(mergeDescendants = true) {
                                    contentDescription = tile.name
                                    stateDescription = state
                                    customActions = actions
                                },
                        ) {
                            if (model.asList) PageRow(tile, model.icons[tile.id], model.online[tile.id], held) { model.editing = tile }
                            else PageTile(tile, model.icons[tile.id], model.online[tile.id], model.tileSize, held)
                        }
                    }
                }
            }
        }
    }
}

/** Lit in its site's own colour while the site answers, plain and marked when it doesn't. */
@Composable
private fun Modifier.lit(icon: TileIcon?, online: Boolean?, held: Boolean): Modifier {
    val glow by animateFloatAsState(if (online == true) 1f else 0f, tween(Motion.SLOW), label = "glow")
    val colors = MaterialTheme.colorScheme
    val wall = colors.surfaceContainer
    val accent = icon?.look?.color?.let { Color(it) } ?: colors.primary
    val edge = if (held) colors.primary else lerp(colors.outlineVariant, accent, 0.35f * glow)
    val lit = remember(wall, accent, colors.onSurfaceVariant) { litWall(wall, accent, colors.onSurfaceVariant) }
    return background(Brush.verticalGradient(listOf(lerp(wall, accent, 0.05f * glow), lerp(wall, lit, glow))), RoundedCornerShape(16.dp))
        .border(1.dp, edge, RoundedCornerShape(16.dp))
}

@Composable
fun PageTile(tile: Tile, icon: TileIcon?, online: Boolean?, size: TileSize, held: Boolean = false) {
    Box(Modifier.fillMaxSize().lit(icon, online, held)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 2.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SiteIcon(icon, tile.name, size.icon.dp, online == false)
            if (size.showName) {
                Spacer(Modifier.height(4.dp))
                Text(
                    tile.name, style = MaterialTheme.typography.labelLarge.copy(lineHeight = 18.sp), textAlign = TextAlign.Center,
                    // A single long word is cut at its end, not broken in two.
                    maxLines = if (tile.name.trim().any { it == ' ' || it == '-' }) nameLines(size) else 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (size.showHost) {
                Spacer(Modifier.weight(1f))
                Text(
                    shortHost(tile.url), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (online == false) Glyph(R.drawable.ic_offline, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(16.dp))
    }
}

@Composable
private fun PageRow(tile: Tile, icon: TileIcon?, online: Boolean?, held: Boolean, onMore: () -> Unit) {
    Row(Modifier.fillMaxSize().lit(icon, online, held).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        SiteIcon(icon, tile.name, 40.dp, online == false)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(tile.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                hostAndPort(tile.url), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (online == false) Glyph(R.drawable.ic_offline, stringResource(R.string.tile_offline))
        IconButton(onMore) { Glyph(R.drawable.ic_more, stringResource(R.string.tile_edit_name, tile.name)) }
    }
}

@Composable
fun SiteIcon(icon: TileIcon?, name: String, size: Dp, faded: Boolean = false) {
    val shape = RoundedCornerShape(if (size < 56.dp) 12.dp else 16.dp)
    if (icon == null) {
        val letter = with(LocalDensity.current) { (size * 0.5f).toSp() }
        Box(Modifier.size(size).background(MaterialTheme.colorScheme.secondaryContainer, shape), Alignment.Center) {
            Text(name.trim().take(1).uppercase().ifEmpty { "?" }, color = MaterialTheme.colorScheme.onSecondaryContainer, fontSize = letter, fontWeight = FontWeight.SemiBold)
        }
        return
    }
    val plate = when {
        darkSurface && icon.look.dark -> Color.White.copy(alpha = 0.92f)
        !darkSurface && icon.look.light -> Prism.Ink
        else -> null
    }
    Image(
        icon.bitmap.asImageBitmap(), null,
        Modifier.size(size).clip(shape).then(if (plate != null) Modifier.background(plate).padding(size * 0.12f) else Modifier)
            .graphicsLayer { alpha = if (faded) 0.5f else 1f },
        contentScale = ContentScale.Fit, filterQuality = FilterQuality.High,
        colorFilter = if (faded) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) else null,
    )
}
