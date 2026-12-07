# VMTube

Modern all-in-one Android **YouTube & YouTube Music** player built with Jetpack Compose & Material You.

## Features

- **Instant Audio ↔ Video switching** synced to the exact playback timestamp
- **Custom YouTube-style video player**: double-tap ±10s, hold for temporary 2x speed, vertical brightness/volume gestures, pinch-to-zoom, screen lock & **Picture-in-Picture (PiP)**
- **Multi-provider real-time lyrics** sorted strictly *Syllable → Word → Synced → Plain* (LyricsPlus/Apple, Kugou KRC, NetEase, LRCLIB, Official Musixmatch API, YouTube Music) with **offline Japanese → Romaji** conversion and offline saving
- **Video subtitles** & **SponsorBlock** (streaming player & downloads)
- **Audio & Video downloads** (`MP4`/`MKV`/`WEBM`, `MP3`/`M4A`/`FLAC`/`WAV`/`OPUS`) with embedded metadata & HD cover art
- **Interactive drag-to-reorder queue** with continuous edge auto-scroll, swipe-to-play-next, context menus, and Local / YouTube / YT Music playlists
- **Optional Google account sync** (personalized recommendations, watch history, playlists, Like/Dislike)
- **Built-in in-app updater** supporting **GitHub Releases**, **IzzyOnDroid / F-Droid**, **Codeberg Releases**, and custom JSON manifests

## Installation & Updates

Download the latest signed APK from **[Releases](https://github.com/Mandingam2/VMTube/releases)**.  
VMTube checks this GitHub repository automatically for new releases (configurable under *Settings → App Updates*).

## Building from Source

- Android Studio (JDK 21 / JBR)
- Android SDK `compileSdk 37`, `minSdk 31`

```bash
./gradlew testDebugUnitTest assembleDebug
```

## License

Copyright (C) 2026 Mandingam2

VMTube is licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see the [LICENSE](LICENSE) file for details.
