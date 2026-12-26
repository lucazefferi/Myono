# I sorgenti del video «Secco»

Salvati il 26/12 (Davide: *«Scrivili»*): servono per i video della stessa serie, il primo è quello sul petto. Il copione, le fonti
dei numeri, la copertina e la didascalia stanno in [`COMUNICAZIONE.md`](../COMUNICAZIONE.md); qui c'è solo quello che serve a
rifare le immagini e il suono. Il video finito (91 MB) non è nel progetto: lo ha Davide.

| Cosa | Dove |
|---|---|
| Lo scheletro, i muscoli e i movimenti, calcolati dal modello biomeccanico | `carica.py`, `corpo.py`, `esporta.py` (le ossa), `corpo_intero.py` (i 72 muscoli per lato e i movimenti) |
| Il disegno: motore 3D, oggetti, scene, copertina | `web/anatomia.js`, `web/mondo.js`, `web/film.js`, `web/copertina.mjs`; `web/film-v2-fibre.js` è la versione con la scena delle fibre, tolta dal video e tenuta per i prossimi |
| **La voce di tutti i video che spiegano** (Davide, 26/12: *«salva la voce, in modo che in futuro sia sempre la stessa»*): «Brando Vox», con il codice e le impostazioni | `eleven/voce.json`, che `eleven/regia.py` ed `eleven/registra.py` leggono da soli |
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
5. **Il suono.** Le frasi, in quest'ordine: `python3 taglia.py` (dalle letture; si riparte sempre da qui),
   `python3 invito_voce.py` (l'invito a seguire), `python3 puoi_voce.py` (toglie il «Ma» a «Puoi fare»), `python3 esempio_voce.py`
   («Ad esempio nello squat»); poi `python3 tempi.py` e `./mix.sh .64`. Quando comincia ogni parola è in `eleven/parole.json`: per
   una frase nuova lo ricava `parole.py`, che lo scrive in `voci/`, e da lì si copia. Vuole i file di Whisper, e la voce gratuita delle anteprime quelli di Kokoro: qui non ci sono. Gli script usano `python3`; un altro Python
   si indica con la variabile `PY`.
6. **Il video**: `./anteprima.sh 2149` (540×960, 15 fotogrammi al secondo) o `./massima.sh 2149` (1080×1920, 30).
7. **I reel corti**, senza crediti: da `corti/`, `python3 tagli.py` e `python3 fai.py a b` preparano «Le mezze ripetizioni» (`a`, 20
   secondi, 599 fotogrammi) e «Il volume spazzatura» (`b`, 23 secondi, 680) riusando voce e scene; in ognuna `python3 musica.py`,
   `./mix.sh .64` e l'anteprima.

`pezzo.sh` e `unisci.sh` sono l'esempio di come si rifanno e si innestano solo alcuni fotogrammi: i numeri dentro sono di una versione di
prima, e vanno cambiati. La giuntura va su uno stacco fra due scene: il 27/12, messa a metà scena, per un attimo tornava la scritta
tolta.

Provato su una copia pulita, seguendo questi passi: ossa e movimenti il 26/12, voce, tempi e suono di nuovo il 27/12. Escono uguali
a quelli del video.

## Le trappole già trovate

- **Lo sterno del modello ha il marchio di chi l'ha fatto.** `esporta.py` toglie il pezzo da 15.000 facce e anche le lastre sotto le 90:
  tenendole restavano delle schegge bianche, visibili nel primo piano.
- **La voce resta alla velocità della lettura.** Il 26/12 le frasi erano accelerate del 10-17%, con `rubberband`, e Davide: *«Perché la
  voce sembra con autotune?»*. Quel metodo spalma gli impulsi della gola, e una voce bassa diventa metallica: la misura cade da circa
  15 a 3. Con `atempo` resta dov'era, ma alla domanda *«Hai accelerato audio?»* Davide ha scelto la velocità naturale: 72 secondi
  invece di 65. Per cambiare il tono di una frase c'è `abbassa.py`, che gli impulsi li conserva.
- **«Gravelly» nella regia fa bisbigliare** (*«L'inizio sussurrato fa schifo»*): l'attacco viene da letture senza quella parola.
- **Un effetto largo sopra una parola la cancella.** L'ultima, «petto», spariva sotto un luccichio: ora parte quando la parola è
  finita; e sotto «secco?» il colpo è più basso. Il riconoscitore si passa sul suono finito, non sulla voce sola.
- **Una frase non si accorcia tagliando la registrazione.** Tolta la parolaccia, «ma resti un secco?» era stata ricavata da quella
  vecchia, rifacendo la fine; Davide: *«è tagliato male l'audio»*. Si registra di nuovo tutta l'apertura (59 crediti a lettura), e fra
  più letture si tiene quella in cui la domanda sale davvero.
- **Due letture diverse si attaccano solo se tono, volume e timbro sono pareggiati** (`esempio_voce.py`), e nel punto di una pausa.
- **Mai `-r 30` davanti a ogni blocco quando si uniscono**: ffmpeg congelava il primo secondo di ciascuno. Negli script i fotogrammi
  si numerano a mano (`setpts=N`). Prima di consegnare si conta che siano tutti diversi.
- **La chiave di ElevenLabs non è qui e non deve esserci**: `eleven/el.py` conta sul proxy dell'ambiente, che la aggiunge da sé.
- **Rilanciare `registra.py` costa crediti**: le letture già pagate sono in `eleven/grezzi/`, e in tutto sono costate 1.423 crediti.
