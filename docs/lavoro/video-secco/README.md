# I sorgenti del video «Secco»

Salvati il 26/12 (Davide: *«Scrivili»*): servono per i video della stessa serie, il primo è quello sul petto. Il copione, le fonti
dei numeri, la copertina e la didascalia stanno in [`COMUNICAZIONE.md`](../COMUNICAZIONE.md); qui c'è solo quello che serve a
rifare le immagini e il suono. Il video finito (83 MB) non è nel progetto: lo ha Davide.

| Cosa | Dove |
|---|---|
| Lo scheletro, i muscoli e i movimenti, calcolati dal modello biomeccanico | `carica.py`, `corpo.py`, `esporta.py` (le ossa), `corpo_intero.py` (i 72 muscoli per lato e i movimenti) |
| Il disegno: motore 3D, oggetti, scene, copertina | `web/anatomia.js`, `web/mondo.js`, `web/film.js`, `web/copertina.mjs`; `web/film-v2-fibre.js` è la versione con la scena delle fibre, tolta dal video e tenuta per i prossimi |
| Le letture di ElevenLabs già pagate, con i tempi di ogni lettera | `eleven/grezzi/`; quale lettura va in quale frase è in `eleven/prese.json` e in `taglia.py` |
| La voce gratuita delle anteprime e il riconoscitore che controlla le parole | `voce.py`, `tts/` |
| La musica (nostra) e gli effetti | `musica.py`, `suono.py`, `effetti/` |
| I tempi di ogni battuta e di ogni scritta | `tempi.py`, che scrive `web/dati/tempi.json` |

## Come si rifà

1. **Le librerie.** Python 3.11 con `mujoco`, `trimesh`, `embreex`, `fast_simplification`, `scipy`, `numpy`; `ffmpeg`; Node con
   Playwright (il percorso è in cima a `web/gira.mjs`). In `web/`, `npm install` porta three.js 0.170.0.
2. **Il modello del corpo.** `pip download myo_sim==0.3.0 --no-deps`, poi il pacchetto si scompatta in `modello/`. È MyoSim, licenza Apache 2.0:
   non è copiato qui perché pesa 39 MB e si riscarica.
3. **Le ossa e i movimenti**: `python3 -c "import esporta; esporta.esporta_ossa()"`, poi `python3 corpo_intero.py`. **Non** lanciare
   `esporta.py` da solo: riscrive i movimenti con quelli vecchi, solo delle braccia.
4. **Un'immagine ferma**, da `web/`: `node gira.mjs ../prova.png 3.0,20.9 .5 2` (secondi, scala, colonne).
5. **Il suono.** `mkdir voci`, poi le frasi dalle letture: `python3 taglia.py` e `python3 cambia03.py eleven/grezzi/da5b79f8c714.mp3`; poi `./mix.sh .64`. Per una voce
   gratuita servono anche i file di Kokoro e di Whisper, che qui non ci sono.
   Gli script usano `python3`; un altro Python si indica con la variabile `PY`.
6. **Il video**: `./anteprima.sh 1928` (540×960, 15 fotogrammi al secondo) o `./massima.sh 1928` (1080×1920, 30). `./pezzo.sh A B`
   rifà solo alcuni fotogrammi e `./unisci.sh` li innesta.

Provato il 26/12 su una copia pulita, seguendo questi passi: ossa, movimenti e suono escono identici a quelli del video.

## Le trappole già trovate

- **Lo sterno del modello ha il marchio di chi l'ha fatto.** `esporta.py` toglie il pezzo da 15.000 facce e anche le lastre sotto le 90:
  tenendole restavano delle schegge bianche, visibili nel primo piano.
- **Mai `-r 30` davanti a ogni blocco quando si uniscono**: ffmpeg congelava il primo secondo di ciascuno. In `unisci.sh` i fotogrammi si
  numerano a mano (`setpts=N`). Prima di consegnare si conta che siano tutti diversi.
- **La chiave di ElevenLabs non è qui e non deve esserci**: `eleven/el.py` conta sul proxy dell'ambiente, che la aggiunge da sé.
