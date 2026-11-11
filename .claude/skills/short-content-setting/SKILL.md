---
name: short-content-setting
description: Il video breve per i social da una foto myono - 3 secondi in loop senza stacchi, il fumo della foto che scorre lento e torna identico, l'atleta fermo, il logo myono in alto con un glitch al secondo zero e uno uguale a 1,4 secondi. Da usare quando Davide chiede lo «short content» o «lo stesso video» su un'altra foto.
---

# Short content setting

Deciso con Davide l'11/11, sulla foto dell'atleta chinato nel fumo magenta e grigio. Lo scopo, con le sue parole:
*«invece di lasciare l'immagine immobile per secondi, un micro-movimento per catturare subito l'occhio nei primissimi
millisecondi»*, e un fumo che *«dopo [la durata] torni alla stessa identica posizione iniziale, senza scatti, dando
impressione di un video unico lungo, così aumentano le view sui social»*.

Lo script è `short_content.py`, qui accanto: le impostazioni sono le costanti in cima, con il perché.

## Le impostazioni decise

| Cosa | Valore | Perché / chi |
|---|---|---|
| Formato | 1080×1920, 30 fps, H.264 `yuv420p`, `crf 16` | verticale per Instagram e TikTok |
| Durata del loop | **3 secondi** (90 fotogrammi) | Davide: «riportalo a 3 secondi» (per qualche ora erano 2) |
| Zoom | **nessuno** | Davide: «senza zoom su atleta» (c'era un 4% avanti e indietro) |
| Movimento del fumo | scorre del 13,5% della larghezza in un giro, verso l'alto e un poco in fuori, più un ondeggiare dell'1,8% | Davide, sul video di 3 s con il 15% e il 2%: «questo era perfetto, forse abbassa di un 10% animazione del fumo» |
| Atleta | fermo, con un margine morbido | il fumo si muove solo intorno |
| Logo | myono rosa-ciano (`docs/lavoro/logo-myono/myono-rosa-ciano.svg`), largo il 56%, in alto al 7,5%, con un alone | come la foto in piedi con il logo approvata |
| Glitch | **due uguali, al secondo zero e a 1,4 secondi**, 0,35 s ciascuno: copia rossa e copia ciano separate, cinque strisce che scivolano, sfarfallio, bagliore forte che poi resta un alone | il video «perfetto» (lì il secondo era a 1,5 s; Davide: «il secondo glitch tienilo sempre a 1,4 sec»); provati e scartati un primo più marcato con un secondo lieve (a 1 s e a 1,35 s) e un loop di 2 s |

`video-perfetto-11-11.mp4` qui accanto non c'è di proposito (un video nel repository pesa): il riferimento è questa
tabella, e lo script con i valori di sopra rifà quel video con il fumo al -10%.

Il loop è senza stacchi nel fumo; il logo salta di proposito al secondo zero (è il glitch). Lo script stampa il controllo:
il passaggio dall'ultimo fotogramma al primo deve valere quanto un passo qualsiasi (sull'11/11 il passo vale circa mezzo punto, e il passaggio lo stesso).

## La procedura

1. **Il necessario** (una volta per container), in un ambiente Python a parte nella cartella di lavoro:
   `python3 -m venv venv && venv/bin/pip install numpy opencv-python-headless mediapipe`; MediaPipe vuole
   `apt-get install -y libegl1 libgles2`; `ffmpeg` c'è già. Il modello:
   `curl -o selfie_multiclass.tflite https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_multiclass_256x256/float32/latest/selfie_multiclass_256x256.tflite`.
2. **Il logo in PNG**: `node .claude/skills/short-content-setting/logo.mjs LAVORO/logo.png` dalla radice del repository.
3. **La sagoma dell'atleta.** Prima senza `--sagoma`, poi si guarda `maschera.png` (l'atleta in verde). Su una foto
   stilizzata - fumo davanti al corpo, colori forzati - il modello trova solo pezzi: l'11/11 mezzo cappellino, un braccio e
   la scarpa, e un pezzo di fumo magenta preso per persona; il fumo trascinava il bordo del cappellino in un doppione.
   Allora la sagoma si disegna a mano: una trentina di punti in frazioni del fotogramma 1080×1920, in un JSON
   (`sagoma-esempio-chinato.json` è quella della foto dell'11/11). Il fumo che passa davanti al corpo, dentro la sagoma,
   resta fermo con lui: è il compromesso.
4. **Il video**: `venv/bin/python .claude/skills/short-content-setting/short_content.py FOTO LAVORO --modello
   selfie_multiclass.tflite --logo LAVORO/logo.png --sagoma sagoma.json`. Escono `short-loop-3s.mp4` (quello da
   caricare), `short-loop-prova-12s.mp4` (quattro giri di fila, solo per vedere che il loop non si nota) e `maschera.png`.
5. **Guardarlo** prima di mandarlo: tre fotogrammi del fumo (0, 45, 89) e il logo nei fotogrammi 0, 3, 42 e 45. Un doppione
   vicino all'atleta vuol dire una sagoma troppo stretta.

## Le trappole già pagate

- **La deformazione trascina quello che trova.** Il fumo si muove pescando i pixel lungo il flusso: senza il fondo
  ricostruito (lo script riempie l'atleta di fumo con `inpaint` e muove solo quello) i bordi dell'atleta finiscono nel
  fumo come fantasmi.
- **Il loop viene da due copie sfasate di mezzo giro**: ognuna scorre e ricomincia quando pesa zero. Più scorrimento vuol
  dire più sdoppiamento del fumo: oltre il 15% della larghezza per giro si vede. E la velocità è scorrimento diviso
  durata: accorciando il loop si accorcia anche lo scorrimento, o il fumo corre.
- **Dietro un fumo trasparente c'è la foto.** Su una foto con edifici, auto o righe sotto un velo di fumo, deformare il
  fondo piega anche loro. Lì il fumo non si deforma: si aggiunge sopra uno strato di fumo dello stesso colore che scorre
  (procedura da scrivere qui la prima volta che serve).
- **La definizione si perde senza che si veda subito** (Davide, 11/11: *«mi sembra si stia sempre più abbassando la qualità
  dell'immagine»*). Misurata con la varianza del laplaciano contro l'originale: il fumo lontano perdeva il 45% (le due copie
  mescolate in ogni fotogramma), il bordo intorno all'atleta il 75% (il fondo ricostruito a metà risoluzione, con 30 pixel di
  margine). Ora il fondo si ricostruisce a piena risoluzione e solo sotto l'atleta, le copie si mescolano solo nei passaggi,
  l'interpolazione è bicubica e la codifica `crf 12`: fumo 25-31 contro 27, bordo 23-29 contro 25, atleta 46 contro 42. Chi
  cambia lo script rifà la misura.
- **Con NumPy 2 una mappa per `cv2.remap` va convertita in `float32`**: un `np.cos` scalare la porta a `float64`, e
  `remap` rifiuta.
- **Il fumo generato da zero non regge il confronto con quello di un generatore di immagini** (l'11/11, cinque giri di
  prova): il fumo sulla foto lo fa Gemini o una foto vera; questo script lo anima e basta.
