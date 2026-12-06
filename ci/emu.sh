#!/bin/bash
# Dijalankan di dalam emulator-runner. Skenario = daftar nama layar, dikirim lewat extra "nav".
mkdir -p shots
APK=app/build/outputs/apk/release/app-release.apk
adb install -r "$APK" || exit 1
adb shell wm size 720x1600
adb shell wm density 320
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb logcat -c
SCEN="${SCENARIOS:-home}"
for s in $SCEN; do
  adb shell am force-stop com.dreaming.music
  adb shell am start -W -n com.dreaming.music/.MainActivity --es nav "$s" > /dev/null
  sleep "${WAIT:-6}"
  adb exec-out screencap -p > "shots/$s.png"
done
adb logcat -d > shots/logcat_full.txt
grep -E 'AndroidRuntime|FATAL|ANR in|Process: com.dreaming.music' shots/logcat_full.txt > shots/crash.txt || true
adb shell dumpsys meminfo com.dreaming.music | head -40 > shots/meminfo.txt || true
exit 0
