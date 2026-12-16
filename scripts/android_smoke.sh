#!/usr/bin/env bash
set -euo pipefail
apk="${APK_PATH:-$(find .smoke -name 'app-release.apk' -print -quit)}"
[[ -f "$apk" ]] || { echo "Signed APK not found" >&2; exit 1; }
mkdir -p .scratch
adb logcat -c
adb install -r "$apk"
adb shell am start -W -n ru.kwmwslsls.tsuyu.v2/ru.kwmwslsls.tsuyu.MainActivity

capture() { adb logcat -d -v brief > .scratch/smoke-logcat.txt || true; adb shell dumpsys activity activities > .scratch/smoke-activities.txt 2>&1 || true; }
annotate() {
  local file="$1" pattern="$2" title="$3" line safe
  [[ -f "$file" ]] || return 0
  while IFS= read -r line; do
    safe="${line//'%'/'%25'}"; safe="${safe//$'\r'/'%0D'}"; safe="${safe//$'\n'/'%0A'}"
    echo "::error title=$title::$safe"
  done < <(grep -E -A 4 "$pattern" "$file" | head -n 22 || true)
}
finish() {
  local status=$?
  capture
  if (( status != 0 )); then
    annotate .scratch/smoke-logcat.txt 'FATAL EXCEPTION|AndroidRuntime|Unable to start|ActivityNotFound|NoActivity|View not found|Activity not running|INSTALL_FAILED|Error:|Failure|TSUYU' 'Android smoke diagnostic'
    annotate .scratch/smoke-ui.xml 'resource-id|class="android.widget' 'Android UI diagnostic'
    annotate .scratch/smoke-activities.txt 'mResumedActivity|mFocusedActivity|topResumedActivity|ru.kwmwslsls' 'Android activity diagnostic'
  fi
  return "$status"
}
assert_alive() {
  if ! adb shell pidof ru.kwmwslsls.tsuyu.v2 | grep -E '[0-9]+' >/dev/null; then
    adb shell ps -A | grep -F 'ru.kwmwslsls.tsuyu.v2' >/dev/null || return 1
  fi
  if adb logcat -d -v brief | grep -E 'FATAL EXCEPTION|Process: ru.kwmwslsls.tsuyu.v2' >/dev/null; then
    capture; return 1
  fi
}
assert_activity() {
  local name="$1"
  echo "SMOKE: waiting for $name"
  for _ in $(seq 1 18); do
    if adb shell dumpsys activity activities | grep -F "$name" >/dev/null && assert_alive; then return 0; fi
    sleep 1
  done
  capture; echo "Activity not running: $name" >&2; echo "::error title=Android smoke::Activity not running: $name"; return 1
}
tap_id() {
  local id="$1" coords=""
  echo "SMOKE: tapping $id"
  for _ in $(seq 1 15); do
    adb shell uiautomator dump /sdcard/tsuyu-window.xml >/dev/null 2>&1 || true
    adb shell cat /sdcard/tsuyu-window.xml > .scratch/smoke-ui.xml || true
    coords="$(python3 - "$id" <<'PY'
import sys, xml.etree.ElementTree as ET
try:
    root=ET.parse('.scratch/smoke-ui.xml').getroot()
except Exception:
    sys.exit(0)
for node in root.iter('node'):
    rid=node.get('resource-id','')
    if rid.endswith(':id/'+sys.argv[1]):
        bounds=node.get('bounds','')
        import re
        m=re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]',bounds)
        if m:
            x1,y1,x2,y2=map(int,m.groups()); print((x1+x2)//2,(y1+y2)//2); break
PY
)"
    if [[ -n "$coords" ]]; then
      read -r x y <<< "$coords"
      adb shell input tap "$x" "$y"
      return 0
    fi
    sleep 1
  done
  echo "View not found: $id" >&2
  echo "::error title=Android smoke::View not found: $id"
  return 1
}
trap finish EXIT
assert_activity ru.kwmwslsls.tsuyu.MainActivity
sleep 2
tap_id feed_card
assert_activity ru.kwmwslsls.tsuyu.DetailActivity
sleep 2
tap_id detail_play
assert_activity ru.kwmwslsls.tsuyu.PlayerActivity
sleep 5
assert_alive
assert_activity ru.kwmwslsls.tsuyu.PlayerActivity
echo 'Android smoke: MainActivity -> DetailActivity -> PlayerActivity passed.'
