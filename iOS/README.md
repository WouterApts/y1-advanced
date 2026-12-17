# Y1 Advanced for iOS

A SwiftUI port of the Android app in `app/`. It is meant to look and behave the same. The Android app is the
reference: where the two differ, change the iOS app, never the Android one.

The port was written on Linux, where only the logic can be built and tested. The app compiles on a GitHub macOS
runner (`.github/workflows/ios.yml`), but **it has not run yet**: the list at the end says what still needs a Mac.
It needs iOS 18, which runs on the same iPhones as iOS 17 (XS and XR onwards).

## Layout

| Folder | What is in it |
| --- | --- |
| `Y1Core/` | A Swift package with everything that is not UI: drills, trainings, history, tags, backups, the flight model, the Y1 packets and connection, the session clock and session model, the store. It has no UI imports, so `swift test` runs on Linux and macOS. |
| `Y1Core/Tests/` | Ports of the Android unit tests (146 tests). Packet bytes are checked against the same captures the Android tests use. |
| `Y1Advanced/App/` | The `@main` app and the object graph: store, CoreBluetooth transport, connection, navigation. |
| `Y1Advanced/Bluetooth/` | `CoreBluetoothTransport`, the iOS side of the core's `Y1Transport` protocol. |
| `Y1Advanced/UI/` | The screens, in the same folders as `app/src/main/kotlin/y1/advanced/app/ui/`. |
| `Y1Advanced/Resources/Assets.xcassets` | Built from the Android resources by `tools/build_assets.py`. Do not edit by hand. |
| `tools/` | `build_assets.py` (asset catalog) and `vector_to_svg.py` (Android vector drawables to SVG). |
| `project.yml` | The XcodeGen project. The `.xcodeproj` is generated from it and not committed. |

The app target compiles the `Y1Core` sources directly instead of linking the package, so the core's types can stay
`internal`, as they are on Android. The package is only used to run the tests.

## Building

On the Mac:

```sh
brew install xcodegen
cd iOS
xcodegen generate
open Y1Advanced.xcodeproj
```

Set a development team in the target's Signing settings to run on a phone; a free Apple ID will do. The simulator has
no Bluetooth. To connect to a Y1 without an iPhone, run the app on an Apple Silicon Mac with the
**My Mac (Designed for iPhone)** destination, which uses the Mac's Bluetooth. `y1-simulator/y1_idle.py --adapter 0`
advertises a virtual Y1 from a Linux PC's adapter for it to find.

Every push that changes `iOS/` runs the core tests and an unsigned simulator build on GitHub. The run summary lists
compile errors, and the full log is in the run's `ios-logs` artifact.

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

- The app builds with Xcode 26.6 (Swift 6.3) in Swift 6 mode with complete concurrency checking. Two warnings remain,
  about passing a plain setter closure to `Binding(get:set:)` (`PositionSliderRow`, `SettingsSwitchRow`). Typing the
  setter as `@MainActor` clears them but crashes Swift 6.3.3 while it generates code, so they stay until a later
  compiler.
- `CoreBluetoothTransport`'s delegate methods are `nonisolated` and use `MainActor.assumeIsolated`. That holds only
  because the central is created with `queue: .main`; `assumeIsolated` stops the app if it ever does not. The
  CoreBluetooth objects that must cross to the main actor go through `OnMainQueue`.
- Check that `Bundle.main` finds `y1_presets.json`, `y1_advanced_drills.json` and `licenses/*.txt` in the app (the
  core switches from `Bundle.module` with `#if SWIFT_PACKAGE`).

### 2. Compare every screen with Android

Run both apps side by side, with the same data (export a backup from Android under Settings › Export and import it on
iOS), and compare each screen. `docs/images/` has Android screenshots. Things to look at closely:

- **Type and icons.** Android uses Roboto and Material icons. iOS uses the system font at the same sizes, and SF
  Symbols chosen in `UI/Components/Icons.swift`. Bluetooth, padel and the no-ball icon are drawn as paths. Review
  each symbol choice.
- **Dynamic Type.** Android's `sp` sizes follow the phone's font size. The iOS text styles use fixed point sizes, so
  they do not scale yet. Decide whether to scale them (for example with `@ScaledMetric` or `Font.custom(_:size:relativeTo:)`),
  and check layouts at large sizes.
- **Home.** The court picture (`HomeCourt.swift`): the grain scale (`GrainScale`), haze, wall and shadow, and the
  frosted pills, which use `.ultraThinMaterial` instead of Android's blurred backdrop layer.
- **Dialogs.** `materialDialog` shows Material-style dialogs in a clear full-screen cover. Check the scrim, the
  animation, and that the keyboard does not cover text fields.
- **Snackbars**, sheets and their detents, and the bottom action panels for the machine.
- **Transitions.** Android slides and fades between screens; iOS uses the native push. The session's turn to the
  next or previous drill uses a sideways move. Decide whether the native push is what you want.

### 3. Interactions that work differently by design

These follow iOS conventions where Android uses its own. Each needs a check on a phone:

- **Reordering and swiping rows** (training playlist editor, sequence steps): the system `List`. Press and hold a row
  to drag it; swipe right to copy and left to remove. The drag handle is only drawn, it is not the grip. The list is
  kept out of edit mode, because swipe actions are off in edit mode. Android also snaps the step list to whole rows;
  that is not ported.
- **Swipe back.** Swiping back is turned off on the session screen and in editors with something to lose (a draft,
  unsaved changes, an open panel), where the back button asks first, as Android's Back does. See `SwipeBack` in
  `AppRoot.swift` and `blockSwipeBack` in `AppNavigation`. Android's Back in the calibration steps goes to the
  previous shot; on iOS the chevron does that and Back leaves.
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

- **Saved state.** Android keeps an editor's working copy, the open dialog and scroll positions through
  `SavedStateHandle` and `rememberSaveable` when the system ends the app in the background. iOS keeps them only while
  the app runs. `@SceneStorage` and a restorable navigation path (`Route` is already `Codable`) would cover most of
  it.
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
