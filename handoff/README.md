# Release handoff artifacts

Latest signed installer: `TSUYU-v1.1.apk` (Android 7.0+). The signed versioned APK and the public source/APK ZIP are tracked for direct GitHub downloads. The public ZIP intentionally excludes the private signing key and credentials. Those remain Git-ignored; `scripts/build-release.sh` on a machine with JDK 17 and Android SDK 36 can use the local key to produce update-compatible releases. The private key-bearing handoff ZIP must never be published.
