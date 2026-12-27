package xyz.draumaz.hearth.wear.ui

import android.animation.ValueAnimator
import android.graphics.drawable.Animatable as DrawableAnimation
import android.widget.ImageView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.launch
import xyz.draumaz.hearth.shared.EntityStatesSnapshot
import xyz.draumaz.hearth.shared.HaEntityConfig
import xyz.draumaz.hearth.shared.HaEntityState
import xyz.draumaz.hearth.shared.WatchConfig
import xyz.draumaz.hearth.wear.R
import xyz.draumaz.hearth.wear.data.WearLocalStore
import xyz.draumaz.hearth.wear.tiles.ControlFace
import xyz.draumaz.hearth.wear.tiles.SCALLOP_VARIANTS
import xyz.draumaz.hearth.wear.tiles.controlGlyphs
import xyz.draumaz.hearth.wear.tiles.face
import xyz.draumaz.hearth.wear.tiles.motionFrames

private val Peach = Color(0xFFFFB590)
private val Cream = Color(0xFFF2E1DA)
private val Surface = Color(0xFF221915)
private val Muted = Color(0xFFD8C2BA)

@Composable
internal fun WearHome(
    config: WatchConfig,
    snapshot: EntityStatesSnapshot,
    phoneReachable: Boolean?,
    refreshing: Boolean,
    locksReady: Boolean,
    onOpenCamera: () -> Unit,
    onRefresh: () -> Unit,
    onTap: (HaEntityConfig, HaEntityState?) -> Unit,
    onLevel: (String, Int) -> Unit,
) {
    val list = rememberTransformingLazyColumnState()
    var editing by remember { mutableStateOf<String?>(null) }
    // Keep the decoded preview when the lazy list disposes the camera row.
    val cached by WearLocalStore.cameraFlow.collectAsStateWithLifecycle()
    val image = rememberCameraImage(cached?.takeIf { config.isHaConfigured && it.meta.entityId == config.cameraEntityId })
    val offline = phoneReachable == false
    val error = snapshot.error.takeIf { config.isHaConfigured && !offline }
    AppScaffold {
        ScreenScaffold(
            scrollState = list,
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 26.dp, bottom = 42.dp),
        ) { padding ->
            TransformingLazyColumn(
                state = list,
                contentPadding = padding,
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                item(key = "header") {
                    Row(
                        modifier = Modifier.heightIn(min = 22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_ha_home), null, Modifier.size(19.dp), tint = Peach)
                        Text(
                            if (offline) "Phone offline" else "Hearth",
                            color = if (offline) Color(0xFFFFB4AB) else Cream,
                            style = if (offline) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Box(Modifier.size(6.dp).background(when {
                            offline || error != null -> Color(0xFFFF9385)
                            phoneReachable == true && config.isHaConfigured -> Color(0xFFB7D1A8)
                            else -> Muted
                        }, CircleShape))
                    }
                }
                if (error != null) {
                    item(key = "error") {
                        Text(error, color = Color(0xFFFFB4AB), textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth(.84f))
                    }
                }
                if (config.isHaConfigured && config.cameraEntityId != null) {
                    item(key = "camera") {
                        CameraCard(config, image, onOpenCamera)
                    }
                }
                if (!config.isHaConfigured || config.selectedEntities.isEmpty()) {
                    item(key = "setup") {
                        Text(
                            when {
                                !config.isHaConfigured && phoneReachable == null -> "Connecting to phone…"
                                !config.isHaConfigured -> "Sign in to Hearth on your phone."
                                else -> "Choose controls on your phone in Settings → Watch."
                            },
                            color = Muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth(.86f).padding(vertical = 8.dp),
                        )
                    }
                } else {
                    items(config.selectedEntities.size, key = { config.selectedEntities[it].entityId }) { index ->
                        val entity = config.selectedEntities[index]
                        val shown = snapshot.stateFor(entity.entityId).takeIf { locksReady || entity.domain != "lock" }
                        ControlRow(
                            entity, shown, index,
                            enabled = !offline,
                            onClick = { onTap(entity, shown) },
                            onAdjust = { editing = entity.entityId },
                        )
                    }
                }
                item(key = "refresh") {
                    Button(
                        onClick = onRefresh, enabled = !refreshing,
                        modifier = Modifier.fillMaxWidth(.76f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF482B1D), contentColor = Peach),
                        contentPadding = PaddingValues(horizontal = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (refreshing) "Syncing" else "Refresh", maxLines = 1)
                    }
                }
            }
        }
        val index = config.selectedEntities.indexOfFirst { it.entityId == editing }
        val state = editing?.let(snapshot::stateFor)
        if (index >= 0 && config.isHaConfigured && !offline && state?.levelPercent != null &&
            config.selectedEntities[index].canRun(state)
        ) {
            LevelDialog(
                config.selectedEntities[index], state, index, error,
                onChange = { onLevel(state.entityId, it) }, onDismiss = { editing = null },
            )
        } else if (editing != null) {
            LaunchedEffect(editing) { editing = null }
        }
    }
}

@Composable
private fun CameraCard(config: WatchConfig, image: ImageBitmap?, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(66.dp),
        shape = RoundedCornerShape(24.dp),
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Surface),
    ) {
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)).drawBehind {
            if (image == null) {
                drawRect(Brush.radialGradient(listOf(Color(0xFF573323), Surface), radius = size.width * .6f))
                val pitch = 9.dp.toPx()
                for (x in 0..(size.width / pitch).toInt()) {
                    for (y in 0..(size.height / pitch).toInt()) {
                        drawCircle(Peach.copy(alpha = .14f), .7.dp.toPx(), Offset(x * pitch, y * pitch))
                    }
                }
            }
        }) {
            if (image != null) {
                Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDF000000)))))
            }
            Row(
                Modifier.align(if (image == null) Alignment.Center else Alignment.BottomStart)
                    .padding(horizontal = 13.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(painterResource(R.drawable.ic_ha_camera), null, Modifier.size(18.dp), tint = Peach)
                Text(config.cameraName.ifBlank { "Camera" }, color = Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun ControlRow(
    entity: HaEntityConfig, state: HaEntityState?, index: Int,
    enabled: Boolean, onClick: () -> Unit, onAdjust: () -> Unit,
) {
    val face = entity.face(state)
    val active = face.active == true
    val shape = SCALLOP_VARIANTS[index % SCALLOP_VARIANTS.size]
    val accent = colorResource(shape.accent)
    val available = entity.canRun(state)
    val rotation by animateFloatAsState(
        if (active) shape.spinDegrees else 0f, spring(.6f, 310f), label = "Control shape",
    )
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .88f else 1f, spring(.54f, 520f), label = "Control press")
    val pulse = remember(entity.entityId) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val container = if (active) lerp(Color(0xFF141212), accent, .20f) else Surface
    Button(
        onClick = {
            if (ValueAnimator.areAnimatorsEnabled()) {
                scope.launch {
                    pulse.snapTo(1f)
                    pulse.animateTo(0f, spring(.42f, 360f))
                }
            }
            onClick()
        },
        onLongClick = onAdjust.takeIf { state?.levelPercent != null },
        onLongClickLabel = state?.levelPercent?.let {
            if (entity.domain == "fan") "Adjust speed" else "Adjust brightness"
        },
        enabled = enabled && available,
        interactionSource = source,
        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)
            .graphicsLayer { alpha = if (available) 1f else .65f },
        shape = RoundedCornerShape(if (active) 18.dp else 27.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            disabledContainerColor = if (enabled) container else Surface,
        ),
        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 5.dp),
    ) {
        Box(
            Modifier.size(38.dp).drawBehind {
                val brightness = pulse.value.coerceIn(0f, 1f)
                if (brightness > 0f) drawCircle(accent, radius = size.minDimension * .60f, alpha = .38f * brightness)
            }.graphicsLayer {
                scaleX = scale * (1f - .16f * pulse.value)
                scaleY = scaleX
            },
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(if (active) shape.filledRes else shape.outlinedRes), null,
                Modifier.fillMaxSize().graphicsLayer { rotationZ = rotation },
                tint = if (active) accent else colorResource(shape.outline))
            ControlIcon(face, if (active) colorResource(R.color.control_ink) else accent)
        }
        Spacer(Modifier.width(7.dp))
        Column(Modifier.weight(1f)) {
            Text(entity.label, color = Cream, fontSize = 14.sp, lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                if (enabled) controlLabel(entity, state) else "Offline",
                color = if (active) accent else Muted, fontSize = 11.sp,
                lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ControlIcon(face: ControlFace, tint: Color) {
    // Most rows only need a vector. Create a platform animation host only after a state change.
    val initial = remember(face.entityId, face.glyph) { face }
    var changed by remember(face.entityId, face.glyph) { mutableStateOf(false) }
    if (face.glyph + "_on" !in motionFrames || (!changed && face == initial)) {
        val id = face.resource(null, tapped = false, allowMotion = false)
        Icon(painterResource(motionFrames[id]?.still ?: controlGlyphs.getValue(face.glyph)), null,
            Modifier.size(19.dp), tint = tint)
        return
    }
    SideEffect { changed = true }
    AndroidView(
        factory = { ImageView(it).apply { tag = initial } },
        modifier = Modifier.size(19.dp),
        update = { view ->
            val previous = view.tag as? ControlFace
            if (previous != face) {
                val id = face.resource(previous, tapped = false, allowMotion = ValueAnimator.areAnimatorsEnabled())
                val frames = motionFrames[id.removeSuffix("_motion")]
                val drawable = when {
                    frames == null -> controlGlyphs.getValue(face.glyph)
                    id.endsWith("_motion") -> frames.animation
                    else -> frames.still
                }
                view.setImageResource(drawable)
                (view.drawable as? DrawableAnimation)?.start()
                view.tag = face
            }
            view.setColorFilter(tint.toArgb())
        },
    )
}
