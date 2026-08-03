# Party Player (Android)

A personal Android music player that reuses your **Spotify** playlists to build a
**never-ending queue** of random songs - your own endless party shuffle instead
of Spotify's DJ. Inspired by the PartyQueue web app, ported from Sonos to the
Spotify app on your phone.

## What it does

- **Bulk add** 2 / 5 / 7 / 10 random songs drawn from playlists you pick.
- One random song per playlist per round, **avoiding the same artist back-to-back**,
  de-duped against what's already queued.
- **Music Mix** — mood presets (Party / Chill / Heavy / …) and Last.fm genre chips
  that filter Random and Never-Ending.
- **Smarter selection** — PartyQueue-style song memory, per-artist window/cap,
  strict fill, skip-artist cooldown, and exact genre-lane continuity (with
  soft bridging between sets and Last.fm lane-chart top-ups).
- **Discover** — optionally mix in Last.fm “Songs Like” tracks from outside your
  playlists (default ~2 per batch).
- **DJ announcements** — between sets, pause Spotify and play a Home Assistant
  TTS clip (ElevenLabs/OpenAI), with Android TTS fallback. Works off Wi‑Fi when
  HA is reached via Cloud / tunnel URL (same as the Companion app).
- **Never-Ending Queue**: when you're on the last song, adds a set of 5 and
  plays a DJ announcement before the new set.
- Full **transport controls** (play / pause / next / previous / shuffle) and a live
  Now Playing card, driven by the Spotify App Remote SDK.

## Architecture

| Concern | Mechanism |
| --- | --- |
| Login | Authorization Code + PKCE (AppAuth), tokens in EncryptedSharedPreferences |
| Playlists, tracks, queue read, add-to-queue, search | Spotify Web API (Retrofit/OkHttp) |
| Genres + Discover + lane hits | Last.fm API (optional key in-app) + on-device caches |
| DJ TTS | Home Assistant REST (`tts_get_url`) + on-device playback |
| Playback + live now-playing | Spotify App Remote SDK (local AAR in `app/libs`) |
| UI | Jetpack Compose + Material 3 |

## Setup

See [SETUP.md](SETUP.md) for the one-time Spotify Developer app registration,
Client ID, optional Last.fm key, and build/install steps.

## Build

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio1\jbr"
.\gradlew.bat assembleDebug
```

Requires: Spotify Premium, the Spotify app installed on the device, Android 8.0+.
