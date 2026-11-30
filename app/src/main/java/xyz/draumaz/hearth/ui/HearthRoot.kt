package xyz.draumaz.hearth.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.draumaz.hearth.ui.components.ExpressiveSprings
import xyz.draumaz.hearth.ui.components.LocalAmbientMotion
import xyz.draumaz.hearth.ui.components.LocalSpinPaused
import xyz.draumaz.hearth.ui.components.NavDestination
import xyz.draumaz.hearth.ui.components.NavPill
import xyz.draumaz.hearth.ui.controls.ControlSheet
import xyz.draumaz.hearth.ui.devices.DevicesScreen
import xyz.draumaz.hearth.ui.home.CameraFullscreen
import xyz.draumaz.hearth.ui.home.HomeScreen
import xyz.draumaz.hearth.ui.home.LocalSharedScope
import xyz.draumaz.hearth.ui.home.sharedCamera
import xyz.draumaz.hearth.ui.onboarding.ConnectScreen
import xyz.draumaz.hearth.ui.settings.SettingsScreen

enum class Tab { Home, Devices, Settings }

private val Destinations = listOf(
    NavDestination(Tab.Home, "Home", Icons.Outlined.Home, Icons.Rounded.Home),
    NavDestination(Tab.Devices, "Devices", Icons.Rounded.Devices),
    NavDestination(Tab.Settings, "Settings", Icons.Outlined.Settings, Icons.Rounded.Settings),
)

/**
 * Signed out: the connect screen. Signed in: the app. The swap scales through. [panel] is the
 * Quick Settings "Home" panel: just the home page, no navigation pill.
 */
@Composable
fun HearthRoot(vm: HearthViewModel, panel: Boolean = false) {
    val credentials by vm.credentials.collectAsStateWithLifecycle()
    val ambient = vm.settings.collectAsStateWithLifecycle().value?.ambientMotion ?: true
    // The Surface sets onSurface as the content colour, so plain Text reads in both themes.
    CompositionLocalProvider(LocalAmbientMotion provides ambient) { androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.surface) {
        AnimatedContent(
            targetState = credentials != null,
            transitionSpec = {
                (fadeIn(ExpressiveSprings.defaultEffects()) + scaleIn(ExpressiveSprings.slowSpatial(), 0.92f)) togetherWith
                    (fadeOut(ExpressiveSprings.fastEffects()) + scaleOut(ExpressiveSprings.slowSpatial(), 1.06f))
            },
            label = "signedIn",
        ) { signedIn ->
            if (signedIn) MainShell(vm, panel) else ConnectScreen(vm)
        }
    } }
}

@Composable
private fun MainShell(vm: HearthViewModel, panel: Boolean) {
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var sheetFor by rememberSaveable { mutableStateOf<String?>(null) }
    var camera by rememberSaveable { mutableStateOf<String?>(null) }
    // Kept after closing, so the full-screen view has something to show while it morphs away.
    var lastCamera by remember { mutableStateOf<String?>(null) }
    if (camera != null) lastCamera = camera

    val entities by vm.entities.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val homeGrid = rememberLazyGridState()
    val devicesGrid = rememberLazyGridState()
    val settingsList = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }

    // Idle spins hold still while anything scrolls (see LocalSpinPaused).
    val scrolling = remember {
        derivedStateOf { homeGrid.isScrollInProgress || devicesGrid.isScrollInProgress || settingsList.isScrollInProgress }
    }

    LaunchedEffect(vm) {
        vm.messages.collect { m ->
            val result = snackbar.showSnackbar(m.text, m.actionLabel, withDismissAction = m.actionLabel == null)
            if (result == SnackbarResult.ActionPerformed) m.action?.invoke()
        }
    }

    // Opened from a device control: cameras go full screen, everything else to its controls.
    val openRequest by vm.openRequest.collectAsStateWithLifecycle()
    LaunchedEffect(openRequest) {
        val id = openRequest ?: return@LaunchedEffect
        if (id.startsWith("camera.")) camera = id else sheetFor = id
        vm.consumeOpenRequest()
    }

    BackHandler(enabled = camera != null) { camera = null }
    BackHandler(enabled = camera == null && tab != Tab.Home) { tab = Tab.Home }

    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // Room for the pill, except in the panel, which has none.
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + if (panel) 0.dp else 64.dp + 20.dp

    SharedTransitionLayout(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        CompositionLocalProvider(LocalSharedScope provides this, LocalSpinPaused provides scrolling) {
            Box(Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                        (slideInHorizontally(ExpressiveSprings.defaultSpatial()) { it / 6 * dir } + fadeIn(ExpressiveSprings.defaultEffects()) + scaleIn(ExpressiveSprings.defaultSpatial(), 0.97f)) togetherWith
                            (slideOutHorizontally(ExpressiveSprings.defaultSpatial()) { -it / 6 * dir } + fadeOut(ExpressiveSprings.fastEffects()))
                    },
                    label = "tab",
                ) { t ->
                    when (t) {
                        Tab.Home -> HomeScreen(
                            vm = vm,
                            gridState = homeGrid,
                            expandedCamera = camera,
                            onExpandCamera = { camera = it },
                            onOpen = { sheetFor = it },
                            // The panel has no Devices tab to go to, so it opens the full app.
                            onBrowse = {
                                if (panel) context.startActivity(
                                    android.content.Intent(context, xyz.draumaz.hearth.MainActivity::class.java)
                                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                ) else tab = Tab.Devices
                            },
                            bottomPadding = bottom,
                            topPadding = top,
                        )
                        Tab.Devices -> DevicesScreen(
                            vm = vm,
                            gridState = devicesGrid,
                            onOpen = { sheetFor = it },
                            onCamera = { camera = it },
                            topPadding = top,
                            bottomPadding = bottom,
                        )
                        Tab.Settings -> SettingsScreen(vm, settingsList, top, bottom)
                    }
                }

                // A soft fade under the status bar, so content scrolling up under it stays legible.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(top + 12.dp)
                        .background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.surface.copy(alpha = 0f))))
                )

                SnackbarHost(
                    snackbar,
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = bottom),
                )

                AnimatedVisibility(
                    visible = camera == null && !panel,
                    enter = fadeIn(ExpressiveSprings.defaultEffects()) + scaleIn(ExpressiveSprings.bouncy(), 0.8f),
                    exit = fadeOut(ExpressiveSprings.fastEffects()) + scaleOut(ExpressiveSprings.fastSpatial(), 0.8f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(bottom = 20.dp),
                ) {
                    NavPill(
                        destinations = Destinations,
                        selected = tab,
                        onSelect = { tab = it },
                    )
                }

                AnimatedVisibility(
                    visible = camera != null,
                    enter = fadeIn(ExpressiveSprings.defaultEffects()),
                    exit = fadeOut(ExpressiveSprings.defaultEffects()),
                ) {
                    val id = camera ?: lastCamera
                    val entity = id?.let { entities[it] }
                    if (id != null && entity != null) {
                        CameraFullscreen(entity.nicknamed(vm.settings.collectAsStateWithLifecycle().value), vm, onClose = { camera = null }, modifier = Modifier.sharedCamera(id, this))
                    } else {
                        Box(Modifier.fillMaxSize().background(Color.Black))
                    }
                }
            }
        }
    }

    sheetFor?.let { id -> ControlSheet(id, vm, onDismiss = { sheetFor = null }) }
}
