# Grenade Android App

Native Android client (Kotlin, Jetpack Compose, MVI) for the [Grenade Online](https://github.com/surikaks12/grenade-online) card game. It connects to the existing Node.js/Socket.IO server; it is not a WebView and does not replace the server.

## Status

The source was written from the server code (`server.js`, `game.js`, `public/app.js`). It has **not** been compiled, unit-tested, or run on a device or against a live server yet. Do that before any store submission (see the checklist below).

## Architecture (MVI)

```
Compose UI --GameIntent--> GameViewModel --> GameRepository --> Socket.IO server
     ^                          |                                     |
     |                          +--> GameEffect (share sheet)         |
     +------- UiState <-- reduceSnapshot <-- parsed server snapshot --+
```

- `domain/`: immutable models matching the server snapshot. The server stays authoritative for rules and scoring.
- `data/`: JSON parsing, Socket.IO transport, and DataStore session storage.
- `feature/`: `UiState`, `GameIntent`, `GameEffect`, snapshot reducer, and `GameViewModel`.
- `ui/`: Compose screens.

## Build

Requires Android Studio with JDK 17+ and Android SDK 36. Versions are pinned in `gradle/libs.versions.toml` to a conservative baseline; update them in Android Studio. `gradle-wrapper.properties` is included but the wrapper JAR is not, so open the project in Android Studio (which syncs Gradle) or run `gradle wrapper` once.

```sh
./gradlew testDebugUnitTest assembleDebug
```

## Run

1. Start the server from the original repo (`npm install && npm start`).
2. In the app enter the server address: `http://10.0.2.2:3000` for the emulator, or your HTTPS origin for a real deployment.
3. Create a room, or join with the six-character code.

Debug builds allow `http://`; release builds allow HTTPS only.

## Release build

Create a git-ignored `keystore.properties` in the project root:

```
storeFile=release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Then build an Android App Bundle with `./gradlew bundleRelease`. Release builds enable R8 shrinking.

## Before publishing to Google Play

Still needed (not in this repo):

- A deployed HTTPS game server. The app has no built-in server, so reviewers need a working address; consider a build-time default.
- Launcher icon (adaptive icon), screenshots, feature graphic, store listing.
- Privacy policy URL and Data safety form (the app sends the player name to your server and stores a seat token on-device).
- Content rating questionnaire, target audience, and a signed release bundle.
- Verify the target API level against Google Play's current requirement.
- Tests on real devices: host/join, both declaration modes, reconnect, rotation, offline, small screens, TalkBack.
- Choose a license; none is included.

## Known limitations

- Rooms live in server memory; a restart loses games.
- The seat token is stored unencrypted in app-private storage; only the latest seat is saved.
- No push notifications or background play; foreground only.
- Invites share the web link; Android App Links are not configured.
