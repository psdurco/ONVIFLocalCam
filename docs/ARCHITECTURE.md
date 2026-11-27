# Architecture

## Principles

- **Simplicity and robustness** over unnecessary abstractions.
- Native Android (Kotlin), no WebView, no hybrid frameworks.
- Asynchronous networking with Kotlin Coroutines; programmatic UI over native XML
  layouts.
- No external service: all communication happens on the local network.

## Code organization

```text
app/src/main/java/br/com/psdurco/onviflocalcam/
├── MainActivity.kt   UI, navigation and playback (LibVLC)
├── Camera.kt         data model and pure validation (IP/URL/port)
├── Onvif.kt          ONVIF client (WS-Discovery, SOAP, WS-Security,
│                     HTTP Digest, subnet scan)
├── Xml.kt            safe XML parsing (XXE protection)
├── Store.kt          encrypted storage (AES-GCM), PIN, import/export
└── BootReceiver.kt   autostart after boot
```

### Separation of concerns

- **UI** (`MainActivity`): screens, dialogs and lifecycle.
- **ONVIF discovery/communication** (`Onvif`): pure protocol, no UI.
- **Authentication**: WS-Security (inside SOAP) and HTTP Basic/Digest
  (transport).
- **Playback** (internal `Session`): owns LibVLC instances, reconnection and
  watchdog.
- **Storage** (`Store`): encryption and JSON serialization.
- **Validation/XML**: pure, unit-testable functions.

## Key decisions

1. **LibVLC as the engine**: broad RTSP/H.264/H.265/MJPEG support, hardware
   decoding and maturity. The universal APK includes all four LibVLC ABIs.

2. **Universal APK**: distribution simplicity (one APK for phones and ARM TV
   boxes) at the cost of a larger download (~200 MB from `libvlc-all`).

3. **Authentication**: WS-Security UsernameToken (PasswordDigest) is the ONVIF
   default; HTTP Basic/Digest is applied as a transport fallback because many
   vendors deviate from the spec.

4. **Discovery**: multicast WS-Discovery first (fast); subnet scan as fallback,
   with a semaphore bounding concurrency (64), per-port timeout (350 ms) and
   cooperative cancellation.

5. **Streams**: grids use the sub stream when available; full screen uses the main
   stream. This reduces decoding load in grids.

6. **Reconnection**: exponential backoff (1 s → 32 s) reset after success, to
   avoid aggressive loops. The watchdog treats 45 s without frame progress as a
   stall and forces a reconnect.

7. **Credential security**: AES-GCM with a key from the Android Keystore;
   passwords never in plain text, logs or the default export.

8. **XML parsing**: DTDs and external entities are disabled (XXE) and entity
   references are not expanded.

9. **Lifecycle**: players/`LibVLC` are released in `onStop`/`onDestroy` and
   recreated in `onStart`, allowing suspend/resume without leaking native
   resources.

10. **Android TV**: `LEANBACK_LAUNCHER` in the intent filter, touchscreen not
    required, focus-based D-pad navigation and an optional `activity-alias` for
    launcher mode.

## Internationalization

- No UI text in Kotlin code: everything comes from `res/values*/strings.xml`
  through `getString(...)`.
- `values/` is **English** (the APK fallback), `values-pt/` is Brazilian
  Portuguese and `values-es/` is Spanish. All three keep exactly the same key
  set — the `MissingTranslation` lint check fails if they diverge.
- `res/xml/locales_config.xml` (referenced by `android:localeConfig` in the
  manifest) enables per-app language selection on Android 13+; on older versions
  the global system language applies.
- Strings assembled at runtime (discovery labels, event log, scan progress) use
  positional arguments (`%1$s`, `%1$d`) instead of concatenation, so translations
  can reorder them.
- The network layer (`Onvif.kt`) is locale-agnostic: it returns data
  (`FoundDevice.kind` + `host`) and the UI resolves the label (`labelOf`).
