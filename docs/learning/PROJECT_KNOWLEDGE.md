# BitChord — Consolidated Project Knowledge (AI Onboarding Reference)

This file is a dense, high-signal reference for future AI sessions working on **BitChord**. All facts below were directly observed in the repository.

---

## 1. Identity & Build Facts
- **App**: BitChord (`v1.10.1`, `versionCode = 43`, GPLv3) — multi-platform YouTube Music client & audiophile player.
- **Build System**: Gradle `8.11.1`, AGP `8.10.1`, Kotlin `2.3.20`, Compose Multiplatform `1.10.3`, R8 overridden to `8.13.23` in root `build.gradle.kts` (fixes debug D8 register-allocation `VerifyError` in `NowPlayingScreen`). **No `gradle/libs.versions.toml`** — versions are inline in `*.gradle.kts`.
- **Android SDK**: `compileSdk = 37` (`app` & `tv`), `targetSdk = 36`, `minSdk = 26` (`30` on `wearos`). JDK 17 required.
- **Conditional Inclusion (`settings.gradle.kts`)**: `:shared` and `:sharedUi` always build; `:app`, `:tv`, `:wearos` are included only when `local.properties` (`sdk.dir`), `ANDROID_HOME`, or `ANDROID_SDK_ROOT` points to an Android SDK.
- **Flavors & BuildTypes**: `dev` (`com.dev.bitchord`) & `prod` (`com.music.bitchord`); `debug`, `release` (R8 `-dontobfuscate` + resource shrink), `benchmark` (R8 + debug key + `.benchmark` suffix).
- **TV Source Overlay (`tv/build.gradle.kts`)**: `:tv` compiles `../app/src/main/{java,res,assets,jniLibs}` directly and excludes only `WearBridge.kt` and `WatchInstaller.kt` (replacing them with no-op stubs).
- **Wear Coupling (`wearos/build.gradle.kts`, `app/build.gradle.kts`)**: `:wearos` shares `:app`'s `applicationId`s and signing key (required by Wearable Data Layer), compiles `wearos/protocol/.../WearProtocol.kt`, and is embedded into `:app` as `assets/wear/BitChordWear.apk` + `.sha256` via `BundleWearApk`.

---

## 2. Architecture & Key Entry Points
- **No Hilt/Koin/Room/NavHost**:
  - **DI**: Manual singleton graph initialized in `BitChordApplication.onCreate()`.
  - **ViewModel**: Single `MainViewModel` (`app/.../ui/MainViewModel.kt`) + singleton `StateFlow` objects (`AppSettings`, `ListenTogether`, `Downloads`, `BitPerfectOutput`, `WearBridge`, etc.).
  - **Navigation**: Custom `AppNavigator` (`SnapshotStateList<RouteEntry>` + `MainViewModel.detailStack` + 5 bottom tabs).
  - **Database**: Media3 `SimpleCache` SQLite (`AudioCache`, `CanvasCache`) + `SharedPreferences` / `EncryptedSharedPreferences` (`EncryptedPrefs`) + atomic JSON/GZIP files (`ListeningStats`, `AnalysisStore`, `BestParts`, `ArtistFacts`, `LyricsTranslation`).
- **Key Entry Points**:
  - Phone: `BitChordApplication`, `MainActivity`, `PlaybackService` (`MediaLibraryService`), `DownloadService`, `WearCommandService`, `PlaybackTile`, 4 `WorkManager` workers (`DownloadRecoveryWorker`, `PlaylistSyncWorker`, `DriveBackupWorker`, `ScrobbleRetryWorker`).
  - TV: `TvStartup` (`androidx.startup`), `TvActivity` (via `.MainActivity` alias), `TvApp`.
  - Watch: `WearActivity`, `NowPlayingListener` (`WearableListenerService`), `WatchPlaybackService`.
  - Backend: `backend/main.go` (Go `1.27.0`, `gorilla/websocket`, pure in-memory `PartyStore` + `Hub` + `Presence`).
  - Web: `web/app/src/main.tsx` + `AppShell.tsx` (React 19, Vite 8, TanStack Query, Zustand, Shaka + `googlevideo` SABR) & `web/extension/entrypoints/background.ts` (WXT MV3).

---

## 3. Critical Subsystems & Non-Obvious Behaviors
1. **Dual-Player Crossfade & LoopMix**: `PlaybackService` runs two `ExoPlayer`s (`player` & `spare`), swapping via `CrossfadeController.adoptPlayer()`. Automix runs `bitchord_analysis` + ONNX (`beat_this_final0_q8.onnx`, `vocals_umxhq_int8.onnx`, downloaded on demand) and `bitchord_loopmix` (`signalsmith-stretch`), splicing `PrecisionAudioSink` (`LoopMixPort`) sample-accurately.
2. **Bit-Perfect & Native C++ (`app/src/main/cpp/CMakeLists.txt`)**: Builds 6 `.so` libs (`bitchord_analysis`, `bitchord_loopmix`, `bitchord_dsd`, `bitchord_dst`, `bitchord_exclusive` [Oboe], `bitchord_usb` [libusb]) with 16KB page alignment. `libffmpegJNI.so` (`librempeg`) adds AC-4/ALAC/FLAC/TrueHD/DTS. `UsbDirectTransport` enforces <= `-40 dB` startup volume attenuation with read-back verification before audio starts.
3. **Chunked YouTube Streaming**: `ChunkedDataSource` splits `googlevideo` reads into bounded byte-range requests to bypass continuous-GET ~15 kB/s throttling.
4. **Source Precedence**: `ADDON`/`CUSTOM_MODULE` (`AddonAuth` ECDSA P-256 TEE attestation) → `MODULE` (QuickJS sandbox with SSRF-guarded `fetch`) → `JIOSAAVN` (opt-in, DES-ECB) → `YOUTUBE` (InnerTubeX + BotGuard PoToken + NewPipeExtractor fallback).
5. **Known Gaps / Inactive Hooks Observed in Source**:
   - `AndroidPresence.install()` in `BitChordApplication` is currently called with `enabled = false`.
   - `TvSpatialAudioEngine.attach(audioSessionId)` has no callers in `:tv`; `TvApp`/`TvSetupScreen` pass `allowPhoneSignIn = false` to `TvAccountDialog`, and `TvAuthServer` remote callbacks are not wired.
   - `web/app/src/` does not yet implement HTTP Addons or Replay pages (`addon.fetch` is in `BRIDGE_METHODS` but unhandled in `background.ts`).
   - `SIMP_MUSIC` and `MEGALOBIZ` exist in `LyricsSource` with `hidden = true`.
