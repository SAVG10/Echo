<div align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png" alt="Echo Logo" width="112" />

  # Echo

  <p align="center">
    <strong>A 100% offline, local-first Android music player built with Kotlin, Jetpack Compose, Media3, and custom audio DSP.</strong>
  </p>

  <p align="center">
    <a href="LICENSE">
      <img src="https://img.shields.io/badge/License-GPLv3-blue.svg?style=for-the-badge" alt="GNU GPL v3.0" />
    </a>
    <img src="https://img.shields.io/badge/Offline-100%25_Local-7C3AED?style=for-the-badge" alt="100% Local & Offline" />
    <img src="https://img.shields.io/badge/Platform-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android" />
    <img src="https://img.shields.io/badge/Kotlin-2.0.20-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" />
    <img src="https://img.shields.io/badge/Jetpack_Compose-UI-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  </p>

  <p align="center">
    <strong>Version 1.0.0</strong> · Developed by <strong>SAVG10</strong>
  </p>
</div>

---

**Echo** combines the fluid animations, glassmorphic controls, and audio engine of **Obsidian Music** with the clean local library and folder browsing experience of **Lotus** — stripped of online feeds, accounts, and network permissions so your music stays strictly on your device.

## Features

### Pure Local Library & Folder Browsing
- **Complete Offline Tabs:** Browse **Tracks**, **Folders**, **Albums**, **Artists**, **Genres**, and **Playlists** directly from Android `MediaStore`.
- **Lotus-Style Folder Cards & Grid/List Toggle:** Switch between **2×2 cover mosaic cards** with track count bubbles and compact rows.
- **Persistent Drag-and-Drop Reordering:** Grab the `=` handle on any track inside a folder, album, artist, or genre to smoothly reorder songs (neighbors glide aside with spring physics and settle with one haptic click on drop). Custom order is saved across restarts and respected by **Play** and **Shuffle**.
- **In-App File Management:**
  - **Rename file** (keeps the extension locked, optional song title update, duplicate-name validation, Android 11+ `createWriteRequest` support).
  - **Delete from device** (official system confirmation sheet on Android 11+) with automatic cleanup from the active queue, currently playing state, all virtual playlists (including Liked Songs), and saved custom orders.
- **Sorting & Filtering:** Sort by Title, Artist, Album, Track Number, Duration, Date Modified, or Track Count (ascending/descending), with instant local search across tracks, folders, albums, and artists.
- **Track Info Sheet:** Full local metadata view including album, artist, album artist, genre, year, track number, format, bitrate, size, modified date, folder, and file path.

### AMOLED Obsidian Player & Audio
- **Cold AMOLED Obsidian Glass UI:** Deep `#000000` black-ice player surface with smoked-glass floating navigation dock, fluid mini-player-to-full-player morph transition, elastic overscroll, tactile haptics, and clean classic fade/slide track transitions.
- **One-Tap Sleep Timer & Live Tracker:** Dedicated Sleep Timer button right on the player's bottom action row, plus a live ticking countdown pill (`MM:SS` / `HH:MM:SS` or `End of track`) under **Now Playing**.
- **Loop Folder Playback (ON by default):** Choose in **Settings → Library & Filters** whether folders loop back to the first track or stop when finished.
- **Audio DSP & Integration:** Media3 (ExoPlayer) playback, **Equalizer / JadOO DSP**, Dolby Atmos toggle, background `MediaSessionService`, lock-screen controls, and home-screen widgets.

### Notable Bug Fixes Over Upstream
- **Per-Track Embedded Cover Art:** Reads embedded artwork directly from each individual audio file via `MediaMetadataRetriever.getEmbeddedPicture()` first (`LocalAudioArtworkFetcher`), bypassing Android MediaStore's shared `albumart/<albumId>` and `loadThumbnail()` cache so tracks in the same folder no longer show identical cover art.
- **60+ Minute Duration Formatting:** Properly rolls minutes back to `00` after `59` and formats long tracks/mixes as `HH:MM:SS` via a shared `formatPlaybackDuration()` utility across the player and track info sheet.

### Library & Filter Settings
Configure everything under **Settings → Library & Filters**:
- **Folder filter mode:** Exclusive (scan all except excluded folders) or Inclusive (scan only selected folders + optional `/Music`).
- **Ignore short tracks** (< 30 seconds).
- **Refresh on app launch** & manual **Rescan library now**.
- **Loop folder playback**.
- **Grid view** toggle & **Default Music tab**.

## Privacy & Permissions

Echo is designed to be **100% offline**:
- **No `INTERNET` permission** — cannot access the network or phone home.
- **No `REQUEST_INSTALL_PACKAGES`**, **`RECORD_AUDIO`**, or OAuth redirect activities.
- **`android:allowBackup="false"`** — preferences and playlists stay strictly on your device.
- Only requests audio storage access (`READ_MEDIA_AUDIO` / `READ_EXTERNAL_STORAGE`), notifications, foreground media playback, vibration, wake lock, audio settings, and optional battery optimization exemption for uninterrupted playback.

## Tech Stack

- **Language:** Kotlin (`2.0.20`)
- **UI:** Jetpack Compose, Material 3, Haze (frosted/smoked glass blur), Coil (with custom `LocalAudioArtworkFetcher`)
- **Playback:** AndroidX Media3 (`ExoPlayer`, `MediaSessionService`)
- **Architecture & DI:** MVVM, Coroutines & StateFlow, Dagger Hilt, Room Database
- **Build:** Android Gradle Plugin (`8.9.1`), KSP, `minSdk 24`, `targetSdk 35`, `compileSdk 36`

## Building from Source

### Prerequisites
- **JDK:** 17 (or Android Studio's bundled JBR)
- **Android Studio** (recommended) or Android SDK CLI tools (`compileSdk 36`)
- *NDK/CMake are optional* — the native FLAC bridge is enabled automatically only if NDK `27.0.12077973` and CMake `3.22.1` are installed locally.

### Steps
1. Open `Echo` in **Android Studio**.
2. Let Gradle Sync finish.
3. Click **Run (▶)**, or build an APK from the terminal:
   ```powershell
   .\gradlew.bat assembleDebug
   ```
   The APK is output to `app\build\outputs\apk\debug\app-debug.apk`.
4. Install on your device via USB / `adb install -r app\build\outputs\apk\debug\app-debug.apk` (or transfer via Quick Share / LocalSend).

Echo uses `applicationId = "savg10.echo"` so it installs cleanly alongside both original apps.

## Diagnostics

To troubleshoot playback or device issues, open **Settings → About Us → Download App Logs** to export a local diagnostic report to your `Downloads` folder.

## Credits & License

Echo builds upon two open-source GPLv3 Android music players:
- **[Obsidian Music](https://github.com/Varun7009/Obsidian-Music)** — core UI, animations, player morph transitions, glassmorphism, and DSP foundation.
- **[Lotus](https://github.com/dn0ne/lotus)** — local library, folder browsing, sorting, filtering, and track info design inspiration.

Third-party dependency attributions are listed in [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).

Echo is released under the **GNU General Public License v3.0 (GPL-3.0)**. See [LICENSE](LICENSE) for details.
