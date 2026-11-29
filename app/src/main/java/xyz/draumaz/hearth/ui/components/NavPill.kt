package xyz.draumaz.hearth.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

class NavDestination<T>(val key: T, val label: String, val icon: ImageVector, val selectedIcon: ImageVector = icon)

// The pill's geometry, from Kestrel's FloatingNav (MIT; see the notice on [KestrelNavButton]).
private val NavHeight = 64.dp
private val NavShape = RoundedCornerShape(32.dp)
private val NavItemSpacing = 6.dp
private val NavShadow = 14.dp

// How far a tab squishes while held. Released, the fast spatial spring overshoots back.
private const val PressedScale = 0.88f

/**
 * The floating navigation pill, ported from Sustenance's (which adapts Kestrel's floating nav):
 * a 64dp stadium whose selected tab fills with primary and grows to fit its bold label on a
 * low-bouncy spring. Dragging a finger along it moves the selection from tab to tab with a
 * segment tick. On Android 17 QPR2 it's frosted glass (no shadow, which would smudge through a
 * see-through surface); older devices get Kestrel's solid, shadowed bar.
 */
@Composable
fun <T> NavPill(
    destinations: List<NavDestination<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    /** An optional long hold per destination (Home's opens the editor, for instance). */
    onLongHold: ((T) -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val dark = cs.surface.luminance() < 0.5f
    val haptic = LocalHapticFeedback.current
    val dragTargets = remember { NavDragTargets<T>() }
    val navContainer = if (dark) cs.surfaceContainerHigh else cs.surfaceContainer
    Surface(
        modifier = modifier
            .height(NavHeight)
            .then(
                if (GlassSupported) {
                    Modifier.glass(shape = NavShape, tint = navContainer.copy(alpha = GlassDefaults.CardTint))
                } else {
                    Modifier.shadow(NavShadow, NavShape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.25f))
                }
            )
            .animateContentSize(ExpressiveSprings.defaultSpatial()),
        shape = NavShape,
        color = glassOr(navContainer),
    ) {
        Row(
            modifier = Modifier
                // Same place in the chain as the drag detector, so item spans and touch
                // positions share one coordinate space (outside the padding).
                .onPlaced { dragTargets.row = it }
                .pointerInput(Unit) {
                    // Only switch once the finger is inside another tab, so a tab growing
                    // under it can't bounce the selection back.
                    fun pick(x: Float) {
                        val target = dragTargets.at(x) ?: return
                        if (!target.selected) {
                            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            target.select()
                        }
                    }
                    detectHorizontalDragGestures(
                        onDragStart = { pick(it.x) },
                        onHorizontalDrag = { change, _ -> pick(change.position.x) },
                    )
                }
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(NavItemSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            destinations.forEach { d ->
                val isSelected = d.key == selected
                KestrelNavButton(
                    label = d.label,
                    icon = if (isSelected) d.selectedIcon else d.icon,
                    selected = isSelected,
                    modifier = Modifier.onPlaced(dragTargets.track(d.key, isSelected) { onSelect(d.key) }),
                    onLongHold = onLongHold?.let { hold -> { hold(d.key) } },
                    onClick = { onSelect(d.key) },
                )
            }
        }
    }
}

/**
 * Where each destination sits in the pill, so a drag along it can land on one. Spans are in the
 * Row's outer coordinates, which is where the drag detector reads touches.
 */
private class NavDragTargets<T> {
    class Target(var span: ClosedFloatingPointRange<Float>?, var selected: Boolean, var select: () -> Unit)

    var row: LayoutCoordinates? = null
    private val targets = mutableMapOf<T, Target>()

    fun at(x: Float): Target? = targets.values.firstOrNull { it.span?.contains(x) == true }

    /** Registers [key]'s item; the returned `onPlaced` callback records its span. */
    fun track(key: T, selected: Boolean, select: () -> Unit): (LayoutCoordinates) -> Unit {
        val target = targets.getOrPut(key) { Target(null, selected, select) }
        target.selected = selected
        target.select = select
        return { c ->
            row?.takeIf { it.isAttached }?.localPositionOf(c, Offset.Zero)?.x?.let { x ->
                target.span = x..(x + c.size.width)
            }
        }
    }
}

/*
 * KestrelNavButton is adapted from Kestrel's NavButton (feature/home/HomeScreen.kt), by way of
 * Sustenance:
 *
 * Copyright (c) 2026 draumaz
 * Copyright (c) 2026 Benny Barak
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software
 * and associated documentation files (the "Software"), to deal in the Software without
 * restriction, including without limitation the rights to use, copy, modify, merge, publish,
 * distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the
 * Software is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or
 * substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING
 * BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
 * NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM,
 * DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

/**
 * A destination in the floating pill, Kestrel style: an icon button whose selected state
 * expands into a filled primary pill with its label. Taps keep Sustenance's tap haptic and
 * optional long-hold action, and press in while held.
 */
@Composable
private fun KestrelNavButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onLongHold: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val (interactionSource, handleClick) = rememberLongHoldClick(onClick, onLongHold)
    val cs = MaterialTheme.colorScheme
    val contentColor by animateColorAsState(if (selected) cs.onPrimary else cs.onSurfaceVariant, tween(250), label = "navFg")
    val pillColor by animateColorAsState(if (selected) cs.primary else cs.primary.copy(alpha = 0f), tween(250), label = "navBg")
    Row(
        modifier
            // Pressed in while held, springing back out on release.
            .pressScale(interactionSource, PressedScale)
            .height(48.dp)
            .clip(CircleShape)
            .background(pillColor)
            // A tab, for screen readers: "Devices, tab, selected".
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.Tab,
                onClick = handleClick,
            )
            // The selected pill grows to fit its label with a little bounce.
            .animateContentSize(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow))
            .padding(horizontal = if (selected) 18.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The label is announced instead whenever it's visible.
        Icon(icon, if (selected) null else label, Modifier.size(24.dp), tint = contentColor)
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = contentColor, maxLines = 1)
        }
    }
}

/**
 * Adds tap haptics and an optional long-press action to components that only expose onClick.
 * Returns the interaction source to pass to the component and the click handler to use, which
 * ignores the release that ends a long press.
 */
@Composable
private fun rememberLongHoldClick(
    onClick: () -> Unit,
    onLongHold: (() -> Unit)?,
): Pair<MutableInteractionSource, () -> Unit> {
    val haptic = LocalHapticFeedback.current
    val longPressTimeout = LocalViewConfiguration.current.longPressTimeoutMillis
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var didLongHold by remember { mutableStateOf(false) }
    val currentOnLongHold by rememberUpdatedState(onLongHold)

    LaunchedEffect(isPressed) {
        if (!isPressed) return@LaunchedEffect
        didLongHold = false
        val longHold = currentOnLongHold ?: return@LaunchedEffect
        delay(longPressTimeout)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        didLongHold = true
        longHold()
    }

    return interactionSource to {
        if (didLongHold) {
            didLongHold = false
        } else {
            haptic.performHapticFeedback(HapticFeedbackType.KeyboardTap)
            onClick()
        }
    }
}
