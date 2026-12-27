package app.porch

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

const val PROJECT = "https://github.com/tessellators/tessellators-porch"

/** Pages of the project. The addresses are fixed here and never come from a server. */
enum class ProjectLink(@get:StringRes val label: Int, val address: String) {
    Source(R.string.about_source, PROJECT),
    ReleaseNotes(R.string.about_releases, "$PROJECT/releases"),
    Privacy(R.string.about_privacy, "$PROJECT/blob/main/PRIVACY.md"),
    Licence(R.string.about_licence, "$PROJECT/blob/main/LICENSE"),
    Problem(R.string.about_problem, "$PROJECT/issues"),
}

/** Always the default browser, never another app that claims the link. False if there is none. */
fun Context.openInBrowser(url: Uri): Boolean {
    val view = Intent(Intent.ACTION_VIEW, url)
    return try {
        startActivity(Intent(view).apply {
            selector = Intent(Intent.ACTION_VIEW, Uri.fromParts("http", "", null)).addCategory(Intent.CATEGORY_BROWSABLE)
        })
        true
    } catch (_: ActivityNotFoundException) {
        runCatching { startActivity(view) }.isSuccess
    }
}

@Composable
fun AboutRows(onLink: (String) -> Unit, onLicences: () -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        BrandMark(48.dp)
        Column(Modifier.padding(start = 16.dp)) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium, color = quiet)
            Text(stringResource(R.string.about_maker), style = MaterialTheme.typography.bodyMedium, color = quiet)
        }
    }
    Text(stringResource(R.string.about_open_source), Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.bodyLarge)
    ProjectLink.entries.forEach { link -> LinkRow(stringResource(link.label), external = true) { onLink(link.address) } }
    LinkRow(stringResource(R.string.about_licences), external = false, onLicences)
    Text(
        stringResource(R.string.about_built_with), Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
        style = MaterialTheme.typography.bodyMedium, color = quiet,
    )
}

/** [external] rows leave the app, which the arrow shows and a screen reader says. */
@Composable
private fun LinkRow(text: String, external: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClickLabel = if (external) stringResource(R.string.about_opens_browser) else null, role = Role.Button, onClick = onClick)
        .heightIn(min = 48.dp).padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(text, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodyLarge)
    if (external) Glyph(R.drawable.ic_external, modifier = Modifier.padding(start = 16.dp))
}
