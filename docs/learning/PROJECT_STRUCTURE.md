# BitChord — Project Structure

## 1. Root Directory Overview

| Path | Purpose |
| :--- | :--- |
| `app/` | Primary Android phone application (`com.music.bitchord` / `com.dev.bitchord`), playback service, bit-perfect audio, downloads, local scanner, native JNI/C++ bridge, widgets, and Wear OS host. |
| `shared/` | Kotlin Multiplatform (`commonMain`, `jvmSharedMain`) domain models, InnerTube/YouTube resolver, lyrics providers, Spotify/Discord/WebDAV/Source clients, and Equalizer/AutoMix math. |
| `sharedUi/` | Compose Multiplatform UI (`NowPlayingScreen`, `SyncedLyricsPanel`, `HomeScreen`, `ExploreScreen`, `MixesScreen`, `LibraryScreen`, `SearchScreen`, `ArtworkMeshBackdrop`, `CanvasArtworkPlayer`, `AppUi`). |
| `tv/` | Android TV application (`com.music.bitchord.tv`), reusing `:app` sources via Gradle `sourceSets` while providing TV-specific D-pad UI, refresh rate control, USB drive scanning, and PIN profiles. |
| `wearos/` | Standalone Wear OS companion app (`wearos/src`) + shared `wearos/protocol/com/music/bitchord/wear/WearProtocol.kt` compiled into both `:app` and `:wearos`. |
| `native/` | Platform-agnostic C++ DSP (`analyzer/`, `loopmix/`), MIT headers (`third_party/`), and cross-compile build scripts for `libffmpegJNI.so` (`ffmpeg/`) and slim `onnxruntime` (`onnxruntime/`). |
| `backend/` | Go HTTP + WebSocket server for Listen Together synchronized parties and live listener presence tracking. |
| `web/` | pnpm monorepo containing `@bitchord/app` (React + Vite web player), `@bitchord/extension` (WXT MV3 browser extension), and `@bitchord/shared` (bridge protocol). |
| `tools/` | Developer verification scripts (e.g., `download-process-death-test.sh` for ADB SIGKILL download recovery testing). |
| `docs/` | Project documentation (`LYRICS_TRANSLATION.md`, `web-app-build-prompt.md`, and `docs/learning/`). |
| `.github/` | GitHub Actions CI/CD workflows (`android.yml`, `check.yml`, `tv.yml`, `web.yml`, `deploy-backend.yml`, contributor automation) and `scripts/contributors_svg.py`. |
| Root files | `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`, `keystore.properties.example`, `local.properties` (local SDK path, gitignored), `README.md`, `CONTRIBUTING.md`, `ADDITIONAL.md`, `MAINTAINERS.md`, `SECURITY.md`, `LICENSE` (GPLv3). |

---

## 2. Module Relationships

- **`settings.gradle.kts`**: Always includes `:shared` and `:sharedUi`. Conditionally includes `:app`, `:tv`, and `:wearos` only if `local.properties` (`sdk.dir`), `ANDROID_HOME`, or `ANDROID_SDK_ROOT` points to a valid Android SDK directory.
- **`:sharedUi` → `:shared`**: `sharedUi` exports `api(project(":shared"))`.
- **`:app` → `:sharedUi`, `:shared`, `wearos/protocol`, `:wearos` (bundled APK)**: Phone app depends on `:shared` and `:sharedUi`, compiles `../wearos/protocol`, and embeds `:wearos`'s built APK into `assets/wear/BitChordWear.apk` via `BundleWearApk`.
- **`:tv` → `:app` (source overlay), `:sharedUi`, `:shared`**: `:tv` mounts `../app/src/main/{java,res,assets,jniLibs}` directly in `tv/build.gradle.kts` and excludes only `WearBridge.kt` and `WatchInstaller.kt` (replacing them with no-op stubs in `tv/src/main/java/com/music/bitchord/wear/`).
- **`:wearos` → `wearos/protocol` only**: Completely independent of `:app`, `:shared`, and `:sharedUi` to stay minimal, sharing the phone's `applicationId` and signing key so Wearable Data Layer delivery works.

---

## 3. Detailed Directory & Package Breakdown

### `app/src/main/java/`
- `com.music.bitchord/`: `BitChordApplication.kt` (DI/service locator & Coil setup), `MainActivity.kt` (single-activity Compose host & deep links), `AppIcon.kt`.
- `com.music.bitchord.auth/`: `AuthStore.kt`, `EncryptedPrefs.kt`, `AccountSessions.kt`, `AccountTransition.kt`, `AccountTransitionJournal.kt`, `SignedIn.kt`, `WebSession.kt`, `YtMusicLoginScreen.kt`, `SpotifyLoginScreen.kt`, `DiscordLoginScreen.kt`.
- `com.music.bitchord.data/`:
  - `backup/`: `DriveAuth.kt`, `DriveApi.kt`, `DriveBackup.kt`, `ReplaySync.kt`
  - `canvas/`: `CanvasCache.kt`, `SpotifyToken.kt`, `SpotifyCanvas.kt`, `AppleMusicCanvas.kt`, `AppleArtistArt.kt`, `ArtistSignatures.kt`, `TidalCanvas.kt`, `CommunityCanvas.kt`
  - `discord/`: `DiscordRPC.kt`, `DiscordAudioQuality.kt`, `SuperProperties.kt`
  - `innertube/`: `AndroidStreamHooks.kt`, `PlaybackTracker.kt`, `potoken/PoTokenWebView.kt`
  - `listentogether/`: `ListenTogether.kt`, `JamInviteLink.kt`, `PartySync.kt`, `PartyPseudonyms.kt`
  - `lyrics/`: `LyricsTranslation.kt`
  - `presence/`: `AndroidPresence.kt`
  - `scrobbling/`: `LastFM.kt`, `ListenBrainzManager.kt`, `ScrobbleManager.kt`, `ScrobbleOutbox.kt`, `ScrobbleRetry.kt`, `PrimaryArtist.kt`
  - `settings/`: `AppSettings.kt`, `DisplayRefreshRates.kt`
  - `smb/`: `SmbClient.kt`, `SmbConnection.kt`, `SmbCoverFetcher.kt`, `SmbDataSource.kt`
  - `sources/`: `SourceRegistry.kt`, `addon/` (`AddonAuth.kt`, `AddonClient.kt`), `module/` (`ModuleManager.kt`, `QuickJsExecutor.kt`, `ModuleSandboxPolicy.kt`), `jiosaavn/` (`JioSaavnService.kt`, `JioSaavnSource.kt`)
  - `stats/`: `ListeningStats.kt`, `PeerListening.kt`, `ArtistFacts.kt`
  - `AppUpdateChecker.kt`, `LocalMediaRepository.kt`, `LocalGroups.kt`, `SearchHistory.kt`, `LastPlayed.kt`, `BoundedContextPersistence.kt`, `OriginalVersion.kt`
- `com.music.bitchord.download/`: `Downloader.kt`, `DownloadService.kt`, `DownloadStore.kt`, `DownloadRecoveryWorker.kt`, `Downloads.kt`, `DownloadSession.kt`, `PlaylistSync.kt`, `OfflineDash.kt`, `OfflineHls.kt`, `ManifestFile.kt`, `MediaTagger.kt`, `FlacTagger.kt`, `Mp4Tagger.kt`, `Mp4Boxes.kt`, `Mp4Sidx.kt`, `WebmTagger.kt`, `LyricsTag.kt`.
- `com.music.bitchord.playback/`:
  - `PlaybackService.kt`, `PlayerConnection.kt`, `CrossfadeController.kt`, `AudioCache.kt`, `ChunkedDataSource.kt`, `SleepTimer.kt`, `QueueShuffle.kt`, `NerdStats.kt`
  - `audio/`: `AudioRouting.kt`, `OutputNegotiator.kt`, `AudioOutputPolicy.kt`, `PrecisionAudioSink.kt`, `DspChain.kt`, `EqualizerProcessor.kt`, `TransitionFilterProcessor.kt`, `LoudnessProcessor.kt`, `SpatialAudioProcessor.kt`
  - `audio/bitperfect/`: `BitPerfectOutput.kt`, `BitPerfectRoutingSink.kt`, `BitPerfectAudioSink.kt`, `DacFormatConverter.kt`, `DacVolume.kt`, `usb/` (`UsbDirectTransport.kt`, `UsbDescriptors.kt`, `UsbVolume.kt`, `UsbDirectDevices.kt`)
  - `audio/bluetooth/`: `BluetoothAudioTracker.kt`
  - `cast/`: `CastOptionsProvider.kt`, `CastController.kt`, `CastPlayback.kt`
  - `dsd/`: `DsdExtractor.kt`, `DsdBlockDecoder.kt`, `DstDecoder.kt`, `DsdFilter.kt`
  - `loopmix/`: `LoopMix.kt`, `LoopMixSession.kt`, `LoopMixRenderer.kt`, `LoopMixPort.kt`
  - `smart/`: `TrackAnalyzer.kt`, `TrackFeatures.kt`, `BeatTracker.kt`, `VocalTracker.kt`, `AnalysisStore.kt`, `TransitionPlanner.kt`, `TransitionPolicy.kt`, `AutomixModels.kt`, `VersionAudioAligner.kt`
- `com.music.bitchord.ui/`: `MainViewModel.kt`, `AndroidAppUiHost.kt`, `navigation/AppNavigator.kt`, `components/` (`GlassNavBar.kt`, `FloatingBottomBar.kt`, `MiniPlayer.kt`, `FrostedTopBar.kt`, `backdrop/`, `floatingtabbar/`, `DownloadManagerSheet.kt`, `AudioPipelineDialog.kt`, `UpdateAvailableDialog.kt`, `LyricsSourcesDialog.kt`), `player/` (`AndroidPlayerHost.kt`, `PlayerDock.kt`, `PlayerQueue.kt`, `AudioOutputSheet.kt`, `AndroidLyricsShareSheet.kt`), `screens/` (`DetailScreen.kt`, `SettingsSheet.kt`, `AccountAndScrobblingScreen.kt`, `SourcesScreen.kt`, `ListenTogetherScreen.kt`, `EqualizerScreen.kt`, `DiscordScreen.kt`, `SpotifyLibraryScreen.kt`, `DriveBackupScreen.kt`, `WearOsSettings.kt`, `HistoryScreen.kt`), `replay/`, `onboarding/`, `theme/`.
- `com.music.bitchord.wear/`: `WearBridge.kt` (includes `WearCommandService`), `WatchInstaller.kt`, `WatchInstallTypes.kt`, `WatchOutputState.kt`.
- `com.music.bitchord.widget/`: `MediaWidget.kt`, `MediaWidgetActions.kt`, `MediaWidgetPill.kt`, `MediaWidgetSnapshot.kt`, `PlaybackTile.kt`.
- `androidx.media3.decoder.ffmpeg/`: Vendored Media3 FFmpeg decoder classes (`FfmpegAudioDecoder`, `FfmpegAudioRenderer`, `FfmpegLibrary`).
- `org.schabi.newpipe.extractor.utils/`: Patched `Utils.java`.

### `app/src/main/cpp/` & `native/`
- `app/src/main/cpp/CMakeLists.txt`: Builds `bitchord_analysis`, `bitchord_loopmix`, `bitchord_dsd`, `bitchord_dst`, `bitchord_exclusive`, `bitchord_usb`.
- `app/src/main/cpp/jni/`: `analysis_jni.cpp`, `mel_jni.cpp`, `vocal_jni.cpp`, `loopmix_jni.cpp`.
- `app/src/main/cpp/dsd/`: `dsd_decimator.cpp`, `dst/{decoder.c,decoder.h,compat.h,jni.cpp}`.
- `app/src/main/cpp/bitperfect/`: `exclusive_output.cpp`, `usb_transport.cpp`, `usb_stream.h`, `iso_packet_policy.h`, `exports.map`.
- `native/analyzer/`: `audio_analysis.*`, `tempo_analysis.cpp`, `mel_spectrogram.*`, `vocal_spectrogram.*`, `resampler.*`.
- `native/loopmix/`: `loop_mix_renderer.*`.
- `native/third_party/`: `signalsmith-stretch/`, `signalsmith-linear/`.
- `native/ffmpeg/` & `native/onnxruntime/`: Build & parity scripts for `libffmpegJNI.so` (`librempeg`) and `onnxruntime-android-1.28.0-automix.aar`.

### `shared/`, `sharedUi/`, `tv/`, `wearos/`, `backend/`, `web/`
- `shared/src/{commonMain,jvmSharedMain}`: `data.model`, `data.innertube`, `data.lyrics`, `data.spotify`, `data.discord`, `data.sources`, `data.listentogether`, `data.presence`, `data.webdav`, `playback` (`EqualizerCurve`, `EqualizerPreset`, `PeakLimiter`, `AutoMixVisualState`), `com.my.kizzy` (Discord Gateway/RPC).
- `sharedUi/src/jvmSharedMain`: `ui/AppUi.kt`, `ui/screens/` (`HomeScreen`, `ExploreScreen`, `MixesScreen`, `LibraryScreen`, `SearchScreen`), `ui/player/` (`NowPlayingScreen`, `SyncedLyricsPanel`, `PlayerControls`, `CanvasArtworkPlayer`, `LyricClock`), `ui/theme/` (`ArtworkPalette`, `ArtworkMeshBackdrop`).
- `tv/src/main/java/com/music/bitchord/`: `TvActivity.kt`, `data/{TvStartup,TvUsbMusic,settings/TvSettings,settings/TvPinThrottle}.kt`, `ui/tv/` (`TvApp`, `screens/`, `player/`, `dialogs/`, `display/`, `auth/`, `audio/`, `onboarding/`), `wear/{WearBridge,WatchInstaller}.kt` (stubs).
- `wearos/`: `protocol/.../WearProtocol.kt`, `src/main/java/com/music/bitchord/wear/` (`WearActivity`, `data/`, `playback/`, `ui/`).
- `backend/`: `main.go`, `clock/`, `config/`, `codes/`, `protocol/`, `hub/`, `party/`, `presence/`, `deploy/`, `tools/jam_probe.py`, `render.yaml`.
- `web/`: `app/` (Vite + React), `extension/` (WXT MV3), `shared/` (bridge contract), `docs/`, `fixtures/`, `scripts/`.

---

## 4. Record of Repository Exploration

All top-level directories and modules were explored during this onboarding pass:
- **Root & Gradle:** `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`, `.gitignore`, `README.md`, `CONTRIBUTING.md`, `ADDITIONAL.md`, `app/build.gradle.kts`, `shared/build.gradle.kts`, `sharedUi/build.gradle.kts`, `tv/build.gradle.kts`, `wearos/build.gradle.kts`.
- **Android Phone (`app/`):** Manifest, `BitChordApplication`, `MainActivity`, `MainViewModel`, `AppNavigator`, `PlaybackService`, `AudioCache`, `ChunkedDataSource`, `DspChain`, `BitPerfectOutput` & transports, `DsdExtractor`, `TrackAnalyzer` / `BeatTracker` / `VocalTracker` / `LoopMix` / `CrossfadeController`, `Downloads` / `DownloadService` / `MediaTagger`, `LocalMediaRepository`, `LyricsRepository` / `LyricsTranslation`, `AuthStore` / `EncryptedPrefs`, `AppSettings`, all screens/sheets/widgets, and `WearBridge` / `WatchInstaller`.
- **Shared (`shared/`, `sharedUi/`):** Package structure, KMP models, InnerTube/StreamResolver, Lyrics providers, Spotify/Discord/Kizzy clients, Equalizer math, and shared Compose screens/player/lyrics/palette.
- **Native (`native/`, `app/src/main/cpp/`):** `CMakeLists.txt`, `analyzer/`, `loopmix/`, `third_party/`, `dsd/`, `bitperfect/`, `jni/`, `ffmpeg/`, `onnxruntime/`.
- **TV & Wear OS (`tv/`, `wearos/`):** All 55 files in `tv/` and 51 files in `wearos/` inventoried and key entry points/components/protocol examined.
- **Backend & Web (`backend/`, `web/`):** All Go packages, deployment scripts, and tests in `backend/`; all workspace packages, routes, bridge, extension rules, and playback/lyrics/automix modules in `web/`.
- **Tooling & CI (`tools/`, `docs/`, `.github/`):** `download-process-death-test.sh`, `LYRICS_TRANSLATION.md`, `web-app-build-prompt.md`, and all 8 GitHub Actions workflows + `contributors_svg.py`.
