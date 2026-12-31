package xyz.draumaz.hearth

import android.content.ComponentName
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.Rect
import android.view.WindowManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.draumaz.hearth.tiles.EntityTileService
import xyz.draumaz.hearth.tiles.opensCamera
import xyz.draumaz.hearth.ui.HearthViewModel
import xyz.draumaz.hearth.ui.components.ExpressiveSprings
import xyz.draumaz.hearth.ui.components.ProvideHdr
import xyz.draumaz.hearth.ui.components.rememberPaneSplit
import xyz.draumaz.hearth.ui.controls.ControlContent
import xyz.draumaz.hearth.ui.controls.LocalCompactControls
import xyz.draumaz.hearth.ui.controls.LocalMaxBigControlHeight
import xyz.draumaz.hearth.ui.settings.QsTilePickerContent
import xyz.draumaz.hearth.ui.theme.HearthTheme
import xyz.draumaz.hearth.ui.theme.WindowPalette

/**
 * Long-pressing a Hearth Quick Settings tile opens its entity's controls here, in a transparent
 * window over whatever app the user was in, instead of bringing Hearth forward. The window is
 * its own task (see the manifest) and draws a scrim and card in Compose, so the app underneath
 * stays visible; dismissing finishes this activity and returns straight to it.
 *
 * A camera tap or any long press arrives as `QS_TILE_PREFERENCES` with the tile's component; it resolves to
 * this activity only (MainActivity no longer declares the filter). An unbound tile shows the
 * picker, as it did in the app. The target is derived from settings by [slot] rather than pushed
 * through shared one-shot flows, so a repeated long press while the dialog is already up (a
 * second `onNewIntent`) can't clear or strand it.
 */
class TileDialogActivity : ComponentActivity() {
    private val vm: HearthViewModel by viewModels { HearthViewModel.factory(application as HearthApp) }
    private var slot by mutableStateOf<Int?>(null)

    private var origin by mutableStateOf<Rect?>(null)
    private var closing by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Over a dimmed app, light system-bar icons stay readable in both themes.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        disableWindowAnimations()
        origin = intent.sourceBounds
        slot = slotOf(intent)
        if (slot == null) {
            finish()
            return
        }
        setContent {
            val slotNow = slot ?: return@setContent
            val settings by vm.settings.collectAsStateWithLifecycle()
            // Until DataStore answers, the palette the app last used. WindowPalette.applyTheme
            // is skipped on purpose: it would replace the translucent dialog theme.
            val dynamic = settings?.dynamicColor ?: remember { WindowPalette.dynamic(this@TileDialogActivity) }
            HearthTheme(dynamicColor = dynamic) {
                ProvideHdr(this@TileDialogActivity) {
                    // Hold the scrim until settings tell us what the tile opens, so the scrim
                    // and card enter together instead of popping in after an empty window.
                    val s = settings
                    if (s != null) {
                        TileDialog(
                            vm = vm,
                            slot = slotNow,
                            entityId = s.qsTiles[slotNow],
                            origin = origin,
                            closing = closing,
                            onDismiss = {
                                // Hand touches back immediately, even while the card contracts.
                                window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
                                closing = true
                            },
                            onClosed = { finish() },
                            onOpenHearth = { entityId ->
                                val intent = Intent(this@TileDialogActivity, MainActivity::class.java)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                if (entityId != null) intent.putExtra(MainActivity.EXTRA_ENTITY, entityId)
                                startActivity(intent)
                                finish()
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Same slot keeps the current card; another slot swaps the card's content in place.
        val next = slotOf(intent) ?: run { finish(); return }
        window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        closing = false
        origin = intent.sourceBounds
        slot = next
    }

    /** The Compose scrim/card does all the motion; the platform window should not add its own. */
    private fun disableWindowAnimations() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    override fun finish() {
        super.finish()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun slotOf(intent: Intent): Int? {
        if (intent.action != TileServiceAction) return null
        val component = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName::class.java)
        } else {
            @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_COMPONENT_NAME)
        }
        return EntityTileService.slotOf(component)
    }

    internal companion object {
        const val TileServiceAction = "android.service.quicksettings.action.QS_TILE_PREFERENCES"
    }
}

@Composable
private fun TileDialog(
    vm: HearthViewModel,
    slot: Int,
    entityId: String?,
    origin: Rect?,
    closing: Boolean,
    onDismiss: () -> Unit,
    onClosed: () -> Unit,
    onOpenHearth: (String?) -> Unit,
) {
    // Start just above transparent so the renderer prepares the card with its
    // controls on the initial draw, before the animation clock starts.
    val progress = remember { Animatable(.04f) }
    LaunchedEffect(closing) {
        if (closing) {
            progress.animateTo(0f, tween(210))
            onClosed()
        } else {
            withFrameNanos { }
            progress.animateTo(1f, tween(320))
        }
    }
    // Choosing a device updates DataStore immediately. Keep the picker visible until it exits.
    var exitTarget by remember(slot) { mutableStateOf<String?>(null) }
    val dismiss = {
        exitTarget = entityId
        onDismiss()
    }
    BackHandler(onBack = dismiss)
    val shown = if (closing) exitTarget else entityId
    val scrim = MaterialTheme.colorScheme.scrim
    val fold = rememberPaneSplit()?.takeIf { it.gap > 0.dp }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize()
                .drawBehind { drawRect(scrim, alpha = .60f * progress.value) }
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = dismiss),
        )
        val pane = when {
            fold == null -> Modifier
            fold.stacked -> Modifier.padding(bottom = fold.end + fold.gap)
            else -> Modifier.padding(end = fold.end + fold.gap)
        }
        BoxWithConstraints(
            Modifier.fillMaxSize().then(pane).safeDrawingPadding().padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            val maxCardHeight = maxHeight
            val cardWidth = if (shown != null && opensCamera(shown)) {
                ((maxCardHeight - CameraHeader - DialogActions) * 16 / 9 + 48.dp).coerceIn(320.dp, DialogWidth)
            } else DialogWidth
            // The system usually owns the tile-to-window transition. Only travel from a
            // particular tile when the launcher actually supplied its bounds.
            val surface = MaterialTheme.colorScheme.surfaceContainerHigh
            var center by remember { mutableStateOf(Offset.Unspecified) }
            val trackOrigin = if (origin == null) Modifier else Modifier.onGloballyPositioned {
                center = it.positionOnScreen() + Offset(it.size.width / 2f, it.size.height / 2f)
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = surface,
                modifier = Modifier.widthIn(max = cardWidth)
                    .heightIn(max = if (shown == null) minOf(maxCardHeight, 560.dp) else maxCardHeight)
                    .then(trackOrigin)
                    .graphicsLayer {
                        val p = progress.value
                        val from = origin?.takeIf { !it.isEmpty && center.isSpecified }
                        val start = if (from == null) .76f else (from.width() / size.width).coerceIn(.1f, .8f)
                        scaleX = start + (1f - start) * p
                        scaleY = scaleX
                        translationX = if (from == null) 0f else (from.exactCenterX() - center.x) * (1f - p)
                        translationY = if (from == null) 0f else (from.exactCenterY() - center.y) * (1f - p)
                        alpha = (p * 1.6f).coerceAtMost(1f)
                    },
            ) {
                // Draw the controls from the first visible frame. A second transparent
                // layer deferred their first render until halfway through the expansion.
                Box(
                    Modifier.drawWithContent {
                        drawContent()
                        val veil = .65f * (1f - progress.value)
                        if (veil > 0f) drawRect(surface, alpha = veil)
                    }.animateContentSize(ExpressiveSprings.defaultSpatial(), alignment = Alignment.Center),
                ) {
                    if (shown != null) {
                        ControlsCard(shown, vm, dismiss, onOpenHearth = { onOpenHearth(shown) })
                    } else {
                        QsTilePickerContent(vm, slot, dismiss, dialog = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlsCard(
    entityId: String,
    vm: HearthViewModel,
    onDismiss: () -> Unit,
    onOpenHearth: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            val maxBigControl = if (opensCamera(entityId)) {
                (maxHeight - CameraHeader).coerceAtLeast(120.dp)
            } else {
                (maxHeight - Overhead).coerceIn(120.dp, 168.dp)
            }
            CompositionLocalProvider(
                LocalCompactControls provides true,
                LocalMaxBigControlHeight provides maxBigControl,
            ) {
                ControlContent(
                    entityId = entityId,
                    vm = vm,
                    modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
                    dialogHeader = true,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            TextButton(onClick = onOpenHearth) { Text("Open in Hearth") }
            Button(onClick = onDismiss, contentPadding = PaddingValues(horizontal = 16.dp)) { Text("Done") }
        }
    }
}

private val DialogWidth = 472.dp
private val Overhead = 216.dp
// The weighted content already excludes the action row when measuring the preview.
private val CameraHeader = 96.dp
private val DialogActions = 72.dp
