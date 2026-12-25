<p align="center">
  <img src="docs/assets/logo.png" width="128" alt="OrbisCam logo" />
</p>

<h1 align="center">OrbisCam</h1>
<p align="center">
  Android app for guided <strong>360° Photo Spheres</strong> (capture + viewer), multi-lens photogrammetry logging, and one-time checkerboard calibration.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/License-MIT-38d39f?style=flat-square" alt="MIT License" />
  <img src="https://img.shields.io/badge/Android-8.0%2B-38bdf8?style=flat-square" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Part%20of-TerraWalk%20Labs-c7513d?style=flat-square" alt="TerraWalk Labs" />
</p>

## What it does

- **360° Photo Sphere (Capture + Viewer):** guided dot-by-dot capture, local OpenCV stitching, built-in interactive panorama viewer, and privacy-clean `GPano` XMP + GPS JPEG export for Google Maps.
- **Photogrammetry & Sensors:** auto-detects every camera on your phone (ultrawide, main, telephoto, macro, front + concurrent dual-cam if supported), toggles EIS off, and records monotonic-clock `accel.csv`, `gyro.csv`, `mag.csv`, `rotation.csv`, `gps.csv`, `track.gpx`, and timestamped measurement markers.
- **One-Time Calibration & ADB/LLM Control:** 12-pose checkerboard checklist per lens + `adb shell am broadcast` intents (`list_lenses`, `open_photogrammetry`, `open_calibration`).

## Quick Start

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew assembleDebug -PonlyAbi=arm64-v8a
adb install -r app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
```

### Remote ADB commands

```bash
adb shell am broadcast -a labs.terrawalk.orbiscam.CMD --es cmd list_lenses
adb shell am broadcast -a labs.terrawalk.orbiscam.CMD --es cmd open_photogrammetry
adb shell am broadcast -a labs.terrawalk.orbiscam.CMD --es cmd open_calibration
```

## Companion Project

Works directly with **[UniCal Walk](https://github.com/terrawalk-labs/unical-walk)** (`pipeline/01_audit_dataset.py` → `10_google_maps_360.py`).

## Credits & Licenses

Built under **MIT License** on top of [`theclumsypirate/photosphere-android`](https://github.com/theclumsypirate/photosphere-android) (MIT) and inspired by [`A3DV/VIRec`](https://github.com/A3DV/VIRec) (MIT). Zero GPL-3.0 code included — see [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).
