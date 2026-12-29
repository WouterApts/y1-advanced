# Install Y1 Advanced with BariStore

> [!NOTE]
> **Open this guide in Safari on your iPhone.** You'll need iOS 18 or later, Wi-Fi and a free Apple Account. Have a USB cable and a computer handy for the first setup.

Already set up BariStore? [Skip to the download](#5-install-y1-advanced).

## First, turn on Developer Mode

On your iPhone, open **Settings → Privacy & Security** and scroll to the bottom.

- **Already on?** [Continue to the apps](#1-get-both-apps) on iOS 27 or later. On earlier versions, [make a pairing file](#pairing-file-for-earlier-ios-versions) first.
- **Visible but off?** Skip the computer instructions and turn it on below.
- **Missing?** Open this guide on your computer and expand the matching section. You'll need a USB cable that transfers data.

<details>
<summary><strong>Windows 10 or 11 (x64)</strong></summary>

1. Connect your iPhone by USB, unlock it and tap **Trust** if asked.
2. If your PC doesn't recognize your iPhone, install [Apple Devices](https://apps.microsoft.com/detail/9np83lwlpz9k) from the Microsoft Store and reconnect the cable.
3. Download the [iOS Developer Mode Helper for Windows](https://github.com/rebrma/iPhone-developer-enabler-for-WIN/releases/download/v0.2.0/iOS-Developer-Mode-Helper-0.2.0-windows-x64.zip). Right-click the ZIP, choose **Extract All** and open `iOS-Developer-Mode-Helper.exe`.
4. Click **Refresh**, select your iPhone and click **Reveal setting**.

The [helper](https://github.com/rebrma/iPhone-developer-enabler-for-WIN#download-and-run) is an unsigned, third-party tool. Only enter your iPhone passcode on the phone.

</details>

<details>
<summary><strong>Mac</strong></summary>

1. Open [Xcode](https://apps.apple.com/app/id497799835). If you need to install it, get it free from the Mac App Store.
2. Connect your iPhone by USB, unlock it and tap **Trust** if asked.
3. Choose **Xcode → Open Developer Tool → Device Hub**. In older versions, choose **Window → Devices and Simulators**.
4. Select your iPhone and click **Pair** if offered. You can stop when Xcode asks for Developer Mode.

Already use Homebrew? With the iPhone connected and unlocked, you can skip the Xcode download and run this in Terminal.

```sh
brew install libimobiledevice && idevicedevmodectl reveal
```

</details>

<details>
<summary><strong>Linux</strong></summary>

1. On Ubuntu or Debian, open Terminal and run the command below. On other distributions, install `usbmuxd` and the [libimobiledevice tools](https://libimobiledevice.org/) with your package manager.

   ```sh
   sudo apt install usbmuxd libimobiledevice-utils
   ```

2. Connect your iPhone by USB, unlock it and tap **Trust** if asked.
3. Run this command to make the switch appear.

   ```sh
   idevicedevmodectl reveal
   ```

If you see **command not found**, older Ubuntu and Debian releases can use [pymobiledevice3](https://github.com/doronz88/pymobiledevice3) instead.

```sh
sudo apt install pipx
pipx run pymobiledevice3 amfi reveal-developer-mode
```

</details>

**Back on your iPhone**, reopen **Settings → Privacy & Security → Developer Mode**. Turn it on and tap **Restart**. After the restart, unlock your iPhone, confirm **Enable** or **Turn On** and enter your passcode. [Apple’s Developer Mode guide](https://developer.apple.com/documentation/xcode/enabling-developer-mode-on-a-device) explains the security warning.

<img src="images/iphone/2-developer-mode.png" alt="Turn on Developer Mode in Privacy & Security, restart the iPhone and confirm after unlocking">

### Pairing file for earlier iOS versions

**On iOS 27 or later**, [skip to step 1](#1-get-both-apps). On earlier versions, make a [pairing file for BariStore](https://barismd.github.io/BariStore/#pairing-file) while you're at the computer.

1. Download and open [idevice_pair](https://github.com/jkcoxson/idevice_pair#installation) on your computer. Connect your iPhone by USB, unlock it and tap **Trust** if asked.
2. Select your iPhone, choose **Remote pairing** and click **Create → Save to file**.
3. Transfer the file to **Files** on your iPhone for step 4. Keep it private.

## 1. Get both apps

Download [**a-Shell mini**](https://apps.apple.com/app/id1543537943) and [**Clash Mi**](https://apps.apple.com/app/id6744321968) from the App Store.

**Install & open them both** before continuing. BariStore runs inside a-Shell mini. Clash Mi lets it connect to your iPhone.

## 2. Set up the loopback VPN

1. Open [BariStore’s VPN setup](https://barismd.github.io/BariStore/#loopback) and tap **Add to Clash Mi**.
2. In Clash Mi, tap **Add**, select the **BariStore** profile and tap **Connect**.
3. If iOS asks to add a VPN configuration, tap **Allow**. Check that Clash Mi shows **Connected**.

<!-- Screenshot: Show the BariStore profile selected and connected in Clash Mi. -->

<details>
<summary>Add the profile manually</summary>

In Clash Mi, choose **Add Profile Link** and paste the address below. Save the profile, select it and connect.

```text
https://barismd.github.io/BariStore/loopback.yaml
```

</details>

## 3. Install BariStore

Open [BariStore’s installer](https://barismd.github.io/BariStore/#start-install) and tap **Run installer**. Allow Safari to open **a-Shell mini**. Keep it open until the installer finishes and you can type again.

<details>
<summary>Install manually if the button doesn't open a-Shell mini</summary>

Copy the command below, paste it into the terminal in **a-Shell mini** and press **Return**.

```sh
curl -fsSL https://barismd.github.io/BariStore/install.sh | sh
```

</details>

## 4. Open BariStore in a-Shell mini

**In the a-Shell mini terminal**, type the following command and press **Return**.

```sh
baristore
```

<!-- Screenshot: Show where to type baristore at the a-Shell mini prompt. -->

BariStore opens inside a-Shell mini. Allow local network access if asked, then pair your iPhone.

- **iOS 27 or later** — Tap **Start pairing** in BariStore. Go to **Settings → Privacy & Security → Developer Mode** and tap **Pair with BariStore**. Follow the prompts for your passcode and the pairing code in the floating window.
- **Earlier versions** — Tap **Choose the pairing file** and select the file you [created on your computer](#pairing-file-for-earlier-ios-versions).

Once paired, sign in with your Apple Account in BariStore to finish setup.

<!-- Screenshots: Show pairing and the completed setup. Hide the pairing code and account details. -->

## 5. Install Y1 Advanced

**[DOWNLOAD Y1 Advanced for iPhone (.ipa)](https://github.com/WouterApts/y1-advanced/releases/latest/download/Y1Advanced.ipa)**

To install directly from BariStore, **copy the link** below. It always points to the latest release.

```text
https://github.com/WouterApts/y1-advanced/releases/latest/download/Y1Advanced.ipa
```

1. In BariStore, open **Featured** and tap **Add IPA** (the document with a **+** at the top right).
2. Paste the link under **From a link** and tap **Download**.
3. Check that the app is **Y1 Advanced**, then tap **Install**. Keep a-Shell mini open until the installation finishes.
4. Open **Y1 Advanced** from your Home Screen, choose your sport and allow Bluetooth so the app can find your Y1.

<!-- Screenshots: Show Add IPA, From a link and the Y1 Advanced install screen. -->

If iOS says **Untrusted Developer**, go to **Settings → General → VPN & Device Management**, select your Apple Account and tap **Trust**. Then open Y1 Advanced again.

## 6. Automated refresh

With a free Apple Account, Y1 Advanced needs a refresh every **7 days**. Set it to run daily while you're on Wi-Fi so the app is ready when you get to the court.

<!-- Replace the first step with the shared iCloud shortcut link and Add Shortcut instructions. -->

1. Follow [BariStore’s Refresh all guide](https://github.com/barismd/BariStore/blob/main/docs/shortcut.md#refresh-all) to create the shortcut. Run it once and check that it refreshes Y1 Advanced.
2. In **Shortcuts → Automation**, tap **+** and choose **Time of Day**. Pick a time when you're usually on Wi-Fi.
3. Choose **Daily** and **Run Immediately**, then select your **Refresh all** shortcut. On iOS versions before 27, your iPhone needs to be unlocked when it runs.

To check the days left, open **BariStore → My Apps**. If a refresh fails, connect Clash Mi and tap **Refresh all** there. **Keep Y1 Advanced installed** so you don't lose your drills.
