package xyz.draumaz.hearth.ui.devices

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.draumaz.hearth.ha.EntityKind
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.ui.HearthViewModel
import xyz.draumaz.hearth.ui.components.EntityTile
import xyz.draumaz.hearth.ui.components.ExpressiveSprings
import xyz.draumaz.hearth.ui.components.rememberHaptics

private enum class Filter(val label: String, val matches: (EntityState) -> Boolean) {
    Controls("Controls", { it.kind != EntityKind.Sensor && it.kind != EntityKind.Camera }),
    Lights("Lights", { it.kind == EntityKind.Light }),
    Switches("Switches", { it.kind == EntityKind.Toggle || it.kind == EntityKind.Fan }),
    Climate("Climate", { it.kind == EntityKind.Climate }),
    Covers("Covers", { it.kind == EntityKind.Cover }),
    Locks("Locks", { it.kind == EntityKind.Lock }),
    Media("Media", { it.kind == EntityKind.Media }),
    Scenes("Scenes", { it.kind == EntityKind.Activate }),
    Cameras("Cameras", { it.kind == EntityKind.Camera }),
    Sensors("Sensors", { it.kind == EntityKind.Sensor && it.domain in SensorDomains }),
}

/** The sections of the by-type view, in the order they're listed. */
internal enum class TypeGroup(val label: String) {
    Lights("Lights"), Switches("Switches"), Fans("Fans"), Climate("Climate"), Covers("Covers"),
    Locks("Locks"), Media("Media"), Scenes("Scenes & scripts"), Cameras("Cameras"), Sensors("Sensors");

    companion object {
        fun of(kind: EntityKind) = when (kind) {
            EntityKind.Light -> Lights
            EntityKind.Toggle -> Switches
            EntityKind.Fan -> Fans
            EntityKind.Climate -> Climate
            EntityKind.Cover -> Covers
            EntityKind.Lock -> Locks
            EntityKind.Media -> Media
            EntityKind.Activate -> Scenes
            EntityKind.Camera -> Cameras
            EntityKind.Sensor -> Sensors
        }
    }
}

/**
 * How headers and tiles move as a section folds or unfolds: one spring for both, so everything
 * below slides as a piece. A hint of overshoot for the kinetic feel, settling in well under half
 * a second (the bouncy spring kept wobbling long after the fold, out of step with the headers).
 */
private fun SectionMotion() = ExpressiveSprings.defaultSpatial(IntOffset.VisibilityThreshold)

internal val SensorDomains = setOf("sensor", "binary_sensor", "weather", "person", "device_tracker", "sun", "alarm_control_panel", "vacuum")

/**
 * Every device, the same tiles as Home, grouped by type (lights together, locks together) or
 * room by room. Search and filters narrow it down.
 */
@Composable
fun DevicesScreen(
    vm: HearthViewModel,
    gridState: LazyGridState,
    onOpen: (String) -> Unit,
    onCamera: (String) -> Unit,
    topPadding: Dp,
    bottomPadding: Dp,
    selected: String? = null,
    cameraOpen: Boolean = false,
) {
    val entities by vm.entities.collectAsStateWithLifecycle()
    val registry by vm.registry.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val config by vm.config.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(Filter.Controls) }
    val haptics = rememberHaptics()
    val tempUnit = config?.temperatureUnit ?: "°C"
    val pinned = settings?.pinned.orEmpty().toSet()
    val byType = settings?.devicesByType ?: true
    val collapsedSections = settings?.collapsedSections.orEmpty()

    // Grouping only depends on which entities exist and where, not their states, so it
    // isn't redone on every state change.
    // The full-screen camera carries no background: the list fades out from under it, as on
    // Home, and back in as the view morphs away.
    val pageFade by animateFloatAsState(if (!cameraOpen) 1f else 0f, ExpressiveSprings.defaultEffects(), label = "camFade")

    val ids = entities.keys
    val sections = remember(ids, registry, query, filter, byType) {
        val q = query.trim().lowercase()
        val visible = entities.values.filter { e ->
            e.entityId !in registry.hidden && filter.matches(e) &&
                (q.isEmpty() || e.name.lowercase().contains(q) || e.entityId.contains(q))
        }
        if (byType) {
            // Within a type, keep each room's devices together, in the registry's room order.
            val roomOrder = registry.areas.withIndex().associate { (i, a) -> a.id to i }
            val byGroup = visible.groupBy { TypeGroup.of(it.kind) }
            return@remember TypeGroup.entries.mapNotNull { g ->
                byGroup[g]?.sortedWith(
                    compareBy<EntityState>({ roomOrder[registry.entityArea[it.entityId]] ?: Int.MAX_VALUE }, { it.name.lowercase() }),
                )?.let { g.label to it.map { e -> e.entityId } }
            }
        }
        val byArea = visible.groupBy { registry.entityArea[it.entityId] }
        val named = registry.areas.mapNotNull { area ->
            byArea[area.id]?.let { area.name to it.sortedBy { e -> e.name.lowercase() }.map { e -> e.entityId } }
        }
        val other = byArea[null]?.sortedBy { it.name.lowercase() }?.map { it.entityId }
        if (other.isNullOrEmpty()) named else named + ((if (named.isEmpty()) "All devices" else "Other") to other)
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 164.dp),
        state = gridState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPadding + 8.dp, bottom = bottomPadding + 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = pageFade },
    ) {
        item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.padding(start = 4.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Devices", style = MaterialTheme.typography.displaySmallEmphasized, modifier = Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                    ToggleButton(
                        checked = byType,
                        onCheckedChange = { if (it) { haptics.tick(); vm.setDevicesByType(true) } },
                        shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                    ) { Text("Types") }
                    ToggleButton(
                        checked = !byType,
                        onCheckedChange = { if (it) { haptics.tick(); vm.setDevicesByType(false) } },
                        shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                    ) { Text("Rooms") }
                }
            }
        }
        item(key = "search", span = { GridItemSpan(maxLineSpan) }) {
            TextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search devices") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    AnimatedVisibility(query.isNotEmpty(), enter = scaleIn(ExpressiveSprings.bouncy()) + fadeIn(), exit = scaleOut() + fadeOut()) {
                        IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear") }
                    }
                },
                singleLine = true,
                shape = CircleShape,
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item(key = "filters", span = { GridItemSpan(maxLineSpan) }) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
                items(Filter.entries, key = { it.name }) { f ->
                    FilterChip(
                        selected = filter == f,
                        onClick = { haptics.tick(); filter = f },
                        label = { Text(f.label) },
                        shape = CircleShape,
                    )
                }
            }
        }
        if (sections.isEmpty()) {
            item(key = "none", span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    Text(if (entities.isEmpty()) "Waiting for Home Assistant…" else "Nothing matches", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        sections.forEach { (room, roomIds) ->
            // Per view, so folding "Lights" by type leaves a room called Lights alone.
            val sectionKey = (if (byType) "type:" else "room:") + room
            val collapsed = sectionKey in collapsedSections
            item(key = "section:$room", span = { GridItemSpan(maxLineSpan) }) {
                val active = roomIds.count { entities[it]?.isActive == true }
                Row(Modifier.padding(start = 4.dp, top = 6.dp).animateItem(placementSpec = SectionMotion()), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
                        Text(room, style = MaterialTheme.typography.titleLargeEmphasized)
                        Spacer(Modifier.size(10.dp))
                        Text(
                            if (active > 0) "$active on" else "${roomIds.size}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 3.dp),
                        )
                    }
                    // Points down while open, turns to point sideways when folded away.
                    val turn by animateFloatAsState(if (collapsed) -90f else 0f, ExpressiveSprings.fastSpatial(), label = "sectionChevron")
                    IconButton(onClick = { haptics.tick(); vm.setSectionCollapsed(sectionKey, !collapsed) }) {
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            if (collapsed) "Expand $room" else "Collapse $room",
                            Modifier.graphicsLayer { rotationZ = turn },
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (!collapsed) items(roomIds, key = { "d:$room:$it" }) { id ->
                Box(Modifier.animateItem(placementSpec = SectionMotion())) {
                    EntityTile(
                        entityId = id,
                        entity = entities[id],
                        tempUnit = tempUnit,
                        onTap = { e -> e.kind != EntityKind.Camera && vm.tap(e) },
                        onOpen = { e -> if (e.kind == EntityKind.Camera) onCamera(e.entityId) else onOpen(e.entityId) },
                        onScrub = { e, v, final -> if (e.kind == EntityKind.Fan) vm.setFanSpeed(e, v, final) else vm.setBrightness(e, v, final) },
                        selected = id == selected,
                        liveLevel = vm.dragLevels[id],
                        customGlyph = settings?.entityIcons?.get(id),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    AnimatedVisibility(
                        visible = id in pinned,
                        enter = scaleIn(ExpressiveSprings.bouncy()) + fadeIn(),
                        exit = scaleOut(ExpressiveSprings.fastSpatial()) + fadeOut(),
                        modifier = Modifier.align(Alignment.TopEnd).padding(14.dp),
                    ) {
                        Icon(Icons.Rounded.Star, "On Home", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
