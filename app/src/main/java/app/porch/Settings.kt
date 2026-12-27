package app.porch

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(model: Model, onForgetCerts: () -> Unit, onSignOut: () -> Unit, onDeleteAll: () -> Unit, onLink: (String) -> Unit) {
    SettingsPage(stringResource(R.string.settings), { model.settingsOpen = false }) {
        Section(R.string.section_look) {
            Choices(
                R.drawable.ic_palette, R.string.theme, AppTheme.entries, model.theme,
                { stringResource(when (it) { AppTheme.System -> R.string.theme_system; AppTheme.Light -> R.string.theme_light; AppTheme.Dark -> R.string.theme_dark }) },
                model::chooseTheme,
            )
            Choices(
                if (model.asList) R.drawable.ic_list else R.drawable.ic_tiles, R.string.view, listOf(false, true), model.asList,
                { stringResource(if (it) R.string.view_list else R.string.view_tiles) }, model::chooseList,
            )
            if (!model.asList) Size(model)
            Choices(
                R.drawable.ic_bottom, R.string.start_at, listOf(true, false), model.fromTop,
                { stringResource(if (it) R.string.start_top else R.string.start_bottom) }, model::chooseTop,
            )
        }
        Section(R.string.section_pages) {
            SwitchRow(R.drawable.ic_full, stringResource(R.string.full_screen), stringResource(R.string.full_screen_body), model.fullScreen) { model.toggleFullScreen() }
            ActionRow(R.drawable.ic_image, stringResource(R.string.refresh_icons), onClick = model::refreshIcons)
        }
        Section(R.string.section_lock) {
            SwitchRow(R.drawable.ic_lock, stringResource(R.string.lock), stringResource(R.string.lock_body), model.lockOn) {
                model.pinTask = if (it) PinTask.TurnOn else PinTask.TurnOff
            }
            if (model.lockOn) {
                LockAfter(model)
                ActionRow(R.drawable.ic_key, stringResource(R.string.change_pin)) { model.pinTask = PinTask.Change }
            }
        }
        Section(R.string.section_privacy) {
            ActionRow(R.drawable.ic_certificate, stringResource(R.string.forget_certificates), stringResource(R.string.forget_certificates_body), onForgetCerts)
            ActionRow(R.drawable.ic_key, stringResource(R.string.sign_out), stringResource(R.string.sign_out_body), onSignOut)
            ActionRow(R.drawable.ic_delete, stringResource(R.string.delete_all), stringResource(R.string.delete_all_body), onDeleteAll)
        }
        Section(R.string.section_updates) { Updates(model, onLink) }
        Section(R.string.section_about) { AboutRows(onLink) { model.licencesOpen = true } }
    }
}

@Composable
fun LicencesScreen(model: Model) {
    val assets = LocalContext.current.assets
    val texts = remember {
        // The overview first, then the full texts.
        assets.list("licences").orEmpty().sortedBy { it != "THIRD_PARTY_NOTICES.md" }
            .map { it.removeSuffix(".txt").removeSuffix(".md").replace('_', ' ') to assets.open("licences/$it").bufferedReader().readText() }
    }
    BackHandler { model.licencesOpen = false }
    SettingsPage(stringResource(R.string.about_licences), { model.licencesOpen = false }) {
        texts.forEach { (name, text) ->
            Text(name, Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall)
            Text(text, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingsPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).prismGlow(darkSurface).pointerInput(Unit) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val sides = stableInsets.only(WindowInsetsSides.Horizontal)
        Row(
            Modifier.widthIn(max = 720.dp).fillMaxWidth().windowInsetsPadding(stableInsets.only(WindowInsetsSides.Top)).windowInsetsPadding(sides)
                .heightIn(min = 64.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onBack) { Glyph(R.drawable.ic_back, stringResource(R.string.back), tint = MaterialTheme.colorScheme.onSurface) }
            Text(title, Modifier.padding(start = 8.dp).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).widthIn(max = 720.dp).fillMaxWidth().windowInsetsPadding(sides)
                .windowInsetsPadding(stableInsets.only(WindowInsetsSides.Bottom)).padding(bottom = 24.dp),
            content = content,
        )
    }
}

@Composable
private fun Section(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Text(
        stringResource(title), Modifier.padding(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
    )
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.colorScheme.onSurface),
    ) { Column(Modifier.padding(vertical = 8.dp), content = content) }
}

@Composable
private fun RowScope.RowText(title: String, body: String? = null) = Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
    Text(title, style = MaterialTheme.typography.bodyLarge)
    if (body != null) Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private val rowPadding = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)

@Composable
private fun ActionRow(@DrawableRes icon: Int, title: String, body: String? = null, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).then(rowPadding), verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon)
        RowText(title, body)
    }

@Composable
private fun SwitchRow(@DrawableRes icon: Int, title: String, body: String, on: Boolean, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).heightIn(min = 56.dp).then(rowPadding), verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon)
        RowText(title, body)
        Switch(on, null)
    }

@Composable
private fun <T> Choices(@DrawableRes icon: Int, title: Int, values: List<T>, chosen: T, label: @Composable (T) -> String, onChoose: (T) -> Unit) =
    Column(rowPadding) {
        Row(verticalAlignment = Alignment.CenterVertically) { Glyph(icon); RowText(stringResource(title)) }
        // Segments share one line. Large text needs a line for each.
        if (LocalDensity.current.fontScale > 1.5f) Column(Modifier.selectableGroup()) {
            values.forEach { v -> RadioRow(label(v), v == chosen, 40.dp) { onChoose(v) } }
        } else SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            values.forEachIndexed { i, v ->
                SegmentedButton(v == chosen, { onChoose(v) }, SegmentedButtonDefaults.itemShape(i, values.size), Modifier.heightIn(min = 48.dp)) { Text(label(v)) }
            }
        }
    }

@Composable
private fun Size(model: Model) = Column(rowPadding) {
    val name = stringResource(when (model.tileSize) {
        TileSize.Smallest -> R.string.size_smallest; TileSize.Small -> R.string.size_small; TileSize.Medium -> R.string.size_medium
        TileSize.Large -> R.string.size_large; TileSize.Largest -> R.string.size_largest
    })
    val title = stringResource(R.string.tile_size)
    Row(verticalAlignment = Alignment.CenterVertically) { Glyph(R.drawable.ic_size); RowText(title, name) }
    Slider(
        model.tileSize.ordinal.toFloat(),
        { v -> TileSize.entries[v.roundToInt()].let { if (it != model.tileSize) model.chooseSize(it) } },
        Modifier.fillMaxWidth().semantics { contentDescription = title; stateDescription = name },
        valueRange = 0f..TileSize.entries.lastIndex.toFloat(), steps = TileSize.entries.size - 2,
    )
    // The first tiles as they will look, in their real size.
    BoxWithConstraints(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
        val columns = columnsFor(model.tileSize, maxWidth)
        val cell = (maxWidth - 8.dp * (columns - 1)) / columns
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            model.tiles.take(columns).forEach {
                Box(Modifier.size(cell, tileHeight(model.tileSize))) { PageTile(it, model.icons[it.id], model.online[it.id], model.tileSize) }
            }
        }
    }
}

@Composable
private fun Updates(model: Model, onLink: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    SwitchRow(R.drawable.ic_info, stringResource(R.string.update_checks), stringResource(R.string.update_checks_body), model.updateChecks, model::chooseUpdateChecks)
    if (!model.updateChecks) return
    val update = model.update
    ActionRow(
        R.drawable.ic_reload,
        if (update != null) stringResource(R.string.update_available, "$update") else stringResource(R.string.update_check_now),
        when {
            model.updateState == Model.UpdateState.Checking -> stringResource(R.string.update_checking)
            update != null -> stringResource(R.string.update_view)
            model.updateState == Model.UpdateState.Current -> stringResource(R.string.update_current)
            model.updateState == Model.UpdateState.Failed -> stringResource(R.string.update_failed)
            else -> null
        },
    ) { if (update != null) onLink(releasePage(update)) else scope.launch { model.checkForUpdate() } }
}

@Composable
private fun LockAfter(model: Model) = Column(Modifier.selectableGroup()) {
    Row(rowPadding, verticalAlignment = Alignment.CenterVertically) { Glyph(R.drawable.ic_timer); RowText(stringResource(R.string.lock_after)) }
    lockChoices.forEach { minutes ->
        val label = if (minutes == 0) stringResource(R.string.lock_at_once) else pluralStringResource(R.plurals.lock_minutes, minutes, minutes)
        RadioRow(label, model.lockAfter == minutes, 56.dp) { model.chooseLockAfter(minutes) }
    }
}

@Composable
private fun RadioRow(label: String, on: Boolean, indent: Dp, onClick: () -> Unit) =
    Row(
        Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton, onClick = onClick).heightIn(min = 48.dp).padding(start = indent, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        RadioButton(on, null)
    }
