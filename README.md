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
