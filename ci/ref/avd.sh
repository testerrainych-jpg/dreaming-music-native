#!/bin/bash
# Meniru HP tanpa giroskop (hanya akselerometer) bila argumen pertama "no".
[ "$1" = "no" ] || exit 0
for f in $(find "$HOME" -name config.ini -path "*.avd/*" 2>/dev/null); do
  printf 'hw.gyroscope=no\nhw.sensors.magnetic_field=no\nhw.sensors.orientation=no\nhw.sensors.magnetic_field_uncalibrated=no\nhw.sensors.gyroscope_uncalibrated=no\n' >> "$f"
  echo "sensor dimatikan di $f"
done
