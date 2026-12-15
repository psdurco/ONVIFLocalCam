# Changelog

All notable changes to this project are documented in this file.

## [1.1.2] - 2026-12-15

### Changed

- **Auto-hiding controls**: the button bar of the mosaic/grid view now hides
  itself after a few seconds, just like the fullscreen playback controls, and
  comes back when any key is pressed on the remote. While focus is on one of its
  buttons the bar stays visible; D-Pad down moves focus into the bar and up
  returns it to the video.
- Fullscreen controls now also reappear on any key press (not only on D-Pad
  keys), keeping the same auto-hide behaviour.
- **Lower latency on live streams**: default network/live caching reduced from
  1000 ms to 300 ms and VLC clock jitter set to 0, with dropped late/skipped
  frames for live RTSP playback (~4 s of end-to-end delay down to ~1.5 s on a
  LAN camera).
- Version bumped to 1.1.2 (versionCode 4).

## [1.1.1] - 2026-11-27

### Changed

- **Production signing**: the published APK and bundle are now signed with the
  project release key instead of the Android debug key. The release key is kept
  out of version control (`keystore.properties` + `keystore/*.jks`, both
  gitignored); `app/build.gradle.kts` reads it when present and falls back to an
  unsigned build when it is absent, so CI is unaffected.
- Version bumped to 1.1.1 (versionCode 3).

### Notes

- Because the signing identity changed, installing over a previous 1.1.0 build
  requires uninstalling it first (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`).

## [1.1.0] - 2026-11-27

### Added

- **Internationalization**: UI translated into Portuguese (Brazil), English
  (default) and Spanish, following the Android system language. Every UI message,
  discovery label and event-log entry now comes from string resources
  (`values/`, `values-pt/`, `values-es/`).
- `res/xml/locales_config.xml` plus `android:localeConfig` in the manifest,
  enabling per-app language selection on Android 13+.
- README section about **EKASA** cameras: RTSP access (no ONVIF) and manual setup
  using the connection string template.

### Changed

- The sample camera seeded on first run was renamed to **EKASA**, with a masked
  password (`*****`) and a generic documentation IP (`10.10.10.10:8554`) — no
  developer network data is distributed in the APK.
- README rewritten in Markdown, with a table of contents, camera type table,
  build/install instructions, languages, security notes and screenshots.
- Discovery labels (`FoundDevice`) now carry kind and host; the translation is
  resolved in the UI layer (`Onvif.DeviceKind`).
- Version bumped to 1.1.0 (versionCode 2).

### Removed

- Real IP address, port and password of the developer's local network from the
  distributed source and APK.

## [1.0.0] - 2026-11-27

### Added

- ONVIF discovery through WS-Discovery (UDP multicast) with `MulticastLock`.
- Controlled local subnet scan with bounded concurrency, timeout, cancellation
  and progress reporting, including detection of RTSP-only cameras (e.g. Tuya)
  with the RTSP URL pre-filled.
- Manual camera setup (IP/hostname, ONVIF port, user, password, main and
  secondary RTSP URL), including RTSP-only cameras.
- ONVIF queries: `GetDeviceInformation`, `GetCapabilities`, `GetProfiles` and
  `GetStreamUri` (Media1 with Media2 fallback).
- WS-Security UsernameToken (PasswordDigest) and HTTP Basic/Digest
  authentication.
- RTSP playback through LibVLC: H.264/H.265/MJPEG, TCP/UDP transport, hardware
  decoding and configurable buffer.
- Grids of 1, 2, 4, 6, 9 and 16 cameras with per-position selection and
  full-screen expansion.
- Favorites and automatic restore of the last layout.
- Automatic reconnection with progressive backoff and a frozen-stream watchdog.
- Screen kept awake, immersive mode, autoplay on launch, optional autostart after
  boot and Android TV launcher support.
- D-pad/remote navigation with focus highlight.
- Local storage with AES-GCM encryption (Android Keystore) for credentials.
- Optional PIN protection for the settings.
- Settings import/export (without credentials by default).
- Dark interface in Brazilian Portuguese, with all texts in string resources.
- Unit tests for IP/URL/port validation, XML parsing (XXE protection) and HTTP
  Digest.
- Documentation: README, BUILD, INSTALL, ARCHITECTURE, THIRD_PARTY_NOTICES,
  CHANGELOG and a GitHub Actions workflow.

### Fixed

- Syntax error in the original code (single-line `edit` method).
- Gradle Wrapper configuration (8.11.1), `android.useAndroidX=true` and
  `local.properties` moved to the project root.
- Hostname validation that accepted malformed IPs such as `999.999.999.999`.
- Playback that never started: `Session.start()` was not called after creation
  (the status stayed on "waiting…").
- RTSP transport forced to TCP at media level (`:rtsp-tcp`), allowing playback
  across NAT/routing.

## [0.1.0] - 2026-11-25

### Added

- Initial (uncompiled) implementation of the ONVIF/RTSP viewer.
