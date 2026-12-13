package xyz.draumaz.hearth.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.draumaz.hearth.ha.EntityKind
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.ui.HearthViewModel
import xyz.draumaz.hearth.ui.components.ExpressiveSprings
import xyz.draumaz.hearth.ui.components.GlassBottomSheet
import xyz.draumaz.hearth.ui.components.icon
import xyz.draumaz.hearth.ui.components.rememberHaptics
import xyz.draumaz.hearth.ui.devices.SensorDomains
import xyz.draumaz.hearth.ui.devices.TypeGroup

/**
 * Picks what Home's favourites show, without leaving Home: every device by type (cameras aside,
 * which have the camera card), with search. A row's button adds it to the end of the favourites
 * at once, or takes it off again; the sheet stays up, so several can go on in one visit, and the
 * tiles appear behind it as they're added.
 */
@Composable
fun AddToHomeSheet(vm: HearthViewModel, onDismiss: () -> Unit) {
    val haptics = rememberHaptics()
    val entities by vm.entities.collectAsStateWithLifecycle()
    val registry by vm.registry.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val pinned = settings?.pinned.orEmpty()
    var query by remember { mutableStateOf("") }

    // Only which entities exist and where matters to the list, not their states.
    val ids = entities.keys
    val sections = remember(ids, registry, query) {
        val q = query.trim().lowercase()
        val roomOrder = registry.areas.withIndex().associate { (i, a) -> a.id to i }
        val candidates = entities.values.filter { e ->
            e.entityId !in registry.hidden && e.kind != EntityKind.Camera &&
                (e.kind != EntityKind.Sensor || e.domain in SensorDomains) &&
                (q.isEmpty() || e.name.lowercase().contains(q) || e.entityId.contains(q) ||
                    registry.areaOf(e.entityId)?.name?.lowercase()?.contains(q) == true)
        }
        val byGroup = candidates.groupBy { TypeGroup.of(it.kind) }
        TypeGroup.entries.mapNotNull { g ->
            byGroup[g]?.sortedWith(
                compareBy<EntityState>({ roomOrder[registry.entityArea[it.entityId]] ?: Int.MAX_VALUE }, { it.name.lowercase() }),
            )?.let { g.label to it }
        }
    }

    GlassBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).navigationBarsPadding()) {
            Text("Add to Home", style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.padding(horizontal = 8.dp))
            Text(
                "${pinned.size} on Home",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                placeholder = { Text("Search devices or rooms") },
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            )
            LazyColumn(Modifier.weight(1f)) {
                if (sections.isEmpty()) {
                    item(key = "none") {
                        Text(
                            if (query.isBlank()) "No devices yet" else "Nothing matches “${query.trim()}”",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
                sections.forEach { (title, list) ->
                    item(key = "header/$title") {
                        Text(
                            title,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 6.dp),
                        )
                    }
                    items(list, key = { it.entityId }) { e ->
                        val onHome = e.entityId in pinned
                        val toggle: () -> Unit = {
                            if (onHome) {
                                haptics.toggle(false)
                                vm.setPinned(pinned - e.entityId)
                            } else {
                                haptics.toggle(true)
                                vm.setPinned(pinned + e.entityId)
                            }
                        }
                        ListItem(
                            headlineContent = { Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = {
                                Text(registry.areaOf(e.entityId)?.name ?: e.entityId, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            leadingContent = {
                                Icon(e.icon(settings?.entityIcons), null, tint = if (onHome) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            },
                            trailingContent = {
                                // Plus to add; once on Home, a filled check (tap again to take it off).
                                AnimatedContent(
                                    onHome,
                                    transitionSpec = {
                                        (scaleIn(ExpressiveSprings.bouncy(), 0.6f) + fadeIn()) togetherWith
                                            (scaleOut(ExpressiveSprings.fastSpatial(), 0.6f) + fadeOut())
                                    },
                                    label = "addToHome",
                                ) { on ->
                                    if (on) {
                                        FilledIconButton(onClick = toggle, shapes = IconButtonDefaults.shapes()) {
                                            Icon(Icons.Rounded.Check, "Remove ${e.name} from Home")
                                        }
                                    } else {
                                        FilledTonalIconButton(onClick = toggle, shapes = IconButtonDefaults.shapes()) {
                                            Icon(Icons.Rounded.Add, "Add ${e.name} to Home")
                                        }
                                    }
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable(role = Role.Checkbox, onClick = toggle),
                        )
                    }
                }
            }
            Row(Modifier.align(Alignment.End).padding(vertical = 8.dp)) {
                TextButton(onClick = onDismiss) { Text("Done") }
            }
        }
    }
}
