#!/bin/bash
# Media uji: lagu bernada sederhana bersampul (gambar bawaan aplikasi ini), berlirik .lrc, dan satu foto berkarakter.
set -e
OUT="$1"; mkdir -p "$OUT/Music" "$OUT/Pictures"
R=app/src/main/res/drawable-nodpi
i=0
for row in "Lagu Bintang|Suisei Uji|d1.jpg|330" "Hijau Abadi|Band Uji|d2.jpg|392" "Mikrofon Biru|Penyanyi Uji|d3.jpg|440" "Senyum Senja|Gadis Uji|d7.jpg|523"; do
  IFS='|' read -r title artist cover hz <<< "$row"; i=$((i+1))
  ffmpeg -v error -y -f lavfi -i "sine=frequency=$hz:duration=200" -i "$R/$cover" -map 0:a -map 1:v -c:a libmp3lame -b:a 128k -c:v mjpeg \
    -id3v2_version 3 -metadata title="$title" -metadata artist="$artist" -metadata album="Album Uji $i" -metadata:s:v title="Album cover" -metadata:s:v comment="Cover (front)" -disposition:v attached_pic "$OUT/Music/$title.mp3"
  python3 - "$OUT/Music/$title.lrc" <<'PY'
import sys
lines=["Baris pertama lirik uji","Langit biru membentang luas","Kita berjalan tanpa ragu","","Suara angin memanggil namamu","Bintang jatuh di ujung malam","Sampai pagi datang lagi"]
with open(sys.argv[1],'w') as f:
    t=2
    for s in lines*6:
        f.write("[%02d:%02d.00]%s\n"%(t//60,t%60,s)); t+=(11 if s=="" else 4)
PY
done
# foto uji: karakter (beralpha) di atas pemandangan buatan, mendatar dan tegak
python3 - "$R" "$OUT/Pictures" <<'PY'
import sys, subprocess
R,O=sys.argv[1:]
def mk(W,H,name,ch):
    bg=f"gradients=s={W}x{H}:c0=0x8ecbff:c1=0xffd9a8:x0=0:y0=0:x1=0:y1={H}:d=1"
    cw=int(ch*765/955)
    flt=(f"[0:v]drawbox=y=ih*0.72:h=ih*0.28:color=0x3f8f4a:t=fill,drawbox=x=iw*0.06:y=ih*0.45:w=iw*0.09:h=ih*0.3:color=0x7a5a48:t=fill,"
         f"drawbox=x=iw*0.8:y=ih*0.38:w=iw*0.12:h=ih*0.36:color=0x5b6f9a:t=fill[b];[1:v]scale={cw}:{ch}[c];[b][c]overlay=(W-w)/2:H-h")
    subprocess.check_call(['ffmpeg','-v','error','-y','-f','lavfi','-i',bg,'-i',R+'/d0.webp','-filter_complex',flt,'-frames:v','1','-q:v','2',O+'/'+name])
mk(1920,1080,'uji_mendatar.jpg',900)
mk(1080,1920,'uji_tegak.jpg',1200)
PY
ls -la "$OUT/Music" "$OUT/Pictures"
