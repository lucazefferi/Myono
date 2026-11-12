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

Due script, qui accanto, con le impostazioni nelle costanti in cima e il perché accanto:
`short_content.py` fa il video, `musica.py` la musica. **I tempi dei glitch sono in tutti e due**: chi ne cambia uno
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
4. **La sagoma dell'atleta.** Prima senza `--sagoma`, poi si guarda `maschera.png` (l'atleta in verde). Su una foto
   stilizzata - fumo davanti al corpo, colori forzati - il modello trova solo pezzi: l'11/11 mezzo cappellino, un braccio e
   la scarpa, e un pezzo di fumo magenta preso per persona; il fumo trascinava il bordo del cappellino in un doppione.
   Allora la sagoma si disegna a mano: una trentina di punti in frazioni del fotogramma 1080×1920, in un JSON
   (`sagoma-esempio-chinato.json` è quella della foto dell'11/11).
5. **Il video**: `venv/bin/python .claude/skills/short-content-setting/short_content.py FOTO LAVORO --modello
   selfie_multiclass.tflite --logo LAVORO/logo.png --sagoma sagoma.json --musica LAVORO/musica.wav`. Escono
   `short-loop-4s.mp4` (quello da caricare, con la musica), `short-loop-prova-16s.mp4` (quattro giri di fila, solo per
   vedere e sentire che il loop non si nota), `maschera.png` e `corpo-mosso.png` (dove il fumo sopra il corpo ondeggia).
6. **Guardarlo** prima di mandarlo: tre fotogrammi del fumo (0, 60, 113), il logo nei fotogrammi 0, 9, 90 e 92, il taglio nei
   fotogrammi 114-119 (il logo non deve toccare la testa dell'atleta), e
   un ritaglio a piena risoluzione della parte alta (sotto). Un doppione vicino all'atleta vuol dire una sagoma troppo
   stretta.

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
- **Dietro un fumo trasparente c'è la foto.** Su una foto con edifici, auto o righe sotto un velo di fumo, deformare il
  fondo piega anche loro. Lì il fumo non si deforma: si aggiunge sopra uno strato di fumo dello stesso colore che scorre
  (procedura da scrivere qui la prima volta che serve).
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
