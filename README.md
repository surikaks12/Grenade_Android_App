# Grenade Android App

Native Android client (Kotlin, Jetpack Compose, MVI) for the Grenade card game. You can play online with friends in a room, or offline against 1 to 3 computer opponents. Online, players sign in anonymously with Firebase and a Cloud Function acts as the referee, so nobody (including the room creator) can see other players' hands or change the rules.

## Status

The online backend (Cloud Functions and database rules) is deployed to the Firebase project `grenade-4d3b1`, and the card rules engine has Node unit tests (`functions/test`; run `npm test` in `functions` for the current count). The current features have been tested on a device: offline play against the computer, the swipeable How to play slides (also opened by the table's ? button), the settings dialog with vibration, the centered table layout, the caught-declaration scoring rule below, the halving rule below, the smaller database storage format, the landscape layout, and the compact results screens (portrait and landscape). Before any store submission, still test a full online game with two or more phones and the other items in the checklist below. After changing anything in `functions/`, run `firebase deploy --only functions` so online games use it; the halving fix only reaches online games after that deploy.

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
- **Halving:** after the points are added, a player whose score changed this round and now sits on a positive exact multiple of 50 (50, 100, 150 or 200) is halved once. A score that did not change, for example one already halved to 50 that adds nothing in a later round, is not halved again. It is halved again only when a later round changes it and it lands on another multiple of 50, whether in one round or over several (50 + 50 = 100 becomes 50; 20 + 30 = 50 becomes 25).
- **Elimination:** a score above 200 (after halving) eliminates the player. The last player left wins.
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
- **Results and game over (portrait):** the message and who declared at the top, then every player's revealed hand as small cards with "before + added = after" under it (one column for up to 4 players, two columns for more), so it fits without scrolling. The **Next round** button (or **Back to start** after an offline game) is in the bottom bar. (`PortraitResults` in `ui/GrenadeScreen.kt`)
- **Settings:** the gear is on every screen. It opens a dialog with a **Vibration** switch, which is on by default and saved on the phone. When on, a rejected move at the table makes the phone buzz twice. (`ui/SettingsDialog.kt`, `ui/Haptics.kt`)
- **Errors:** invalid moves and connection problems appear as a red message pinned to the bottom of the screen and disappear after a few seconds.

The older written-rules overlay (`RulesOverlay` in `ui/HowToPlaySection.kt`) is no longer shown anywhere and can be deleted.

### Landscape layout

The app switches layout when the phone is held sideways (`LocalConfiguration` orientation in `ui/GrenadeScreen.kt`). Portrait is the original layout. The goal in landscape is that no screen needs scrolling; scrolling stays in the code only as a fallback for very short screens or very large text sizes.

- **First, join and offline pages:** two columns, centered and up to 760 dp wide (`PageLayout` in `GrenadeScreen.kt`). Logo on the left and controls on the right on the first page; explanation on the left and controls on the right on the other two.
- **Lobby and play:** `ui/LandscapeTable.kt`. The table keeps its oval shape on the left (56 percent of the width, between 340 and 460 dp wide, full height). On the right are whose turn it is, your hand as small cards you tap to select, and the Play (or End turn) and Declare buttons. There is no bottom bar in landscape. The deck and the previous play are tappable, and draws are animated (yours flies into your hand, other players' fly to their seat).
- **Results and game over:** `LandscapeResults` in `LandscapeTable.kt`. The left three quarters show the message, who declared and a grid of every hand with its score change (2 columns for up to 4 players, 3 for 5 to 6, 4 for 7 to 8). The right quarter holds the **Next round** button (or **Back to start**, or the waiting message), centered both ways.
- **How to play slides:** picture on the left, title and text on the right, with smaller text so the longest slide fits.

The landscape table has its own card drawing and flying-card animation (the `Ls` functions in `LandscapeTable.kt`), separate from the portrait ones in `ui/PokerTable.kt` and the result cards in `GrenadeScreen.kt`. If you change how cards look or how draws animate, change them in each place.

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
- Landscape and results screens: tested on one device. Still worth a check on a small and a large phone: a hand of more than 10 cards, the results screens with 2, 4 and 8 players, the slides (the Safe or caught and Scoring slides have the most text), and rotating in the middle of a round.
- Choose a license; none is included.

## Known limitations

- Online, all players show as online; there is no presence tracking, and a game waits for a player who left.
- Two online moves landing at the same instant could briefly show a stale table until the next move.
- Online rooms are deleted after 2 hours without activity. A scheduled function checks every 30 minutes, so a room is removed between 2 and 2.5 hours after its last move, along with the players' private views and the room pointers of its players.
- Offline games cannot be resumed and use only the default room options.
- The table is at most 316 dp tall (`TableHeight` in `ui/PokerTable.kt`), so on very tall screens there is empty space around the table and hand block.
- In landscape the table is never narrower than 340 dp, so on a very narrow phone the hand column beside it is tight.
- The results screens are tuned for up to 8 players with hands of about 5 cards; much larger hands or text sizes may fall back to scrolling.
- No push notifications or background play; foreground only.
- Invites share the room code as text; there are no deep links.
