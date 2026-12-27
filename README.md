<p align="center">
  <img src="docs/assets/logo.png" width="110" alt="OrbisCam logo" />
</p>

<h1 align="center">OrbisCam</h1>

<p align="center">
  App Android per <strong>foto sferiche 360°</strong> (<code>GPano</code>), <strong>video fotogrammetrici</strong> con sensori/GPS/audio e <strong>calibrazione ChArUco OpenCV</strong> on-device.
</p>

[Catalogo sensori e metadati in JSON](docs/sensors.json) · Sorgenti, unità, orologi, colonne CSV, percorsi e campi opzionali per foto 360° e fotogrammetria.

<p align="center">
  <a href="https://github.com/terrawalk-labs/orbiscam/releases/latest"><img src="https://img.shields.io/github/v/release/terrawalk-labs/orbiscam?label=APK&style=flat-square" alt="Latest APK" /></a>
  <img src="https://img.shields.io/badge/License-MIT-38d39f?style=flat-square" alt="MIT License" />
  <img src="https://img.shields.io/badge/Android-8.0%2B-38bdf8?style=flat-square" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/TerraWalk%20Labs-c7513d?style=flat-square" alt="TerraWalk Labs" />
</p>

## Quick Start

Scarica l'APK da [GitHub Releases](https://github.com/terrawalk-labs/orbiscam/releases/latest) oppure installalo subito via USB:

```bash
./scripts/install_phone.sh --launch      # Build arm64 + adb install -r + avvio
./scripts/pull_sessions.sh ../unical-walk/data/captures
```

## Documentazione

| Area | Guida |
|---|---|
| **Riprese UniCal** | [Dal primo giro alla verifica della traiettoria](docs/UNICAL.md) |
| **Guida completa & comandi** | [docs/GUIDE.md](docs/GUIDE.md) — le 4 schermate, flusso sul campo, script locali, APK e controllo remoto ADB/LLM |
| **Kit di stampa & calibrazione** | [calibration/README.md](calibration/README.md) — ChArUco `10×7`, 8 AprilTag `tag36h11` e calibrazione OpenCV |
| **Licenze di terze parti** | [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md) |

## Licenza

**MIT License** — basata su [`theclumsypirate/photosphere-android`](https://github.com/theclumsypirate/photosphere-android) (MIT) e riferimenti [`A3DV/VIRec`](https://github.com/A3DV/VIRec) (MIT).
