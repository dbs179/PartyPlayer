# Party Player (Android)

A personal Android music player that reuses your **Spotify** playlists to build a
**never-ending queue** of random songs - your own endless party shuffle instead
of Spotify's DJ. Inspired by the PartyQueue web app, ported from Sonos to the
Spotify app on your phone.

## What it does

- **Start Listening** on the Listen tab — one tap adds a set, turns on Never-Ending, and plays.
- **Bulk add** 2 / 5 / 7 / 10 random songs from the Mix tab.
- **Moods + decades** — Party / Chill / Heavy / … plus 60s–2020s era chips. Mood and decade stack (e.g. Party + 80s).
- **Random Mood / Random Decade** — Never-Ending rotates the mix between sets.
- **Genre lanes** — exact-lane sets with Last.fm lane-hits and era-hits top-ups.
- **Discover** — Last.fm Songs Like, kept in-era when a decade is on. Save finds to Liked Songs.
- **DJ announcements** — between sets (HA TTS or Android TTS), with decade/rotation copy, name, and catchphrase.
- **Kids lock** and **filter explicit** for car / family listening.
- Full **transport** (play / pause / next / previous) on a Pixel-sized Listen screen.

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
