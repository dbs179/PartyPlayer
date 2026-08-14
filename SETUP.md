# Party Player - one-time setup

Party Player plays through the Spotify app on your phone, so it needs a (free)
Spotify Developer app registration. This is a 5-minute, one-time setup.

## Requirements

- Spotify **Premium** account (App Remote playback requires it).
- The **Spotify app** installed on the phone and logged in.
- Android phone on **API 26+** (Android 8.0+).

## 1. Create a Spotify Developer app

1. Go to <https://developer.spotify.com/dashboard> and log in.
2. Click **Create app**.
   - App name: `Party Player` (anything).
   - Redirect URI: `com.swinefeld.partyplayer://callback`
   - Which API/SDKs: check **Android** (Web API is included).
3. Save, then open the app's **Settings** and copy the **Client ID**.

## 2. Register the Android package + fingerprint

Still in the app's **Settings** (Android section), add:

- **Package name:** `com.swinefeld.partyplayer`
- **SHA-1 fingerprint** for the keystore you build with (debug or release).
  Generate it on your machine and paste the `SHA1:` line into the Spotify dashboard:

  ```powershell
  & "C:\Program Files\Android\Android Studio1\jbr\bin\keytool.exe" `
    -list -v -keystore "$env:USERPROFILE\.android\debug.keystore" `
    -alias androiddebugkey -storepass android -keypass android
  ```

  Use your release keystore instead when shipping a signed build.

Save.

## 3. Provide the Client ID to the build

Copy `spotify.properties.example` to `spotify.properties` and paste your Client ID:

```
SPOTIFY_CLIENT_ID=your_client_id_here
```

`spotify.properties` is gitignored. (You can also pass
`-PSPOTIFY_CLIENT_ID=...` on the Gradle command line.)

## 4. Build & install

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio1\jbr"
$env:ANDROID_HOME = "C:\Users\David\AppData\Local\Android\Sdk"
cd C:\APPS\PartyPlayer
.\gradlew.bat assembleDebug
# Plug in the phone (USB debugging on), then:
C:\platform-tools\adb.exe install -r app\build\outputs\apk\debug\app-debug.apk
```

## 5. (Optional) Last.fm for Genres & Discover

Music Mix moods/genres and Discover need a free Last.fm API key:

1. Create one at <https://www.last.fm/api/account/create>.
2. In Party Player → **Playlists** → gear icon → paste the key → **Save** (or **Test**).

Without a key, Random / Never-Ending still work from your playlists; genre chips
and Discover stay disabled. You can reuse the same key you use for PartyQueue.

After saving, the app warms artist tags in the background (throttled). Genre chip
counts and the “tracks match” hint improve as tagging completes.

## 6. (Optional) DJ announcements via Home Assistant

Between Random / Never-Ending sets, Party Player can pause Spotify, play a short
DJ line, then resume. TTS is generated the same way as PartyQueue: Home Assistant
ElevenLabs or OpenAI TTS.

1. In Home Assistant, create a **Long-Lived Access Token**.
2. In Party Player → **Playlists** → gear → **DJ announcements**:
   - Enable DJ announce
   - **URL**: the same remote URL the HA Companion app uses off Wi‑Fi
     (e.g. `https://xxxx.ui.nabu.casa`), not only `homeassistant.local`
   - Paste the token → **Test HA** → **Save**
   - Optionally **Preview** (uses HA TTS when configured, else Android TTS)

Local-only HA URLs (`http://192.168.x.x:8123`) work on home Wi‑Fi and fail on
cellular — enter your Cloud / tunnel URL if you want announces away from home.
Cleartext HTTP to a LAN address is allowed so those local URLs work on Android.

### Flights / offline

- **DJ voice:** If HA is unreachable, Party Player uses **on-device Android TTS**
  (Settings → Offline Android TTS, on by default). No network needed for speaking.
  Turn that off if you’d rather skip announces entirely when offline.
- **Queue top-ups:** Adding songs still needs Spotify online (Web API). Before a
  flight, download the playlists you care about in Spotify and run a large Random
  add / leave Never-Ending on while you still have wifi so the queue is already deep.
- **Last.fm / Discover / lane-hits:** Skipped automatically when offline; genre
  filtering keeps using the on-device cache.

## Notes / limitations

- Spotify's Web API can add tracks to the queue only **one at a time**, so the
  bulk add buttons issue requests sequentially (with rate-limit backoff).
  Random planning uses a **5.5s** budget for Discover / lane / era fills (playlist
  picks already cover the set), stale-while-revalidate playlist pools on disk, and
  overlaps session-start DJ TTS prep with play + queue.
- Queued tracks **cannot be removed or reordered** through Spotify's API, so the
  Queue screen is read-only.
- Playback requires an **active Spotify device**; connecting to the Spotify app
  (App Remote) and pressing play makes the phone the active device.
- Discover resolves Last.fm suggestions through Spotify search; thin similarity
  data or rate limits can yield fewer than the configured Songs Like per batch.
- Saving a Discover / lane / era find to Liked Songs needs the `user-library-modify`
  scope. Existing installs must log in to Spotify once more after this update.
