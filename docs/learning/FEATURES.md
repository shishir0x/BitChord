# BitChord — Complete Features Guide

Every implemented feature across BitChord is cataloged below, including how it works internally, which files implement it, and how it connects to other parts of the system.

---

## 1. Music Discovery, Search & Browsing
- **Home Feed (`HomeScreen`, `MainViewModel`)**: Displays "Top Picks" (`top_picks_v4.json` + live data), "Find Your Mood" (`FindYourMoodShelf`), "Recents" (4-row column pager), YouTube Music home shelves with continuation pagination, and a `ReplayYearButton` (`REPLAY'YY ▶`). Visibility of sections is configurable (`hideRecents`, `hideHomeVideos`, `hideTopPicks`, `hideHomeMoods`).
- **Explore & Moods (`ExploreScreen`, `TvExploreScreen`)**: Multi-column duotone `MoodGenreCard`/`MoodGenreSleeve` grid opening mood/genre shelf pages.
- **Mixes (`MixesScreen`)**: Grouped personalized "Mixed for you" tiles, carousels, and mood shelves.
- **Multi-Source Search (`SearchScreen`, `MainViewModel`)**: 3-source switcher:
  - **YouTube**: Live text suggestions + parallel typeahead media rows, filter pills (`ALL`, `SONGS`, `ALBUMS`, `ARTISTS`, `PLAYLISTS`), paginated results, swipe-to-queue (`SwipeToQueueBox`), and recent `SearchHistory`.
  - **Library**: Searches local/downloaded/cached tracks.
  - **Addons**: Searches configured HTTP Addons & QuickJS modules, with separate `addonSearchHistory`.
- **Artist & Release Detail Pages (`DetailScreen`, `TvDetailScreen`)**:
  - **Artists**: Enriched with Apple Music hero photos/motion videos (`AppleArtistArtRepository`), transparent PNG/SVG artist logos or handwritten signatures (`ArtistSignatureRepository` + `SignatureInkTransformation`), top release card, 20-song 4-row column pager, shelves, bio, and listening stats.
  - **Albums/Playlists/Local Folders**: Inline filter search, `SongSort`, pinned playlists (`AndroidAppUiHost`), drag-and-drop playlist reordering (`ReorderPlaylistPage`), and Songs/Artists/Albums tabs for local folders (`LocalGroups`).

---

## 2. Playback, Queue & Audio Pipeline
- **Dual-Player Seamless Crossfade (`PlaybackService`, `CrossfadeController`)**: Runs two `ExoPlayer` instances (`player` and `spare`), adopting the incoming player via `adoptPlayer` without re-buffering. Manual crossfade supports 0–12 seconds (`crossfadeSeconds`).
- **AI Automix & DJ LoopMix (`TrackAnalyzer`, `TransitionPlanner`, `LoopMix`, `LoopMixRenderer`, `AutomixModels`)**:
  - Analyzes tracks in the background (`bitchord-smart-analysis` daemon, pausing under `THERMAL_STATUS_SEVERE` or during Listen Together parties) using native DSP (`bitchord_analysis`) and two on-demand ONNX models (`beat_this_final0_q8.onnx` for beats/downbeats, `vocals_umxhq_int8.onnx` for vocal activity).
  - Selects among `EQUAL_POWER`, `GAPLESS`, `DJ_BLEND` (bass-swap), `DJ_FILTER` (`SWEEP`, `BASS_HANDOFF`, `ECHO_RIDE`), 8/16-bar phrase plans, and **LoopMix** (4/2/1-bar vocal-free instrumental loops rendered sample-accurately by `bitchord_loopmix` / Signalsmith Stretch).
  - Visualized via `AutoMixCanvas`/`MixViewPopup` and scrubber `transitionWindow` markers.
- **Bit-Perfect USB DAC & Exclusive Output (`BitPerfectOutput`, `UsbDirectTransport`, `ExclusiveTransport`, `MixerTransport`, `DacFormatConverter`, `DacVolume`)**:
  - Supports three modes: `USB_ANDROID` (Android 14 `AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT`), `DAP_EXCLUSIVE` (Oboe/AAudio exclusive via `bitchord_exclusive`), and `USB_DIRECT` (userspace UAC1/UAC2 via `bitchord_usb`/`libusb`).
  - `USB_DIRECT` supports hardware volume in 1/256 dB (`UsbVolume`, forcing <= -40 dB safety attenuation before audio starts), native DSD/DoP on supported DACs, and optional polyphase Kaiser-windowed sinc resampling + TPDF dither (`convertForLimitedDac`) when a DAC lacks the track's native sample rate.
- **DSD/DST & Extended Codec Support (`DsdExtractor`, `FfmpegAudioRenderer`)**:
  - Decodes `.dsf` and `.dff` (DSD64–DSD1024, including DST-compressed DSD64 via `bitchord_dst`) to 176.4 kHz Float32 PCM via `bitchord_dsd`.
  - Vendored `librempeg` (`libffmpegJNI.so`) decodes AC-4, ALAC, AC-3, E-AC-3, TrueHD, MLP, DTS/DCA, FLAC, MP3, AAC, Vorbis, Opus, and u-law/a-law.
- **10-Slot Equalizer & DSP Chain (`DspChain`, `EqualizerScreen`, `EqualizerProcessor`, `EqualizerCurve`)**:
  - Float32 chain: `SpatialAudioProcessor` → `EqualizerProcessor` → `TransitionFilterProcessor` → `LoudnessProcessor` + `PeakLimiter`.
  - **Dynamic Mode**: 11×11 2D `TonePad` (bass/treble tilt + mid contour) with Broad/Focused Q.
  - **Manual Mode**: 7-band sliders (`60`–`14000` Hz) + 17 `EqualizerPreset`s + L/R balance + system EQ shortcut.
- **Music Video & Version Alignment (`MusicVideoPlayer`, `VersionAudioAligner`)**: Switches between audio-only and music video cuts (`preferMusicOnly` + `smartVersionAlignment`), with fullscreen video and quality selector.
- **Queue, Sleep Timer & Stats for Nerds (`PlayerQueue`, `SleepTimer`, `NerdStats`, `AudioPipelineDialog`)**:
  - Drag-reorderable queue, multi-select batch playlist add, queue history divider (`showQueueHistory`), Autoplay, Shuffle (`QueueShuffle`), Repeat, Playback Speed (0.5×–2.0×), Skip Silence, Sleep Timer (15/30/45/60m, custom 5–720m, "after this track", optional 30s fade-out), and live Audio Pipeline Inspector (`AudioPipelineDialog`) showing codec, sample rate, bit depth, Bluetooth codec, and bit-exact verdict.

---

## 3. Pluggable Sources, Local Music & Offline Downloads
- **Source Resolution Hierarchy (`SourceRegistry`, `SourceResolver`)**:
  1. User-ordered HTTP `ADDON` / `CUSTOM_MODULE` (`AddonClient`, optional TEE-backed `AddonAuth`)
  2. Built-in sandboxed QuickJS `MODULE` (`ModuleManager` + `QuickJsExecutor` with SSRF-guarded `fetch`)
  3. `JIOSAAVN` (opt-in, 320 kbps DES-decrypted streams)
  4. `YOUTUBE` (InnerTubeX + BotGuard PoToken + NewPipeExtractor fallback)
- **Offline Downloads & Playlist Sync (`Downloads`, `DownloadService`, `Downloader`, `ManifestFile`, `MediaTagger`, `PlaylistSync`)**:
  - 4-worker durable download queue surviving process death (`pending_download_jobs_v1` + `DownloadRecoveryWorker`).
  - Stitches CMAF DASH/HLS segments into native `.flac`/`.m4a` (`ManifestFile`) or falls back to `offline-hls/` (`OfflineHls`/`OfflineDash`).
  - Embeds cover art (<=1000px) and plain/enhanced LRC lyrics (`MediaTagger`), exports to `Music/BitChord` via `MediaStore`, and auto-syncs downloaded playlists/liked songs via `PlaylistSyncWorker`.
- **Local Music, WebDAV & SMB2 (`LocalMediaRepository`, `WebDavClient`, `SmbClient`)**:
  - Scans `MediaStore` (plus optional SAF folder on phone, USB drives on TV) for `mp3`, `m4a`, `mp4`, `flac`, `ogg`, `opus`, `aac`, `webm`, `dsf`, `dff`.
  - Connects to personal WebDAV servers (with upload support) and SMB2 shares (`smbj`).

---

## 4. Lyrics, Canvas & Visual Customization
- **Lyrics Engine (`LyricsRepository`, `SyncedLyricsPanel`, `LyricClock`)**:
  - Races 11+ providers (`LrcRed`, `BiniLyrics`, `BetterLyrics`, `BetterLyricsPortato`, `LyricsPlus`, `Unison`, `YouTubeTranscript`, `YouTubeMusic`, `KuGou`, `LrcLib`, `Genius`, plus embedded tags) in user-defined priority order.
  - Renders syllable-level sweep, backing vocals, duet left/right alignment, instrumental gaps, section labels, and non-active line blur.
  - **Translation & Romanization (`LyricsTranslation`)**: On-demand batched Google Translate + InputTools native-script restoration, gzip-cached (`2 MB`), projected onto word timings.
  - **Lyrics Sharing (`AndroidLyricsShareSheet`, `LyricsShareVideo`)**: Exports selected lyric passages as static image cards or animated video clips.
  - **Manual Controls**: Switch provider (`LyricsProviderSheet`) and adjust timing offset ±100ms (`LyricsOffsetSheet`).
- **Animated Canvas (`CanvasRepository`)**: Fetches motion artwork from Spotify (`*.cnvs.mp4`), Apple Music (HLS editorial video), Tidal (`1280x1280.mp4`), and Community Canvas, cached in `CanvasCache` (150 MB).
- **Appearance & Performance (`AppSettings`, `LiquidGlass`, `OptimizedHaze`, `AppIcon`)**:
  - `PlayerTheme` (`DEFAULT` mesh, `LEGACY` 4-blob mesh, `SIMPLE` blurred backdrop), `ThemeMode` (`SYSTEM`, `LIGHT`, `DARK`), `AppFont` (`DEFAULT`, `LEGACY`), 23 selectable launcher icons (`AppIcon`), `LiquidGlass` (API 31+ blur + API 33+ AGSL lens refraction), `ReduceAnimation`, `ReduceDynamicBlur`, and `HighPerformanceMode` (120Hz display refresh rate).

---

## 5. Social, Accounts, Backup & Cross-Device Features
- **Listen Together (`ListenTogether`, `PartySync`, `backend/`)**: Create/join 6-char party codes, invite deep links (`https://bitchord.kushagrasingh.in/invite/<CODE>` / `bitchord://party/<CODE>`), NTP-like `ServerClock` sync, future-anchored play/seek, shared queue, host-only mode, kick/capacity controls, and privacy-preserving HMAC pseudonyms.
- **Multi-Account Google / YouTube Profiles (`AuthStore`, `AccountSessions`, `AccountTransitionJournal`)**: Sign into multiple Google accounts, switch Personal/Brand YouTube channels, and swipe the top-bar avatar to switch accounts atomically.
- **Spotify Integration (`SpotifyLibrary`, `SpotifyImporter`)**: Browse user playlists and Liked Songs (`sp_dc` + Pathfinder GraphQL) or import public Spotify playlists via embed `__NEXT_DATA__` matched to YouTube Music.
- **Discord Rich Presence (`DiscordRPC`, `KizzyRPC`)**: Live user-token Gateway WebSocket v9 presence with customizable status, activity type, speed-adjusted timestamps, audio quality line, and templated CTA buttons.
- **Scrobbling (`ScrobbleManager`, `LastFM`, `ListenBrainzManager`, `ScrobbleOutbox`)**: Now-playing and scrobble submissions to Last.fm / Libre.fm and ListenBrainz with durable WorkManager retry outbox.
- **Replay & Listening Stats (`ListeningStats`, `ReplayScreen`, `ReplayYearHost`, `BestParts`, `ArtistFacts`)**: Monthly listening buckets, Replay cards, shareable posters, Year-in-Review stories, and multi-device merged stats via Google Drive.
- **Google Drive Backup (`DriveBackup`, `DriveAuth`, `ReplaySync`)**: Scheduled (`DAILY`/`WEEKLY`/`MONTHLY`) or manual backup of non-secret settings and listening stats to Google Drive `appDataFolder`.
- **Android TV (`:tv`)**: D-pad navigation, 5-minute onboarding (`TvSetupScreen`), 4-digit PBKDF2 PIN-locked profiles (`TvSettings`, `TvPinThrottle`), 60/120 Hz display mode switching (`TvRefreshRateController`), QR/local HTTP auth server (`TvAuthServer`), and USB music scanning (`TvUsbMusic`).
- **Wear OS (`:wearos`, `WearBridge`, `WatchInstaller`)**: Watch remote control (artwork mesh, 500ms progress ring, rotary/drag scrub, rotary volume, queue, outputs), AOD burn-in-safe `AmbientPlayer`, Watch-as-Speaker audio streaming over `ChannelClient`, and wireless ADB first-time install + OTA APK updates from the phone.
- **Widgets, Quick Settings & Cast (`MediaWidget`, `PlaybackTile`, `CastController`)**: 4 home-screen widget layouts (Square, Wide, Pill, Actions), Quick Settings tile, Google Cast `MediaRouter` support, and GitHub release auto-updater (`AppUpdateChecker`).
