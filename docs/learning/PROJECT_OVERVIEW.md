# BitChord — Project Overview

## 1. What Is BitChord?

**BitChord** (`v1.10.1`, `versionCode = 43`, GPLv3) is a multi-platform, third-party YouTube Music client and audiophile-grade audio player. While its primary target is Android phones (`:app`), the repository also includes:

- **Android TV (`:tv`)** — A landscape D-pad/remote-first TV application reusing `:app`'s playback, data, and native layers while providing a TV-tailored UI, refresh-rate controller, USB drive scanner, and PIN-locked profile switcher.
- **Wear OS (`:wearos`)** — A companion watch app that acts both as a remote controller (syncing now-playing state, artwork mesh colors, queue, and volume over the Wearable Data Layer) and as an independent **watch speaker** streaming audio directly from the phone over a Wearable `ChannelClient` stream.
- **Web Player & MV3 Browser Extension (`web/`)** — A React + Vite web application (`@bitchord/app`) paired with a Chromium/Firefox Manifest V3 companion extension (`@bitchord/extension`) that bridges YouTube Music auth/playback, lyrics fetching, Spotify Canvas/Library, and Discord Rich Presence.
- **Listen Together & Live Presence Backend (`backend/`)** — A Go HTTP + WebSocket server powering real-time synchronized group listening ("Listen Together") parties and anonymous live-listener presence counts.
- **Shared Kotlin Multiplatform Core & UI (`:shared`, `:sharedUi`)** — Platform-agnostic domain models, InnerTube/lyrics/Spotify/Discord/source clients, Equalizer/AutoMix math, and Compose Multiplatform UI components (`NowPlayingScreen`, `SyncedLyricsPanel`, `ArtworkMeshBackdrop`, `CanvasArtworkPlayer`, `HomeScreen`, `ExploreScreen`, `MixesScreen`, `LibraryScreen`, `SearchScreen`).
- **Native C/C++ Audio & DSP Engines (`native/`, `app/src/main/cpp/`)** — Six Android JNI shared libraries providing offline audio analysis (tempo, beat, key, structure, vocal activity), two-deck time-stretched DJ loop-mixing (`signalsmith-stretch`), 1-bit DSD/DST decoding, AAudio exclusive output (`oboe`), and userspace USB Audio Class (UAC1/UAC2) isochronous bit-perfect transport (`libusb`).

> **Disclaimer from `README.md`:** BitChord is an independent, community-driven client not affiliated with Google LLC, YouTube Music, Spotify, Deezer, or Discord.

---

## 2. Core Purpose & Design Philosophy

1. **YouTube Music + Pluggable High-Res Sources:** Streams anything from YouTube Music via InnerTube/InnerTubeX/NewPipeExtractor, while allowing lossless/hi-res upgrades from pluggable HTTP Addons (with hardware-attested Android Keystore auth), sandboxed QuickJS modules, JioSaavn, local device storage, WebDAV, and SMB2 shares.
2. **Audiophile Playback Pipeline:** Goes beyond standard Media3 `ExoPlayer` by adding a dual-player architecture for seamless crossfading, a Float32 DSP chain (Spatial Audio, 10-slot Parametric/Dynamic Equalizer, Transition Filters, Loudness Normalization, Peak Limiter), DSD/DST decoding, and three bit-perfect output transports (Android 14 USB Mixer, AAudio Exclusive, and userspace `libusb` UAC1/UAC2).
3. **AI-Assisted Automix & DJ LoopMix:** Uses on-device DSP (`bitchord_analysis`) and quantized ONNX models (`beat_this_final0_q8.onnx` and `vocals_umxhq_int8.onnx`) plus `signalsmith-stretch` (`bitchord_loopmix`) to beat-match, tempo-ramp, and blend songs across vocal-free 1–4 bar loops.
4. **Rich Visual & Lyrics Experience:** Features dynamic artwork-extracted Material palettes, Haze frosted-glass and Android 13+ AGSL Liquid Glass refraction, word/syllable-synced lyrics from 11+ providers with inline translation/romanization, and animated album canvas (Spotify, Apple Music, Tidal, and community sources).
5. **Social & Cross-Device Continuity:** Supports synchronized Listen Together parties, Discord Rich Presence, Last.fm/Libre.fm and ListenBrainz scrobbling, Google Drive encrypted settings & Replay stats sync, Google Cast, home-screen widgets, Quick Settings tile, and Wear OS watch control/playback.

---

## 3. High-Level Architecture

```mermaid
flowchart TB
    subgraph Clients["Client Applications"]
        Phone["Android Phone (:app)"]
        TV["Android TV (:tv)"]
        Watch["Wear OS (:wearos)"]
        Web["Web App (web/app)"]
        Ext["MV3 Extension (web/extension)"]
    end

    subgraph SharedKMP["Shared Kotlin Multiplatform"]
        Shared[":shared (Models, InnerTube, Lyrics, Sources, DSP Math)"]
        SharedUI[":sharedUi (Compose UI, NowPlaying, Lyrics, Mesh)"]
    end

    subgraph NativeCpp["Native C/C++ (app/src/main/cpp + native/)"]
        Analysis["bitchord_analysis (DSP + Spectrograms)"]
        LoopMix["bitchord_loopmix (Signalsmith Stretch)"]
        DSD["bitchord_dsd & bitchord_dst"]
        BitPerfect["bitchord_exclusive (Oboe) & bitchord_usb (libusb)"]
        FFmpeg["libffmpegJNI (librempeg AC-4/ALAC/FLAC)"]
    end

    subgraph Backend["Backend (backend/ Go Server)"]
        GoServer["HTTP + WebSocket Server (Parties & Live Presence)"]
    end

    Phone --> SharedUI --> Shared
    TV -->|Reuses :app sources| Phone
    Phone --> NativeCpp
    Watch <-->|Wearable DataLayer| Phone
    Web <-->|Bridge Protocol| Ext
    Phone <-->|REST + WS| GoServer
    Web <-->|REST + WS| GoServer
```
