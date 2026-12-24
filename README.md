# Sintonia IPTV

Native Android & Android TV / Fire TV IPTV player built with Kotlin, Jetpack Compose, and Media3 (ExoPlayer).

> **Disclaimer:** Sintonia is strictly a media player. It does not provide, host, or include any IPTV playlists, channels, or media content.

## Features

- **Provider Support:** Connect via Xtream Codes API or M3U playlists with optional XMLTV EPG.
- **Android & TV First:** Responsive UI supporting both touchscreens and D-pad navigation (`androidx.tv.material`, Leanback launcher, Picture-in-Picture).
- **Live TV & EPG:** Program guide, channel variant grouping, catch-up playback, and program reminders.
- **Movies & Series:** VOD catalog with synopses, seasons/episodes, resume playback, and local recommendations.
- **Playback:** Media3 ExoPlayer with audio/subtitle track selection, aspect ratio controls, playback speed, and stream resilience policies.
- **Profiles & Parental Control:** Multiple user profiles, favorites, watch history, content curation, and PIN-protected parental locks.
- **LAN Sync:** Local network discovery (NSD) and peer-to-peer state merging across devices.
- **Encrypted Credentials:** Local storage backed by Room with encrypted provider credentials.

## Tech Stack

- **Language & UI:** Kotlin 2.0, Jetpack Compose (Material 3 + TV Material), Navigation Compose
- **Player:** AndroidX Media3 (ExoPlayer, HLS, OkHttp DataSource, MediaSession)
- **Persistence & Sync:** Room (with KSP & exported schemas), DataStore, WorkManager
- **Networking & DI:** Retrofit, OkHttp, Kotlinx Serialization, Coil, Hilt
- **Target:** Android API 24–35 (JDK 17)

## Building Locally

### Prerequisites

- JDK 17
- Android SDK (API 35)

On Windows, you can optionally provision a standalone JDK 17 + Android SDK toolchain using the included scripts:

```powershell
.\scripts\setup-toolchain.ps1
. .\scripts\env.ps1
```

### Build & Test

```bash
# Run unit tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug

# Build release APK
./gradlew assembleRelease
```

### Release Signing

Copy [`keystore.properties.example`](keystore.properties.example) to `keystore.properties` in the project root and fill in your keystore path, alias, and passwords. `keystore.properties` and `*.jks` files are excluded from version control via `.gitignore`.

## CI/CD & Automated Releases

GitHub Actions workflows are configured under `.github/workflows/`:

- **CI ([`ci.yml`](.github/workflows/ci.yml))**: Runs on every push and pull request to `main` (or manually). Executes unit tests (`testDebugUnitTest`), Android Lint (`lintDebug`), builds the debug APK (`assembleDebug`), and uploads test/lint reports and the debug APK as workflow artifacts.
- **Release ([`release.yml`](.github/workflows/release.yml))**: Triggers automatically when pushing a version tag (`v*`, e.g. `v2.1.0`) or manually via **Actions → Release → Run workflow**. Runs unit tests, builds the release APK, generates a `.sha256` checksum, and publishes a GitHub Release with auto-generated release notes.

### Creating a Release

```bash
git tag v2.1.0
git push origin v2.1.0
```

### Signed Releases in GitHub Actions (Optional)

To automatically sign release APKs in CI, add the following repository secrets under **Settings → Secrets and variables → Actions**:

| Secret | Description |
| --- | --- |
| `KEYSTORE_BASE64` | Base64-encoded `.jks` keystore file |
| `KEYSTORE_PASSWORD` | Keystore password (`storePassword`) |
| `KEY_ALIAS` | Key alias (`keyAlias`) |
| `KEY_PASSWORD` | Key password (`keyPassword`) |

Encode your keystore on Windows PowerShell:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("C:\path\to\sintonia-release.jks")) | Set-Clipboard
```

If these secrets are not configured, the release workflow still succeeds and publishes an unsigned release APK.
