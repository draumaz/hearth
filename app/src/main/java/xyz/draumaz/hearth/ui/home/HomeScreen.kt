package xyz.draumaz.hearth.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Window
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import xyz.draumaz.hearth.ha.ConnectionState
import xyz.draumaz.hearth.ha.EntityKind
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.ui.HearthViewModel
import xyz.draumaz.hearth.ui.components.EntityTile
import xyz.draumaz.hearth.ui.components.ExpressiveSprings
import xyz.draumaz.hearth.ui.components.GlassBottomSheet
import xyz.draumaz.hearth.ui.components.HearthMark
import xyz.draumaz.hearth.ui.components.IconPickerSheet
import xyz.draumaz.hearth.ui.components.LocalSheetAnchor
import xyz.draumaz.hearth.ui.components.formatNumber
import xyz.draumaz.hearth.ui.components.pressScale
import xyz.draumaz.hearth.ui.components.rememberHaptics
import xyz.draumaz.hearth.ui.controls.ControlPane
import xyz.draumaz.hearth.ui.nicknamed

private const val FavouritesKey = "favourites"
/** Between tiles, and between Home's rows: a little more than a list's, so Home breathes. */
private val TileGap = 14.dp

/**
 * "Good morning", "Good evening"…: a soft line over the tiles, turning over with the hour.
 * Deliberately quiet (no name, no date): it's there to make Home feel lived in, not to inform.
 */
@Composable
private fun Greeting(modifier: Modifier = Modifier) {
    var hour by remember { mutableIntStateOf(java.time.LocalTime.now().hour) }
    LaunchedEffect(Unit) {
        while (true) {
            val now = java.time.LocalTime.now()
            kotlinx.coroutines.delay(((60 - now.minute) * 60L - now.second) * 1000L)
            hour = java.time.LocalTime.now().hour
        }
    }
    val text = when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Good night"
    }
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}
private const val ControlsKey = "controls"

@Composable
fun HomeScreen(
    vm: HearthViewModel,
    gridState: LazyGridState,
    expandedCamera: String?,
    onExpandCamera: (String) -> Unit,
    onOpen: (String) -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp,
    topPadding: androidx.compose.ui.unit.Dp,
    showCameras: Boolean = true,
    selected: String? = null,
    roomy: Boolean = false,
    inlineControls: String? = null,
    onCloseControls: () -> Unit = {},
) {
    val entities by vm.entities.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val config by vm.config.collectAsStateWithLifecycle()
    val registry by vm.registry.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val tempUnit = config?.temperatureUnit ?: "°C"

    val phoneOrder = settings?.pinned.orEmpty()
    val pinned = if (roomy) expandedOrder(phoneOrder, settings?.expandedOrder.orEmpty()) else phoneOrder
    var editing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var pickingIconFor by remember { mutableStateOf<String?>(null) }
    if (adding) AddToHomeSheet(vm, onDismiss = { adding = false })
    pickingIconFor?.let { id ->
        entities[id]?.let { entity ->
            IconPickerSheet(
                entity = entity,
                currentGlyph = settings?.entityIcons?.get(id),
                onPick = { vm.setEntityIcon(id, it) },
                onDismiss = { pickingIconFor = null },
            )
        }
    }
    androidx.activity.compose.BackHandler(enabled = editing) { editing = false }
    // Everything taken off: nothing left to arrange.
    LaunchedEffect(pinned.isEmpty()) { if (pinned.isEmpty() && settings?.pinned != null) editing = false }
    var order by remember(roomy, pinned) { mutableStateOf(pinned) }

    val hasCameras = showCameras && rememberHomeCameras(vm).isNotEmpty()

    // The full-screen camera carries no background, so the page fades out from under it: only
    // the backdrop stays up behind the picture, the title and the dial. The grid fades back in
    // as the view morphs into its card.
    val pageFade by animateFloatAsState(if (expandedCamera == null) 1f else 0f, ExpressiveSprings.defaultEffects(), label = "camFade")

    // In a pane on a wide window the tiles get more room each, and the pane wider margins, so
    // a couple of favourites read as a cosy panel rather than a few chips in a big space.
    val side = if (roomy) 24.dp else 20.dp
    Box(Modifier.fillMaxSize()) {
    HomeBackdrop(gridState, entities["sun.sun"].takeIf { settings?.sunArc == true }, Modifier.matchParentSize())
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = if (roomy) 220.dp else 164.dp),
        state = gridState,
        contentPadding = PaddingValues(start = side, end = if (roomy) 12.dp else side, top = topPadding + if (roomy) 20.dp else 12.dp, bottom = bottomPadding + 28.dp),
        horizontalArrangement = Arrangement.spacedBy(TileGap),
        verticalArrangement = Arrangement.spacedBy(TileGap),
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = pageFade },
    ) {
        item(key = "chips", span = { GridItemSpan(maxLineSpan) }) {
            SummaryChips(
                entities, registry.hidden, tempUnit,
                location = config?.locationName, connection = connection, onRetry = vm::retry,
                onLightsOff = { haptics.toggle(false); vm.allLightsOff() },
            )
        }
        if (hasCameras) {
            item(key = "cameras", span = { GridItemSpan(maxLineSpan) }) {
                // Edge to edge on a phone; capped vertically so wide-aspect screens (like a
                // single-panel Duo) still leave comfortable room for the favourites above the nav
                // pill, and width-capped on very short landscape windows so it stays proportional.
                val window = LocalWindowInfo.current.containerSize
                val density = LocalDensity.current
                val maxCardHeight = with(density) { window.height.toDp() * 0.38f }
                val fits = maxCardHeight * 2.1f
                val wide = with(density) { window.width.toDp() } > fits
                val sheetAnchor = LocalSheetAnchor.current
                // Under the other items, so the card's glow spreads behind the chips above it
                // rather than over them.
                Box(Modifier.fillMaxWidth().zIndex(-1f), contentAlignment = Alignment.Center) {
                    HomeCameras(
                        vm, expandedCamera, onExpandCamera,
                        Modifier
                            .padding(vertical = 6.dp)
                            .then(if (wide) Modifier.widthIn(max = fits) else Modifier.bleed(side))
                            // Sheets rise to just under the card (see LocalSheetAnchor): where it
                            // rests, so only with Home at the top.
                            .onGloballyPositioned {
                                if (sheetAnchor != null && gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0) {
                                    sheetAnchor.value = it.boundsInWindow().bottom
                                }
                            },
                        maxCardHeight = maxCardHeight,
                    )
                }
            }
        }
        // No title over the tiles: they're simply what's pinned. Above them, set well apart from
        // the camera, a quiet greeting for the time of day with a wrench to arrange them; while
        // arranging, the same slot crossfades into the edit bar so the grid below never jumps.
        if (order.isNotEmpty()) {
            item(key = "homeHeader", span = { GridItemSpan(maxLineSpan) }) {
                AnimatedContent(
                    targetState = editing,
                    transitionSpec = { fadeIn(ExpressiveSprings.defaultEffects()) togetherWith fadeOut(ExpressiveSprings.fastEffects()) },
                    label = "homeHeader",
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp, start = 6.dp).animateItem(),
                ) { isEditing ->
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isEditing) {
                            Text(
                                "Tap for icon, drag to move, pull to resize",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            androidx.compose.material3.FilledTonalButton(
                                onClick = { haptics.tap(); editing = false },
                                shapes = androidx.compose.material3.ButtonDefaults.shapes(),
                            ) { Text("Done") }
                        } else {
                            Greeting(Modifier.weight(1f))
                            IconButton(
                                onClick = { haptics.tap(); editing = true },
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    Icons.Rounded.Build,
                                    contentDescription = "Arrange favourites",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!loaded && entities.isEmpty()) {
            item(key = "loading", span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(64.dp)) }
            }
        } else if (order.isEmpty() && settings?.pinned != null) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) { EmptyFavourites(onAdd = { haptics.tap(); adding = true }) }
        }

        if (order.isNotEmpty()) {
            item(key = FavouritesKey, span = { GridItemSpan(maxLineSpan) }) {
                FavouritesGrid(
                    order = order,
                    spans = if (roomy) settings?.expandedSpans.orEmpty() else settings?.tileSpans.orEmpty(),
                    editing = editing,
                    roomy = roomy,
                    onReorder = { next ->
                        order = next
                        if (roomy) vm.setExpandedOrder(next) else vm.setPinned(next)
                    },
                    onResize = { id, span -> vm.setTileSpan(id, span, roomy) },
                    onRemove = { id -> order = order - id; vm.setPinned(phoneOrder - id) },
                    removeLabel = { id -> "Remove ${entities[id]?.name ?: id}" },
                    onTapTile = { id -> if (entities[id] != null) pickingIconFor = id },
                    addTile = { modifier ->
                        val interaction = remember { MutableInteractionSource() }
                        Surface(
                            onClick = { haptics.tap(); adding = true },
                            modifier = modifier.pressScale(interaction),
                            shape = CircleShape, // a pill, like the tiles
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            interactionSource = interaction,
                        ) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                                Icon(Icons.Rounded.Add, null)
                                Spacer(Modifier.width(8.dp))
                                Text("Add devices", style = MaterialTheme.typography.titleSmallEmphasized)
                            }
                        }
                    },
                ) { id, layout, modifier ->
                    EntityTile(
                        entityId = id,
                        entity = entities[id],
                        tempUnit = tempUnit,
                        onTap = vm::tap,
                        onOpen = { onOpen(it.entityId) },
                        onScrub = { e, v, final -> if (e.kind == EntityKind.Fan) vm.setFanSpeed(e, v, final) else vm.setBrightness(e, v, final) },
                        editing = editing,
                        selected = id == selected,
                        minHeight = if (roomy) 96.dp else 92.dp,
                        roomy = roomy,
                        liveLevel = vm.dragLevels[id],
                        layout = layout,
                        customGlyph = settings?.entityIcons?.get(id),
                        modifier = modifier,
                    )
                }
            }
        }
        inlineControls?.let { id ->
            item(key = ControlsKey, span = { GridItemSpan(maxLineSpan) }) {
                AnimatedContent(
                    id,
                    transitionSpec = { fadeIn(ExpressiveSprings.defaultEffects()) togetherWith fadeOut(ExpressiveSprings.fastEffects()) },
                    label = "inlineControls",
                    modifier = Modifier.padding(top = 8.dp).animateItem(),
                ) { ControlPane(it, vm, onCloseControls, inline = true) }
            }
        }
    }
    }

    // A tap's controls open under the favourites: scroll the card into view, but no further
    // than keeps the tapped tile on screen above it, so it's clear what the controls are for.
    val density = LocalDensity.current
    LaunchedEffect(inlineControls) {
        if (inlineControls == null) return@LaunchedEffect
        kotlinx.coroutines.delay(120)
        val info = gridState.layoutInfo
        val card = info.visibleItemsInfo.firstOrNull { it.key == ControlsKey }
        // The favourites' top, so at least their first row stays in view above the card.
        val tile = info.visibleItemsInfo.firstOrNull { it.key == FavouritesKey }
        val end = info.viewportEndOffset - info.afterContentPadding
        val margin = with(density) { 24.dp.toPx() }
        when {
            card == null -> gridState.animateScrollToItem(info.totalItemsCount - 1)
            card.offset.y + card.size.height > end -> {
                val keepTile = (tile?.offset?.y ?: card.offset.y).toFloat() - info.viewportStartOffset - margin
                val by = (card.offset.y + card.size.height - end).toFloat().coerceAtMost(keepTile)
                if (by > 0f) gridState.animateScrollBy(by)
            }
        }
    }
}

/** The cameras on Home (chosen in Settings, or all of them), under their nicknames. */
@Composable
fun rememberHomeCameras(vm: HearthViewModel): List<xyz.draumaz.hearth.ha.EntityState> {
    val entities by vm.entities.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val registry by vm.registry.collectAsStateWithLifecycle()
    return remember(entities.keys, settings?.cameras, registry.hidden) {
        val chosen = settings?.cameras
        if (chosen != null) chosen.mapNotNull { entities[it] }
        else entities.values.filter { it.domain == "camera" && it.entityId !in registry.hidden }.sortedBy { it.name }
    }.let { list -> list.map { (entities[it.entityId] ?: it).nicknamed(settings) } }
}

/**
 * Home's camera card with its long-press menu: in the grid on a phone, or filling the pane
 * beside the favourites on a wide window.
 */
@Composable
fun HomeCameras(
    vm: HearthViewModel,
    expandedCamera: String?,
    onExpandCamera: (String) -> Unit,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
    maxCardHeight: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp.Unspecified,
) {
    val entities by vm.entities.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val registry by vm.registry.collectAsStateWithLifecycle()
    val cameras = rememberHomeCameras(vm)
    // The camera a long press asked about (show only it, or hide it).
    var cameraMenu by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<String?>(null) }

    if (cameras.isNotEmpty()) {
        CameraHero(
            cameras = cameras,
            vm = vm,
            refreshSec = settings?.cameraRefreshSec ?: 3,
            expandedId = expandedCamera,
            onExpand = onExpandCamera,
            onLongPress = { cameraMenu = it },
            modifier = modifier,
            fill = fill,
            maxCardHeight = maxCardHeight,
        )
    }

    cameraMenu?.let { id ->
        entities[id]?.let { cam ->
            val allIds = entities.values.filter { it.domain == "camera" && it.entityId !in registry.hidden }.map { it.entityId }
            CameraMenu(
                camera = cam.nicknamed(settings),
                showingOnlyThis = settings?.cameras == listOf(id),
                onOnly = { vm.setCameras(listOf(id)) },
                onHide = { vm.setCameras((settings?.cameras ?: allIds) - id) },
                onShowAll = { vm.setCameras(null) },
                onFullScreen = { onExpandCamera(id) },
                onRename = { renaming = id },
                onDismiss = { cameraMenu = null },
            )
        }
    }
    renaming?.let { id ->
        entities[id]?.let { cam ->
            RenameCameraDialog(
                original = cam.name,
                current = settings?.cameraNames?.get(id),
                onRename = { vm.setCameraName(id, it) },
                onDismiss = { renaming = null },
            )
        }
    }
}

/** Widens the content by [horizontal] on both sides, past the grid's padding to the screen edge. */
private fun Modifier.bleed(horizontal: androidx.compose.ui.unit.Dp) = layout { measurable, constraints ->
    val extra = horizontal.roundToPx() * 2
    val width = constraints.maxWidth + extra
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}

/**
 * A long-pressed camera's options. Several camera entities are often one physical camera
 * (main and sub streams, or one per NVR channel), so "show only this one" is a single tap.
 */
@Composable
private fun CameraMenu(
    camera: EntityState,
    showingOnlyThis: Boolean,
    onOnly: () -> Unit,
    onHide: () -> Unit,
    onShowAll: () -> Unit,
    onFullScreen: () -> Unit,
    onRename: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberHaptics()
    GlassBottomSheet(onDismissRequest = onDismiss) {
        // The pickers' insets, so every sheet's title and rows line up; scrolls on a short window.
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text(
                camera.name,
                style = MaterialTheme.typography.titleLargeEmphasized,
                modifier = Modifier.padding(horizontal = 8.dp).padding(bottom = 12.dp),
            )
            @Composable
            fun option(icon: ImageVector, text: String, action: () -> Unit) {
                androidx.compose.material3.ListItem(
                    headlineContent = { Text(text) },
                    leadingContent = { Icon(icon, null) },
                    colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { haptics.confirm(); action(); onDismiss() },
                )
            }
            option(Icons.Rounded.Fullscreen, "Open full screen", onFullScreen)
            option(Icons.Rounded.Edit, "Rename", onRename)
            if (showingOnlyThis) {
                option(Icons.Rounded.Videocam, "Show all cameras", onShowAll)
            } else {
                option(Icons.Rounded.PushPin, "Show only this camera", onOnly)
                option(Icons.Rounded.VisibilityOff, "Hide from Home", onHide)
            }
        }
    }
}

/** A nickname for a camera, shown on Home in place of Home Assistant's name. Blank resets it. */
@Composable
private fun RenameCameraDialog(original: String, current: String?, onRename: (String?) -> Unit, onDismiss: () -> Unit) {
    val haptics = rememberHaptics()
    var text by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(current ?: "", androidx.compose.ui.text.TextRange((current ?: "").length))) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val save = { haptics.confirm(); onRename(text.text.trim().ifEmpty { null }); onDismiss() }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename camera") },
        text = {
            androidx.compose.material3.OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("Name on Home") },
                placeholder = { Text(original, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingText = { Text("Leave empty to use “$original”.") },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Words,
                    imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { save() }),
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = save) { Text("Save") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * The home's name as the row's first chip, with a status light: a green dot when connected, a
 * busy indicator while connecting, a cloud when offline. What the link is doing shows in words
 * for a moment, then folds away, so the chip only speaks up when something's wrong. Tapping it
 * while offline retries.
 *
 * Dropping out and coming straight back (switching apps, a network hand-over) is routine, and
 * the repository reconnects on its own: once connected this run, a blip shows only as the
 * spinner, no words and no red, unless it hasn't come back within [OfflineGraceMs].
 */
@Composable
private fun PlaceChip(location: String, actual: ConnectionState, onRetry: () -> Unit, inset: Dp, showConnected: Boolean) {
    var everConnected by remember { mutableStateOf(false) }
    var longOffline by remember { mutableStateOf(false) }
    val blip = actual is ConnectionState.Connecting || (actual is ConnectionState.Failed && !actual.authFailed)
    LaunchedEffect(blip) {
        longOffline = false
        if (blip) { delay(OfflineGraceMs); longOffline = true }
    }
    if (actual == ConnectionState.Connected) everConnected = true
    val reconnecting = everConnected && blip && !longOffline
    val state = if (reconnecting) ConnectionState.Connecting else actual

    var quiet by remember { mutableStateOf(false) }
    LaunchedEffect(state, reconnecting) {
        // A quiet reconnect stays quiet when it lands, too: no "Connected" for a blip.
        if (reconnecting || (state == ConnectionState.Connected && quiet)) { quiet = true; return@LaunchedEffect }
        quiet = false
        if (state == ConnectionState.Connected) { delay(1800); quiet = true }
    }
    val scheme = MaterialTheme.colorScheme
    val failed = state is ConnectionState.Failed
    Surface(
        onClick = onRetry,
        enabled = failed,
        shape = CircleShape,
        color = if (failed) scheme.errorContainer else scheme.surfaceContainerHigh,
        contentColor = if (failed) scheme.onErrorContainer else scheme.onSurface,
    ) {
        ChipBody(inset) {
            Box(Modifier.size(ChipIconSize), contentAlignment = Alignment.Center) {
                when (state) {
                    ConnectionState.Connecting -> LoadingIndicator(Modifier.size(ChipIconSize), color = LocalContentColor.current)
                    is ConnectionState.Failed -> Icon(Icons.Rounded.CloudOff, null, Modifier.size(ChipIconSize))
                    else -> Box(
                        Modifier.size(10.dp).background(
                            if (state == ConnectionState.Connected) Color(0xFF4CAF50) else scheme.outline,
                            CircleShape,
                        )
                    )
                }
            }
            FlowRow {
                Text(location, style = MaterialTheme.typography.labelLarge)
                AnimatedVisibility(
                    visible = !quiet && (state != ConnectionState.Connected || showConnected),
                    // Anchored at the start, so the words fold away behind the name, not over it.
                    enter = expandHorizontally(ExpressiveSprings.defaultSpatial(), expandFrom = Alignment.Start) + fadeIn(),
                    exit = shrinkHorizontally(ExpressiveSprings.defaultSpatial(), shrinkTowards = Alignment.Start) + fadeOut(ExpressiveSprings.fastEffects()),
                ) {
                    AnimatedContent(
                        when (state) {
                            ConnectionState.Connected -> "Connected"
                            ConnectionState.Connecting -> "Connecting"
                            ConnectionState.Idle -> "Paused"
                            is ConnectionState.Failed -> if (state.authFailed) "Token rejected" else "Offline · tap to retry"
                        },
                        transitionSpec = { fadeIn(ExpressiveSprings.defaultEffects()) togetherWith fadeOut(ExpressiveSprings.fastEffects()) },
                        label = "connText",
                    ) {
                        Text(
                            " · $it",
                            style = MaterialTheme.typography.labelLarge,
                            color = LocalContentColor.current.copy(alpha = 0.7f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChipBody(inset: Dp, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        Modifier.heightIn(min = 36.dp).padding(horizontal = inset, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(ChipGap),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** How long a dropped connection may take to come back before the chip calls it offline. */
private const val OfflineGraceMs = 12_000L
private val ChipIconSize = 18.dp

private val ChipGap = 6.dp

private class Chip(val key: String, val icon: ImageVector, val text: String, val alert: Boolean = false, val onClick: (() -> Unit)? = null)

@Composable
private fun SummaryChips(
    entities: Map<String, EntityState>,
    hidden: Set<String>,
    tempUnit: String,
    location: String?,
    connection: ConnectionState,
    onRetry: () -> Unit,
    onLightsOff: () -> Unit,
) {
    val chips = remember(entities, hidden, tempUnit) {
        val visible = entities.values.filter { it.entityId !in hidden }
        buildList {
            val lights = visible.count { it.domain == "light" && it.state == "on" }
            if (lights > 0) add(Chip("lights", Icons.Rounded.Lightbulb, "$lights light${if (lights == 1) "" else "s"} on", onClick = onLightsOff))
            val unlocked = visible.count { it.domain == "lock" && it.state == "unlocked" }
            if (unlocked > 0) add(Chip("locks", Icons.Rounded.LockOpen, "$unlocked unlocked", alert = true))
            val open = visible.count { it.domain == "cover" && it.state == "open" }
            if (open > 0) add(Chip("covers", Icons.Rounded.Window, "$open open"))
            visible.firstOrNull { it.domain == "climate" && it.currentTemperature != null }?.let {
                add(Chip("climate", Icons.Rounded.Thermostat, "${formatNumber(it.currentTemperature!!)}$tempUnit inside"))
            }
        }
    }
    val name = location ?: "Home"
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        // Measure the longest prefix that fits at the current font scale. Share
        // its spare width between the chips, then let FlowRow wrap the rest.
        fun width(text: String) = measurer.measure(text, style, softWrap = false).size.width
        val widths = listOf(width(name)) + chips.map { width(it.text) }
        val (inset, showConnected) = with(LocalDensity.current) {
            val gap = ChipGap.roundToPx()
            val minimum = 6.dp.roundToPx()
            val maximum = 14.dp.roundToPx()
            // Each chip has an icon gap and, except for the last, a trailing gap.
            var remaining = constraints.maxWidth + gap
            var padding = maximum
            for ((index, label) in widths.withIndex()) {
                remaining -= label + ChipIconSize.roundToPx() + 2 * gap
                val fit = remaining / (2 * (index + 1))
                if (fit < minimum) break
                padding = minOf(fit, maximum)
            }
            val spare = remaining - 2 * padding * widths.size
            padding.toDp() to (spare >= width(" · Connected"))
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(ChipGap),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            PlaceChip(name, connection, onRetry, inset, showConnected)
            chips.forEach { chip ->
                key(chip.key) {
                    val interaction = remember { MutableInteractionSource() }
                    val scheme = MaterialTheme.colorScheme
                    Surface(
                        onClick = { chip.onClick?.invoke() },
                        enabled = chip.onClick != null,
                        shape = CircleShape,
                        color = if (chip.alert) scheme.errorContainer else scheme.surfaceContainerHigh,
                        contentColor = if (chip.alert) scheme.onErrorContainer else scheme.onSurface,
                        interactionSource = interaction,
                        modifier = Modifier.pressScale(interaction, 0.9f),
                    ) {
                        ChipBody(inset) {
                            Icon(chip.icon, null, Modifier.size(ChipIconSize))
                            AnimatedContent(chip.text, transitionSpec = { fadeIn(ExpressiveSprings.defaultEffects()) togetherWith fadeOut(ExpressiveSprings.fastEffects()) }, label = "chip") {
                                Text(it, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyFavourites(onAdd: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        HearthMark(Icons.Rounded.Home, size = 120.dp)
        Spacer(Modifier.height(20.dp))
        Text("Nothing pinned yet", style = MaterialTheme.typography.titleLargeEmphasized)
        Spacer(Modifier.height(6.dp))
        Text(
            "Add the devices you use most to keep them here.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 32.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        androidx.compose.material3.FilledTonalButton(onClick = onAdd, shapes = androidx.compose.material3.ButtonDefaults.shapes()) { Text("Add devices") }
    }
}
