# BitChord — Backend Architecture Guide

The BitChord backend (`backend/`) is a stateless-on-disk, in-memory **Go 1.27.0** HTTP and WebSocket server (`github.com/gorilla/websocket v1.5.3`) that powers **Listen Together** synchronized group listening parties and **Live Presence** anonymous listener counts.

---

## 1. Initialization & Server Architecture (`backend/main.go`)

`main()` performs three steps:
1. Starts two background goroutines:
   - `startHeartbeatTicker()` — periodically broadcasts `state` frames to active parties, sweeps disconnected members and expired parties, and drops orphaned hub rooms.
   - `startPresenceSweeper()` — sweeps expired presence pings every `15s`.
2. Registers HTTP and WebSocket handlers on `http.NewServeMux()`.
3. Wraps the mux in `corsMiddleware(mux)` and starts `http.Server` on `0.0.0.0:<PORT>` (default `8000`) with `ReadHeaderTimeout: 10s`, `ReadTimeout: 20s`, `WriteTimeout: 20s`, and `IdleTimeout: 60s`.

---

## 2. Packages & Responsibilities

| Package | Responsibility |
| :--- | :--- |
| `backend/clock` | `NowMs()` anchors `time.Now()` once at startup and advances via `time.Since(epochMonotonic)`, preventing host NTP clock steps from shifting party playback anchors. |
| `backend/config` | Reads all `JAM_*` and `PORT` environment variables at init (party limits, heartbeat interval, grace/TTL windows, rate limits, proxy trust, allowed CORS origins, presence knobs). |
| `backend/codes` | Generates and normalizes 6-character party codes from a 33-character unambiguous alphabet (`0-9`, `A-Z` minus `I`, `L`, `O`, mapping `I`/`L`→`1` and `O`→`0` on input). |
| `backend/protocol` | Defines all JSON wire frames (server→client: `welcome`, `state`, `queue`, `members`, `pong`, `error`, `bye`, `activity`; client→server: `ping`, `control`, `sync`, `syncQueue`, `report`), control action enums, `HostOnlyControl` restrictions, and `JoinRequest.Validate()`. |
| `backend/hub` | Manages active WebSocket connections (`sockets[code][memberId] -> *SafeConn`). `SafeConn` serializes writes with a mutex and 5s write deadline. `Hub.Broadcast` snapshots targets under `RLock` and fans out writes concurrently per socket. |
| `backend/party` | Holds `PartyStore` (`map[string]*Party`), per-party `sync.Mutex`, `Member` records (with 48-hex-char bearer tokens and token-bucket rate limiters), and `PlaybackState` (anchor-and-offset math, monotonic `Seq` & `QueueSeq`, 26-track max queue). |
| `backend/presence` | Tracks active app/web clients in memory (`seen map[[16]byte]entry`) with lock-free `atomic.Pointer[Counts]` reads for `/api/stats/live` and `/api/stats/live/badge.svg`. |

---

## 3. Synchronization & Party Lifecycle

### Anchor-and-Offset Playback Model (`party.PlaybackState`)
Rather than streaming audio through the server, the server stores:
- `Track`, `Queue` (up to `1 + 25` upcoming tracks), `QueueIndex`, `IsPlaying`
- `PositionMs` and `AnchorMs` (server clock timestamp in ms)
- Monotonic `Seq` (playback mutations) and `QueueSeq` (queue mutations)

When `Play`, `Seek` (while playing), or `SetTrack` (while playing) occurs, `AnchorMs` is set to `clock.NowMs() + PlayLeadMs` (`350ms` in the future) so all clients schedule playback at the same server instant. Current position at any `serverMs` is:
- If paused: `PositionMs`
- If playing: `PositionMs + max(0, serverMs - AnchorMs)` (clamped to `Track.DurationMs` if positive)

### Authentication, Rejoin & Host Succession
- **Bearer Tokens**: Creating or joining a party generates a 24-byte random hex token (`48` chars), verified with `subtle.ConstantTimeCompare`.
- **Rejoin Idempotency**: If a `deviceId` already exists in `Party.Members`, `Join` requires `Authorization: Bearer <rejoinToken>` matching that member's token (`401 rejoin_denied` otherwise) and preserves the same token so retries are idempotent.
- **Host Succession**: When a host leaves or times out, `Party.Remove` promotes the next remaining member (`next.IsHost = true`) and preserves `HostOnlyControl`.
- **Control Permissions**: 12 playback/queue actions are gated by `HostOnlyControl` when enabled; `kick`, `setMaxMembers`, and `setHostOnlyControl` are always host-only.

### Background Sweeping & Heartbeats
- **Heartbeat Pass (`heartbeatPass`)**: Every `JAM_STATE_HEARTBEAT_MS` (default `5000ms`), broadcasts `state` frames concurrently to parties with online sockets, runs `PartyStore.Sweep(now)` (evicts disconnected members past `45s` `DisconnectGraceMs`, empty parties past `2m` `EmptyPartyTTLMs`, and any party past `12h` `PartyMaxAgeMs`), broadcasts `members` updates, and drops expired rooms from `Hub`.
- **Presence Sweeper**: Every `15s`, drops UUIDs older than `PresenceIntervalSec + PresenceGraceSec` (default `300s + 90s`) and updates `Counts{Online, Android, PC, Browser, UpdatedAt}`.

---

## 4. Middleware, Security & Rate Limiting

- **CORS (`corsMiddleware`)**: Exact origin matching against `JAM_ALLOWED_ORIGINS` (no wildcards). Disallowed non-empty `Origin` preflight `OPTIONS` requests receive `403`. Live stats endpoints (`/api/stats/live*`) explicitly allow `*`.
- **Proxy IP Extraction (`clientIP`)**: Reads `X-Forwarded-For` (last valid IP hop) only when `JAM_TRUST_PROXY=true`; otherwise uses `RemoteAddr`.
- **IP Rate Limiters**: Fixed-window per-IP limiters for party creation (`JAM_CREATE_RATE_PER_MINUTE=2`, max `10,000` keys) and presence pings (`JAM_PRESENCE_PINGS_PER_MINUTE=20`, max `100,000` keys).
- **Per-Member WS Rate Limiting**: Token buckets inside `Member` cap control actions (`25/s`) and incoming WS frames (`30/s`).
- **Payload & Idle Limits**: `16 KiB` max HTTP JSON body and WebSocket frame size; `15m` (`ConnectionIdleMs`) WebSocket read deadline.

---

## 5. Deployment (`backend/deploy/`, `backend/render.yaml`)

- **Oracle Cloud VM (`setup.sh`, `bitchord-jam.service`, `Caddyfile`, `bitchord-deploy.sh`)**: Runs Go binary on `127.0.0.1:8000` under systemd sandboxing, fronted by Caddy (reading `CF-Connecting-IP` from Cloudflare CIDRs, answering `/healthz` directly, `MemoryMax=750M`), plus a systemd watchdog restarting Caddy on consecutive `/healthz` failures and an SSH-forced deploy script triggered by `.github/workflows/deploy-backend.yml`.
- **Render (`render.yaml`)**: Free-tier Go service in Singapore with `healthCheckPath: /healthz`.
