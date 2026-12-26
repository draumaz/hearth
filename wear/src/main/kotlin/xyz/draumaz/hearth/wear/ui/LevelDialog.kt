package xyz.draumaz.hearth.wear.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.rotary.onPreRotaryScrollEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Dialog
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.delay
import xyz.draumaz.hearth.shared.HaEntityConfig
import xyz.draumaz.hearth.shared.HaEntityState
import xyz.draumaz.hearth.wear.tiles.SCALLOP_VARIANTS
import kotlin.math.roundToInt

/** Keep fractional movement between events, even on fans with just three speeds. */
internal fun snappedLevel(raw: Float, steps: Int): Int =
    ((raw.coerceIn(0f, 100f) * steps / 100).roundToInt() * 100f / steps).roundToInt()

@Composable
internal fun LevelDialog(
    entity: HaEntityConfig, state: HaEntityState, index: Int, error: String?,
    onChange: (Int) -> Unit, onDismiss: () -> Unit,
) {
    val accent = colorResource(SCALLOP_VARIANTS[index % SCALLOP_VARIANTS.size].accent)
    val steps = state.levelSteps.coerceIn(1, 100)
    val travel = with(LocalDensity.current) { if (steps <= 10) 12.dp.toPx() * steps else 200.dp.toPx() }
    val reported = requireNotNull(state.levelPercent).coerceIn(0, 100)
    var raw by remember(entity.entityId) { mutableFloatStateOf(reported.toFloat()) }
    var revision by remember(entity.entityId) { mutableIntStateOf(0) }
    // Ignore older echoes while turning, then reconcile with HA (including rejected requests).
    LaunchedEffect(revision, reported, error) {
        if (revision != 0 && error == null) delay(1800)
        raw = reported.toFloat()
        revision = 0
    }
    fun adjust(delta: Float) {
        val before = snappedLevel(raw, steps)
        raw = (raw + delta).coerceIn(0f, 100f)
        val next = snappedLevel(raw, steps)
        if (next != before) {
            revision++
            onChange(next)
        }
    }
    Dialog(visible = true, onDismissRequest = onDismiss) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(focus) { focus.requestFocus() }
        Box(
            Modifier.fillMaxSize().background(Color(0xFF180F0C))
                .onPreRotaryScrollEvent {
                    adjust(it.verticalScrollPixels * 100f / travel)
                    true
                }
                .focusRequester(focus).focusable(),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize().padding(7.dp)) {
                val stroke = Stroke(6.dp.toPx(), cap = StrokeCap.Round)
                drawArc(accent.copy(alpha = .18f), 125f, 290f, false, style = stroke)
                drawArc(accent, 125f, 290f * snappedLevel(raw, steps) / 100f, false, style = stroke)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(entity.label, color = Color(0xFFF2E1DA), fontSize = 14.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(.63f),
                    textAlign = TextAlign.Center)
                Text(error ?: if (entity.domain == "fan") "Fan speed" else "Brightness",
                    color = if (error == null) accent else Color(0xFFFF9385), fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth(.72f), textAlign = TextAlign.Center,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val level = snappedLevel(raw, steps)
                    val step = 100f / steps
                    IconButton(onClick = { adjust(-step) }, enabled = level > 0, modifier = Modifier.size(42.dp)) {
                        Icon(Icons.Rounded.Remove, "Decrease", tint = accent)
                    }
                    Box(Modifier.fillMaxWidth(.42f), contentAlignment = Alignment.Center) {
                        Text(if (level == 0) "Off" else "$level%", fontWeight = FontWeight.Bold,
                            fontSize = 25.sp, color = Color.White, maxLines = 1)
                    }
                    IconButton(onClick = { adjust(step) }, enabled = level < 100, modifier = Modifier.size(42.dp)) {
                        Icon(Icons.Rounded.Add, "Increase", tint = accent)
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(42.dp)) {
                    Icon(Icons.Rounded.Check, "Done", tint = accent)
                }
            }
        }
    }
}
