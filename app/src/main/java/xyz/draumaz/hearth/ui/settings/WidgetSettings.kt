package xyz.draumaz.hearth.ui.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import xyz.draumaz.hearth.data.Settings
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.ui.HearthViewModel
import xyz.draumaz.hearth.ui.components.icon
import xyz.draumaz.hearth.ui.components.rememberHaptics
import xyz.draumaz.hearth.ui.nicknamed
import xyz.draumaz.hearth.watch.watchable
import xyz.draumaz.hearth.widgets.CameraWidget
import xyz.draumaz.hearth.widgets.ControlsWidget
import xyz.draumaz.hearth.widgets.WidgetButtonsMax
import xyz.draumaz.hearth.widgets.widgetCameraId
import xyz.draumaz.hearth.widgets.widgetEntityIds

/**
 * The home screen widgets, the phone's versions of the watch's tiles: which buttons the controls
 * widget shows and which camera the camera widget does, each with a way to put it on the home
 * screen where the launcher allows apps to offer one.
 */
fun LazyListScope.widgetSection(vm: HearthViewModel, s: Settings, entities: Map<String, EntityState>, hidden: Set<String>) {
    item { SectionTitle("Home screen") }
    item(key = "widgetButtons") { WidgetButtonsCard(vm, s, entities, hidden) }
    item(key = "widgetCamera") { WidgetCameraCard(vm, s, entities, hidden) }
}

@Composable
private fun WidgetButtonsCard(vm: HearthViewModel, s: Settings, entities: Map<String, EntityState>, hidden: Set<String>) {
    val haptics = rememberHaptics()
    val context = LocalContext.current
    var picking by remember { mutableStateOf(false) }
    val ids = widgetEntityIds(s)
    Card {
        Text("Controls widget", style = MaterialTheme.typography.titleMediumEmphasized)
        Text(
            if (s.widgetEntities == null) "Your first favourites, until you choose" else "Up to $WidgetButtonsMax buttons, in this order",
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
                IconButton(onClick = { haptics.tick(); vm.setWidgetEntities(ids - id) }) {
                    Icon(Icons.Rounded.Close, "Remove ${e?.name ?: id} from the widget")
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { haptics.tap(); picking = true }) { Text("Choose") }
            if (s.widgetEntities != null) {
                TextButton(onClick = { haptics.confirm(); vm.setWidgetEntities(null) }) { Text("Use favourites") }
            }
            if (canPin(context)) {
                TextButton(onClick = { haptics.tap(); pin(context, ControlsWidget::class.java) }) { Text("Add to home screen") }
            }
        }
    }
    if (picking) {
        EntityOrderPicker(
            title = "Widget buttons",
            entities = entities.values.filter { watchable(it.entityId) && it.entityId !in hidden },
            selected = ids,
            customIcons = s.entityIcons,
            onChange = { vm.setWidgetEntities(it) },
            onDismiss = { picking = false },
        )
    }
}

@Composable
private fun WidgetCameraCard(vm: HearthViewModel, s: Settings, entities: Map<String, EntityState>, hidden: Set<String>) {
    val haptics = rememberHaptics()
    val context = LocalContext.current
    val cameras = remember(entities.keys, hidden) {
        entities.values.filter { it.domain == "camera" && it.entityId !in hidden }.sortedBy { it.name }
    }
    if (cameras.isEmpty()) return
    val current = widgetCameraId(s, entities)
    Card {
        Text("Camera widget", style = MaterialTheme.typography.titleMediumEmphasized)
        Spacer(Modifier.height(4.dp))
        cameras.forEach { cam ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(role = Role.RadioButton) { haptics.tick(); vm.setWidgetCamera(cam.entityId) }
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
        Text(
            "Refreshes when you tap Refresh, every half hour, and when Hearth connects. Tap the picture for live.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp),
        )
        if (canPin(context)) {
            TextButton(onClick = { haptics.tap(); pin(context, CameraWidget::class.java) }) { Text("Add to home screen") }
        }
    }
}

private fun canPin(context: Context) = AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

/** Asks the launcher to place the widget; it shows its own confirmation. */
private fun pin(context: Context, provider: Class<*>) {
    AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, provider), null, null)
}
