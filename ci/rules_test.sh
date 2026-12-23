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
echo "SUMMARY pass=$P fail=$X" >> $OUT
cat $OUT
