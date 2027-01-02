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
# ketuk elemen berdasarkan teks (dump uiautomator). Awali dengan "=" untuk cocok persis.
tap_text() {
  adb shell uiautomator dump /sdcard/tt.xml > /dev/null 2>&1
  adb pull /sdcard/tt.xml /tmp/tt.xml > /dev/null 2>&1
  python3 - "$1" "$2" <<'PY' > /tmp/tt_xy.txt
import sys, re, xml.etree.ElementTree as ET
t = sys.argv[1]; exact = t.startswith("=")
last = len(sys.argv) > 2 and sys.argv[2] == "last"
if exact: t = t[1:]
hit = None
for n in ET.parse('/tmp/tt.xml').getroot().iter('node'):
    for v in (n.get('text') or '', n.get('content-desc') or ''):
        if (v == t) if exact else (t in v):
            a, b, c, d = map(int, re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', n.get('bounds')).groups())
            hit = ((a + c) // 2, (b + d) // 2)
            if not last: print(*hit); sys.exit(0)
if hit: print(*hit)
PY
  local xy; xy=$(cat /tmp/tt_xy.txt)
  if [ -n "$xy" ]; then adb shell input tap $xy; echo "tap_text '$1' -> $xy" >> shots/steps.txt; else echo "tap_text: '$1' TIDAK ADA" >> shots/steps.txt; fi
}
shot() { timeout 40 adb exec-out screencap -p > "shots/$1.png"; timeout 40 adb shell uiautomator dump /sdcard/ui_$1.xml > /dev/null 2>&1; timeout 30 adb pull /sdcard/ui_$1.xml "shots/$1.xml" > /dev/null 2>&1; }
SCEN="${SCENARIOS:-home}"
for s in $SCEN; do
  adb shell cmd statusbar collapse > /dev/null 2>&1
  echo "$(date +%T.%N) mulai $s state=$(adb get-state 2>&1)" >> shots/steps.txt
  case "$s" in
    tr_*)
      # rekam transisi (kapsul<->pemutar, lingkaran Cari<->musik, efek tekan) dengan animasi sistem menyala
      adb shell settings put global animator_duration_scale 8
      adb shell settings put global window_animation_scale 1
      adb shell settings put global transition_animation_scale 1
      adb shell am force-stop com.dreaming.music
      adb shell rm -f /sdcard/rec.mp4
      case "$s" in
        tr_search)
          adb shell am start -W -n com.dreaming.music/.MainActivity --es nav home > /dev/null; sleep 7
          (adb shell screenrecord --time-limit 30 --bit-rate 6000000 /sdcard/rec.mp4 &); sleep 1.5
          adb shell input tap 568 1050; sleep 9
          adb shell input tap 55 150; sleep 9 ;;
        tr_cap*)
          WX=""; [ "$s" != "tr_cap" ] && WX="--es warm ${s#tr_cap}"
          adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhome --es fix s45 --es today 2026-11-20 --ez data true $WX > /dev/null; sleep 7
          tap_text "=moshi moshi" last; sleep 3
          (adb shell screenrecord --time-limit 30 --bit-rate 6000000 /sdcard/rec.mp4 &); sleep 1.5
          adb shell input tap 300 1374; sleep 9
          adb shell input keyevent 4; sleep 9 ;;
        tr_nrec*)
          # diagnosa: buka pemutar gerak lambat TANPA screenrecord, ambil screencap berurutan (akhiran angka = bitmask fx)
          FX=""; [ "$s" != "tr_nrec" ] && FX="--es fx ${s#tr_nrec}"
          adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhome --es fix s45 --es today 2026-11-20 --ez data true $FX > /dev/null; sleep 7
          tap_text "=moshi moshi" last; sleep 3
          adb shell input tap 300 1374
          for i in 1 2 3 4 5 6 7 8; do timeout 40 adb exec-out screencap -p > "shots/${s}_$i.png"; sleep 0.3; done
          sleep 5; adb shell input keyevent 4
          for i in 1 2 3 4 5 6; do timeout 40 adb exec-out screencap -p > "shots/${s}_c$i.png"; sleep 0.3; done
          sleep 5 ;;
        tr_snap)
          # diagnosa: sama dengan tr_cap tetapi animator = 0 (tanpa animasi), tetap merekam layar
          adb shell settings put global animator_duration_scale 0
          adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhome --es fix s45 --es today 2026-11-20 --ez data true > /dev/null; sleep 7
          tap_text "=moshi moshi" last; sleep 3
          (adb shell screenrecord --time-limit 30 --bit-rate 6000000 /sdcard/rec.mp4 &); sleep 1.5
          adb shell input tap 300 1374; sleep 6
          adb shell input keyevent 4; sleep 6 ;;
        tr_np)
          # pemutar penuh: buka dari kapsul, sheet Daftar putar (buka/tutup), tarik turun sampai menutup, buka lagi, tarik pendek (kembali), tutup lewat Back
          adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhome --es fix s45 --es today 2026-11-20 --ez data true > /dev/null; sleep 7
          tap_text "=moshi moshi" last; sleep 3
          (adb shell screenrecord --time-limit 120 --bit-rate 6000000 /sdcard/rec.mp4 &); sleep 1.5
          adb shell input tap 300 1374; sleep 7
          adb shell input tap 275 1415; sleep 6
          adb shell input keyevent 4; sleep 5
          adb shell input swipe 360 260 360 700 2400; sleep 9
          adb shell input tap 300 1374; sleep 7
          adb shell input swipe 360 260 360 400 1500; sleep 6
          adb shell input keyevent 4; sleep 8 ;;
        tr_sheet)
          # sheet Pengaturan (naik dari bawah) lalu ditutup dengan Back
          adb shell am start -W -n com.dreaming.music/.MainActivity --es nav home > /dev/null; sleep 7
          (adb shell screenrecord --time-limit 60 --bit-rate 6000000 /sdcard/rec.mp4 &); sleep 1.5
          adb shell am start -W -n com.dreaming.music/.MainActivity --es nav settings > /dev/null; sleep 8
          adb shell input keyevent 4; sleep 8 ;;
        tr_page)
          # pindah halaman lewat navbar (Profile -> Gallery -> Playlist -> More -> Home)
          adb shell am start -W -n com.dreaming.music/.MainActivity --es nav home > /dev/null; sleep 7
          (adb shell screenrecord --time-limit 60 --bit-rate 6000000 /sdcard/rec.mp4 &); sleep 1.5
          tap_text "=Profile"; sleep 6
          tap_text "=Gallery"; sleep 6
          tap_text "=Playlist"; sleep 6
          tap_text "=Home"; sleep 6 ;;
        tr_mtab)
          # Beranda musik: buka (geser masuk), ganti tab ke Streak, kembali, geser tepi kiri menutup
          adb shell am start -W -n com.dreaming.music/.MainActivity --es nav home > /dev/null; sleep 7
          (adb shell screenrecord --time-limit 60 --bit-rate 6000000 /sdcard/rec.mp4 &); sleep 1.5
          adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhome --es fix s5 --es today 2026-11-20 --ez data true > /dev/null; sleep 9
          adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhstreak > /dev/null; sleep 8
          adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhome > /dev/null; sleep 8
          adb shell input keyevent 4; sleep 7
          adb shell input swipe 6 800 520 800 900; sleep 9 ;;
        tr_btn)
          adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhome --es fix s45 --es today 2026-11-20 --ez data true > /dev/null; sleep 7
          (adb shell screenrecord --time-limit 20 --bit-rate 6000000 /sdcard/rec.mp4 &); sleep 1.5
          adb shell input swipe 586 576 586 576 3000; sleep 2
          adb shell input swipe 246 704 246 704 3000; sleep 2 ;;
      esac
      sleep 2
      adb shell pkill -SIGINT screenrecord; sleep 4
      adb pull /sdcard/rec.mp4 "shots/$s.mp4" > /dev/null 2>&1
      adb shell settings put global animator_duration_scale 0
      adb shell settings put global window_animation_scale 0
      adb shell settings put global transition_animation_scale 0
      continue ;;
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
    mhrecover)
      # streak bolong 1 hari -> tekan "Pulihkan streak" -> streak bersambung
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhstreak --es fix gap1 --es today 2026-11-20 --ez data true > /dev/null
      sleep "${WAIT:-6}"
      shot "${s}_1sebelum"
      tap_text "=Pulihkan streak"; sleep 2
      shot "${s}_2sesudah"
      # buka lagi dari awal: streak harus tetap pulih (tersimpan)
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhstreak --es fix keep --es today 2026-11-20 > /dev/null
      sleep "${WAIT:-6}"
      shot "${s}_3ulang"
      continue ;;
    cloudflow)
      # uji alur akun & cloud ke emulator Firebase (lihat CloudTest.kt); hasil: shots/cloudtest_log.txt
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav cloudflow > /dev/null
      sleep 6; shot "${s}_0mulai"
      for i in $(seq 1 120); do grep -q "cloudtest: SUMMARY" shots/logcat_live.txt && break; sleep 5; done
      sleep 3; shot "${s}_1akhir"
      grep -E "DMTEST" shots/logcat_live.txt > shots/cloudtest_log.txt
      continue ;;
    friendsflow)
      # uji fitur Teman ke emulator Firebase (lihat FriendsTest.kt); hasil: shots/friendstest_log.txt
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav friendsflow > /dev/null
      sleep 6; shot "${s}_0mulai"
      for i in $(seq 1 150); do grep -q "friendstest: SUMMARY" shots/logcat_live.txt && break; sleep 5; done
      sleep 3; shot "${s}_1akhir"
      grep -E "DMTEST" shots/logcat_live.txt > shots/friendstest_log.txt
      continue ;;
    friendsbtn)
      # tombol tambah teman di beranda -> halaman Teman (akun lokal belum tersambung cloud)
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav home > /dev/null
      sleep "${WAIT:-6}"; shot "${s}_1beranda"
      adb shell input tap 664 570; sleep 2; shot "${s}_2teman"
      adb shell input keyevent 4; sleep 2; shot "${s}_3kembali"
      continue ;;
    friendsui)
      # tangkapan layar halaman Teman / Cari teman / Profil dengan data nyata dari emulator Firebase
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav friendsui > /dev/null
      for i in $(seq 1 100); do grep -q "friendstest: UI READY" shots/logcat_live.txt && break; sleep 5; done
      sleep 4; shot "${s}_1daftar"
      adb shell input swipe 360 1250 360 500 500; sleep 1; shot "${s}_2daftar_bawah"
      adb shell input swipe 360 500 360 1300 500; sleep 1
      tap_text "=Alfa Satu"; sleep 2; shot "${s}_3sheet"
      tap_text "=Tutup"; sleep 1
      tap_text "=Cari teman" last; sleep 4; shot "${s}_4cari"
      tap_text "=Tambah"; sleep 3; shot "${s}_5ditambah"
      adb shell input keyevent 4; sleep 2; shot "${s}_6kembali_teman"
      adb shell am start -n com.dreaming.music/.MainActivity --es nav profile > /dev/null; sleep 3; shot "${s}_7profil"
      adb shell input swipe 360 1250 360 400 500; sleep 1; shot "${s}_8profil_form"
      grep -E "DMTEST" shots/logcat_live.txt > shots/friendstest_log.txt
      continue ;;
    mhmemflow)
      # Desember: ketuk banner/chip Kenang-kenangan -> halaman rekap -> kembali
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhome --es fix s45 --es today 2026-12-22 --ez data true > /dev/null
      sleep "${WAIT:-6}"
      shot "${s}_1beranda"
      tap_text "=Kenang-kenangan"; sleep 2; shot "${s}_2rekap"
      adb shell input keyevent 4; sleep 2; shot "${s}_3back"
      continue ;;
    mhcelrepeat)
      # perayaan hanya sekali per tahun: tutup lalu buka ulang aplikasi -> tidak muncul lagi
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhcelebauto --es fix s45 --es today 2026-12-22 --ez data true > /dev/null
      sleep "${WAIT:-6}"
      shot "${s}_1perayaan"
      tap_text "Nanti saja"; sleep 2; shot "${s}_2tutup"
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhome --es fix keep --es today 2026-12-22 > /dev/null
      sleep "${WAIT:-6}"
      shot "${s}_3buka_ulang"
      continue ;;
    guardcrash)
      # crash sungguhan: aplikasi sengaja dilempar exception, lalu dibuka lagi -> Penjaga harus menampilkan sheet crash tertunda
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav guardcrash > /dev/null
      sleep 9; shot "${s}_1setelah_crash"
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav guardreal > /dev/null
      sleep "${WAIT:-8}"; shot "${s}_2sheet_tertunda"
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav guardhist > /dev/null
      sleep "${WAIT:-8}"; shot "${s}_3riwayat"
      tap_text "IllegalStateException"; sleep 2; shot "${s}_4isi_laporan"
      continue ;;
    caritap)
      # Cari: ketuk tiap ubin Jelajahi, lihat halaman turunannya, kembali
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav cari > /dev/null
      sleep "${WAIT:-8}"; shot "${s}_1beranda_cari"
      tap_text "=Suasana dan gaya musik"; sleep 2; shot "${s}_2suasana"
      adb shell input keyevent 4; sleep 2; shot "${s}_3kembali"
      tap_text "=Rilis baru"; sleep 6; shot "${s}_4rilis"
      adb shell input keyevent 4; sleep 2
      tap_text "=Yang sudah kamu dengar"; sleep 2; shot "${s}_5didengar"
      adb shell input keyevent 4; sleep 2
      adb shell input swipe 360 1100 360 500 300; sleep 1; shot "${s}_6gulir"
      adb shell input swipe 360 1100 360 500 300; sleep 1; shot "${s}_7gulir2"
      continue ;;
    themes)
      # tema terang / tanpa kaca untuk asisten, lensa, dan halaman Cari
      for th in light nogl; do
        for nv in askdemo carilensA cari; do
          adb shell am force-stop com.dreaming.music
          adb shell am start -W -n com.dreaming.music/.MainActivity --es nav $nv --es theme $th > /dev/null
          if [ "$nv" = askdemo ]; then sleep 14; else sleep "${WAIT:-8}"; fi
          shot "${s}_${th}_${nv}"
        done
      done
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav home --es theme dark > /dev/null
      sleep 3
      continue ;;
    ask)
      # asisten: halaman kosong dengan saran bergulir, lalu ketik perintah lewat papan ketik sungguhan
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav ask > /dev/null
      sleep "${WAIT:-8}"; shot "${s}_1kosong"
      sleep 3; shot "${s}_2kosong_geser"
      adb shell input tap 200 1383; sleep 2; shot "${s}_3fokus"
      adb shell input text "Lirik%sterlalu%scepat"; sleep 1; shot "${s}_4ketik"
      adb shell input keyevent 66; sleep 4; shot "${s}_5jawab"
      continue ;;
    askdemo)
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav askdemo > /dev/null
      sleep 6; shot "${s}_1"
      sleep 8; shot "${s}_2"
      sleep 8; shot "${s}_3"
      sleep 8; shot "${s}_4"
      continue ;;
    lenstouch)
      # gestur sungguhan pada bilah tab: sentuh (lensa terangkat) -> seret melewati tab -> lepas di tab tujuan
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhome > /dev/null
      sleep "${WAIT:-8}"; shot "${s}_1diam"
      adb shell input motionevent DOWN 280 1512; sleep 1; shot "${s}_2sentuh"
      for x in 300 340 380 420 440; do adb shell input motionevent MOVE $x 1512; sleep 0.08; done
      sleep 0.5; shot "${s}_3seret"
      for x in 480 540 600; do adb shell input motionevent MOVE $x 1512; sleep 0.08; done
      adb shell input motionevent UP 600 1512
      sleep 3; shot "${s}_4lepas"
      continue ;;
    loginui)
      # layar masuk/daftar lewat UI sungguhan ke emulator Firebase
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav login > /dev/null
      sleep "${WAIT:-6}"; shot "${s}_1masuk"
      tap_text "=Daftar"; sleep 1
      tap_text "=Username"; adb shell input text "Uji.UI"; sleep 1
      tap_text "=Password"; adb shell input text "rahasia123"; sleep 1
      tap_text "=Ulangi password"; adb shell input text "rahasia12"; sleep 1
      adb shell input keyevent 4; sleep 1
      tap_text "=Daftar" last; sleep 4; shot "${s}_2beda_konfirmasi"
      # ulang dari awal (aplikasi dimulai ulang agar isian formulir kosong) dengan konfirmasi benar
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav login > /dev/null
      sleep 3
      tap_text "=Daftar"; sleep 1
      tap_text "=Username"; adb shell input text "Uji.UI"; sleep 1
      tap_text "=Password"; adb shell input text "rahasia123"; sleep 1
      tap_text "=Ulangi password"; adb shell input text "rahasia123"; sleep 1
      adb shell input keyevent 4; sleep 1
      tap_text "=Daftar" last; sleep 6; shot "${s}_3daftar_ok"
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav dbgsess > /dev/null; sleep 2
      # keluar lalu masuk dengan password salah, lalu benar
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav login > /dev/null
      sleep 3
      tap_text "=Username"; adb shell input text "uji.ui"; sleep 1
      tap_text "=Password"; adb shell input text "salahsalah"; sleep 1
      adb shell input keyevent 4; sleep 1
      tap_text "=Masuk" last; sleep 4; shot "${s}_4pw_salah"
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav login > /dev/null
      sleep 3
      tap_text "=Username"; adb shell input text "uji.ui"; sleep 1
      tap_text "=Password"; adb shell input text "rahasia123"; sleep 1
      adb shell input keyevent 4; sleep 1
      tap_text "=Masuk" last; sleep 6; shot "${s}_5masuk_ok"
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav dbgsess > /dev/null; sleep 2
      continue ;;
    mhscroll)
      # halaman Streak bagian bawah (legenda, menuju tingkat, statistik, pengingat, cloud)
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhstreak --es fix s45 --es today 2026-11-20 --ez data true > /dev/null
      sleep "${WAIT:-6}"
      shot "${s}_1atas"
      adb shell input swipe 360 1250 360 450 400; sleep 1; shot "${s}_2tengah"
      adb shell input swipe 360 1250 360 450 400; sleep 1; shot "${s}_3bawah"
      adb shell input swipe 360 1250 360 450 400; sleep 1; shot "${s}_4dasar"
      continue ;;
    mhmemscroll)
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhmem --es fix s45 --es today 2026-12-22 --ez data true > /dev/null
      sleep "${WAIT:-6}"
      shot "${s}_1atas"
      adb shell input swipe 360 1250 360 450 400; sleep 1; shot "${s}_2tengah"
      adb shell input swipe 360 1250 360 450 400; sleep 1; shot "${s}_3bawah"
      adb shell input swipe 360 1250 360 450 400; sleep 1; shot "${s}_4dasar"
      continue ;;
    mhnew2)
      # cari tahu bagian mana yang menahan gulir Beranda
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhome --es fix s5 --es today 2026-11-20 --ez data true > /dev/null
      sleep "${WAIT:-6}"
      adb shell log -t DMTEST "SWIPE A tepi kiri x=15"; adb shell input swipe 15 1250 15 450 400; sleep 2
      adb shell log -t DMTEST "SWIPE B judul y=330"; adb shell input swipe 360 330 360 100 300; sleep 2
      adb shell log -t DMTEST "SWIPE C kartu mix"; adb shell input swipe 360 1000 360 400 400; sleep 2
      adb shell log -t DMTEST "SWIPE D lambat"; adb shell input swipe 360 1300 360 300 1200; sleep 2
      shot "${s}_1"
      continue ;;
    mhnew3)
      for v in 1 2 3; do
        adb shell am force-stop com.dreaming.music
        adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhome --es fix s5 --es today 2026-11-20 --ez data true > /dev/null
        sleep "${WAIT:-6}"
        if [ $v = 1 ]; then tap_text "=Sedih"; sleep 4; tap_text "=Semua"; sleep 3; fi
        if [ $v = 2 ]; then tap_text "moshi moshi"; sleep 3; fi
        if [ $v = 3 ]; then tap_text "=Sedih"; sleep 4; tap_text "=Semua"; sleep 3; tap_text "moshi moshi"; sleep 3; fi
        adb shell log -t DMTEST "SWIPE varian $v"; adb shell input swipe 360 1250 360 450 400; sleep 2
        shot "${s}_v$v"
      done
      continue ;;
    mhnew)
      # Beranda baru: chip suasana, putar lagu (mini player), gulir -> bilah bawah memadat, gulir balik -> kembali
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhome --es fix s5 --es today 2026-11-20 --ez data true > /dev/null
      sleep "${WAIT:-6}"
      shot "${s}_1atas"
      tap_text "=Sedih"; sleep 4; shot "${s}_2sedih"
      tap_text "=Semua"; sleep 3; shot "${s}_3semua"
      tap_text "moshi moshi"; sleep 4; shot "${s}_4putar"
      adb shell input swipe 360 1250 360 450 400; sleep 2; shot "${s}_5gulir1"
      adb shell input swipe 360 1250 360 450 400; sleep 2; shot "${s}_6gulir2"
      adb shell input swipe 360 1250 360 450 400; sleep 2; shot "${s}_7gulir3"
      adb shell input swipe 360 450 360 1250 400; sleep 2; shot "${s}_8naik"
      adb shell input swipe 360 500 360 1300 250; sleep 1; adb shell input swipe 360 500 360 1300 250; sleep 2; shot "${s}_9atas"
      continue ;;
    mhflow)
      # pindah-pindah tab Beranda musik <-> Streak <-> Cari <-> Leaderboard
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhome --es fix s5 --es today 2026-11-20 --ez data true > /dev/null
      sleep "${WAIT:-6}"
      shot "${s}_1beranda"
      tap_text "Streak 5 hari"; sleep 2; shot "${s}_2streak"
      adb shell input keyevent 4; sleep 2; shot "${s}_3backkesemua"
      tap_text "=Cari"; sleep 2; shot "${s}_4cari"
      tap_text "=Leaderboard"; sleep 3; shot "${s}_5lb"
      adb shell input keyevent 4; sleep 2; shot "${s}_6backdarilb"
      tap_text "=Beranda"; sleep 2; shot "${s}_7beranda"
      continue ;;
    mhplay)
      # ketuk lagu di "Terakhir diputar" -> mini player & statistik jalan
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhome --es fix s5 --es today 2026-11-20 --ez data true > /dev/null
      sleep "${WAIT:-6}"
      shot "${s}_1awal"
      adb shell input tap 100 1000; sleep 4
      shot "${s}_2putar"
      continue ;;
    mhrem)
      # notifikasi pengingat (dipicu langsung) lalu ketuk -> membuka tab Streak
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav remtest --es fix gap1 --ez data true > /dev/null
      sleep "${WAIT:-6}"
      adb shell dumpsys notification --noredact > shots/rem_dump.txt 2>&1
      grep -n -i -E "dm_streak|Streak bisa|dipulihkan" shots/rem_dump.txt | head -20 > shots/rem_grep.txt
      adb shell cmd statusbar expand-notifications; sleep 2
      shot "${s}_1shade"
      tap_text "dipulihkan"; sleep 5
      shot "${s}_2dibuka"
      adb shell cmd statusbar collapse > /dev/null 2>&1
      continue ;;
    mhalarm|mhalarm2)
      # alarm sungguhan (2 menit ke depan): mhalarm = belum mendengar -> notifikasi muncul; mhalarm2 = sudah mendengar hari ini -> TIDAK muncul
      adb shell am force-stop com.dreaming.music
      fx=none; [ "$s" = "mhalarm2" ] && fx=s1
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav remalarm --es fix $fx > /dev/null
      sleep 8
      adb shell dumpsys alarm | grep -B1 -A4 "com.dreaming.music" | head -30 > shots/${s}_alarm_awal.txt 2>&1
      adb shell input keyevent 3   # HOME: aplikasi di latar
      sleep 150
      adb shell dumpsys notification --noredact > shots/${s}_dump.txt 2>&1
      grep -n -i -E "dm_streak|Streak" shots/${s}_dump.txt | head -20 > shots/${s}_grep.txt
      adb shell cmd statusbar expand-notifications; sleep 2
      shot "${s}_shade"
      continue ;;
    mhcelaksi)
      # perayaan otomatis lalu "Lihat kenang-kenangan"
      adb shell am force-stop com.dreaming.music
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav mhcelebauto --es fix s45 --es today 2026-12-22 --ez data true > /dev/null
      sleep "${WAIT:-6}"
      shot "${s}_1perayaan"
      tap_text "Lihat kenang"; sleep 4
      shot "${s}_2kenang"
      adb shell input keyevent 4; sleep 2; shot "${s}_3back"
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
    nprot)
      # pemutar dalam lanskap: tiap layout (Klasik, Kartu Kaca sampul, Kartu Kaca foto sendiri + kemiringan)
      adb shell settings put system accelerometer_rotation 0
      adb shell settings put system user_rotation 0
      for v in "npk1 0,0" "npk2 0,0" "npk2f 0,0" "npk2f 1,0.6" "npview0 0,0"; do
        read -r nm tl <<< "$v"
        adb shell am force-stop com.dreaming.music
        adb shell settings put system user_rotation 0; sleep 1
        adb shell am start -W -n com.dreaming.music/.MainActivity --es nav "$nm" --es tilt "$tl" > /dev/null
        sleep 4
        adb shell settings put system user_rotation 1; sleep 6
        timeout 40 adb exec-out screencap -p > "shots/${s}_${nm}_${tl}.png"
      done
      adb shell settings put system user_rotation 0
      continue ;;
    nprotc)
      # lanskap + lubang kamera tiruan (emulasi "tall") di tepi: gambar pemutar harus memenuhi layar tanpa pita warna di kiri
      adb shell cmd overlay enable --user 0 com.android.internal.display.cutout.emulation.tall > "shots/cutout_$s.txt" 2>&1; sleep 3
      adb shell settings put system accelerometer_rotation 0
      for v in "npk2f 0,0" "npk2f 1,0.6" "npk2 0,0" "npk1 0,0" "home 0,0"; do
        read -r nm tl <<< "$v"
        adb shell am force-stop com.dreaming.music
        adb shell settings put system user_rotation 0; sleep 1
        adb shell am start -W -n com.dreaming.music/.MainActivity --es nav "$nm" --es tilt "$tl" > /dev/null
        sleep 4
        adb shell settings put system user_rotation 1; sleep 6
        timeout 40 adb exec-out screencap -p > "shots/${s}_${nm}_${tl}.png"
      done
      adb shell settings put system user_rotation 0
      adb shell cmd overlay disable --user 0 com.android.internal.display.cutout.emulation.tall >> "shots/cutout_$s.txt" 2>&1
      continue ;;
    npcal)
      # kalibrasi gerak 3D lanskap: kemiringan tetap, tiap arah, mode foto & sampul
      adb shell settings put system accelerometer_rotation 0
      for v in "npk2f 0,0" "npk2f 1,0" "npk2f -1,0" "npk2f 0,1" "npk2f 0,-1" "npk2 0,0" "npk2 1,0" "npk2 0,1"; do
        read -r nm tl <<< "$v"
        adb shell am force-stop com.dreaming.music
        adb shell settings put system user_rotation 0; sleep 1
        adb shell am start -W -n com.dreaming.music/.MainActivity --es nav "$nm" --es tilt "$tl" > /dev/null
        sleep 4
        adb shell settings put system user_rotation 1; sleep 7
        timeout 40 adb exec-out screencap -p > "shots/${s}_${nm}_${tl}.png"
      done
      adb shell settings put system user_rotation 0
      continue ;;
    npwide)
      # lembar "Tampilan pemutar" saat lanskap (dibuka di potret lalu diputar)
      adb shell settings put system accelerometer_rotation 0
      for v in npviews npview npviewb npview0; do
        adb shell am force-stop com.dreaming.music
        adb shell settings put system user_rotation 0; sleep 1
        adb shell am start -W -n com.dreaming.music/.MainActivity --es nav "$v" --es tilt 0,0 > /dev/null
        sleep 2
        adb shell settings put system user_rotation 1; sleep 8
        timeout 40 adb exec-out screencap -p > "shots/npwide_$v.png"
      done
      adb shell settings put system user_rotation 0
      continue ;;
    nptilta)
      # jalur akselerometer (HP tanpa giroskop): sensor virtual emulator digeser kecil -> gambar pemutar lanskap harus ikut bergerak
      adb shell settings put system accelerometer_rotation 0
      adb emu sensor set acceleration 0:6.9:6.9 > "shots/sens_$s.txt" 2>&1
      adb shell am force-stop com.dreaming.music
      adb shell settings put system user_rotation 0; sleep 1
      adb shell am start -W -n com.dreaming.music/.MainActivity --es nav npk2f --ez accel true > /dev/null
      sleep 4
      adb shell settings put system user_rotation 1; sleep 7
      timeout 40 adb exec-out screencap -p > "shots/${s}_0base.png"
      ti=1
      for a in "0.6:6.9:6.9" "-0.6:6.9:6.9" "0:7.5:6.3" "0:6.3:7.5" "0:6.9:6.9"; do
        adb emu sensor set acceleration $a >> "shots/sens_$s.txt" 2>&1; sleep 1.6
        timeout 40 adb exec-out screencap -p > "shots/${s}_${ti}.png"; ti=$((ti+1))
      done
      adb shell settings put system user_rotation 0
      continue ;;
    perfplay)
      # ukur jumlah frame yang digambar (diam + gulir) pada keadaan pemutar berbeda: tanpa lagu / jeda / diputar / pemutar penuh
      adb shell am force-stop com.dreaming.music
      : > "shots/perf_$s.txt"
      gfxsum() { adb shell dumpsys gfxinfo com.dreaming.music | grep -E "Total frames rendered|Janky frames|50th percentile|90th percentile|95th percentile|99th percentile" >> "shots/perf_$s.txt"; }
      perfstate() { # label pg st mh scroll
        adb shell am start -W -n com.dreaming.music/.MainActivity --es nav perfst --es pg "$2" --es st "$3" --ez mh "$4" > /dev/null; sleep 9
        adb shell dumpsys gfxinfo com.dreaming.music reset > /dev/null; sleep 6
        echo "=== $1 DIAM 6dtk" >> "shots/perf_$s.txt"; gfxsum
        echo "--- $1 CPU per thread (3 dtk, sampel ke-2)" >> "shots/perf_$s.txt"
        adb shell "top -H -b -n 2 -d 3 -p \$(pidof com.dreaming.music) 2>&1 | tail -n 14" >> "shots/perf_$s.txt" 2>&1
        if [ "$5" = 1 ]; then
          adb shell dumpsys gfxinfo com.dreaming.music reset > /dev/null
          for k in 1 2 3 4; do adb shell input swipe 360 1250 360 450 380; sleep .35; adb shell input swipe 360 450 360 1250 380; sleep .35; done
          echo "=== $1 GULIR" >> "shots/perf_$s.txt"; gfxsum
        fi
      }
      perfstate home_tanpa_lagu home none false 1
      perfstate home_jeda home paused false 1
      perfstate home_putar home playing false 1
      perfstate playlist_putar playlist playing false 1
      perfstate beranda_putar home playing true 1
      perfstate np_putar home np false 0
      perfstate np_jeda home npp false 0
      timeout 40 adb exec-out screencap -p > "shots/${s}_end.png"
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
    mhall) nav=mhome; XT2="--es fix s5 --es today 2026-11-20 --ez data true" ;;
    mhempty) nav=mhome; XT2="--es fix none --es today 2026-11-20" ;;
    hpanel) nav=hpanel; XT2="--es fix s45 --es today 2026-11-20 --ez data true" ;;
    hpt0) nav=hpanel; XT2="--es fix s7 --es today 2026-11-20 --ez data true" ;;
    hpt2) nav=hpanel; XT2="--es fix s120 --es today 2026-11-20 --ez data true" ;;
    hpt3) nav=hpanel; XT2="--es fix s250 --es today 2026-11-20 --ez data true" ;;
    hpt4) nav=hpanel; XT2="--es fix s320 --es today 2026-11-20 --ez data true" ;;
    hptoff) nav=hpanel; XT2="--es fix none --es today 2026-11-20" ;;
    hpfriends) nav=hpfriends; XT2="--es fix s45 --es today 2026-11-20 --ez data true" ;;
    npk2f) nav=npk2f; XT2="--es tilt 0,0" ;;
    npk2ft) nav=npk2f; XT2="--es tilt 1,0.6" ;;
    npk2fm) nav=npk2f; XT2="--es tilt -1,-0.6" ;;
    npdepthT) nav=npdepth; XT2="--es tilt 1,0.6" ;;
    npdepthM) nav=npdepth; XT2="--es tilt -1,-0.6" ;;
    npview) nav=npview; XT2="--es tilt 0,0" ;;
    npviews) nav=npviews; XT2="--es tilt 0,0" ;;
    npviewb) nav=npviewb; XT2="--es tilt 0,0" ;;
    npviewp) nav=npviewp; XT2="--es tilt 0,0" ;;
    hpanel2) nav="hpanel_s300"; XT2="--es fix s45 --es today 2026-11-20 --ez data true" ;;
    hpmusic) nav="hpmusic_s700"; XT2="--es fix s45 --es today 2026-11-20 --ez data true" ;;
    hpmusic1) nav="hpmusic1_s700"; XT2="--es fix s45 --es today 2026-11-20 --ez data true" ;;
    hpmusic2) nav="hpmusic2_s700"; XT2="--es fix s45 --es today 2026-11-20 --ez data true" ;;
    mhdec) nav=mhome; XT2="--es fix s5 --es today 2026-12-22 --ez data true" ;;
    mhs_*) nav=mhstreak; XT2="--es fix ${s#mhs_} --es today 2026-11-20 --ez data true" ;;
    mhmem) nav=mhmem; XT2="--es fix s45 --es today 2026-12-22 --ez data true" ;;
    mhmemempty) nav=mhmem; XT2="--es fix none --es today 2026-12-22" ;;
    mhnodec) nav=mhmem; XT2="--es fix s45 --es today 2026-11-20 --ez data true" ;;
    mhcel) nav=mhcelebrate; XT2="--es fix s45 --es today 2026-12-22 --ez data true" ;;
    mhcelauto) nav=mhcelebauto; XT2="--es fix s45 --es today 2026-12-22 --ez data true" ;;
    mhcelnov) nav=mhcelebauto; XT2="--es fix s45 --es today 2026-11-30 --ez data true" ;;
    heroout0) nav=heroout0 ;;
    heroout1) nav=heroout1 ;;
    heroout3) nav=heroout3 ;;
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
grep -E 'AndroidRuntime|FATAL|ANR in|Process: com.dreaming.music|Fatal signal|SIGSEGV|SIGABRT|tombstoned' shots/logcat_full.txt | grep -v 'uiautomator\|RuntimeInit uid 2000\|Using default boot image\|Leaving lock profiling\|Shutting down VM' > shots/crash.txt || true
adb shell dumpsys meminfo com.dreaming.music | head -40 > shots/meminfo.txt || true
exit 0
