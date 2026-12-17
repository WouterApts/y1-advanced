<p align="center"><img src="docs/images/header.png" alt="Y1 Advanced: custom and dynamic drills for the Y1 ball machine"></p>

# Y1 Advanced

Android app for the Nisplay Y1 and Y1 Pickleball ball machines.

Build drills as a sequence of targets, or as dynamic patterns where chance picks the next shot. See every shot's flight on a 3D court and run whole trainings from your phone. Works for tennis, padel and pickleball.

[Get it on Google Play](https://play.google.com/store/apps/details?id=y1.advanced.app)

<p align="center">
  <img src="docs/images/screenshots-1.png" alt="Home, trainings, and My Drills with the 3D shot preview">
</p>
<p align="center">
  <img src="docs/images/screenshots-2.png" alt="A training being played, the dynamic drill editor, and the sequence editor">
</p>
<p align="center">
  <img src="docs/images/screenshots-3.png" alt="Session history, padel mode, and pickleball mode">
</p>

Y1 Advanced is an independent app. It is not made, endorsed or supported by Nisplay. Nisplay and Y1 are trademarks of their owner.

## Test a shot

In the regular sequence or dynamic editor, tap **Test shot**. The danger warning always appears, even with Safety reminder off. **Continue** sends a single test ball to an idle, connected Y1, regardless of Count. If you need to connect first, tap **Test shot** again after connecting.

## Quick Edit during a session

Tap a target in a sequence to pause and open **Quick Edit**. Adjust that shot, then tap **Done** to keep the change for this session or **Cancel** to undo it. Tap Play when you're ready. The Y1 reloads a changed sequence from the first shot and keeps the session's time and ball count.

When you leave a changed drill, you can save a new drill, overwrite the saved drill, or discard the changes. Built-ins and unsaved drafts can only be saved as new drills. Cancel returns to the session.

## Drill notes

In **Save drill**, tap **Add note** below Tags. To change a saved note, open the drill, tap **Edit**, then **Details** and **Save**. Clear the text and save to remove it.

In My Drills or a training, expand the drill and tap the note icon at the right end of the target row. For Quick Shots, look beside the pattern and tags. You can also read the note during a session. The same note appears in every training that uses the drill and travels with it in backups.

## Drill collections

Tap the **My Drills** title and choose **New collection** to group saved drills. To change several drills at once, open a collection and choose **Edit collection** from the same menu.

Long-press a drill or open its ⋮ menu and choose **Add to collection**. Check any number of collections, including Favourites. Unchecking a drill keeps it in My Drills. Collections are saved on this device separately for tennis, padel and pickleball.

## Dynamic drill timing

In the dynamic drill editor, tap a connection in the percentage sheet to add extra whole seconds before that shot (for example, recovery time after a lob). The total pause stops at Feed 1's pace.

## Appearance and calibration

Under **Settings › Appearance**, choose how drill cards look (3D preview on open, preview speed, court side and bag position style), switch **Feed in seconds** on to show whole seconds between balls instead of Feed levels, and pick a dark or light **Kitchen Color** in pickleball mode.

Each sport keeps its own trajectory calibration under **Settings › Machine**. Tennis and padel run on the Y1; pickleball runs on the Y1 Pickleball (Y1PB).

## Build it yourself

You need JDK 17 and the Android SDK with platform 36 and build tools 35.0.0. (Android Studio should install both.)

1. Open the repository in Android Studio and let Gradle sync.
2. Choose an emulator, or a phone with Android 13 or newer and USB debugging turned on.
3. Run the **app** configuration.

From a terminal:

```sh
export ANDROID_HOME="$HOME/Android/Sdk"   # wherever your SDK is
./gradlew :app:assembleDebug :app:testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n y1.advanced.app/.MainActivity
```

The debug build runs much more slowly than the release build, so judge smoothness on the release build:

```sh
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

To sign with your own key, set `y1.release.storeFile`, `y1.release.storePassword`, `y1.release.keyAlias` and `y1.release.keyPassword` in `~/.gradle/gradle.properties`. Never put a key or its passwords in the repository.

Debug builds have a Developer section in Settings (shot recorder, feed timing test and invented history sessions). On the emulator, **P** cycles through the machine popups and **L** shows the column bands on the editor court. In My Drills, press **D** to switch between a collection row and a dropdown in the title. Sequence and dynamic drill cards show targets at the top left, just outside the 3D preview. With a card open and the preview enabled, press **T** to cycle through the other positions (below the court, top centre and top left inside the preview) and back to the default.

## Contributing

Read [CONTRIBUTING.md](CONTRIBUTING.md) before you start. It covers how the code is laid out and which file holds what, the design rules the app follows, how to add a sport or a machine, and the safety rule for anything that can move a machine.

## Licence

Y1 Advanced is free software under the [GNU General Public License v3.0](LICENSE). The libraries it uses are under the Apache License 2.0.
