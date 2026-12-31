package xyz.draumaz.hearth.ui.settings

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.draumaz.hearth.ha.ConnectionState
import xyz.draumaz.hearth.tiles.EntityTileService
import xyz.draumaz.hearth.ui.HearthViewModel
import xyz.draumaz.hearth.ui.components.ExpressiveShapes
import xyz.draumaz.hearth.ui.components.PaneSplit
import xyz.draumaz.hearth.ui.components.Panes
import xyz.draumaz.hearth.ui.components.ReadableGutter
import xyz.draumaz.hearth.ui.components.ShapeBadge
import xyz.draumaz.hearth.ui.components.expressiveContainerPair
import xyz.draumaz.hearth.ui.components.rememberHaptics
import xyz.draumaz.hearth.ui.nicknamed
import xyz.draumaz.hearth.watch.watchEntityIds
import xyz.draumaz.hearth.widgets.widgetEntityIds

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

    val allCameras = remember(entities, registry.hidden) {
        entities.values.filter { it.domain == "camera" && it.entityId !in registry.hidden }.sortedBy { it.name }
    }
    val chosen = s.cameras

    val status = when (val c = connection) {
        ConnectionState.Connected -> "Connected"
        ConnectionState.Connecting -> "Connecting…"
        ConnectionState.Idle -> "Paused"
        is ConnectionState.Failed -> c.message
    }
    val first: LazyListScope.() -> Unit = {
        item("title") {
            Text("Settings", style = MaterialTheme.typography.headlineLargeEmphasized, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
        }
        item("server") {
            Group {
                Disclosure(Icons.Rounded.Home, config?.locationName ?: "Home Assistant", "$status · ${entities.size} entities") {
                    Card {
                        Text(credentials?.baseUrl.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                        config?.version?.takeIf { it.isNotBlank() }?.let {
                            Text("Home Assistant $it", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { haptics.tap(); confirmSignOut = true }) {
                            Icon(Icons.AutoMirrored.Rounded.Logout, null, Modifier.size(ButtonDefaults.IconSize))
                            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                            Text("Sign out")
                        }
                    }
                }
            }
        }
        item("appearance") {
            SectionTitle("Appearance")
            Group {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SwitchRow(Icons.Rounded.Palette, "Wallpaper colours", s.dynamicColor, "Use your system palette") {
                        haptics.toggle(it); vm.setDynamicColor(it)
                    }
                }
                SwitchRow(Icons.Rounded.AutoAwesome, "Ambient motion", s.ambientMotion, "Animate active tiles and fans") {
                    haptics.toggle(it); vm.setAmbientMotion(it)
                }
                SwitchRow(Icons.Rounded.WbSunny, "Sun arc", s.sunArc, "Show the sun’s path on Home") {
                    haptics.toggle(it); vm.setSunArc(it)
                }
            }
        }
    }
    val second: LazyListScope.() -> Unit = {
        item("controls") {
            SectionTitle("Cameras and controls")
            Group {
                val shown = allCameras.count { chosen == null || it.entityId in chosen }
                val cameraSummary = if (allCameras.isEmpty()) "No cameras available"
                    else "$shown of ${allCameras.size} shown · ${s.cameraRefreshSec}s refresh"
                Disclosure(Icons.Rounded.Videocam, "Home cameras", cameraSummary) {
                    Card {
                        Text("Preview refresh interval", style = MaterialTheme.typography.titleMediumEmphasized)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(2, 3, 5, 10).forEach { sec ->
                                ToggleButton(
                                    checked = s.cameraRefreshSec == sec,
                                    onCheckedChange = { if (it) { haptics.tick(); vm.setCameraRefresh(sec) } },
                                ) { Text("${sec}s") }
                            }
                        }
                        Text(
                            "Previews refresh while visible. Tap for live video or long-press on Home to show just one camera.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    allCameras.forEach { cam ->
                        val on = chosen?.contains(cam.entityId) ?: true
                        SwitchRow(Icons.Rounded.Videocam, cam.nicknamed(s).name, on) { checked ->
                            haptics.toggle(checked)
                            val current = chosen ?: allCameras.map { it.entityId }
                            vm.setCameras(if (checked) current + cam.entityId else current - cam.entityId)
                        }
                    }
                    if (chosen != null) {
                        TextButton(onClick = { haptics.confirm(); vm.setCameras(null) }) { Text("Show all cameras") }
                    }
                }
                Disclosure(Icons.Rounded.Widgets, "Widgets", controlsSummary(widgetEntityIds(s).size, s.widgetEntities == null)) {
                    WidgetSection(vm, s, entities, registry.hidden)
                }
                Disclosure(Icons.Rounded.Tune, "Quick Settings", "${s.qsTiles.size} of ${EntityTileService.SlotCount} tiles assigned") {
                    QsTilesCard(vm, s, entities)
                }
                Disclosure(Icons.Rounded.Watch, "Watch", controlsSummary(watchEntityIds(s).size, s.watchEntities == null)) {
                    WatchSection(vm, s, entities, registry.hidden)
                }
            }
        }
        item("about") {
            Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val primary = MaterialTheme.colorScheme.primary
                Text(
                    buildAnnotatedString {
                        append("Hearth")
                        version?.let { append(" $it") }
                        append(" · by ")
                        withLink(LinkAnnotation.Url(AuthorUrl, TextLinkStyles(SpanStyle(color = primary, fontWeight = FontWeight.SemiBold)))) {
                            append("draumaz")
                        }
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.Center) {
                    TextButton(onClick = { haptics.tap(); uriHandler.openUri(RepoUrl) }) {
                        Icon(Icons.Rounded.Code, null, Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text("GitHub")
                    }
                    TextButton(onClick = { haptics.tap(); uriHandler.openUri(KofiUrl) }) {
                        Icon(Icons.Rounded.Favorite, null, Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text("Support on Ko-fi")
                    }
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

private fun controlsSummary(count: Int, favourites: Boolean): String {
    val controls = if (count == 1) "1 control" else "$count controls"
    return if (favourites) "$controls from favourites" else "$controls selected"
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, top = 6.dp, bottom = 8.dp),
    )
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 6.dp)) { content() }
    }
}

@Composable
internal fun Card(content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, subtitle: String?, modifier: Modifier, trailing: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val (bg, fg) = expressiveContainerPair(icon.name)
        ShapeBadge(icon, ExpressiveShapes.forKey(icon.name), container = bg, content = fg)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        trailing()
    }
}

@Composable
private fun Disclosure(icon: ImageVector, title: String, subtitle: String, content: @Composable () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val haptics = rememberHaptics()
    val angle by animateFloatAsState(if (expanded) 180f else 0f, label = "expand")
    SettingRow(
        icon, title, subtitle,
        Modifier.semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
            .clickable(role = Role.Button, onClickLabel = if (expanded) "Collapse" else "Expand") {
                haptics.tap()
                expanded = !expanded
            },
    ) {
        Icon(Icons.Rounded.ExpandMore, null, Modifier.rotate(angle))
    }
    AnimatedVisibility(expanded) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            content()
        }
    }
}

@Composable
private fun SwitchRow(icon: ImageVector, title: String, checked: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    SettingRow(icon, title, subtitle, Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange)) {
        Switch(checked = checked, onCheckedChange = null)
    }
}
