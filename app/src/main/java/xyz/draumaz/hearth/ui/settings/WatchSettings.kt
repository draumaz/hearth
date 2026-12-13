package xyz.draumaz.hearth.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import xyz.draumaz.hearth.data.Settings
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.shared.CameraQualityPreset
import xyz.draumaz.hearth.ui.HearthViewModel
import xyz.draumaz.hearth.ui.components.GlassBottomSheet
import xyz.draumaz.hearth.ui.components.icon
import xyz.draumaz.hearth.ui.components.rememberHaptics
import xyz.draumaz.hearth.ui.nicknamed
import xyz.draumaz.hearth.watch.ConnectedWatchInfo
import xyz.draumaz.hearth.watch.WatchLink
import xyz.draumaz.hearth.watch.WatchTileMax
import xyz.draumaz.hearth.watch.watchCameraId
import xyz.draumaz.hearth.watch.watchEntityIds
import xyz.draumaz.hearth.watch.watchable

/**
 * Settings for Hearth on the watch: which buttons its controls tile shows, which camera its
 * camera tile shows, and how sharp and how often that camera is fetched (over Bluetooth, so
 * smaller is snappier).
 */
fun LazyListScope.watchSection(vm: HearthViewModel, s: Settings, entities: Map<String, EntityState>, hidden: Set<String>) {
    item { SectionTitle("Watch") }
    item(key = "watchStatus") { WatchStatusCard() }
    item(key = "watchButtons") { WatchButtonsCard(vm, s, entities, hidden) }
    item(key = "watchCamera") { WatchCameraCard(vm, s, entities, hidden) }
}

@Composable
private fun WatchStatusCard() {
    val context = LocalContext.current
    // Re-checked now and then, so a watch coming into range shows up while the page is open.
    val watches by produceState<List<ConnectedWatchInfo>?>(null) {
        val link = WatchLink(context)
        while (true) {
            value = link.getConnectedWatches()
            delay(10_000)
        }
    }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Watch, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text(
                when {
                    watches == null -> "Looking for your watch…"
                    watches!!.isEmpty() -> "No watch with Hearth connected"
                    else -> watches!!.joinToString { it.displayName } + " connected"
                },
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        Text(
            "Hearth's tiles on Wear OS have no network of their own: everything goes through this phone. " +
                "So the watch reaches Home Assistant wherever the phone does, VPN (Tailscale and the like) included.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
private fun WatchButtonsCard(vm: HearthViewModel, s: Settings, entities: Map<String, EntityState>, hidden: Set<String>) {
    val haptics = rememberHaptics()
    var picking by remember { mutableStateOf(false) }
    val ids = watchEntityIds(s)
    Card {
        Text("Controls tile", style = MaterialTheme.typography.titleMediumEmphasized)
        Text(
            if (s.watchEntities == null) "Your first favourites, until you choose" else "Up to $WatchTileMax buttons, in this order",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        if (ids.isEmpty()) {
            Text("Nothing yet", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ids.forEach { id ->
            val e = entities[id]
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                e?.let { Icon(it.icon(s.entityIcons), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                Spacer(Modifier.width(12.dp))
                Text(e?.name ?: id, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = { haptics.tick(); vm.setWatchEntities(ids - id) }) {
                    Icon(Icons.Rounded.Close, "Remove ${e?.name ?: id} from the watch")
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { haptics.tap(); picking = true }) { Text("Choose") }
            if (s.watchEntities != null) {
                TextButton(onClick = { haptics.confirm(); vm.setWatchEntities(null) }) { Text("Use favourites") }
            }
        }
    }
    if (picking) {
        EntityOrderPicker(
            title = "Watch buttons",
            entities = entities.values.filter { watchable(it.entityId) && it.entityId !in hidden },
            selected = ids,
            customIcons = s.entityIcons,
            onChange = { vm.setWatchEntities(it) },
            onDismiss = { picking = false },
        )
    }
}

/**
 * Up to [WatchTileMax] entities, in order: ticking one on adds it to the end, and the watch's
 * tile (or the home screen widget) keeps them in the order they were picked.
 */
@Composable
internal fun EntityOrderPicker(
    title: String,
    entities: List<EntityState>,
    selected: List<String>,
    onChange: (List<String>) -> Unit,
    onDismiss: () -> Unit,
    customIcons: Map<String, String> = emptyMap(),
) {
    val haptics = rememberHaptics()
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(selected) }
    val shown = remember(entities, query) {
        entities
            .filter { query.isBlank() || it.name.contains(query, ignoreCase = true) || it.entityId.contains(query, ignoreCase = true) }
            .sortedWith(compareBy({ it.entityId !in selected }, { it.name.lowercase() }))
    }
    GlassBottomSheet(onDismissRequest = { onChange(picked); onDismiss() }) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).navigationBarsPadding()) {
            Text("$title · ${picked.size}/$WatchTileMax", style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.padding(horizontal = 8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                placeholder = { Text("Search") },
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            )
            // The list takes whatever the sheet's height leaves between the search and the buttons.
            LazyColumn(Modifier.weight(1f)) {
                items(shown, key = { it.entityId }) { e ->
                    val on = e.entityId in picked
                    val full = !on && picked.size >= WatchTileMax
                    ListItem(
                        headlineContent = { Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(e.entityId, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = { Icon(e.icon(customIcons), null) },
                        trailingContent = { Checkbox(checked = on, onCheckedChange = null, enabled = !full) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(enabled = !full, role = Role.Checkbox) {
                                haptics.toggle(!on)
                                picked = if (on) picked - e.entityId else picked + e.entityId
                            },
                    )
                }
            }
            TextButton(onClick = { onChange(picked); onDismiss() }, modifier = Modifier.align(Alignment.End).padding(vertical = 8.dp)) { Text("Done") }
        }
    }
}

@Composable
private fun WatchCameraCard(vm: HearthViewModel, s: Settings, entities: Map<String, EntityState>, hidden: Set<String>) {
    val haptics = rememberHaptics()
    val cameras = remember(entities.keys, hidden) {
        entities.values.filter { it.domain == "camera" && it.entityId !in hidden }.sortedBy { it.name }
    }
    if (cameras.isEmpty()) return
    val current = watchCameraId(s, entities)
    Card {
        Text("Camera tile", style = MaterialTheme.typography.titleMediumEmphasized)
        Spacer(Modifier.height(4.dp))
        cameras.forEach { cam ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(role = Role.RadioButton) { haptics.tick(); vm.setWatchCamera(cam.entityId) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = cam.entityId == current, onClick = null)
                Spacer(Modifier.width(12.dp))
                Icon(Icons.Rounded.Videocam, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text(cam.nicknamed(s).name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Picture", style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CameraQualityPreset.entries.forEach { preset ->
                ToggleButton(
                    checked = s.watchCameraQuality == preset.name,
                    onCheckedChange = { if (it) { haptics.tick(); vm.setWatchCameraQuality(preset.name) } },
                ) { Text(preset.label.substringBefore(" (")) }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Live view refreshes every", style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(2, 5, 10, 30).forEach { sec ->
                ToggleButton(
                    checked = s.watchCameraRefreshSec == sec,
                    onCheckedChange = { if (it) { haptics.tick(); vm.setWatchCameraRefresh(sec) } },
                ) { Text("${sec}s") }
            }
        }
        Text(
            "Pictures cross Bluetooth from the phone, so smaller ones arrive sooner.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}
