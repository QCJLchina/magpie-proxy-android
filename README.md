# Magpie Proxy for Android 17

**English** | [简体中文](README.zh-CN.md)

Native Android client for the [Magpie](https://github.com/yetone/magpie) local AI reverse proxy.
No WebView wrapper: every screen is implemented with Material 3 and drives Magpie's local HTTP API
(`127.0.0.1:3430/api/...`) directly.

## Features

- **Dashboard** - daemon lifecycle (start / pause / restart), live uptime, today's calls / tokens / models / failures, endpoint copy, recent call records.
- **Models & Providers** - provider list, routing groups, model catalog, enable / disable, connectivity test, model refresh, add or delete providers.
- **Plugin system** - bundled Bun 1.4.2 Android arm64 runtime so JS/TS plugins work on Android 17 without root, installed-plugin management, marketplace, builtin modules, plugin options, sign-in (form / API key / OAuth) and offline plugin listing from `plugins.json`.
- **Gateway keys** - LAN sharing, caller-key create / rename / copy / rotate / delete / monthly token limit.
- **Usage & logs** - today / 7d / 30d usage, model breakdown, request ledger and daemon log stream.
- **Settings** - encrypted config export/import, battery-optimization exemption, and Liquid Glass theme switching.

## Liquid Glass UI

The UI follows a light/dark [Android 17 Liquid Glass](https://developer.android.com/design) direction:

- floating translucent capsule top bar and bottom navigation dock
- multi-layer specular glass cards with rim highlight
- animated luminous backdrop with hardware `RenderEffect` blur (API 31+)
- `DayNight` theme: `res/values/` = light ice glass, `res/values-night/` = dark aurora glass
- default follows the system dark-mode setting; can be locked in **Settings -> Appearance**

## Architecture

```
app/src/main/java/com/magpie/proxy/
  api/       Magpie local HTTP client + JSON parsers + offline plugin store
  network/   loopback forward proxy that resolves DNS through the Android runtime
  service/   foreground daemon, process supervision, usage polling, config and backup
  ui/        Material 3 fragments, Liquid Glass components, theming
```

Parsing and protocol logic live in plain Java classes covered by JVM unit tests, so the app logic can be
verified without a device.

## Building

Requirements:

- JDK 17
- Android SDK with platform 35 and build-tools 35.0.0
- `arm64-v8a` device (the bundled native binaries are arm64-only)

```bash
./gradlew assembleRelease
```

Signing is read from `release-signing.properties`, which is **not** committed:

```properties
storeFile=/absolute/path/to/your.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Without that file the release build is produced unsigned.

### Build with GitHub Actions

Every push to `master` runs `.github/workflows/android-build.yml`:

1. Downloads `libmagpie.so` / `libmagpie_bun.so` from the `v1.5.0` release and verifies their SHA-256.
2. Runs `testDebugUnitTest`.
3. Builds a debug APK (always) and a signed release APK (when signing secrets are configured).
4. Publishes both as workflow artifacts under **Actions -> Android Build -> Artifacts**.

Pushing a tag such as `v1.6.0` additionally creates a GitHub Release with the signed APK attached.

To enable signed release builds, add these repository secrets under
**Settings -> Secrets and variables -> Actions**:

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Base64 of your `.jks` file: `base64 -w0 release.jks` |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | Key alias |
| `ANDROID_KEY_PASSWORD` | Key password |

Without those secrets the workflow still builds and uploads a debug APK.

For local builds, run `scripts/fetch-native-libs.ps1` once to download the two native libraries.

## Native binaries

The two arm64 binaries are **not** in the git history; download them from the repository's
**Releases** page and drop them into `app/src/main/jniLibs/arm64-v8a/` before building:

- `libmagpie.so` - the Magpie CLI bundled as a JNI library so Android will execute it
  (SHA-256 `6efeb797667faaf485328e7e67a5c0559e3fb00d8da419662bc183bcae13e4a8`)
- `libmagpie_bun.so` - Bun 1.4.2 `bun-linux-aarch64-android`, injected to Magpie as `MAGPIE_BUN`
  (SHA-256 `f2970336bfccf36e4e8a408b25c627122f210e941672f184198c31f4dbd377a0`)

Android 10+ blocks executing binaries from application-writable storage, so Bun must live in `nativeLibraryDir`.

## Tests

```bash
./gradlew testDebugUnitTest
```

The suite covers config command construction, migration archive safety, daemon phase handling, usage
snapshot parsing, Magpie API parsing and the offline plugin store.

## License and upstream

Original Android client code and UI are licensed under [MIT + No Capture (MITNC-1.1)](LICENSE). Third-party components retain their own licenses.

Magpie itself is a separate upstream project: <https://github.com/yetone/magpie>.
See that repository for its license, release binaries and documentation.

This repository only contains the Android client wrapper and its UI. It is not affiliated with or
endorsed by the Magpie upstream project.
