#!/usr/bin/env bash
set -euo pipefail
apk="${APK_PATH:-$(find .smoke -name 'app-release.apk' -print -quit)}"
[[ -f "$apk" ]] || { echo "Signed APK not found" >&2; exit 1; }
mkdir -p .scratch
adb logcat -c
adb shell settings put global animator_duration_scale 0 || true
adb shell settings put global transition_animation_scale 0 || true
adb shell settings put global window_animation_scale 0 || true
adb install -r "$apk"
adb shell am start -W -n ru.kwmwslsls.tsuyu.v2/ru.kwmwslsls.tsuyu.MainActivity

capture() {
  adb logcat -b all -d -v brief > .scratch/smoke-logcat.txt || true
  adb shell dumpsys activity activities > .scratch/smoke-activities.txt 2>&1 || true
  adb shell dumpsys activity top > .scratch/smoke-top.txt 2>&1 || true
  adb shell dumpsys window windows > .scratch/smoke-windows.txt 2>&1 || true
  adb logcat -b crash -d -v threadtime > .scratch/smoke-crash.txt 2>&1 || true
  adb shell dumpsys meminfo ru.kwmwslsls.tsuyu.v2 > .scratch/smoke-meminfo.txt 2>&1 || true
  adb shell ps -A > .scratch/smoke-processes.txt 2>&1 || true
  adb shell uiautomator dump /sdcard/tsuyu-window.xml >/dev/null 2>&1 || true
  adb shell cat /sdcard/tsuyu-window.xml > .scratch/smoke-current-ui.xml 2>/dev/null || true
  if [[ ! -s .scratch/smoke-current-ui.xml ]]; then adb pull /sdcard/tsuyu-window.xml .scratch/smoke-current-ui.xml >/dev/null 2>&1 || true; fi
}
annotate() {
  local file="$1" pattern="$2" title="$3" limit="${4:-5}" context="${5:-0}" direction="${6:-head}" line safe
  [[ -f "$file" ]] || return 0
  while IFS= read -r line; do
    safe="${line//'%'/'%25'}"; safe="${safe//$'\r'/'%0D'}"; safe="${safe//$'\n'/'%0A'}"
    echo "::error title=$title::$safe"
  done < <(grep -E -A "$context" "$pattern" "$file" | grep -v '^--$' | "$direction" -n "$limit" || true)
}
annotate_bundle() {
  local file="$1" pattern="$2" title="$3" limit="$4" result safe
  [[ -f "$file" ]] || return 0
  result="$(grep -E "$pattern" "$file" | grep -v '^--$' | tail -n "$limit" || true)"
  if [[ -n "$result" ]]; then
    safe="${result//'%'/'%25'}"; safe="${safe//$'\r'/'%0D'}"; safe="${safe//$'\n'/'%0A'}"
    echo "::error title=$title::$safe"
  fi
}
finish() {
  local status=$?
  capture
  if (( status != 0 )); then
    annotate_bundle .scratch/smoke-crash.txt 'FATAL|Fatal signal|AndroidRuntime|crash|Crash|ru.kwmwslsls|signal|ANR|jni_android|Java exception|System.err|java.lang' 'Android crash buffer diagnostic' 12
    annotate_bundle .scratch/smoke-logcat.txt 'FATAL|Fatal signal|signal [0-9]|crash_dump|AndroidRuntime.*(FATAL|Exception|Error|ru.kwmwslsls)|ANR|am_crash|am_proc_died.*ru.kwmwslsls|am_kill.*ru.kwmwslsls|Killing.*ru.kwmwslsls|Process.*ru.kwmwslsls|Unable to find explicit activity|ClassNotFound|InflateException|INSTALL_FAILED|Force finishing.*ru.kwmwslsls|WebView.*(error|fail|crash|method)|chromium.*(error|fail|crash)|jni_android|Java exception|System.err|java.lang' 'Android crash diagnostic' 20
    annotate_bundle .scratch/smoke-logcat.txt 'TSUYU' 'Android TSUYU diagnostic' 30
    annotate_bundle .scratch/smoke-logcat.txt 'ActivityManager.*ru.kwmwslsls|ActivityTaskManager.*ru.kwmwslsls|ActivityManager.*(Force finishing|has died).*ru.kwmwslsls|ActivityTaskManager.*(Force finishing|has died).*ru.kwmwslsls' 'Android app activity diagnostic' 14
    annotate_bundle .scratch/smoke-activities.txt 'mResumedActivity|mFocusedActivity|topResumedActivity|ResumedActivity|realActivity=.*ru.kwmwslsls|app=ProcessRecord|mCurrentFocus' 'Android activity diagnostic' 12
    annotate_bundle .scratch/smoke-state.txt 'SMOKE' 'Android smoke state' 12
    annotate_bundle .scratch/smoke-windows.txt 'mCurrentFocus|mFocusedApp|ru.kwmwslsls' 'Android window diagnostic' 6
    annotate_bundle .scratch/smoke-processes.txt 'ru.kwmwslsls|webview|chromium' 'Android process diagnostic' 6
    python3 - <<'PYUI'
import xml.etree.ElementTree as ET
try:
 root=ET.parse('.scratch/smoke-current-ui.xml').getroot()
 for node in root.iter('node'):
  rid=node.get('resource-id','')
  if any(x in rid for x in ('detail_play','feed_card','player_title','player_source_hint','alertTitle','message','button1')):
   print('::error title=Android UI diagnostic::'+rid+' '+node.get('bounds','')+' '+node.get('text',''))
except Exception as e:
 print('::error title=Android UI diagnostic::'+str(e))
PYUI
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
  echo "SMOKE: waiting for $name" | tee -a .scratch/smoke-state.txt
  for _ in $(seq 1 18); do
    if adb shell dumpsys activity activities | grep -E 'mResumedActivity|mFocusedActivity|topResumedActivity|ResumedActivity' | grep -F "$name" >/dev/null && assert_alive; then return 0; fi
    if [[ "$name" == *PlayerActivity ]] && adb shell dumpsys window windows | grep -F "$name" >/dev/null && assert_alive; then return 0; fi
    sleep 1
  done
  capture; echo "SMOKE: failed waiting for $name" | tee -a .scratch/smoke-state.txt; echo "Activity not running: $name" >&2; echo "::error title=Android smoke::Activity not running: $name"; return 1
}
tap_id() {
  local id="$1" coords=""
  echo "SMOKE: tapping $id" | tee -a .scratch/smoke-state.txt
  for attempt in $(seq 1 12); do
    adb shell uiautomator dump /sdcard/tsuyu-window.xml >/dev/null 2>&1 || true
    adb shell cat /sdcard/tsuyu-window.xml > .scratch/smoke-ui.xml || true
    if [[ ! -s .scratch/smoke-ui.xml ]]; then adb pull /sdcard/tsuyu-window.xml .scratch/smoke-ui.xml >/dev/null 2>&1 || true; fi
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
      echo "SMOKE: $id bounds center $x $y" | tee -a .scratch/smoke-state.txt
      adb shell input tap "$x" "$y"
      return 0
    fi
    if (( attempt >= 4 )); then
      local size width height x y
      size="$(adb shell wm size | tr -d '\r' | sed -n 's/.*: //p' | tail -n 1)"
      width="${size%x*}"; height="${size#*x}"
      if [[ "$width" =~ ^[0-9]+$ && "$height" =~ ^[0-9]+$ ]]; then
        if [[ "$id" == feed_card ]]; then x=$((width / 2)); y=$((height * 40 / 100));
        elif [[ "$id" == detail_play ]]; then x=$((width * 29 / 100)); y=$((height * 43 / 100));
        else x=0; y=0; fi
        if (( x > 0 && y > 0 )); then
          echo "SMOKE: $id fallback tap $x $y" | tee -a .scratch/smoke-state.txt
          adb shell input tap "$x" "$y"
          return 0
        fi
      fi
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
sleep 1
capture
cp .scratch/smoke-current-ui.xml .scratch/smoke-player-ui.xml || true
cp .scratch/smoke-activities.txt .scratch/smoke-player-activities.txt || true
assert_activity ru.kwmwslsls.tsuyu.PlayerActivity
sleep 5
assert_alive
assert_activity ru.kwmwslsls.tsuyu.PlayerActivity
echo 'Android smoke: MainActivity -> DetailActivity -> PlayerActivity passed.'

# Verify real decoding and playback independently of external provider availability.
fixture=/sdcard/Android/data/ru.kwmwslsls.tsuyu.v2/files/tsuyu-smoke.mp4
adb shell mkdir -p /sdcard/Android/data/ru.kwmwslsls.tsuyu.v2/files
adb push scripts/fixtures/tsuyu-smoke.mp4 "$fixture"
adb shell chmod 0644 "$fixture" || true
adb shell am force-stop ru.kwmwslsls.tsuyu.v2
adb shell am start -W -n ru.kwmwslsls.tsuyu.v2/ru.kwmwslsls.tsuyu.PlayerActivity \
  --es source_url "file://$fixture" --es source_mime video/mp4 --ez offline true
assert_activity ru.kwmwslsls.tsuyu.PlayerActivity
native_played=false
for _ in $(seq 1 18); do
  if adb logcat -d -v brief | grep -E 'PlayerActivity native (state=4 position=[1-9]|playing=true position=[1-9])' >/dev/null; then native_played=true; break; fi
  if adb logcat -d -v brief | grep -F 'PlayerActivity native playback error' >/dev/null; then break; fi
  sleep 1
done
capture
cp .scratch/smoke-current-ui.xml .scratch/smoke-native-ui.xml || true
if [[ "$native_played" != true ]]; then
  echo '::error title=Android smoke::Native fixture did not advance or finish playback'
  echo 'Native fixture did not advance or finish playback' >&2
  exit 1
fi
assert_alive
echo 'Android smoke: native MP4 playback advanced or finished.'
