#!/bin/bash
# Dijalankan di dalam emulator-runner. Skenario = daftar nama layar, dikirim lewat extra "nav".
mkdir -p shots
APK=app/build/outputs/apk/release/app-release.apk
adb install -r "$APK" || exit 1
adb shell wm size 720x1600
adb shell wm density 320
# konfirmasi "Viewing full screen" (muncul sekali per aplikasi saat layar penuh) disetujui dulu supaya tidak menutupi layar uji
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
if [ -z "$NOGRANT" ]; then
  adb shell pm grant com.dreaming.music android.permission.READ_MEDIA_AUDIO
  adb shell pm grant com.dreaming.music android.permission.POST_NOTIFICATIONS
fi
# contoh file audio untuk uji pemindai perangkat
python3 - <<'PY'
import wave, struct, math, os
os.makedirs('/tmp/aud', exist_ok=True)
for name, f in [('Lagu Uji Satu', 330), ('Lagu Uji Dua', 440), ('Lagu Uji Tiga', 550)]:
    w = wave.open('/tmp/aud/%s.wav' % name, 'wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(16000)
    n = 16000 * 40
    w.writeframes(b''.join(struct.pack('<h', int(6000 * math.sin(2 * math.pi * f * i / 16000))) for i in range(n)))
    w.close()
PY
adb shell mkdir -p /sdcard/Music
for f in /tmp/aud/*.wav; do adb push "$f" /sdcard/Music/ > /dev/null; done
adb shell content call --uri content://media/external/file --method scan_volume --arg external_primary > /dev/null 2>&1
for f in /sdcard/Music/*.wav; do adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$f" > /dev/null 2>&1; done
sleep 3
adb logcat -c
(adb logcat -v threadtime > shots/logcat_live.txt 2>&1 &)
SCEN="${SCENARIOS:-home}"
for s in $SCEN; do
  echo "$(date +%T.%N) mulai $s state=$(adb get-state 2>&1)" >> shots/steps.txt
  case "$s" in
    rec_*)
      # rekam video dengan animasi sistem menyala (Compose mengikuti skala animator)
      adb shell settings put global animator_duration_scale 1
      adb shell settings put global window_animation_scale 1
      adb shell settings put global transition_animation_scale 1
      adb shell am force-stop com.dreaming.music
      nav="${s#rec_}"; navk="$nav"; XT=""
      # akhiran "b" (mis. rec_islnotchrecb) = rekam perilaku lama: perbaikan animasi-pindah-jendela dimatikan
      case "$nav" in *recb) XT="--ez nomove false"; nav="${nav%b}"; navk="$nav" ;; esac
      case "$nav" in isl*rec) navk="${nav%rec}" ;; esac
      case "$nav" in islnotchcloserec|islleaverec|islclosenrec) navk=islnotch ;; esac
      case "$nav" in
        isl*) adb shell appops set com.dreaming.music SYSTEM_ALERT_WINDOW allow ;;
      esac
      case "$nav" in
        islnotchrec|islaxrec|islaxnotch|islgreetnrec|islnotchcloserec|islleaverec) adb shell settings put secure enabled_accessibility_services com.dreaming.music/com.dreaming.music.IslandA11y; adb shell settings put secure accessibility_enabled 1 ;;
      esac
      adb shell rm -f /sdcard/rec.mp4
      (adb shell screenrecord --time-limit "${RECSEC:-14}" --bit-rate 6000000 /sdcard/rec.mp4 &) 
      sleep 1
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav "$navk" $XT > /dev/null
      case "$nav" in
        islrec) sleep 5; adb shell input tap 360 195; sleep 3; adb shell input tap 360 120; sleep 2 ;;
        islnotchrec|islaxrec) sleep 5; adb shell input tap 360 50; sleep 3; adb shell input tap 360 40; sleep 2 ;;
        islnotchcloserec) sleep 5; adb shell input tap 360 50; sleep 4; adb shell input tap 360 1100; sleep 2 ;;
        islleaverec) sleep 5; adb shell input tap 360 50; sleep 3; adb shell am start -n com.dreaming.music/.MainActivity > /dev/null; sleep 2 ;;
      esac
      sleep "${RECSEC:-14}"; sleep 3
      adb pull /sdcard/rec.mp4 "shots/$s.mp4" > /dev/null 2>&1
      adb shell settings put global animator_duration_scale 0
      adb shell settings put global window_animation_scale 0
      adb shell settings put global transition_animation_scale 0
      continue ;;
  esac
  case "$s" in
    postflowpick)
      # alur Pilih lagu: centang lagu, "Pilih 5 pertama", Lanjut → editor
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav postpick > /dev/null
      sleep "${WAIT:-6}"
      adb shell input tap 662 361; sleep 1; adb shell input tap 662 633; sleep 1
      timeout 40 adb exec-out screencap -p > "shots/${s}_1centang.png"
      adb shell input tap 570 247; sleep 1
      timeout 40 adb exec-out screencap -p > "shots/${s}_2lima.png"
      adb shell input tap 662 905; sleep 1
      timeout 40 adb exec-out screencap -p > "shots/${s}_3penuh.png"
      adb shell input tap 360 1428; sleep 6
      timeout 40 adb exec-out screencap -p > "shots/${s}_4editor.png"
      adb shell input tap 50 147; sleep 3
      timeout 40 adb exec-out screencap -p > "shots/${s}_5kembali.png"
      continue ;;
    postflowtext)
      # tab Teks: tambah teks lewat dialog, geser, skala/putar lewat gagang, lepas pilihan, ubah teks
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav post5 > /dev/null
      sleep "${WAIT:-6}"
      adb shell input tap 178 1100; sleep 2
      adb shell input text "Hello"; sleep 1
      timeout 40 adb exec-out screencap -p > "shots/${s}_1dialog.png"
      adb shell input tap 536 650; sleep 2
      timeout 40 adb exec-out screencap -p > "shots/${s}_2tambah.png"
      adb shell input swipe 360 518 300 400 500; sleep 1
      timeout 40 adb exec-out screencap -p > "shots/${s}_3geser.png"
      adb shell input swipe 356 429 480 520 600; sleep 1
      timeout 40 adb exec-out screencap -p > "shots/${s}_4skala.png"
      adb shell input tap 215 740; sleep 1
      timeout 40 adb exec-out screencap -p > "shots/${s}_5lepas.png"
      adb shell input tap 300 400; sleep 1
      adb shell input tap 300 400; sleep 2
      timeout 40 adb exec-out screencap -p > "shots/${s}_6ubah.png"
      continue ;;
  esac
  case "$s" in
    ambkg|nightkg)
      # layar kunci: layar ambient/malam harus tetap tampil setelah layar dimatikan lalu dinyalakan; X membuka layar kunci
      adb shell am force-stop com.dreaming.music
      adb shell locksettings set-pin 1234 > "shots/kg_$s.txt" 2>&1
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav "$s" > /dev/null
      sleep 7
      kgdump() { adb shell dumpsys window | grep -E "isKeyguardShowing|mOccluded|keyguardOccluded|mCurrentFocus|mFocusedApp|mShowingDream|KeyguardController|showing=" > "shots/kg_${s}_$1.txt" 2>&1; adb shell dumpsys power | grep -E "mWakefulness=|Display Power|mScreenBrightnessSetting|brightness" >> "shots/kg_${s}_$1.txt" 2>&1; adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity|ResumedActivity" >> "shots/kg_${s}_$1.txt" 2>&1; }
      timeout 40 adb exec-out screencap -p > "shots/${s}_1awal.png"; kgdump 1awal
      adb shell input keyevent 223; sleep 4
      kgdump 2mati
      adb shell input keyevent 224; sleep 5
      timeout 40 adb exec-out screencap -p > "shots/${s}_3bangun.png"; kgdump 3bangun
      # mati-hidup lagi lewat tombol daya (KEYCODE_POWER) dua kali
      adb shell input keyevent 26; sleep 3; adb shell input keyevent 26; sleep 5
      timeout 40 adb exec-out screencap -p > "shots/${s}_4daya.png"; kgdump 4daya
      # tap X (kiri atas; layar malam: ketuk dulu supaya tombol muncul)
      adb shell input tap 360 800; sleep 1
      adb shell input tap 72 159; sleep 4
      timeout 40 adb exec-out screencap -p > "shots/${s}_5setelahX.png"; kgdump 5setelahX
      adb shell locksettings clear --old 1234 >> "shots/kg_$s.txt" 2>&1
      continue ;;
    ambrot)
      # rotasi sensor sungguhan (konsol emulator): layar ambient harus ikut berputar tanpa dibuat ulang
      adb shell am force-stop com.dreaming.music
      adb shell settings put system accelerometer_rotation 1
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav ambrotnav > /dev/null
      sleep 6
      timeout 40 adb exec-out screencap -p > "shots/${s}_1port.png"
      adb emu rotate > "shots/rot_$s.txt" 2>&1; sleep 4
      timeout 40 adb exec-out screencap -p > "shots/${s}_2land.png"
      adb emu rotate >> "shots/rot_$s.txt" 2>&1; sleep 4
      timeout 40 adb exec-out screencap -p > "shots/${s}_3rot2.png"
      adb emu rotate >> "shots/rot_$s.txt" 2>&1; sleep 4
      timeout 40 adb exec-out screencap -p > "shots/${s}_4rot3.png"
      continue ;;
  esac
  echo "$(date +%T.%N) force-stop" >> shots/steps.txt
  adb shell am force-stop com.dreaming.music
  echo "$(date +%T.%N) after force-stop state=$(adb get-state 2>&1)" >> shots/steps.txt
  nav="$s"; [ "$s" = "notif" ] && nav="play"
  case "$s" in
    isl*) adb shell appops set com.dreaming.music SYSTEM_ALERT_WINDOW allow ;;
  esac
  XT2=""
  case "$s" in
    islsplopen) nav="isl"; XT2="--ez forcesplit true" ;;
    islopen) nav="isl" ;;
    islnotchopen|islax|islaxopen) nav="islnotch" ;;
    isllyropen|isllyrfull) nav="isllyr" ;;
    isl0line|isl0full) nav="islc0" ;;
    isl0info) nav="islc0n" ;;
    isl1line|isl1full) nav="islc1" ;;
    isl1info) nav="islc1n" ;;
  esac
  case "$s" in
    islax|islaxopen|isllyr|isllyropen|isllyrfull|isl1line|isl1full|isl1info)
      adb shell settings put secure enabled_accessibility_services com.dreaming.music/com.dreaming.music.IslandA11y
      adb shell settings put secure accessibility_enabled 1 ;;
  esac
  case "$s" in postexport*) adb shell "rm -rf /sdcard/Pictures/Dreaming*Music" ;; esac
  adb shell am start -W -n com.dreaming.music/.MainActivity --es nav "$nav" $XT2 > /dev/null
  echo "$(date +%T.%N) after start state=$(adb get-state 2>&1)" >> shots/steps.txt
  sleep "${WAIT:-6}"
  echo "$(date +%T.%N) after wait state=$(adb get-state 2>&1)" >> shots/steps.txt
  if [ "$s" = "notif" ]; then
    adb shell cmd statusbar expand-notifications; sleep 3
  fi
  # bukti jendela island (frame & bendera) sebelum dan sesudah kartu dibuka
  case "$s" in isl*) adb shell dumpsys window windows | grep -A28 "DreamingIsland" > "shots/win_${s}_sebelum.txt" 2>&1 ;; esac
  case "$s" in
    islopen|islsplopen) adb shell input tap 360 195; sleep 3 ;;
    islnotchopen|islaxopen|isllyropen) adb shell input tap 360 50; sleep 3 ;;
    isllyrfull) adb shell input tap 360 50; sleep 2; adb shell input tap 626 375; sleep 3 ;;
    isl0line) adb shell input tap 360 195; sleep 3 ;;
    isl0full|isl0info) adb shell input tap 360 195; sleep 3; adb shell input tap 628 512; sleep 3 ;;
    isl1line) adb shell input tap 360 50; sleep 3 ;;
    isl1full|isl1info) adb shell input tap 360 50; sleep 3; adb shell input tap 626 375; sleep 3 ;;
  esac
  case "$s" in isl*) adb shell dumpsys window windows | grep -A28 "DreamingIsland" > "shots/win_${s}_sesudah.txt" 2>&1 ;; esac
  timeout 40 adb exec-out screencap -p > "shots/$s.png"
  # dump hierarki aksesibilitas (batas semua teks, dalam piksel layar) untuk perbandingan posisi teks vs web
  timeout 40 adb shell uiautomator dump /sdcard/ui_$s.xml > shots/ui_dump_log_$s.txt 2>&1
  timeout 30 adb pull /sdcard/ui_$s.xml "shots/$s.xml" > /dev/null 2>&1
  if [ ! -s "shots/$s.png" ]; then
    echo "layar $s: screencap kosong (macet?) state=$(adb get-state 2>&1)" >> shots/hang.txt
    ls -la /tmp/android-runner/ >> shots/hang.txt 2>&1
    mkdir -p shots/crashdb; cp -r /tmp/android-runner/emu-crash-*.db shots/crashdb/ 2>/dev/null; cp /tmp/android-runner/netsimd/* shots/crashdb/ 2>/dev/null; ls /tmp/*.log /tmp/android-unknown 2>/dev/null >> shots/hang.txt
    timeout 30 adb shell "kill -3 \$(pidof com.dreaming.music)" >> shots/hang.txt 2>&1
    sleep 3
    timeout 40 adb logcat -d -t 600 > "shots/hang_$s.txt" 2>&1
    timeout 20 adb shell top -n 1 -b >> shots/hang.txt 2>&1
    timeout 20 adb shell dumpsys activity processes | grep -i -E "anr|not responding" >> shots/hang.txt 2>&1
  fi
  case "$s" in postexport*) timeout 60 adb pull "/sdcard/Pictures/Dreaming Music" "shots/export_$s" > shots/export_log_$s.txt 2>&1 ;; esac
  [ "$s" = "notif" ] && adb shell cmd statusbar collapse
done
timeout 60 adb logcat -d > shots/logcat_full.txt
grep -E 'AndroidRuntime|FATAL|ANR in|Process: com.dreaming.music' shots/logcat_full.txt > shots/crash.txt || true
adb shell dumpsys meminfo com.dreaming.music | head -40 > shots/meminfo.txt || true
exit 0
