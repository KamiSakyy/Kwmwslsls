# Слышу — Android

Standalone, newly created Android application; the existing `android/` TSUYU app is not changed. Measures live microphone level locally and displays on-device speech-recognition results when an Android recognition service supports Russian offline recognition.

## Build

```sh
./gradlew assembleRelease
```

A debug certificate signs the release APK to make direct installation possible. It is a public/test signing key, not a private production identity: don't rely on it for Play Store publishing or to upgrade an independently signed install. The GitHub Actions workflow verifies the signature and publishes the APK, source ZIP, SHA-256 checksums, and signing certificate fingerprint as a GitHub release.

The microphone meter needs no network connection. Speech-to-text relies on the device's Android speech recognition provider; offline transcription is possible only if that provider and the Russian offline language pack are installed. This is not a clinical hearing test. Microphone level is not a measure of hearing ability.
