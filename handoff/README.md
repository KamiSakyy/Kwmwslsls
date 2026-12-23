# Circle Studio — release files

Each successful GitHub Actions build stores the current Android installer, SHA-256 digest and ZIP bundle here:

- `RoundVideoStudio.apk` — signed Android installer.
- `RoundVideoStudio.apk.sha256` — SHA-256 digest for the APK.
- `RoundVideoStudio.zip` — installer, checksum and installation notes in one archive.

The release ZIP is also attached to the matching GitHub Release. APK builds are capped at 5,000,000 bytes by CI.
