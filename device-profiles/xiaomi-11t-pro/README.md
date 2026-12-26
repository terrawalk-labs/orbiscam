# Xiaomi 11T Pro · 2107113SG

Prova con Android 14 e OrbisCam 1.0.0, fotocamera principale, profilo SfM, telefono fermo. Camera2 riporta focale 5,96 mm, EIS e OIS disattivati e clock elapsed_realtime. I dati di fabbrica sono disponibili. Non ho eseguito una calibrazione ChArUco.

| Misura | Primo video | Secondo video |
|---|---:|---:|
| MP4 3840 × 2160, 30 fps | 11,557 s | 18,917 s |
| Fotogrammi codificati | 347 | 568 |
| Risultati Camera2 | 350 | 574 |
| Accelerometro e giroscopio grezzi | 409,6 Hz | 409,6 Hz |
| Intervallo massimo su IMU grezza | 2,44 ms | 2,44 ms |
| Accelerometro e giroscopio calibrati | ~102 Hz | ~102 Hz |
| Magnetometro | 100 Hz | 100 Hz |
| Pressione | 20 Hz | 20 Hz |
| Rotation e Game Rotation | ~102 Hz | ~102 Hz |
| Punti GPS | 1 | 1 |

Entrambi i file si decodificano integralmente, audio compreso. Tutti i 915 timestamp di presentazione in `video_pts.csv` corrispondono all’MP4 entro 1 µs. Per estrarre un fotogramma usa questa timeline. I callback in `frame_timestamps.csv` sono più numerosi, con un intervallo di 66,61 ms nel primo video. Non accoppiare le righe per indice.

Ciascun flusso di rotazione ha avuto un intervallo di circa 25,6 ms per prova. Nessun buco analogo nei due flussi grezzi. La corrispondenza dei PTS verifica l’esportazione del video. Per misurare lo scarto fisico video–IMU serve una sequenza in movimento con riferimenti visivi. Per valutare traccia GPS, deriva della quota e surriscaldamento serve una camminata più lunga all’aperto.

## Come ripetere il controllo

Dalla radice del progetto, con Python 3 e FFmpeg installati, passa al programma le cartelle delle singole registrazioni.

```bash
python3 scripts/check_session.py /percorso/sessione1 /percorso/sessione2
ffmpeg -v error -xerror -i /percorso/sessione1/video.mp4 -f null -
```

Il primo comando controlla tempi e valori numerici dei flussi presenti. Guarda anche frequenze, numero di campioni e intervalli massimi. Un sensore opzionale assente o un GPS con un solo punto non fanno fallire il controllo. Il secondo comando decodifica l’intero video senza produrre un altro file.
