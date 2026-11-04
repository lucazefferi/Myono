# Logo «myono» - la parola, versione del 30/10

La parola «myono» (senza l'anello e senza la riga sotto) in sei varianti di colore, disegnata con Luca il 30/10/2026. **Non è
nell'applicazione**: il nome dell'app resta «Hybrx» finché Luca non decide (`docs/lavoro/DA-FARE.md`), e questi file stanno qui perché le
altre sessioni li possano vedere e partire da loro. Non sono serviti dal sito: non stanno in `static/`.

Su altre versioni (con l'anello, con la riga «TRAIN / NUTRITION / HEALTH / AI», i nomi «myoto», «myoko», «monvo», «myondo») si è
ragionato e sono state mostrate a Luca nella sessione, ma **non sono qui**: la scelta fatta è questa.

## Le versioni per il rebranding (04/11)

Luca, 04/11: *«Metti versione C dell'app e favicon nel documento e versione 7 del logo come versioni per il rebranding»*. Sono:
- **il logo**: `angoli/myono-angoli-7.svg`;
- **l'icona dell'app**: `icona/myono-icona.svg`, la versione C;
- **la favicon**: `icona/favicon-16`, `-32`, `-48` e `-64`.

Il piano del cambio di nome, cioè dove compare «Hybrx», l'ordine dei passi e chi fa cosa, è in
[`../REBRANDING.md`](../REBRANDING.md).

## I file

Vettoriali, fondo trasparente, lettere tracciate come forme (non servono font). Il gradiente va dal colore principale al dettaglio da
sinistra a destra.

| Variante | Colori (principale → dettaglio) | File |
|---|---|---|
| originale | `#e92fc9` → `#9749ec` → `#66d4ea` (il gradiente dell'immagine di Luca) | `myono-originale.svg` |
| rosa-ciano | `#ff009f` → `#39cdfe` (il default dell'app) | `myono-rosa-ciano.svg` |
| atomic | `#ff5c23` → `#c8f3ff` | `myono-atomic.svg` |
| chrome | `#5f2cff` → `#dff6ff` | `myono-chrome.svg` |
| neon | `#39ff14` → `#2d7bff` | `myono-neon.svg` |
| tiffany | `#14c8bf` → `#ff8a7a` | `myono-tiffany.svg` |

`confronto.jpg` le mostra tutte, una sopra l'altra, su fondo scuro.

## Le regole del disegno (decise con Luca)

Lo spazio è quello dell'immagine corretta a mano (1290 px di larghezza); le misure sono scritte nei tracciati.

- **Lettere minuscole.** Altezza della x 120 (da 113 a 233), spessore dei tratti 35,5, vuoto interno 74 per ogni arco.
- **Le curve sono smussate, non tonde: «m», «n», «o» e il fondo della «y» sono rettangoli con gli angoli arrotondati.** Angoli
  esterni di raggio 38, angoli del vuoto di raggio 19; spessore in alto e in basso 33, ai lati 35,5. Niente semicerchi e niente ovali.
- **La «m» è due «n» identiche (145 di larghezza) sovrapposte sull'asta centrale**, senza stanghette che sporgono in cima.
- **La «y» è una «u» di 145** con il fondo piatto e smussato e la gamba corta al centro, larga come le aste e raccordata al fondo con
  due raccordi concavi di raggio 9.
- **«o» e «n» larghe 145** come la «y». La «m» è larga 254,5.
- **Spaziatura ottica:** 17 fra due bordi dritti, 13 fra dritto e tondo, 9 fra due tondi.

## Gli angoli retti (04/11)

Il 04/11 Luca ha chiesto di provare alcuni angoli retti al posto di quelli tondi, segnandoli su una cattura. Delle prove tiene tre
versioni accanto alla parola com'è oggi (*«lascia base, 1b e 4»*, e poi la 7, *«solo la o finale con angolo retto alto dx e
bordo curvo»*). Sono in `angoli/`, nel gradiente rosa-ciano, e `angoli/confronto.jpg` le mette sotto la parola com'è oggi. In
tutte e tre è retto solo il bordo esterno: il vuoto resta curvo, di raggio 19, come in tutte le altre lettere.

| Versione | Cosa cambia | File |
|---|---|---|
| 1b | in alto a sinistra della «m» e in alto a destra dell'ultima «o»: una cornice della parola | `angoli/myono-angoli-1b.svg` |
| 4 | in alto a destra di «m», «o», «n» e dell'ultima «o»: un tratto di ogni lettera | `angoli/myono-angoli-4.svg` |
| 7 | solo in alto a destra dell'ultima «o»: un segno solo, dove la parola finisce | `angoli/myono-angoli-7.svg` |

Le altre prove non sono qui. La 1 aveva gli stessi angoli della 1b retti per tutto lo spessore, anche nel vuoto: Luca l'ha tolta.
La 2 e la 3 erano gli angoli in alto a destra di ogni lettera e la diagonale (in alto a sinistra della «m», in basso a destra
dell'ultima «o»), retti tutto lo spessore. La 5 e la 6 avevano gli angoli retti ai due lati della «y». Le sei varianti di colore qui
sopra restano con tutti gli angoli tondi finché la scelta non è fatta.

## L'icona e la favicon (04/11)

Luca, 04/11: l'icona non avrà la parola, ma un simbolo: *«Fai un mock della o finale con angolo retto con gradiente di colore come
questo»*, con la cattura di un'icona scura con l'anello sfumato. Il simbolo è l'ultima «o» della 7: il bordo esterno in alto a
destra retto, il vuoto curvo. Sta in `icona/`, e `icona/anteprima.jpg` lo mostra come icona dell'app, come favicon e in una scheda
del browser, chiara e scura. Le tavole `icona/tavola-*.jpg` mostrano l'icona dell'app con più spazio: in grande, alle misure vere di un
iPhone (60, 40, 29 e 20 punti) e in una schermata Home scura e una chiara, fra icone generiche.

| File | Cos'è |
|---|---|
| `icona/myono-icona.svg` | l'icona dell'app (iPhone, Android, la webapp aggiunta alla schermata Home): la tessera scura e la «o» larga il 65% della tessera. La luce l'ha chiesta Luca *«più marcata»*: il bordo della tessera la prende dall'alto, e la «o» getta luce colorata sulla tessera. Attorno alla «o», fuori e dentro il vuoto, c'è un alone largo. Il distacco fra la lettera e l'alone è un'ombra netta, spostata di 3,5 unità in basso e sfumata poco (la versione C del 04/11): la «o» sembra appena sollevata e, con la luce dall'alto, proietta un'ombra sull'alone, sotto il bordo di fuori e, dentro il vuoto, sotto il tratto in alto (*«il distacco trattalo come un ombra in modo che la O sembri leggermente staccata dallo sfondo e proietti una leggerissima ombra sull'alone sotto»*). Prima era un filo scuro uguale tutto attorno, e la richiesta era stata *«ancora meno distacco e più gradiente tra nero e colore alone»*. Prima c'era un bagliore stretto, attaccato al bordo, che lo faceva sembrare sfocato (*«sembra sempre sfocata, fai o netta e il bagliore dietro allargalo in modo da creare distacco visivo percettibile»*, poi *«distacca ancora un pelo il bagliore»*). Il bordo della faccia si accende in alto, quello del vuoto in basso. Sulla faccia non c'è nessuna patina, solo il gradiente: una luce chiara sopra spegneva i colori (*«colori più accesi come erano prima»*, poi *«i bordi chiari sulla O devono rimanere, non deve avere la patina sopra»*). La «o» è piatta: lo spessore, con la sua ombra, è stato provato e tolto (*«elimina lo spessore della o»*). Accanto alla C sono state provate la B (un bordino scuro netto tutto attorno, anche nel vuoto, più spesso sotto) e la D (il vuoto scuro come la tessera, l'alone solo fuori, un contorno netto). Luca ha scelto la C |
| `icona/favicon-16`, `-32`, `-48`, `-64` (`.svg` e `.png`) | la favicon della landing e della webapp: la stessa tessera con la «o» larga circa l'80%, senza la luce e senza il rilievo, che a quelle misure impastano la lettera. **Una per misura, disegnata sulla griglia dei pixel**: ogni lato dritto cade sul confine di un pixel. La prima, un vettoriale solo rimpicciolito, aveva i lati a metà fra due pixel e i bordi sfocati (Luca: *«mi sembrano un po' sfocati i bordi della favicon»*). Dietro la «o» c'è un alone rotondo viola leggerissimo, che si vede soprattutto nel vuoto. Su uno schermo retina la scheda del browser usa quella da 32 al posto di quella da 16 |

Il gradiente non è quello della parola, che va da sinistra a destra: va in diagonale, dal rosa in basso a sinistra al ciano in alto
a destra passando dal viola (`#e9398a`, `#d932b0`, `#b041dd`, `#8a55ec`, `#6697f4`, `#69e2ff`), con i colori presi dalla cattura di
Luca. Così il ciano più chiaro cade sull'angolo retto.

Non è un'icona pronta per gli store: iOS e Android vogliono il quadrato pieno, senza gli angoli della tessera, che li taglia il
telefono, e in più misure. Le icone di oggi sono quelle di Hybrx (`mobile/`, `static/`).

## Cosa non è fatto

- Non c'è la versione che segue la palette scelta dall'atleta (servirebbero due livelli, come il marchio di oggi, `brand.html`):
  una variante per palette basta per un mock, non per l'app.
- Non c'è il glifo (l'anello con i due tagli): Luca ha chiesto il solo nome. Se torna, va ridisegnato per questa parola.
- Il cambio di nome nell'app (icone, manifesto, pagine legali, testi, indirizzi) è una decisione di Luca.
