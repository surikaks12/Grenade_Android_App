# Grenade Android App

Native Android client (Kotlin, Jetpack Compose, MVI) for the Grenade card game, playable over the internet. Players sign in anonymously with Firebase, and a Cloud Function acts as the referee, so nobody (including the room creator) can see other players' hands or change the rules.

## Status

The card rules engine has 18 passing Node unit tests (`functions/test`). The Android app and the Firebase wiring (`functions/store.js`, `functions/index.js`, the database rules) have **not** been fully compiled, deployed, or run on a device yet. Test with two phones or emulators before any store submission.

## How it works

```
Phone --callable function `action`--> Cloud Function (rules, shuffle, scoring)
  ^                                         |
  +-- private view at views/{room}/{uid} <--+   (hands and deck stay in rooms/{room}, unreadable by clients)
```

- `functions/game.js`, `functions/room.js`: pure rules and per-player views.
- `functions/store.js`, `functions/index.js`: Realtime Database persistence and the callable `action` function.
- `database.rules.json`: clients can read only their own view and cannot write anything.
- `app/`: MVI client. `GameIntent` goes to `GameViewModel`, then the repository, and a reducer turns the private view into `UiState`.

## Set up the backend (one time)

The project id in `.firebaserc` is `grenade-4d3b1`. In the Firebase console:

1. Upgrade to the Blaze plan (Cloud Functions require it). Add a budget alert.
2. Authentication, then Sign-in method: enable **Anonymous**.
3. Realtime Database: create the database.

Then, with Node 22 and the Firebase CLI installed:

```sh
npm install -g firebase-tools
firebase login
cd functions && npm install && npm test && cd ..
firebase deploy --only functions,database
```

## Add your Firebase config (required before building)

`app/google-services.json` is **not** in this repository. It is listed in `.gitignore`, and the app will not build without it. Each developer adds their own copy:

1. Open the Firebase console, then Project settings, then Your apps.
2. Select the Android app with package `com.surikaks.grenade` (add it first if it does not exist).
3. Click **Download google-services.json** and place it at `app/google-services.json`.

Git will ignore the file, so it will not be committed by accident.

## Build and run the app

Requires Android Studio, JDK 17+, and Android SDK 36. Add `google-services.json` as described above, open the project, let Gradle sync, and run on two devices or emulators. One player taps **Create room** and shares the six-character code; the others tap **Join**.

```sh
./gradlew testDebugUnitTest assembleDebug
```

The Gradle wrapper JAR is not included; Android Studio sets it up, or run `gradle wrapper` once. Library versions in `gradle/libs.versions.toml` are a conservative baseline; update them in Android Studio. If Gradle sync fails on the Google Services plugin with the Android Gradle Plugin used here, bump `googleServices`.

## Release build

Create a git-ignored `keystore.properties` in the project root:

```
storeFile=release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Then run `./gradlew bundleRelease`. Release builds enable R8 shrinking.

## Security notes

- `app/google-services.json` is git-ignored and not published. Its API key is not a true secret, because it ships inside every APK, but keeping it out of a public repository avoids automated secret-scanning alerts and casual abuse. An earlier version of the file was committed, so treat that key as public: restrict it in Google Cloud Console (Credentials, then the key, then Android apps with package `com.surikaks.grenade` and your signing certificate SHA-1, plus an API restriction to Firebase APIs).
- Protect your bill: keep the budget alert, and turn on **Firebase App Check** (Play Integrity) and enforce it for the function and the database.
- Players cannot read the deck or other hands: the database rules deny all client access except a player's own view.
- Your seat is your anonymous Firebase account. Clearing app data or reinstalling creates a new identity and loses the seat.

## Before publishing to Google Play

- Launcher icon, screenshots, store listing, content rating, signed release bundle.
- Privacy policy URL and Data safety form (player names and an anonymous account id are sent to Firebase).
- Check Google Play's current target API requirement.
- App Check and API key restrictions (above).
- Real-device tests: create/join, both declaration modes, reconnect, rotation, offline, airplane mode, small screens, TalkBack.
- Choose a license; none is included.

## Known limitations

- All players show as online; there is no presence tracking, and a game waits for a player who left.
- Two moves landing at the same instant could briefly show a stale table until the next move.
- Rooms are deleted after 24 hours without activity (scheduled function).
- No push notifications or background play; foreground only.
- Invites share the room code as text; there are no deep links.
