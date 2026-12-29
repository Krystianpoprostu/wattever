#!/bin/sh
# Symulator licznika w przegladarce: http://localhost:8090
cd "$(dirname "$0")"; [ -x wattever-sim ] || ./build.sh || exit 1
mkdir -p card/routes; [ -d card/maps ] || cp -r ../example/maps card/; cp -r ../example/maps/. card/maps/; cp ../example/demo.bmr card/routes/krakow.bmr
[ -f card/config.txt ] || echo "route=krakow.bmr" > card/config.txt
exec ./wattever-sim card --trasa ../example/demo.bmr "$@"
