# BitChord — Technology Stack

This document explains every major technology, framework, library, and tool used across BitChord, why it was chosen, where it lives, and how it interacts with the rest of the system.

---

## 1. Build & Language Ecosystem

| Technology | Version / Spec | Where Used | Purpose & Interaction |
| :--- | :--- | :--- | :--- |
| **Kotlin / KMP** | Kotlin `2.3.20` | `:shared`, `:sharedUi`, `:app`, `:tv`, `:wearos` | Primary language for all Android, TV, Wear OS, and shared multiplatform code. Targets JVM 17. |
| **Android Gradle Plugin (AGP)** | `8.10.1` (`compileSdk = 37`, `targetSdk = 36`, `minSdk = 26`; Wear `minSdk = 30`) | Root, `:app`, `:tv`, `:wearos`, `:shared`, `:sharedUi` | Builds APKs with ABI splits (`armeabi-v7a`, `arm64-v8a`, `x86_64`, universal), R8 shrinking, and CMake NDK integration. |
| **R8 Override** | `com.android.tools:r8:8.13.23` | Root `build.gradle.kts` | Overrides AGP's bundled R8 `8.10.9` to avoid a debug-mode D8 register-allocation `VerifyError` in `NowPlayingScreen` and to support Kotlin 2.3 `@Metadata`. |
| **Compose Multiplatform & Jetpack Compose** | CMP `1.10.3`, Compose BOM `2024.12.01`, Foundation `1.10.0` | `:sharedUi`, `:app`, `:tv`, `:wearos` (Wear Compose `1.6.2`) | Declarative UI across phone, TV, watch, and shared screens. |
| **C / C++17 & CMake + NDK** | CMake `3.22.1` | `native/`, `app/src/main/cpp/` | Compiles 6 native `.so` libraries with 16KB page-size alignment (`-Wl,-z,max-page-size=16384`). |
| **Go** | `1.27.0` (`go.mod`) | `backend/` | Powers the Listen Together & Live Presence server. |
| **TypeScript / React / Vite / pnpm** | TS `7.0`, React `19.3`, Vite `8.3`, pnpm `12.11.2`, Node `>=22` | `web/` (`app`, `extension`, `shared`) | Powers the BitChord web player and WXT Manifest V3 browser extension. |

---

## 2. Android & Kotlin Multiplatform Libraries

### Networking, Serialization & Extraction
- **Ktor (`3.5.2`)** (`ktor-client-core`, `okhttp`, `content-negotiation`, `serialization-kotlinx-json`, `websockets`): HTTP and WebSocket client in `:shared` and `:app` for InnerTube, lyrics providers, Spotify, Discord Gateway (`wss://gateway.discord.gg`), Listen Together (`wss://.../ws/parties/{code}`), Addon Auth, and Drive API.
- **kotlinx.serialization (`1.7.3` in `:shared`, `1.11.0` in `:app`)**: JSON serialization for API payloads, settings backups, Listen Together wire frames, and cached stats/analysis files.
- **InnerTubeX (`com.metrolist.innertubex`, `v0.7.0`)**: Primary YouTube Music stream resolver and InnerTube client integration (with QuickJS EJS cipher solving and BotGuard PoTokens).
- **NewPipeExtractor (`v0.26.3`)**: Fallback YouTube stream extractor; `app/build.gradle.kts` strips its `Utils.class` so `app/src/main/java/org/schabi/newpipe/extractor/utils/Utils.java` can override it.
- **Jsoup (`1.22.2`) & NanoJSON**: HTML scraping (Genius lyrics, Apple Music artist `serialized-server-data`, Megalobiz) and lightweight JSON parsing.
- **Protobuf JavaLite (`4.35.0`)**: Hand-rolled / lite protobuf communication (e.g., Spotify `canvaz-cache` fallback).
- **Rhino (`1.8.1`) & QuickJS (`quickjs-kt-android:1.0.14`)**: JS execution for YouTube player deciphering and sandboxed pluggable audio source modules (`ModuleManager` / `QuickJsExecutor`).

### Media, Audio & Native DSP
- **AndroidX Media3 (`1.11.0`)** (`exoplayer`, `session`, `common`, `datasource-okhttp`, `transformer`, `effect`, `exoplayer-hls`, `exoplayer-dash`): Core playback engine (`PlaybackService` `MediaLibraryService`, dual `ExoPlayer` crossfade, `WatchPlaybackService` on Wear OS, and `VideoTransformer`/video sharing).
- **Vendored FFmpeg (`librempeg` -> `libffmpegJNI.so`)**: Custom-built Media3 FFmpeg audio decoder supporting `ac4`, `alac`, `ac3`, `eac3`, `truehd`, `mlp`, `dca`, `flac`, `mp3`, `aac`, `vorbis`, `opus`, `pcm_alaw`, `pcm_mulaw`.
- **ONNX Runtime Android (`onnxruntime-android-1.28.0-automix.aar`)**: Custom size-reduced build (via `native/onnxruntime/build.sh`) running `beat_this_final0_q8.onnx` (beat/downbeat tracking) and `vocals_umxhq_int8.onnx` (vocal separation).
- **Oboe (`1.11.0`)**: Statically linked into `libbitchord_exclusive.so` with `OBOE_DISABLE_CONVERSION=ON` for AAudio exclusive bit-perfect DAC output.
- **libusb (`1.0.27`)**: Statically linked into `libbitchord_usb.so` with `LIBUSB_OPTION_NO_DEVICE_DISCOVERY` to wrap Android USB file descriptors for userspace UAC1/UAC2 isochronous audio.
- **Signalsmith Stretch (`1.3.2`) & Signalsmith Linear (`0.6.6`)**: Header-only MIT C++ libraries in `native/third_party/` used by `native/loopmix/` for real-time time-stretching and pitch-preserving DJ loop transitions.

### UI, Images & Effects
- **Coil 3 (`3.0.4`)** (`coil-compose`, `coil-network-okhttp`, `coil-svg`): Image loading, 100 MB disk cache, pixel sampling for `ArtworkPalette`, SVG rendering (artist signatures), and custom fetchers (`WebDavCoilAuth`, `SmbCoverFetcher`, `YouTubeThumbnailFallback`).
- **Haze (`1.3.1`)** (`haze`, `haze-materials`): Cross-platform frosted-glass blur effects (`optimizedHazeEffect` with 0.33x/0.18x input scaling).
- **AndroidX Palette (`1.0.0`)**: Artwork color extraction for `ArtworkPalette` and `TvComponents`.
- **SF Symbols Android (`1.1.1`)**, **ZXing Core (`3.5.3`)**, **Compose RichText (`0.20.0`)**: Iconography, QR generation/scanning, and Markdown/rich text rendering.

### Storage, Background Work, Security & Device Connectivity
- **AndroidX Security Crypto (`1.1.0-alpha06`)**: `EncryptedSharedPreferences` (`EncryptedPrefs`) backing `AuthStore`, `SourceRegistry`, `AddonAuth`, and `PartySecretStore`.
- **AndroidX WorkManager (`2.10.1`)**: Durable background workers (`DownloadRecoveryWorker`, `PlaylistSyncWorker`, `DriveBackupWorker`, `ScrobbleRetryWorker`).
- **SMBJ (`0.15.0`)**: SMB2 file browsing, cover art fetching, and streaming (`SmbClient`, `SmbDataSource`).
- **Google Play Services**:
  - `play-services-cast-framework:22.2.0` + `mediarouter:1.8.1` (Google Cast)
  - `play-services-wearable:20.0.1` + `wear-remote-interactions:1.1.0` (Wear OS DataLayer & remote intents)
  - `play-services-auth:21.3.0` (Google Drive `appDataFolder` authorization)
- **libadb-android (`3.1.1`) + Conscrypt (`2.5.3`) + BouncyCastle (`bcpkix-jdk18on:1.85`)**: Wireless ADB TLS pairing and APK installation from phone to Wear OS watch (`WatchInstaller`).

---

## 3. Backend (`backend/`)

- **Go `1.27.0`** + **`github.com/gorilla/websocket v1.5.3`**: Single-binary HTTP/WebSocket server with zero external database (pure in-memory state).
- **Caddy + systemd**: Production deployment stack on Ubuntu (Oracle Cloud Always Free `VM.Standard.E2.1.Micro`) with Cloudflare IP forwarding and `/healthz` watchdog, plus a `render.yaml` blueprint for Render.

---

## 4. Web & Extension (`web/`)

- **Web App (`@bitchord/app`)**: React `19.3`, TypeScript `7.0`, React Router `8.4`, TanStack Query `5.104`, TanStack Virtual `3.14`, Zustand `5.0`, Tailwind CSS v4, Shaka Player `4.16`, `youtubei.js` `18.1`, `googlevideo` `4.1`, `bgutils-js` `4.0`, `hls.js` `1.6`, `@uimaxbai/am-lyrics` `1.8`, `idb` `8.0`, `essentia.js` `0.1.3`, `onnxruntime-web` `1.30`, `signalsmith-stretch` `1.3.2`.
- **Browser Extension (`@bitchord/extension`)**: WXT `0.21` building MV3 extensions for Chromium (`externally_connectable`) and Firefox (`relay.content.ts` `window.postMessage`) with `declarativeNetRequest` header/CORS rules.
