---
name: foto-carta
description: Preparare una foto per la carta di una disciplina sulla Home (corsa, nuoto, camminata, palestra, gara) - soggetto e inquadratura che stanno bene nella parte destra della carta, il filtro di tutte le altre, un nome nuovo e la regola nel foglio di stile. Da usare ogni volta che Luca manda una foto nuova per le carte.
---

# Una foto per le carte

Chiesto da Luca il 03/10: *«Adatta sempre soggetti e inquadratura per farle stare bene nella parte dx delle card»*.

1. **Le misure nell'originale.** Dalla foto mandata, in pixel dell'originale (non di come si vede in chat: le foto
   arrivano più grandi), la cima della testa, la suola più bassa e il centro del busto in orizzontale.
   **In un primo piano il centro è il viso, non il busto**: un viso molto a destra del busto finisce sotto la freccia
   (le foto OCR, 03/10). E senza il corpo intero, i piedi sono virtuali: piedi = testa + 0,92 × l'altezza del ritaglio.
   **La sfumatura è la stessa per tutte**, dal 18% (24% sul fondo) per 58 punti, a curva morbida (Luca, 03/10: *«La
   posizione delle sfumature deve essere standardizzata in tutte le card»*, *«più graduale e un po' curva»*). **Se lo
   scatto non arriva al bordo**, a sinistra, in alto o sotto, lo script genera lo sfondo che manca: riflette il bordo e lo
   sfoca (*«Se la foto non ha abbastanza background generalo te!»*). Resta dentro la sfumatura, quindi non si vede come
   tale; a destra invece si ingrandisce, perché lì la foto è piena e una copia si vedrebbe. Una foto
   già tagliata a 480×282, senza originale, la prende con `--solo-sfumatura FOTO NOME`.
2. **Lo script**, dalla radice del repository:
   `python3 .claude/skills/foto-carta/foto-carta.py ORIGINALE TESTA_Y PIEDI_Y CENTRO_X NOME`.
   L'inquadratura è nello script, con il perché delle misure: il soggetto al 72% della larghezza, la testa al 12%
   dell'altezza, i fianchi al 58%, e nessuna striscia vuota a destra. Il filtro è il bianco e nero scurito, con il
   lato sinistro che sfuma nel nero. Esce `src/main/resources/static/img/home/NOME.webp`, 480×282, pochi KB.
3. **Un nome nuovo, sempre.** Le immagini restano in cache un anno senza impronta nel nome
   (`src/main/resources/static/CLAUDE.md`): ridisegnare un file con lo stesso nome lascia la foto vecchia sui
   telefoni. Il file vecchio si toglie.
4. **La regola nel foglio di stile**: `.week-plan[data-photo="run"]::before` per la prima foto della disciplina, e
   `[data-variant="N"]` per le altre (scelte a caso, `PhotoDeck`, che sa quante sono). **Se la foto mostra una donna**, il suo numero va in
   `PhotoDeck.WITH_A_WOMAN`: un'atleta vede quelle, un atleta le altre (03/10). Le prove che nominano i file:
   `TheRunCardHasItsPhotoTest`, `TheRunPhotoChangesTest`.
5. **Guardarla nelle due carte**, quella di una seduta chiusa (si vede il 62% alto della foto) e quella aperta (l'87%;
   era la carta della gara, che dal 01/11 ha le medaglie per ogni disciplina, `gara-medaglie.webp`), a 360 e 390 (skill `controllo-ui`). La testa intera, il soggetto fra la fine del nome e la freccia.
   **E la testa in cima alla carta chiusa** (Luca, 08/10, con i ritagli di palestra e corsa): la cima della testa a circa 5 punti dal
   bordo alto, intera. Si regola con `--foto-y` nella regola della foto (quanto la foto scorre in su nella sua casella: 0% ferma, 100%
   52 punti a 390), una per foto, perché le teste non stanno tutte alla stessa altezza; dove sopra la testa c'è il gesto (la palla, il
   bilanciere) conta il gesto. `docs/DECISIONI.md` 2026-10-08 (17).

**Un primo piano si inquadra dal viso** (03/10, «le foto sono tagliate male»): `foto-carta.py ORIGINALE --viso TESTA_Y
MENTO_Y CENTRO_X NOME`. Il viso esce alto il 16% della foto, con la testa al 12% come nelle altre: nella seduta chiusa si
vede intero e della stessa grandezza. Se il viso sta sul bordo destro dello scatto, la foto non si puo' inquadrare come le
altre (il muro dell'OCR): si scarta. Lo script toglie da solo la cornice bianca o nera di uno screenshot, che riflessa nello
sfondo generato diventava una riga.

**Quando sotto il viso c'e' la cosa che dice lo sport** (il manubrio della palestra, 06/10: «non si capisce il soggetto della
foto»): `foto-carta.py ORIGINALE --fino-a TESTA_Y FONDO_Y CENTRO_X NOME`, con FONDO_Y il punto piu' basso che deve vedersi nella
carta chiusa. La testa resta al 12% e FONDO_Y va al 48%; lo sfondo si genera anche a destra, se lo scatto e' stretto, e sopra la
testa va il buio invece del riflesso. Si usa quando il primo piano o il corpo intero lasciano fuori la cosa: non per tutte.

**Guardarle tutte insieme**, nella carta chiusa di una seduta: e' quella che ne mostra meno, e dove un viso tagliato si vede.

**I toni sono gli stessi in tutte** (03/10, «i mezzitoni e i neri devono essere uguali»): lo script misura la foto sulla
parte che la carta mostra e porta il nero a 8, le luci a 185 e la mediana del soggetto verso 92 (dal 03/10: prima troppo scure, poi un po' troppo chiare) (`toned`). Non serve
scurire o schiarire a mano: si guarda la griglia delle carte chiuse, e se una foto stona, si sistema la regola, non la foto.

