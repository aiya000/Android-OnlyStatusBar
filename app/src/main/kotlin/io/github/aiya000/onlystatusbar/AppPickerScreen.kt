package io.github.aiya000.onlystatusbar

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val IconSize = 48.dp

data class LaunchableApp(val packageName: String, val label: String)

/** Every app with a launcher icon, by name. Loads each label, so not for the main thread. */
fun Context.launchableApps(): List<LaunchableApp> {
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return packageManager.queryIntentActivities(launcher, 0)
        .map { LaunchableApp(it.activityInfo.packageName, it.loadLabel(packageManager).toString()) }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
}

/**
 * A grid of [apps] to choose from, searched by name. Every choice is reported at once, like
 * every other setting, so leaving the screen has nothing to confirm.
 *
 * @param apps null while they are being loaded
 */
@Composable
fun AppPickerScreen(
    apps: List<LaunchableApp>?,
    selected: Set<String>,
    onSelectedChange: (Set<String>) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var query by rememberSaveable { mutableStateOf("") }
    // Kept for the whole screen, so that scrolling back does not load an icon again.
    val icons = remember { mutableStateMapOf<String, ImageBitmap>() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
                Text(
                    text = stringResource(R.string.choose_apps),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.chosen_count, selected.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 12.dp),
                )
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.search_by_app_name)) },
                singleLine = true,
                trailingIcon = if (query.isEmpty()) {
                    null
                } else {
                    { TextButton(onClick = { query = "" }) { Text(stringResource(R.string.clear)) } }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            )

            if (apps == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                return@Column
            }

            val found = remember(apps, query) {
                apps.filter { it.label.contains(query.trim(), ignoreCase = true) }
            }
            if (found.isEmpty()) {
                Text(
                    text = stringResource(R.string.no_apps_found),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 88.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(found, key = { it.packageName }) { app ->
                    AppCell(
                        app = app,
                        icons = icons,
                        chosen = app.packageName in selected,
                        onChosenChange = {
                            onSelectedChange(
                                if (it) selected + app.packageName else selected - app.packageName,
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AppCell(
    app: LaunchableApp,
    icons: MutableMap<String, ImageBitmap>,
    chosen: Boolean,
    onChosenChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val iconPixels = with(LocalDensity.current) { IconSize.roundToPx() }
    LaunchedEffect(app.packageName) {
        if (app.packageName in icons) return@LaunchedEffect
        // Fails for an app uninstalled since the list was loaded; its cell just has no icon.
        val icon = withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager.getApplicationIcon(app.packageName)
                    .toBitmap(iconPixels, iconPixels)
                    .asImageBitmap()
            }.getOrNull()
        }
        if (icon != null) icons[app.packageName] = icon
    }

    val shape = RoundedCornerShape(12.dp)
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (chosen) colors.primaryContainer else Color.Transparent)
            .border(2.dp, if (chosen) colors.primary else Color.Transparent, shape)
            .toggleable(value = chosen, role = Role.Checkbox, onValueChange = onChosenChange)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(IconSize)) {
            // The name right below says the same, so the icon needs no description.
            icons[app.packageName]?.let { Image(it, contentDescription = null) }
        }
        Text(
            text = app.label,
            style = MaterialTheme.typography.bodySmall,
            color = if (chosen) colors.onPrimaryContainer else colors.onBackground,
            textAlign = TextAlign.Center,
            // Always two lines tall, so that the cells of a row are of one height.
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
