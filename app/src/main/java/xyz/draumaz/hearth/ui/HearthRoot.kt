package xyz.draumaz.hearth.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Text
import androidx.compose.ui.unit.Dp
import xyz.draumaz.hearth.ui.components.HearthMark
import xyz.draumaz.hearth.ui.components.GlassSupported
import xyz.draumaz.hearth.ui.components.LocalSheetAnchor
import xyz.draumaz.hearth.ui.components.LocalSheetBackdrop
import xyz.draumaz.hearth.ui.components.SheetBackdrop
import xyz.draumaz.hearth.ui.components.SheetBackdropPane
import xyz.draumaz.hearth.ui.components.PaneSplit
import xyz.draumaz.hearth.ui.components.Panes
import xyz.draumaz.hearth.ui.components.rememberPaneSplit
import xyz.draumaz.hearth.ui.components.rememberHdrHeadroom
import xyz.draumaz.hearth.ha.EntityKind
import xyz.draumaz.hearth.ui.controls.ControlPane
import xyz.draumaz.hearth.ui.home.HomeCameras
import xyz.draumaz.hearth.ui.home.rememberHomeCameras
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
import androidx.compose.material3.BottomSheetDefaults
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
import androidx.compose.ui.graphics.graphicsLayer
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
    // Where the control sheet, the tile picker and any sheet a tab opens (Settings' watch
    // picker) are, so the app can frost what's under each (see SheetBackdrop). One apiece, in
    // case a tile opens one over another.
    val sheetBackdrop = remember { SheetBackdrop() }
    val pickerBackdrop = remember { SheetBackdrop() }
    val tabBackdrop = remember { SheetBackdrop() }
    // The bottom of Home's camera card, which every sheet's top lines up under.
    val sheetAnchor = remember { mutableStateOf<Float?>(null) }
    val tilePick by vm.tilePick.collectAsStateWithLifecycle()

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

    // Opened from Quick Settings (a tile or device control): always show Home behind the modal.
    val openRequest by vm.openRequest.collectAsStateWithLifecycle()
    LaunchedEffect(openRequest) {
        val id = openRequest ?: return@LaunchedEffect
        tab = Tab.Home
        if (id.startsWith("camera.")) {
            sheetFor = null
            camera = id
        } else {
            camera = null
            sheetFor = id
        }
        vm.consumeOpenRequest()
    }
    val homeRequest by vm.homeRequest.collectAsStateWithLifecycle()
    LaunchedEffect(homeRequest) {
        if (!homeRequest) return@LaunchedEffect
        tab = Tab.Home
        camera = null
        sheetFor = null
        vm.consumeHomeRequest()
    }

    // Wide windows and unfolded foldables: the list in one pane, and the cameras or the open
    // device's controls in the other (split at the fold or hinge, if there is one).
    val split = if (panel) null else rememberPaneSplit()
    val sideBySide = split != null && !split.stacked
    val controlsInPane = split != null && tab != Tab.Settings
    val homeCameras = rememberHomeCameras(vm)

    // Home's lit bulbs put the window into HDR, which lifts the whole screen's luminance. Hold
    // that level for as long as the shell is up, whatever tab is showing, so going to Devices or
    // Settings doesn't dim the screen and coming back doesn't flare it again. On Home the tiles
    // ask for the same, and the window takes the most anyone wants.
    val homeSettings by vm.settings.collectAsStateWithLifecycle()
    rememberHdrHeadroom {
        val pinned = homeSettings?.pinned ?: return@rememberHdrHeadroom 0f
        pinned.maxOfOrNull { id ->
            val e = entities[id]
            when {
                e == null || e.kind != EntityKind.Light -> 0f
                else -> vm.dragLevels[id] ?: if (e.state == "on") e.brightness ?: (if (e.optimistic) 0f else 1f) else 0f
            }
        } ?: 0f
    }

    BackHandler(enabled = camera != null) { camera = null }
    BackHandler(enabled = camera == null && tab != Tab.Home) { tab = Tab.Home }
    BackHandler(enabled = camera == null && controlsInPane && sheetFor != null) { sheetFor = null }

    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Room for the pill, except in the panel, which has none.
    val bottom = navBar + if (panel) 0.dp else 64.dp + 20.dp
    // Stacked across a hinge, the pill sits under the bottom pane, so the top one needs no room.
    val startBottom = if (split?.stacked == true) 16.dp else bottom

    SharedTransitionLayout(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        CompositionLocalProvider(LocalSharedScope provides this, LocalSpinPaused provides scrolling, LocalSheetBackdrop provides tabBackdrop, LocalSheetAnchor provides sheetAnchor) {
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
                    val selected = sheetFor.takeIf { controlsInPane }
                    // With a camera beside them, Home's controls open under the favourites so
                    // the camera stays up; without one, in the pane where it would be.
                    val inline = selected.takeIf { homeCameras.isNotEmpty() }
                    when (t) {
                        Tab.Home -> TwoPanes(split, end = { EndPane(t, split!!, selected.takeIf { inline == null }, vm, top, bottom, camera, { camera = it }, { sheetFor = null }) }) { HomeScreen(
                            vm = vm,
                            gridState = homeGrid,
                            expandedCamera = camera,
                            onExpandCamera = { camera = it },
                            onOpen = { sheetFor = it },
                            bottomPadding = if (split != null) startBottom else bottom,
                            topPadding = top,
                            showCameras = split == null,
                            selected = selected,
                            roomy = split != null,
                            inlineControls = inline,
                            onCloseControls = { sheetFor = null },
                        ) }
                        Tab.Devices -> TwoPanes(split, end = { EndPane(t, split!!, selected, vm, top, bottom, camera, { camera = it }, { sheetFor = null }) }) { DevicesScreen(
                            vm = vm,
                            gridState = devicesGrid,
                            onOpen = { sheetFor = it },
                            onCamera = { camera = it },
                            topPadding = top,
                            bottomPadding = if (split != null) startBottom else bottom,
                            selected = selected,
                            cameraOpen = camera != null,
                        ) }
                        Tab.Settings -> SettingsScreen(vm, settingsList, top, bottom, split)
                    }
                }

                // A soft fade under the status bar, so content scrolling up under it stays legible.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(top + 12.dp)
                        .background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.surface.copy(alpha = 0f))))
                )

                // Side by side, the pill and snackbars keep to the start pane: centred on a
                // whole dual-screen window, they'd sit on the hinge.
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .then(if (sideBySide) Modifier.width(split!!.start) else Modifier.fillMaxWidth()),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    // The camera view is transparent: a snackbar would show through it, so it
                    // fades out of the way while one is up.
                    AnimatedVisibility(
                        visible = camera == null,
                        enter = fadeIn(ExpressiveSprings.fastEffects()),
                        exit = fadeOut(ExpressiveSprings.fastEffects()),
                    ) {
                        SnackbarHost(snackbar, Modifier.padding(bottom = bottom))
                    }
                    AnimatedVisibility(
                        visible = camera == null && !panel,
                        enter = fadeIn(ExpressiveSprings.defaultEffects()) + scaleIn(ExpressiveSprings.bouncy(), 0.8f),
                        exit = fadeOut(ExpressiveSprings.fastEffects()) + scaleOut(ExpressiveSprings.fastSpatial(), 0.8f),
                        modifier = Modifier
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(bottom = 20.dp),
                    ) {
                        NavPill(
                            destinations = Destinations,
                            selected = tab,
                            onSelect = {
                                tab = it
                                // The controls pane belongs to the list beside it.
                                if (split != null) sheetFor = null
                            },
                        )
                    }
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
                        Box(Modifier.fillMaxSize())
                    }
                }

                // Last, so it frosts everything the sheet can cover.
                if (GlassSupported && sheetFor != null && !controlsInPane) {
                    SheetBackdropPane(sheetBackdrop, BottomSheetDefaults.ExpandedShape)
                }
                if (GlassSupported && tilePick != null) {
                    SheetBackdropPane(pickerBackdrop, BottomSheetDefaults.ExpandedShape)
                }
                // Empty until a tab's glass sheet reports where it is.
                if (GlassSupported) SheetBackdropPane(tabBackdrop, BottomSheetDefaults.ExpandedShape)
            }
        }
    }

    if (!controlsInPane) sheetFor?.let { id ->
        CompositionLocalProvider(LocalSheetBackdrop provides sheetBackdrop, LocalSheetAnchor provides sheetAnchor) { ControlSheet(id, vm, onDismiss = { sheetFor = null }) }
    }

    // A Quick Settings tile's entity, chosen from Settings or from the unbound tile itself.
    tilePick?.let { slot ->
        CompositionLocalProvider(LocalSheetBackdrop provides pickerBackdrop, LocalSheetAnchor provides sheetAnchor) {
            xyz.draumaz.hearth.ui.settings.QsTilePicker(vm, slot, onDismiss = { vm.pickTile(null) })
        }
    }
}

/** [start] alone, or beside [end] when the window is [split]. */
@Composable
private fun TwoPanes(split: PaneSplit?, end: @Composable () -> Unit, start: @Composable () -> Unit) {
    if (split == null) start() else Panes(split, start = { start() }, end = { end() })
}

/**
 * The pane beside Home or Devices: the open device's controls, or else Home's cameras, or a
 * hint. Side by side it lines up with the list's top; stacked, it sits above the pill.
 */
@Composable
private fun EndPane(
    tab: Tab,
    split: PaneSplit,
    selected: String?,
    vm: HearthViewModel,
    top: Dp,
    bottom: Dp,
    camera: String?,
    onCamera: (String) -> Unit,
    onClose: () -> Unit,
) {
    val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val padding = if (split.stacked) PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottom + 8.dp)
    else PaddingValues(start = 12.dp, end = 24.dp, top = top + 20.dp, bottom = navBar + 24.dp)
    val cameras = rememberHomeCameras(vm)
    // The full-screen camera carries no background: the pane's content fades out from under it,
    // as on Home and Devices, and back in when it closes.
    val pageFade by animateFloatAsState(if (camera == null) 1f else 0f, ExpressiveSprings.defaultEffects(), label = "endPaneFade")
    AnimatedContent(
        targetState = selected,
        transitionSpec = {
            (fadeIn(ExpressiveSprings.defaultEffects()) + scaleIn(ExpressiveSprings.defaultSpatial(), 0.94f)) togetherWith
                (fadeOut(ExpressiveSprings.fastEffects()) + scaleOut(ExpressiveSprings.fastSpatial(), 0.96f))
        },
        contentKey = { it != null },
        label = "endPane",
        modifier = Modifier.fillMaxSize().padding(padding).graphicsLayer { alpha = pageFade },
    ) { id ->
        when {
            id != null -> AnimatedContent(id, transitionSpec = { fadeIn(ExpressiveSprings.defaultEffects()) togetherWith fadeOut(ExpressiveSprings.fastEffects()) }, label = "controls") {
                ControlPane(it, vm, onClose)
            }
            // The camera fills the pane, a window onto the room beside the favourites.
            tab == Tab.Home && cameras.isNotEmpty() -> HomeCameras(vm, camera, onCamera, Modifier.fillMaxSize(), fill = true)
            else -> PaneHint()
        }
    }
}

@Composable
private fun PaneHint() {
    androidx.compose.material3.Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            HearthMark(Icons.Rounded.TouchApp, size = 72.dp)
            Spacer(Modifier.height(16.dp))
            Text("Tap a device for its controls", style = MaterialTheme.typography.titleMediumEmphasized)
            Text(
                "They open here, beside the list.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
