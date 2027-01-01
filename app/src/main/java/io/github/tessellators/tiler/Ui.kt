package io.github.tessellators.tiler

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/** All system bars and the cutout, whether the bars are showing or not. Keeps the app's own screens still when they come and go. */
val stableInsets: WindowInsets
    @OptIn(ExperimentalLayoutApi::class) @Composable
    get() = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)

@Composable
fun Glyph(@DrawableRes id: Int, label: String? = null, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Icon(painterResource(id), label, modifier.size(24.dp), tint)

/**
 * A panel from the bottom edge. Not Material's own, which is a window of its own: that would float above
 * the lock screen, and for a moment show a page's question to whoever picks up the phone.
 */
@Composable
fun <T : Any> Sheet(item: T?, onDismiss: () -> Unit, content: @Composable ColumnScope.(T) -> Unit) {
    var last by remember { mutableStateOf(item) }
    if (item != null) last = item
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(item != null, enter = fadeIn(tween(Motion.BASE)), exit = fadeOut(tween(Motion.BASE))) {
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f))
                    .clickable(remember { MutableInteractionSource() }, null, onClickLabel = stringResource(R.string.close)) { onDismiss() },
            )
        }
        AnimatedVisibility(
            item != null, Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(Motion.SLOW)) { it } + fadeIn(tween(Motion.BASE)),
            exit = slideOutVertically(tween(Motion.BASE)) { it } + fadeOut(tween(Motion.BASE)),
        ) {
            Surface(
                Modifier.widthIn(max = 640.dp).fillMaxWidth().statusBarsPadding().padding(top = 24.dp)
                    .clickable(remember { MutableInteractionSource() }, null, enabled = false) {},
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    Modifier.windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                        .verticalScroll(rememberScrollState()).padding(24.dp),
                ) { last?.let { key(it) { content(it) } } }
            }
        }
    }
}

@Composable
fun SheetTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading(); paneTitle = text }, style = MaterialTheme.typography.headlineSmall)

/** Two outcomes side by side, or one below the other when the words need the room. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Choice(yes: String, no: String?, onYes: () -> Unit, onNo: () -> Unit, risky: Boolean = false) {
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(8.dp)) {
        val wide = Modifier.weight(1f).heightIn(min = 48.dp)
        no?.let { if (risky) Button(onNo, wide) { Text(it) } else OutlinedButton(onNo, wide) { Text(it) } }
        if (risky) OutlinedButton(onYes, wide) { Text(yes) } else Button(onYes, wide) { Text(yes) }
    }
}

@Composable
fun Entry(
    label: String, value: String, hint: String = "", type: KeyboardType = KeyboardType.Text, error: String? = null,
    last: Boolean = false, onDone: () -> Unit = {}, onChange: (String) -> Unit,
) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp), isError = error != null,
        label = { Text(label) }, placeholder = { Text(hint, maxLines = 1) }, supportingText = error?.let { { Text(it) } },
        visualTransformation = if (type == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            capitalization = if (type == KeyboardType.Text) KeyboardCapitalization.Words else KeyboardCapitalization.None,
            autoCorrectEnabled = false, keyboardType = type, imeAction = if (last) ImeAction.Done else ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }, onNext = { focus.moveFocus(FocusDirection.Down) }),
    )
}

@Composable
fun ColumnScope.AskContent(ask: Ask, finish: (Boolean, List<String>) -> Unit) {
    val values = remember { mutableStateListOf(*ask.fields.map { it.value }.toTypedArray()) }
    SheetTitle(ask.title)
    if (ask.body.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Text(ask.body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    ask.detail?.let {
        Spacer(Modifier.height(16.dp))
        Text(it, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    ask.fields.forEachIndexed { i, f ->
        Spacer(Modifier.height(16.dp))
        Entry(
            f.label, values[i], type = if (f.secret) KeyboardType.Password else KeyboardType.Ascii,
            last = i == ask.fields.lastIndex, onDone = { finish(true, values.toList()) },
        ) { values[i] = it }
    }
    Spacer(Modifier.height(24.dp))
    Choice(ask.yes, ask.no, { finish(true, values.toList()) }, { finish(false, values.toList()) }, ask.risky)
}
