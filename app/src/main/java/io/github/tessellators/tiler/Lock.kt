package io.github.tessellators.tiler

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How many digits a new PIN has. */
private const val MIN_PIN = 6
private const val MAX_PIN = 8

/** Why the PIN screen is up. */
enum class PinTask { Unlock, TurnOn, Change, TurnOff }

private enum class Step { Check, Create, Confirm }

@Composable
fun PinScreen(store: Store, task: PinTask, onCancel: () -> Unit, onDone: () -> Unit) {
    var step by remember { mutableStateOf(if (task == PinTask.TurnOn) Step.Create else Step.Check) }
    var entry by remember { mutableStateOf("") }
    var first by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<Int?>(null) }
    var wait by remember { mutableLongStateOf(store.pinWaitMs) }
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(wait > 0) { while (wait > 0) { delay(250); wait = store.pinWaitMs } }

    fun reject(text: Int) {
        problem = text
        haptic.performHapticFeedback(HapticFeedbackType.Reject)
        scope.launch {
            shake.animateTo(1f, tween(Motion.FAST / 2))
            shake.animateTo(0f, spring(dampingRatio = 0.2f, stiffness = 900f))
        }
        entry = ""
    }

    fun submit() {
        when (step) {
            Step.Check -> if (store.checkPin(entry)) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                if (task == PinTask.Change) { step = Step.Create; entry = "" } else onDone()
            } else { wait = store.pinWaitMs; reject(R.string.pin_wrong) }
            Step.Create -> { first = entry; entry = ""; step = Step.Confirm }
            Step.Confirm -> if (entry == first) { store.setPin(entry); onDone() } else { step = Step.Create; reject(R.string.pin_mismatch) }
        }
    }

    fun type(d: Char) {
        if (wait > 0 || entry.length >= MAX_PIN) return
        haptic.performHapticFeedback(HapticFeedbackType.KeyboardTap)
        problem = null
        entry += d
        // Checking and confirming know the length already, so they need no extra tap.
        val target = when (step) { Step.Check -> store.pinLength; Step.Confirm -> first.length; Step.Create -> 0 }
        if (entry.length == target) scope.launch { delay(90); if (entry.length == target) submit() }
    }

    val slots = when (step) { Step.Check -> store.pinLength; Step.Confirm -> first.length; Step.Create -> maxOf(MIN_PIN, entry.length) }
    val title = when (step) {
        Step.Check -> if (task == PinTask.Unlock) R.string.pin_enter else R.string.pin_current
        Step.Create -> R.string.pin_new
        Step.Confirm -> R.string.pin_again
    }
    val note = when {
        wait > 0 -> stringResource(R.string.pin_wait, ((wait + 999) / 1000).toInt())
        problem != null -> stringResource(problem!!)
        step == Step.Create -> stringResource(R.string.pin_rules)
        else -> ""
    }
    val entered = stringResource(R.string.pin_entered, entry.length, slots)

    BoxWithConstraints(
        Modifier.fillMaxSize().background(colors.background).prismGlow(darkSurface).pointerInput(Unit) {}.windowInsetsPadding(stableInsets),
        Alignment.Center,
    ) {
        val room = maxHeight
        Column(Modifier.verticalScroll(rememberScrollState()).heightIn(min = room).padding(24.dp), Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
            Column(Modifier.padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                BrandMark(72.dp)
                Spacer(Modifier.height(24.dp))
                Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Spacer(Modifier.height(24.dp))
                Row(
                    Modifier.graphicsLayer { translationX = shake.value * 16.dp.toPx() }.semantics { contentDescription = entered },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    repeat(slots) { i ->
                        val on = i < entry.length
                        val c by animateColorAsState(if (on) colors.primary else colors.surfaceContainerHighest, tween(if (on) 0 else Motion.BASE), label = "digit")
                        Box(Modifier.size(24.dp, 32.dp).background(c, RoundedCornerShape(8.dp)))
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    note, Modifier.widthIn(max = 340.dp).heightIn(min = 72.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                    color = if (wait > 0 || problem != null) colors.error else colors.onSurfaceVariant,
                )
            }
            Column(Modifier.widthIn(max = 320.dp).graphicsLayer { alpha = if (wait > 0) 0.4f else 1f }, Arrangement.spacedBy(12.dp)) {
                listOf("123", "456", "789", "x0<").forEach { row ->
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        row.forEach { k ->
                            Box(Modifier.size(72.dp), Alignment.Center) {
                                when (k) {
                                    'x' -> if (step == Step.Create && entry.length >= MIN_PIN) {
                                        Surface(::submit, Modifier.fillMaxSize(), shape = CircleShape, color = colors.primary) {
                                            Box(contentAlignment = Alignment.Center) { Glyph(R.drawable.ic_check, stringResource(R.string.pin_use), tint = colors.onPrimary) }
                                        }
                                    } else if (task != PinTask.Unlock) IconButton(onCancel, Modifier.fillMaxSize()) { Glyph(R.drawable.ic_close, stringResource(R.string.cancel)) }
                                    '<' -> if (entry.isNotEmpty()) IconButton({ entry = entry.dropLast(1) }, Modifier.fillMaxSize()) {
                                        Glyph(R.drawable.ic_erase, stringResource(R.string.pin_erase))
                                    }
                                    else -> Surface(
                                        { type(k) }, Modifier.fillMaxSize(), shape = CircleShape, enabled = wait == 0L,
                                        color = colors.surfaceContainerHigh, contentColor = colors.onSurface,
                                    ) { Box(contentAlignment = Alignment.Center) { Text("$k", style = MaterialTheme.typography.headlineMedium, color = Color.Unspecified) } }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
