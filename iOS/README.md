# Y1 Advanced for iOS

A SwiftUI port of the Android app in `app/`. It is meant to look and behave the same. The Android app is the
reference: where the two differ, change the iOS app, never the Android one.

The app supports tennis, padel and pickleball. The GitHub macOS workflow builds it, runs the core tests and
opens screens in the simulator. The app needs iOS 18, which runs on the same iPhones as iOS 17 (XS and XR onwards).
Live Bluetooth playback still needs testing on an iPhone.

## Layout

| Folder | What is in it |
| --- | --- |
| `Y1Core/` | A Swift package with everything that is not UI: drills, trainings, history, tags, backups, the flight model, the Y1 packets and connection, the session clock and session model, the store. It has no UI imports, so `swift test` runs on Linux and macOS. |
| `Y1Core/Tests/` | Ports of the Android unit tests. Packet bytes are checked against the same captures the Android tests use. |
| `Y1Advanced/App/` | The `@main` app and the object graph: store, CoreBluetooth transport, connection, navigation. |
| `Y1Advanced/Bluetooth/` | `CoreBluetoothTransport`, the iOS side of the core's `Y1Transport` protocol. |
| `Y1Advanced/UI/` | The screens, in the same folders as `app/src/main/kotlin/y1/advanced/app/ui/`. |
| `Y1Advanced/Resources/Assets.xcassets` | Built from the Android resources by `tools/build_assets.py`. Do not edit by hand. |
| `tools/` | `build_assets.py` (asset catalog), `build_number_font.py` (the battery digits) and `vector_to_svg.py` (Android vector drawables to SVG). |
| `project.yml` | The XcodeGen project. The `.xcodeproj` is generated from it and not committed. |

The app target compiles the `Y1Core` sources directly instead of linking the package, so the core's types can stay
`internal`, as they are on Android. The package is only used to run the tests.

## Building

Any Mac with Xcode can build the app; nothing else needs installing. The project file is generated from
`project.yml` by XcodeGen 2.49.1, which `tools/build_ipa.sh` downloads into `iOS/.tools/` (checked against a
pinned SHA-256) when that version is not installed. The app was last built with Xcode 27.0 (Swift 6.4).

To build an unsigned `.ipa` for an iPhone or iPad:

```sh
iOS/tools/build_ipa.sh            # Release, writes iOS/build/Y1Advanced.ipa
iOS/tools/build_ipa.sh Debug      # Debug, with the debug-only screens and switches
```

From a Linux PC, `tools/remote_build.sh` copies `iOS/` to `~/y1-advanced/iOS` on a Mac over SSH, runs
`build_ipa.sh` there and copies the `.ipa` back to `iOS/build/`:

```sh
iOS/tools/remote_build.sh <ssh-host>               # Release build
iOS/tools/remote_build.sh <ssh-host> --install     # and install it on the iPhone or iPad plugged into this PC
```

To work in Xcode instead, run `xcodegen generate` in `iOS/` (or run `build_ipa.sh` once, which generates the
project) and open `Y1Advanced.xcodeproj`. Set a development team in the target's Signing settings to run on a
phone; a free Apple ID will do.

### Installing from Linux

[xtool](https://github.com/xtool-org/xtool) signs the `.ipa` with an Apple ID and installs it over USB. It needs
`usbmuxd`, which most distributions include.

1. Install xtool (the AppImage from its releases page, made executable on the `PATH`).
2. Sign in once with `xtool auth login`. It asks for the Apple ID, its password and the two-factor code, so run it
   in a terminal yourself.
3. Plug in the iPhone or iPad, unlock it and tap Trust. `xtool devices` should list it.
4. Run `iOS/tools/remote_build.sh <ssh-host> --install`, or `xtool install --usb iOS/build/Y1Advanced.ipa` for an
   `.ipa` that is already built.
5. On the device, turn on Settings › Privacy & Security › Developer Mode if iOS asks for it, and trust the
   developer profile under Settings › General › VPN & Device Management.

With a free Apple ID the signature lasts 7 days. After that the app no longer opens until it is installed again
with step 4; its data stays on the device. A paid developer account signs for a year.

The app is an iPhone app (`TARGETED_DEVICE_FAMILY` 1). On an iPad it runs in the iPhone layout, scaled up, so it
looks the same as on a phone.

The simulator has no Bluetooth. To connect to a Y1 without an iPhone, run the app on an Apple Silicon Mac with the
**My Mac (Designed for iPhone)** destination, which uses the Mac's Bluetooth. `y1-simulator/y1_idle.py --adapter 0`
advertises a virtual Y1 from a Linux PC's adapter for it to find.

The iOS workflow compares the built-in drill JSON files in both apps before running the core tests and building
the simulator app. When changing a built-in JSON file, copy it from `app/src/main/assets/` to
`iOS/Y1Core/Sources/Y1Core/Resources/`. The run summary lists compile errors and the `ios-logs` artifact holds the
full log.

Core tests, on either system:

```sh
cd iOS/Y1Core
swift test
```

After a drawable or picture changes in the Android app, rebuild the asset catalog:

```sh
python3 iOS/tools/build_assets.py
```

## Trying the app without a Mac

Each iOS run on GitHub keeps the simulator build as the `ios-simulator-app` artifact (`Y1Advanced-simulator.zip`).
Download it from the run's page, unpack the artifact's outer zip, and upload `Y1Advanced-simulator.zip` to
[Appetize.io](https://appetize.io) (Upload, iOS) to use the app in a browser. On a Mac, unzip it and drag `Y1 Advanced.app` onto a
booted simulator, or run `xcrun simctl install booted "Y1 Advanced.app"`. The simulator has no Bluetooth: use the
offline preview.

## Safety

The same rules as on Android apply (see `PROTOCOL.md` and `CONTRIBUTING.md`):

- Never send a write to the machine that has not been verified against a capture.
- Never send a wheel value above 250. The core's packet builder enforces this, and its tests check it.
- A test shot or a calibration shot fires one ball only after the full-screen Extreme Danger warning, every time,
  even when the safety reminder is off. As on Android, the app checks the program (`prepareTestShot`) and that the
  Y1 is idle and free (`ControlState.permits`). It sends the shot of that exact confirmation once, and never replays
  it after a reconnect. A shot that cannot be sent or confirmed says so in a "Test shot" dialog.

## What still needs a Mac and Xcode

### 1. Make it run

- The app builds without warnings with Xcode 27.0 (Swift 6.4) in Swift 6 mode with complete concurrency checking.
  Where a view passes a stored closure to `Binding(get:set:)`, wrap it in a closure literal (`set: { change($0) }`).
  Passing it directly warns about a data race, and typing it `@MainActor` crashed Swift 6.3.3.
- `CoreBluetoothTransport`'s delegate methods are `nonisolated` and use `MainActor.assumeIsolated`. That holds only
  because the central is created with `queue: .main`; `assumeIsolated` stops the app if it ever does not. The
  CoreBluetooth objects that must cross to the main actor go through `OnMainQueue`.
- The core reads the built-in drill JSON files from `Bundle.main` in the app and from `Bundle.module` in package tests.

### 2. Compare every screen with Android

Run both apps side by side, with the same data (export a backup from Android under Settings › Export and import it on
iOS), and compare each screen. `docs/images/` has Android screenshots. Things to look at closely:

- **Type and icons.** Android uses Roboto and Material icons. iOS keeps the system font at the same sizes and SF
  Symbols, chosen in `UI/Components/Icons.swift`, on purpose: the app should look native on iOS and match Android
  in layout, sizes, colours and behaviour. The one exception is the battery reading, which uses Android's
  Roboto digits (`Resources/Fonts`, cut by `tools/build_number_font.py`). Icons with no close SF Symbol (Bluetooth, the sport icons, the no-ball
  icon and the Group icon) are drawn from the Android vector paths. Text runs slightly wider or narrower than
  Roboto, so check screens where a line only just fits.
- **Dynamic Type.** Android's `sp` sizes follow the phone's font size. The iOS text styles use fixed point sizes, so
  they do not scale yet. The system menus would, so `MenuTextSize` keeps them at the normal size at most. Decide whether to scale them (for example with `@ScaledMetric` or `Font.custom(_:size:relativeTo:)`),
  and check layouts at large sizes.
- **Home.** The court picture (`HomeCourt.swift`): the grain scale (`GrainScale`), haze, wall and shadow, and the
  frosted pills, which use `.ultraThinMaterial` instead of Android's blurred backdrop layer.
- **Dialogs.** `materialDialog` shows Material-style dialogs in a clear full-screen cover. `AlertDialog` uses
  Material's default container (`surfaceContainerHigh`) unless the Android dialog sets `containerColor`, leaves
  the 45 point side margin of Android's dialog window, and gives the button row Compose's 48 point touch height.
  A dialog with
  text fields scrolls them in `DialogScroll`, which shrinks for the keyboard so the buttons stay in view.
- **Snackbars**, sheets and their detents, and the bottom action panels for the machine.
- **Transitions.** Android slides and fades between screens; iOS uses the native push. The session's turn to the
  next or previous drill uses a sideways move. Decide whether the native push is what you want.

### 3. Interactions that work differently by design

These follow iOS conventions where Android uses its own. Each needs a check on a phone:

- **Reordering and swiping rows** (training playlist editor, sequence steps): the system `List`. Press and hold a row
  to drag it; swipe right to copy and left to remove. The drag handle is only drawn, it is not the grip. The list is
  kept out of edit mode, because swipe actions are off in edit mode. Android also snaps the step list to whole rows;
  that is not ported.
- **Swipe back.** Swiping back always runs the same action as the top-left back button (managed per route by
  `BackHandlers` in `UI/Navigation/BackNavigation.swift`): native interactive pop on plain screens, or a scoped
  swipe interceptor that closes overlays (`EditStep`, `RandomShotDialog`), exits modes (multi-select, playlist edit,
  Group tool, expanded editor sheet), prompts before discarding drafts/unsaved changes, or calls `leaveThen(.Back)`
  on a live session. On iOS 26+, mid-screen right-swipe back (`interactiveContentPopGestureRecognizer`) works across
  the app (every screen except live `Session`, which requires a left-edge swipe) and automatically defers to horizontal
  controls tagged with `.blocksContentSwipeBack()` (3D courts, sliders, the dynamic graph board, the history chart,
  calibration court, swipe-action lists, and horizontally scrollable strips). Android's Back in the calibration steps
  goes to the previous shot; on iOS the chevron does that and Back leaves.
- **History chart.** Scrubbing uses a simultaneous drag so the page still scrolls; check that scrubbing and
  scrolling do not fight.
- **Dynamic drill board** (`RandomGraphBoard.swift`): drag a node to move it, press and hold then drag to link two
  nodes, drag the background to pan, double-tap to centre the starting shot, tap a percentage to open its
  connections, and the edge auto-pan while dragging. The gesture priorities between tap, double tap, long press and
  drag are the part most likely to need tuning. Dragging a court target onto the board needs checking as well.
- **Calibration court**: a drag moves the mark by the finger's movement, a tap places it.
- **Dynamic drill guide**: Android draws a small Group pill inside the sentence; iOS uses the symbol and the word.
- **Backups** use the system file exporter and importer. **Cover photos** use `PhotosPicker`, which needs no photo
  library permission.

### 4. Bluetooth

`CoreBluetoothTransport` has not run yet.

- Test on a real iPhone. The virtual Y1 in `y1-simulator/` runs on a Linux or Mac machine with a Bluetooth adapter
  and advertises as NESP-5101; try it before a real machine.
- Check the permission flow: the app asks for Bluetooth only when the user first connects (or at launch if access
  was already given), and sends the user to Settings when access is denied.
- Check search, connect, service discovery, notifications on FFF2 and FFF3, the reads after subscribing, writes with
  response, reconnecting after the machine turns off, and the no-ball alert.
- Decide what happens in the background. iOS suspends the app and its Bluetooth work unless the app declares the
  `bluetooth-central` background mode. Android keeps the session going while the screen is off. If iOS should too,
  add the background mode and test a session with the phone locked.

### 5. Not ported yet

- **Saved state.** iOS restores navigation and an editor's working copy with `@SceneStorage`. Transient dialogs,
  scroll positions and session playback state still need restoration. Live playback requires a new start after
  the app relaunches.
- **Developer tools**: the shot recorder, feed timing, the machine pop-up preview and the court column bands. In
  debug builds, Settings shows only the sample sessions switch.
- **Licences.** About lists the app's GPL-3.0 licence only, because the iOS app uses no third-party libraries. Check
  with whoever owns the licence whether GPL-3.0 fits App Store distribution; the Free Software Foundation considers
  the App Store terms incompatible with the GPL.

### 6. Release

- App icon: built from the adaptive icon's foreground on white (`AppIcon.appiconset`). Check it at small sizes.
- Bundle identifier `y1.advanced.app`, version 1.1.0 (4), the same as Android. Set the team and App Store Connect
  details.
- The Bluetooth usage text is in `project.yml` (`NSBluetoothAlwaysUsageDescription`).
- Privacy manifest (`PrivacyInfo.xcprivacy`): the app stores data in `UserDefaults`, which is a required-reason API.
  Add the manifest with reason `CA92.1` before submitting.
