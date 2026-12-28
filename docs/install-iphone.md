# Y1 Advanced on iPhone

Y1 Advanced for iPhone is on **AltStore Classic**, a free app that installs other apps on your iPhone.

You set it up once with a computer. After that, you refresh the app once a week.

**You need:**

- An iPhone with iOS 18 or newer
- A Windows PC or a Mac, on the same Wi-Fi as your iPhone
- A cable between the two
- Your Apple Account (Apple ID). A free one is enough.

## 1. Put AltStore on your iPhone

**On the computer, install AltServer.** This small program puts AltStore on your iPhone.

- **Windows:** install [iTunes from the Microsoft Store](https://apps.microsoft.com/detail/9pb2mz1zmb1s) and sign in with your Apple Account. Then download [AltServer for Windows](https://cdn.altstore.io/file/altstore/altinstaller.zip), unzip it and run **Setup.exe**. Search for **AltServer** in the taskbar and choose **Run as administrator**. If Windows asks, allow access to private networks.
- **Mac:** download [AltServer for Mac](https://cdn.altstore.io/file/altstore/altserver.zip), unzip it, move it to **Applications** and open it.

**Then connect your iPhone:**

1. Connect the cable, unlock your iPhone and tap **Trust**.
2. Select your iPhone in Finder (Mac) or iTunes (Windows) and tick the Wi-Fi box shown below. Click **Apply**.
3. Click the AltServer icon, choose **Install AltStore** and pick your iPhone.
4. Sign in with your Apple Account. AltServer sends your password only to Apple.

<img src="images/iphone/1-computer.png" alt="Tap Trust on the iPhone, tick the Wi-Fi box on the computer, and choose Install AltStore in the AltServer menu">

AltStore now appears on your iPhone. It does not open yet: first do steps 2 and 3.

## 2. Trust your own account

On your iPhone, open **Settings > General > VPN & Device Management**. Tap your Apple Account, tap **Trust** and confirm.

<img src="images/iphone/2-trust.png" alt="Tap VPN and Device Management, then your Apple Account, then Trust">

## 3. Turn on Developer Mode

Open **Settings > Privacy & Security** and scroll down to **Developer Mode**. Your iPhone restarts and then asks for your passcode.

<img src="images/iphone/3-developer-mode.png" alt="Tap Developer Mode, turn it on and tap Restart, then tap Turn On after the restart">

Your iPhone warns that this makes it less secure, because it allows apps from outside the App Store. AltStore and Y1 Advanced only open while it is on.

## 4. Install Y1 Advanced

Keep AltServer running on the computer. Open this page on your iPhone and copy this address:

```
https://raw.githubusercontent.com/WouterApts/y1-advanced/main/altstore.json
```

1. Open AltStore, go to **Sources** and tap **+**. If AltStore asks you to sign in, use the same Apple Account.
2. Paste the address and add **Y1 Advanced**.
3. Go to **Browse** and tap **FREE** next to Y1 Advanced.
4. Open Y1 Advanced, pick your sport and allow Bluetooth, so the app can find your Y1.

<img src="images/iphone/4-install.png" width="600" alt="Tap the plus in Sources, paste the address, tap FREE in Browse, then open the app and pick your sport">

## 5. Refresh once a week

Apple lets apps from AltStore run for 7 days at a time. Refreshing starts a new 7 days.

With AltServer running on the computer and your iPhone on the same Wi-Fi, open AltStore, go to **My Apps** and tap **Refresh All**. AltStore also tries to do this by itself in the background.

<img src="images/iphone/5-refresh.png" width="300" alt="Tap Refresh All in My Apps">

**Check the days left before you go to the court**, because you cannot refresh there.

If the 7 days are over, Y1 Advanced does not open until you refresh it. Your drills are still there. **Do not delete the app**, because that also deletes your drills.

New versions of Y1 Advanced also appear in **My Apps**.

## If something does not work

- **AltStore cannot find AltServer:** check that AltServer is running and that both devices are on the same Wi-Fi, or connect the cable.
- **AltServer does not show your iPhone:** unlock it, reconnect the cable and check that it appears in Finder or iTunes.
- **Developer Mode is not in Settings:** it only appears after step 1. Restart your iPhone and look again.
- **You have reached the app limit:** a free Apple Account can have 3 of these apps, including AltStore. Deactivate one in **My Apps**.
- **Anything else:** see [AltStore's help page](https://faq.altstore.io/altstore-classic/troubleshooting-guide), or [ask me](https://github.com/WouterApts/y1-advanced/issues) if the problem is in Y1 Advanced itself.

<sub>Screenshots: Apple, AltStore, Expo and Y1 Advanced. The computer screens and the Browse screen are drawings. Buttons can look slightly different on your iOS version.</sub>
