# AGENTS.md — Hearth

A native Android client for Home Assistant: Kotlin, Jetpack Compose, Material 3 Expressive.
Single `:app` module, package `xyz.draumaz.hearth`. Connects with a long-lived access token over
Home Assistant's WebSocket API; no WebView anywhere. GPL-3.0-or-later (the nav pill keeps
Kestrel's MIT notice, which is GPL-compatible).

## Commands and verification

```bash
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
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
  after it stops, backoff reconnect, instant retry on network return); mirrors all states into a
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
- `ha/Ptz` — camera pan/tilt/zoom, which HA has no service for: direction-named buttons on the
  camera's device first, then `onvif.ptz` / `tapo_control.ptz` by the camera's platform (from the
  entity registry). Shown as the glass dial (`ui/home/PtzPad`) in the full-screen camera.
- Camera nicknames live in `Settings.cameraNames`; `EntityState.nicknamed(settings)` applies them
  wherever a camera is shown on Home.
- `ui/HearthRoot` — connect screen vs. shell; tabs in an `AnimatedContent`, the nav pill, the
  control sheet, and the full-screen camera (shared bounds from the hero card).

## UI conventions

- Motion: `ExpressiveSprings` (Sustenance's tokens + `bouncy`/`jelly`). Anything that animates
  every frame reads its value in draw/graphicsLayer, never in composition.
- Idle spins use `rememberSpin` (from Lexeme): they slam to a stop while lists scroll
  (`LocalSpinPaused`) and when ambient motion is off (`LocalAmbientMotion`), and request no
  frames while stopped.
- Haptics go through `Haptics` (`rememberHaptics()`): tick, notch, toggle, thud, rise, spin,
  reject. Tile scrubs move in 1% steps with a detent (`notch`) at each quarter.
  Use the vocabulary rather than raw `HapticFeedbackType`s so the feel stays consistent.
- The navigation pill (`ui/components/NavPill.kt`) is Sustenance's, adapted from Kestrel's floating
  nav (MIT: keep the notice above `KestrelNavButton`). Glass (`Glass.kt`) is shared with
  Sustenance/Lexeme/Nickel: frosted on Android 17 QPR2, solid elsewhere.
- Comments explain *why*. Rethrow `CancellationException` before any generic catch.
