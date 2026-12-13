package xyz.draumaz.hearth.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import xyz.draumaz.hearth.ha.EntityState

/**
 * Picks a custom icon glyph for [entity] in a glass bottom sheet (opened from Home's edit mode).
 * Choosing a glyph applies it immediately and closes the sheet; "Default" clears the override.
 */
@Composable
fun IconPickerSheet(
    entity: EntityState,
    currentGlyph: String?,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    GlassBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Choose icon", style = MaterialTheme.typography.titleLargeEmphasized)
                    Text(
                        entity.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (currentGlyph != null) {
                    TextButton(onClick = { onPick(null); onDismiss() }) { Text("Reset") }
                }
            }
            Spacer(Modifier.height(8.dp))
            IconPickerGrid(
                defaultIcon = entity.defaultIcon(),
                selectedKey = currentGlyph,
                onSelect = { key ->
                    onPick(key)
                    onDismiss()
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * Searchable grid of curated smart-home glyphs, with "Default" at the top. Used both in
 * [IconPickerSheet] and inline inside the entity control sheet.
 */
@Composable
fun IconPickerGrid(
    defaultIcon: ImageVector,
    selectedKey: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    val sections = remember(query) {
        val q = query.trim()
        val matching = if (q.isEmpty()) EntityGlyphs else EntityGlyphs.filter {
            it.label.contains(q, ignoreCase = true) ||
                it.category.contains(q, ignoreCase = true) ||
                it.key.contains(q, ignoreCase = true)
        }
        matching.groupBy { it.category }.toList()
    }

    Column(modifier) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = if (query.isNotEmpty()) {
                { IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear") } }
            } else null,
            placeholder = { Text("Search icons") },
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        )
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 72.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f),
        ) {
            if (query.isBlank()) {
                item(key = "default") {
                    GlyphCell(
                        icon = defaultIcon,
                        label = "Default",
                        selected = selectedKey == null,
                        onClick = { onSelect(null) },
                    )
                }
            }
            sections.forEach { (category, glyphs) ->
                item(key = "header/$category", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        category,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 6.dp, top = 6.dp),
                    )
                }
                items(glyphs, key = { it.key }) { glyph ->
                    GlyphCell(
                        icon = glyph.icon,
                        label = glyph.label,
                        selected = selectedKey == glyph.key,
                        onClick = { onSelect(glyph.key) },
                    )
                }
            }
        }
    }
}

@Composable
private fun GlyphCell(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh,
        ExpressiveSprings.defaultEffects(),
        label = "glyphBg",
    )
    val content by animateColorAsState(
        if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        ExpressiveSprings.defaultEffects(),
        label = "glyphFg",
    )
    val morph by animateFloatAsState(if (selected) 1f else 0f, ExpressiveSprings.bouncy(), label = "glyphMorph")
    val turn by animateFloatAsState(if (selected) 45f else 0f, ExpressiveSprings.jelly(), label = "glyphTurn")
    val shapes = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val interaction = remember { MutableInteractionSource() }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .semantics(mergeDescendants = true) {
                this.selected = selected
                contentDescription = label
            }
            .pressScale(interaction, 0.9f)
            .clickable(interaction, indication = null, role = Role.RadioButton) {
                haptics.confirm()
                onClick()
            },
    ) {
        Box(
            Modifier
                .size(52.dp)
                .morphBackground({ container }, { shapes }, { morph }, { turn }),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = content, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) scheme.primary else scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
