# Release handoff artifacts

The versioned APK is tracked so it can be downloaded directly from GitHub. The private signing key and credentials remain Git-ignored. `scripts/build-release.sh` on a machine with JDK 17 and Android SDK 36 creates a locally signed APK and source/update-key ZIP here; the ZIP and signing material are ignored by Git. Never publish the private handoff ZIP.
