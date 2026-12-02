# BitChord — Frontend Architecture Guide

BitChord has four distinct UI frontends sharing models and/or UI primitives:
1. **Android Phone (`:app` + `:sharedUi`)** — Primary Jetpack Compose / Compose Multiplatform app.
2. **Android TV (`:tv` + `:sharedUi`)** — Landscape D-pad Compose app overlaying `:app`'s non-UI/data layers.
3. **Wear OS (`:wearos`)** — Standalone Wear Compose app.
4. **Web App (`web/app` + `web/extension`)** — React 19 + Vite + Tailwind v4 SPA paired with an MV3 extension.

---

## 1. Android Phone (`:app` & `:sharedUi`)

### Entry & Platform Bridge
- **`MainActivity.kt`**: `AppCompatActivity` (`launchMode="singleTask"`, handles `configChanges` in Compose). Renders `BitChordApp(viewModel)` edge-to-edge, intercepts hardware volume keys in `dispatchKeyEvent` when a USB DAC is active, and handles deep links (`music.youtube.com`, `youtu.be`, `bitchord://party`, `https://bitchord.kushagrasingh.in/invite/...`).
- **`AppUi.kt` (`:sharedUi`) & `AndroidAppUiHost.kt` (`:app`)**: Bridges KMP screens in `:sharedUi` (`HomeScreen`, `ExploreScreen`, `MixesScreen`, `LibraryScreen`, `SearchScreen`, `NowPlayingScreen`, `SyncedLyricsPanel`) to Android-only capabilities (pinned playlists, pull-to-refresh toggle, thumbnail preferences).

### Navigation (`AppNavigator.kt`)
BitChord does **not** use Jetpack `NavHost`. It uses a custom `AppNavigator` holding a `SnapshotStateList<RouteEntry>` (`stack`) interleaved by `detailDepth` with `MainViewModel.detailStack: StateFlow<List<DetailPage>>`, animated via `AnimatedContent<AppDestination>` (`Tab`, `Route`, `Release`):
- **5 Bottom Tabs**: `TAB_HOME (0)`, `TAB_EXPLORE (1)`, `TAB_RADIO (2)` (`MixesScreen`), `TAB_LIBRARY (3)`, `TAB_SEARCH (4)`.
- **16 `AppRoute` destinations**: `Settings`, `SettingsSection(category)`, `SettingsChoice(choice)`, `AccountScrobbling`, `Sources`, `ListenTogether`, `WearOs`, `Equalizer`, `EqualizerPresets`, `Replay`, `History`, `Discord`, `Spotify`, `Downloads`, `DriveBackup`, `DriveDevices`, `LibraryShowAll(shelf)`, `ArtistShelf(browseId, shelf)`, `Moods`.
- **Detail Stack (`DetailScreen.kt`)**: Pushes `DetailPage`s for artists, albums, playlists, Spotify playlists (`SPOTIFY_PAGE_PREFIX`), and local folders (`local:downloads`, `local:all`, `local:group:...`).

### Chrome, Liquid Glass & Haze
- **Bottom Chrome**:
  - **`GlassNavBar.kt` + `FloatingTabBar.kt`** (API 31+ when `AppSettings.liquidGlass` is on): Uses vendored `backdrop` (`ui/components/backdrop/`) with blur + API 33+ AGSL `lens` refractive pill (`GlassSelectionPill`), collapsing Search into a circular puck on scroll. Falls back to frost-only when `glassPerformance` is enabled.
  - **`FloatingBottomBar.kt` + `MiniPlayer.kt`**: Haze-blurred bottom bar with horizontal tab-swipe and pull-up/swipe-skip `MiniPlayer`.
- **Top Chrome (`FrostedTopBar.kt`)**: Hosts back navigation, `DetailScreen` search/sort/overflow pills, `TopBarDownloadButton`, `UpdateAvailable` badge, `TopBarAccountButton` (swipeable to switch Google accounts/profiles), and `RefreshPuck`, backed by `TopFadeBlur` or `BottomFadeScrim`.
- **Haze (`OptimizedHaze.kt`)**: Caps `HazeInputScale.Fixed(0.33f)` (`0.18f` for Spotify Canvas deck) and degrades cleanly when `reduceDynamicBlur` is enabled.

### Now Playing Screen (`NowPlayingScreen.kt`)
Hosted in a full-screen `ModalBottomSheet` with dock-style geometry (`PlayerDock.kt`, `PlayerSheetMotion.kt`). Adapts internally to `LandscapePlayerLayout` when `windowWidth > windowHeight && windowWidth >= 560.dp`.
- **Backgrounds (`PlayerTheme`)**: `DEFAULT` (`ArtworkMeshBackdrop`), `LEGACY` (`MeshGradientBackground` 4 blobs), `SIMPLE` (`BackdropBlur`).
- **Canvas & Video**: `MusicVideoLayout` (picture-in-sleeve + fullscreen), full-bleed `SpotifyCanvas` with tap-to-toggle lower control deck, `CanvasArtworkPlayer` (Apple/Tidal/Community), and `AutoMixCanvas` / `MixViewPopup`.
- **Sub-sheets**: `PlayerQueue` (drag reorder, multi-select, AutoPlay/history divider), `AudioOutputSheet` (routes + `AudioPipelineDialog`), `LyricsProviderSheet`, `LyricsOffsetSheet`, `ListenTogetherMembersSheet`.
- **Lyrics (`SyncedLyricsPanel.kt`)**: Syllable-level sweep, backing vocals, duet alignment, instrumental gaps, section labels, focus blur, inline translation/romanization, and passage selection for `AndroidLyricsShareSheet` (image & video export).

### Theme & State Management
- **Theme (`Theme.kt`, `ArtworkPalette.kt`)**: Monochrome M3 base (`DarkColors` black/`#0D0D0F`, `LightColors` white/`#F7F7F9`, `AccentRed = #FA2D48`, `SFProDisplay`), dynamically tinted from album/artist artwork pixels or Apple `ArtworkKeyColors` (`rememberArtworkPalette`).
- **State**: Manual service locator initialized in `BitChordApplication.onCreate()`, one `AndroidViewModel` (`MainViewModel`), singleton `StateFlow` holders (`AppSettings`, `ListenTogether`, `Downloads`, `BitPerfectOutput`, `WearBridge`, etc.), and `rememberPlayerState(mediaController)` in `PlayerConnection.kt`.

---

## 2. Android TV (`:tv`)

- **Entry**: `TvActivity.kt` (via `.MainActivity` `<activity-alias>`), `TvStartup` (`androidx.startup`), `TvApp.kt`.
- **First-Run & Profiles**: `TvSetupScreen` (5 steps) when `tvSetupVersionCompleted == 0`; `TvAccountDialog` with `TvProfileSwitcher` and PBKDF2-hashed 4-digit PIN lock (`TvPinThrottle`).
- **Navigation (`TvMainShell`)**: `TvTopBar` with 5 `TvDestination`s (`HOME`, `EXPLORE`, `LIBRARY`, `SEARCH`, `SETTINGS`) + `"Now Playing"` pill. `HOME`/`EXPLORE`/`LIBRARY` switch on focus (`140ms` delay). `TvDetailScreen` pushes onto `detailStack` while hiding and focus-fencing the underlying tab and restoring `returnFocus` on back.
- **TV Player (`TvNowPlayingScreen`)**: Side-by-side artwork/canvas + `SyncedLyricsPanel` (`fontScale = 0.8f`), `TvQualityLine`, `TvScrubber` (10s D-pad seek), `TvUpNext`, and D-pad/media-key feedback (`TvFlashGlyph`).

---

## 3. Wear OS (`:wearos`)

- **Entry**: `WearActivity.kt` + `WearViewModel` (binds `PhoneLink` on `STARTED`/`STOPPED`, observes `AmbientLifecycleObserver` and `SelfUpdate.pendingConfirm`).
- **Navigation (`WearApp.kt`)**: `SwipeDismissableNavHost` with routes `player`, `queue`, `more`, `output`.
- **UI**: `NowPlayingScreen` (`MeshBackground`, `PlayDisc` with 500ms progress arc and long-press/rotary scrub, rotary volume arc), `QueueScreen`, `MoreScreen`, `OutputScreen` (`ScalingLazyColumn`), and burn-in-safe `AmbientPlayer` (8-step <=6dp orbit).

---

## 4. Web Player & Extension (`web/`)

- **Router (`web/app/src/routes.tsx`, `pageRegistry.tsx`)**: React Router `createBrowserRouter` under `<AppShell />` with lazy-loaded routes: `/home`, `/new`, `/search`, `/album/:id`, `/artist/:id`, `/playlist/:id`, `/browse/:id`, `/library/:section`, `/spotify`, `/spotify/playlist/:id`, `/settings`, `/settings/discord`, `/settings/listen-together`, `/invite/:code`, `/extension`, `/debug`, `*`.
- **State**: **TanStack Query v5** for server/API data, **Zustand v5** (`src/state/{player,ui,video}.ts`) for player/UI/video state, plus `AppShell` lifecycle hooks (`useKeyboardShortcuts`, `useDiscordPresence`, `startPartySync`, `startHistoryReporting`, `startLivePresence`).
- **Playback & Lyrics**: `ShakaPlayerAdapter` + `googlevideo` `SabrStreamingAdapter` (or DASH for `VISIONOS`), `src/playback/automix/` (`essentia.js` + `onnxruntime-web` + `signalsmith-stretch`), and `@uimaxbai/am-lyrics` driven by `src/lyrics/clock.ts`.
- **Extension (`web/extension/`)**: Dual-transport bridge (`externally_connectable` on Chromium, `window.postMessage` relay on Firefox) + `declarativeNetRequest` header/CORS rules (`lib/rules.ts`). Note: HTTP Addons and Replay pages are not yet implemented in `web/app/src/`.
