# Il video POV di una giornata (09-10/11)

Un Reel POV per Instagram: *«POV: vuoi fondare una startup mentre cerchi di conciliare allenamento e posto fisso»*, una
giornata di Luca dalla sveglia alla sera, montata a blocchi. Luca gira e taglia le clip, sceglie l'ordine e scrive le
scritte; Claude monta. I video non stanno qui, perché sono troppo pesanti: i blocchi finiti li ha Luca, e la cartella della
sessione si cancella. Qui ci sono lo script e la ricetta di ogni blocco, per rifarlo o ripartire.

## A che punto è

| Blocco | Stato |
|---|---|
| 1 - colazione e programma | finito (23,1 s) |
| 2 - vestiti e viaggio | finito (19,5 s) |
| 3 - palestra | da girare (10/11) |
| 4 - pranzo lavoro | finito (19,7 s) |
| 5 - investitori e casa | finito (20,4 s); le persone inquadrate hanno dato il consenso (Luca, 10/11) |

**Il montaggio finale** incolla i blocchi in ordine, 1-2-3-4-5, e aggiunge solo lì:
- la sveglia all'inizio, con la dissolvenza dal nero;
- la dissolvenza al nero alla fine;
- la canzone sotto a tutto: «Good Love» di Hannah Laing e RoRo, la versione originale a 140 battiti.

Il file della canzone lo compra Luca, su Beatport o iTunes: da Spotify non esce. Metterla dentro al video è una scelta di
Luca per questo Reel (10/11: account piccolo, nessun introito). La regola di [`COMUNICAZIONE.md`](../COMUNICAZIONE.md) sulla
musica resta per tutto il resto.

## Le regole del montaggio

Decise clip per clip con Luca:
- **Il formato è 1080×1920 a 50 fotogrammi.** Una clip più larga riempie il verticale tagliando i lati; una girata con il
  telefono ruotato si raddrizza da sola.
- **Le durate sono quelle di Luca** (*«se le fai tutte di un secondo perde il senso»*). Ogni taglio va solo sul mezzo
  battito più vicino della canzone, a 140 battiti: al più 0,107 s, tolti in coda o con la clip rallentata appena.
- **I numeri delle clip non cambiano mai:** blocco-numero, nell'ordine d'arrivo (`4-10` è arrivata dopo). L'ordine del
  montaggio sta in `ordine.txt`, e una clip tolta resta nella cartella.
- **Le scritte** sono bianche, centrate, in alto: cominciano a 100 px dal bordo, dove le ha disegnate Luca.
  - Il carattere è Inter, il pulito «da Instagram».
  - Le righe vanno a capo bilanciate, senza una parola sola in fondo.
  - Gli stili sono quattro:
    - il gancio del POV, 600 a 54 px;
    - l'ora, 800 a 56;
    - la voce, 700 a 64;
    - la nota fra parentesi, 600 a 48.
  - Per leggerle anche sul tavolo chiaro hanno due ombre e una sfumatura scura dall'alto, solo dietro le scritte.
  - Le emoji sono quelle a colori di Noto: sull'iPhone si vedono nel disegno di Apple.
  - Una scritta che vale per più clip resta ferma sul cambio di clip.
  - Una frase che continua la precedente comincia minuscola («e poi» / «pranzo proteico»).
- **Le anteprime** (720p, con il numero della clip in alto a sinistra) e le copertine numerate si chiamano con il nome del
  blocco. Ogni volta si mandano tutte, non solo quella in corso (Luca: *«Manda sempre tutte le anteprime già fatte»*).
- **Il blocco finito**, senza numeri, sta sotto i 28 MB: il limite dei file nell'app è 30 MB, e se la macchina si
  cancella Luca lo rimanda. Lo script abbassa la qualità di un gradino finché ci sta.

## Come si rifà

Ogni blocco è una cartella con `clip/` (i video, che qui non ci sono), `testi.json`, `nome.txt` e, se l'ordine non è
quello d'arrivo, `ordine.txt`. Poi:

```
INTER_DIR=<cartella package/files di @fontsource/inter 5.1.0> python3 -I blocco.py <cartella> [--finale "<file>.mp4"]
```

Servono `ffmpeg`, Pillow e il carattere Noto Color Emoji. Le clip devono stare sotto i 30 MB: dall'iPhone, il comando
rapido «Codifica file multimediale» a 1920×1080 le riduce senza cambiarne la durata.
