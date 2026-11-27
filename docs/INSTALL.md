# Install

## Phones and tablets

1. Copy the APK to the device.
2. Open the file and allow installs from unknown sources if prompted.
3. Or install over ADB:

   ```bash
   adb install -r ONVIFLocalCam.apk
   ```

## Android TV / TV box

1. Install the APK over ADB (recommended) or with a file manager:

   ```bash
   adb connect <TV_IP>
   adb install -r ONVIFLocalCam.apk
   ```

2. The app registers `LEANBACK_LAUNCHER`, so it appears in the Android TV
   launcher. It does not require a touchscreen and is fully navigable with the
   remote (D-pad).

3. To use it as the default launcher, open **Settings → Launcher mode** and
   enable the option. If the vendor blocks launcher switching, the app remains
   available in the normal launcher.

4. To start automatically after boot, enable the option in Settings.

## Permissions

The app requests:

- **INTERNET** — TCP/IP communication with cameras on the local network (not used
  for external services).
- **ACCESS_NETWORK_STATE / ACCESS_WIFI_STATE** — local network identification.
- **CHANGE_WIFI_MULTICAST_STATE** — WS-Discovery.
- **RECEIVE_BOOT_COMPLETED** — optional autostart.

On networks without Internet access the app works normally; nothing at runtime
depends on external network access.

## Language

The app follows the Android system language (Portuguese, English or Spanish) with
no manual configuration. On Android 13 or newer you can pick a language just for
this app in **System settings → Apps → ONVIFLocalCam → Language**. On older
versions the system language applies; if there is no translation for it, the app
falls back to English.
