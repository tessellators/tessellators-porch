package io.github.tessellators.tiler

import android.view.View
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

@Composable
fun PageScreen(model: Model, page: PageView, onHome: () -> Unit, onAllow: () -> Unit, onEdit: () -> Unit) {
    val back = MaterialTheme.colorScheme.background
    val bar by animateColorAsState(Color(page.barColor), tween(Motion.BASE), label = "bar")
    val frame = if (model.fullScreen) WindowInsets.ime else WindowInsets.systemBars.union(WindowInsets.displayCutout).union(WindowInsets.ime)
    Box(Modifier.fillMaxSize().background(if (page.shown) bar else back).pointerInput(Unit) {}) {
        AndroidView({ page }, Modifier.fillMaxSize().windowInsetsPadding(frame), update = { it.setLocked(model.locked) })

        AnimatedVisibility(!page.shown || page.trouble != null, enter = fadeIn(tween(Motion.BASE)), exit = fadeOut(tween(Motion.BASE))) {
            Box(Modifier.fillMaxSize().background(back).pointerInput(Unit) {}, Alignment.Center) {
                val trouble = page.trouble
                if (trouble != null) TroubleView(model, page.tile, trouble, page::reload, onHome, onAllow)
                else SiteIcon(model.icons[page.tile.id], page.tile.name, 88.dp)
            }
        }

        val progress by animateFloatAsState(page.progress, label = "progress")
        if (page.trouble == null && page.progress < 1f) {
            Box(Modifier.fillMaxWidth(progress).height(4.dp).background(MaterialTheme.colorScheme.primary))
        }

        page.fullView?.let { v -> AndroidView({ v }, Modifier.fillMaxSize().background(Color.Black), update = { it.visibility = if (model.locked) View.INVISIBLE else View.VISIBLE }) }
        if (page.fullView == null) {
            PageControls(
                model.store.handleY, { model.store.handleY = it }, page.address, page.tile.desktop, model.fullScreen,
                onHome, model::toggleFullScreen, page::toggleDesktop, page::reload, onEdit, { page.openInBrowser() },
            )
        }
    }
}

@Composable
fun TroubleView(model: Model, tile: Tile, trouble: Trouble, onRetry: () -> Unit, onHome: () -> Unit, onAllow: () -> Unit) {
    val (title, body) = when (trouble) {
        Trouble.NoNetwork -> R.string.trouble_offline_title to R.string.trouble_offline_body
        Trouble.Away -> R.string.trouble_away_title to R.string.trouble_away_body
        Trouble.Blocked -> R.string.trouble_blocked_title to R.string.trouble_blocked_body
        Trouble.NoAnswer -> R.string.trouble_silent_title to R.string.trouble_silent_body
        Trouble.UnknownName -> R.string.trouble_unknown_title to R.string.trouble_unknown_body
        Trouble.Untrusted -> R.string.trouble_untrusted_title to R.string.trouble_untrusted_body
        Trouble.Invalid -> R.string.trouble_invalid_title to R.string.trouble_invalid_body
        Trouble.Insecure -> R.string.trouble_insecure_title to R.string.trouble_insecure_body
        Trouble.Crashed -> R.string.trouble_crashed_title to R.string.trouble_crashed_body
    }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.verticalScroll(rememberScrollState()).windowInsetsPadding(stableInsets).widthIn(max = 440.dp).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SiteIcon(model.icons[tile.id], tile.name, 88.dp, faded = true)
        Spacer(Modifier.height(24.dp))
        Text(stringResource(title, tile.name), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(body, tile.name), style = MaterialTheme.typography.bodyLarge, color = quiet, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(tile.url, style = MaterialTheme.typography.bodyMedium, color = quiet, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(32.dp))
        if (trouble == Trouble.Blocked) Button(onAllow, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.allow)) }
        else Button(onRetry, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.try_again)) }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onHome, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.back_to_tiles)) }
    }
}

/** A slim handle on the right edge. Tap it for the menu, or drag it out of the way. */
@Composable
fun PageControls(
    startY: Float, onMoved: (Float) -> Unit, address: String, desktop: Boolean, fullScreen: Boolean,
    onHome: () -> Unit, onFullScreen: () -> Unit, onDesktop: () -> Unit, onReload: () -> Unit, onEdit: () -> Unit, onBrowser: () -> Unit,
    startOpen: Boolean = false,
) {
    var open by remember { mutableStateOf(startOpen) }
    var y by remember { mutableFloatStateOf(startY) }
    val controls = stringResource(R.string.page_controls)
    val colors = MaterialTheme.colorScheme

    if (open) Box(
        Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = stringResource(R.string.close_controls)) { open = false },
    )
    androidx.activity.compose.BackHandler(open) { open = false }

    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(stableInsets)) {
        val high = constraints.maxHeight.toFloat()
        Box(
            Modifier.align(Alignment.TopEnd).offset(y = (maxHeight - 72.dp) * y).size(32.dp, 72.dp).systemGestureExclusion()
                .pointerInput(high) {
                    detectDragGestures(onDragEnd = { onMoved(y) }) { change, by ->
                        change.consume()
                        y = (y + by.y / high).coerceIn(0f, 1f)
                    }
                }
                .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { open = true }
                .semantics { contentDescription = controls },
            Alignment.CenterEnd,
        ) {
            // The rim keeps it visible on pages of any colour.
            Box(Modifier.padding(end = 4.dp).size(6.dp, 48.dp).background(colors.primary, CircleShape).border(1.dp, colors.background, CircleShape))
        }
        AnimatedVisibility(
            open, Modifier.align(BiasAlignment(1f, y * 2 - 1)).padding(8.dp),
            enter = scaleIn(tween(Motion.BASE), 0.6f, TransformOrigin(1f, y)) + fadeIn(tween(Motion.FAST)),
            exit = scaleOut(tween(Motion.BASE), 0.6f, TransformOrigin(1f, y)) + fadeOut(tween(Motion.FAST)),
        ) {
            Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerHigh, shadowElevation = 8.dp) {
                Column(Modifier.width(IntrinsicSize.Max).widthIn(min = 224.dp, max = 320.dp).verticalScroll(rememberScrollState()).semantics { paneTitle = controls }.padding(vertical = 8.dp)) {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                        Text(hostAndPort(address), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (isPlainHttp(address)) Text(stringResource(R.string.not_encrypted), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                    HorizontalDivider(Modifier.padding(vertical = 4.dp), color = colors.outlineVariant)
                    @Composable
                    fun Item(@DrawableRes icon: Int, label: Int, run: () -> Unit) = Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { open = false; run() }.heightIn(min = 52.dp).padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Glyph(icon)
                        Text(stringResource(label), Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                    Item(R.drawable.ic_tiles, R.string.back_to_tiles, onHome)
                    if (desktop) Item(R.drawable.ic_mobile, R.string.mobile_site, onDesktop) else Item(R.drawable.ic_desktop, R.string.desktop_site, onDesktop)
                    if (fullScreen) Item(R.drawable.ic_unfull, R.string.leave_full_screen, onFullScreen) else Item(R.drawable.ic_full, R.string.full_screen, onFullScreen)
                    Item(R.drawable.ic_reload, R.string.reload, onReload)
                    Item(R.drawable.ic_edit, R.string.edit_page, onEdit)
                    Item(R.drawable.ic_external, R.string.open_in_browser, onBrowser)
                }
            }
        }
    }
}
