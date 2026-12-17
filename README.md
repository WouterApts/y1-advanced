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

Debug builds have a Developer section in Settings (shot recorder, feed timing test and invented history sessions). On the emulator, **P** cycles through the machine popups and **L** shows the column bands on the editor court.

## Contributing

Read [CONTRIBUTING.md](CONTRIBUTING.md) before you start. It covers how the code is laid out and which file holds what, the design rules the app follows, how to add a sport or a machine, and the safety rule for anything that can move a machine.

## Licence

Y1 Advanced is free software under the [GNU General Public License v3.0](LICENSE). The libraries it uses are under the Apache License 2.0.
