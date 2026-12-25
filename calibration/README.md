# OrbisCam — Kit di Calibrazione & Marker Metrizzati

La calibrazione manuale è facoltativa. Il profilo C0 descrive gli scatti della lente selezionata. Zoom, messa a fuoco e ritaglio del video possono cambiare gli intrinseci effettivi.

Questa cartella è la **sorgente canonica** condivisa tra **OrbisCam** (calibrazione OpenCV direttamente sul telefono) e qualsiasi progetto TerraWalk Labs (es. `unical-walk`, pipeline COLMAP / OpenMVS).

## File inclusi nel kit A4 (300 DPI)

| Foglio | ID | Pattern | Dimensioni reali |
|---|---|---|---|
| `A4_00_charuco_9x6_25mm.pdf` | **`FOGLIO C0`** | **ChArUco `10×7`** (`9×6` angoli interni, dizionario `DICT_4X4_50`) | quadrato **`25 mm`**, marker **`19 mm`** |
| `A4_01..08_apriltag_id00..07.pdf` | **`FOGLI M00–M07`** | **AprilTag `tag36h11`** (ID `00–07`) | quadrato nero esterno **`160 mm`** (`0.160 m`) |
| `A4_orbiscam_print_kit_ALL.pdf` | Tutti (`9` pag.) | PDF unico da 9 pagine pronto per la stampa | A4 orizzontale (pag. 1) + verticale (pag. 2–9) |

## Come generarlo

```bash
python3 calibration/generate_print_kit.py
# Oppure verso un altro progetto:
python3 calibration/generate_print_kit.py --out ../unical-walk/data/calibration/print_kit_a4
```

*(Richiede `opencv-python`, `numpy`, `pillow`.)*

## Regole di stampa (fondamentale!)

1. **Stampa al 100% / Dimensioni effettive** — **NO** "Adatta alla pagina".
2. Controlla col righello la **barra da `50 mm`** in basso: se misura `48 mm` o `52 mm` la calibrazione risulterà scalata male.
3. Incolla il foglio ChArUco e gli AprilTag su un supporto **rigido e perfettamente piano** (cartoncino/foamboard, carta **opaca**, niente plastica lucida che riflette).

## Calibrazione direttamente in OrbisCam

1. Apri **OrbisCam → Calibrazione & Lenti**.
2. Tocca l'icona fotocamera in alto a destra per scegliere la lente fisica (es. `Main Wide`, `Ultrawide`, `Telephoto`).
3. Segui le **12 pose guidate** tenendo fermo il telefono: dopo ogni scatto OpenCV rileva gli angoli ChArUco (`DICT_4X4_50`) e segnala quanti ne ha trovati (ideale `>= 25/54`, minimo `6/54`).
4. Con almeno **6 scatti validi** (meglio **12/12**), premi **`Calibra (OpenCV)`**: l'app calcola `camera_matrix_K`, coefficienti di distorsione e `colmap_params`, verifica l'errore **RMS** (`< 0.8 px` ottima, `0.8–1.5 px` buona) e salva `calibration.json` per il confronto con `unical-walk/pipeline/03_calibrate_camera.py` (`schema_version: 1.1.0`).
5. Ogni registrazione video successiva incorpora automaticamente quella calibrazione dentro `session_meta.json`.
