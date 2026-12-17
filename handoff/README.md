# Release handoff artifacts

All TSUYU release APKs and source ZIP archives are stored in this folder:

- **Latest source code bundle (no APK):** `TSUYU-v1.2-source.zip` — full Android project source (`android/`, `.github/`, `scripts/`, `README.md`, `.gitignore`), excluding any `.apk`, private signing keys, or credentials.
- **Latest debug-signed installer (GitHub Actions Gradle):** `TSUYU-v1.2-debug-signed.apk` (Android 7.0+, signed with Gradle `signingConfigs.debug`).
- **Earlier release-key installers & bundles:** `TSUYU-v1.1.apk`, `TSUYU-v1.1-public.zip`, `TSUYU-v1.0.apk`, `TSUYU-v1.0-public.zip`.

GitHub Actions (`.github/workflows/android.yml`) automatically saves both the built APK (`TSUYU-vX.Y-debug-signed.apk`) and source-only ZIP (`TSUYU-vX.Y-source.zip`) into `handoff/` whenever a build is published with `[publish-apk]`.

Private signing keys (`.local/`, `android/keystore/`) remain Git-ignored and must never be committed or published.
