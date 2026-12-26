#!/usr/bin/env bash
# Build the same geometry code on a workstation. No device or photos needed.
set -euo pipefail
cd "$(dirname "$0")/.."
tmp="$(mktemp -d)"
trap 'rm -rf -- "$tmp"' EXIT

if pkg-config --exists opencv4; then
    opencv=opencv4
else
    opencv=opencv5
fi
pkg-config --exists "$opencv" || { echo "Install the OpenCV development headers and pkg-config" >&2; exit 1; }
# Some OpenCV distributions omit the header-only graph implementation.
# Prefer the version bundled with the app if Gradle has downloaded it.
cache="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1/org.opencv/opencv"
for aar in "$cache"/4.12.0/*/opencv-4.12.0.aar; do
    if [[ -f "$aar" ]]; then
        header=opencv2/imgproc/detail/gcgraph.hpp
        mkdir -p "$tmp/$(dirname "$header")"
        unzip -p "$aar" "prefab/modules/opencv_java4/include/$header" > "$tmp/$header"
        break
    fi
done
read -r -a flags <<< "$(pkg-config --cflags --libs "$opencv")"
"${CXX:-c++}" -std=c++17 -O2 -I"$tmp" app/src/test/cpp/sphere_test.cpp "${flags[@]}" -o "$tmp/sphere-test"
"$tmp/sphere-test"
