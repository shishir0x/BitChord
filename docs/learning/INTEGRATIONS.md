# BitChord — External Integrations Guide

Every external service and platform integration observed in BitChord is documented below.

---

## 1. YouTube Music / InnerTube & Extraction
- **Purpose**: Primary music catalog, search, home/explore/mixes feeds, library/playlists, history reporting, and audio/video streaming.
- **How It Connects**:
  - **InnerTube API**: `https://music.youtube.com/youtubei/v1` (`WEB_REMIX` `67`, `ANDROID_MUSIC` `21`), `https://www.youtube.com` (`WEB`), `https://www.youtube.com/sw.js_data` (visitorData).
  - **Stream Extraction**: **InnerTubeX** (`com.metrolist.innertubex`) with QuickJS EJS cipher solving + WebView BotGuard PoTokens (`PoTokenWebView` on Android; `bgutils-js` + `youtubei.js` + `googlevideo` SABR on Web), with **NewPipeExtractor** (`v0.26.3`) as fallback.
  - **Auth**: WebView Google login (`YtMusicLoginScreen`) capturing cookies + `ytcfg` (`pageId`, `dataSyncId`, `authUser`). Requests signed with `SAPISIDHASH` + `X-Goog-PageId` + `X-Goog-AuthUser`. Supports multi-account & Brand channel switching (`AccountSessions`, `AccountTransitionJournal`).
  - **History Reporting**: `PlaybackTracker.kt` (`app`) and `historyReporting.ts` (`web`) ping `videostatsPlaybackUrl`, `atrUrl`, and `videostatsWatchtimeUrl` every 30s.

## 2. Spotify (Canvas, Library, Playlist Import)
- **Purpose**: Motion Canvas videos (`*.cnvs.mp4`), browsing user Spotify playlists/Liked Songs, and importing public playlists into YouTube Music.
- **How It Connects**:
  - **Auth**: `SpotifyLoginScreen` captures `sp_dc` cookie into `AuthStore`; `SpotifyToken` harvests short-lived Bearer `accessToken`, `clientId`, and `Client-Token` via offscreen WebView JS hook on `open.spotify.com` (in `web/`, handled by the MV3 extension `lib/spotify.ts`).
  - **Endpoints**: `api-partner.spotify.com/pathfinder/v1|v2/query` (GraphQL search, canvas, library), `api.spotify.com/v1/{search,albums}` fallback, `spclient.wg.spotify.com/canvaz-cache/v0/canvases` (protobuf fallback), and unauthenticated `open.spotify.com/embed/playlist/{id}` (`__NEXT_DATA__`) for public playlist import (`SpotifyImporter` + `TrackMatcher`).

## 3. Discord Rich Presence
- **Purpose**: Displays live listening status, track/artist, album art, speed-adjusted progress, audio quality line, and templated CTA buttons on the user's Discord profile.
- **How It Connects**:
  - **Auth**: `DiscordLoginScreen` captures user token from `discord.com/login` into `AuthStore` (in `web/`, handled by extension `lib/discord.ts`).
  - **Protocol**: Ktor WebSocket to `wss://gateway.discord.gg/?v=9&encoding=json` (`DiscordWebSocket`, `KizzyRPC`, `applicationId = "1543679166967193620"`, `SuperProperties`) + Discord REST for user info and external asset proxying (`ExternalAssets`).

## 4. Last.fm / Libre.fm & ListenBrainz
- **Purpose**: Track scrobbling (`now playing` + `scrobble`) and genre tags for Replay (`artist.getTopTags`).
- **How It Connects**:
  - **Last.fm / Libre.fm (`LastFM.kt`, `ArtistFacts.kt`)**: `POST https://ws.audioscrobbler.com/2.0/` (or `https://libre.fm/2.0/` / custom URL) signed with MD5 `api_sig` using `BuildConfig.LASTFM_API_KEY` & `LASTFM_SECRET`.
  - **ListenBrainz (`ListenBrainzManager.kt`)**: `POST https://api.listenbrainz.org/1/submit-listens` with `Authorization: Token <userToken>`.
  - **Reliability**: Failed submissions are queued in `ScrobbleOutbox` (`bitchord_scrobble_outbox`, max 500) and retried by `ScrobbleRetryWorker`.

## 5. Lyrics & Translation Providers (`LyricsRepository.kt`, `LyricsTranslation.kt`)
- **Lyrics Providers (11 visible + 2 hidden)**:
  1. `LrcRed` (`lrc.red` — Apple TTML)
  2. `BiniLyrics` (`lyrics-api.binimum.org` — ISRC + TTML)
  3. `BetterLyrics` & `BetterLyricsPortato` (`lyrics-api.boidu.dev/{getLyrics,qq/getLyrics}`)
  4. `LyricsPlus` (races community mirrors `lyricsplus.prjktla.my.id`, `lyricsplus.binimum.org`, etc.)
  5. `Unison` (`unison.boidu.dev/lyrics`)
  6. `YouTubeTranscript` & `YouTubeMusic` (InnerTube `/get_transcript` and `ANDROID_MUSIC` `/browse`)
  7. `KuGou` (`mobileservice.kugou.com`, `lyrics.kugou.com`)
  8. `LrcLib` (`lrclib.net/api/{get,search}`)
  9. `Genius` (`genius.com/api/search/multi` + Jsoup scrape, lazy fallback)
  10. Hidden in UI: `SimpMusic` (`api-lyrics.simpmusic.org/v1/{videoId}`), `Megalobiz` (`megalobiz.com/searchall`)
- **Translation & Romanization**: `https://translate.googleapis.com/translate_a/single` (`client=dict-chrome-ex`) + `https://inputtools.google.com/request` (native-script restoration fallback).

## 6. Apple Music, Tidal, Community Canvas & Artist Signatures
- **Apple Music (`AppleMusicCanvas.kt`, `AppleArtistArt.kt`, `AppleCatalogue.kt`)**: Scrapes anonymous JWT from `music.apple.com/us/browse` to query `amp-api.music.apple.com/v1/catalog/{storefront}/...` for HLS motion covers; queries `itunes.apple.com/{search,lookup}` and scrapes `music.apple.com` artist HTML `serialized-server-data` for hero photos, transparent logos, and color palettes.
- **Tidal Canvas (`TidalCanvas.kt`)**: `api.tidal.com/v1/search` (`X-Tidal-Token: vNVdglQOjFJJGG2U`) → `resources.tidal.com/videos/<uuid>/1280x1280.mp4`.
- **Community Canvas (`CommunityCanvas.kt`)**: `https://vivimusicanvas.mkmdevilmi.workers.dev/canvas.json`.
- **Artist Signatures (`ArtistSignatures.kt`)**: User-configured base URL (`/v1/health`, `/v1/signatures?artist=...`) returning SVG/PNG ink signatures.

## 7. Pluggable Sources (Addons, QuickJS Modules, JioSaavn, WebDAV, SMB2)
- **Addon Auth Server (`AddonAuth.kt`)**: Default `https://bitchord-auth.kushagrasingh.in` (`/v1/challenge`, `/v1/attest`) using `AndroidKeyStore` ECDSA P-256 hardware attestation.
- **HTTP Addons (`AddonClient.kt`)**: Stateless `/manifest.json`, `/search`, `/stream/{id}`.
- **QuickJS Modules (`ModuleManager.kt`, `QuickJsExecutor.kt`)**: Fetches module index & runs sandboxed JS with SSRF-guarded `fetch`.
- **JioSaavn (`JioSaavnService.kt`)**: `https://www.jiosaavn.com/api.php` (DES/ECB/PKCS5Padding decryption key `"38346591"`).
- **WebDAV & SMB2 (`WebDavClient.kt`, `SmbClient.kt`)**: `PROPFIND` + Basic Auth + upload; SMB2 via `smbj`.

## 8. Google Drive Backup, Cast, Wear OS, GitHub Updater & Presence
- **Google Drive (`DriveAuth.kt`, `DriveApi.kt`)**: Play Services `Identity.getAuthorizationClient` (`drive.appdata` scope) backing up settings and multi-device Replay listening stats (`googleapis.com/drive/v3/...`).
- **GitHub Releases (`AppUpdateChecker.kt`)**: `https://api.github.com/repos/kushagrasinghx/BitChord/releases/latest` (ABI-matched APK + SHA-256 verification).
- **Listen Together & Live Presence (`ListenTogether.kt`, `AndroidPresence.kt`)**: Default `https://bitchord-listen-together.onrender.com`; `AndroidPresence` targets `https://api.bitchord.kushagrasingh.in/api/presence` (currently `enabled = false` in `AndroidPresence.install()`).
- **Google Cast & Wear OS**: Cast `DEFAULT_MEDIA_RECEIVER_APPLICATION_ID`; Wear OS DataLayer + wireless ADB (`libadb-android`).
