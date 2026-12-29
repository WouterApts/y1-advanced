# Y1 Advanced for iOS

SwiftUI iOS app for the Nisplay Y1 and Y1 Pickleball ball machines (tennis, padel and pickleball). Requires iOS 18 or newer.

## Build on a Mac

All you need is Xcode.

### Build an `.ipa`

```sh
iOS/tools/build_ipa.sh            # Release build -> iOS/build/Y1Advanced.ipa
iOS/tools/build_ipa.sh Debug      # Debug build
```

XcodeGen is downloaded automatically into `iOS/.tools/` (verified by SHA-256) if the pinned version is not already installed. The resulting `.ipa` is unsigned, ready to sideload with AltStore, SideStore or `xtool`.

### Build on GitHub

Every push that touches `iOS/` builds the same unsigned `.ipa` in the **iOS** workflow. Open the run on the repository's **Actions** page and download the `ios-ipa` artifact.

### Build and run in Xcode

Generate the Xcode project and open it:

```sh
cd iOS
xcodegen generate
open Y1Advanced.xcodeproj
```

Select your Apple ID under **Signing & Capabilities** (a free Apple ID works) and click **Run** with your iPhone or iPad connected.

## Build from Linux (via a Mac over SSH)

If you develop on Linux and have SSH access to a Mac with Xcode:

```sh
iOS/tools/remote_build.sh <ssh-host>               # builds and copies iOS/build/Y1Advanced.ipa
iOS/tools/remote_build.sh <ssh-host> --install     # builds and installs over USB with xtool
```

## Install on an iPhone or iPad from Linux

[xtool](https://github.com/xtool-org/xtool) signs the `.ipa` with your Apple ID and installs it over USB (requires `usbmuxd`):

1. Install `xtool` on your `PATH` and sign in once with `xtool auth login`.
2. Plug in your iPhone or iPad, unlock it and tap **Trust** (`xtool devices` should list it).
3. Install the `.ipa`:

```sh
xtool install --usb iOS/build/Y1Advanced.ipa
```

4. On the device, enable **Settings › Privacy & Security › Developer Mode** if prompted, and trust your developer profile under **Settings › General › VPN & Device Management**.

With a free Apple ID, the signature lasts 7 days; reinstall with step 3 to refresh it (your drills and data are kept).

## Tests and assets

Run the core unit tests (works on both macOS and Linux):

```sh
cd iOS/Y1Core
swift test
```

If you change Android drawables or images, regenerate the iOS asset catalog and app icon:

```sh
python3 iOS/tools/build_assets.py
```
