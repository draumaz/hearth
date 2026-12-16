---
name: hearth-release
description: Build signed R8 release APKs for Hearth's phone and Wear OS apps, publish a GitHub Release with notes comparing changes since the previous version, and install and verify the release on the developer's Pixel phone and Pixel Watch. Use when cutting/publishing a new version, building release APKs, or installing R8 builds on the Pixel devices.
---

# Hearth Release

Build the R8-minified phone and Wear OS releases, publish a GitHub Release with notes comparing changes since the previous release, and install the release on the developer's Pixel phone and Pixel Watch.

### Preconditions

- Clean current branch synced with `origin` (`git status --short --branch`; default branch is `main`, active development has been on `expressive`), on JDK 17.
- `app/build.gradle.kts` and `wear/build.gradle.kts` both have the next `versionCode` (+1) and matching `versionName`; they must stay in step. Hearth has `:app`, `:shared` (protocol, not shipped separately) and `:wear`; build only `:app` and `:wear`.
- Release signing: both `:app` and `:wear` read the gitignored `keystore.properties` at the repo root with the same key. Without it release builds are left unsigned — stop and fix signing before distributing; phone and Wear companion must be signed with the same key or the Data Layer never pairs them. Never commit the keystore or passwords.
- `gh` is authenticated for the repo (`gh auth status`) and `adb` sees the devices (`adb devices -l`).

### 1. Build both release APKs

```bash
./gradlew :app:assembleRelease :wear:assembleRelease
```

This runs `minifyReleaseWithR8`, resource shrinking and `lintVitalRelease` for both modules.

Outputs:

- `app/build/outputs/apk/release/app-release.apk`
- `wear/build/outputs/apk/release/wear-release.apk`

### 2. Verify both APKs are signed with the same certificate

```bash
APKSIGNER=$(ls -d ~/Android/Sdk/build-tools/*/apksigner | sort -V | tail -1)
for f in app/build/outputs/apk/release/*.apk wear/build/outputs/apk/release/*.apk; do
  echo "== $f"
  "$APKSIGNER" verify --print-certs "$f" | grep -E "certificate SHA-256|DN"
done
```

The SHA-256 digest must match between phone and watch APKs.

### 3. Stage release assets

Match the existing naming (`hearth-<version>-release.apk` and `hearth-<version>-wear-release.apk`):

```bash
VERSION=1.0.1    # versionName from app/build.gradle.kts and wear/build.gradle.kts
mkdir -p dist
cp app/build/outputs/apk/release/app-release.apk "dist/hearth-${VERSION}-release.apk"
cp wear/build/outputs/apk/release/wear-release.apk "dist/hearth-${VERSION}-wear-release.apk"
```

### 4. Tag and publish the GitHub Release

Inspect what changed since the previous release tag so the notes summarise the delta honestly:

```bash
PREV=1.0.0      # previous release tag (`git tag --sort=-creatordate | head -1` or `gh release list -L 3`)
git log --oneline "${PREV}..HEAD"
```

Write the release notes to a temp file (e.g. `/tmp/opencode/release-notes-${VERSION}.md`). Hearth notes use a `### What's new since <prev>` heading with concise bullet highlights (or describe the initial feature set for a first release), plus a `### Downloads` section listing both APKs and noting the Wear companion needs the same signing key for Data Layer pairing.

Recent releases use bare tags (`1.0.0`, `1.0.1`) and a `Hearth <version>` title:

```bash
git tag "$VERSION"
git push origin "$VERSION"
gh release create "$VERSION" \
  "dist/hearth-${VERSION}-release.apk" \
  "dist/hearth-${VERSION}-wear-release.apk" \
  --title "Hearth ${VERSION}" \
  --notes-file "/tmp/opencode/release-notes-${VERSION}.md" \
  --latest
```

Verify the release and its assets (`isLatest` is not a valid `--json` field):

```bash
gh release view "$VERSION" --json tagName,name,isPrerelease,isDraft,publishedAt,url,assets
gh release list -L 3
```

### 5. Install the R8 releases on the Pixel phone and Pixel Watch

Discover serials from `adb devices -l` by model (`Pixel_9`, `Google_Pixel_Watch_2`) — serials change between sessions. Both devices install the same package id `xyz.draumaz.hearth`:

```bash
PIXEL=adb-52220DLAQ001KK-Yiyw5t._adb-tls-connect._tcp
WATCH=adb-39301RTJWNDEE7-kxlpmB._adb-tls-connect._tcp

# Phone
adb -s "$PIXEL" install -r "dist/hearth-${VERSION}-release.apk"
adb -s "$PIXEL" shell am start -n xyz.draumaz.hearth/.MainActivity
adb -s "$PIXEL" shell dumpsys package xyz.draumaz.hearth | grep -m2 -E "versionCode|versionName"

# Watch companion (same package id, same signing key)
adb -s "$WATCH" install -r "dist/hearth-${VERSION}-wear-release.apk"
adb -s "$WATCH" shell dumpsys package xyz.draumaz.hearth | grep -m2 -E "versionCode|versionName"
adb -s "$WATCH" shell cmd package resolve-activity --brief xyz.draumaz.hearth
adb -s "$WATCH" shell monkey -p xyz.draumaz.hearth -c android.intent.category.LAUNCHER 1
```

Confirm on both devices:

- Install prints `Success`.
- `dumpsys package` shows the new `versionCode` and `versionName` (no `-debug` suffix).
- Phone launches (`pidof xyz.draumaz.hearth` non-empty); watch activity resolves to `xyz.draumaz.hearth/.wear.MainActivity` and launches.

### 6. Commit follow-up docs

If this skill or other docs were edited after tagging, commit and push them on the current branch without moving the release tag. Keep `dist/` untracked/uncommitted (build artifact).

### Gotchas

- Release builds are minified + shrunk; verify R8 output on device (launch and check logcat) before announcing success.
- Debug builds use the `.debug` application id suffix; release uses `xyz.draumaz.hearth`. Installing release with `-r` replaces the user's release copy on each device.
- Never commit `keystore.properties` or any signing keystore/passwords.
