<p align="center">
  <img src="docs/assets/logo.png" width="120" alt="OrbisCam logo" />
</p>

<h1 align="center">OrbisCam</h1>
<p align="center">
  App Android semplice ed essenziale per <strong>foto sferiche 360°</strong> (cattura + viewer), <strong>video fotogrammetrici</strong> con sensori/GPS/audio e <strong>calibrazione scacchiera guidata</strong>.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/License-MIT-38d39f?style=flat-square" alt="MIT License" />
  <img src="https://img.shields.io/badge/Android-8.0%2B-38bdf8?style=flat-square" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/TerraWalk%20Labs-c7513d?style=flat-square" alt="TerraWalk Labs" />
</p>

## Le 4 schermate dalla Home

1. **Scatta Foto 360°** — guida a pallini per ottenere il JPEG equirettangolare 2:1 con tag `GPano` XMP + GPS pronto per Google Maps. *(Tasto `←` in alto a sinistra per uscire in qualsiasi momento).*
2. **Visualizza Foto 360°** — apre foto sferiche salvate in OrbisCam o dalla galleria nel viewer interattivo, oppure unisce fotogrammi sparsi.
3. **Registra Video + Sensori** — camera live + **video + audio** (`video.mp4`) + IMU sincronizzata (`accel.csv`, `gyro.csv`, `mag.csv`, `rotation.csv`) + GPS (`gps.csv`, `track.gpx`) + **checklist sul campo** + EIS off consigliato.
4. **Calibrazione & Lenti** — rileva tutte le lenti del telefono (Ultrawide, Main, Tele, Macro, Dual-Cam) con **guida visiva 3D** a 12 pose per la scacchiera e scatto diretto in cartella dedicata.

> Le **Impostazioni** sono pulite (nessun sottotitolo invadente): ogni opzione ha un pulsante **`(i)`** che spiega cosa cambia con ON/OFF e un pulsante **`Ripristina predefiniti`**.

## Processo ordinato sul campo

1. **Stampa il kit A4 al 100%** (no *Adatta alla pagina*) da [`unical-walk/data/calibration/print_kit_a4/A4_unical_print_kit_ALL.pdf`](https://github.com/terrawalk-labs/unical-walk/tree/main/data/calibration/print_kit_a4):
   - 1 foglio **ChArUco `10×7`** (`9×6` angoli interni, quadrati `25 mm`, marker `4x4_50` da `19 mm`)
   - 8 fogli **AprilTag `tag36h11`** (`160 mm`, ID `00`–`07`)
2. **Calibra una sola volta** per lente con **Calibrazione & Lenti** (viewfinder full-screen con reticoli prospettici dedicati + guida animata telefono/frustum).
3. **Foto 360° per Google Maps:** resta fermo sul punto, ruota sul posto e **tieni fermo ~0.3 s dentro ogni pallino** (finestra 2°) finché vibra / scatta in automatico.
4. **Video fotogrammetrico + sensori:**
   - Spunta la checklist sul campo (AprilTag fissati in piano, EIS OFF, audio ON).
   - **Resta fermo 2 s all'inizio e 2 s alla fine** del clip.
   - Cammina piano (**~1 m/s**), inquadra i marker e **dì a voce distanze/altezze** (es. *"tra ID 00 e ID 01 ci sono 4.2 metri"*).
5. **Scarica su PC** via ADB:
   ```bash
   adb pull /sdcard/Android/data/theclumsypirate.com.photosphere.github.debug/files/orbiscam_sessions/ data/captures/
   ```

## Build & Installazione

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew assembleDebug -PonlyAbi=arm64-v8a
adb install -r app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
```

### Controllo remoto ADB / LLM

```bash
adb shell am broadcast -a labs.terrawalk.orbiscam.CMD --es cmd status
adb shell am broadcast -a labs.terrawalk.orbiscam.CMD --es cmd list_lenses
adb shell am broadcast -a labs.terrawalk.orbiscam.CMD --es cmd open_photogrammetry
adb shell am broadcast -a labs.terrawalk.orbiscam.CMD --es cmd open_calibration
```

## Licenze & Crediti

Distribuita sotto **MIT License** (zero codice GPL-3.0) sulla base di [`theclumsypirate/photosphere-android`](https://github.com/theclumsypirate/photosphere-android) (MIT) e riferimenti MIT [`A3DV/VIRec`](https://github.com/A3DV/VIRec). Vedi [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).
