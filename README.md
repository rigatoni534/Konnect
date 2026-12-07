# Konnect

Links a **Chromebook** and an **Android phone** (built for Android 15). It shares the clipboard, mirrors notifications in both directions (with replies), shows your phone's texts and calls on the Chromebook, sends files and photos, shows what's playing, and gives you quick controls for either device. It runs over **Wi-Fi** (local network, found automatically) or **Bluetooth**, with nothing going through the cloud. The UI uses **Material 3 Expressive** (`MaterialExpressiveTheme`, the expressive motion scheme, large flexible top app bars, segmented list items, the FAB menu, floating toolbars, shape morphing, wavy progress, loading indicator, button groups, the short navigation bar and the expandable wide navigation rail).

One Android app runs on both devices: Chromebooks run Android apps from the Play Store or by sideloading.

| Devices | Messages | Conversation |
|---|---|---|
| ![](docs/screenshots/devices.png) | ![](docs/screenshots/messages.png) | ![](docs/screenshots/conversation.png) |

| Notifications | Photos | Remote |
|---|---|---|
| ![](docs/screenshots/notifications.png) | ![](docs/screenshots/photos.png) | ![](docs/screenshots/remote.png) |

| Settings | Widget settings | Pairing |
|---|---|---|
| ![](docs/screenshots/settings.png) | ![](docs/screenshots/widget_settings.png) | ![](docs/screenshots/pairing.png) |

**On a Chromebook**

![](docs/screenshots/chromebook.png)

![](docs/screenshots/messages_chromebook.png)

| Now playing | File transfers | Widget sizes |
|---|---|---|
| ![](docs/screenshots/now_playing.png) | ![](docs/screenshots/transfers.png) | ![](docs/screenshots/widgets.png) |

## Features

| | |
|---|---|
| **Clipboard sharing** | Copy on one device and paste on the other. Text from the other device goes straight into your clipboard. On a Chromebook that is the ChromeOS clipboard. |
| **Notification sharing** | Notifications from each device show up on the other, both in the shade and in the app. Dismissing one on either device dismisses it on both. **New in 4.0:** reply to messages and use a notification's buttons (Mark as read, Archive, …) from the other device. |
| **Messages (new in 4.0)** | Read and send the phone's text messages from the Chromebook: conversation list with search, chat view, two panes on wide windows. Needs SMS permission on the phone and its OK the first time. |
| **Call alerts (new in 4.0)** | Incoming calls on the phone show on the other device with Silence and Decline, then a missed-call notification. |
| **Files & photos (new in 4.0)** | Send files from the share menu (*Send to Konnect*) or the quick actions menu; they're saved to *Downloads/Konnect*. Browse the phone's photos from Remote → Photos and download the ones you pick to *Pictures/Konnect*. |
| **Now playing (new in 4.0)** | Title, artist, album art, seek bar and controls for whatever plays on the other device, on the Devices tab and on bigger widgets. |
| **Battery & status** | Battery %, charging state, temperature, network, Wi-Fi/Bluetooth/DND state and volume, updated live. |
| **Quick controls (either device)** | Wi-Fi, Bluetooth, Do Not Disturb, flashlight, ringer mode, media play/pause/next/previous, media volume, find my device (rings 30 s even on silent), internet panel. |
| **Wireless ADB** | Konnect pairs with the phone's own *Wireless debugging* service (from a notification, no computer needed). With ADB it switches Wi-Fi, Bluetooth, mobile data, airplane mode, location and brightness directly, and can lock or wake the screen. You can also connect one device's ADB straight to the other (`adb pair` / `adb connect`). |
| **Remote** | **Screen:** watch and control the other device (tap, long-press, swipe, Back/Home/Recents, typing). **Camera:** live view of the other device's camera; take full-resolution photos that are saved to *Pictures/Konnect*. **Terminal:** run shell commands on this device, on the other one through Konnect, or over direct ADB. Each feature needs consent on the device being controlled ("Allow once" for 15 min, or "Always allow" in Settings → Remote access). |
| **Device watch** | Alerts when the other device's battery is low (15%) or full, and when it drops out of range unexpectedly (left behind). |
| **Widget (new in 3.0)** | A Material 3 Expressive home-screen widget that resizes from a single cell (just the battery ring) up to a full panel. The bigger it is, the more it shows: name and status, then quick buttons, then a second row of buttons and extra details. Each widget has its own settings (tap its gear, or long-press → *Widget settings*): which device (other, this one, or both), which details (name, status, network, temperature), which buttons and in what order (Send clipboard, Find, Wi-Fi, Bluetooth, DND, flashlight, ringer, play/pause, next track, mobile data, lock screen), and a Tinted, Vibrant or See-through style. Toggle buttons are filled when they're on. |
| **Notifications** | The ongoing notification shows the other device's battery as a live progress notification (Android 16 progress style), with Send clipboard and Find device buttons. |
| **Auto-update** | Checks GitHub Releases about twice a day (and when you open the app), downloads the APK for your build, and installs it with one tap. Android closes Konnect while it updates; a notification says when the new version is ready to open. |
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

### Publishing an update

The in-app updater looks at this repository's GitHub Releases. Attach the release APKs named exactly **`Konnect-standard.apk`** and **`Konnect-direct.apk`**, and give each new release a higher `versionCode` (in `app/build.gradle.kts`). Tag names don't matter. Releases marked *pre-release* only reach people who turned on *Include pre-releases*. Updates only install over the previous version when signed with the same key. The key is kept out of git: put it at `signing/konnect.keystore` (or set `KONNECT_KEYSTORE`, plus `KONNECT_KEYSTORE_PASSWORD`, `KONNECT_KEY_ALIAS` and `KONNECT_KEY_PASSWORD` if they differ). Without it, builds use your local debug key.

```bash
./gradlew assembleStandardRelease assembleDirectRelease
```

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
* **Wireless ADB on yourself is phone-only.** Android apps on a Chromebook can't reach ChromeOS's own ADB, so on the Chromebook the Remote features that need ADB (screen control, terminal on the Chromebook) aren't available. The Chromebook can still control the phone, and the Chromebook's camera can still be shared.
* **Wireless debugging needs Wi-Fi** and Android turns it off when Wi-Fi changes or after a reboot on some phones. Konnect reconnects automatically when it can. Setup: *Developer options → Wireless debugging → Pair device with pairing code*, then enter the code in Konnect's notification.
* **Remote camera** opens a small camera screen on the shared device. Android blocks starting the camera from the background, so this works when Konnect is open there, when it can "Display over other apps", or when ADB is set up. Otherwise a notification asks you to tap to start.
* **Both devices must run Konnect 2.0 or newer** (protocol 2). Newer versions still connect to older ones; texts, calls, files, photos, replies and now playing need 4.0 on both devices.
* **Texts and calls** come from the phone's own SMS and phone permissions. Konnect isn't your SMS app, so it can't mark texts as read, and MMS (pictures in texts) isn't shown. Declining a call uses an older Android API; if the phone ignores it, wireless ADB is used instead. On some phones Android greys out SMS/call permissions for sideloaded APKs: allow them in *App info → ⋮ → Allow restricted settings*.
* A foreground "Konnect" notification stays visible while the link is kept alive. Android requires it for background connections.

## Code map

```
core/      Protocol (packets), SecureChannel (handshake + AES-GCM), Transports (Wi-Fi/NSD, Bluetooth RFCOMM),
           ConnectionManager (pairing, reconnection, routing), Prefs
adb/       AdbClient (libadb-android: pair, connect, shell, mDNS port discovery), AdbManager, key identity
remote/    RemoteHost (runs shell/screen/camera requests with consent), RemoteViewer, RemoteCameraActivity (CameraX)
update/    Updater (GitHub Releases + PackageInstaller), UpdateWorker
transfer/  TransferManager (chunked, hashed file transfer), FileStore (MediaStore Downloads/Pictures)
gallery/   GalleryHost (serves photos), GalleryViewer
telephony/ SmsHost / SmsViewer (texts), CallWatcher (call alerts)
media/     NowPlayingHost (media sessions), NowPlayingViewer
device/    DeviceMonitor (battery/radios/sound), Controls (quick-control actions), FindMyDevice
service/   KonnectService (foreground), NotificationMirrorService, Quick Settings tile, receivers
clip/      SendClipboardActivity (invisible: reads clipboard while focused / share target)
ui/        Compose + Material 3 Expressive screens, theme, Glance widget
```
