# Grenade Android App

Native Android client (Kotlin, Jetpack Compose, MVI) for the Grenade card game. You can play online with friends in a room, or offline against 1 to 3 computer opponents. Online, players sign in anonymously with Firebase and a Cloud Function acts as the referee, so nobody (including the room creator) can see other players' hands or change the rules.

## Status

The online backend (Cloud Functions and database rules) is deployed to the Firebase project `grenade-4d3b1`, and the card rules engine has Node unit tests (`functions/test`; run `npm test` in `functions` for the current count). Several changes were made after the last full check and have not all been tested on a device: offline play against the computer, the swipeable How to play slides (also opened by the table's ? button), the settings dialog with vibration, the centered table layout, the caught-declaration scoring rule below, and the smaller database storage format. Build the app and test them on a real device before relying on them, and test a full online game with two or more phones before any store submission (see the checklist below). After changing anything in `functions/`, run `firebase deploy --only functions` so online games use it.

## How it works

```
Phone --callable function `action`--> Cloud Function (rules, shuffle, scoring)
  ^                                         |
  +-- private view at views/{room}/{uid} <--+   (hands and deck stay in rooms/{room}, unreadable by clients)
```

- `functions/game.js`, `functions/room.js`: pure rules and per-player views.
- `functions/store.js`, `functions/index.js`: Realtime Database persistence, the callable `action` function and the scheduled cleanup.
- `database.rules.json`: clients can read only their own view and cannot write anything.
- `app/`: MVI client. `GameIntent` goes to `GameViewModel`, then the repository (online) or the offline engine, and a reducer turns the resulting snapshot into `UiState`.

### Scoring rules

A player may declare from their third turn of a round. The declaration is **caught** if any opponent has a total equal to or lower than the declarer's.

- **Caught:** the declarer adds their own total plus the highest total among the other players. Every opponent with a higher total than the declarer adds their own total. Opponents with an equal or lower total add nothing (a tie counts as no points). This applies whatever the room's score-others option is.
- **Successful:** the declarer adds nothing. Opponents add their hand totals if the score-others option is on (the default).
- **Afterwards:** a positive score that is an exact multiple of 50 is halved once, and a score above 200 eliminates the player. The last player left wins.
- **Next round:** the winner of the round starts it. If the declaration was caught, the opponent with the lowest hand wins; ties go to the first player after the declarer.

The rules live in `functions/game.js` (online) and `offline/OfflineGame.kt` (offline); the written rules are in `ui/HowToPlaySection.kt` and `ui/HowToPlaySlides.kt`. Change them together.

### Offline play

Offline games never touch the network or Firebase. `offline/OfflineGame.kt` is a Kotlin port of the same rules as `functions/game.js` (5-card hands, legal plays, drawing from the deck or the previous play, declaring from your third turn, caught and safe scoring, halving at multiples of 50, elimination over 200). `offline/BotBrain.kt` holds the computer players. The view model applies your moves, then lets each computer take its turn one step at a time with a short pause (`BOT_THINK_MS` in `GameViewModel.kt`). If you change a rule in `functions/game.js`, make the same change in `OfflineGame.kt`.

The three difficulty levels:

- **Easy:** plays random legal moves, draws at random, and declares when its total is 10 or less, so it is often caught.
- **Medium:** plays the legal group worth the most points, takes a low card (4 or less) from the previous play, and declares at a total of 7 or less.
- **Hard:** remembers the cards it has seen and which cards opponents took from the previous play, estimates opponents' totals, and picks plays that leave the best hand after its draw. On its 3rd and 4th turn of a round it declares when its total is below 15 and it thinks the opponents are higher; from its 5th turn on it declares only when its total is below 7.

The thresholds are constants at the top of `BotBrain.kt`. An offline game cannot be resumed after you leave it, and it is lost if Android ends the app process.

## The app screens

- **Splash:** about 4 seconds. Five cards fan out, GRENADE appears under them, a fuse burns down, then a flash. Tap to skip. It does not replay on rotation. (`ui/SplashScreen.kt`)
- **First page:** the game logo, a name box, then **Create new room** and **Join or resume** side by side, a **Play offline vs computer** button, and a **How to play** button. The settings gear is in the top right.
- **Join page:** opens from Join or resume. Enter the six-character room code (pre-filled with your last room) and tap **Join or resume**. **Back** returns to the first page.
- **Offline page:** opens from Play offline. Choose your name, 1, 2 or 3 computer opponents, and Easy, Medium or Hard, then tap **Start game**.
- **How to play slides:** a full-screen set of 7 illustrated slides you swipe left and right (goal, play cards, draw, declare, safe or caught, scoring, next round). The X or the phone's back button closes it. The **How to play** button on the first page and the **?** button at the table both open these same slides. (`ui/HowToPlaySlides.kt`)
- **Table:** lobby, play, results and game-over screens. During play the table and your fanned hand are one block, centered vertically between the header and the buttons; on short screens the table shrinks to fit. The header has the back arrow, the room or offline label, an **Invite** button (online only), the settings gear and a **?** button that opens the slides. The back arrow or the phone's back gesture asks for confirmation: online, your seat stays in the room (use Join or resume with the same code to return); offline, the game ends.
- **Settings:** the gear is on every screen. It opens a dialog with a **Vibration** switch, which is on by default and saved on the phone. When on, a rejected move at the table makes the phone buzz twice. (`ui/SettingsDialog.kt`, `ui/Haptics.kt`)
- **Errors:** invalid moves and connection problems appear as a red message pinned to the bottom of the screen, stay visible while you scroll, and disappear after a few seconds.

The older written-rules overlay (`RulesOverlay` in `ui/HowToPlaySection.kt`) is no longer shown anywhere and can be deleted.

### Room options

The app does not show room option checkboxes. New rooms and offline games use fixed defaults: opponents **score their hands** on a successful declaration, and declaring happens **at the start of a turn** (not after discarding and drawing). The online backend still supports the other settings; to offer them again, re-add the options to the first page and pass them in the create request. The offline engine supports only the defaults.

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

Offline play and all screen changes need only a new app build, not a backend deploy.

## Data and running costs

Every move runs the `action` function, which reads the whole room, applies the move and writes each player's view. To keep downloads small:

- The saved room at `rooms/{code}/state` stores each card as its short id (for example the five of spades) instead of a full card object. `functions/store.js` expands it after loading and compacts it before saving (`compact` and `expand`); rooms saved in the older format still load.
- A player's view contains the last round's result only while the results or game-over screen is showing, and the saved room clears it when the next round starts.
- The scheduled cleanup deletes rooms and views that have had no move for 2 hours, and also the `userRooms/{uid}` pointers that referred to those rooms. Pointers left over from before this change are not removed automatically; delete them in the console if you like (it is safe when their rooms are gone).

Measured on a 2-player test, a move downloads about 3.4 KB. Rough monthly estimates, assuming each daily user plays 2 games a day at 4-player tables (about 77 backend calls and 0.45 MB of downloads per user per day) and Firebase's published Blaze prices: free up to about 800 daily users, about $170 at 10,000, about $1,900 at 100,000 and about $19,000 at 1 million. Check the Usage and billing page after a few real games; these are estimates, not guarantees.

Limits to plan for at large scale: one Realtime Database handles roughly 1,000 writes per second and 200,000 simultaneous connections, so very large audiences would need rooms spread across several databases; and `maxInstances` is 20 in `functions/index.js`, which should be raised before a big launch.

## Add your Firebase config (required before building)

`app/google-services.json` is **not** in this repository. It is listed in `.gitignore`, and the app will not build without it. Each developer adds their own copy:

1. Open the Firebase console, then Project settings, then Your apps.
2. Select the Android app with package `com.surikaks.grenade` (add it first if it does not exist).
3. Click **Download google-services.json** and place it at `app/google-services.json`.

Git will ignore the file, so it will not be committed by accident.

## Build and run the app

Requires Android Studio, JDK 17+, and Android SDK 36 (minimum Android 8.0, API 26). Add `google-services.json` as described above, open the project, let Gradle sync, and run on a device or emulator. To play online, run on two devices: one player enters a name and taps **Create new room**, then shares the six-character code (the **Invite** button sends it as text). The others enter a name, tap **Join or resume**, and type the code. To play offline, tap **Play offline vs computer** on one device.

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

- The launcher icon is a green grenade with five fanned cards (adaptive vector in `res/drawable` and `res/mipmap-anydpi-v26`). Still needed: a 512 x 512 PNG store icon (Android Studio: right-click `res`, then New, then Image Asset), screenshots, store listing, content rating, signed release bundle.
- Privacy policy URL and Data safety form (player names and an anonymous account id are sent to Firebase when playing online).
- Check Google Play's current target API requirement.
- App Check and API key restrictions (above).
- Real-device tests: create/join, reconnect, rotation, a full online round that ends in a declaration (check the results screen and the scores, including a caught declaration with three players), offline mode against each difficulty with 1 to 3 computers, vibration on and off, the How to play slides from both the first page and the table's ? button, airplane mode, small and tall screens (the table and hand block, the two first-page buttons side by side, the card fan on the splash), TalkBack.
- Choose a license; none is included.

## Known limitations

- Online, all players show as online; there is no presence tracking, and a game waits for a player who left.
- Two online moves landing at the same instant could briefly show a stale table until the next move.
- Online rooms are deleted after 2 hours without activity. A scheduled function checks every 30 minutes, so a room is removed between 2 and 2.5 hours after its last move, along with the players' private views and the room pointers of its players.
- Offline games cannot be resumed and use only the default room options.
- The table is at most 316 dp tall (`TableHeight` in `ui/PokerTable.kt`), so on very tall screens there is empty space around the table and hand block.
- No push notifications or background play; foreground only.
- Invites share the room code as text; there are no deep links.
