# Konnect 3.0

A much more useful widget, a refreshed Material 3 Expressive design, and a fix for the updater crash.

## Fixed
- **The updater no longer crashes after downloading.** The download progress bar crashed the app when the download finished. Updates now go straight from *Downloading* to *Install*.
- Android closes Konnect while it installs an update. Konnect now says so before it happens, and a notification tells you when the new version is ready to open.

## New: the widget
- **Resize it down to one cell.** At 1×1 it's just the battery ring. As it gets bigger it adds the name and status, then quick buttons, then a second row of buttons and more details.
- **Choose what it shows.** Tap the gear on the widget (or long-press it → *Widget settings*). The settings screen has a live preview.
  - **Device:** the other device, this one, or both.
  - **Details:** name, status, network and battery temperature.
  - **Buttons**, in the order you pick them: Send clipboard, Find, Wi-Fi, Bluetooth, Do Not Disturb, flashlight, ringer mode, play/pause, next track, mobile data and lock screen. Mobile data and lock need wireless ADB on the other device.
  - **Style:** Tinted, Vibrant or See-through.
- Toggle buttons (Wi-Fi, Bluetooth, DND, flashlight, mobile data) are filled when they're on and update live.
- Each widget keeps its own settings, so you can have a small one for the phone and a big one for both devices.
- Settings → *Home screen widget* adds one to your home screen.

## Redesigned (Material 3 Expressive)
- **Large flexible top app bars** that collapse as you scroll, on every main screen.
- **Settings** uses segmented list groups with proper switches, a wavy download bar for updates, and a link to release notes.
- **Devices:** a floating action menu for quick actions (send clipboard, ring, remote control, disconnect). The media buttons are bigger and change shape when pressed.
- **Remote:** colourful feature cards that change shape when pressed. Screen control and the camera use a floating toolbar with one main button (keyboard or shutter).
- **Notifications:** segmented rows you can swipe away.
- **On a Chromebook or tablet** the navigation rail expands to show labels (menu button at the top).

## Compatibility
- Works with Konnect 2.x on the other device (same protocol), but update both to get everything.
- **If you're on 2.0.x, install 3.0 by hand once**, because the 2.0 updater has the crash:

  ```bash
  adb install -r Konnect-standard.apk
  ```

  After that, updates install from inside the app again.

## Downloads
- `Konnect-standard.apk` (recommended) and `Konnect-direct.apk`.
