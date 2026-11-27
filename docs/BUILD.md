# Build

## Environment

| Component | Version |
|-----------|---------|
| JDK | 17 (Temurin) |
| Android SDK | compileSdk 36 |
| Build tools | 36.0.0 |
| Gradle | 8.11.1 (wrapper) |
| Android Gradle Plugin | 8.9.2 |
| Kotlin | 2.1.20 |
| LibVLC | 3.6.5 |
| Minimum Android | API 26 (Android 8.0) |
| Target Android | API 36 |

## Setup

1. Install JDK 17 (e.g. Adoptium Temurin).

2. Install the Android SDK and accept the licenses:

   ```bash
   sdkmanager "platforms;android-36" "build-tools;36.0.0"
   ```

3. Create `local.properties` in the project root (not versioned):

   ```properties
   sdk.dir=/path/to/Android/Sdk
   ```

   Alternatively, export the `ANDROID_HOME` environment variable.

4. The Gradle Wrapper downloads Gradle 8.11.1 on the first run.

## Building

```bash
./gradlew clean assembleDebug
```

The debug APK (signed with the development key) is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Tests and lint

```bash
./gradlew testDebugUnitTest
./gradlew lintDebug
```

## Release

Without a production signing key configured, the release APK is generated
unsigned:

```bash
./gradlew assembleRelease
# app/build/outputs/apk/release/app-release-unsigned.apk
```

To sign a release locally, create `keystore.properties` in the project root (not
versioned) and point it at your keystore:

```properties
storeFile=keystore/onviflocalcam-release.jks
storePassword=********
keyAlias=onviflocalcam
keyPassword=********
```

With that file present, `./gradlew assembleRelease bundleRelease` produces a
signed APK (`app/build/outputs/apk/release/app-release.apk`) and a signed bundle
(`app/build/outputs/bundle/release/app-release.aab`). Without it the release is
built unsigned, so CI keeps working.

**Never commit signing keys or credentials to the repository** (`*.jks`,
`keystore.properties` are gitignored).

## Architectures

The APK is universal and includes the `arm64-v8a`, `armeabi-v7a`, `x86` and
`x86_64` ABIs, as provided by LibVLC.

## Continuous integration

The workflow in `.github/workflows/build.yml` builds the project with JDK 17, runs
the unit tests and lint, and uploads the artifacts (APK/AAB).
