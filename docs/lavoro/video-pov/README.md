# Il video POV di una giornata (09-10/11)

Un Reel POV per Instagram: *«POV: vuoi fondare una startup mentre cerchi di conciliare allenamento e posto fisso»*, una
giornata di Luca dalla sveglia alla sera, montata a blocchi. Luca gira e taglia le clip, sceglie l'ordine e scrive le
scritte; Claude monta. I video non stanno qui, perché sono troppo pesanti: i blocchi finiti li ha Luca, e la cartella della
sessione si cancella. Qui ci sono lo script e la ricetta di ogni blocco, per rifarlo o ripartire.

## A che punto è

I cinque blocchi sono finiti (10/11), in tutto 1 minuto e 33 secondi:

| Blocco | Durata | Cosa c'è di particolare |
|---|---|---|
| 1 - colazione e programma | 20,4 s | apre dal nero con la sveglia; la foto al piatto (1-09) e il risultato dei macro (1-10) ingrandito 2,2 volte, più definito e fermo 0,8 s sull'ultimo fotogramma; il check-up rigirato (1-11) |
| 2 - vestiti e viaggio | 17,6 s | l'armadio (2-04) accorciato a 2 s |
| 3 - palestra | 16,7 s | girato il 10/11; le ripetizioni al rallentatore (lat machine e bicipiti all'80%, leg extension al 90%, il telefono e l'uscita all'85%) perché era «troppo veloce e nevrotico» |
| 4 - pranzo lavoro | 18,0 s | la macchina accorciata |
| 5 - investitori e casa | 21,9 s | chiude nel nero con il cartello; le persone inquadrate hanno dato il consenso (Luca, 10/11) |

**Il montaggio finale** incolla i blocchi in ordine, 1-2-3-4-5, e mette sotto a tutto la canzone: «Good Love» di Hannah
Laing e RoRo, la versione originale a 140 battiti.

**La sveglia sta già nel blocco 1** (Luca, 10/11: *«suono della sveglia nella 1-01, contestuale alla dissolvenza»*): un
«bip-bip-bip-bip» da comodino generato dallo script (niente diritti), quattro bip in un battito e un battito di pausa, per due
battute dal primo fotogramma; picco a circa -10 dBFS (Luca: *«abbassala un po', poi regoliamo tutto assieme alla
canzone»*). È l'unico audio dei blocchi: quello delle clip non entra mai.

**I tagli (10/11), approvati.** Luca: *«crea anteprime coi tagli che consigli [...] forse solo la macchina si può
accorciare»*, poi *«mi sembra vada tutto bene»*. Solo dove la durata non serviva al racconto:
- **1-01:** da 9,6 a 5,4 s. Restano il letto con la sveglia (0-2,79 s, un mezzo battito in più perché il titolo è lungo) e il
  momento in cui ci si alza (7,15-9,72 s); salta il buio in mezzo.
- **La macchina nel blocco 4:** la 4-08 (la Lanterna) e la 4-09 (l'arrivo) da 2,6 a 1,7 s. La 4-06 e la 4-07 non si
  toccano: la loro scritta lunga ha bisogno di tutti e 4 i secondi.

**Le dissolvenze e il finale stanno già nei blocchi** (`opzioni.json`), e toccano solo l'immagine: le scritte restano sopra,
nitide (Luca, 10/11: *«Alla prossima lascialo sopra la dissolvenza, idem il titolo della clip 1-01»*).
- Il blocco 1 apre dal nero in 3 battiti (1,29 s).
- Il blocco 5 chiude nel nero in 3 battiti, poi 1,5 s di nero pieno. Mentre l'immagine sparisce entra da destra, in tre
  mezzi battiti, il cartello di marketing (*«dobbiamo fare marketing non content puro»*), come l'ultima slide del
  carosello: il logo magenta-ciano, l'occhiello «— BETA PRIVATA —», il titolo «Scrivi “BETA” nei commenti.», la riga
  ciano «Accesso in DM.» e, piccolo e grigio, «www.myono.it», in Jost. Il sito il 10/11 non risponde ancora: Luca lo mette
  online prima di pubblicare il Reel. Un indirizzo fisso su tutto il video no: in basso a destra lo coprono i comandi di
  Instagram, nel video non si clicca, e toglie al POV l'aria autentica; il link cliccabile va in bio e nella didascalia.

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
- **Gli effetti su una clip** (`opzioni.json`, «effetti»): «zoom» [cx, cy, volte] ingrandisce attorno a un punto, «nitido»
  alza la definizione, «ferma» tiene l'ultimo fotogramma, «lento» rallenta (0,8 = all'80%). Servono a far leggere lo
  schermo del telefono e a dare respiro alle ripetizioni.
- **Le anteprime** (720p, con il numero della clip in alto a sinistra) e le copertine numerate si chiamano con il nome del
  blocco. Ogni volta si mandano tutte, non solo quella in corso (Luca: *«Manda sempre tutte le anteprime già fatte»*).
- **Il blocco finito**, senza numeri, sta sotto i 28 MB: il limite dei file nell'app è 30 MB, e se la macchina si
  cancella Luca lo rimanda. Lo script abbassa la qualità di un gradino finché ci sta.

## Come si rifà

Ogni blocco è una cartella con `clip/` (i video, che qui non ci sono), `testi.json`, `nome.txt` e, se l'ordine non è
quello d'arrivo, `ordine.txt`. Una voce dell'ordine può dire il tratto della clip, in secondi: `1-01@7.15-9.72`. Poi:

```
INTER_DIR=<cartella package/files di @fontsource/inter 5.1.0> python3 -I blocco.py <cartella> [--finale "<file>.mp4"]
```

Servono `ffmpeg`, Pillow e il carattere Noto Color Emoji; per il cartello, Jost (`@fontsource/jost` 5.1.0, la cartella
in `JOST_DIR`) e il logo `../logo-myono/ufficiale/myono-rosa-4000.png` (in `LOGO`). Le clip devono stare sotto i 30 MB: dall'iPhone, il comando
rapido «Codifica file multimediale» a 1920×1080 le riduce senza cambiarne la durata.

## Lo spot «atleta ibrido» (10/11)

Lo spot di 19 s girato prima del cambio di nome (576×1024, con il cartello finale di «Hybrx» e la data del 30 novembre), rifatto
nel marchio con `spot.py`. Luca: *«una versione solo con dissolvenza a nero finale con logo e copy [...] del carosello, e
una uguale con l'aggiunta delle scritte con colori e font e risoluzione migliore»*.
- **Il girato** si porta a 1080×1920, con un filo di definizione e i colori ripresi, e si taglia a 13,2 s, dove lo spot
  vecchio comincia ad andare verso il cartello Hybrx. La musica resta e sfuma alla fine.
- **Il finale** (tutte e due le versioni): dissolvenza al nero e il cartello che entra da destra con le parole dell'ultima
  slide del carosello: il logo, «— BETA PRIVATA LIMITATA (50 POSTI) —», «Scrivi “BETA” nei commenti.», «Ti invieremo il
  link di accesso in DM.». In tutto 16,8 s.
- **Le scritte** (versione B) sono le tre dello spot, rifatte a 1080 in Jost 600, bianche, con le parole chiave nella
  sfumatura magenta-viola-ciano, e un velo scuro leggero dietro, come nel POV: «Sei un *atleta ibrido*.» in basso;
  «ALLENAMENTO · ALIMENTAZIONE · RECUPERO» e «*Myono* è il tuo coach con AI integrata.» sul telefono; «Il piano costruito
  *per te*.» sulla corsa. Il nome ora ha la maiuscola: nello spot vecchio era «myono».
