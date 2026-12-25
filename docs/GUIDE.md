# OrbisCam — Guida Completa

## Le 4 schermate dalla Home

1. **Scatta Foto 360°** — guida a pallini per ottenere un JPEG equirettangolare `2:1` con tag `GPano` XMP + GPS pronto per Google Maps *(tasto `←` in alto a sinistra per uscire in qualsiasi momento)*.
2. **Visualizza Foto 360°** — apre foto sferiche salvate in OrbisCam o dalla galleria nel viewer interattivo, oppure unisce fotogrammi sparsi.
3. **Registra Video + Sensori** — camera live + video con audio (`video.mp4`) + IMU sincronizzata (`accel.csv`, `gyro.csv`, `mag.csv`, `rotation.csv`) + GPS (`gps.csv`, `track.gpx`) + checklist sul campo + EIS off consigliato.
4. **Calibrazione & Lenti** — rileva tutte le lenti fisiche (Ultrawide, Main, Tele, Macro, Dual-Cam), guida visiva a 12 pose con reticolo prospettico + animazione frustum e **calibrazione ChArUco OpenCV direttamente sul telefono**.

> Le **Impostazioni** restano essenziali: ogni opzione ha un pulsante **`(i)`** che spiega ON/OFF e un pulsante **`Ripristina predefiniti`**.

## Flusso sul campo

1. **Stampa il kit A4 al 100%** (no *Adatta alla pagina*, carta opaca su supporto rigido) — dettagli e generatore in [`calibration/README.md`](../calibration/README.md):
   - 1 foglio **ChArUco `10×7`** (`9×6` angoli interni, quadrati `25 mm`, marker `4x4_50` da `19 mm`)
   - 8 fogli **AprilTag `tag36h11`** (`160 mm`, ID `00`–`07`)
2. **Calibra una sola volta per lente** in **Calibrazione & Lenti**: seleziona la lente fisica reale (Main/Ultrawide/Tele), scatta le 12 pose (OpenCV verifica subito quanti angoli ChArUco rileva) e premi **`Calibra lente (OpenCV)`**. Controlla l'errore **RMS** (`< 0.8 px` ottima, `0.8–1.5 px` buona). Il file `calibration.json` è compatibile con COLMAP e `unical-walk/pipeline/03_calibrate_camera.py` e viene allegato automaticamente al `session_meta.json` di ogni registrazione.
3. **Foto 360° per Google Maps:** resta fermo sul punto, ruota sul posto e **tieni fermo ~0.3 s dentro ogni pallino** (finestra `2°`) finché vibra / scatta in automatico.
4. **Video fotogrammetrico + sensori:**
   - Spunta la checklist sul campo (AprilTag fissati in piano, EIS OFF, audio ON).
   - **Resta fermo 2 s all'inizio e 2 s alla fine** del clip.
   - Cammina piano (**~1 m/s**), inquadra i marker e **dì a voce distanze/altezze** (es. *"tra ID 00 e ID 01 ci sono 4.2 metri"*).
5. **Scarica sessioni e calibrazioni su PC** via ADB:
   ```bash
   ./scripts/pull_sessions.sh ../unical-walk/data/captures
   ```

## Build, Installazione & Release APK

Gli APK aggiornati vengono pubblicati automaticamente su [GitHub Releases](https://github.com/terrawalk-labs/orbiscam/releases/latest) tramite **semantic-release** a ogni push su `main`.

Per compilare e installare subito in locale via USB:

```bash
chmod +x scripts/install_phone.sh scripts/pull_sessions.sh
./scripts/install_phone.sh --launch      # Build arm64 + adb install -r + avvio app
./scripts/install_phone.sh --all         # Installa su tutti i telefoni collegati
./scripts/install_phone.sh --skip-build  # Reinstalla l'ultimo APK già compilato
./scripts/install_phone.sh --release     # Build/install release (se firmata)
```

## Controllo remoto ADB / LLM

```bash
adb shell am broadcast -a labs.terrawalk.orbiscam.CMD --es cmd status
adb shell am broadcast -a labs.terrawalk.orbiscam.CMD --es cmd list_lenses
adb shell am broadcast -a labs.terrawalk.orbiscam.CMD --es cmd open_photogrammetry
adb shell am broadcast -a labs.terrawalk.orbiscam.CMD --es cmd open_calibration
```
