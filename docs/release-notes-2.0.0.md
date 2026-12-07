# Konnect 2.0.0

The big one: Konnect can now control the other device's screen, use its camera, run commands on it, and keep itself up to date.

> **Update both devices.** 2.0 uses a new protocol, so a 2.0 device won't connect to Beta 1. Install this release over Beta 1 on both the phone and the Chromebook; your pairing and settings carry over. From now on Konnect updates itself.

## New

### Wireless ADB built in
- Pair Konnect with your phone's own **Wireless debugging** from a notification. No computer and no cable needed: open *Developer options → Wireless debugging → Pair device with pairing code* and type the code into Konnect's notification.
- With ADB set up, the **standard build switches Wi-Fi and Bluetooth with one tap**, just like the direct build.
- New quick controls with ADB: **mobile data, airplane mode, location, screen brightness, lock screen**.
- **Direct ADB between your devices:** connect one device's ADB straight to the other's Wireless debugging (like `adb pair` / `adb connect`) from the Remote tab.

### Remote tab
- **Screen:** see the other device's screen live and control it: tap, long-press, swipe, Back / Home / Recents, power, volume and typing. *(The shared device needs ADB.)*
- **Camera:** a live view from the other device's camera, a switch between front and back, and full-resolution photos saved to *Pictures/Konnect*.
- **Terminal:** run shell commands on this device, on the other device through Konnect, or over direct ADB, with quick-command chips.
- **You stay in control:** the device being controlled asks first (*Allow once* lasts 15 minutes, or *Always allow*). Manage this in *Settings → Remote access*. Screen sharing shows an ongoing notification with a Stop button.

### Device watch
- Alerts when the other device's battery gets **low** (15%) or is **fully charged**.
- A **left behind** alert when the other device drops out of range unexpectedly.
- Turn each alert on or off in *Settings → Device watch*.

### Widget and notifications
- A new **Material 3 Expressive home-screen widget** shows the other device's battery as a wavy ring. Make it wider for *Send clipboard* and *Find device* buttons.
- The ongoing notification now shows the other device's battery as a **live progress notification**, with *Send clipboard* and *Find device* buttons.
- Prompts for pairing, consent and updates are actionable notifications.

### Automatic updates
- Konnect checks GitHub Releases about twice a day and whenever you open it, downloads the right APK for your build in the background, and installs it with one tap.
- Find it in *Settings → Updates*: **Check now**, *Check automatically* and *Include pre-releases*.

## Improvements
- If the two devices run different versions, Konnect says which one to update instead of failing silently.
- On a phone, the hint under quick controls now points to ADB setup for one-tap Wi-Fi and Bluetooth.

## Good to know
- **ADB on yourself works on the phone only.** Android apps on ChromeOS can't reach the Chromebook's own ADB. The Chromebook can still view and control the phone, run commands on it, and share its camera.
- Android turns Wireless debugging off when you change Wi-Fi networks, and on some phones after a reboot. Konnect reconnects on its own when it can. If it can't, pair again from the Remote tab.
- To share the camera from the background, the shared device needs Konnect open, *Display over other apps* allowed, or ADB set up. Otherwise you get a "tap to start" notification.
- The *direct* build is still available for one-tap Wi-Fi and Bluetooth without ADB (sideload only).

## Downloads
- `Konnect-standard.apk`: recommended for most people.
- `Konnect-direct.apk`: one-tap Wi-Fi and Bluetooth without ADB. It targets Android 9, so Android warns about an older app when you install it.
