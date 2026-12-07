# Konnect 2.0.1

Fixes for wireless ADB pairing and Find my device.

## Fixed
- **ADB pairing now works.** Pairing with Wireless debugging failed on both the phone and the Chromebook, because the secure handshake depended on a part of Android that apps aren't allowed to use. Konnect now includes its own copy (Conscrypt), the same approach other wireless-ADB apps use.
- **Connecting after pairing on the phone.** Konnect couldn't always find the phone's own Wireless debugging port on newer Android versions that report it over IPv6. It now finds it either way and retries for a few seconds after pairing.
- **Direct ADB from the Chromebook to the phone.** Port finding never worked, because it only looked at the device it was running on. There's a new **Find ports** button that fills in the phone's address, pairing port and connect port.
- **Find my device on Chromebooks** now makes a sound. ChromeOS has no system alarm sound, so Konnect plays its own beep at full volume.

## Improved
- The pairing-code prompt now **pops up at the top of the screen**, so you can type the code while the Wireless debugging dialog (and the code) stays visible underneath.
- Pairing failures say what went wrong: wrong code, dialog closed, or devices not on the same Wi-Fi.
- Direct ADB is only offered towards phones, since a Chromebook's ADB isn't reachable over the network.

## Downloads
- `Konnect-standard.apk` (recommended) and `Konnect-direct.apk`.
- Installs over 2.0.0. The app is bigger (about 24 MB) because it now bundles Conscrypt for every processor type.
