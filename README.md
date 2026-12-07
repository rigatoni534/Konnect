# Konnect

Links a **Chromebook** and an **Android phone** (built for Android 15). It shares the clipboard, mirrors notifications in both directions, shows battery and status, and gives you quick controls for either device. It runs over **Wi-Fi** (local network, found automatically) or **Bluetooth**, with nothing going through the cloud. The UI uses **Material 3 Expressive** (`MaterialExpressiveTheme`, the expressive motion scheme, shape morphing, wavy progress, loading indicator, button groups, the short navigation bar and wide navigation rail).

One Android app runs on both devices: Chromebooks run Android apps from the Play Store or by sideloading.

| Phone | Pairing | Chromebook window |
|---|---|---|
| ![](docs/screenshots/02_connected.png) | ![](docs/screenshots/03_pairing_code.png) | ![](docs/screenshots/04_chromebook_wide.png) |

## Features

| | |
|---|---|
| **Clipboard sharing** | Copy on one device and paste on the other. Text from the other device goes straight into your clipboard. On a Chromebook that is the ChromeOS clipboard. |
| **Notification sharing** | Notifications from each device show up on the other, both in the shade and in the app. Dismissing one on either device dismisses it on both. |
| **Battery & status** | Battery %, charging state, temperature, network, Wi-Fi/Bluetooth/DND state and volume, updated live. |
| **Quick controls (either device)** | Wi-Fi, Bluetooth, Do Not Disturb, flashlight, ringer mode, media play/pause/next/previous, media volume, find my device (rings 30 s even on silent), internet panel. |
| **Transports** | Wi-Fi (TCP + mDNS discovery, or a manual IP) with automatic fallback to Bluetooth RFCOMM. Reconnects automatically. |
| **Security** | ECDH P-256 key exchange, then a 6-digit code you compare on both screens (like Bluetooth pairing), then AES-256-GCM on every message. |

## Two builds (and why)

Since Android 10, apps that target modern Android **cannot switch Wi-Fi or Bluetooth on or off**. Only the system can. So there are two flavors:

* **`standard`**: targets Android 16. When you tap Wi-Fi or Bluetooth for the other device, that device opens the system Wi-Fi/Bluetooth panel (instantly if you allow "Display over other apps", otherwise as a tap-able notification). Everything else works directly.
* **`direct`**: targets Android 9 so `WifiManager.setWifiEnabled()` and `BluetoothAdapter.enable()/disable()` still work, giving true one-tap switching. This build is for sideloading only: the Play Store won't accept it, and Android shows a "built for an older version" warning on install. Turning Wi-Fi off on the other device drops a Wi-Fi link. If both devices have Bluetooth on (and paired in system settings), Konnect reconnects over Bluetooth.

## Build & install

You need JDK 17+ and the Android SDK (compile SDK 37.2).

```bash
./gradlew assembleStandardDebug assembleDirectDebug
```

APKs are written to `app/build/outputs/apk/<flavor>/debug/`. Install on the phone with `adb install`. On the Chromebook, turn on *Settings → Apps → Google Play Store → Manage Android preferences → Developer options → ADB debugging* (or Linux + adb) and install the same APK.

Tests (pairing/crypto unit tests plus Robolectric screenshot tests):

```bash
./gradlew testStandardDebugUnitTest
```

## First-time setup

1. Open Konnect on both devices and accept the permissions. Then in **Settings → Permissions** allow:
   * **Notification access**, for notification sharing and remote DND.
   * **Do Not Disturb access**, optional, enables "silent" ringer mode.
   * **Display over other apps**, optional, so Wi-Fi/Bluetooth panels open instantly when asked from the other device.
2. With both on the same Wi-Fi, tap the other device in **On this Wi-Fi**. Check that both screens show the same code and tap **Codes match** on both.
   * **On a Chromebook, start the connection from the Chromebook.** Android apps on ChromeOS run behind a virtual network, so the phone may not be able to reach them. If discovery doesn't show the phone, type the phone's IP (shown on the phone's pair screen) into *Connect by address*.
3. For Bluetooth: pair the two devices once in system Bluetooth settings. They then appear under *Bluetooth* on the pair screen, and Konnect falls back to Bluetooth automatically.

## Platform limits worth knowing

* **Clipboard reading:** Android only lets the app on screen read the clipboard (since Android 10). Konnect sends your clipboard automatically when you open or focus it. Otherwise use the **"Send clipboard"** Quick Settings tile, the button on Konnect's notification, or *Share → Send to Konnect*. Receiving always works in the background.
* **ChromeOS:** a Chromebook has no flashlight or ringer, so those tiles are hidden. Whether Android-side Wi-Fi/Bluetooth changes reach ChromeOS depends on the ChromeOS version. If they don't, the system panel request still opens the right settings.
* A foreground "Konnect" notification stays visible while the link is kept alive. Android requires it for background connections.

## Code map

```
core/      Protocol (packets), SecureChannel (handshake + AES-GCM), Transports (Wi-Fi/NSD, Bluetooth RFCOMM),
           ConnectionManager (pairing, reconnection, routing), Prefs
device/    DeviceMonitor (battery/radios/sound), Controls (quick-control actions), FindMyDevice
service/   KonnectService (foreground), NotificationMirrorService, Quick Settings tile, receivers
clip/      SendClipboardActivity (invisible: reads clipboard while focused / share target)
ui/        Compose + Material 3 Expressive screens, theme
```
