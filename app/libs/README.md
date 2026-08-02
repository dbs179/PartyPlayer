# app/libs

Place the Spotify **App Remote** AAR here:

```
spotify-app-remote-release-x.x.x.aar
```

It is downloaded from the Spotify Android SDK releases:
https://github.com/spotify/android-sdk/releases

Any `*.aar` in this folder is automatically added to the build (see
`app/build.gradle.kts`). The app's playback control (play/pause/skip,
live now-playing) requires this AAR, the Spotify app installed on the
device, and a Spotify Premium account.
