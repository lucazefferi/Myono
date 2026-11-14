# Il video POV di una giornata (09-12/11)

Un Reel POV per Instagram per chi si allena sul serio e intanto lavora: una giornata di Luca dalla sveglia alla sera,
montata a blocchi. Luca gira e taglia le clip, sceglie l'ordine e scrive le scritte; Claude monta. I video non stanno
qui, perché sono troppo pesanti: i blocchi finiti li ha Luca, e la cartella della sessione si cancella. Qui ci sono lo
script e la ricetta di ogni blocco, per rifarlo o ripartire.

L'attacco, dal 12/11, è *«POV: / Ti alleni con Myono / mentre gestisci posto fisso / e progetti personali»*. Prima era
*«POV: stai creando una startup mentre concili allenamento e posto fisso»*, e Luca l'ha cambiato: *«troppo focus su
startup piuttosto che allenamento e lavoro. Noi vogliamo che guardi chi gestisce allenamento e lavoro principalmente»*.
In mezzo è passata, per poco, *«POV: / Sei un atleta ibrido, / con posto fisso e progetti personali»*. La startup resta
nella storia, la sera, con il CTO e gli investitori.

## A che punto è

Il montaggio è finito (10/11): 1 minuto e 17 secondi, con la sveglia e «Good Love» (sotto).

| Blocco | Durata | Cosa c'è di particolare |
|---|---|---|
| 1 - colazione e programma | 16,7 s | apre dal nero con la sveglia; la foto al piatto (1-09) e il risultato dei macro (1-10) ingrandito 2,2 volte, più definito e rallentato all'80% (il fermo immagine sembrava un blocco); il check-up rigirato (1-11) |
| 2 - vestiti e viaggio | 14,4 s | una clip per momento; il vestito nuovo (2-05) resta dopo lo schiocco di dita della 2-04, che senza non aveva più senso |
| 3 - palestra | 14,1 s | le ripetizioni al rallentatore perché era «troppo veloce e nevrotico»; 2 ripetizioni di lat machine, 3 di leg extension; «10:04 Prepariamoci» resta anche sulle cuffie (3-04), senza la sua scritta (Luca, 12/11) |
| 4 - pranzo lavoro | 12,2 s | senza il pranzo: «Tempo di una doccia al volo e poi» / «a lavoro», e poi la battuta sul pranzo caricato su Myono |
| 5 - investitori e casa | 19,1 s | chiude nel nero con il cartello; le persone inquadrate hanno dato il consenso (Luca, 10/11) |

**I tagli per la durata (10/11)**, chiesti da Luca *«mantenendo storytelling e esposizione dell'app»*: via i doppioni (una
clip per momento), una ripetizione di lat machine, il pranzo, «E ora…»; da 1:37 a 1:16. Non si tocca nessuna clip in cui si
vede l'app, né gli snodi della storia. Sotto il minuto si dovrebbe togliere un pezzo intero di giornata, e il gancio
(«tutto in un giorno») non reggerebbe più.

**La canzone è «Good Love»** (Hannah Laing e RoRo, Extended Mix), comprata da Luca su Beatport il 10/11; il file non sta
qui. Va a 140 battiti esatti come la griglia dei tagli, e `canzone.sh` la mette sotto il montaggio.
- **Parte su «I got good loving for you»**: la voce attacca a 54,5 s della canzone, quattro decimi prima della battuta 32, e
  cade a 3,03 s del video. La canzone però parte quasi subito, a 0,2 s, bassissima (-30 dB) sotto la sveglia, e da lì
  sale per tutto l'attacco a curva esponenziale, piano all'inizio e sempre più in fretta, fino al volume pieno a 4,27 s,
  due battiti dopo che ci si alza (Luca, 13/11: *«fallo partire quasi subito, bassissimo di volume»*, poi *«deve salire
  un po' prima, gradualmente ma esponenzialmente»*). Prima la canzone taceva fino alla voce: con 0,05 s di sfumatura
  l'ingresso era *«un pugno in un occhio»* (12/11), e una prova ferma bassa fino alla voce e poi su di colpo saliva
  troppo tardi.
- **Senza il basso dell'intro**: sotto la sveglia e nei quattro decimi prima della battuta 32 c'è ancora la cassa dell'intro, e si toglie con un
  passa-alto a 200 Hz (Luca, 10/11: *«rimuovere il basso dall'intro e far partire con "I got good loving for you"»*). Dalla
  battuta 32, quando ci si alza dal letto (3,43 s), la canzone torna intera, con 20 ms di raccordo.
- **Scartate prima**:
  - il primo drop quando ci si alza, con dissolvenze lunghe o brevi: «troppo forte», «troppo sfumata», e poi i bassi per
    tutto il reel, *«che stanca»*;
  - la canzone che sale da sotto la sveglia con la cassa dell'intro, che spariva proprio quando ci si alza: «orribile»;
  - la seconda parte cantata (battute 78-96): «non mi piace».
- **Il drop arriva in palestra**: battuta 48, 16 battute dopo la 32, a 30,86 s, sul primo taglio del blocco 3. Per farlo
  coincidere, l'ultima clip del blocco 2 (2-11) è più corta di un mezzo battito.
- **È 3 dB sotto**, perché è masterizzata fortissima e il limitatore la schiacciava.
- **Poi la storia e la canzone vanno insieme**: la parte cantata su risveglio, colazione e viaggio, il drop dalla palestra
  alla sera, e sul cartello comincia la pausa morbida, che sfuma.
- **La sveglia si prende dal montaggio senza canzone**: presa dal video con la musica generata, sotto «Good Love» finiva
  anche quella.
- **Il limitatore di ffmpeg va usato con `level=false`**: di serie rialza tutto a 0 dB, e il primo mix usciva saturo.

**La musica generata** (`musica.py`: hard dance a 140 battiti in fa minore, senza diritti) è stata provata e scartata da
Luca. Fino al 10/11 la metteva sotto `unisci.sh`, che adesso unisce solo i blocchi.

**Le dissolvenze e il finale stanno già nei blocchi** (`opzioni.json`), e toccano solo l'immagine: le scritte restano sopra,
nitide (Luca, 10/11: *«Alla prossima lascialo sopra la dissolvenza, idem il titolo della clip 1-01»*).
- Il blocco 1 apre dal nero in 3 battiti (1,29 s).
- Il blocco 5 chiude nel nero in 3 battiti, poi 1,5 s di nero pieno. Mentre l'immagine sparisce entra da destra, in tre
  mezzi battiti, il cartello di marketing (*«dobbiamo fare marketing non content puro»*), come l'ultima slide del
  carosello: il logo magenta-ciano, l'occhiello «— BETA PRIVATA —», il titolo «Candidati tramite link in bio.» e la riga
  ciano «Posti limitati.», in Jost. Fino al 14/11 diceva «Scrivi “BETA” nei commenti.», «Accesso in DM.» e il sito:
  Luca ha messo un form nel link del profilo, e non voleva un invito a commentare con i commenti vuoti sotto (*«è brutto
  se vedi che nessuno commenta»*). Il cartello parte da 550 px, sopra la fascia bassa delle zone sicure: da 700, com'era
  prima, le ultime righe ci finivano dentro. Un indirizzo fisso su tutto il video no: in basso a destra lo coprono i
  comandi di Instagram, nel video non si clicca, e toglie al POV l'aria autentica; il link cliccabile va in bio.

Il file della canzone lo compra Luca, su Beatport o iTunes: da Spotify non esce. Metterla dentro al video è una scelta di
Luca per questo Reel (10/11: account piccolo, nessun introito). La regola di [`COMUNICAZIONE.md`](../COMUNICAZIONE.md) sulla
musica resta per tutto il resto.

## Le regole del montaggio

Decise clip per clip con Luca:
- **Il formato è 1080×1920 a 50 fotogrammi.** Una clip più larga riempie il verticale tagliando i lati; una girata con il
  telefono ruotato si raddrizza da sola.
- **Le durate sono quelle di Luca** (*«se le fai tutte di un secondo perde il senso»*). Ogni taglio va solo sul mezzo
  battito più vicino della canzone, a 140 battiti: al più 0,107 s, tolti in coda o con la clip rallentata appena. I
  fotogrammi si arrotondano sul tempo cumulativo (un mezzo battito sono 10,7 fotogrammi a 50 al secondo): arrotondando
  clip per clip lo scarto si sommava, e al blocco 5 i tagli erano un terzo di battito fuori tempo.
- **I numeri delle clip non cambiano mai:** blocco-numero, nell'ordine d'arrivo (`4-10` è arrivata dopo). L'ordine del
  montaggio sta in `ordine.txt`, e una clip tolta resta nella cartella.
- **Le zone sicure del Reel**: niente scritte nei primi 270 px, negli ultimi 672 e nei 65 di ogni lato, dove Instagram
  mette i suoi comandi, il nome, la didascalia e l'audio. Sono i numeri di Meta (14%, 35% e 6%), pubblicati per le
  inserzioni: per i Reel normali non ce ne sono di ufficiali, e si prendono i più prudenti. Alcune guide dicono anche
  che il feed mostra il Reel tagliato a 4:5, cioè senza i primi e gli ultimi 285 px; non è confermato.
- **Le scritte** sono bianche, centrate, in alto: cominciano a 290 px dal bordo, sotto la fascia dei comandi. Fino al
  10/11 erano a 100 px, dove le aveva disegnate Luca: quando sono state confrontate con le zone sicure, le prime righe ci
  cadevano dentro (il gancio del blocco 1 andava da 113 a 482 px), e Luca le ha fatte spostare. Più in basso, in due
  clip coprivano il logo Myono nell'intestazione dell'app, e lì si è spostata l'inquadratura: la 1-10 scende di 110 px
  (lo zoom passa da [525, 660] a [525, 610]), e la 3-16 è ingrandita 1,3 volte con il centro in alto.
  - Il carattere è Inter, il pulito «da Instagram».
  - Una parola fra asterischi (`*Myono*`) va nella sfumatura del marchio, dal magenta al viola al ciano lungo la parola,
    come nel logo e nella copertina. C'è solo nell'attacco: il 13/11 Luca l'ha voluta prima su ogni «Myono», poi
    *«lascia solo la prima slide con Myono colorato, le altre lascialo bianco»*. Il resto è bianco.
  - Le righe vanno a capo bilanciate, senza una parola sola in fondo. Un «\n» nel testo va a capo lì: l'attacco ha
    «POV:» da solo sulla prima riga, come l'ha scritto Luca, e va a capo dove lo dice il senso, perché il
    bilanciamento spezzava «posto / fisso».
  - Gli stili sono quattro:
    - il gancio del POV, 600 a 54 px;
    - l'ora, 800 a 56;
    - la voce, 700 a 64;
    - la nota fra parentesi, 600 a 48.
  - Per leggerle anche sul tavolo chiaro hanno due ombre e una sfumatura scura solo dietro le scritte: sale nei 160 px
    sopra la prima riga e scende nei 160 sotto l'ultima. Prima partiva dal bordo, e con le scritte più in basso avrebbe
    scurito mezzo schermo.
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

Con i cinque blocchi finiti in `blocchi/`, dalla cartella di lavoro (quella con `blocchi/`, `unico/` e `musica/`):

```
bash unisci.sh                  # il montaggio a qualità piena, senza canzone
bash canzone.sh <goodlove.mp3> "unico/Myono POV - montaggio senza canzone.mp4" \
     "unico/Myono POV - montaggio senza canzone.mp4" "unico/Myono POV - Good Love (qualità piena).mp4"
bash hevc.sh [media] [alta]     # le versioni HEVC, dal montaggio e dal mix che canzone.sh lascia in musica/
```

Le versioni da consegnare sono tre, tutte 1080×1920:
- **la qualità piena**: H.264 a 50 fotogrammi, intorno agli 87 MB;
- **l'HEVC media**: 30 fotogrammi, sotto i 28 MB, e Luca la salva anche dall'app;
- **l'HEVC alta**: intorno ai 50 MB.

Quella leggera in H.264 a 2,2 Mbit/s era «veramente pietosa» (Luca, 10/11). Dal PC i file grandi arrivano al telefono
intatti con Telegram, mandati «come file»; su Instagram va attivato «Carica alla massima qualità».

**La copertina** (13/11) la fa `copertina.py`: il fotogramma della palestra con l'app in mano (3-09, al 30% della clip),
scurito sopra, e l'attacco in Jost con «Myono» nella sfumatura del marchio. Il testo sta fra 300 e 690 px, dentro la
fascia che la griglia del profilo a 3:4 non taglia. Si è scelta la palestra con l'app perché sul profilo il post con la
schermata della Home ha fatto 875 visualizzazioni e la foto senza app 132.

## Lo spot «atleta ibrido» (10/11)

Lo spot di 19 s girato prima del cambio di nome (576×1024, con il cartello finale di «Hybrx» e la data del 30 novembre), rifatto
nel marchio con `spot.py`. Luca: *«una versione solo con dissolvenza a nero finale con logo e copy [...] del carosello, e
una uguale con l'aggiunta delle scritte con colori e font e risoluzione migliore»*.
- **Il girato** si porta a 1080×1920, con un filo di definizione e i colori ripresi, e si taglia a 13,2 s, dove lo spot
  vecchio comincia ad andare verso il cartello Hybrx. La musica resta e sfuma alla fine.
- **Il finale** (tutte e due le versioni): dissolvenza al nero e il cartello che entra da destra: il logo, «— BETA PRIVATA
  LIMITATA (30 POSTI) —» e «Candidati dal link in bio.». In tutto 16,8 s. Fino al 14/11 erano le parole dell'ultima slide
  del carosello, con 50 posti, «Scrivi “BETA” nei commenti.» e «Ti invieremo il link di accesso in DM.»: i posti sono
  scesi a 30 e l'invito è passato al form, come nel POV.
- **Le scritte** (versione B) sono le tre dello spot, rifatte a 1080 in Jost 600, bianche, con le parole chiave nella
  sfumatura magenta-viola-ciano, e un velo scuro leggero dietro, come nel POV: «Sei un *atleta ibrido*.» in basso;
  «ALLENAMENTO · ALIMENTAZIONE · RECUPERO» e «*Myono* è il tuo coach con AI integrata.» sul telefono; «Il piano costruito
  *per te*.» sulla corsa. Il nome ora ha la maiuscola: nello spot vecchio era «myono».
