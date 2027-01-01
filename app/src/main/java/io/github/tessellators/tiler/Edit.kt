package io.github.tessellators.tiler

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun ColumnScope.EditContent(model: Model, tile: Tile, onClose: () -> Unit) {
    val isNew = tile.id.isEmpty()
    var url by remember { mutableStateOf(tile.url) }
    var name by remember { mutableStateOf(tile.name) }
    var desktop by remember { mutableStateOf(tile.desktop) }
    var found by remember { mutableStateOf<SiteInfo?>(null) }
    var looking by remember { mutableStateOf(false) }
    var badUrl by remember { mutableStateOf(false) }
    val full = normalizeUrl(url)

    // Looks the site up while the address is typed, to show its icon and suggest its name.
    LaunchedEffect(full, model.localAllowed) {
        found = null
        looking = false
        if (full == null || (!isNew && full == tile.url)) return@LaunchedEffect
        delay(700)
        looking = true
        found = model.reader.read(full)
        looking = false
    }

    val suggested = found?.title?.split(" - ", " | ", " – ")?.first()?.trim() ?: full?.let(::hostOf).orEmpty()
    fun save() {
        if (full == null) { badUrl = true; return }
        model.save(tile.copy(name = name.trim().ifEmpty { suggested }, url = full, desktop = desktop), found?.icon)
        onClose()
    }

    val preview = found?.icon?.let { remember(it) { TileIcon(it) } } ?: model.icons[tile.id].takeIf { full == tile.url }
    Row(verticalAlignment = Alignment.CenterVertically) {
        SiteIcon(preview, name.ifEmpty { suggested }, 56.dp)
        Column(Modifier.padding(start = 16.dp)) {
            SheetTitle(stringResource(if (isNew) R.string.new_page else R.string.edit_page))
            Text(
                stringResource(when {
                    looking -> R.string.looking_for_icon
                    found?.icon != null -> R.string.icon_found
                    found != null -> R.string.icon_missing
                    else -> R.string.move_hint
                }),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Spacer(Modifier.height(16.dp))
    Entry(
        stringResource(R.string.address), url, stringResource(R.string.address_hint), KeyboardType.Uri,
        error = if (badUrl && full == null) stringResource(R.string.address_wrong) else null,
    ) { url = it; badUrl = false }
    Spacer(Modifier.height(8.dp))
    Entry(stringResource(R.string.name), name, suggested.ifEmpty { stringResource(R.string.name_hint) }, last = true, onDone = ::save) { name = it }
    Spacer(Modifier.height(8.dp))
    Row(
        Modifier.fillMaxWidth().toggleable(desktop, role = Role.Switch) { desktop = it }.heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(R.drawable.ic_desktop)
        Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.desktop_site), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.desktop_site_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(desktop, null)
    }
    Spacer(Modifier.height(16.dp))
    Button(::save, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.save)) }
    if (!isNew) {
        Spacer(Modifier.height(4.dp))
        TextButton({ model.delete(tile); onClose() }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
        }
    }
}
