package xyz.draumaz.hearth.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import xyz.draumaz.hearth.ha.EntityKind
import xyz.draumaz.hearth.ha.EntityState

/**
 * A lock on a door, as far as anyone can tell: Home Assistant gives locks no device class, so
 * the name has to say so ("Front door", "Door"), or the entity id.
 */
val EntityState.isDoorLock: Boolean
    get() = kind == EntityKind.Lock && ("door" in name.lowercase() || "door" in entityId.lowercase())

/**
 * A door in its frame, for a door lock: shut with the bolt thrown when locked, swung ajar on its
 * hinge when unlocked, wide open when the lock reports "open". [open] (0 shut, 1 wide) and
 * [bolt] (0 drawn back, 1 thrown) are read only in draw and the layer, so they can spring every
 * frame without recomposing.
 *
 * [ink] draws the frame and the door; [glow] is the room behind it, seen through the gap.
 */
@Composable
fun DoorIcon(open: () -> Float, bolt: () -> Float, ink: Color, glow: Color, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        val w = maxWidth
        val h = maxHeight
        // The doorway, in the box's terms: tall and narrow, standing on a threshold.
        val doorW = w * 0.5f
        val doorH = h * 0.8f
        val left = (w - doorW) / 2
        val top = h * 0.08f

        Canvas(Modifier.matchParentSize()) {
            val frame = size.width * 0.045f
            val dl = left.toPx(); val dt = top.toPx(); val dw = doorW.toPx(); val dh = doorH.toPx()
            // The room beyond, lit, behind where the door swings away from.
            drawRoundRect(glow, Offset(dl, dt), Size(dw, dh), CornerRadius(frame))
            // The frame, a little proud of the doorway, and the threshold underfoot.
            drawRoundRect(
                ink,
                Offset(dl - frame, dt - frame),
                Size(dw + frame * 2, dh + frame * 1.5f),
                CornerRadius(frame * 1.5f),
                style = Stroke(frame),
            )
            drawLine(ink, Offset(dl - frame * 3, dt + dh + frame * 0.6f), Offset(dl + dw + frame * 3, dt + dh + frame * 0.6f), frame * 1.2f, cap = StrokeCap.Round)
            // The bolt, out of the door's latch edge into the frame; drawn back, it hides under
            // the door.
            val b = bolt().coerceIn(0f, 1f)
            if (b > 0.01f) {
                val boltH = dh * 0.05f
                val reach = frame * 2.4f * b
                drawRoundRect(
                    ink,
                    Offset(dl + dw - frame * 2, dt + dh * 0.52f - boltH / 2),
                    Size(frame * 2 + reach, boltH),
                    CornerRadius(boltH / 2),
                )
            }
        }

        // The door itself, hung from its left edge, swinging out toward the viewer.
        Box(
            Modifier
                .offset(left, top)
                .size(doorW, doorH)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    rotationY = -72f * open().coerceIn(-0.1f, 1.1f)
                    cameraDistance = 6f * density
                },
        ) {
            Canvas(Modifier.matchParentSize()) {
                val r = size.width * 0.07f
                drawRoundRect(ink, cornerRadius = CornerRadius(r))
                // Two panels, cut in the glow colour, and the knob on the latch side.
                // Panels kept to the hinge side, so the knob has the latch side to itself.
                val inset = size.width * 0.16f
                val panelW = size.width * 0.52f
                val gap = size.height * 0.06f
                val panelH = (size.height - inset * 2 - gap) / 2
                val panel = Stroke(size.width * 0.06f)
                drawRoundRect(glow, Offset(inset, inset), Size(panelW, panelH * 0.8f), CornerRadius(r), style = panel)
                drawRoundRect(glow, Offset(inset, inset + panelH * 0.8f + gap), Size(panelW, panelH * 1.2f), CornerRadius(r), style = panel)
                drawCircle(glow, size.width * 0.07f, Offset(size.width * 0.84f, size.height * 0.52f))
            }
        }
    }
}

/** How far a door stands open for each of a lock's states: shut, ajar, or wide. */
private fun doorOpening(state: String?): Float? = when (state) {
    "locked", "locking", "jammed" -> 0f
    "unlocked", "unlocking" -> 0.45f
    "open", "opening" -> 1f
    else -> null
}

/**
 * The door's swing and the bolt's throw for [entity]'s lock, in order, as a real one goes: on
 * unlocking the bolt draws back and then the door swings ajar; on locking the door swings shut
 * (bumping the frame) and then the bolt shoots home. Starts where the lock already is, so
 * opening the sheet doesn't replay the last change.
 */
@Composable
fun rememberDoorSwing(entity: EntityState?): Pair<Animatable<Float, AnimationVector1D>, Animatable<Float, AnimationVector1D>> {
    val door = remember { Animatable(doorOpening(entity?.state) ?: 0f) }
    val bolt = remember { Animatable(if (entity?.state == "locked") 1f else 0f) }
    LaunchedEffect(entity?.state) {
        val target = doorOpening(entity?.state) ?: return@LaunchedEffect
        val locked = entity?.state == "locked"
        if (target > door.value) {
            bolt.animateTo(0f, spring(stiffness = 900f))
            door.animateTo(target, spring(dampingRatio = 0.55f, stiffness = 140f))
        } else {
            // A little underdamped, so it knocks against the frame (a touch past shut) and settles.
            door.animateTo(target, spring(dampingRatio = 0.4f, stiffness = 220f))
            bolt.animateTo(if (locked) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 1100f))
        }
    }
    return door to bolt
}
