#!/bin/bash
# Penerjemah langkah sederhana untuk mengamati aplikasi acuan (dipakai ref.yml).
PKG=com.auvalys.music
# tiap perintah adb diberi batas waktu supaya emulator yang macet tidak menahan seluruh uji
adb() { timeout 60 /usr/local/lib/android/sdk/platform-tools/adb "$@"; }
[ -x /usr/local/lib/android/sdk/platform-tools/adb ] || adb() { timeout 60 "$(which adb)" "$@"; }
mkdir -p shots
APK=$(ls /tmp/refapk/github/*.apk 2>/dev/null | head -1); [ -z "$APK" ] && APK=/tmp/refapk/official.apk
echo "pasang $APK" >> shots/steps.txt
adb install -r -g "$APK" >> shots/steps.txt 2>&1 || exit 1
adb shell wm size 720x1612
adb shell wm density 320
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell mkdir -p /sdcard/Music /sdcard/Pictures
for f in /tmp/refmedia/Music/*; do adb push "$f" /sdcard/Music/ >/dev/null; done
for f in /tmp/refmedia/Pictures/*; do adb push "$f" /sdcard/Pictures/ >/dev/null; done
adb shell content call --uri content://media/external/file --method scan_volume --arg external_primary >/dev/null 2>&1
{ adb emu sensor status; adb shell getprop ro.product.cpu.abilist; adb shell dumpsys package $PKG | grep -E "versionName|primaryCpuAbi"; } >> shots/steps.txt 2>&1
adb logcat -c
ui() { adb shell uiautomator dump /sdcard/tt.xml >/dev/null 2>&1; adb pull /sdcard/tt.xml /tmp/tt.xml >/dev/null 2>&1; }
xy_of() { python3 - "$1" "$2" <<'PY'
import sys, re, xml.etree.ElementTree as ET
t=sys.argv[1]; exact=t.startswith("="); last=sys.argv[2]=="last"
if exact: t=t[1:]
hit=None
try: root=ET.parse('/tmp/tt.xml').getroot()
except Exception: sys.exit(0)
for n in root.iter('node'):
    for v in (n.get('text') or '', n.get('content-desc') or ''):
        if (v==t) if exact else (t.lower() in v.lower()):
            a,b,c,d=map(int,re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]',n.get('bounds')).groups())
            hit=((a+c)//2,(b+d)//2)
            if not last: print(*hit); sys.exit(0)
if hit: print(*hit)
PY
}
n=0
while IFS= read -r line <&3 || [ -n "$line" ]; do
  line="${line%%$'\r'}"; [ -z "$line" ] && continue; case "$line" in \#*) continue;; esac
  read -r cmd rest <<< "$line"
  n=$((n+1)); echo "$(date +%T.%3N) [$n] $line" >> shots/steps.txt
  adb get-state >/dev/null 2>&1 || { echo "emulator hilang" >> shots/steps.txt; break; }
  case "$cmd" in
    launch) adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 ;;
    stop) adb shell am force-stop $PKG ;;
    sleep) sleep $rest ;;
    tap) adb shell input tap $rest ;;
    long) read -r x y ms <<< "$rest"; adb shell input swipe $x $y $x $y ${ms:-900} ;;
    swipe) adb shell input swipe $rest ;;
    text) adb shell input text "${rest// /%s}" ;;
    key) adb shell input keyevent $rest ;;
    back) adb shell input keyevent 4 ;;
    taptext|taptextlast) ui; xy=$(xy_of "$rest" "$([ $cmd = taptextlast ] && echo last || echo first)")
      if [ -n "$xy" ]; then adb shell input tap $xy; echo "   -> $xy" >> shots/steps.txt; else echo "   -> TIDAK ADA" >> shots/steps.txt; fi ;;
    shot) adb exec-out screencap -p > "shots/$rest.png"; ui; cp -f /tmp/tt.xml "shots/$rest.xml" 2>/dev/null ;;
    rec) read -r name secs <<< "$rest"; adb shell rm -f /sdcard/$name.mp4; (command timeout 200 adb shell screenrecord --time-limit $secs --bit-rate 6000000 /sdcard/$name.mp4; adb pull /sdcard/$name.mp4 shots/$name.mp4) >/dev/null 2>&1 & RECPID=$!; sleep 1 ;;
    recwait) wait $RECPID ;;
    rot) adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation $rest ;;
    acc) adb emu sensor set acceleration "${rest// /:}" >/dev/null ;;
    gyro) adb emu sensor set gyroscope "${rest// /:}" >/dev/null ;;
    emu) adb emu $rest >> shots/steps.txt 2>&1 ;;
    waittext) xy=""; for i in $(seq 1 30); do ui; xy=$(xy_of "$rest" first); [ -n "$xy" ] && break; sleep 2; done
      if [ -n "$xy" ]; then adb shell input tap $xy; echo "   -> $xy" >> shots/steps.txt; else echo "   -> TIDAK ADA" >> shots/steps.txt; fi ;;
    tapat) read -r x label <<< "$rest"; ui; xy=$(xy_of "$label" first)
      if [ -n "$xy" ]; then adb shell input tap $x ${xy#* }; echo "   -> $x ${xy#* }" >> shots/steps.txt; else echo "   -> TIDAK ADA" >> shots/steps.txt; fi ;;
    pickphoto) ui; xy=$(xy_of "uji_mendatar" first); [ -z "$xy" ] && xy=$(xy_of "Foto diambil" first); [ -z "$xy" ] && xy=$(xy_of "Photo taken" first)
      [ -z "$xy" ] && xy="$rest"; adb shell input tap $xy; echo "   -> $xy" >> shots/steps.txt ;;
    sh) adb shell $rest >> shots/steps.txt 2>&1 ;;
    *) echo "   perintah tak dikenal" >> shots/steps.txt ;;
  esac
done 3< "ci/ref/${STEPS:-explore1.txt}"
adb logcat -d -b crash > shots/crash.txt 2>/dev/null || true
