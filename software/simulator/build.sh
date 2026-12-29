#!/bin/sh
# Kompiluje symulator (potrzebny tylko podman). Wynik: simulator/wattever-sim
cd "$(dirname "$0")/.." && mkdir -p simulator/obj && exec podman run --rm --security-opt label=disable -v "$PWD":/s -w /s docker.io/library/gcc:14 sh -c '
for f in core/src/*.cpp simulator/*.cpp; do o=simulator/obj/$(basename $f .cpp).o; [ $o -nt $f ] && [ -z "$(find core/src simulator \( -name "*.h" -o -name "*.inc" \) -newer $o)" ] || echo "$f $o"; done | xargs -r -P 8 -L 1 sh -c "g++ -std=gnu++17 -O2 -g -Wall -Wextra -Wno-unused-parameter -Wno-missing-field-initializers -Icore/src $CXXEXTRA -c \$0 -o \$1" && g++ -static -o simulator/wattever-sim simulator/obj/*.o'
