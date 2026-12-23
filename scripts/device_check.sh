#!/usr/bin/env bash
# Runs on a booted emulator: export with the release APK, then compare with the Telegram reference.
set -euo pipefail
A=android/app/build/outputs/apk
adb install -r "$A/release/app-release.apk"
adb install -r "$A/androidTest/release/app-release-androidTest.apk"
adb root || true; adb wait-for-device
adb shell am instrument -w app.circlestudio.creator.test/app.circlestudio.creator.ExportInstrumentation | tee instrument.txt
adb logcat -d -t 400 > logcat.txt || true
grep -q 'export=OK' instrument.txt || { echo "instrumentation: $(tr '\n' ' ' < instrument.txt)" > device-check.txt; exit 1; }
mkdir -p exported
for f in portrait landscape60; do adb pull "/sdcard/Android/data/app.circlestudio.creator/files/round_$f.mp4" exported/; done
python3 scripts/verify_export.py android/app/src/androidTest/assets exported 2>&1 | tee device-check.txt
