#!/usr/bin/env bash
set -euo pipefail
apk="${APK_PATH:-$(find .smoke -name 'app-release.apk' -print -quit)}"
[[ -f "$apk" ]] || { echo "Signed APK not found" >&2; exit 1; }
mkdir -p .scratch
adb logcat -c
adb install -r "$apk"
adb shell am start -W -n ru.kwmwslsls.tsuyu.v2/ru.kwmwslsls.tsuyu.MainActivity

capture() { adb logcat -d -v brief > .scratch/smoke-logcat.txt || true; }
assert_alive() {
  adb shell pidof ru.kwmwslsls.tsuyu.v2 | grep -E '[0-9]+' >/dev/null
  if adb logcat -d -v brief | grep -E 'FATAL EXCEPTION|Process: ru.kwmwslsls.tsuyu.v2' >/dev/null; then
    capture; cat .scratch/smoke-logcat.txt; return 1
  fi
}
assert_activity() {
  local name="$1"
  for _ in $(seq 1 15); do
    if adb shell dumpsys activity activities | grep -F "$name" >/dev/null && assert_alive; then return 0; fi
    sleep 1
  done
  capture; cat .scratch/smoke-logcat.txt; echo "Activity not running: $name" >&2; return 1
}
tap_id() {
  local id="$1" coords=""
  for _ in $(seq 1 12); do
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
  cat .scratch/smoke-ui.xml >&2 || true
  return 1
}
trap capture EXIT
assert_activity ru.kwmwslsls.tsuyu.MainActivity
sleep 2
tap_id feed_title
assert_activity ru.kwmwslsls.tsuyu.DetailActivity
sleep 2
tap_id detail_play
assert_activity ru.kwmwslsls.tsuyu.PlayerActivity
sleep 5
assert_alive
assert_activity ru.kwmwslsls.tsuyu.PlayerActivity
echo 'Android smoke: MainActivity -> DetailActivity -> PlayerActivity passed.'
