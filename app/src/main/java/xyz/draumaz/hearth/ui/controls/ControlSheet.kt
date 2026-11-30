package xyz.draumaz.hearth.ui.controls

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import xyz.draumaz.hearth.ha.EntityKind
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.ui.HearthViewModel
import xyz.draumaz.hearth.ui.components.BulbIcon
import xyz.draumaz.hearth.ui.components.ExpressiveSprings
import xyz.draumaz.hearth.ui.components.GlassBottomSheet
import xyz.draumaz.hearth.ui.components.formatNumber
import xyz.draumaz.hearth.ui.components.icon
import xyz.draumaz.hearth.ui.components.lockSwing
import xyz.draumaz.hearth.ui.components.morphBackground
import xyz.draumaz.hearth.ui.components.pressScale
import xyz.draumaz.hearth.ui.components.pretty
import xyz.draumaz.hearth.ui.components.rememberHaptics
import xyz.draumaz.hearth.ui.components.rememberLockSwing
import xyz.draumaz.hearth.ui.components.rememberSpin
import xyz.draumaz.hearth.ui.components.sensorValue
import xyz.draumaz.hearth.ui.components.stateLabel
import xyz.draumaz.hearth.ui.components.tileColors
import xyz.draumaz.hearth.ui.theme.HearthTheme

/**
 * Controls laid out to fit beside other content (Home's inline card on a wide window): shorter
 * sliders and toggles, a smaller readout, tighter spacing. The same controls, just less height.
 */
internal val LocalCompactControls = staticCompositionLocalOf { false }

/** About what the tallest full-size controls (a big toggle's, or a light's with warmth) need below the handle. */
private val FullControlsHeight = 440.dp

/**
 * A device's controls for [entityId] in a bottom sheet, following its live state while open.
 * On Android 17 QPR2 it's the nav pill's frosted glass: only what's under the sheet frosts
 * (see [SheetBackdrop]); the rest of the app stays sharp under the scrim.
 */
@Composable
fun ControlSheet(entityId: String, vm: HearthViewModel, onDismiss: () -> Unit) {
    GlassBottomSheet(onDismissRequest = onDismiss) {
        // Every sheet is the same height, so the controls sit centred in the room under the header,
        // laid out compactly (as in the inline pane) when the full-size ones wouldn't fit.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalCompactControls provides (maxHeight < FullControlsHeight)) {
                ControlContent(entityId, vm, Modifier.padding(bottom = 24.dp).windowInsetsPadding(WindowInsets.navigationBars), minHeight = maxHeight)
            }
        }
    }
}

/**
 * A device's controls on a card, for wide windows and unfolded foldables: filling the pane
 * beside the list, or [inline] in a list (Home's, under the favourites, so the camera stays up),
 * as tall as its content. A close button stands where the sheet would have its handle.
 */
@Composable
fun ControlPane(entityId: String, vm: HearthViewModel, onClose: () -> Unit, modifier: Modifier = Modifier, inline: Boolean = false) {
    val haptics = rememberHaptics()
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = if (inline) modifier.fillMaxWidth() else modifier.fillMaxSize(),
    ) {
        Box(contentAlignment = Alignment.TopCenter) {
            // Laid out for a phone's width: kept to about that, centred, on a wide pane.
            Box(Modifier.widthIn(max = 560.dp)) {
                CompositionLocalProvider(LocalCompactControls provides inline) {
                    ControlContent(entityId, vm, Modifier.padding(top = if (inline) 44.dp else 56.dp, bottom = if (inline) 20.dp else 24.dp), scroll = !inline)
                }
            }
            IconButton(onClick = { haptics.tap(); onClose() }, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Icon(Icons.Rounded.Close, "Close")
            }
        }
    }
}

@Composable
private fun ControlContent(
    entityId: String,
    vm: HearthViewModel,
    modifier: Modifier,
    scroll: Boolean = true,
    /** At least this tall, with the controls centred under the header; unspecified: as tall as they are. */
    minHeight: Dp = Dp.Unspecified,
) {
    val entities by vm.entities.collectAsStateWithLifecycle()
    val registry by vm.registry.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val config by vm.config.collectAsStateWithLifecycle()
    val entity = entities[entityId]
    val tempUnit = config?.temperatureUnit ?: "°C"
    // A light's level while its slider is held, so the header's bulb warms with the finger.
    var liveLevel by remember(entityId) { mutableStateOf<Float?>(null) }

    val centred = minHeight != Dp.Unspecified
    Column(
        Modifier
            .fillMaxWidth()
            // Inline in a list, the list scrolls it.
            .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .then(if (centred) Modifier.heightIn(min = minHeight) else Modifier)
            .padding(horizontal = 24.dp)
            .then(modifier),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = if (centred) HeaderThenControls else Arrangement.Top,
    ) {
        if (entity == null) {
            Text("This device isn't available right now.", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(32.dp))
            return@Column
        }
        SheetHeader(
            entity = entity,
            subtitle = listOfNotNull(registry.areaOf(entityId)?.name, entity.stateLabel(tempUnit)).joinToString(" · "),
            pinned = settings?.pinned?.contains(entityId) == true,
            onPin = { vm.togglePin(entityId) },
            level = liveLevel ?: if (entity.state == "on") entity.brightness ?: (if (entity.optimistic) 0f else 1f) else 0f,
        )
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(if (LocalCompactControls.current) 12.dp else 24.dp))
            if (entity.state == "unavailable") {
                Text("Home Assistant reports this device as unavailable.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else when (entity.kind) {
                EntityKind.Light -> LightControls(entity, vm, onLive = { liveLevel = it })
                EntityKind.Fan -> FanControls(entity, vm)
                EntityKind.Cover -> CoverControls(entity, vm)
                EntityKind.Lock -> LockControls(entity, vm)
                EntityKind.Climate -> ClimateControls(entity, vm, tempUnit)
                EntityKind.Media -> MediaControls(entity, vm)
                EntityKind.Toggle -> BigToggle(entity.state == "on", { vm.setOn(entity, it) }, entity.icon())
                EntityKind.Activate -> ActivateControls(entity, vm)
                EntityKind.Sensor, EntityKind.Camera -> SensorDetails(entity, tempUnit)
            }
        }
    }
}

/**
 * The header at the top, the controls in the room under it a little above its middle: exactly
 * centred they look low, the big readout's top being mostly air and the eye expecting a sheet's
 * weight to sit high.
 */
private val HeaderThenControls = object : Arrangement.Vertical {
    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        if (sizes.isEmpty()) return
        val free = (totalSize - sizes.sum()).coerceAtLeast(0)
        var y = 0
        sizes.forEachIndexed { i, h ->
            if (i == 1) y += (free * ControlsBias).roundToInt()
            outPositions[i] = y
            y += h
        }
    }
}

/** How far down the room under the header the controls sit: 0.5 would be centred. */
private const val ControlsBias = 0.38f

@Composable
private fun SheetHeader(entity: EntityState, subtitle: String, pinned: Boolean, onPin: () -> Unit, level: Float) {
    val colors = tileColors(entity, MaterialTheme.colorScheme, HearthTheme.dark)
    val badge by animateColorAsState(colors.badge, ExpressiveSprings.defaultEffects(), label = "hdrBadge")
    val onBadge by animateColorAsState(colors.onBadge, ExpressiveSprings.defaultEffects(), label = "hdrOnBadge")
    val morph by animateFloatAsState(if (entity.isActive) 1f else 0f, ExpressiveSprings.bouncy(), label = "hdrMorph")
    val shapes = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie12Sided) }
    val spin by rememberSpin(if (entity.kind == EntityKind.Fan) 90f + 540f * (entity.percentage ?: 0.5f) else 16f, running = entity.isActive)
    val haptics = rememberHaptics()
    val starSpin = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val bulb by animateFloatAsState(level, ExpressiveSprings.fastEffects(), label = "hdrBulb")
    val swing = rememberLockSwing(entity)

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).morphBackground({ badge }, { shapes }, { morph }, { spin }), contentAlignment = Alignment.Center) {
            when (entity.kind) {
                EntityKind.Light -> BulbIcon(entity.icon(), level = { bulb }, ink = onBadge, modifier = Modifier.size(28.dp))
                else -> Icon(entity.icon(), null, tint = onBadge, modifier = Modifier.size(28.dp).lockSwing(swing))
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(entity.name, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
            AnimatedContent(subtitle, transitionSpec = { fadeIn(ExpressiveSprings.defaultEffects()) togetherWith fadeOut(ExpressiveSprings.fastEffects()) }, label = "hdrSub") {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        IconButton(
            onClick = {
                haptics.toggle(!pinned)
                scope.launch { starSpin.animateTo(starSpin.value + if (pinned) -144f else 216f, ExpressiveSprings.jelly()) }
                onPin()
            },
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(
                if (pinned) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                contentDescription = if (pinned) "Remove from Home" else "Add to Home",
                tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { rotationZ = starSpin.value },
            )
        }
    }
}

/** Between the big readout and its slider, and the slider and the buttons under it. */
@Composable private fun sliderGapAbove() = if (LocalCompactControls.current) 12.dp else 28.dp
@Composable private fun sliderGapBelow() = if (LocalCompactControls.current) 16.dp else 32.dp

@Composable
private fun BigPercent(value: Float, on: Boolean) {
    RollingNumber(
        if (on) "${(value * 100).roundToInt()}%" else "Off",
        style = if (LocalCompactControls.current) MaterialTheme.typography.displaySmallEmphasized else MaterialTheme.typography.displayLargeEmphasized,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun LightControls(e: EntityState, vm: HearthViewModel, onLive: (Float?) -> Unit) {
    if (!e.supportsBrightness) {
        BigToggle(e.state == "on", { vm.setOn(e, it) }, e.icon(), fill = tileColors(e, MaterialTheme.colorScheme, HearthTheme.dark).badge)
        return
    }
    val on = e.state == "on"
    var live by remember { mutableStateOf<Float?>(null) }
    // As on the tile: a guessed "on" without a level yet doesn't flash 100%.
    val brightness = if (on) e.brightness ?: (if (e.optimistic) 0f else 1f) else 0f
    val shownValue = live ?: brightness
    val fill = e.rgb?.let { Color(0xFF000000 or it.toLong()) } ?: MaterialTheme.colorScheme.primary

    BigPercent(shownValue, shownValue > 0.004f)
    Spacer(Modifier.height(sliderGapAbove()))
    PillSlider(
        value = brightness,
        onValueChange = { v, final ->
            live = if (final) null else v
            onLive(live)
            vm.setBrightness(e, v, final)
        },
        fill = fill,
        track = MaterialTheme.colorScheme.surfaceContainerHighest,
        icon = e.icon(),
        iconTint = if (fill.luminanceSafe() > 0.5f) Color(0xFF1F1A17) else Color.White,
        bulb = true,
        description = "${e.name} brightness",
    )
    Spacer(Modifier.height(sliderGapBelow()))
    ScallopToggle(on, { vm.setOn(e, it) }, fill)

    if (e.supportsColorTemp) {
        Spacer(Modifier.height(24.dp))
        SectionLabel("Warmth")
        val span = (e.maxKelvin - e.minKelvin).coerceAtLeast(1)
        GradientSlider(
            value = ((e.colorTempKelvin ?: ((e.minKelvin + e.maxKelvin) / 2)) - e.minKelvin) / span.toFloat(),
            onValueChange = { v, final -> vm.setColorTemp(e, e.minKelvin + (v * span).roundToInt(), final) },
            brush = Brush.horizontalGradient(listOf(Color(0xFFFFA95C), Color(0xFFFFE3C2), Color(0xFFDDE8FF), Color(0xFFA8C8FF))),
            description = "${e.name} colour temperature",
        )
    }
    if (e.supportsColor) {
        Spacer(Modifier.height(24.dp))
        SectionLabel("Colour")
        Swatches(selected = e.rgb, onPick = { vm.setColor(e, it) })
    }
}

private fun Color.luminanceSafe() = 0.2126f * red + 0.7152f * green + 0.0722f * blue

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLargeEmphasized,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp, start = 4.dp),
    )
}

private val SwatchColors = listOf(0xFF6B3D, 0xFFB347, 0xFFE066, 0x7BE07B, 0x4FD6C8, 0x5AA9FF, 0x9C7BFF, 0xFF7BCB)

/** Colour presets; the chosen one turns from a circle into a cookie and spins round. */
@Composable
private fun Swatches(selected: Int?, onPick: (Int) -> Unit) {
    val haptics = rememberHaptics()
    val closest = selected?.let { sel -> SwatchColors.minByOrNull { colorDistance(it, sel) }?.takeIf { colorDistance(it, sel) < 9000 } }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SwatchColors.forEach { rgb ->
            val isSel = rgb == closest
            val morph by animateFloatAsState(if (isSel) 1f else 0f, ExpressiveSprings.bouncy(), label = "swatch")
            val turn by animateFloatAsState(if (isSel) 90f else 0f, ExpressiveSprings.jelly(), label = "swatchTurn")
            val shapes = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .size(52.dp)
                    .pressScale(interaction, 0.85f)
                    .clickable(interaction, indication = null, role = Role.RadioButton) { haptics.tap(); onPick(rgb) }
                    .morphBackground({ Color(0xFF000000 or rgb.toLong()) }, { shapes }, { morph }, { turn })
            )
        }
    }
}

private fun colorDistance(a: Int, b: Int): Int {
    val dr = (a shr 16 and 0xFF) - (b shr 16 and 0xFF)
    val dg = (a shr 8 and 0xFF) - (b shr 8 and 0xFF)
    val db = (a and 0xFF) - (b and 0xFF)
    return dr * dr + dg * dg + db * db
}

/**
 * On and off as one button: a plain circle when off, a scallop that turns into place when on,
 * in [fill] (a light's own colour). The press pops the icon, as on the big toggle.
 */
@Composable
private fun ScallopToggle(on: Boolean, onSet: (Boolean) -> Unit, fill: Color = MaterialTheme.colorScheme.primary) {
    val haptics = rememberHaptics()
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(if (on) fill else scheme.surfaceContainerHighest, ExpressiveSprings.defaultEffects(), label = "scallopC")
    val ink = if (fill.luminanceSafe() > 0.5f) Color(0xFF1F1A17) else Color.White
    val content by animateColorAsState(if (on) ink else scheme.onSurfaceVariant, ExpressiveSprings.defaultEffects(), label = "scallopF")
    val morph by animateFloatAsState(if (on) 1f else 0f, ExpressiveSprings.bouncy(), label = "scallopMorph")
    val turn by animateFloatAsState(if (on) 60f else 0f, ExpressiveSprings.jelly(), label = "scallopTurn")
    val shapes = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie12Sided) }
    val iconPop = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(if (LocalCompactControls.current) 64.dp else 80.dp)
            .pressScale(interaction, 0.88f)
            .toggleable(on, interaction, indication = null, role = Role.Switch) {
                haptics.power(it)
                scope.launch { iconPop.snapTo(0.6f); iconPop.animateTo(1f, ExpressiveSprings.jelly()) }
                onSet(it)
            }
            .semantics { contentDescription = if (on) "Turn off" else "Turn on" }
            .morphBackground({ container }, { shapes }, { morph }, { turn }),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.PowerSettingsNew,
            null,
            tint = content,
            modifier = Modifier.size(if (LocalCompactControls.current) 28.dp else 34.dp).graphicsLayer { scaleX = iconPop.value; scaleY = iconPop.value },
        )
    }
}

@Composable
private fun FanControls(e: EntityState, vm: HearthViewModel) {
    val on = e.state == "on"
    if (!e.supportsFanSpeed) {
        BigToggle(on, { vm.setOn(e, it) }, e.icon())
        return
    }
    var live by remember { mutableStateOf<Float?>(null) }
    val pct = if (on) e.percentage ?: 1f else 0f
    BigPercent(live ?: pct, (live ?: pct) > 0.004f)
    Spacer(Modifier.height(sliderGapAbove()))
    PillSlider(
        value = pct,
        onValueChange = { v, final -> live = if (final) null else v; vm.setFanSpeed(e, v, final) },
        fill = MaterialTheme.colorScheme.primary,
        track = MaterialTheme.colorScheme.surfaceContainerHighest,
        icon = e.icon(),
        iconTint = MaterialTheme.colorScheme.onPrimary,
        description = "${e.name} speed",
    )
    Spacer(Modifier.height(sliderGapBelow()))
    ScallopToggle(on, { vm.setOn(e, it) })
}

@Composable
private fun CoverControls(e: EntityState, vm: HearthViewModel) {
    val haptics = rememberHaptics()
    if (e.supportsPosition) {
        var live by remember { mutableStateOf<Float?>(null) }
        val pos = e.position ?: if (e.state == "open") 1f else 0f
        RollingNumber(
            when (val v = ((live ?: pos) * 100).roundToInt()) { 0 -> "Closed"; 100 -> "Open"; else -> "$v%" },
            style = MaterialTheme.typography.displayLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(sliderGapAbove()))
        PillSlider(
            value = pos,
            onValueChange = { v, final -> live = if (final) null else v; if (final) vm.setCoverPosition(e, v, true) },
            fill = MaterialTheme.colorScheme.primary,
            track = MaterialTheme.colorScheme.surfaceContainerHighest,
            icon = e.icon(),
            iconTint = MaterialTheme.colorScheme.onPrimary,
            description = "${e.name} position",
        )
        Spacer(Modifier.height(sliderGapBelow()))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FilledTonalIconButton(onClick = { haptics.tap(); vm.coverCommand(e, "open_cover") }, modifier = Modifier.size(64.dp), shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.KeyboardArrowUp, "Open", Modifier.size(32.dp))
        }
        if (e.supportsStop) {
            FilledTonalIconButton(onClick = { haptics.tap(); vm.coverCommand(e, "stop_cover") }, modifier = Modifier.size(64.dp), shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Stop, "Stop", Modifier.size(28.dp))
            }
        }
        FilledTonalIconButton(onClick = { haptics.tap(); vm.coverCommand(e, "close_cover") }, modifier = Modifier.size(64.dp), shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.KeyboardArrowDown, "Close", Modifier.size(32.dp))
        }
    }
}

/** One big lock: a cookie when locked, a circle when not, with a full turn on every change. */
@Composable
private fun LockControls(e: EntityState, vm: HearthViewModel) {
    val haptics = rememberHaptics()
    val locked = e.state == "locked" || e.state == "locking"
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(if (locked) scheme.primaryContainer else scheme.errorContainer, ExpressiveSprings.defaultEffects(), label = "lockC")
    val content by animateColorAsState(if (locked) scheme.onPrimaryContainer else scheme.onErrorContainer, ExpressiveSprings.defaultEffects(), label = "lockF")
    val morph by animateFloatAsState(if (locked) 1f else 0f, ExpressiveSprings.bouncy(), label = "lockMorph")
    val turn by animateFloatAsState(if (locked) 0f else 180f, ExpressiveSprings.jelly(), label = "lockTurn")
    val shapes = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie12Sided) }
    val interaction = remember { MutableInteractionSource() }
    val busy = e.state == "locking" || e.state == "unlocking"
    val swing = rememberLockSwing(e)
    Box(
        Modifier
            .size(if (LocalCompactControls.current) 128.dp else 180.dp)
            .pressScale(interaction, 0.9f)
            .clickable(interaction, indication = null, role = Role.Button, enabled = !busy) {
                haptics.toggle(!locked)
                vm.toggleLock(e)
            }
            .morphBackground({ container }, { shapes }, { morph }, { turn }),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(e.icon(), transitionSpec = { (scaleIn(ExpressiveSprings.fastSpatial(), 0.5f) + fadeIn()) togetherWith (scaleOut(ExpressiveSprings.fastSpatial(), 0.5f) + fadeOut()) }, label = "lockIcon") {
            Icon(it, null, tint = content, modifier = Modifier.size(72.dp).lockSwing(swing))
        }
    }
    Spacer(Modifier.height(16.dp))
    Text(
        when (e.state) {
            "locked" -> "Tap to unlock"
            "unlocked" -> "Tap to lock"
            else -> pretty(e.state) + "…"
        },
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ClimateControls(e: EntityState, vm: HearthViewModel, unit: String) {
    val haptics = rememberHaptics()
    var target by remember(e.entityId) { mutableStateOf(e.targetTemperature) }
    LaunchedEffect(e.targetTemperature) { target = e.targetTemperature }
    val t = target

    e.currentTemperature?.let {
        Text("Currently ${formatNumber(it)}$unit" + (e.hvacAction?.let { a -> " · ${pretty(a)}" } ?: ""), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
    }
    if (t != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            fun step(dir: Int) {
                val next = ((t + dir * e.tempStep) / e.tempStep).roundToInt() * e.tempStep
                if (next < e.minTemp || next > e.maxTemp) { haptics.thud(); return }
                haptics.tick()
                target = next
                vm.setTargetTemperature(e, next)
            }
            FilledTonalIconButton(onClick = { step(-1) }, modifier = Modifier.size(72.dp), shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Remove, "Cooler", Modifier.size(32.dp))
            }
            RollingNumber(
                formatNumber(t) + "°",
                style = MaterialTheme.typography.displayLargeEmphasized.copy(fontSize = 76.sp),
                color = MaterialTheme.colorScheme.onSurface,
            )
            FilledTonalIconButton(onClick = { step(1) }, modifier = Modifier.size(72.dp), shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Add, "Warmer", Modifier.size(32.dp))
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    if (e.hvacModes.isNotEmpty()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            e.hvacModes.forEach { mode ->
                ToggleButton(checked = e.state == mode, onCheckedChange = { if (it) { haptics.toggle(mode != "off"); vm.setHvacMode(e, mode) } }) {
                    Text(pretty(mode))
                }
            }
        }
    }
}

@Composable
private fun MediaControls(e: EntityState, vm: HearthViewModel) {
    val haptics = rememberHaptics()
    val art by produceState<ImageBitmap?>(null, e.entityPicture) { value = e.entityPicture?.let { vm.picture(it, 720) } }
    val playing = e.state == "playing"

    Box(
        Modifier.size(if (LocalCompactControls.current) 160.dp else 240.dp).clip(RoundedCornerShape(36.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(art, animationSpec = ExpressiveSprings.defaultEffects(), label = "art") { bmp ->
            if (bmp != null) Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(e.icon(), null, Modifier.size(84.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Spacer(Modifier.height(20.dp))
    Text(e.mediaTitle ?: pretty(e.state), style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
    e.mediaArtist?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
    Spacer(Modifier.height(20.dp))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        FilledTonalIconButton(onClick = { haptics.tap(); vm.mediaCommand(e, "media_previous_track") }, modifier = Modifier.size(60.dp), shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.SkipPrevious, "Previous")
        }
        // Playing squares the button off; paused it's round, so the shape says the state too.
        val corner by animateDpAsState(if (playing) 28.dp else 48.dp, ExpressiveSprings.bouncy(), label = "playCorner")
        FilledIconButton(
            onClick = { haptics.toggle(!playing); vm.mediaCommand(e, "media_play_pause") },
            modifier = Modifier.size(96.dp),
            shape = RoundedCornerShape(corner),
        ) {
            AnimatedContent(playing, transitionSpec = { (scaleIn(ExpressiveSprings.fastSpatial(), 0.4f) + fadeIn()) togetherWith (scaleOut(ExpressiveSprings.fastSpatial(), 0.4f) + fadeOut()) }, label = "playIcon") {
                Icon(if (it) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (it) "Pause" else "Play", Modifier.size(44.dp))
            }
        }
        FilledTonalIconButton(onClick = { haptics.tap(); vm.mediaCommand(e, "media_next_track") }, modifier = Modifier.size(60.dp), shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.SkipNext, "Next")
        }
    }
    e.volume?.let { vol ->
        Spacer(Modifier.height(20.dp))
        var local by remember(e.entityId) { mutableFloatStateOf(vol) }
        var lastStep by remember { mutableIntStateOf((vol * 20).roundToInt()) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Slider(
                value = local,
                onValueChange = {
                    local = it
                    val s = (it * 20).roundToInt()
                    if (s != lastStep) { lastStep = s; haptics.tick() }
                    vm.setVolume(e, it, false)
                },
                onValueChangeFinished = { vm.setVolume(e, local, true) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ActivateControls(e: EntityState, vm: HearthViewModel) {
    val haptics = rememberHaptics()
    val spin = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Button(
        onClick = {
            haptics.spin()
            scope.launch { spin.animateTo(spin.value + 360f, ExpressiveSprings.jelly()) }
            vm.activate(e)
        },
        modifier = Modifier.fillMaxWidth().height(72.dp),
        shapes = ButtonDefaults.shapes(),
    ) {
        Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(28.dp).graphicsLayer { rotationZ = spin.value })
        Spacer(Modifier.width(12.dp))
        Text(
            when (e.domain) { "scene" -> "Activate scene"; "script" -> "Run script"; else -> "Press" },
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun SensorDetails(e: EntityState, unit: String) {
    RollingNumber(e.sensorValue(unit), MaterialTheme.typography.displayMediumEmphasized, MaterialTheme.colorScheme.onSurface)
    e.deviceClass?.let {
        Text(pretty(it), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val changed = remember(e.lastChanged) { runCatching { Instant.parse(e.lastChanged.replace("+00:00", "Z")).toEpochMilli() }.getOrNull() }
    if (changed != null) {
        Spacer(Modifier.height(12.dp))
        Text(
            "Changed " + DateUtils.getRelativeTimeSpanString(changed, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * A tall pill switch for things that are only on or off: the fill springs up from the bottom
 * when on and drains when off, overshooting a touch either way.
 */
@Composable
fun BigToggle(
    on: Boolean,
    onToggle: (Boolean) -> Unit,
    icon: ImageVector,
    fill: Color = MaterialTheme.colorScheme.primary,
    track: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    val haptics = rememberHaptics()
    val level by animateFloatAsState(if (on) 1f else 0f, ExpressiveSprings.bouncy(), label = "bigToggle")
    val iconPop = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val interaction = remember { MutableInteractionSource() }
    val iconTint by animateColorAsState(if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, ExpressiveSprings.defaultEffects(), label = "bigToggleIcon")
    Box(
        Modifier
            .size(128.dp, if (LocalCompactControls.current) 160.dp else 240.dp)
            .pressScale(interaction, 0.94f)
            .clip(RoundedCornerShape(42.dp))
            .background(track)
            .drawBehind {
                val h = size.height * level.coerceAtLeast(0f)
                drawRect(fill, Offset(0f, size.height - h), Size(size.width, h))
            }
            .clickable(interaction, indication = null, role = Role.Switch) {
                haptics.power(!on)
                scope.launch { iconPop.snapTo(0.6f); iconPop.animateTo(1f, ExpressiveSprings.jelly()) }
                onToggle(!on)
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = iconTint, modifier = Modifier.size(44.dp).graphicsLayer { scaleX = iconPop.value; scaleY = iconPop.value })
    }
    Spacer(Modifier.height(12.dp))
    Text(if (on) "On" else "Off", style = MaterialTheme.typography.titleMediumEmphasized)
}
