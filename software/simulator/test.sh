#!/bin/sh
# Testy rdzenia. Uzycie: test.sh KATALOG_ROBOCZY (musi zawierac route.bmr i maps/)
set -e; W=$1; cd "$(dirname "$0")"; rm -rf "$W/card" "$W/screenshots"; mkdir -p "$W/card"; cp -r "$W/maps" "$W/card/"
timeout 60 ./wattever-sim "$W/card" --trasa "$W/route.bmr" --test "$W/screenshots"
