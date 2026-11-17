---
name: short-content-setting
description: Il video breve per i social da una foto myono - 4 secondi in loop senza stacchi, il fumo della foto che scorre lento e torna identico, l'atleta fermo, il logo myono in alto con un glitch lungo al secondo zero e uno cortissimo a 3 secondi, e sotto una musica synthwave scura a 120 BPM con l'effetto sonoro dei glitch. Da usare quando Davide chiede lo «short content» o «lo stesso video» su un'altra foto.
---

# Short content setting

Deciso con Davide l'11/11, sulla foto dell'atleta chinato che si allaccia la scarpa nel fumo magenta e grigio; salvato
com'è il 12/11 (*«salva le impostazioni del video, compreso il logo myono con i glitch e la durata, così possiamo
applicare le varie funzioni a richiamo»*). Lo scopo, con le sue parole: *«invece di lasciare l'immagine immobile per
secondi, un micro-movimento per catturare subito l'occhio nei primissimi millisecondi»*, e un fumo che *«torni alla
stessa identica posizione iniziale, senza scatti, dando impressione di un video unico lungo, così aumentano le view»*.

Tre script, qui accanto, con le impostazioni nelle costanti in cima e il perché accanto:
`short_content.py` fa il video, `musica.py` la musica, `prepara.py` sistema la foto prima, quando serve. **I tempi dei glitch sono in tutti e due**: chi ne cambia uno
cambia l'altro, o l'effetto sonoro cade fuori dal glitch del logo.

## Le impostazioni decise

| Cosa | Valore | Perché / chi |
|---|---|---|
| Formato | 1080×1920, 30 fps, H.264 `yuv420p`, `crf 12`; audio AAC 256k | verticale per Instagram e TikTok; `crf 12` per la definizione (sotto) |
| Durata del loop | **4 secondi** (120 fotogrammi), due battute a 120 BPM | Davide: «abbassa ancora i bpm», con la durata adattata alla musica; prima 3 s, per qualche ora 2 |
| Zoom | **nessuno** | Davide: «senza zoom su atleta» |
| Movimento del fumo | scorre del 16% della larghezza in un giro, verso l'alto e in fuori dal centro, più un ondeggiare dell'1,8%; **morbido**, senza contrasto aggiunto | il movimento del video «perfetto» dell'11/11 (*«all'inizio era perfetto il loop del fumo»*); *«va bene morbido il fumo, anzi meglio»* |
| Atleta | fermo, con un margine morbido; **il fumo sopra il corpo** (gamba, fianco) ondeggia sul posto di una dozzina di pixel, testa, cappellino, calza, scarpa e mani no | *«anima un pochino anche il fumo su gamba e fianco»* |
| Logo | myono rosa-ciano (`docs/lavoro/logo-myono/myono-rosa-ciano.svg`), largo il 56%, **al 13% dall'alto**, con un alone | come la foto in piedi con il logo approvata; al 7,5% la barra in alto dei reel lo copriva (12/11, dal reel pubblicato) |
| Glitch | **il primo al secondo zero, lungo 0,6 s; il secondo a 3 s (75% del giro, sul rullante), cortissimo, 0,12 s**: copia rossa e copia ciano separate, strisce che scivolano, sfarfallio, bagliore | *«aumenta la durata del primo glitch»*; *«secondo glitch a 75%… in concomitanza con un battito»*; *«deve essere quasi un fastidio»* |
| Musica | synthwave scura, **120 BPM**: Re minore, poi Mi bemolle e La; cassa, rullante con riverbero anni '80, basso distorto, sub, drone, pad un'ottava sotto, arpeggio con eco; intorno a -11 LUFS | *«musica molto più oscura e dark»*, *«meno bpm»*, *«ancora più oscura»* |
| Taglio finale | negli ultimi **0,18 s** l'immagine si spezza (rosso e blu separati, strisce che scivolano, il logo già nel glitch) e la musica rallenta come un nastro che si ferma, poi tace | Instagram a ogni ripartenza si ferma ~190 ms: così la pausa cade dentro un taglio voluto (12/11: *«si sente stacco audio»*) |
| Suono dei glitch | statico e interferenza (una radio che perde il segnale, il ronzio di un telefono vicino alle casse), più acuto del basso perché non ci si confonda; il primo comincia 0,1 s prima del glitch e finisce 0,1 s dopo; il secondo è un colpo secco con una coda di echi che si scuriscono | *«effetto sonoro tipo statico o interferenza»*, *«più graffiante e che non si fonda col basso»*, *«un po' prima e un istante dopo, 1/10 sec»*, *«un po' di trascinamento post»* |

## La procedura

1. **Il necessario** (una volta per container), in un ambiente Python a parte nella cartella di lavoro:
   `python3 -m venv venv && venv/bin/pip install numpy scipy opencv-python-headless mediapipe`; MediaPipe vuole
   `apt-get install -y libegl1 libgles2`; `ffmpeg` c'è già. Il modello:
   `curl -o selfie_multiclass.tflite https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_multiclass_256x256/float32/latest/selfie_multiclass_256x256.tflite`.
2. **Il logo in PNG**: `node .claude/skills/short-content-setting/logo.mjs LAVORO/logo.png` dalla radice del repository.
3. **La musica**: `venv/bin/python .claude/skills/short-content-setting/musica.py LAVORO/musica.wav`. Stampa la differenza
   fra l'inizio di due giri: deve essere zero.
4. **Preparare la foto, se serve** (`prepara.py`, 12/11, la spinta al multipower): quando la foto non è 9:16, ha già un
   logo stampato, o va ritoccata. `venv/bin/python .claude/skills/short-content-setting/prepara.py FOTO impostazioni.json
   LAVORO/pronta.png`; le impostazioni di ogni foto in un JSON, in pixel dell'originale, spiegate in cima allo script
   (`pressa.json` è quello della pressa):
   - **l'inquadratura**: le colonne tenute e l'altezza che manca generata sopra e sotto, specchio del bordo sfocato e
     scurito, con la giunta sfumata; oppure una `finestra` precisa sull'originale. Sulla pressa la prima, larga, teneva
     interi i due dischi; Davide l'ha voluta stretta sul soggetto (*«taglia così»*, con una cattura): la finestra si
     ricava dalla cattura con due punti fermi (le polsiere) e si prende sull'originale, non ingrandendo la foto già
     preparata, che perderebbe definizione. Le sagome si ricalcolano con la stessa trasformazione, non a mano;
   - **il logo stampato** tolto: quello con i glitch lo rimette short_content.py. In due passi: l'alone è luce colorata sopra
     un fondo grigio, e il minimo dei tre canali lo toglie lasciando il fumo; le lettere, con l'alone chiaro vicino, si
     ricostruiscono dal fondo ormai scuro. Un inpaint largo e basta lasciava blocchi grigi e la sagoma delle lettere: nel
     video li copre il logo animato, nella foto statica (12/11, *«mandamela anche statica e senza logo»*) no;
   - **ricolorare** un oggetto come un riferimento: *«i dischi stesso gradiente ciano delle polsiere»* - tinta e saturazione
     del riferimento, luminosità scalata (un disco in ombra resta più scuro); si ricolora solo il pezzo saturo più grande
     di ogni zona, o si schiarisce anche il fumo intorno;
   - **l'atmosfera** (*«modifica un po' per rendere più evocativo»*): un filo di contrasto, una vignetta, una foschia del
     colore degli accenti che sale dal basso, e lo stesso colore **anche sul soggetto** (*«il gradiente deve prendere anche
     sul soggetto»*): la foschia schiarisce solo il fumo, sul corpo scuro non si vede; `colora` tiene la luminosità di ogni
     pixel e gli dà il colore, sempre di più verso un lato (`verso`: basso, alto, destra, sinistra). Sulla pressa dal basso
     non andava: *«deve prendere lato dx»*; lì entra da destra, dal 35% della larghezza, forza 0,65.
   Poi si guarda `pronta.png` intera, prima di animarla. **Il post** è la stessa foto preparata, senza logo, tagliata 3:4
   (1080×1440, il formato della griglia del profilo) sul soggetto.
5. **La sagoma dell'atleta.** Prima senza `--sagoma`, poi si guarda `maschera.png` (l'atleta in verde). Su una foto
   stilizzata - fumo davanti al corpo, colori forzati - il modello trova solo pezzi: l'11/11 mezzo cappellino, un braccio e
   la scarpa, e un pezzo di fumo magenta preso per persona; il fumo trascinava il bordo del cappellino in un doppione.
   Allora la sagoma si disegna a mano: una trentina di punti in frazioni del fotogramma 1080×1920, in un JSON
   (`sagoma-esempio-chinato.json` è quella della foto dell'11/11). **Con un attrezzo dietro il fumo** (rack, bilanciere,
   dischi, panca) il JSON è `{"fermi": [poligoni], "ondeggia": false}`: tutto quello che non deve piegarsi è fermo, il
   fumo scorre solo sopra il nero, e non ondeggia sopra il corpo (`sagoma-pressa.json`, rettangoli per i montanti).
   **Il velo** (12/11, *«velo di fumo davanti»*): con `"velo": {"forza", "ripeti", "libera"}` un fumo passa davanti a
   quello che è fermo. La trama è il fumo vero della foto, ripetuto `ripeti` pixel più in basso dove manca; si muove con
   lo stesso flusso e lo stesso loop; prende il colore del fumo vicino (grigio a sinistra, ciano a destra sulla pressa);
   `libera` sono i poligoni senza velo, il viso (un velo davanti agli occhi spegne lo sguardo). Si controlla con
   `velo.png` (la trama e dove pesa) e con la mappa del movimento.
6. **Il video**: `venv/bin/python .claude/skills/short-content-setting/short_content.py FOTO LAVORO --modello
   selfie_multiclass.tflite --logo LAVORO/logo.png --sagoma sagoma.json --musica LAVORO/musica.wav`. Escono
   `short-loop-4s.mp4` (quello da caricare, con la musica), `short-loop-prova-16s.mp4` (quattro giri di fila, solo per
   vedere e sentire che il loop non si nota), `maschera.png` e `corpo-mosso.png` (dove il fumo sopra il corpo ondeggia).
7. **Guardarlo** prima di mandarlo: tre fotogrammi del fumo (0, 60, 113), il logo nei fotogrammi 0, 9, 90 e 92, il taglio nei
   fotogrammi 114-119 (il logo non deve toccare la testa dell'atleta), e
   un ritaglio a piena risoluzione della parte alta (sotto). Un doppione vicino all'atleta vuol dire una sagoma troppo
   stretta. **E la mappa del movimento**: la differenza fra due fotogrammi a **un quarto di giro** (20 e 50), che deve
   essere nera dappertutto tranne sul fumo; si confronta con `maschera.png`. Non a mezzo giro: con le due copie sfasate di
   mezzo giro il fumo si ripete ogni mezzo giro (a parte l'ondeggiare), e due fotogrammi a mezzo giro sembrano fermi anche
   quando si muovono (12/11: il velo sembrava fermo, era la misura).

## Le trappole già pagate

- **La deformazione trascina quello che trova.** Il fumo si muove pescando i pixel lungo il flusso: senza il fondo
  ricostruito (lo script riempie l'atleta di fumo con `inpaint` e muove solo quello) i bordi dell'atleta finiscono nel
  fumo come fantasmi.
- **Il loop viene da due copie sfasate di mezzo giro**: ognuna scorre e ricomincia quando pesa zero, e il peso passa
  dall'una all'altra in modo lineare e continuo. **Non si «accorcia» il passaggio**: il 12/11 mescolarle solo nei passaggi
  (per tenere più dettaglio) ha fatto uno scatto verso la fine del giro (*«il fumo ora fa uno scatto verso la fine»*).
  Più scorrimento vuol dire più sdoppiamento: oltre il 16% della larghezza per giro si vede. E la velocità è scorrimento
  diviso durata: cambiando la durata si cambia anche lo scorrimento, o il fumo corre.
- **Ogni cambio di verso del flusso dev'essere graduale.** La spinta «in fuori dal centro» cambiava verso di colpo al 55%
  della larghezza (`np.sign`): lì il fumo si strappava in due e lasciava **una riga verticale** sotto il logo, che si è
  vista solo nell'anteprima di Instagram (Davide, 12/11). Ora è `np.tanh` su una fascia del 6%. Il controllo:
  un ritaglio a piena risoluzione della parte alta del fotogramma, a due o tre tempi diversi.
- **Un loop dell'audio è periodico solo se lo è ogni pezzo.** Si suonano tre giri e si tiene quello in mezzo, che ha
  già le code del giro prima; ma un oscillatore che dipende dal tempo assoluto (la fase del sub contata da zero invece
  che dall'inizio del giro) rompe tutto. I droni hanno frequenze con un numero intero di cicli nel giro.
- **I BPM devono dividere la durata in fotogrammi interi**: 14400 / BPM intero (120 BPM: 4 s, 120 fotogrammi), o il
  battito e il glitch scivolano di un fotogramma a ogni giro.
- **Dietro un fumo trasparente c'è la foto.** Deformare il fondo piega quello che c'è sotto il fumo: il 12/11 il rack del
  multipower. Lì tutto quello che ha una forma è nei poligoni fermi, e il fumo si muove solo dove sotto c'è il nero (i
  lati, la parte alta); il fumo davanti all'atleta resta fermo con lui. Su una foto dove il fumo sta quasi tutto sopra
  qualcosa (edifici, auto), andrebbe aggiunto sopra uno strato di fumo che scorre: da scrivere qui la prima volta che serve.
- **`cv2.fillPoly` con più poligoni in una chiamata li riempie «pari e dispari»**: dove due si sovrappongono resta vuoto.
  Il 12/11 dischi, atleta e panca risultavano mobili e il fumo li trascinava; si riempiono uno alla volta.
- **La definizione si perde senza che si veda subito** (Davide, 11/11: *«mi sembra si stia sempre più abbassando la qualità
  dell'immagine»*). Misurata con la varianza del laplaciano contro l'originale: il bordo intorno all'atleta perdeva il 75%
  con il fondo ricostruito a metà risoluzione e 30 pixel di margine. Ora il fondo si ricostruisce a piena risoluzione e
  solo sotto l'atleta, l'interpolazione è bicubica e la codifica `crf 12`. Chi cambia lo script rifà la misura.
- **Con NumPy 2 una mappa per `cv2.remap` va convertita in `float32`**: un `np.cos` scalare la porta a `float64`, e
  `remap` rifiuta.
- **Il fumo generato da zero non regge il confronto con quello di un generatore di immagini** (l'11/11, cinque giri di
  prova): il fumo sulla foto lo fa Gemini o una foto vera; questo script lo anima e basta.
- **Instagram non ripete il reel senza cuciture.** Misurato il 12/11 su una registrazione del reel pubblicato: a ogni
  ripartenza circa 190 ms di silenzio totale e l'immagine ferma sull'ultimo fotogramma. Il file era perfetto (4,000 s di
  audio e di video), ma l'effetto del glitch cominciava un decimo prima della fine e il buco lo tagliava a metà: *«si sente
  stacco»*. Non si toglie; si nasconde con il taglio finale (CUT in tutti e due gli script), che mette un silenzio voluto
  e un'immagine rotta proprio dove Instagram si ferma. Il controllo del loop si fa sul fumo prima del logo e del taglio.
- **In alto, fino a circa l'11% dell'altezza, Instagram mette la scritta «Reels», la barra «Amici» e la fotocamera**: il
  logo al 7,5% ci finiva sotto. Al 13% è libero e non tocca il cappellino; su un'altra foto si guarda che non tocchi la testa.
