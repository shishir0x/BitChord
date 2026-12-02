# BitChord — Database & Persistence Guide

BitChord does **not** use Room, SQLDelight, Jetpack DataStore, or a custom `SQLiteOpenHelper` schema, and the Go backend (`backend/`) has **no database** (pure in-process memory). Instead, persistence across the Android app is split cleanly into three layers:
1. **Media3 `SimpleCache` SQLite Stores** (for cached audio and canvas videos)
2. **`SharedPreferences` & AES-256 `EncryptedSharedPreferences`** (for settings, auth, queues, downloads index, and outboxes)
3. **Atomic JSON & Binary Files** (for Replay stats, Automix analysis, downloaded media, and caches)

---

## 1. Media3 `StandaloneDatabaseProvider` (`SimpleCache`) SQLite Stores

| Store | Class & Path | Keying & Metadata | Lifecycle & Limits |
| :--- | :--- | :--- | :--- |
| **Audio Cache** | `AudioCache` (`app/.../playback/AudioCache.kt`)<br>`noBackupFilesDir/audio_cache` (migrated from `cacheDir/audio`) | Keyed by `videoId`, `source\|track`, plus suffixes `#alt`, `#hifi`, `#original`, `#watch`.<br>`ContentMetadata` stores `bc_origin` (`YOUTUBE` \| `JIOSAAVN` \| `OTHER`), `bc_media_id`, `bc_title`, `bc_artist`, `bc_album`, `bc_duration`, `bc_art`, `bc_playback`, `bc_analysis`, `bc_played`. | Accompanied by `SharedPreferences("audio_cache_state")` tracking `cache_format = 1` and `matching_schema = 2`. Size limit controlled by `AppSettings.audioCacheLimitBytes`. |
| **Canvas Cache** | `CanvasCache` (`app/.../data/canvas/CanvasCache.kt`)<br>`cacheDir/canvas` | Keyed by canvas video URL. | 150 MB LRU eviction (`LeastRecentlyUsedCacheEvictor`). |

---

## 2. `EncryptedSharedPreferences` & `SharedPreferences`

Encrypted stores use `EncryptedPrefs` (`androidx.security:security-crypto`) with automatic keyset self-repair.

| File / Pref Name | Manager Class | Security Mode | Stored Keys / Schemas & Purpose |
| :--- | :--- | :--- | :--- |
| `bitchord_auth` | `AuthStore` | Encrypted (fallback `bitchord_auth_plain`) | `cookie`, `google_account_sessions_v2`, `active_google_account_id_v2`, `active_youtube_profile_id_v2`, `channel_*`, `pending_transition_*`, `discord_token`, `webdav_password`, `smb_password`, and secret `setting.*` keys (e.g., `spotifySpdcToken`, Last.fm session key). |
| `bitchord_sources` | `SourceRegistry` | Encrypted (fallback `bitchord_sources_plain`) | `sources` (JSON list of `SourceConfig`), `jiosaavn_opt_in_v1`. |
| `bitchord_addon_auth_secure` & `bitchord_tester_secure` | `AddonAuth` | Encrypted (with plain fallback) | Attested addon bearer tokens, expiration, and tester codes (paired with `AndroidKeyStore` ECDSA P-256 keys). |
| `bitchord_party_secret` | `PartySecretStore` (`ListenTogether`) | `EncryptedPrefs.openSecure` (**no** plain fallback) | `party_token`, `pseudonym_secret` (HMAC key for anonymous Listen Together pseudonyms). |
| `bitchord_listen_together` | `ListenTogether` | Plain | `server_url`, `party_code`, `device_id`, `party_nickname`, `party_kicked_until`. |
| `bitchord_settings` | `AppSettings`, `Downloads`, `SearchHistory` | Plain | App preferences (exportable to Drive excluding `SECRETS` & `DEVICE_LOCAL`), `tv_*` keys (used by `:tv` `TvSettings` including PBKDF2-hashed profile PINs), `search_history`, `addon_search_history`, `downloaded_tracks`, `downloaded_tracks_metadata` (`SavedSongMetadata`), `downloaded_collections` (`SavedCollection`), `pending_download_jobs_v1` (durable download queue). |
| `bitchord_last_played` | `LastPlayed` | Plain | `queue` (JSON), `index`, `position`. |
| `bitchord_bounded_context` | `BoundedContextPersistence` | Plain | `state` (schema v1, max 8 MiB), `current_entry_id`, `position`. |
| `bitchord_party_queue_stash` | `PartyPersonalQueueStash` | Plain | `stashed_queue` (restored after leaving a Listen Together party). |
| `bitchord_original_versions` | `OriginalVersion` | Plain | `pinned` (JSON, max 500 entries). |
| `bitchord_local_playlists` | `LocalPlaylistStore` | Plain | `playlists_json`. |
| `bitchord_offline_playlists` | `OfflinePlaylists` | Plain | `playlists_json`. |
| `bitchord_scrobble_outbox` | `ScrobbleOutbox` | Plain | `pending` (schema v1, max 500 queued scrobbles for `ScrobbleRetryWorker`). |
| `bitchord_playlist_sync` | `PlaylistSync` | Plain | `last_complete_check`. |
| `bitchord_drive_backup` | `DriveBackup` | Plain | Backup schedule, last sync timestamps, and device metadata. |
| `bitchord_widget` | `MediaWidgetSnapshot` | Plain | Latest widget playback snapshot. |
| `bitchord_usb_volume` | `UsbDirectDevices` | Plain | `db:<key>` remembered hardware DAC volume attenuation. |
| `innertubex_player_config` | `AndroidStreamHooks` | Plain | Cached InnerTubeX remote player configuration. |
| `music_video` / `replay_year` | `MusicVideoPlayer` / `ReplayYearStories` | Plain | Music video preferences / Replay Year story read state. |

---

## 3. File-Based JSON & Binary Stores (`filesDir` / `cacheDir`)

| Path | Owner Class | Format & Caps | Purpose |
| :--- | :--- | :--- | :--- |
| `filesDir/listening/<YYYY-MM>.json` | `ListeningStats` | JSON (`StoredBucket` v1: `TrackEntry`, `NameEntry`, `DayStats`, `hours`, `days`, `trackDays`/`artistDays`/`albumDays`). Caps: 36 months, 600 tracks, 400 names. | Local monthly listening history for Replay & Top Picks. |
| `filesDir/listening-peers/<deviceId>/` & `filesDir/listening-synced/` | `PeerListening` & `ReplaySync` | JSON (`DeviceManifest` v1 + `<YYYY-MM>.json`) | Multi-device listening stats synced via Google Drive `appDataFolder`. |
| `filesDir/artist_facts.json` | `ArtistFacts` | JSON (`Stored` v2, cap 4,000) | Cached Last.fm `artist.getTopTags` genre facts for Replay. |
| `filesDir/replay_heatmaps.json` | `BestParts` | JSON (`Stored` v1, cap 500) | Peak chorus/heatmap timestamps for scrubber highlights. |
| `filesDir/smart_analysis/<hash>_<len>.json` | `AnalysisStore` | JSON (`Stored` schema v3, cap 2,000) | Cached Automix DSP + ONNX beatgrid, key, energy curves, vocal masks, and mix candidates. |
| `filesDir/top_picks_v4.json` | `MainViewModel` | JSON | Cached Home Top Picks shelf. |
| `filesDir/{beat_this_final0_q8,vocals_umxhq_int8}.onnx` | `AutomixModels` | Binary ONNX (SHA-256 verified) | Downloaded on-demand Automix ML models. |
| `filesDir/downloads/`, `filesDir/offline-hls/<sha256_16>/`, `filesDir/download-artwork/<sha256>.jpg` | `Downloads`, `DownloadStore`, `OfflineHls`, `MediaTagger` | Audio files (`.flac`, `.m4a`, `.m4s` + `playlist.m3u8` + `lyrics.lrc`), JPEG covers | App-private offline downloads & artwork sidecars (public exports go to `Music/BitChord` via `MediaStore`). |
| `cacheDir/lyrics_translation_v3/<sha256>.json.gz` | `LyricsTranslation` | GZIP JSON (`CACHE_VERSION = 3`, 2 MB LRU) | Cached translated/romanized lyrics. |
| `cacheDir/embedded_art/` & `cacheDir/updates/` | `LocalMediaRepository`, `AppUpdateChecker` | JPEGs / APKs | Extracted local file album art & downloaded update APKs. |

---

## 4. Other Modules' Storage
- **Go Backend (`backend/`)**: Pure in-memory `PartyStore` (`map[string]*Party`) and `presence.Tracker` (`map[[16]byte]entry`). Nothing is persisted to disk; parties expire after 2m empty (`EmptyPartyTTLMs`) or 12h max age (`PartyMaxAgeMs`).
- **Web App (`web/app/`)**: Uses browser **IndexedDB** (`idb` for Automix analysis DB `src/playback/automix/db.ts` and caches), **`localStorage`** (party settings, preferences), and **`sessionStorage`** (`'bitchord:party-session'` for active Listen Together rejoin state).
- **Wear OS (`wearos/`)**: Uses `cacheDir/update/BitChord.apk` for incoming OTA updates and Wearable `DataClient` cache for `/bitchord/now_playing`, `/bitchord/queue`, `/bitchord/outputs`, and `/bitchord/watch/info`.
