#!/bin/bash
# Uji aturan Firestore (firebase/firestore.rules) langsung ke emulator: pemilik boleh, orang lain/tanpa login ditolak.
A=http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts
F="http://127.0.0.1:8080/v1/projects/demo-dreaming/databases/(default)/documents"
OUT=shots/rules_result.txt
mkdir -p shots; : > $OUT
P=0; X=0
signup() { curl -s -X POST "$A:signUp?key=fake" -H 'Content-Type: application/json' -d "{\"email\":\"$1@users.dreamingmusic.app\",\"password\":\"secret123\",\"returnSecureToken\":true}"; }
jf() { python3 -c "import sys,json;print(json.load(sys.stdin)['$1'])"; }
RA=$(signup rule.a); RB=$(signup rule.b)
TA=$(echo "$RA" | jf idToken); UA=$(echo "$RA" | jf localId)
TB=$(echo "$RB" | jf idToken); UB=$(echo "$RB" | jf localId)
echo "uidA=$UA uidB=$UB" >> $OUT
code() { curl -s -o /tmp/body.txt -w '%{http_code}' "$@"; }
want() { # nama kode_diharapkan kode_didapat
  if [ "$2" = "$3" ]; then P=$((P+1)); echo "PASS $1 ($3)" >> $OUT; else X=$((X+1)); echo "FAIL $1 harap=$2 dapat=$3 $(head -c 200 /tmp/body.txt)" >> $OUT; fi
}
BODY='{"fields":{"data":{"stringValue":"{\"v\":1}"},"upd":{"integerValue":"1"}}}'
want "A tulis dokumen sendiri" 200 "$(code -X PATCH "$F/users/$UA?updateMask.fieldPaths=data&updateMask.fieldPaths=upd" -H "Authorization: Bearer $TA" -H 'Content-Type: application/json' -d "$BODY")"
want "A baca dokumen sendiri" 200 "$(code "$F/users/$UA" -H "Authorization: Bearer $TA")"
want "B baca dokumen A ditolak" 403 "$(code "$F/users/$UA" -H "Authorization: Bearer $TB")"
want "B tulis dokumen A ditolak" 403 "$(code -X PATCH "$F/users/$UA?updateMask.fieldPaths=data" -H "Authorization: Bearer $TB" -H 'Content-Type: application/json' -d "$BODY")"
want "tanpa login baca ditolak" 403 "$(code "$F/users/$UA")"
want "tanpa login tulis ditolak" 403 "$(code -X PATCH "$F/users/$UA?updateMask.fieldPaths=data" -H 'Content-Type: application/json' -d "$BODY")"
want "A tulis dokumen B ditolak" 403 "$(code -X PATCH "$F/users/$UB?updateMask.fieldPaths=data" -H "Authorization: Bearer $TA" -H 'Content-Type: application/json' -d "$BODY")"
want "A tulis koleksi lain ditolak" 403 "$(code -X PATCH "$F/rahasia/x?updateMask.fieldPaths=data" -H "Authorization: Bearer $TA" -H 'Content-Type: application/json' -d "$BODY")"
want "A daftar seluruh koleksi users ditolak" 403 "$(code "$F/users" -H "Authorization: Bearer $TA")"
want "B baca dokumen sendiri yang belum ada = 404 (bukan 403)" 404 "$(code "$F/users/$UB" -H "Authorization: Bearer $TB")"

# ---------- profil publik & teman ----------
PROF='{"fields":{"nick":{"stringValue":"RuleA"},"nickL":{"stringValue":"rulea"},"h":{"stringValue":"rule.a"},"show":{"booleanValue":true},"pts":{"integerValue":"1"}}}'
PM="updateMask.fieldPaths=nick&updateMask.fieldPaths=nickL&updateMask.fieldPaths=h&updateMask.fieldPaths=show&updateMask.fieldPaths=pts"
J='Content-Type: application/json'
want "profil: A buat profil sendiri" 200 "$(code -X PATCH "$F/profiles/$UA?$PM" -H "Authorization: Bearer $TA" -H "$J" -d "$PROF")"
want "profil: B buat profil atas nama A ditolak" 403 "$(code -X PATCH "$F/profiles/$UA?$PM" -H "Authorization: Bearer $TB" -H "$J" -d "$PROF")"
want "profil: tanpa login tulis ditolak" 403 "$(code -X PATCH "$F/profiles/$UA?$PM" -H "$J" -d "$PROF")"
want "profil: bidang asing ditolak" 403 "$(code -X PATCH "$F/profiles/$UA?updateMask.fieldPaths=admin" -H "Authorization: Bearer $TA" -H "$J" -d '{"fields":{"admin":{"booleanValue":true}}}')"
LONG=$(python3 -c "print('x'*41)")
want "profil: nick 41 karakter ditolak" 403 "$(code -X PATCH "$F/profiles/$UA?updateMask.fieldPaths=nick" -H "Authorization: Bearer $TA" -H "$J" -d "{\"fields\":{\"nick\":{\"stringValue\":\"$LONG\"}}}")"
BIG=$(python3 -c "print('y'*30001)")
want "profil: foto 30001 karakter ditolak" 403 "$(code -X PATCH "$F/profiles/$UA?updateMask.fieldPaths=photo" -H "Authorization: Bearer $TA" -H "$J" -d "{\"fields\":{\"photo\":{\"stringValue\":\"$BIG\"}}}")"
OKP=$(python3 -c "print('y'*24000)")
want "profil: foto 24000 karakter diterima" 200 "$(code -X PATCH "$F/profiles/$UA?updateMask.fieldPaths=photo" -H "Authorization: Bearer $TA" -H "$J" -d "{\"fields\":{\"photo\":{\"stringValue\":\"$OKP\"}}}")"
want "profil: show bukan boolean ditolak" 403 "$(code -X PATCH "$F/profiles/$UA?updateMask.fieldPaths=show" -H "Authorization: Bearer $TA" -H "$J" -d '{"fields":{"show":{"stringValue":"ya"}}}')"
NP='{"fields":{"on":{"booleanValue":true},"seen":{"integerValue":"5"},"np":{"mapValue":{"fields":{"t":{"stringValue":"Lagu"},"a":{"stringValue":"Artis"},"pl":{"booleanValue":true}}}}}}'
PRES="updateMask.fieldPaths=on&updateMask.fieldPaths=seen&updateMask.fieldPaths=np"
want "kehadiran: A perbarui status" 200 "$(code -X PATCH "$F/profiles/$UA?$PRES" -H "Authorization: Bearer $TA" -H "$J" -d "$NP")"
want "kehadiran: B ubah status A ditolak" 403 "$(code -X PATCH "$F/profiles/$UA?$PRES" -H "Authorization: Bearer $TB" -H "$J" -d "$NP")"
want "kehadiran: B tanpa profil tidak bisa buat dokumen hanya status" 403 "$(code -X PATCH "$F/profiles/$UB?$PRES" -H "Authorization: Bearer $TB" -H "$J" -d "$NP")"
want "kehadiran: np dengan bidang asing ditolak" 403 "$(code -X PATCH "$F/profiles/$UA?updateMask.fieldPaths=np" -H "Authorization: Bearer $TA" -H "$J" -d '{"fields":{"np":{"mapValue":{"fields":{"zzz":{"stringValue":"x"}}}}}}')"
want "profil: B baca profil A" 200 "$(code "$F/profiles/$UA" -H "Authorization: Bearer $TB")"
want "profil: tanpa login baca ditolak" 403 "$(code "$F/profiles/$UA")"
Q='{"structuredQuery":{"from":[{"collectionId":"profiles"}],"where":{"compositeFilter":{"op":"AND","filters":[{"fieldFilter":{"field":{"fieldPath":"nickL"},"op":"GREATER_THAN_OR_EQUAL","value":{"stringValue":"ru"}}},{"fieldFilter":{"field":{"fieldPath":"nickL"},"op":"LESS_THAN","value":{"stringValue":"ru\uf8ff"}}}]}},"orderBy":[{"field":{"fieldPath":"nickL"}}],"limit":25}}'
want "cari: B cari awalan nick (limit 25)" 200 "$(code -X POST "$F:runQuery" -H "Authorization: Bearer $TB" -H "$J" -d "$Q")"
grep -q "$UA" /tmp/body.txt && { P=$((P+1)); echo "PASS cari: hasil memuat A" >> $OUT; } || { X=$((X+1)); echo "FAIL cari: hasil tidak memuat A" >> $OUT; }
Q26=$(echo "$Q" | sed 's/"limit":25/"limit":26/')
want "cari: limit 26 ditolak" 403 "$(code -X POST "$F:runQuery" -H "Authorization: Bearer $TB" -H "$J" -d "$Q26")"
QN=$(echo "$Q" | sed 's/,"limit":25//')
want "cari: tanpa limit ditolak" 403 "$(code -X POST "$F:runQuery" -H "Authorization: Bearer $TB" -H "$J" -d "$QN")"
want "cari: tanpa login ditolak" 403 "$(code -X POST "$F:runQuery" -H "$J" -d "$Q")"
want "batchGet: B ambil profil A" 200 "$(code -X POST "$F:batchGet" -H "Authorization: Bearer $TB" -H "$J" -d "{\"documents\":[\"projects/demo-dreaming/databases/(default)/documents/profiles/$UA\"]}")"
grep -q '"found"' /tmp/body.txt && { P=$((P+1)); echo "PASS batchGet: profil ditemukan" >> $OUT; } || { X=$((X+1)); echo "FAIL batchGet: profil tidak ditemukan" >> $OUT; }
want "profil: B hapus profil A ditolak" 403 "$(code -X DELETE "$F/profiles/$UA" -H "Authorization: Bearer $TB")"

# daftar teman (privat)
FR='{"fields":{"t":{"integerValue":"1"}}}'
want "teman: A tambah B" 200 "$(code -X PATCH "$F/users/$UA/friends/$UB?updateMask.fieldPaths=t" -H "Authorization: Bearer $TA" -H "$J" -d "$FR")"
want "teman: A baca daftar sendiri" 200 "$(code "$F/users/$UA/friends?pageSize=300" -H "Authorization: Bearer $TA")"
grep -q "$UB" /tmp/body.txt && { P=$((P+1)); echo "PASS teman: daftar memuat B" >> $OUT; } || { X=$((X+1)); echo "FAIL teman: daftar tidak memuat B" >> $OUT; }
want "teman: B baca daftar A ditolak" 403 "$(code "$F/users/$UA/friends?pageSize=300" -H "Authorization: Bearer $TB")"
want "teman: B baca satu teman A ditolak" 403 "$(code "$F/users/$UA/friends/$UB" -H "Authorization: Bearer $TB")"
want "teman: tanpa login baca ditolak" 403 "$(code "$F/users/$UA/friends?pageSize=300")"
want "teman: B tambah teman atas nama A ditolak" 403 "$(code -X PATCH "$F/users/$UA/friends/$UB?updateMask.fieldPaths=t" -H "Authorization: Bearer $TB" -H "$J" -d "$FR")"
want "teman: tambah diri sendiri ditolak" 403 "$(code -X PATCH "$F/users/$UA/friends/$UA?updateMask.fieldPaths=t" -H "Authorization: Bearer $TA" -H "$J" -d "$FR")"
want "teman: bidang asing ditolak" 403 "$(code -X PATCH "$F/users/$UA/friends/zzz?updateMask.fieldPaths=x" -H "Authorization: Bearer $TA" -H "$J" -d '{"fields":{"x":{"stringValue":"1"}}}')"
want "teman: B hapus teman A ditolak" 403 "$(code -X DELETE "$F/users/$UA/friends/$UB" -H "Authorization: Bearer $TB")"
want "teman: A hapus teman" 200 "$(code -X DELETE "$F/users/$UA/friends/$UB" -H "Authorization: Bearer $TA")"
want "dokumen users/A tetap privat bagi B" 403 "$(code "$F/users/$UA" -H "Authorization: Bearer $TB")"
# ---------- foto chat AI ----------
IMG='{"fields":{"d":{"stringValue":"AAAA"}}}'
want "aiimg: A simpan foto chat sendiri" 200 "$(code -X PATCH "$F/users/$UA/aiimg/foto1?updateMask.fieldPaths=d" -H "Authorization: Bearer $TA" -H "$J" -d "$IMG")"
want "aiimg: A baca foto sendiri" 200 "$(code "$F/users/$UA/aiimg/foto1" -H "Authorization: Bearer $TA")"
want "aiimg: B baca foto A ditolak" 403 "$(code "$F/users/$UA/aiimg/foto1" -H "Authorization: Bearer $TB")"
want "aiimg: B tulis foto di akun A ditolak" 403 "$(code -X PATCH "$F/users/$UA/aiimg/foto2?updateMask.fieldPaths=d" -H "Authorization: Bearer $TB" -H "$J" -d "$IMG")"
want "aiimg: tanpa login baca ditolak" 403 "$(code "$F/users/$UA/aiimg/foto1")"
want "aiimg: bidang asing ditolak" 403 "$(code -X PATCH "$F/users/$UA/aiimg/foto3?updateMask.fieldPaths=x" -H "Authorization: Bearer $TA" -H "$J" -d '{"fields":{"x":{"stringValue":"1"}}}')"
python3 -c "print('{\"fields\":{\"d\":{\"stringValue\":\"' + 'z'*700001 + '\"}}}')" > /tmp/huge.json
want "aiimg: foto lebih dari 700000 karakter ditolak" 403 "$(code -X PATCH "$F/users/$UA/aiimg/foto4?updateMask.fieldPaths=d" -H "Authorization: Bearer $TA" -H "$J" --data-binary @/tmp/huge.json)"
python3 -c "print('{\"fields\":{\"d\":{\"stringValue\":\"' + 'z'*600000 + '\"}}}')" > /tmp/big.json
want "aiimg: foto 600000 karakter diterima" 200 "$(code -X PATCH "$F/users/$UA/aiimg/foto6?updateMask.fieldPaths=d" -H "Authorization: Bearer $TA" -H "$J" --data-binary @/tmp/big.json)"
want "aiimg: nilai bukan string ditolak" 403 "$(code -X PATCH "$F/users/$UA/aiimg/foto5?updateMask.fieldPaths=d" -H "Authorization: Bearer $TA" -H "$J" -d '{"fields":{"d":{"integerValue":"5"}}}')"
want "aiimg: B hapus foto A ditolak" 403 "$(code -X DELETE "$F/users/$UA/aiimg/foto1" -H "Authorization: Bearer $TB")"
want "aiimg: A hapus foto sendiri" 200 "$(code -X DELETE "$F/users/$UA/aiimg/foto1" -H "Authorization: Bearer $TA")"
# dokumen progres: bidang ai & aits boleh ditulis pemilik (tetap privat)
want "ai: A simpan bidang ai di dokumen sendiri" 200 "$(code -X PATCH "$F/users/$UA?updateMask.fieldPaths=ai&updateMask.fieldPaths=aits" -H "Authorization: Bearer $TA" -H "$J" -d '{"fields":{"ai":{"stringValue":"H4sI"},"aits":{"integerValue":"5"}}}')"
want "ai: B tulis bidang ai milik A ditolak" 403 "$(code -X PATCH "$F/users/$UA?updateMask.fieldPaths=ai" -H "Authorization: Bearer $TB" -H "$J" -d '{"fields":{"ai":{"stringValue":"x"}}}')"
echo "SUMMARY pass=$P fail=$X" >> $OUT
cat $OUT
