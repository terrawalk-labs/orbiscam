# Come farei il primo giro all’UniCal con lo Xiaomi

Per partire sceglierei **un tratto dal 30A verso il 31C**. Mi interessano sia la facciata sia il modo in cui si arriva all’ingresso. Voglio vedere dove finisce la rampa, quale spigolo rimane visibile girando l’angolo e su quale piano sbuca il percorso. Una ripresa breve che riesco a ricostruire subito vale più di un pomeriggio di video tutti con lo stesso problema.

## Procedura ripetibile, anche senza voce

Prima del REC tocca **Percorso**. Scegli **Interno** o **Esterno** e usa **Avanti** al termine di ciascun passaggio. I sei suggerimenti restano sul video di anteprima e le conferme vengono datate nei metadati. Puoi terminare prima o usare **Libero**. L'avviso di mosso confronta velocità angolare e tempo di esposizione. Non rileva tutti gli spostamenti, le superfici mancanti o la perdita di fuoco.

### Due fogli o un metro

- Se possibile porta [M00](../calibration/print_kit_a4/A4_01_apriltag_id00.pdf) e [M01](../calibration/print_kit_a4/A4_02_apriltag_id01.pdf). Stampa senza adattamento su due A4, fissali piatti su supporti stabili consentiti e controlla che i quadrati neri abbiano lo stesso lato. Misura il lato esterno nero in **mm** (nominale 160). Inseriscilo in OrbisCam. I tag M00–M07 devono avere ID diversi e restare fissi.
- Se usi la coppia misura anche la distanza rettilinea tra i centri in **metri**. Come prova scegli due punti alla stessa altezza a qualche metro di distanza. Riprendi da vicino il primo foglio intero con contesto, poi trasla a sinistra e a destra lentamente. Ripeti sul secondo mantenendo il video continuo tra i due. I tag devono risultare leggibili in più fotogrammi. La scala viene stimata sul PC.
- Senza fogli lascia vuoti i due campi e usa due posizioni della **lente** misurate come descritto sotto. Non inserire altre note in mezzo ai due marker. Tieni il telefono fermo qualche secondo su entrambi.
- Tieni da parte una misura indipendente. Inquadra per esempio i due stipiti e salva una **Nota / misura** con gli estremi descritti e la **Lunghezza oggetto** in metri. Questa serve per controllare il modello. Se il valore ricostruito è 1,16 m e quello misurato è 1,20 m, hai 4 cm di differenza in quel punto. Ripeti il controllo lontano dalla partenza.

### Interno

1. Parti su una zona riconoscibile. Cammina lungo il perimetro con la camera obliqua verso la stanza. Supera gli angoli con piccoli archi. Fai rimanere gli stessi dettagli in almeno tre viste da posizioni diverse.
2. Attraversa la zona centrale su una traiettoria sfalsata. Gira attorno agli ostacoli. Per collegare due stanze guarda la porta da entrambi i lati durante il passaggio, conservando dettagli comuni.
3. Ripeti tratti più bassi e più alti con una parte di parete già acquisita nel quadro. Evita un giro di solo pavimento o soffitto. Torna al punto iniziale dalla direzione di partenza e fermati.

### Esterno

1. Percorri un tratto di facciata con base, aperture e un elemento riconoscibile. Fai un arco all'angolo mantenendo entrambe le pareti in vista.
2. Torna su una linea più distante o più vicina e inclina verso l'alto includendo ancora parte del primo passaggio. Conserva nel quadro un pilastro o un'insegna per disambiguare le finestre ripetute.
3. Collega i dettagli di rampe, soglie e scale al tratto generale, poi torna a un riferimento. Se devi cambiare clip ripeti alcuni metri con gli stessi riferimenti. Lo Studio elabora ciascuna sessione separatamente.

### Luce e lenti

Preferisci luce stabile e diffusa. Una posa lunga aumenta il rischio di mosso. Troppi ISO riducono i dettagli fini. Con finestre bruciate prova una piccola compensazione EV negativa e controlla le ombre. La torcia può aiutare da vicino ma crea riflessi e ombre mobili. Questi parametri aiutano la leggibilità dei dettagli, non forniscono da soli una distanza.

Mantieni la principale 1× per la sequenza continua. Se serve un'inquadratura più ampia esegui un secondo passaggio separato con la grandangolare e gli stessi riferimenti. Non serve fermare il video ad ogni angolo. Una panoramica da un solo centro è utile come contesto ma non fornisce la parallasse di una traslazione. Fronte e retro vedono normalmente scene diverse. Due posteriori sarebbero utili come stereo con campi comuni, sincronizzazione e calibrazione reciproca.

Per analizzare la sessione usa il [flusso locale UniCal Walk](https://github.com/terrawalk-labs/unical-walk/blob/main/docs/MISURE_MULTIVISTA.md). Controlla prima i tratti senza pose e i passaggi deboli. Riprendili con più luce, un riferimento stabile e una traiettoria laterale. Per approfondire consulta [COLMAP](https://colmap.github.io/tutorial.html), [AprilTag](https://github.com/AprilRobotics/apriltag) e [Android multi-camera](https://developer.android.com/media/camera/camera2/multi-camera).

## Prima di partire

- Pulisci la lente principale, carica il telefono e libera qualche GB. Gira una prova di un minuto. Moltiplica la dimensione della cartella per i minuti che prevedi di fare e tieni spazio aggiuntivo per i panorami. Nel test da 33 scatti, il solo ZIP occupava circa 110 MiB.
- Porta un metro. Misura da terra al centro della lente impugnando il telefono come lo terrai durante il giro. Segnati il valore e l’eventuale cambio di altezza. Se usi un supporto misura di nuovo.
- Scegli luce diffusa, idealmente con poca gente. Evita pioggia sulla lente, sole basso davanti alla camera e passaggi pieni di persone. Non includere conversazioni, volti o targhe se puoi evitarlo. Tieni privati i file grezzi.
- In **Fotogrammetria → Registra** consenti fotocamera e posizione precisa. Consenti il microfono se vuoi dettare misure. Attiva la posizione di Android. All’aperto aspetta un fix prima del giro utile.
- Seleziona la posteriore principale **1×**. Abilita **Disattiva EIS e OIS** e controlla che compaia **SfM**. Tieni la stessa lente e lo stesso orientamento fisico per tutta la clip. Preferisco il lato lungo orizzontale per prendere insieme facciata e terreno. Se il telefono è montato verticale fai tutto il tratto così.
- L’app prova UHD, poi FHD e HD in base alla configurazione disponibile. Nelle [prove sull’11T Pro](../device-profiles/xiaomi-11t-pro/README.md) ha registrato 3840 × 2160 a 30 fps. Controlla il primo file. Evita zoom digitale, cambi di lente e filtri.
- Lascia **Fuoco a infinito** spento per ingressi, scale, corridoi e dettagli vicini. Per i soli edifici lontani puoi provarlo e controllare che le scritte restino nitide. **Blocca esposizione e bianco al REC** solo con luce uniforme. Prima di REC aspetta che l’immagine sia stabile. Entrando sotto il ponte lascia che si adatti.
- Per uscire ora va bene **Standard**. La calibrazione C0 è facoltativa. Ripetila se hai un errore sistematico verificabile, su immagini con stessa lente, ritaglio, fuoco e stabilizzazione del video. Il profilo di una foto può differire da quello della registrazione.

## Giro di prova, da fare prima degli altri

1. Scegli una partenza all’aperto su suolo visibile. Segnati una fuga nella pavimentazione o un altro punto che ritrovi facilmente. Inquadra insieme spigoli lontani e dettagli a media distanza, ad esempio un pilastro e l’attacco di una rampa.
2. Avvia REC. Controlla che **A** e **G** crescano e che arrivino campioni **GPS**. Tieni fermo il telefono per 2–3 secondi. Poi, da fermo, fai una piccola rotazione fluida verso un riferimento e torna indietro. Serve a confrontare il movimento visibile con il giroscopio. Ripeti alla fine.
3. Cammina a circa 0,7–1 m/s, con due mani, gomiti vicini al corpo e altezza regolare. Tieni il telefono leggermente obliquo rispetto alla direzione di marcia. Fai scorrere gli oggetti nell’inquadratura senza inseguirli a scatti. Se leggi un’insegna solo da fermo, rallenta.
4. Per il primo tratto punta a 45–90 secondi con almeno 30 m di spostamento netto a cielo aperto se l’incertezza del GPS è circa 5 m. Lo Studio cerca almeno cinque fix coerenti. Tornare subito nello stesso punto può lasciare poca distanza utile per la scala. L’andata e il ritorno puoi farli in due clip.
5. Fermati prima di aggiungere una **Nota / misura**. Esempio di nota da completare con valori veri — “30A, ingresso lato ponte, piano …, da spigolo sinistro a spigolo destro … m, altezza lente … m”. Inquadra entrambi gli estremi. La nota resta come riferimento per il controllo successivo. Lo Studio non trasforma una frase in un vincolo metrico da solo.
6. Alla fine tieni l’ultima inquadratura immobile per altri 2–3 secondi. Ferma REC, attendi la finalizzazione, verifica che il file si apra e controlla al massimo ingrandimento fotogrammi presi **mentre cammini**. Guarda contorni di finestre, scritte e bordi delle scale. Se c’è mosso rifai subito la parte con più luce o più lentamente.
7. Se hai il computer con te verifica questa prima sessione come indicato sotto. Altrimenti ricontrolla i contatori e conserva le cartelle complete.

## Dare una scala al video anche al chiuso

Misura con il metro due punti sul pavimento distanti alcuni metri. Inizia a filmare prima del primo punto. Tieni la lente sopra quel punto, fermati e tocca la nota. Salva il primo marker. Senza interrompere il video spostati fino al secondo, fermati con la lente alla stessa altezza e tocca di nuovo la nota. Inserisci lo spostamento in metri. Il tempo è quello del tocco iniziale. Riprendi ancora per qualche secondo. Lascia libero il campo se hai misurato un oggetto o la lunghezza di una curva.

In **Fotogrammetria → Visualizza** puoi aprire il video ed esportare tutta la sessione ZIP. Il solo MP4 perde le misure e i sensori. Per lo Studio estrai ogni ZIP in una cartella separata sotto `unical-walk/data/captures`. Puoi anche usare ADB come indicato sotto.

## Come coprire lo stesso posto da più lati

| Tratto | Cosa farei |
| --- | --- |
| Facciata | Prima passata da abbastanza lontano da vedere base e sommità. Seconda passata qualche metro più vicina o più laterale, se il passaggio lo permette. Mantieni gli stessi spigoli visibili da sinistra, davanti e da destra. |
| Angolo fra cubi | Inizia prima di girare. Descrivi un arco e tieni lo spigolo comune in vista mentre compare l’altra facciata. Fai una forma per ciascun piano del muro. |
| Porta o finestra | Prendi i quattro angoli e qualche elemento attorno. Su finestre tutte uguali includi anche una scritta, un pluviale o un limite di facciata. I riflessi cambiano mentre ti muovi. |
| Rampa e scale | Riprendi l’avvicinamento, il cambio di pendenza e lo sbarco. Annota larghezza, dislivello misurato se disponibile e numero dei gradini. Riprendi i dettagli dai pianerottoli. Tieni lo sguardo sul percorso durante lo spostamento. |
| Ponte, sotto e sopra | Fai due percorsi distinti. Segna il livello nelle note. Collega ogni tratto a un accesso riconoscibile. Per il sottopasso comincia fuori e prosegui fino a ritrovare luce e GPS, se possibile. |
| Cambio di clip | Riprendi gli ultimi 5–10 metri della precedente mantenendo inizialmente la stessa direzione. Lascia in comune più riferimenti fissi. Le sessioni vengono elaborate singolarmente. |

Se puoi misurare due distanze, usane una per controllare la scala e tieni l’altra indipendente per vedere quanto sbaglia il risultato. Con gli AprilTag, dove puoi collocarli, verifica il lato stampato con il metro e indica bene se la distanza è da centro a centro. Fotografali da più punti e rimuovili alla fine. Evita di affidare la scala a un’unica misura GPS o di dedurre la pendenza dalla sola inclinazione del telefono.

## Foto a 360° nei punti di decisione

Qui cambia proprio il gesto. Nel video mi sposto perché voglio vedere lo stesso oggetto da posizioni diverse. **Nella sfera voglio tenere la lente sopra lo stesso punto**.

1. Scegli un bivio, un pianerottolo, una piazzetta o l’ingresso di un cubo. Allontanati quanto puoi da ringhiere, pareti e oggetti vicini. Annotati posizione e livello. Il GPS è attivo per impostazione predefinita. Concedi la posizione precisa e attendi un fix. Le coordinate rimangono nella copia esportata anche con la rimozione dei dati personali. Puoi disattivarle dalle impostazioni.
2. Tieni il telefono verticale. Scegli un riferimento a terra sotto la lente. Per girarti sposta i piedi attorno al telefono. Evita di disegnare un cerchio col braccio teso. Un monopiede aiuta se la lente rimane sull’asse anche quando inclini il dispositivo.
3. Parti guardando una zona con dettagli e luce media. Centra il punto e resta fermo fino alla conferma. Segui prima l’orizzonte, poi gli anelli sopra e sotto. Inclina intorno alla lente. Se passa qualcuno aspetta fuori dal bersaglio.
4. Per rifare l’ultimo scatto usa la freccia di annullamento. Per rifarne uno precedente, **prima di unire** punta nella direzione già coperta, tocca **Rifai qui**, ricentra e aspetta lo scatto. Se cambi idea, tocca **Tieni originale** prima che parta. Funziona anche a giro completo. Se hai già cambiato punto di ripresa conviene iniziare una nuova sfera.
5. Completa il giro, premi **Unisci la sfera** e aspetta **Saved to gallery**. Apri a schermo intero e controlla stipiti, profili dei tetti e gradini. Per conservare gli scatti seleziona **Save … originals + poses (.zip)** e scegli la destinazione prima di uscire. Il numero dipende dal piano di scatto. Lo ZIP contiene il JPEG scelto per ogni punto, EXIF, manifest e, quando disponibile, il riepilogo del piano. Le alternative scartate della raffica non sono incluse.
6. **Restitch as a new copy** permette di confrontare le varianti. Careful cerca un percorso di taglio fra le foto e può impiegare più tempo. Balanced mescola una porzione più ampia delle sovrapposizioni e può sdoppiare i bordi. Ogni nuova versione di una cattura viene salvata separatamente.

### Se compare una freccia che chiede di spostare il telefono

La freccia del mirino indica **dove guardare**. Quando sei vicino al punto, la guida visiva confronta l’anteprima con una foto vicina già acquisita. Se compare un messaggio come “Sposta il telefono a sinistra”, mantieni la direzione e trasla la lente di poco. Ricentra e lascia che il telefono si fermi. La correzione in avanti o indietro richiede anche un cambiamento coerente di scala.

Il consiglio è relativo allo scatto vicino. Non ci sono coordinate assolute né una distanza misurata in centimetri. Su pareti uniformi, cielo e texture ripetitive il confronto può essere inconcludente. Se il consiglio è incompatibile con la posizione della lente o il soggetto si è mosso, **Scatta comunque** lo salta per quel bersaglio. Senza riscontro visivo resta la guida inerziale. Prima di scegliere **Unisci parziale** controlla il numero di punti mancanti.

## Scaricare e controllare sul computer

Dalla cartella di OrbisCam, con ADB autorizzato, Python 3 e FFmpeg disponibili, dopo aver fermato la registrazione esegui

```bash
bash scripts/pull_sessions.sh ../unical-walk/data/captures
ls -lt ../unical-walk/data/captures
python3 scripts/check_session.py ../unical-walk/data/captures/NOME_SESSIONE
```

Sostituisci NOME_SESSIONE con il nome effettivo della cartella video. Lo ZIP delle sfere va copiato a parte dalla destinazione che hai scelto. Tieni un secondo backup prima di liberare il telefono.

- Conserva insieme MP4, CSV, GPX, marker e JSON. Verifica durata, risoluzione, decodifica, punti GPS, buchi nei sensori e tempi video. Un file esistente con la sola intestazione non contiene misure.
- Per associare video e sensori usa i tempi. I risultati Camera2 possono essere più numerosi dei fotogrammi codificati. Nelle prove a telefono fermo lo Xiaomi ha raggiunto circa 410 Hz per IMU grezza e 20 Hz per pressione. Sono riferimenti, la frequenza e la qualità GPS vanno ricontrollate sul campo.
- Avvia `cd ../unical-walk && ./0_start.sh`. Nello Studio apri **Video OrbisCam → Ricostruisci traiettoria**. Verifica quali intervalli hanno una posa e confronta la traccia con il percorso reale. Un percorso relativo può essere utile anche se il GPS non è sufficiente per collocarlo sul campus.
- Per il **primo fotogramma localizzato** su suolo aperto inserisci l’altezza della lente. Sul ponte o sotto un edificio scegli **Quota assoluta camera** solo se conosci la quota dell’obiettivo. La griglia del terreno a 10 m non distingue i piani sovrapposti. La pressione aiuta con le differenze di quota, senza fornire la quota assoluta.
- Apri **Vista con posa 3D**. Disegna un contorno ben visibile, scegli **Segui area selezionata** e controlla gli angoli proposti in almeno un’altra vista abbastanza diversa. Confronta una misura indipendente prima di accettare la geometria. Se un angolo salta alla finestra accanto, riparti da una vista con riferimenti meno ambigui.

Dettagli e limiti della ricostruzione sono in [Misure multivista di UniCal Walk](https://github.com/terrawalk-labs/unical-walk/blob/main/docs/MISURE_MULTIVISTA.md).
