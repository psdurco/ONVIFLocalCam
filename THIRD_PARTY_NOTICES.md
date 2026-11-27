# Third-Party Notices

## LibVLC (VideoLAN)

This project uses **LibVLC** (`org.videolan.android:libvlc-all:3.6.5`),
distributed by the VideoLAN project.

- LibVLC is licensed under **LGPL-2.1-or-later** (with exceptions for parts under
  other compatible licenses).
- The `libvlc-all` artifact bundles the native VLC media player libraries,
  including many codecs and plugins whose licenses vary (LGPL, GPL and others).
  Some codecs may be subject to patents in certain jurisdictions; it is the
  distributor's responsibility to verify local compliance.
- The corresponding LibVLC source code is available at
  <https://code.videolan.org/videolan/vlc-android>.

When distributing binaries, check the "corresponding source" obligations and the
specific notices of each bundled native module.

## Kotlin Coroutines

- `org.jetbrains.kotlinx:kotlinx-coroutines-android`
- License: Apache-2.0.

## AndroidX (transitive, via LibVLC)

LibVLC depends on AndroidX libraries (annotation, core, media, etc.), licensed
under Apache-2.0.

## JUnit (tests)

- `junit:junit`
- License: EPL-1.0.

## General notice

The GPL-3.0-or-later license of this project applies to the original
ONVIFLocalCam code and does not relicense the dependencies above. Each dependency
keeps its own license and obligations.
