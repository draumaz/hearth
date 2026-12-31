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
import androidx.compose.material.icons.rounded.Edit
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import xyz.draumaz.hearth.ui.components.GlowScale
import androidx.compose.ui.graphics.StrokeCap
import kotlin.math.abs
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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
import xyz.draumaz.hearth.ha.ConnectionState
import xyz.draumaz.hearth.ha.EntityKind
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.ui.HearthViewModel
import xyz.draumaz.hearth.ui.home.CameraPreview
import xyz.draumaz.hearth.ui.nicknamed
import xyz.draumaz.hearth.ui.components.BulbIcon
import xyz.draumaz.hearth.ui.components.DoorIcon
import xyz.draumaz.hearth.ui.components.doorOpen
import xyz.draumaz.hearth.ui.components.isDoor
import xyz.draumaz.hearth.ui.components.ExpressiveSprings
import xyz.draumaz.hearth.ui.components.GlassBottomSheet
import xyz.draumaz.hearth.ui.components.IconPickerGrid
import xyz.draumaz.hearth.ui.components.defaultIcon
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

/**
 * Maximum height for a sheet's primary big control (slider, rocker, lock) when the window itself
 * is too short to fit the default [bigControlHeight] alongside the header and companion controls.
 */
internal val LocalMaxBigControlHeight = staticCompositionLocalOf { Dp.Unspecified }

/** About what the tallest full-size controls (a tall light slider + toggle) need below the handle. */
private val FullControlsHeight = 520.dp

/**
 * A device's controls for [entityId] in a bottom sheet, following its live state while open.
 * On Android 17 QPR2 it's the nav pill's frosted glass: only what's under the sheet frosts
 * (see [SheetBackdrop]); the rest of the app stays sharp under the scrim.
 */
@Composable
fun ControlSheet(entityId: String, vm: HearthViewModel, onDismiss: () -> Unit) {
    GlassBottomSheet(onDismissRequest = onDismiss, growToFit = true) {
        // Every sheet is at least as tall as the room under Home's camera card, and grows up to
        // the window's height when the controls need more (wide-aspect screens like a single-panel
        // Duo, or lights with colour controls). Compact controls are used when the anchor room or
        // window is too short for full-size ones, and the big control scales down on very short
        // windows so the entire modal stays visible regardless of device dimensions.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = minHeight < FullControlsHeight || maxHeight < FullControlsHeight
            val overhead = if (compact) 184.dp else 216.dp
            val maxBigControl = (maxHeight - overhead).coerceAtLeast(120.dp)
            CompositionLocalProvider(
                LocalCompactControls provides compact,
                LocalMaxBigControlHeight provides maxBigControl,
            ) {
                ControlContent(
                    entityId = entityId,
                    vm = vm,
                    modifier = Modifier.padding(bottom = 24.dp).windowInsetsPadding(WindowInsets.navigationBars),
                    minHeight = minHeight,
                    maxHeight = maxHeight,
                )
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
internal fun ControlContent(
    entityId: String,
    vm: HearthViewModel,
    modifier: Modifier,
    scroll: Boolean = true,
    dialogHeader: Boolean = false,
    /** At least this tall, with the controls centred under the header; unspecified: as tall as they are. */
    minHeight: Dp = Dp.Unspecified,
    /** Available height in the sheet, used to bound the inline icon picker on short windows. */
    maxHeight: Dp = Dp.Unspecified,
) {
    val entities by vm.entities.collectAsStateWithLifecycle()
    val registry by vm.registry.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val config by vm.config.collectAsStateWithLifecycle()
    val entity = entities[entityId]?.nicknamed(settings)
    val customGlyph = settings?.entityIcons?.get(entityId)
    val tempUnit = config?.temperatureUnit ?: "°C"
    // A light's level while its slider is held, so the header's bulb warms with the finger.
    var liveLevel by remember(entityId) { mutableStateOf<Float?>(null) }
    var pickingIcon by remember(entityId) { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = pickingIcon) { pickingIcon = false }

    val centred = minHeight != Dp.Unspecified
    Column(
        Modifier
            .fillMaxWidth()
            // Inline in a list, the list scrolls it; while picking an icon the grid scrolls itself.
            .then(if (scroll && !pickingIcon) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .then(if (centred) Modifier.heightIn(min = minHeight) else Modifier)
            .padding(horizontal = 24.dp)
            .then(modifier),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = if (centred && !pickingIcon) HeaderThenControls else Arrangement.Top,
    ) {
        if (entity == null) {
            val connection by vm.connection.collectAsStateWithLifecycle()
            val loaded by vm.loaded.collectAsStateWithLifecycle()
            if (!loaded && connection is ConnectionState.Connecting) {
                androidx.compose.material3.LoadingIndicator(Modifier.padding(32.dp))
            } else {
                Text("This device isn't available right now.", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(32.dp))
            }
            return@Column
        }
        // A camera can report "idle" even while its proxy is sending live images.
        val status = if (entity.kind == EntityKind.Camera && entity.state == "idle") "Camera" else entity.stateLabel(tempUnit)
        SheetHeader(
            centered = dialogHeader,
            entity = entity,
            customGlyph = customGlyph,
            subtitle = listOfNotNull(registry.areaOf(entityId)?.name, status).joinToString(" · "),
            pinned = settings?.pinned?.contains(entityId) == true,
            onPin = { vm.togglePin(entityId) },
            pickingIcon = pickingIcon,
            onPickIcon = { pickingIcon = !pickingIcon },
            level = liveLevel ?: if (entity.state == "on") entity.brightness ?: (if (entity.optimistic) 0f else 1f) else 0f,
        )
        AnimatedContent(
            targetState = pickingIcon,
            transitionSpec = { fadeIn(ExpressiveSprings.defaultEffects()) togetherWith fadeOut(ExpressiveSprings.fastEffects()) },
            label = "controlOrIcon",
            modifier = Modifier.fillMaxWidth(),
        ) { picking ->
            if (picking) {
                Column(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(12.dp))
                    val maxGrid = if (maxHeight != Dp.Unspecified) (maxHeight - 110.dp).coerceAtLeast(120.dp) else Dp.Infinity
                    val gridHeight = if (centred) (minHeight - 110.dp).coerceIn(240.dp.coerceAtMost(maxGrid), maxGrid) else 340.dp
                    IconPickerGrid(
                        defaultIcon = entity.defaultIcon(),
                        selectedKey = customGlyph,
                        onSelect = { glyph ->
                            vm.setEntityIcon(entityId, glyph)
                            pickingIcon = false
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(gridHeight),
                    )
                }
            } else {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(if (LocalCompactControls.current) 12.dp else 24.dp))
                    if (entity.state == "unavailable") {
                        Text("Home Assistant reports this device as unavailable.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else when (entity.kind) {
                        EntityKind.Light -> LightControls(entity, customGlyph, vm, onLive = { liveLevel = it })
                        EntityKind.Fan -> FanControls(entity, customGlyph, vm)
                        EntityKind.Cover -> CoverControls(entity, customGlyph, vm)
                        EntityKind.Lock -> LockControls(entity, customGlyph, vm)
                        EntityKind.Climate -> ClimateControls(entity, vm, tempUnit)
                        EntityKind.Media -> MediaControls(entity, customGlyph, vm)
                        EntityKind.Toggle -> BigToggle(entity.state == "on", { vm.setOn(entity, it) }, entity.icon(customGlyph))
                        EntityKind.Activate -> ActivateControls(entity, vm)
                        EntityKind.Sensor -> SensorDetails(entity, tempUnit)
                        EntityKind.Camera -> CameraPreview(entity, vm, bigControlHeight())
                    }
                }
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
private fun SheetHeader(
    centered: Boolean,
    entity: EntityState,
    customGlyph: String?,
    subtitle: String,
    pinned: Boolean,
    onPin: () -> Unit,
    pickingIcon: Boolean,
    onPickIcon: () -> Unit,
    level: Float,
) {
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
    val badgeInteraction = remember { MutableInteractionSource() }
    val icon = entity.icon(customGlyph)
    val swing = rememberLockSwing(if (icon.isDoor) null else entity)

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(if (centered) 48.dp else 56.dp)
                .pressScale(badgeInteraction, 0.9f)
                .clickable(badgeInteraction, indication = null, role = Role.Button) {
                    haptics.tap()
                    onPickIcon()
                }
                .semantics { contentDescription = if (pickingIcon) "Close icon picker" else "Change icon" },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.matchParentSize().morphBackground({ badge }, { shapes }, { morph }, { spin }), contentAlignment = Alignment.Center) {
                when {
                    icon.isDoor -> DoorIcon(entity.doorOpen, onBadge, Modifier.size(28.dp))
                    entity.kind == EntityKind.Light -> BulbIcon(icon, level = { bulb }, ink = onBadge, modifier = Modifier.size(28.dp))
                    else -> Icon(icon, null, tint = onBadge, modifier = Modifier.size(28.dp).lockSwing(swing))
                }
            }
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(20.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (pickingIcon) Icons.Rounded.Close else Icons.Rounded.Edit,
                    null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
        val gap = if (centered) 8.dp else 16.dp
        Spacer(Modifier.width(gap))
        Column(
            Modifier.weight(1f),
            horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(if (centered) 4.dp else 0.dp),
        ) {
            Text(
                entity.name,
                style = if (centered) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLargeEmphasized,
                textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            AnimatedContent(subtitle, transitionSpec = { fadeIn(ExpressiveSprings.defaultEffects()) togetherWith fadeOut(ExpressiveSprings.fastEffects()) }, label = "hdrSub") {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (centered) Spacer(Modifier.width(gap))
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

/** Between the slider and the toggle/buttons under it. */
@Composable private fun sliderGapBelow() = if (LocalCompactControls.current) 18.dp else 24.dp

@Composable
private fun LightControls(e: EntityState, customGlyph: String?, vm: HearthViewModel, onLive: (Float?) -> Unit) {
    if (!e.supportsBrightness) {
        BigToggle(e.state == "on", { vm.setOn(e, it) }, e.icon(customGlyph), fill = tileColors(e, MaterialTheme.colorScheme, HearthTheme.dark).badge, glow = true)
        return
    }
    val on = e.state == "on"
    // As on the tile: a guessed "on" without a level yet doesn't flash 100%.
    val brightness = if (on) e.brightness ?: (if (e.optimistic) 0f else 1f) else 0f
    val fill = e.rgb?.let { Color(0xFF000000 or it.toLong()) } ?: MaterialTheme.colorScheme.primary

    val extraHeight = (if (e.supportsColorTemp) 110.dp else 0.dp) + (if (e.supportsColor) 106.dp else 0.dp)
    PillSlider(
        value = brightness,
        onValueChange = { v, final ->
            onLive(if (final) null else v)
            vm.setBrightness(e, v, final)
        },
        fill = fill,
        track = MaterialTheme.colorScheme.surfaceContainerHighest,
        height = bigControlHeight(extraHeight),
        icon = e.icon(customGlyph),
        doorOpen = e.doorOpen,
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
private fun FanControls(e: EntityState, customGlyph: String?, vm: HearthViewModel) {
    val on = e.state == "on"
    if (!e.supportsFanSpeed) {
        BigToggle(on, { vm.setOn(e, it) }, e.icon(customGlyph))
        return
    }
    val pct = if (on) e.percentage ?: 1f else 0f
    PillSlider(
        value = pct,
        onValueChange = { v, final -> vm.setFanSpeed(e, v, final) },
        fill = MaterialTheme.colorScheme.primary,
        track = MaterialTheme.colorScheme.surfaceContainerHighest,
        icon = e.icon(customGlyph),
        doorOpen = e.doorOpen,
        iconTint = MaterialTheme.colorScheme.onPrimary,
        description = "${e.name} speed",
    )
    Spacer(Modifier.height(sliderGapBelow()))
    ScallopToggle(on, { vm.setOn(e, it) })
}

@Composable
private fun CoverControls(e: EntityState, customGlyph: String?, vm: HearthViewModel) {
    val haptics = rememberHaptics()
    if (e.supportsPosition) {
        val pos = e.position ?: if (e.state == "open") 1f else 0f
        PillSlider(
            value = pos,
            onValueChange = { v, final -> if (final) vm.setCoverPosition(e, v, true) },
            fill = MaterialTheme.colorScheme.primary,
            track = MaterialTheme.colorScheme.surfaceContainerHighest,
            icon = e.icon(customGlyph),
            doorOpen = e.doorOpen,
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
private fun LockControls(e: EntityState, customGlyph: String?, vm: HearthViewModel) {
    val haptics = rememberHaptics()
    val locked = e.state == "locked" || e.state == "locking"
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(if (locked) scheme.primaryContainer else scheme.errorContainer, ExpressiveSprings.defaultEffects(), label = "lockC")
    val content by animateColorAsState(if (locked) scheme.onPrimaryContainer else scheme.onErrorContainer, ExpressiveSprings.defaultEffects(), label = "lockF")
    val icon = e.icon(customGlyph)
    val morph by animateFloatAsState(
        if (locked) 1f else 0f,
        if (icon.isDoor) ExpressiveSprings.defaultSpatial() else ExpressiveSprings.bouncy(),
        label = "lockMorph",
    )
    val turn by animateFloatAsState(if (locked || icon.isDoor) 0f else 180f, ExpressiveSprings.jelly(), label = "lockTurn")
    val shapes = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie12Sided) }
    val interaction = remember { MutableInteractionSource() }
    val busy = e.state == "locking" || e.state == "unlocking"
    val swing = rememberLockSwing(if (icon.isDoor) null else e)
    // The sheet's only control, as tall as a light's slider; the icon keeps well inside the
    // scallop's inner circle, clear of the lobes' valleys.
    val button = bigControlHeight()
    Box(
        Modifier
            .size(button)
            .then(if (icon.isDoor) Modifier else Modifier.pressScale(interaction, 0.9f))
            .clickable(interaction, indication = null, role = Role.Button, enabled = !busy) {
                haptics.toggle(!locked)
                vm.toggleLock(e)
            }
            .morphBackground({ container }, { shapes }, { morph }, { turn }),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(icon, transitionSpec = { (scaleIn(ExpressiveSprings.fastSpatial(), 0.5f) + fadeIn()) togetherWith (scaleOut(ExpressiveSprings.fastSpatial(), 0.5f) + fadeOut()) }, label = "lockIcon") {
            val size = Modifier.size(button * 0.42f)
            if (it.isDoor) DoorIcon(e.doorOpen, content, size)
            else Icon(it, null, tint = content, modifier = size.lockSwing(swing))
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
private fun MediaControls(e: EntityState, customGlyph: String?, vm: HearthViewModel) {
    val haptics = rememberHaptics()
    val art by produceState<ImageBitmap?>(null, e.entityPicture) { value = e.entityPicture?.let { vm.picture(it, 720) } }
    val playing = e.state == "playing"

    val preferredArt = if (LocalCompactControls.current) 160.dp else 240.dp
    val maxBig = LocalMaxBigControlHeight.current
    val artSize = if (maxBig == Dp.Unspecified) preferredArt else (maxBig - 60.dp).coerceIn(88.dp, preferredArt)
    Box(
        Modifier.size(artSize).clip(RoundedCornerShape(36.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(art, animationSpec = ExpressiveSprings.defaultEffects(), label = "art") { bmp ->
            if (bmp != null) Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else {
                val icon = e.icon(customGlyph)
                val tint = MaterialTheme.colorScheme.onSurfaceVariant
                if (icon.isDoor) DoorIcon(e.doorOpen, tint, Modifier.size(84.dp))
                else Icon(icon, null, Modifier.size(84.dp), tint = tint)
            }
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
 * A tall rocker switch for things that are only on or off. Its plate sits in a recess and rocks
 * on a pivot across its middle: on, the top is pressed in; off, the bottom. A finger on it
 * starts the rock toward the other side, and letting go throws it the rest of the way with a
 * wobble. The colour springs up the plate from the bottom when on and drains when off, and the
 * plate's halves catch the light as a real rocker's do: the raised one lit, the pressed one in
 * shade. The I and O marks show which half does what. A light's ([glow]) shines past its
 * edges when on, as its tile does.
 */
@Composable
fun BigToggle(
    on: Boolean,
    onToggle: (Boolean) -> Unit,
    icon: ImageVector,
    fill: Color = MaterialTheme.colorScheme.primary,
    track: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    glow: Boolean = false,
) {
    val haptics = rememberHaptics()
    val level by animateFloatAsState(if (on) 1f else 0f, ExpressiveSprings.bouncy(), label = "bigToggle")
    // The tile's glow, at full brightness (a switch is all or nothing), scaled like every glow.
    val glowPaint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
    val glowMax = (if (HearthTheme.dark) 0.5f else 0.38f) * GlowScale
    val iconPop = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // +1: top pressed in (on); -1: bottom (off). Held, it leans part way toward the other side.
    val tilt by animateFloatAsState(
        when {
            pressed && !icon.isDoor -> if (on) 0.35f else -0.35f
            on -> 1f
            else -> -1f
        },
        when {
            icon.isDoor -> ExpressiveSprings.defaultSpatial()
            pressed -> ExpressiveSprings.fastSpatial()
            else -> ExpressiveSprings.jelly()
        },
        label = "rocker",
    )
    val scheme = MaterialTheme.colorScheme
    val plate = scheme.surfaceContainerHigh
    val iconTint by animateColorAsState(if (on) scheme.onPrimary else scheme.onSurfaceVariant, ExpressiveSprings.defaultEffects(), label = "bigToggleIcon")
    val dark = HearthTheme.dark
    Box(
        Modifier
            .size(128.dp, bigControlHeight())
            .drawBehind {
                val strength = level.coerceIn(0f, 1f)
                if (!glow || strength < 0.01f) return@drawBehind
                if (glowPaint.maskFilter == null) {
                    glowPaint.maskFilter = android.graphics.BlurMaskFilter(26.dp.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
                }
                glowPaint.color = fill.copy(alpha = glowMax * strength).toArgb()
                val inset = 4.dp.toPx() // tucked in, so the glow rises from under the switch
                val r = 42.dp.toPx()
                drawContext.canvas.nativeCanvas.drawRoundRect(
                    inset, inset + 2.dp.toPx(), size.width - inset, size.height - inset + 2.dp.toPx(), r, r, glowPaint,
                )
            }
            .clip(RoundedCornerShape(42.dp))
            .background(track)
            .clickable(interaction, indication = null, role = Role.Switch) {
                haptics.power(!on)
                if (!icon.isDoor) scope.launch { iconPop.snapTo(0.6f); iconPop.animateTo(1f, ExpressiveSprings.jelly()) }
                onToggle(!on)
            }
            .padding(7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // A few degrees about the middle, seen up close, so the near half looms.
                    rotationX = -tilt * RockerDegrees
                    cameraDistance = 6f * density
                    shape = RoundedCornerShape(35.dp)
                    clip = true
                }
                .drawWithContent {
                    drawRect(plate)
                    val h = size.height * level.coerceAtLeast(0f)
                    drawRect(fill, Offset(0f, size.height - h), Size(size.width, h))
                    // Light from above: the raised half lit, the pressed one shaded.
                    val t = tilt.coerceIn(-1.2f, 1.2f)
                    val shade = Color.Black.copy(alpha = (if (dark) 0.22f else 0.12f) * abs(t))
                    val lit = Color.White.copy(alpha = (if (dark) 0.08f else 0.16f) * abs(t))
                    drawRect(Brush.verticalGradient(if (t > 0) listOf(shade, Color.Transparent, lit) else listOf(lit, Color.Transparent, shade)))
                    // The pivot: a faint crease across the middle, parted around the icon.
                    val crease = Color.Black.copy(alpha = if (dark) 0.18f else 0.08f)
                    val gap = 34.dp.toPx()
                    val y = size.height / 2f - 0.5.dp.toPx()
                    val from = size.width * 0.14f
                    val len = (size.width / 2f - gap - from).coerceAtLeast(0f)
                    drawRect(crease, Offset(from, y), Size(len, 1.dp.toPx()))
                    drawRect(crease, Offset(size.width / 2f + gap, y), Size(len, 1.dp.toPx()))
                    // I on the top half, O on the bottom.
                    val mark = iconTint.copy(alpha = 0.55f)
                    val stroke = 3.dp.toPx()
                    val iTop = size.height * 0.12f
                    drawLine(mark, Offset(size.width / 2f, iTop), Offset(size.width / 2f, iTop + 16.dp.toPx()), stroke, StrokeCap.Round)
                    drawCircle(mark, 8.dp.toPx(), Offset(size.width / 2f, size.height * 0.88f - 8.dp.toPx()), style = Stroke(stroke))
                    drawContent()
                },
            contentAlignment = Alignment.Center,
        ) {
            if (icon.isDoor) DoorIcon(on, iconTint, Modifier.size(44.dp))
            else Icon(icon, null, tint = iconTint, modifier = Modifier.size(44.dp).graphicsLayer { scaleX = iconPop.value; scaleY = iconPop.value })
        }
    }
    Spacer(Modifier.height(12.dp))
    Text(if (on) "On" else "Off", style = MaterialTheme.typography.titleMediumEmphasized)
}

/** How far the rocker's plate tips each way. */
private const val RockerDegrees = 7f
