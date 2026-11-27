# ONVIFLocalCam

[![License: GPL-3.0-or-later](https://img.shields.io/badge/license-GPL--3.0--or--later-blue.svg)](LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white)](https://developer.android.com/about/versions/oreo)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![LibVLC](https://img.shields.io/badge/LibVLC-3.6.5-FF8800?logo=vlcmediaplayer&logoColor=white)](https://www.videolan.org/vlc/libvlc.html)
[![Android TV ready](https://img.shields.io/badge/Android%20TV-ready-brightgreen.svg)](docs/INSTALL.md)
[![Languages](https://img.shields.io/badge/languages-EN%20%7C%20PT--BR%20%7C%20ES-informational.svg)](#languages)
[![No telemetry](https://img.shields.io/badge/telemetry-none-success.svg)](#security-and-privacy)
[![PRs welcome](https://img.shields.io/badge/PRs-welcome-brightgreen.svg)](https://github.com/psdurco/ONVIFLocalCam/pulls)
[![Build](https://github.com/psdurco/ONVIFLocalCam/actions/workflows/build.yml/badge.svg)](https://github.com/psdurco/ONVIFLocalCam/actions/workflows/build.yml)
[![Made in Brazil](https://img.shields.io/badge/made%20in-Brazil%20%F0%9F%87%A7%F0%9F%87%B7-009C3B.svg)](#author)

A native Android viewer for **local IP cameras** — **ONVIF** and **RTSP** — built
for phones, tablets, Android TV and TV boxes.

The app runs entirely on your local network: **no cloud, no accounts, no vendor
servers, no subscriptions and no telemetry**. It keeps working when the network
has no Internet access — the usual setup for a TV stick showing cameras 24/7.

> Developed by a **Brazilian developer** — see [Author](#author). The app UI
> ships in Portuguese, English and Spanish.

---

## Screenshots

| Home (pt-BR) | Home (es) | Settings | Playback |
|:---:|:---:|:---:|:---:|
| ![Home in Portuguese](docs/screenshots/home-pt-br.png) | ![Home in Spanish](docs/screenshots/home-es.png) | ![Settings](docs/screenshots/settings.png) | ![Playback](docs/screenshots/playback.png) |

---

## Table of contents

- [Features](#features)
- [Supported camera types](#supported-camera-types)
  - [EKASA cameras (RTSP only)](#ekasa-cameras-rtsp-only)
- [Languages](#languages)
- [Requirements](#requirements)
- [Build](#build)
- [Install](#install)
- [Usage](#usage)
- [Settings](#settings)
- [Security and privacy](#security-and-privacy)
- [Project structure](#project-structure)
- [Architecture decisions](#architecture-decisions)
- [Known limitations](#known-limitations)
- [Contributing](#contributing)
- [License](#license)
- [Author](#author)

---

## Features

### Discovery and setup

- **Automatic discovery** of ONVIF cameras through WS-Discovery (UDP multicast).
- **Controlled subnet scan** as a fallback: per-port timeout, bounded
  concurrency, cooperative cancellation and a live progress indicator.
- Detection of **RTSP-only cameras** (no ONVIF) during the scan, pre-filling the
  RTSP URL (`/stream1` for Tuya-style devices).
- **Manual setup** by IP/hostname, ONVIF port, user, password, and main and
  secondary RTSP URLs.
- Device information: manufacturer, model, serial number, firmware and service
  endpoints (`GetDeviceInformation`, `GetCapabilities`, `GetProfiles`,
  `GetStreamUri`).
- ONVIF authentication with **WS-Security UsernameToken (PasswordDigest)**, plus
  HTTP **Basic/Digest** as fallback.

### Playback

- **LibVLC** engine: RTSP over TCP or UDP, H.264, H.265/HEVC and MJPEG.
- **Main and sub streams**; hardware decoding; configurable network buffer.
- **Grids** of 1, 2, 4, 6, 9 and 16 cameras, per-position camera selection,
  full-screen expansion and return to the grid.
- **Automatic reconnection** with progressive backoff and a per-camera watchdog
  that detects a frozen stream and restarts only the affected view.
- Playback events (error, stall, reconnect) stored in a local SQLite log and
  shown in the Diagnostics screen, with automatic pruning.

### Always-on and remote control

- Screen kept awake, immersive mode and autoplay on launch.
- **Favorites** and automatic restore of the last layout.
- Full **D-pad navigation** (DPAD/OK/Back) with focus highlight, and
  `LEANBACK_LAUNCHER` support for Android TV.
- Optional **launcher mode** (the app replaces the home screen) and autostart
  after boot.

### Privacy and security

- No telemetry, analytics, ads, Firebase or remote backend.
- Credentials encrypted with **AES-GCM** using a key from the **Android
  Keystore**.
- Optional **PIN** protection for the settings.
- Settings import/export **without credentials by default**.
- No real network data ships in the APK: the sample camera uses a documentation
  address and a masked password.

---

## Supported camera types

| Type | Discovery | How to add |
|------|-----------|------------|
| ONVIF (Media1/Media2 profiles) | WS-Discovery or subnet scan | Automatic, or manual with "Query ONVIF" to fetch the URLs |
| Plain RTSP (no ONVIF) | Subnet scan (RTSP probe) | Manual: provide the RTSP URL |
| **EKASA** (RTSP only) | Subnet scan (when it answers RTSP) | **Manual**, following the connection string |

> Tip: on plain RTSP cameras the **"Query ONVIF"** button does nothing useful —
> they do not speak ONVIF. Enter the RTSP URL directly.

### EKASA cameras (RTSP only)

**EKASA** cameras do not expose an ONVIF service, so the app uses **RTSP**: there
are no ONVIF profiles to query and no device information to read. Adding one is
**manual**, using this connection string format:

```text
rtsp://user:password@CAMERA_IP:PORT/STREAM_PATH
```

This is the example string the app ships with (the seeded camera named
**EKASA**):

```text
rtsp://usuario:*****@10.10.10.10:8554/stream1
```

Replace each part with the real data of your camera:

| Part | Meaning | Notes |
|------|---------|-------|
| `usuario` | RTSP user | defined in the vendor app |
| `*****` | RTSP password | masked in the example; use the real password |
| `10.10.10.10` | camera IP | documentation-reserved address |
| `8554` | RTSP port | typical for this camera line (some models use `554`) |
| `/stream1` | stream path | on many models `/stream2` is the sub-stream |

Step by step:

1. Open **Add camera**.
2. Set **Name** to something like `EKASA`.
3. Leave **ONVIF address/port** empty — the camera has no ONVIF service.
4. In **Main RTSP URL**, paste the string above with the real user, password,
   IP, port and path.
5. (Optional) Fill **Secondary RTSP URL** to use the sub-stream in grids.
6. Save and open the camera. If authentication fails, check the user/password
   and whether the camera accepts `Digest`/`Basic` over RTSP.

The seeded **EKASA** camera is only a template: it will not connect until you
edit the URL with real values.

---

## Languages

The app follows the **Android system language**, with no manual selection:

- **Portuguese (Brazil)** — `values-pt`
- **English** — `values` (default/fallback)
- **Spanish** — `values-es`

All UI text — menus, dialogs, validation errors, discovery labels and event log
entries — comes from string resources. To add a language, create
`app/src/main/res/values-<code>/strings.xml` with the same keys and add the code
to `app/src/main/res/xml/locales_config.xml`.

On **Android 13+** the language can also be chosen per app in
**System settings → Apps → ONVIFLocalCam → Language** (enabled by
`locales_config.xml` and `android:localeConfig`). On older versions the global
system language applies; if it is not translated, the app falls back to English.

---

## Requirements

- Android 8.0 (API 26) or newer.
- An IP camera reachable on the same local network.
- To build: JDK 17, Android SDK (compileSdk 36, build-tools 36.0.0) and Gradle
  8.11.1 (the wrapper is included).

---

## Build

```bash
git clone https://github.com/psdurco/ONVIFLocalCam.git
cd ONVIFLocalCam

# Point the build at your SDK (or export ANDROID_HOME)
echo "sdk.dir=$HOME/Android/Sdk" > local.properties

./gradlew clean assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Run the unit tests and lint, or build everything with the helper script:

```bash
./gradlew testDebugUnitTest lintDebug
./build.sh          # clean + debug + release + tests + lint
```

More details in [docs/BUILD.md](docs/BUILD.md).

---

## Install

1. Copy the APK to the device (USB, SD card or ADB).
2. Install it:

   ```bash
   adb install -r ONVIFLocalCam.apk
   ```

3. Allow installs from unknown sources if prompted.

On Android TV / TV boxes, install via ADB
(`adb connect <TV_IP> && adb install -r ONVIFLocalCam.apk`) or with a file
manager on the device. The app shows up in the TV launcher and is fully
navigable with the remote. See [docs/INSTALL.md](docs/INSTALL.md).

> The universal APK is large (~200 MB) because it bundles LibVLC for four ABIs
> (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`).

---

## Usage

1. **Discover cameras** — WS-Discovery search and, if needed, a subnet scan.
   Selecting a found device opens the setup form pre-filled.
2. **Add camera** — name, address, ONVIF port, user, password and RTSP URL. Use
   "Query ONVIF" only for ONVIF cameras.
3. **View cameras** — choose the layout (1 to 16 cameras) and which camera goes
   in each position. Tap (or press OK) to go full screen; Back returns to the
   grid.
4. **Favorites** — save the current playback as a favorite in Settings; it is
   restored on the next launch.

Grids prefer the **sub stream** when available (less decoding load); full screen
uses the **main stream**.

---

## Settings

| Option | Description |
|--------|-------------|
| Save current playback as favorite | Stores the layout and selected cameras |
| Clear favorite | Removes the saved favorite |
| Enable/disable launcher mode | Registers the app as the home screen |
| Network buffer (ms) | Latency versus stability for RTSP |
| RTSP transport | TCP (recommended) or UDP |
| Hardware decoding | Accelerates H.264/H.265 when supported |
| Audio | Turns audio playback on or off |
| Set/remove PIN | Protects changes to the settings |
| Export/import settings | File backup, without credentials by default |
| Start after boot | Optional autostart (`BootReceiver`) |

The **Diagnostics** screen shows the local IP and recent playback events (error,
stall, reconnect).

---

## Security and privacy

- Communication happens **only** with cameras on the local network; nothing is
  sent to third-party servers.
- Passwords are encrypted at rest with AES-GCM and a key held by the Android
  Keystore.
- The published APK contains **no** network addresses, credentials or developer
  environment data. The sample camera (`EKASA`) uses a documentation address and
  a masked password.
- Settings export omits credentials by default.
- No analytics, ads or tracking libraries.

Full policy in [PRIVACY.md](PRIVACY.md).

---

## Project structure

```text
ONVIFLocalCam/
├── app/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/br/com/psdurco/onviflocalcam/
│       │   │   ├── MainActivity.kt   UI, navigation, LibVLC playback
│       │   │   ├── Onvif.kt          WS-Discovery, SOAP, subnet scan, RTSP probe
│       │   │   ├── Camera.kt         model and pure validation
│       │   │   ├── Store.kt          AES-GCM storage, PIN, import/export
│       │   │   ├── Db.kt             SQLite event log with pruning
│       │   │   ├── Xml.kt            safe XML parsing (XXE off)
│       │   │   └── BootReceiver.kt   autostart after boot
│       │   └── res/
│       │       ├── values/           English (default)
│       │       ├── values-pt/        Portuguese (Brazil)
│       │       ├── values-es/        Spanish
│       │       ├── xml/locales_config.xml
│       │       └── drawable/, layout/
│       └── test/java/...             unit tests (JUnit)
├── docs/                             BUILD, INSTALL, ARCHITECTURE, screenshots
├── build.sh                          build + tests + lint
├── CHANGELOG.md
├── LICENSE (GPL-3.0-or-later)
└── README.md
```

---

## Architecture decisions

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for details. In short:

- LibVLC as the playback engine, shipped as a universal APK (four ABIs).
- WS-Discovery first; bounded subnet scan as fallback (concurrency 64).
- WS-Security PasswordDigest with HTTP Basic/Digest fallback.
- Sub stream in grids, main stream in full screen.
- Exponential backoff reconnection plus a frame-based stall watchdog.
- Credentials in AES-GCM via Android Keystore; export without credentials.
- Android TV through `LEANBACK_LAUNCHER`, no touchscreen requirement, D-pad
  navigation.
- All UI strings in resources; the network layer is locale-agnostic.

---

## Known limitations

- LibVLC is bundled for every ABI, so the APK is large (~200 MB).
- RTSP-only cameras such as **EKASA** require manual setup and expose no device
  information (manufacturer/model).
- Launcher switching and autostart depend on the device vendor.
- The number of simultaneously decodable streams depends on the hardware.
- Android 16 may ask for confirmation to access the local network.
- WS-Discovery requires a network that allows multicast; otherwise the subnet
  scan is used.

---

## Contributing

1. Open an issue describing the problem or proposal.
2. Fork the repo, create a branch (`feat/my-improvement`) and send a pull
   request.
3. Before submitting, run:

   ```bash
   ./gradlew testDebugUnitTest lintDebug
   ```

Project conventions: plain Kotlin without unnecessary dependencies, all UI text
in string resources (never literals in code), no new dependency without a clear
reason, and never any telemetry.

---

## License

Distributed under the **GPL-3.0-or-later** license — see [LICENSE](LICENSE).
Third-party attributions in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
(LibVLC 3.6.5, kotlinx-coroutines, AndroidX, JUnit).

---

## Author

**Paulo S. Durco** — aka **PSDurco** 🇧🇷
*Brazilian software developer, from Brazil.*

- GitHub: [@psdurco](https://github.com/psdurco)
- LinkedIn: [in/psdurco](https://www.linkedin.com/in/psdurco/)

Built with care in Brazil, for people who want their cameras to stay on their
own network.
