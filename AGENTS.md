# AGENTS.md — Hearth

A native Android client for Home Assistant: Kotlin, Jetpack Compose, Material 3 Expressive.
`:app` (the phone, package `xyz.draumaz.hearth`), `:wear` (Wear OS tiles) and `:shared` (the
watch <-> phone protocol, plain Kotlin). Connects with a long-lived access token over
Home Assistant's WebSocket API; no WebView anywhere. GPL-3.0-or-later (the nav pill keeps
Kestrel's MIT notice, which is GPL-compatible).

## Commands and verification

```bash
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest :shared:test
./gradlew :wear:assembleDebug :wear:lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb -s <watch> install -r wear/build/outputs/apk/debug/wear-debug.apk
adb shell am start -n xyz.draumaz.hearth.debug/xyz.draumaz.hearth.MainActivity
```

- Same toolchain as Sustenance/Lexeme: AGP 9.5.2, Kotlin 2.4.21, Gradle 9.9.2, compileSdk 37.2,
  Compose BOM 2026.11.01 (material3 1.5.0), minSdk 30 (VibrationEffect compositions).
- The debug build installs beside a release one (`.debug` suffix). The device is usually the
  user's own phone: screenshots are fine, don't send input taps without asking.
- Unit tests cover the pure logic (`app/src/test`): entity parsing, state labels, URLs, QR parsing.

## Architecture

- `HearthApp` is the DI container (`ha`, `settings`, `credentials`, `by lazy`); no DI framework.
- `ha/HaSocket` — one authenticated WebSocket session (auth → `supported_features` coalescing →
  id-matched commands, events channel). Single-use; `HaRepository` opens a new one per connect.
- `ha/HaRepository` — the session's lifecycle (open while the process is started, closed 15 s
  after it stops, backoff reconnect, instant retry on network return or on coming back on screen,
  where backoff never waits past 4 s); mirrors all states into a
  HashMap on a single-threaded dispatcher and publishes snapshots at most every 48 ms.
  `call(..., predict)` shows an optimistic state immediately and rolls it back on failure or if
  HA never confirms within 6 s. Cameras: `camera_proxy` stills (server-scaled) and
  `camera_proxy_stream` MJPEG (frames conflated, never queued).
- `data/CredentialStore` — token sealed with an Android Keystore AES-GCM key (security-crypto is
  deprecated); no backups. `data/SettingsStore` — DataStore: pinned ids (null = not yet chosen,
  so first run picks defaults), hero cameras (null = all), refresh, ambient motion, dynamic colour.
- `ui/HearthViewModel` — tap semantics per `EntityKind`, slider calls throttled per entity (one in
  flight, newest waiting value wins), thermostat steps debounced, all-lights-off with Undo.
- `controls/HearthControlsService` — Android device controls (Quick Settings "Home" tile): one
  control per entity, zoned by room, the pinned favourites suggested first. It reads the same
  live state and calls the same optimistic `call()` as the app, and holds the session open
  (`HaRepository.hold()`) while the panel is up. A long press deep-links into the entity's
  controls via `MainActivity.EXTRA_ENTITY`. Locks and garage/gate/door covers require unlock.
  Its `PanelActivity` (the real app in the QS panel) stops drawing as SystemUI dismisses it:
  SystemUI's slide is followed by the shell's default task slide, which no animation override
  reaches, so an invisible window is the only way to keep it from showing.
- `tiles/EntityTileService` — Quick Settings tiles "Hearth 1"–"Hearth 6" (`EntityTile1..6`): a
  fixed set, since Android only offers tiles the manifest declares. Each is bound to one on/off
  entity (light, fan, `EntityKind.Toggle`, lock) in `Settings.qsTiles`, chosen from Settings →
  Quick Settings or by tapping an unbound tile (`MainActivity.EXTRA_TILE_SLOT` → `QsTilePicker`,
  Home's favourites first). While visible a tile holds the session and mirrors the entity; a tap
  flips the tile at once and decides on/off from what the tile showed, so the optimistic `call()`
  goes out as soon as the session is authenticated and subscribed (`HaRepository.awaitReady`), not
  after the full state list. A lock tile showing unlocked locks at once, even from the lock screen (locking only
  secures); unlocking waits for its live state and an unlock, run on whichever comes first of
  `unlockAndRun`'s callback (held back while the tile is unbound) and `ACTION_USER_PRESENT`
  (`tiles/UnlockWatch`). The tap's work runs under `ha/KeepAlive` (an expedited
  job): SystemUI's binding doesn't lift the process out of cached, so once the shade closes it
  would be frozen mid-call. A kept session that's gone quiet is pinged when a tile holds it, so a
  tap doesn't go down a socket that died while the process was frozen. A long press arrives as `QS_TILE_PREFERENCES` and opens the entity's controls in a translucent dialog activity over the app the user was in, without bringing Hearth forward.
  Tile icons are the app's own `ImageVector`s, rendered to bitmaps (`TileIcons`).
- `widgets/HomeWidgets` — home screen widgets, the phone's versions of the watch's two tiles
  (RemoteViews, no Glance). Controls (`ControlsWidget`): the watch's scallops and glyphs (copied
  into `res/drawable` as `widget_scallop_*` / `ic_ha_*`; glyphs are fractional `inset`s so both
  ImageViews `fitCenter` to one square), laid out by `widgetGrid` for whatever shape the widget
  is; a tap runs `ha/quickAction` (shared with `WatchBridge`), shown at once via a pending guess.
  Redrawn live whenever the session is open; last states cached so a cold process doesn't blank
  them. Camera (`CameraWidget`): an HTTP still (no session needed) stored in `filesDir`, name
  badge, Live (`EXTRA_ENTITY` → full-screen camera) and Refresh. Colours are resolved for both
  themes and applied with `setColorInt` (12+), so dark mode needs no redraw. Picks live in
  `Settings.widgetEntities` / `widgetCamera`, defaulting like the watch's.
- `ha/Ptz` — camera pan/tilt/zoom, which HA has no service for: direction-named buttons on the
  camera's device first, then `onvif.ptz` / `tapo_control.ptz` by the camera's platform (from the
  entity registry). Shown as the glass dial (`ui/home/PtzPad`) in the full-screen camera.
- Camera nicknames live in `Settings.cameraNames`; `EntityState.nicknamed(settings)` applies them
  wherever a camera is shown on Home.
- Home's favourites (`ui/home/FavouritesGrid`) are their own layout, not grid items: packed
  first-fit (`packTiles`, unit-tested) onto cells twice as fine as the tile columns, each tile
  `Settings.tileSpans` wide and tall (default 2×1). There's no title or Edit button over them: a long
  press in the empty space below the last item starts arranging (frame, resize handles,
  long-press reordering, a Done bar; Back ends it too), and "Add devices" there opens
  `AddToHomeSheet`, which adds and removes pinned entities in place without leaving Home. A tile picks `TileLayout` Row / Stacked (tall) / Compact (one cell);
  its corner radius is capped at a one-row tile's, so tall tiles stay rounded rectangles.
- `HearthViewModel.dragLevels` holds a brightness or fan speed while a finger drags it (any
  slider or scrub), so every view of that entity follows the finger frame by frame instead of
  stepping with each throttled call. A lit light's tile glows past its edges, in its colour, by
  brightness.
- Home's backdrop (`HomeBackdrop`) is a faint dot grid that drifts with scroll only; it never
  animates by itself; with `Settings.sunArc` on (off by default) it adds a faint dotted sun path
  (`SunPath`, from `sun.sun`) in Home's empty space below the tiles. Devices sections fold (`Settings.collapsedSections`, per Types/Rooms view).
- A sheet's big control (light slider, switch, lock) shares one height (`bigControlHeight`).
  On/off-only things get `BigToggle`, a rocker whose plate tips about its middle (I/O marks,
  lit and shaded halves); a light's glows like its tile. Slider ends (0 % / 100 %) play
  `Haptics.extreme`, the heaviest effect, so off and full feel like the switch they are.
- The full-screen camera takes predictive back (`PredictiveBackHandler`) on the same
  layout-based shrink as its swipe-down, so committing morphs into the card from mid-gesture.
  Zoomed in, a released pan glides on Android's fling curve and bounces off the picture's edges.
  Home's camera card swaps frames without a crossfade; the LIVE dot blinks per frame instead.
  Each frame's average colour and luminance (`toneOf`) light a glow behind the pager, eased
  between frames. Every glow is scaled by one `GlowScale`, so tile and camera stay in proportion.
- Home's place chip stays quiet through a reconnect after a drop (spinner only) and calls it
  offline only after 12 s; Settings still shows the real state.
- `ui/theme/WindowPalette` keeps the window background and splash (what shows before Compose's
  first frame, e.g. as the QS panel opens) in the palette about to be drawn: wallpaper colours by
  default, `Theme.Hearth.Warm` when the user turned them off (mirrored to SharedPreferences, as
  DataStore can't be read that early).
- `ui/HearthRoot` — connect screen vs. shell; tabs in an `AnimatedContent`, the nav pill, the
  control sheet, and the full-screen camera (shared bounds from the hero card).
- Large screens (`ui/components/Panes.kt`, from Sustenance): `rememberPaneSplit()` splits a
  wide window (≥ 840dp, ≥ 480dp tall) or an unfolded foldable at its fold/hinge (stacked across
  a horizontal one; Surface Duo-style hinges get a gutter). Home: favourites beside the camera,
  which fills its pane; a tap's controls open under the favourites (`ControlPane(inline)`) so the
  camera stays up. Devices: list beside the controls pane (or a hint). Settings: two columns.
  The nav pill and snackbars keep to the start pane so nothing sits on a hinge. Unsplit, Settings
  keeps to a readable width and the camera card to a height that fits a short window.

## Wear OS (ported from WristBridge, which Hearth replaces)

- `:wear` has **no INTERNET permission, on purpose**: it never talks to Home Assistant. Every
  request goes to the phone over the Wearable Data Layer (`MessageClient` commands under
  `/hearth/v1/cmd/`, `DataClient` items for config, states and camera frames), and the phone
  answers through its own network, so a server reachable only over the phone's VPN (Tailscale)
  works on the wrist. Keep it that way.
- Both apps share an applicationId (`xyz.draumaz.hearth`, `.debug` for debug) and must be signed
  with the same key, or the Data Layer won't pair them.
- Phone side: `watch/WatchRelayService` (wakes for the watch's messages) hands off to the
  process-wide `watch/WatchBridge`. That pushes `WatchConfig` as settings change, and per request
  holds the HA session for a 45 s live window, pushing the watch's states as they change. Taps use
  the app's optimistic `call()`; camera frames are server-scaled, then downscaled and recompressed
  (`WatchFrames`) to fit Bluetooth.
- Settings → Watch picks the controls tile's buttons (default: the first controllable
  favourites), the camera tile's camera (default: the first on Home), picture size and refresh.

## UI conventions

- Motion: `ExpressiveSprings` (Sustenance's tokens + `bouncy`/`jelly`). Anything that animates
  every frame reads its value in draw/graphicsLayer, never in composition.
- Idle spins use `rememberSpin` (from Lexeme): they slam to a stop while lists scroll
  (`LocalSpinPaused`) and when ambient motion is off (`LocalAmbientMotion`), and request no
  frames while stopped.
- Haptics go through `Haptics` (`rememberHaptics()`): tick, notch, toggle, power, thud, press,
  spin, reject. `power` (a device on/off): off is the nav pill's tap, on a heavier
  click-and-thud; `toggle` is for settings. Tile scrubs move in 1% steps with a detent (`notch`)
  at each quarter.
  Use the vocabulary rather than raw `HapticFeedbackType`s so the feel stays consistent.
- The navigation pill (`ui/components/NavPill.kt`) is Sustenance's, adapted from Kestrel's floating
  nav (MIT: keep the notice above `KestrelNavButton`). Glass (`Glass.kt`) is shared with
  Sustenance/Lexeme/Nickel: frosted on Android 17 QPR2, solid elsewhere. A bottom sheet has its
  own window, where glass has nothing to blur: `GlassBottomSheet` (control sheet, tile and watch
  pickers, camera menu) is a see-through tint, and `HearthRoot` draws a glass pane under it
  (`SheetBackdrop`, one per sheet), so only what the sheet covers frosts. Every sheet is the
  same height, its top just under Home's camera card (`LocalSheetAnchor`, measured by Home);
  control sheets switch to `LocalCompactControls` when that's too short for the full controls.
- HDR (`Hdr.kt`, Android 14+ with headroom): a lit bulb asks its own window (a sheet's is
  separate) for HDR and draws past SDR white. On 15+ the request is graded
  (`desiredHdrHeadroom`, from none at 0% to the display's most at 100%), so the screen brightens
  with the level; 14 can only switch, so it does past half brightness. Compose's gradients and tint filters
  are 8-bit, so `BulbIcon` uses a platform `RadialGradient` with colour longs and a `SrcIn` fill.
- Comments explain *why*. Rethrow `CancellationException` before any generic catch.
