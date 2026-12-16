# Release handoff artifacts

Latest signed installer: `TSUYU-v1.1.apk` (Android 7.0+).
Latest public source bundle: `TSUYU-v1.1-public.zip`, containing the Android sources and signed APK without private signing keys or credentials.

The signing files remain Git-ignored; `scripts/build-release.sh` on a machine with JDK 17 and Android SDK 36 can use the local key to produce update-compatible releases. The private key-bearing handoff ZIP must never be published.
