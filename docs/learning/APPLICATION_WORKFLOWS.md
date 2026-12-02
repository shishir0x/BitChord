# BitChord — Application Workflows

This guide traces the end-to-end lifecycle of BitChord's core user workflows from user action through UI, services, native/external layers, and persistence.

---

## 1. Track Playback & Multi-Source Resolution

```mermaid
sequenceDiagram
    participant UI as "UI (HomeScreen / Search / Queue)"
    participant PC as "PlayerConnection / MediaController"
    participant PS as "PlaybackService (Dual ExoPlayer)"
    participant SR as "StreamResolver & SourceRegistry"
    participant AC as "AudioCache & ChunkedDataSource"
    participant DSP as "DspChain & BitPerfectRoutingSink"

    UI->>PC: "playSongs(songs, index)"
    PC->>PS: "MediaController.setMediaItems + prepare + play"
    PS->>AC: "Check AudioCache (noBackupFilesDir/audio_cache)"
    alt "Cache miss (non-local)"
        AC->>SR: "Resolve by rank: Addon -> Module -> JioSaavn -> YouTube"
        SR-->>AC: "Stream URL + PlayerClient headers / Codec"
        AC->>AC: "ChunkedDataSource bounded range GETs (or Direct)"
    end
    PS->>DSP: "Decode (Platform / FfmpegAudioRenderer / DsdExtractor)"
    DSP->>DSP: "Spatial -> Equalizer -> TransitionFilter -> Loudness -> Limiter"
    alt "Bit-perfect enabled & eligible"
        DSP->>DSP: "BitPerfectAudioSink (USB_DIRECT / DAP_EXCLUSIVE / USB_ANDROID)"
    else "Standard Android route"
        DSP->>DSP: "PrecisionAudioSink -> DefaultAudioSink (16-bit speaker / Float32 ext)"
    end
    PS-->>UI: "PlayerState + NerdStats + AudioOutputStatus updates"
```

---

## 2. Automix & LoopMix Transition Lifecycle

1. **Background Analysis (`TrackAnalyzer`)**: When a track is queued/played, `bitchord-smart-analysis` checks `AnalysisStore` (`filesDir/smart_analysis/<hash>_<len>.json`). On a miss, it optionally runs a quick 30s provisional `BeatTracker` pass, then decodes full mono PCM into `bitchord_analysis` (`TrackFeatures`) and overlapping head/tail windows into ONNX `beat_this_final0_q8.onnx` and `vocals_umxhq_int8.onnx` (`BeatTracker` + `VocalTracker`).
2. **Transition Planning (`TransitionPlanner`)**: Evaluates confidence (`MIN_BEATMATCH_CONFIDENCE = 0.55`), folds tempo octaves, checks vocal-free windows (`MAX_SUNG_SHARE = 0.03`), and picks `LoopMix` (4/2/1-bar loop), `DJ_FILTER`, `DJ_BLEND`, `EQUAL_POWER`, or `GAPLESS`.
3. **Execution (`CrossfadeController` & `LoopMixSession`)**:
   - Standard/Automix blends load the next track onto the `spare` `ExoPlayer`, apply `TransitionFilterProcessor` SVF/echo and tempo nudges, and swap via `adoptPlayer(outgoing, incoming)`.
   - `LoopMix` decodes out/in regions into `LoopMixRenderer` (`bitchord_loopmix`), splices `PrecisionAudioSink` (`LoopMixPort`) at `takeoverUs` with cross-correlation lag alignment, ramps tempo on a unified beat clock, and hands off cleanly at `handoverUs`.

---

## 3. Offline Download & Process-Death Recovery

```mermaid
flowchart LR
    A["User taps Download"] --> B["Downloads.enqueue -> pending_download_jobs_v1"]
    B --> C["DownloadService (4 concurrent workers)"]
    C --> D{"Source Route"}
    D -->|"AudioCache complete"| E["Copy from AudioCache"]
    D -->|"Addon / JioSaavn / YT"| F["Downloader (2 MB range GETs + 512B magic probe)"]
    F --> G{"Container"}
    G -->|"CMAF FLAC/M4A"| H["ManifestFile stitches standalone .flac / .m4a"]
    G -->|"Other / Encrypted"| I["OfflineHls / OfflineDash (filesDir/offline-hls/)"]
    H --> J["MediaTagger embeds <=1000px cover + LRC lyrics"]
    J --> K["DownloadStore writes MediaStore (Music/BitChord) or filesDir/downloads"]
    K --> L["SavedSongMetadata -> bitchord_settings"]
    B -.->|"App killed (SIGKILL)"| M["DownloadRecoveryWorker resumes pending_download_jobs_v1"]
```

---

## 4. Listen Together (Group Sync) Workflow

1. **Create / Join (`ListenTogether`, `MainViewModel`)**: User taps Create or opens `https://bitchord.kushagrasingh.in/invite/<CODE>` (`JamInviteLink`). App derives an HMAC pseudonym (`PartyPseudonyms` + `PartySecretStore`) and calls `POST /api/parties` or `POST /api/parties/{code}/join`, receiving a 48-char bearer token.
2. **Personal Queue Stash**: Before adopting the party queue, `PartyPersonalQueueStash` saves the user's local queue so it can be restored on leave.
3. **Clock & WebSocket Sync (`ServerClock`, `PartySync`)**: Connects to `wss://.../ws/parties/{code}`, fires a burst of 4 `ping` frames to compute min-RTT NTP offset, and listens for `state`, `queue`, and `members` frames.
4. **Control & Playback**: Any `play`/`seek`/`setTrack` sets a future `anchorMs = now + 350ms` on the Go server; all clients schedule their `ExoPlayer` to start at the exact `anchorMs` translated via `ServerClock` and report drift via `report` frames.

---

## 5. Lyrics Lookup, Sync & Translation

1. **Lookup (`LyricsRepository`)**: Checks local embedded tags (`EmbeddedLyrics`: `offline-hls/lyrics.lrc`, FLAC, MP4, WebM, ID3v2). If absent, optionally resolves ISRC via `BiniLyrics.identify`, then races enabled providers concurrently in `Dispatchers.IO`, accepting the highest-priority hit (preferring syllable-synced TTML/A2 LRC if `prioritizeSyllableSync` is on).
2. **Rendering (`LyricClock`, `SyncedLyricsPanel`)**: `LyricClock` tracks playback position with `250ms` outlier rejection and smooth rate learning (tracking Automix tempo ramps) to drive per-syllable sweep/glow.
3. **Translation (`LyricsTranslation`)**: On user toggle, batches up to `3500` chars to `translate.googleapis.com` (retrying `inputtools.google.com` if Latinized), projects translations onto word timings, and caches gzipped JSON in `cacheDir/lyrics_translation_v3/`.

---

## 6. Wear OS Remote & Watch-as-Speaker

1. **Remote Sync**: `PlaybackService.publishWidgetState()` calls `WearBridge.publish()`, which coalesces (`120ms`), extracts 4 `artworkMeshColors` + 240px JPEG cover, and writes `/bitchord/now_playing`, `/bitchord/queue` (up to 40 items), and `/bitchord/outputs` via `DataClient`. Watch actions send `MessageClient` `/bitchord/command/<cmd>` back to `WearCommandService`.
2. **Watch-as-Speaker**: Selecting `"This watch"` sends `CMD_SPEAKER_WATCH`. `WatchSpeaker` caps `AppSettings.streamCeilingOverride` to `MEDIUM`, pauses local `ExoPlayer`, sends `SPEAKER_LOAD` + 2 ahead tracks to `NowPlayingListener` → `Speaker` → `WatchPlaybackService` (`ExoPlayer`), which pulls raw audio bytes from the phone over `ChannelClient` (`/bitchord/stream`).
