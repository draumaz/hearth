package xyz.draumaz.hearth.ui.settings

import android.app.StatusBarManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.draumaz.hearth.data.Settings
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.tiles.EntityTileService
import xyz.draumaz.hearth.tiles.TileIcons
import xyz.draumaz.hearth.ui.HearthViewModel
import xyz.draumaz.hearth.ui.nicknamed
import xyz.draumaz.hearth.ui.components.GlassBottomSheet
import xyz.draumaz.hearth.ui.components.icon
import xyz.draumaz.hearth.ui.components.rememberHaptics

/**
 * Which entity each of Hearth's Quick Settings tiles switches. Tapping a slot opens its picker
 * (the same sheet an unbound tile opens from the shade); on Android 13+ a bound one can be
 * offered straight to Quick Settings.
 */
fun LazyListScope.qsTileSection(vm: HearthViewModel, s: Settings, entities: Map<String, EntityState>) {
    item { SectionTitle("Quick Settings") }
    item(key = "qsTiles") { QsTilesCard(vm, s, entities) }
}

@Composable
private fun QsTilesCard(vm: HearthViewModel, s: Settings, entities: Map<String, EntityState>) {
    val haptics = rememberHaptics()
    val context = LocalContext.current
    Card {
        Text("Tiles", style = MaterialTheme.typography.titleMediumEmphasized)
        Text(
            "Tap a camera to see its feed. Tap a light, fan, switch or lock to toggle it, or long-press for controls. Unlocking a door requires an unlocked phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(6.dp))
        for (slot in 1..EntityTileService.SlotCount) {
            val id = s.qsTiles[slot]
            val e = id?.let { entities[it]?.nicknamed(s) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { haptics.tap(); vm.pickTile(slot) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    e?.icon(s.entityIcons) ?: Icons.Rounded.PowerSettingsNew, null, Modifier.size(20.dp),
                    tint = if (id == null) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Hearth $slot", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        e?.name ?: id ?: "Not set",
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (id == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (e != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    IconButton(onClick = {
                        haptics.tap()
                        // The system asks the user, and says itself if the tile's already there.
                        context.getSystemService(StatusBarManager::class.java)?.requestAddTileService(
                            EntityTileService.component(context, slot), e.name, TileIcons.of(context, e, s.entityIcons[e.entityId]), context.mainExecutor,
                        ) {}
                    }) {
                        Icon(Icons.Rounded.AddCircleOutline, "Add ${e.name} to Quick Settings")
                    }
                }
            }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Text(
                "Add them from Quick Settings' edit panel.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun PickerHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 6.dp),
    )
}

/** Picks the entity Quick Settings tile [slot] switches; choosing one closes the sheet. */
@Composable
fun QsTilePicker(vm: HearthViewModel, slot: Int, onDismiss: () -> Unit) {
    GlassBottomSheet(onDismissRequest = onDismiss) {
        QsTilePickerContent(vm, slot, onDismiss)
    }
}

/** The picker's body, usable inside a sheet or the tile dialog's own card. */
@Composable
internal fun QsTilePickerContent(vm: HearthViewModel, slot: Int, onDismiss: () -> Unit, dialog: Boolean = false) {
    val haptics = rememberHaptics()
    val entities by vm.entities.collectAsStateWithLifecycle()
    val registry by vm.registry.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val current = settings?.qsTiles?.get(slot)
    val pinned = settings?.pinned.orEmpty()
    var query by remember { mutableStateOf("") }
    // Home's favourites first, in Home's order, then everything else by room.
    val (favourites, others) = remember(entities, registry, pinned, query, settings?.cameraNames) {
        val matching = entities.values
            .filter { EntityTileService.tileable(it) && it.entityId !in registry.hidden }
            .filter {
                query.isBlank() || it.name.contains(query, ignoreCase = true) ||
                    it.entityId.contains(query, ignoreCase = true) ||
                    settings?.cameraNames?.get(it.entityId)?.contains(query, ignoreCase = true) == true
            }
            .map { it.nicknamed(settings) }
        val (fav, rest) = matching.partition { it.entityId in pinned }
        fav.sortedBy { pinned.indexOf(it.entityId) } to
            rest.sortedWith(compareBy({ registry.areaOf(it.entityId)?.name ?: "~" }, { it.name.lowercase() }))
    }
    Column(
        Modifier
            .then(if (dialog) Modifier.fillMaxWidth() else Modifier.fillMaxSize().navigationBarsPadding())
            .padding(horizontal = 16.dp),
    ) {
            Text(
                "Quick Settings tile $slot",
                style = if (dialog) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLargeEmphasized,
                modifier = Modifier.align(if (dialog) Alignment.CenterHorizontally else Alignment.Start)
                    .padding(horizontal = 8.dp, vertical = if (dialog) 12.dp else 0.dp),
            )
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
            LazyColumn(Modifier.weight(1f, fill = !dialog)) {
                fun group(title: String, list: List<EntityState>, favourite: Boolean) {
                    if (list.isEmpty()) return
                    // Headers only when there's something to tell apart.
                    if (favourites.isNotEmpty()) item(key = "header/$title") { PickerHeader(title) }
                    items(list, key = { it.entityId }) { e ->
                        ListItem(
                            headlineContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    if (favourite) {
                                        Spacer(Modifier.width(6.dp))
                                        Icon(Icons.Rounded.Star, "On Home", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            },
                            supportingContent = {
                                Text(registry.areaOf(e.entityId)?.name ?: e.entityId, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            leadingContent = {
                                Icon(e.icon(settings?.entityIcons), null, tint = if (favourite) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                            },
                            trailingContent = { RadioButton(selected = e.entityId == current, onClick = null) },
                            // No fill for favourites: a filled row reads as already chosen.
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable(role = Role.RadioButton) {
                                    haptics.tick()
                                    vm.setQsTile(slot, e.entityId)
                                    onDismiss()
                                },
                        )
                    }
                }
                group("Favourites", favourites, favourite = true)
                group("Everything else", others, favourite = false)
            }
            Row(Modifier.align(Alignment.End).padding(vertical = 8.dp, horizontal = if (dialog) 8.dp else 0.dp)) {
                if (current != null) {
                    TextButton(onClick = { haptics.confirm(); vm.setQsTile(slot, null); onDismiss() }) { Text("Clear") }
                }
                if (dialog) {
                    Button(onClick = onDismiss, contentPadding = PaddingValues(horizontal = 16.dp)) { Text("Done") }
                } else {
                    TextButton(onClick = onDismiss) { Text("Done") }
                }
            }
        }
}
