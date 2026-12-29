# Install Y1 Advanced with BariStore

> [!NOTE]
> **On your iPhone?** Open the [mobile guide in Safari](https://wouterapts.github.io/y1-advanced/iphone/) for one-tap install buttons.
>
> You'll need:
> - iOS 18 or later
> - Wi-Fi and a free Apple Account
> - A USB cable and a computer handy for the first setup

## 1. Turn on Developer Mode

On your iPhone, open **Settings → Privacy & Security** and scroll to the bottom. Tap **Developer Mode**, turn it on, and tap **Restart**.

**Developer Mode missing?** Reveal it first using your computer:

<details>
<summary><strong>Mac</strong></summary>

1. Open [Xcode](https://apps.apple.com/app/id497799835) (free from the Mac App Store).
2. Connect your iPhone with a USB data cable, unlock it, and tap **Trust** if asked.
3. In the menu bar, click **Xcode → Open Developer Tool → Device Hub** (in older versions, **Window → Devices and Simulators**).
4. Select your iPhone and click **Pair** if asked. When Xcode asks for Developer Mode, close Xcode and go back to your iPhone.

</details>

<details>
<summary><strong>Windows</strong></summary>

1. Connect your iPhone with a USB data cable, unlock it, and tap **Trust** if asked.
2. If Windows doesn't recognize your iPhone, install [Apple Devices](https://apps.microsoft.com/detail/9np83lwlpz9k) from the Microsoft Store and reconnect the cable.
3. Download [iOS Developer Mode Helper](https://github.com/rebrma/iPhone-developer-enabler-for-WIN/releases/download/v0.2.0/iOS-Developer-Mode-Helper-0.2.0-windows-x64.zip) (for 64-bit Windows 10 or 11). Right-click the ZIP file, click **Extract All**, and open `iOS-Developer-Mode-Helper.exe`.
4. Click **Refresh**, select your iPhone, and click **Reveal setting**. Then go back to your iPhone.

Windows may show a warning because an independent developer made this [helper tool](https://github.com/rebrma/iPhone-developer-enabler-for-WIN#download-and-run). Only enter your passcode on your iPhone.

</details>

<details>
<summary><strong>Linux</strong></summary>

1. On Ubuntu or Debian, install the iPhone tools (on other distros, install `usbmuxd` and [libimobiledevice](https://libimobiledevice.org/)):

   ```sh
   sudo apt install usbmuxd libimobiledevice-utils
   ```

2. Connect your iPhone with a USB data cable, unlock it, and tap **Trust** if asked.
3. Run this command to reveal Developer Mode:

   ```sh
   idevicedevmodectl reveal
   ```

If you see **command not found** on older Ubuntu or Debian releases, use [pymobiledevice3](https://github.com/doronz88/pymobiledevice3) instead:

```sh
sudo apt install pipx
pipx run pymobiledevice3 amfi reveal-developer-mode
```

</details>

<img src="images/iphone/2-developer-mode.png" alt="In Privacy & Security, tap Developer Mode, turn it on and tap Restart, then tap Turn On after the restart">

## 2. Get helper apps

Download **a-Shell mini** and **Clash Mi** from the App Store:

<p>
  <a href="https://apps.apple.com/app/id1543537943"><img src="images/iphone/btn-ashell-mini.svg" width="146" height="44" alt="Download a-Shell mini from the App Store"></a> &nbsp;<a href="https://apps.apple.com/app/id6744321968"><img src="images/iphone/btn-clash-mi.svg" width="124" height="44" alt="Download Clash Mi from the App Store"></a>
</p>

**Install & Open** both apps before continuing. BariStore runs inside a-Shell mini. Clash Mi lets it connect to your iPhone.

## 3. Set up the VPN

<p>
  <a href="https://barismd.github.io/BariStore/#loopback"><img src="images/iphone/btn-add-clash-mi.svg" width="174" height="44" alt="Add to Clash Mi"></a>
</p>

1. Tap **Add to Clash Mi** on the page that opens.
2. In Clash Mi, tap **✓** at the top right to save the **BariStore** profile, then turn on the top switch to connect.
3. If iOS asks to add a VPN configuration, tap **Allow**.

<img src="images/iphone/vpn-setup.png" alt="Tap the checkmark to save the BariStore profile, turn on the VPN switch, and check that Clash Mi says Connected">

<details>
<summary>Add the profile manually</summary>

In Clash Mi, tap **Add Profile Link** and paste this address. Save the profile, select it, and tap **Connect**.

```text
https://barismd.github.io/BariStore/loopback.yaml
```

</details>

## 4. Install BariStore

<p>
  <a href="https://barismd.github.io/BariStore/#start-install"><img src="images/iphone/btn-install-baristore.svg" width="224" height="44" alt="Run BariStore installer"></a>
</p>

Tap **Run installer** on the page that opens. After running the installer, type `baristore` in the **a-Shell** terminal and press **Return**:

```sh
baristore
```

<img src="images/iphone/baristore-terminal.png" alt="In the a-Shell terminal, type baristore and press Return">

Follow the instructions in BariStore to pair your iPhone and sign in with your Apple Account.

<img src="images/iphone/baristore-setup.png" alt="Tap Start pairing, sign in with your Apple Account, and tap Open the store">

<details>
<summary>Install manually</summary>

Run this in **a-Shell mini** if the installer button doesn't work:

```sh
curl -fsSL https://barismd.github.io/BariStore/install.sh | sh
```

</details>

<details>
<summary>BariStore asks for a pairing file? (iOS 26 or earlier)</summary>

1. On your computer, download and open [idevice_pair](https://github.com/jkcoxson/idevice_pair#installation).
2. Connect your iPhone with a USB data cable, unlock it, and tap **Trust** if asked.
3. Select your iPhone, choose **Remote pairing**, and click **Create → Save to file**.
4. Send the file to your iPhone (for example with AirDrop or iCloud Drive), save it in **Files**, and select it in BariStore. Keep this file private.

</details>

## 5. Install Y1 Advanced

Copy this link. In BariStore, tap the **Add IPA** icon at the top right, paste the link under **From a link**, and tap **Install**:

```text
https://github.com/WouterApts/y1-advanced/releases/latest/download/Y1Advanced.ipa?build=b1e6859
```

<img src="images/iphone/baristore-install.png" alt="Tap the Add IPA icon at the top right in BariStore, paste the link, and tap Install on Y1 Advanced">

<details>
<summary>Download manually if the link doesn't work</summary>

Download **[Y1Advanced.ipa](https://github.com/WouterApts/y1-advanced/releases/latest/download/Y1Advanced.ipa?build=b1e6859)** to your iPhone, then tap the **Add IPA** icon at the top right in BariStore and choose it from **Files**.

</details>

When you open Y1 Advanced, iOS may say **Untrusted Developer**. Open **Settings → General → VPN & Device Management**, tap your Apple Account, and tap **Trust**. Then open Y1 Advanced again.

<img src="images/iphone/3-trust.png" alt="In General, tap VPN & Device Management, tap your Apple Account, and tap Trust">

## 6. Automated refresh

With a free Apple Account, Y1 Advanced needs a refresh every **7 days**. Set it to run daily while you're on Wi-Fi so the app is ready when you get to the court.

<p>
  <!-- TODO: Replace href with your shared iCloud Shortcut link -->
  <a href="https://www.icloud.com/shortcuts/REPLACE-WITH-SHORTCUT-ID"><img src="images/iphone/btn-download-automation.svg" width="288" height="44" alt="Download pre-made automation"></a>
</p>

1. Tap **Add Shortcut** when Shortcuts opens.
2. In **Shortcuts → Automation**, tap **+** and choose **Time of Day**. Pick a time when you're usually on Wi-Fi.
3. Choose **Daily** and **Run Immediately**, then select the shortcut you just added.

<details>
<summary><strong>Manual automation guide</strong></summary>

1. Open the **Shortcuts** app, tap **+**, and name the shortcut **Refresh all**.
2. Add **Set VPN** → **Connect** → **Clash Mi**.
3. Add **Execute Long Command** (from **a-Shell mini**) and type `baristore refresh`.
4. Add **Show Notification** and choose the result of **Execute Long Command**.
5. Run the shortcut once to check that it refreshes Y1 Advanced.
6. Set up the daily automation in **Shortcuts → Automation** using steps 2 and 3 above.

On iOS 26 or earlier, **Execute Long Command** isn't available. Use **Execute Command** instead, turn **Open the app to execute the commands?** to **Yes**, and skip **Show Notification**. Your iPhone needs to be unlocked when the automation runs.

See [BariStore's Refresh all guide](https://github.com/barismd/BariStore/blob/main/docs/shortcut.md#refresh-all) for full details.

</details>

To check how many days are left, open **BariStore → My Apps**. If a refresh fails, connect Clash Mi and tap **Refresh all** there. **Keep Y1 Advanced installed** so you don't lose your drills.
