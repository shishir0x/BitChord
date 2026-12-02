# BitChord — API & Protocol Guide

BitChord defines four internal/first-party API & IPC protocols, plus a local TV HTTP server.

---

## 1. Go Listen Together & Presence Server (`backend/main.go`)

Base URL (default): `https://bitchord-listen-together.onrender.com` (and `https://api.bitchord.kushagrasingh.in` in `.github/workflows/deploy-backend.yml`). Max JSON/WS frame size: `16 KiB`.

### REST Endpoints
| Method & Path | Auth | Rate Limit | Purpose & Response |
| :--- | :--- | :--- | :--- |
| `GET /` | None | — | Service status: `{ service: "bitchord-listen-together", members, parties, serverMs }`. |
| `GET /healthz` | None | — | Health check: `{ ok: true, serverMs }` (answered directly at Caddy in prod). |
| `GET /api/time` | None | — | Server clock sync: `{ serverMs }`. |
| `POST /api/parties` | None | `2/min` per IP | Creates a party (`JoinRequest`: `userId`, `deviceId`, `displayName`, `avatarUrl?`, `maxMembers?` 2..10, `autoplayEnabled?`). Returns `201` `{ code, token, you, party }`. |
| `POST /api/parties/{code}/join` | Optional `Bearer <rejoinToken>` | — | Joins party (or rejoins same `deviceId` with matching token). Returns `200` `{ code, token, you, party }` or `401 rejoin_denied` / `409 party_full`. |
| `GET /api/parties/{code}/preview` | None | — | Unauthenticated preview: `{ code, hostName, memberCount, maxMembers, isFull, members: [{ displayName, avatarUrl, isHost }] }`. |
| `GET /api/parties/{code}` | `Bearer <token>` | — | Full `Party` wire snapshot (`PlaybackState`, `Queue`, `Members`). |
| `POST /api/parties/{code}/leave` | `Bearer <token>` | — | Leaves party, sends `bye` frame, broadcasts `members`, returns `{ ok: true }`. |
| `POST /api/presence` | Origin check for `browser` | `20/min` per IP | Heartbeat `{ id: "<uuid>", platform: "android"\|"pc"\|"browser", open: bool }`. Returns `{ intervalSec }`. |
| `GET /api/stats/live` | None (`CORS *`) | — | Live counts `{ online, android, pc, browser, updatedAt }` (`max-age=15`). |
| `GET /api/stats/live/badge.svg` | None (`CORS *`) | — | Shields-style `"LISTENING NOW: <Online>"` SVG (`no-cache`). |
| `GET /invite/{code}` | None | — | HTML landing page with `bitchord://party/{code}?server=...` and Android `intent://` deep link. |

### WebSocket Endpoint: `GET /ws/parties/{code}`
- **Auth**: `Authorization: Bearer <token>` header (Android) or WS subprotocol `bitchord.v1, bitchord.token.<token>` (Web).
- **Rate Limits**: `25/s` control actions, `30/s` incoming frames, `15m` idle read deadline.
- **Client → Server Frames**:
  - `ping`: `{ type: "ping", clientMs }` → triggers `pong` (`clientMs`, `serverMs`).
  - `sync` / `syncQueue`: requests fresh `state` or `queue` snapshot.
  - `report`: `{ positionMs, isPlaying }` → server logs drift > `±1500ms`.
  - `control`: `{ action, ... }` where `action` ∈ `{ play, pause, seek, setTrack, setQueue, queueAdd, queueRemove, queueClear, queueMove, next, previous, kick, setMaxMembers, setAutoplay, setHostOnlyControl }`.
- **Server → Client Frames**: `welcome`, `state` (with `positionMs`, `anchorMs`, `seq`, `queueSeq`), `queue`, `members`, `pong`, `activity`, `error`, `bye`.

---

## 2. Pluggable Addon HTTP Protocol (`AddonClient.kt`, `AddonAuth.kt`)

Stateless HTTP JSON endpoints exposed by external audio addons:
- `GET {base}/manifest.json` — Addon metadata (`bitchordAuth: true` triggers TEE attestation).
- `GET {base}/search?q=&quality=&atmos=&title=&artist=` — Returns matching tracks and available qualities.
- `GET {base}/stream/{id}` — Returns stream URL / metadata.
- **BitChord Addon Auth (`AddonAuth.kt`, default `https://bitchord-auth.kushagrasingh.in`)**:
  - `GET /v1/challenge` → `{ challenge, serverTime }`
  - `POST /v1/attest` `{ challenge, chain: [<base64 AndroidKeyStore EC certs>], testerCode? }` → `{ token, expiresAt }`
  - Addon requests include `X-BitChord-Token` and `X-BitChord-Proof: v1.<ts>.<64-byte ECDSA sig>` over `"bitchord-addon-proof/v1\n<host>\n<ts>\n<tokenHash>"`.

---

## 3. Wearable Data Layer Protocol (`WearProtocol.kt`)

Shared between `:app` and `:wearos`:
- **Capabilities**: `bitchord_phone`, `bitchord_watch`.
- **DataClient (Phone → Watch)**:
  - `/bitchord/now_playing`: track metadata, playing/advancing state, position/anchor/speed, like/shuffle/repeat, 4 ARGB mesh colors, 240px JPEG cover `Asset`, volume, `KEY_WATCH_SPEAKER`.
  - `/bitchord/queue`: `KEY_CURRENT_INDEX`, `KEY_ITEMS` (with 96px JPEG thumbnails).
  - `/bitchord/outputs`: available phone audio outputs.
- **DataClient (Watch → Phone)**:
  - `/bitchord/watch/info`: `KEY_VERSION_CODE`, `KEY_VERSION_NAME`, `KEY_APK_SHA256`.
- **MessageClient**:
  - Watch → Phone (`/bitchord/command/<cmd>`): `sync`, `toggle`, `next`, `previous`, `like`, `shuffle`, `repeat`, `volume`, `queue`, `seek`, `skip_to`, `outputs`, `select_output`, `speaker_watch`, `speaker_status`.
  - Phone → Watch (`/bitchord/speaker/<cmd>`): `load`, `ahead`, `jump`, `play`, `pause`, `seek`, `repeat`, `volume`, `stop`; plus `/bitchord/watch/info_request`.
- **ChannelClient**:
  - `/bitchord/stream`: Watch sends `(uri, position, length)`, Phone replies `(STREAM_OK|STREAM_FAILED, resolvedLength, raw bytes)` for Watch-as-Speaker playback.
  - `/bitchord/watch/apk`: Phone streams `BitChordWear.apk` to Watch for OTA self-update.

---

## 4. Web App ↔ MV3 Extension Bridge (`web/shared/src/bridge/protocol.ts`)

- **Transports**: Chromium `chrome.runtime.sendMessage`/`connect` (`externally_connectable`); Firefox `window.postMessage` via `relay.content.ts`.
- **Methods**: `yt.fetch` (browser cookies + `SAPISIDHASH`), `yt.auth` / `yt.accounts`, `yt.stats`, `lyrics.fetch` (CORS-bypassing fetch with optional host permissions), `spotify.playlists` / `playlist` / `tracks` / `searchTracks` / `canvas`, `discord.presence`. *(Note: `addon.fetch` is declared in `BRIDGE_METHODS` but not yet handled in `background.ts`.)*

---

## 5. Android TV Local Auth & Remote Server (`tv/.../auth/TvAuthServer.kt`)

Embedded HTTP server on Android TV used for QR-code phone sign-in and optional remote control:
- Exposes `/remote`, `/api/status`, `/api/action`, `/api/search`, and `/api/play`.
- *Observed state in code:* `TvApp` and `TvSetupScreen` currently pass `allowPhoneSignIn = false` to `TvAccountDialog`, and remote callbacks (`statusProvider`, `onPlayPauseAction`, etc.) are not wired in `TvActivity`/`TvApp`.
