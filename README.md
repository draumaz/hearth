# Hearth

A native Android client for [Home Assistant](https://www.home-assistant.io/), built with Kotlin,
Jetpack Compose and Material 3 Expressive. No WebView anywhere.

The official app mostly wraps Home Assistant's web frontend. Hearth draws everything itself, in
the spirit of Google Home or Apple's Home app: a big camera view, tiles for the things you use,
and plenty of springy motion and haptics so it feels alive under your thumb.

---

## Features

### Home
- **Cameras up front**: a large live card for your cameras (swipe between them). Long-press one
  to open it full screen, show only that camera, hide it, or give it a nickname, so
  "Tapo C200 SD Stream (Direct)" can just be "Apartment".
- **Full-screen camera**: a live MJPEG stream that grows out of the card. Pinch to zoom, and swipe
  down to send it back home. Cameras that can pan and tilt get a frosted, turning scallop dial
  under the picture (Reolink-style PTZ buttons, ONVIF and Tapo Control are understood).
- **Tiles**: tap the icon to act (toggle a lamp, lock a door, run a scene), and anywhere else on
  the tile for full controls.
  On a dimmable light or a fan, slide across the tile to set the level, with a firm detent at
  every 25%. The bulb warms and glows as it brightens, and a padlock swings as it locks.
- **At a glance**: chips for your home's connection, lights left on (tap to turn them all off,
  with Undo), unlocked locks and open covers.

### Controls
- Brightness, colour temperature and colour for lights; speed for fans; position for covers;
  thermostats with heat/cool modes; media players with artwork and volume; locks; scenes and
  scripts.
- Everything responds the moment you touch it and settles when Home Assistant confirms (or rolls
  back if it refuses).

### Tablets and foldables
- On a wide window or an unfolded foldable, Home puts your favourites beside a full-height camera
  and opens controls under the favourites, Devices opens controls in a pane beside the list,
  and Settings runs in two columns. Dual-screen devices split exactly at the hinge.

### Devices
- Every entity, by room, with search and filters. Star anything to put it on Home.

### Quick Settings
- In **Settings → Quick Settings**, assign a camera to any Hearth tile. Tap or long-press
  the tile to watch over your current app. Choose **Open in Hearth** for full screen or
  **Done** to return to what you were doing.
- Hearth provides Android's **device controls**, and the Home panel in Quick Settings opens
  Hearth itself rather than a grid of generic tiles.

### Wear OS
- Two tiles: a **controls tile** of up to six scalloped buttons, and a **camera tile** with a
  live view.
- **The watch never touches the network.** It has no `INTERNET` permission at all: every state,
  tap and camera frame goes through your phone over the Wearable Data Layer. That's deliberate:
  if your Home Assistant is only reachable over your phone's VPN (Tailscale and the like), the
  watch still works anywhere your phone does.
- Pick the tile's buttons and camera in **Settings → Watch**. Until you do, it shows your first
  favourites and the first camera on Home.

Hearth on Wear OS replaces [WristBridge](https://github.com/draumaz/wristbridge).

---

## Getting started

1. In Home Assistant, open your profile → **Security** → **Long-lived access tokens**, and create
   one.
2. In Hearth, enter your server's address (for example `http://homeassistant.local:8123`) and the
   token, or tap **Scan** and allow camera access to scan the token’s QR code. Hearth decodes the image on your device.
3. Hearth picks a few favourites to start; long-press the empty space below them on Home to
   arrange them, or tap **Add devices** there to add more.

The token is stored encrypted with an Android Keystore key and is never backed up.

---

## Building

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :shared:test   # phone app and tests
./gradlew :wear:assembleDebug                                       # Wear OS app
./gradlew :app:assembleRelease :wear:assembleRelease               # R8-optimized release builds
```

Release builds are signed from a gitignored `keystore.properties` in the repository root
(`storeFile`, `storePassword`, `keyAlias`, `keyPassword`); without it they're built unsigned.
The phone and watch apps share an application ID and **must be signed with the same key**, or the
Wearable Data Layer won't pair them.

## Tech

- Kotlin, Jetpack Compose, Material 3 Expressive (material3 1.5), dynamic colour
- Home Assistant's WebSocket API over OkHttp: one live session, state changes streamed, closed
  shortly after the app leaves the screen
- DataStore for settings, Android Keystore (AES-GCM) for the token
- Wear OS Tiles and ProtoLayout, Wear Compose, the Wearable Data Layer
- `minSdk 30`, `targetSdk 37`

Project layout: `:app` (the phone), `:wear` (the watch), `:shared` (the watch ↔ phone protocol).
[AGENTS.md](AGENTS.md) has the architecture and conventions in more depth.

## Credits

The navigation pill is adapted from [Kestrel](https://github.com/draumaz/kestrel)'s floating
navigation (MIT, © draumaz and Benny Barak).

## License

[GPL-3.0-or-later](LICENSE) © draumaz
