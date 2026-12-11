# Grenade Android App

Native Android client (Kotlin, Jetpack Compose, MVI) for the Grenade card game. You can play online with friends in a room, find other players with Quick match, or play offline against 1 to 3 computer opponents. Online, players sign in anonymously with Firebase and a Cloud Function acts as the referee, so nobody (including the room creator) can see other players' hands or change the rules.

## Status

The online backend (Cloud Functions and database rules) belongs to the Firebase project `grenade-4d3b1`, and the card rules engine has Node unit tests (`functions/test`; run `npm test` in `functions` for the current count). After changing anything in `functions/` (the rules, Quick match, the host handover or the cleanup), run `firebase deploy --only functions` so online games use it; the new scheduled `handover` function may ask you to enable Cloud Scheduler.

Tested on a device: offline play against the computer, resuming a saved offline game, the guided tutorial, the quick rules sheet, the clearer play error messages (offline), the swipeable How to play slides (also reachable from the quick rules sheet), the settings dialog with vibration, the centered table layout, the caught-declaration scoring rule below, the halving rule below, the smaller database storage format, the landscape layout, the compact results screens (portrait and landscape), the back arrow icons, the new splash explosion, Quick match (including the offline-page fallback from the search dialog), the automatic host handover, the name field that starts with a capital letter but allows lower case, and hiding the loading bar while a move is sent. Before any store submission, still test a full online game with two or more phones and the other items in the checklist below.

Not yet confirmed in the live database: the cleanup of leftover room pointers (see Cleanup of old rooms). It has unit tests, but after deploying, export the database once and check that pointers to missing rooms are gone.

## How it works

```
Phone --callable function `action`--> Cloud Function (rules, shuffle, scoring)
  ^                                         |
  +-- private view at views/{room}/{uid} <--+   (hands and deck stay in rooms/{room}, unreadable by clients)
```

- `functions/game.js`, `functions/room.js`: pure rules and per-player views (`room.js` also holds the host-handover rule).
- `functions/matchmaking.js`: the pure Quick match logic (the waiting queue and building a started room).
- `functions/pointers.js`: cleanup of the `userRooms` pointers (the room code each player last joined), including the sweep that removes pointers whose room no longer exists. Tests: `functions/test/pointers.test.js`.
- `functions/store.js`, `functions/index.js`: Realtime Database persistence, the callable `action` function and two scheduled functions: `cleanup` (every 30 minutes) and `handover` (every minute).
- `database.rules.json`: clients can read only their own view and cannot write anything. The Quick match `queue` and `matches` nodes are only touched by the server.
- `app/`: MVI client. `GameIntent` goes to `GameViewModel`, then the repository (online) or the offline engine, and a reducer turns the resulting snapshot into `UiState`.
- `store-listing/`: Google Play listing material (see Before publishing to Google Play).

### Scoring rules

A player may declare from their third turn of a round. The declaration is **caught** if any opponent has a total equal to or lower than the declarer's.

- **Caught:** the declarer adds their own total plus the highest total among the other players. Every opponent with a higher total than the declarer adds their own total. Opponents with an equal or lower total add nothing (a tie counts as no points). This applies whatever the room's score-others option is.
- **Successful:** the declarer adds nothing. Opponents add their hand totals if the score-others option is on (the default).
- **Halving:** after the points are added, a player whose score changed this round and now sits on a positive exact multiple of 50 (50, 100, 150 or 200) is halved once. A score that did not change, for example one already halved to 50 that adds nothing in a later round, is not halved again. It is halved again only when a later round changes it and it lands on another multiple of 50, whether in one round or over several (50 + 50 = 100 becomes 50; 20 + 30 = 50 becomes 25).
- **Elimination:** a score above 200 (after halving) eliminates the player. The last player left wins.
- **Next round:** the winner of the round starts it. If the declaration was caught, the opponent with the lowest hand wins; ties go to the first player after the declarer.

The rules live in `functions/game.js` (online) and `offline/OfflineGame.kt` (offline); the written rules are in `ui/HowToPlaySection.kt`, `ui/HowToPlaySlides.kt` and the quick rules sheet in `ui/TutorialCoach.kt`. Change them together.

### Quick match

The **Quick match** button on the first page finds other online players and starts a game with them, with no room code.

- **Searching:** the app signs in, then calls the `action` function with `findMatch` every 3 seconds (`MATCH_POLL_SECONDS` in `GameViewModel.kt`). The server keeps a queue (`queue` in the database, no client access). When 2 to 4 players are waiting, the longest-waiting players are matched (up to 4), a room is created and started automatically, and every matched player is pointed at it. A player who was matched while their app was between polls collects the room code from a short-lived announcement (`matches/{uid}`) on their next poll.
- **Staying in the queue:** each poll refreshes the player's last-seen time. A player who has not asked for 45 seconds is dropped (`STALE_MS` in `functions/matchmaking.js`), and the `cleanup` function also prunes the queue and old announcements.
- **The search dialog:** shows the seconds searched and a **Cancel** button. After 15 seconds it also offers **Play computer**, which stops the search and opens the Play offline page so you choose the number of opponents and the difficulty (nothing starts automatically). After 60 seconds the search gives up with a message. (`ui/MatchSearchDialog.kt`)
- **In the room:** a matched room is a normal room, already in the play phase, with the first matched player as host and the player who joined the queue first taking the first turn. It is saved like any other room, so the room code appears in the Join page after a match.
- **Not covered:** `findMatch` has no spam limit, so turn on App Check (see Security notes). Matching only groups players who are searching at the same time; there is no skill rating or region.

Tests: `functions/test/matchmaking.test.js`. The database parts of `store.js` (the transactions, `createMatchRoom`) need a live database and are not unit tested.

### Host handover

After a round ends, only the host can start the next one. If the host leaves, the others would wait forever, so the server hands the role on.

- **When:** the scheduled `handover` function runs every minute. For each room that is on the results screen and has had no activity for 90 seconds (`HANDOVER_AFTER_MS` in `functions/store.js`), it passes the host role to the next surviving player in seating order (wrapping around and skipping eliminated players; if the host was eliminated, to the first survivor). The pure rule is `handOverHost` in `functions/room.js`.
- **In the app:** nothing changes in the client. The views are republished, so the new host sees the **Next round** button and the others see the waiting message. If that player is also gone, the role moves on again after another 90 seconds.
- **Scope and cost:** it applies to every online room (including rooms made with a code) and only between rounds. A player who leaves in the middle of a round still stalls the game. To keep database reads low, only rooms last touched between 90 seconds and 15 minutes ago are checked (`HANDOVER_WINDOW_MS`).

Tests: `functions/test/host-handover.test.js`.

### Cleanup of old rooms

The scheduled `cleanup` function runs every 30 minutes (`functions/index.js`) and does four things in order:

1. Deletes rooms (and their private views) with no activity for 2 hours (`ROOM_TTL_MS`), then removes the `userRooms` pointers that referred to them.
2. Sweeps orphaned pointers: any `userRooms/{uid}` whose room no longer exists is cleared. This catches rooms that were removed some other way, for example by hand in the Firebase console or by an older version of the cleanup. A room counts as existing if `rooms/{code}/state` is present, and a pointer is only cleared if it still holds the same dead code, so a player who has just joined another room keeps their new pointer. (`deleteOrphanPointers` in `functions/pointers.js`)
3. Deletes match announcements that were never collected.
4. Drops players who stopped searching from the Quick match queue.

Pointer removal uses database transactions. These must return the empty first value unchanged so the server can retry with the real one; an earlier version did not, which is a likely reason pointers were left behind (not confirmed in the live database). Tests: `functions/test/pointers.test.js`, which use a small in-memory stand-in for the database.

### Offline play

Offline games never touch the network or Firebase. `offline/OfflineGame.kt` is a Kotlin port of the same rules as `functions/game.js` (5-card hands, legal plays, drawing from the deck or the previous play, declaring from your third turn, caught and safe scoring, halving at multiples of 50, elimination over 200). `offline/BotBrain.kt` holds the computer players. The view model applies your moves, then lets each computer take its turn one step at a time with a short pause (`BOT_THINK_MS` in `GameViewModel.kt`). If you change a rule in `functions/game.js`, make the same change in `OfflineGame.kt`.

The three difficulty levels:

- **Easy:** plays random legal moves, draws at random, and declares when its total is 10 or less, so it is often caught.
- **Medium:** plays the legal group worth the most points, takes a low card (4 or less) from the previous play, and declares at a total of 7 or less.
- **Hard:** remembers the cards it has seen and which cards opponents took from the previous play, estimates opponents' totals, and picks plays that leave the best hand after its draw. On its 3rd and 4th turn of a round it declares when its total is below 15 and it thinks the opponents are higher; from its 5th turn on it declares only when its total is below 7.

The thresholds are constants at the top of `BotBrain.kt`.

**Resuming an offline game.** The whole game (every hand, the deck, scores, the last results and the cards the computers have seen) is saved on the phone after every move, including the computers' moves, as JSON in SharedPreferences (`data/OfflineSaveStore.kt`, written by `OfflineGame.toJson()` and read by `OfflineGame.fromJson()`). Leaving a game keeps it saved. The offline page shows a **Game in progress** card with **Resume game**, and starting a new game replaces the saved one. A finished game deletes the save, and a damaged save is discarded with a message. There is one save slot. If you add a field to the engine, add it to `toJson` and `restore` too, and bump `SAVE_VERSION` if old saves would break.

**Tutorial.** The guided tutorial is an offline game with one Easy computer and a fixed first deal (`TutorialDeck` in `OfflineGame.kt`, passed as `scriptedDeck`; the computer uses a fixed random seed). The step logic is in `GameViewModel.kt` (`TutorialStep` in `GameContract.kt`): moves that would skip a lesson are held back, and the coach text is in `ui/TutorialCoach.kt`. The tutorial is never saved, so it cannot overwrite a saved offline game. Finishing or skipping it is remembered (`OfflineSaveStore.isTutorialSeen`).

If the user force-closes the app or Android ends the process, a saved offline game is still there the next time, since it is saved after every move.

## The app screens

- **Splash:** about 4 seconds. Five cards fan out, GRENADE appears under them and a fuse burns down, shaking the title near the end. Then it explodes: a fireball and shockwave ring grow over the whole screen, sparks fly outward, the cards and title swell and fade, and the fireball and the splash background fade away to reveal the main screen, which is already underneath when the splash is removed. Tap to skip. It does not replay on rotation. (`ui/SplashScreen.kt`, `MainActivity.kt`)
- **First page:** the game logo, a name box, then **Create new room** and **Join or resume** side by side, **Quick match** and **Play offline** side by side, and **Tutorial** and **How to play** buttons side by side. The Tutorial button is filled in until you have finished or skipped the tutorial once. The settings gear is in the top right. The name box asks the keyboard to start with a capital letter (`NameKeyboard` in `ui/GrenadeScreen.kt`), but the app never changes the letters, so you can type your name in lower case; the name is only trimmed of leading spaces and limited to 24 characters (`cleanName` in `GameViewModel.kt`). The name box on the offline page works the same way.
- **Join page:** opens from Join or resume. Enter the six-character room code (pre-filled with your last room) and tap **Join or resume**. The back arrow icon (top left) returns to the first page.
- **Quick match search:** a dialog over the first page while searching. See the Quick match section.
- **Offline page:** opens from Play offline, or from the Quick match search after 15 seconds. Choose your name, 1, 2 or 3 computer opponents, and Easy, Medium or Hard, then tap **Start game**. If an unfinished game is saved, a **Game in progress** card (round, difficulty, number of computers) with **Resume game** appears above, and the new-game button reads **Start new game**.
- **Tutorial:** a guided practice round with a coach box above the table. See the Offline play section.
- **How to play slides:** a full-screen set of 7 illustrated slides you swipe left and right (goal, play cards, draw, declare, safe or caught, scoring, next round). Each title is centered, dots at the bottom show where you are, and swiping past the first or last slide does nothing (the stretch effect is turned off). The X, the phone's back button, or the back gesture closes it from any slide. The pager asks Android to leave the screen edges alone for swipes (`systemGestureExclusion`), which helps on phones with a swipe-back gesture but is limited by the system, and on Android 10 it has no effect. The **How to play** button on the first page opens it, and so does **Full guide** in the quick rules sheet. (`ui/HowToPlaySlides.kt`)
- **Quick rules:** the **?** button at the table opens a one-screen list of the rules (goal, your turn, plays, declare, caught, safe, scores) with a **Full guide** button that opens the slides. (`QuickRulesDialog` in `ui/TutorialCoach.kt`)
- **Table:** lobby, play, results and game-over screens. During play the table and your fanned hand are one block, centered vertically between the header and the buttons; on short screens the table shrinks to fit. The header has the back arrow icon, the room or offline label, an **Invite** button (online only), the settings gear and the **?** button. The back arrow or the phone's back gesture asks for confirmation: online, your seat stays in the room (use Join or resume with the same code to return); offline, your progress is saved and you can resume from the offline page; in the tutorial, you simply leave it.
- **Loading bar:** a thin bar under the table header shows while the app connects or is still loading. It does **not** show while a move is being sent to the server (the buttons are still held back for that moment). On the first and join pages it also shows while a room is being created or joined. (`LoadingBar` in `ui/GrenadeScreen.kt`)
- **Results and game over (portrait):** the message and who declared at the top, then every player's revealed hand as small cards with "before + added = after" under it (one column for up to 4 players, two columns for more), so it fits without scrolling. The **Next round** button (or **Back to start** after an offline game) is in the bottom bar; players who are not the host see a waiting message instead until the host starts the next round or the host role is handed over. (`PortraitResults` in `ui/GrenadeScreen.kt`)
- **Settings:** the gear is on every screen. It opens a dialog with a **Vibration** switch, which is on by default and saved on the phone. When on, a rejected move at the table makes the phone buzz twice. (`ui/SettingsDialog.kt`, `ui/Haptics.kt`)
- **Errors:** invalid moves and connection problems appear as a red message pinned to the bottom of the screen and disappear after a few seconds. Offline, an illegal play says why (for example that two cards must be a pair, or that a run needs 3 or more cards of one suit in order). Online errors still come from the server's wording.

The back arrow is drawn in code (`BackIconButton` in `ui/GrenadeScreen.kt`), so the app needs no icon library.

The older written-rules overlay (`RulesOverlay` in `ui/HowToPlaySection.kt`) is no longer shown anywhere and can be deleted.

### Landscape layout

The app switches layout when the phone is held sideways (`LocalConfiguration` orientation in `ui/GrenadeScreen.kt`). Portrait is the original layout. The goal in landscape is that no screen needs scrolling; scrolling stays in the code only as a fallback for very short screens or very large text sizes.

- **First, join and offline pages:** two columns, centered and up to 760 dp wide (`PageLayout` in `GrenadeScreen.kt`). Logo on the left and controls on the right on the first page; explanation on the left and controls on the right on the other two.
- **Lobby and play:** `ui/LandscapeTable.kt`. The table keeps its oval shape on the left (56 percent of the width, between 340 and 460 dp wide, full height). On the right are whose turn it is, your hand as small cards you tap to select, and the Play (or End turn) and Declare buttons. There is no bottom bar in landscape. The deck and the previous play are tappable, and draws are animated (yours flies into your hand, other players' fly to their seat).
- **Results and game over:** `LandscapeResults` in `LandscapeTable.kt`. The left three quarters show the message, who declared and a grid of every hand with its score change (2 columns for up to 4 players, 3 for 5 to 6, 4 for 7 to 8). The right quarter holds the **Next round** button (or **Back to start**, or the waiting message), centered both ways.
- **How to play slides:** picture on the left. On the right the title is centered at the top and the text sits vertically centered in the space below it, with smaller text so the longest slide fits.
- **Tutorial coach box:** it sits above the table and takes some height, so check that the landscape table still fits on small phones.

The landscape table has its own card drawing and flying-card animation (the `Ls` functions in `LandscapeTable.kt`), separate from the portrait ones in `ui/PokerTable.kt` and the result cards in `GrenadeScreen.kt`. If you change how cards look or how draws animate, change them in each place.

### Room options

The app does not show room option checkboxes. New rooms, Quick match rooms and offline games use fixed defaults: opponents **score their hands** on a successful declaration, and declaring happens **at the start of a turn** (not after discarding and drawing). The online backend still supports the other settings; to offer them again, re-add the options to the first page and pass them in the create request. The offline engine supports only the defaults.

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

The scheduled functions (`cleanup`, `handover`) use Cloud Scheduler, which the first deploy may ask you to enable. Offline play and screen-only changes need just a new app build, not a backend deploy; Quick match, the host handover, the cleanup and any change under `functions/` need the deploy.

## Add your Firebase config (required before building)

`app/google-services.json` is **not** in this repository. It is listed in `.gitignore`, and the app will not build without it. Each developer adds their own copy:

1. Open the Firebase console, then Project settings, then Your apps.
2. Select the Android app with package `com.surikaks.grenade` (add it first if it does not exist).
3. Click **Download google-services.json** and place it at `app/google-services.json`.

Git will ignore the file, so it will not be committed by accident.

## Build and run the app

Requires Android Studio, JDK 17+, and Android SDK 36 (minimum Android 8.0, API 26). Add `google-services.json` as described above, open the project, let Gradle sync, and run on a device or emulator. To play online with friends, run on two devices: one player enters a name and taps **Create new room**, then shares the six-character code (the **Invite** button sends it as text). The others enter a name, tap **Join or resume**, and type the code. To find strangers instead, two or more phones tap **Quick match** at about the same time. To play offline, tap **Play offline** on one device. To learn the rules, tap **Tutorial**.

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

Then run `./gradlew bundleRelease` for a Play Store bundle, or `./gradlew assembleRelease` for an APK to share directly (it ends up in `app/build/outputs/apk/release/`). Running the app from Android Studio installs the debug build, not the release build, so rebuild the release APK yourself each time. Raise `versionCode` in `app/build.gradle.kts` for every release so a new APK can install over an older one. A debug build and a release build have the same app id but different signing keys, so one cannot be installed over the other: uninstall first, which also deletes the saved offline game. Release builds enable R8 shrinking.

## Security notes

- `app/google-services.json` is git-ignored and not published. Its API key is not a true secret, because it ships inside every APK, but keeping it out of a public repository avoids automated secret-scanning alerts and casual abuse. An earlier version of the file was committed, so treat that key as public: restrict it in Google Cloud Console (Credentials, then the key, then Android apps with package `com.surikaks.grenade` and your signing certificate SHA-1, plus an API restriction to Firebase APIs).
- Protect your bill: keep the budget alert, and turn on **Firebase App Check** (Play Integrity) and enforce it for the function and the database. This matters more now: Quick match polls the function every 3 seconds per searching player, and `findMatch` has no spam limit of its own.
- Players cannot read the deck or other hands: the database rules deny all client access except a player's own view.
- Your seat is your anonymous Firebase account. Clearing app data or reinstalling creates a new identity and loses the seat.

## Before publishing to Google Play

- Store listing files are in `store-listing/`: `icon-512.png` is the 512 x 512 store icon, drawn from `icon-512-source.html` (an SVG that matches the launcher icon: a green grenade in front of five fanned cards on a dark green background), and `play-store-text.md` holds the app name, short description and full description. The launcher icon itself is an adaptive vector in `res/drawable` and `res/mipmap-anydpi-v26`. Still needed: the 1024 x 500 feature graphic, phone screenshots (include landscape), content rating, and a signed release bundle.
- Privacy policy URL and Data safety form (player names and an anonymous account id are sent to Firebase when playing online).
- Check Google Play's current target API requirement.
- App Check and API key restrictions (above).
- Real-device tests: create/join, reconnect, rotation, a full online round that ends in a declaration (check the results screen and the scores, including a caught declaration with three players), Quick match with two, three and four phones (and the 15-second computer offer, Cancel, and the 60-second timeout), the host handover (the host leaves at the results screen and another player gets **Next round** after about 90 to 150 seconds), the loading bar staying hidden while moves are sent, names typed in lower case, offline mode against each difficulty with 1 to 3 computers, leaving and resuming an offline game (also after force-closing the app, and from a results screen), the tutorial in portrait and landscape, vibration on and off, the How to play slides and the quick rules sheet, airplane mode, small and tall screens (the table and hand block, the first-page buttons side by side, the card fan on the splash), TalkBack.
- Landscape and results screens: tested on one device. Still worth a check on a small and a large phone: a hand of more than 10 cards, the results screens with 2, 4 and 8 players, the slides (the Safe or caught and Scoring slides have the most text), the tutorial coach box, and rotating in the middle of a round.
- Choose a license; none is included.

## Known limitations

- Online, all players show as online; there is no presence tracking, and a game waits for a player who left in the middle of a round. Only the host role is handed over, and only between rounds.
- Two online moves landing at the same instant could briefly show a stale table until the next move.
- Online rooms are deleted after 2 hours without activity. A scheduled function checks every 30 minutes, so a room is removed between 2 and 2.5 hours after its last move, along with the players' private views and the room pointers of its players. The same run also clears any room pointer whose room no longer exists.
- Quick match needs at least two players searching at the same moment; it does not wait in the background (the app must stay open), and there is no matching by skill or region.
- The host handover can take up to about 2.5 minutes to appear (90 seconds of inactivity plus the once-a-minute check).
- Only one offline game is saved at a time, and offline games use only the default room options.
- Online play still shows the server's own error wording for illegal moves; the clearer messages are offline only until `functions/game.js` is updated and deployed.
- On phones with a swipe-back gesture, a back swipe from the very edge of the screen can still close the How to play slides if the system takes the swipe; the X always works.
- The tutorial's computer player behaves the same each time only up to the point you choose different moves, so the ending of the practice round varies.
- The table is at most 316 dp tall (`TableHeight` in `ui/PokerTable.kt`), so on very tall screens there is empty space around the table and hand block.
- In landscape the table is never narrower than 340 dp, so on a very narrow phone the hand column beside it is tight.
- The results screens are tuned for up to 8 players with hands of about 5 cards; much larger hands or text sizes may fall back to scrolling.
- No push notifications or background play; foreground only.
- Invites share the room code as text; there are no deep links.
