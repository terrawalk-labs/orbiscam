# OrbisCam — Guida Completa

Per il campus segui [il giro di prova all’UniCal](UNICAL.md).

Per controllare una registrazione dal computer vedi [prove sullo Xiaomi 11T Pro e comandi di verifica](../device-profiles/xiaomi-11t-pro/README.md).

## Home

1. **Foto 360° → Scatta** — guida a pallini per ottenere un JPEG equirettangolare `2:1` con tag `GPano` XMP + GPS pronto per Google Maps *(tasto `←` in alto a sinistra per uscire in qualsiasi momento)*.
2. **Foto 360° → Visualizza** — apre foto sferiche salvate in OrbisCam o dalla galleria nel viewer interattivo, oppure unisce fotogrammi sparsi.
3. **Fotogrammetria → Registra** — camera live + video con audio (`video.mp4`) + IMU sincronizzata (`accel.csv`, `gyro.csv`, `mag.csv`, `rotation.csv`) + GPS (`gps.csv`, `track.gpx`) + checklist sul campo + EIS off consigliato.
4. **Fotogrammetria → Visualizza** mostra solo sessioni OrbisCam. Tocca una registrazione per riprodurla o esportare lo ZIP completo. Le nuove sessioni hanno `kind=orbiscam.photogrammetry` in `session_meta.json`. Le vecchie sono riconosciute dai dati della fotocamera e dai file dei sensori.
5. **Calibrazione** — rileva tutte le lenti fisiche (Ultrawide, Main, Tele, Macro, Dual-Cam), guida visiva a 12 pose con reticolo prospettico + animazione frustum e **calibrazione ChArUco OpenCV direttamente sul telefono**.

> Le **Impostazioni** restano essenziali: ogni opzione ha un pulsante **`(i)`** che spiega ON/OFF e un pulsante **`Ripristina predefiniti`**.

## Come ottenere una sfera più nitida

- **Ruota attorno alla lente.** Scegli un punto a terra e tieni la lente sopra quel punto anche quando inclini il telefono. Aspetta la conferma prima di spostarti. A distanza ravvicinata, pochi centimetri di spostamento possono interrompere una linea lungo una giunzione.
- **Scatto automatico.** In modalità normale OrbisCam confronta due scatti per punto e, sui profili compatibili, può farne un terzo. Conserva lo scatto più nitido con il suo orientamento. Il profilo generico sui telefoni con almeno 5 GiB di RAM privilegia la principale e, quando la memoria disponibile lo consente, legge gli scatti fino a 2048 px sul lato lungo. La sfera può arrivare a 6144 × 3072. Con poca memoria il profilo generico limita l’uscita a 4096 × 2048.
- **Controlla le giunzioni.** Durante gli scatti vengono preparati in memoria i punti caratteristici per l’allineamento standard. L’unione finale valuta tutte le sovrapposizioni insieme. Alla fine di una sfera completa con le impostazioni standard puoi vedere fino a quattro anteprime al primo controllo e tre al secondo dove le immagini non concordano. Seleziona le zone problematiche e tocca *Guidami*. Riporta la lente nella posizione iniziale e segui la freccia. Gli scatti aggiuntivi si sommano ai precedenti. Tocca di nuovo il comando di unione per includerli. Se il risultato ti basta, scegli *Tieni la foto* per evitare una seconda elaborazione. Le segnalazioni sono stime e possono anche dipendere da riflessi o oggetti in movimento.
- **Torcia.** Se la lente dispone del flash, tocca la torcia sotto il pulsante audio prima del primo punto. Lasciala nello stesso stato per tutta la sequenza. La luce ravvicinata può creare riflessi e ombre mobili. L’app la spegne in pausa e durante l’unione.
- **Galleria.** In *Foto 360° → Visualizza* l’album OrbisCam mostra le immagini con proiezione equirettangolare GPano. *Apri foto 360° dalla galleria* estende la ricerca alle foto autorizzate. Da Android 11 usa i metadati indicizzati dal sistema per gli altri album. Per file privi di tag o non ancora indicizzati usa *Apri un altro file*.
- **Calibrazione.** Per la fotogrammetria scegli una lente dal pulsante fotocamera e completa le pose. Puoi cambiare lente e tornare alla precedente nella stessa schermata. Ogni profilo usa solo gli scatti validi di quella lente nella sessione corrente. Mantieni la tavola piana e ferma e cambia prospettiva tra le pose. La calibrazione 16:9 non viene applicata alle sfere 4:3.

## Luce e audio

Esposizione e ISO si adattano alla scena. Per ridurre le alte luci sposta il cursore EV a sinistra. Nelle sfere puoi bloccare la lettura con **AE auto** dopo aver inquadrato una zona di luminosità media. Il cursore sblocca la lettura. Nei video puoi bloccare esposizione e bianco al REC dalle opzioni. In questo caso regola EV prima di avviare. Torcia e compensazione dipendono dalla lente. Anche durante il REC puoi cambiare torcia e microfono. Per poter riattivare il microfono, concedi il permesso prima del REC. Con permesso già concesso la traccia può iniziare silenziata. Senza permesso occorre una nuova registrazione. Gli stati iniziali e i cambi sono in session_meta.json. L'altoparlante delle sfere gestisce i segnali di guida.

## Flusso sul campo

1. **Stampa il kit A4 al 100%** (no *Adatta alla pagina*, carta opaca su supporto rigido) — dettagli e generatore in [`calibration/README.md`](../calibration/README.md):
   - 1 foglio **ChArUco `10×7`** (`9×6` angoli interni, quadrati `25 mm`, marker `4x4_50` da `19 mm`)
   - 8 fogli **AprilTag `tag36h11`** (`160 mm`, ID `00`–`07`)
2. **Puoi saltare C0.** Per le riprese normali basta il profilo del telefono. Per stimare focale e distorsione con OpenCV usa la guida a 12 pose, con almeno 6 foto valide per lente. La richiesta è 16:9 e il formato effettivo dipende dal dispositivo. Con RMS ≥ 1,5 px il profilo precedente resta intatto. Per misure metriche verifica la calibrazione su fotogrammi della stessa modalità video, con zoom, fuoco, stabilizzazione e ritaglio coerenti.
3. **Foto 360° per Google Maps:** resta fermo sul punto, ruota sul posto e **tieni fermo ~0.3 s dentro ogni pallino** (finestra `2°`) finché vibra / scatta in automatico.
4. **Video fotogrammetrico + sensori:**
   - Apri **Percorso** e scegli **Interno**, **Esterno** o **Libero**. Consulta la [procedura di rilievo](UNICAL.md). Se usi fogli indica il lato nero in mm e, se disponibile, la distanza tra i centri di M00 e M01 in m.
   - Rimani fermo due secondi a inizio e fine. Avanza lentamente e premi **Avanti** alla fine di ogni passaggio. Per i dettagli spostati lateralmente tenendo in vista anche il contesto.
   - La voce è facoltativa. Usa **Nota / misura** per distinguere una lunghezza di controllo dallo spostamento della fotocamera.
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


## Interpretare le sessioni 1.2

- Ogni sessione arriva direttamente in `data/captures/<sessione>/`. Le calibrazioni sono separate in `data/captures/.orbiscam_calib/`. Attendi la finalizzazione del video prima del trasferimento.
- `session_meta.json` distingue gli intrinseci Camera2, se disponibili, dal profilo fotografico ChArUco. I coefficienti Android richiedono la convenzione e il sistema di coordinate del sensore. Il profilo fotografico è un riferimento e non viene applicato automaticamente al video.
- `video_pts.csv` contiene i tempi di presentazione in microsecondi dei campioni video in ordine di estrazione, anche quando il codec riordina i frame. `frame_timestamps.csv` contiene i risultati Camera2 ricevuti durante la registrazione. Non unire per indice. I due conteggi possono differire. `video_start_elapsed_ns` misura la ricezione di CameraX Start. Non garantisce una sincronizzazione al millisecondo.
- Solo con `camera_clock=elapsed_realtime` i tempi del sensore fotografico sono confrontabili direttamente con quelli IMU. Per stimare lo scarto residuo registra un movimento ben identificabile all’inizio e alla fine.
- I sensori disponibili aggiungono `pressure.csv` (hPa), `gyro_raw.csv`, `accel_raw.csv` e `game_rotation.csv`. La frequenza dipende dal telefono. `ois_samples.csv` compare solo se la stabilizzazione ottica è consentita e la fotocamera fornisce campioni. Verifica le modalità effettive nei risultati Camera2.
- Su gimbal richiedi EIS e OIS disattivati. Attiva il fuoco a infinito solo per soggetti lontani. In luce costante puoi bloccare esposizione e bianco dopo aver atteso la stabilizzazione dell’anteprima. In un sottopasso lascia i controlli automatici.

## Posizione delle sfere

Il GPS delle nuove foto 360° è attivo per impostazione predefinita e richiede il permesso di posizione precisa. Se abilitato, le coordinate e l’eventuale quota rimangono nella copia esportata anche con la rimozione dei dati personali. Il nord geografico è una stima dalla bussola corretta per la declinazione al centro iniziale della sfera. In assenza di un fix recente o di un orientamento affidabile i relativi campi vengono omessi. Controlla l’orientamento vicino a travi metalliche.
