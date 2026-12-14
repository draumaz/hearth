package xyz.draumaz.hearth.ui.settings

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.draumaz.hearth.ha.ConnectionState
import xyz.draumaz.hearth.ui.HearthViewModel
import xyz.draumaz.hearth.ui.components.ExpressiveShapes
import xyz.draumaz.hearth.ui.components.HearthMark
import xyz.draumaz.hearth.ui.components.PaneSplit
import xyz.draumaz.hearth.ui.components.Panes
import xyz.draumaz.hearth.ui.components.ReadableGutter
import xyz.draumaz.hearth.ui.components.ShapeBadgeBox
import xyz.draumaz.hearth.ui.components.expressiveContainerPair
import xyz.draumaz.hearth.ui.components.rememberHaptics
import xyz.draumaz.hearth.ui.nicknamed

@Composable
fun SettingsScreen(vm: HearthViewModel, listState: LazyListState, topPadding: Dp, bottomPadding: Dp, split: PaneSplit? = null) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val config by vm.config.collectAsStateWithLifecycle()
    val credentials by vm.credentials.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    val entities by vm.entities.collectAsStateWithLifecycle()
    val registry by vm.registry.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    var confirmSignOut by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
    }
    val s = settings ?: return

    val allCameras = remember(entities.keys, registry.hidden) {
        entities.values.filter { it.domain == "camera" && it.entityId !in registry.hidden }.sortedBy { it.name }
    }
    val chosen = s.cameras

    // The server and cameras; then the watch, feel and about. One list on a phone (kept to a
    // readable width on a tablet), two columns when the window is split.
    val first: LazyListScope.() -> Unit = {
        item {
            Text("Settings", style = MaterialTheme.typography.displaySmallEmphasized, modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 8.dp))
        }
        item {
            Card {
                Text(config?.locationName ?: "Home Assistant", style = MaterialTheme.typography.titleLargeEmphasized)
                Text(
                    credentials?.baseUrl ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    listOfNotNull(
                        when (val c = connection) {
                            ConnectionState.Connected -> "Connected"
                            ConnectionState.Connecting -> "Connecting…"
                            ConnectionState.Idle -> "Paused in the background"
                            is ConnectionState.Failed -> c.message
                        },
                        config?.version?.takeIf { it.isNotBlank() }?.let { "Home Assistant $it" },
                        "${entities.size} entities",
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                FilledTonalButton(onClick = { haptics.tap(); confirmSignOut = true }, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Sign out")
                }
            }
        }

        item { SectionTitle("Cameras") }
        item {
            Card {
                Text("Refresh the home page camera every", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(2, 3, 5, 10).forEach { sec ->
                        ToggleButton(checked = s.cameraRefreshSec == sec, onCheckedChange = { if (it) { haptics.tick(); vm.setCameraRefresh(sec) } }) { Text("${sec}s") }
                    }
                }
                Text(
                    "Stills refresh only while the app is open and the card is on screen. Full screen streams live. " +
                        "Long-press a camera on Home to show only that one.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }
        if (allCameras.isNotEmpty()) {
            items(allCameras, key = { it.entityId }) { cam ->
                val on = chosen?.contains(cam.entityId) ?: true
                SwitchRow(cam.nicknamed(settings).name, on, icon = { Icon(Icons.Rounded.Videocam, null) }) { checked ->
                    haptics.toggle(checked)
                    val current = chosen ?: allCameras.map { it.entityId }
                    vm.setCameras(if (checked) current + cam.entityId else current - cam.entityId)
                }
            }
            if (chosen != null) {
                item(key = "showAllCameras") {
                    TextButton(onClick = { haptics.confirm(); vm.setCameras(null) }, modifier = Modifier.animateItem()) {
                        Text("Show all cameras")
                    }
                }
            }
        }

    }
    val second: LazyListScope.() -> Unit = {
        widgetSection(vm, s, entities, registry.hidden)
        watchSection(vm, s, entities, registry.hidden)
        qsTileSection(vm, s, entities)

        item { SectionTitle("Feel") }
        item {
            SwitchRow("Ambient motion", s.ambientMotion, subtitle = "Active tiles turn slowly, and fans spin with their speed") {
                haptics.toggle(it); vm.setAmbientMotion(it)
            }
        }
        item {
            SwitchRow("Sun arc", s.sunArc, subtitle = "The sun's path across the day, faintly, in Home's empty space") {
                haptics.toggle(it); vm.setSunArc(it)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            item {
                SwitchRow("Wallpaper colours", s.dynamicColor, subtitle = "Off uses Hearth's own warm palette") {
                    haptics.toggle(it); vm.setDynamicColor(it)
                }
            }
        }

        item {
            Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                HearthMark(Icons.Rounded.Home, size = 84.dp)
                Spacer(Modifier.height(10.dp))
                Text("Hearth", style = MaterialTheme.typography.titleMediumEmphasized)
                Text("A native client for Home Assistant", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                val primary = MaterialTheme.colorScheme.primary
                Text(
                    buildAnnotatedString {
                        version?.let { append("Version $it · ") }
                        append("by ")
                        withLink(LinkAnnotation.Url(AuthorUrl, TextLinkStyles(SpanStyle(color = primary, fontWeight = FontWeight.SemiBold)))) {
                            append("draumaz")
                        }
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { haptics.tap(); uriHandler.openUri(RepoUrl) }, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Code, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Source on GitHub")
                }
                Spacer(Modifier.height(4.dp))
                FilledTonalButton(onClick = { haptics.tap(); uriHandler.openUri(KofiUrl) }, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Favorite, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Support on Ko-fi")
                }
            }
        }
    }

    @Composable
    fun Column(state: LazyListState, gutter: Dp, top: Dp, bottom: Dp, content: LazyListScope.() -> Unit) = LazyColumn(
        state = state,
        contentPadding = PaddingValues(start = 16.dp + gutter, end = 16.dp + gutter, top = top, bottom = bottom),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
        content = content,
    )

    if (split == null) {
        ReadableGutter { gutter ->
            Column(listState, gutter, topPadding + 8.dp, bottomPadding + 24.dp) { first(); second() }
        }
    } else {
        val stacked = split.stacked
        Panes(
            split,
            start = { Column(listState, 0.dp, topPadding + 8.dp, if (stacked) 16.dp else bottomPadding + 24.dp, first) },
            // Side by side, the second column starts level with the first's cards, below its title.
            end = { Column(rememberLazyListState(), 0.dp, if (stacked) 8.dp else topPadding + 56.dp, bottomPadding + 24.dp, second) },
        )
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Sign out?") },
            text = { Text("Hearth forgets this server, its token, and your home page layout.") },
            confirmButton = { TextButton(onClick = { confirmSignOut = false; haptics.confirm(); vm.signOut() }) { Text("Sign out") } },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("Cancel") } },
        )
    }
}

private const val RepoUrl = "https://github.com/draumaz/hearth"
private const val AuthorUrl = "https://github.com/draumaz"
private const val KofiUrl = "https://ko-fi.com/draumaz"

@Composable
internal fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 8.dp, top = 16.dp))
}

@Composable
internal fun Card(content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) { content() }
    }
}

@Composable
internal fun SwitchRow(
    title: String,
    checked: Boolean,
    subtitle: String? = null,
    icon: (@Composable () -> Unit)? = null,
    onChange: (Boolean) -> Unit,
) {
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.clickable(role = Role.Switch) { onChange(!checked) }.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                val (bg, fg) = expressiveContainerPair(title)
                ShapeBadgeBox(ExpressiveShapes.forKey(title), size = 40.dp, container = bg, contentColor = fg, content = icon)
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}
