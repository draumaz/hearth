package xyz.draumaz.hearth

import android.content.ComponentName
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import xyz.draumaz.hearth.tiles.EntityTileService
import xyz.draumaz.hearth.ui.HearthViewModel
import xyz.draumaz.hearth.ui.components.ExpressiveSprings
import xyz.draumaz.hearth.ui.components.ProvideHdr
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
 * The long press arrives as `QS_TILE_PREFERENCES` with the tile's component; it resolves to
 * this activity only (MainActivity no longer declares the filter). An unbound tile shows the
 * picker, as it did in the app. The target is derived from settings by [slot] rather than pushed
 * through shared one-shot flows, so a repeated long press while the dialog is already up (a
 * second `onNewIntent`) can't clear or strand it.
 */
class TileDialogActivity : ComponentActivity() {
    private val vm: HearthViewModel by viewModels { HearthViewModel.factory(application as HearthApp) }
    private var slot by mutableStateOf<Int?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Over a dimmed app, light system-bar icons stay readable in both themes.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        disableWindowAnimations()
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
                            onDismiss = { finish() },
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

    private companion object {
        const val TileServiceAction = "android.service.quicksettings.action.QS_TILE_PREFERENCES"
    }
}

@Composable
private fun TileDialog(
    vm: HearthViewModel,
    slot: Int,
    entityId: String?,
    onDismiss: () -> Unit,
    onOpenHearth: (String?) -> Unit,
) {
    // One progress drives both the scrim and the card, read in graphicsLayer so the animation
    // never recomposes the controls. Dismissal runs it backwards before finishing.
    val progress = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        // Let SystemUI finish collapsing the shade first; entering under the still-open shade
        // made the card slide over Quick Settings and then jump onto the app behind it.
        delay(180)
        progress.animateTo(1f, ExpressiveSprings.defaultSpatial())
    }
    val dismiss: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                progress.animateTo(0f, ExpressiveSprings.fastSpatial())
                onDismiss()
            }
        }
    }
    BackHandler { dismiss() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val maxCardHeight = maxHeight * 0.85f
        val cardInteraction = remember { MutableInteractionSource() }
        val slidePx = with(LocalDensity.current) { 96.dp.toPx() }
        // Scrim: tapping outside the card dismisses, like the system's tile dialogs.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress.value }
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f))
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = dismiss),
        )
        Box(
            Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val card = Modifier
                .widthIn(max = 560.dp)
                .graphicsLayer {
                    val p = progress.value
                    translationY = (1f - p) * slidePx
                    alpha = p
                }
                .clickable(cardInteraction, indication = null, onClick = {})
            if (entityId != null) {
                Surface(
                    shape = RoundedCornerShape(32.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = card.heightIn(max = maxCardHeight),
                ) {
                    ControlsCard(entityId, vm, onDismiss = dismiss, onOpenHearth = { onOpenHearth(entityId) })
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(32.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = card.heightIn(min = minOf(280.dp, maxCardHeight), max = maxCardHeight),
                ) {
                    QsTilePickerContent(vm, slot, onDismiss = dismiss, navBarPadding = false)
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
            // Same rules as the in-app sheet: compact controls when the room is short, and the
            // big control bounded so the whole card fits without pushing the buttons off.
            val compact = maxHeight < FullControlsHeight
            val maxBigControl = (maxHeight - Overhead).coerceAtLeast(120.dp)
            CompositionLocalProvider(
                LocalCompactControls provides compact,
                LocalMaxBigControlHeight provides maxBigControl,
            ) {
                ControlContent(
                    entityId = entityId,
                    vm = vm,
                    modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onOpenHearth) { Text("Open in Hearth") }
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    }
}

/** About what the tallest full-size controls need, as in ControlSheet. */
private val FullControlsHeight = 520.dp
private val Overhead = 216.dp
