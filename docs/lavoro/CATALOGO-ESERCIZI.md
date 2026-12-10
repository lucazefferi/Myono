# Il catalogo degli esercizi, e la scheda costruita come la costruirebbe un personal trainer

**Registro di lavoro. Scritto il 04/10/2026, rivisto con un architetto lo stesso giorno, in implementazione dal
04/10** (Luca: *«quando hai tutto, inizia l'implementazione; finita quella fai uno scan; infine push»*). È il piano della voce §33 di `DA-FARE.md`.
Quando un lotto passa nel codice, la sua riga in fondo (§13) lo dice, il perché va in `docs/DECISIONI.md`, e
i documenti vivi (`docs/prodotto/SPECIFICA.md`, `docs/prodotto/MODELLO.md`) si correggono nello stesso commit.
Questo file **non** descrive com'è l'applicazione oggi: la §2 è una fotografia del 04/10.

> **[28/11]** **La scheda non la costruisce più Java.** Dal 28/11 la progetta il modello (Luca: *«è il modello che deve
> progettare la scheda»*), per ogni ingresso: `GymDesigner`, con le regole di questo piano passate come contesto in un testo
> solo (`GymRules.TEXT`; Luca: *«queste regole devono essere mantenute, ma devono essere passate come contesto all'IA che fa
> la scheda»*), tutto il catalogo meno quello che per l'atleta è impossibile (`GymCatalogue`), e i controlli del server dopo
> (`GymCardCheck`). `GymNeeds`, `GymSkeleton`, `GymPlanFromCatalog`, `GymPlanWriter`, `GymWordsReader` e
> `GymBuilder.chooseDays` non ci sono più; di `GymCandidates` resta quello che serve a «Sostituisci» (§8). Il catalogo (§3,
> §4), il collegamento dei nomi (§7), «Sostituisci» e le barre restano com'erano; le §5 e §6 restano come la storia e le
> fonti delle regole, con una nota del 28/11 dove il codice è cambiato. Com'è oggi: `docs/prodotto/MODELLO.md` §6 e
> `docs/DECISIONI.md` 2026-11-28 (9); quello che resta da fare, `DA-FARE.md` §112.

Tutti i nomi di file e di classe sono di `main` a `bcb2d81`. Chi implementa li ricontrolla.

---

## 1. Le regole decise da Luca

Dalla conversazione del 04/10, sera, dopo il rilascio del builder delle schede (`DECISIONI.md` 2026-10-04 (20)):

1. **Gli esercizi vengono da [free-exercise-db](https://github.com/yuhonas/free-exercise-db)**, caricati nel
   database: *«usa il repo git free exercise db»*, *«scegli tu quelli più famosi, magari non tutti e 800, non
   importare le foto»*.
2. **La scelta degli esercizi segue un algoritmo** che si basa *«sul contesto utente, i campi compilati del
   builder e le informazioni che trovi online da siti affidabili»*; *«se Java non basta, ovviamente introduci
   il modello nell'equazione»*.
3. **La logica è quella di un personal trainer**: *«le schede devono seguire la logica di costruzione che
   userebbe un PT professionale, tenendo conto anche delle abitudini e del contesto generale dello user»*.
4. **Sicuro, scalabile, e con le regole del repo**: *«ricorda che deve essere tutto sicuro, scalabile e in
   generale rispettare le regole del repo»*.
5. **Tutte le barre di avanzamento sono a trattini**: *«le barre di avanzamento devono essere tutte a
   trattini»*. Risponde alla domanda lasciata aperta dal 2026-10-04 (20), dove la barra della creazione scheda
   era rimasta a pallini.
6. **Dalla discussione prima del piano**: il nome scritto dall'atleta resta suo, e il collegamento al catalogo
   passa da sinonimi scritti da noi, poi dal modello una volta, poi dalla correzione dell'atleta; sotto ogni
   esercizio, «Sostituisci» propone esercizi simili (Luca: *«al massimo lo user poi può sostituirli con dei
   consigliati mostrati sotto, ovviamente simili»*).
7. **Gli esercizi servono anche le discipline dell'app**: *«gli esercizi che scegli devono tenere conto anche
   delle varie discipline che abbiamo nella nostra app»*. Non solo meno gambe per chi corre: la palestra di un
   corridore, di un nuotatore o di chi prepara un Hyrox è diversa, e un PT la sceglie per lo sport (§5.9).
8. **Due lingue, e la ricerca in tutte e due**: *«gli esercizi devono avere sia nome italiano che inglese a
   seconda della lingua impostata, ovviamente la ricerca deve funzionare a prescindere dalla lingua»* (§4.4); *«nel
   senso che se al modello chiedo il record di panca piana, lo deve trovare sia se lo scrivo in inglese o in
   italiano»* (§4.5).
9. **Fuori dalla lista, un esercizio a sé**: *«se lo user non seleziona un esercizio tra la lista e inserisce un
   testo a caso, quello viene trattato come esercizio a sé; mettere un consiglio sotto o sopra l'input di preferire
   il nome che trova nella lista a un nome non esistente nel catalogo»*. Il testo libero resta possibile, senza
   blocchi; la lista è il consiglio.
10. **Esatto, simile, o niente, detto all'atleta; e prima Java**: *«quando cerco "record panca" nel modello ma
   avevo creato un esercizio con nome "panca personal", il modello deve proporre il record di panca se lo trova;
   se non lo trova con match esatto deve dirlo e proporre il record con il nome esercizio simile. Prima meglio
   farlo in Java: il modello deve entrare solo se con Java non è possibile fare qualcosa o è troppo complesso e il
   modello può essere d'aiuto; delle volte invece approccio ibrido, se Java non basta, e viceversa»* (§4.5). La
   seconda metà è una regola di tutto il progetto, scritta anche in `src/main/java/app/myono/service/CLAUDE.md`.

**Chi decide cosa.** Le tabelle della §5 (serie, ripetizioni, recuperi, volume, le regole per chi corre) sono
**regole di allenamento**: le decide Davide (`CLAUDE.md`, «Chi decide»). Questo piano le propone con le fonti
accanto; nessuna va in produzione senza il suo sì. Lo stesso vale per la selezione degli esercizi (appendice A)
e per i nomi italiani.

## 2. Fotografia del 04/10: com'è oggi

- **Il nome di un esercizio è testo libero** (`TrainingPlanExercise`: *«No catalogue to pick from»*). Lo scrive
  il modello quando Myono propone una scheda (builder e chat, `GymPlanWriter`), l'atleta quando la scrive a mano,
  la trascrizione quando arriva da una foto. Lo stesso esercizio si chiama «Panca piana» in una scheda e
  «Bench press» in un'altra, e per lo storico sono due esercizi.
- **Come si esegue lo scrive il modello**, ogni volta (`notes`, fino a 260 caratteri per esercizio).
- **Cosa carica un esercizio** lo legge `ExerciseReader`, una volta per nome: prima `ExerciseTable` (i nomi
  comuni, gratis), poi il modello. Serve all'avviso delle gambe pesanti il giorno prima delle ripetute.
- **La struttura della scheda la decide il modello**, dentro le regole del prompt di `GymPlanWriter` (5-8
  esercizi, multiarticolari prima, niente carichi) e i dati del brief del builder (giorni, una o più schede,
  divisione, durata, scopo, esperienza, luogo, preferenze, sedute attorno).
- **Le abitudini ci sono già**, contate da Java: `WeekHabits` (corsa e palestra separate o no, i giorni saltati
  spesso), i fatti `habit.*` di `MemoryService` (aderenza, sonno, stress, fatica, dolore dopo corse di fila,
  volume in salita o in discesa, peso). Oggi arrivano allo scrittore delle schede solo come testo del ritratto
  (`AthletePortrait`, `For.GYM_CARD`).
- **Le barre di avanzamento** sono tre e diverse: l'onboarding a trattini (alti 5, quello in corso largo il
  doppio), il check-up a trattini (alti 3, senza quello in corso), la creazione scheda a pallini con il nome
  della tappa. I fogli a passi («Nuova seduta», «Segna una gara») hanno solo l'occhiello «Passo 1 di 2».

## 3. La fonte: free-exercise-db

- **Cos'è**: 876 esercizi (letti il 04/10 da `dist/exercises.json`, commit `f00c92c7`), ognuno con un id
  stabile, nome inglese, forza (spinta, tirata, statico), livello (principiante 525, intermedio 294, esperto
  57), meccanica (multiarticolare, monoarticolare), attrezzo, muscoli principali e secondari, istruzioni passo
  passo, categoria (forza 584, stretching 123, pliometria 61, powerlifting 38, sollevamento olimpico 35,
  strongman 21, cardio 14) e due foto.
- **La licenza**: Unlicense, cioè pubblico dominio. Niente obbligo di citarla, niente condivisione allo stesso
  modo. Lo si dice lo stesso, in `OPERAZIONI.md` e nel file sorgente del catalogo: è onesto e costa una riga.
  *(Scartato [wger](https://wger.readthedocs.io/): ha traduzioni italiane, ma i dati sono CC-BY-SA 3.0,
  con l'obbligo di citare e di ridistribuire le modifiche alla stessa licenza.)*
- **Si importa una volta, non si chiama.** In produzione nessuna richiesta a GitHub: il catalogo sta nel nostro
  database. Un fornitore in meno che può essere giù, nessuna dipendenza da un file che cambia senza avvisare.
  L'import è uno strumento in `tools/`, eseguito a mano e fissato a un commit della sorgente.
- **Non tutti e 876: 153, più 15 nostri.** Criteri: le categorie forza, powerlifting, pliometria e strongman
  (niente stretching, niente cardio salvo le macchine che un atleta ibrido usa, niente sollevamento olimpico
  salvo lo strappo con manubrio); **un nome per esercizio vero** (fuori le varianti «with Bands», «with
  Chains», «Reverse Band»); gli attrezzi dei quattro luoghi del builder; e gli esercizi base di ogni schema di
  movimento. I 14 nostri sono quelli che il dataset non ha e che un atleta ibrido usa: le stazioni dell'Hyrox
  (wall ball, burpee broad jump, SkiErg, affondi con il sandbag, sled pull a corda) e alcuni classici
  (bulgarian split squat, nordic curl, side plank, hollow hold, Copenhagen plank, bird dog, affondo laterale,
  tibial raise, dead hang). Dieci sono lì per le discipline (§5.9): la cuffia dei rotatori per chi nuota
  (rotazioni esterne, band pull apart, scaption), le anche per chi corre (monster walk), la presa e la corda per
  l'OCR, i sollevamenti per il CrossFit (power clean, hang clean, clean and press), la schiena a corpo libero
  (superman). La selezione proposta è nell'appendice A, ogni nome verificato sul dataset del 04/10.
- ~~**Niente foto** (Luca). Il catalogo tiene le istruzioni scritte, tradotte. Se un giorno si vorranno le foto,
  sono nello stesso commit della sorgente, con la stessa licenza.~~ **Dal 26/10 le foto ci sono** (Luca, 25/10: *«Vorrei
  mettere anche le img?»*): le due della sorgente, partenza e arrivo, per i 169 esercizi di free-exercise-db, scaricate da
  `tools/exercise-photos.py` in `static/img/esercizi/`; ~~i nostri restano senza~~. Si vedono come miniatura nella scheda,
  nella seduta e in «Sostituisci», e toccate si aprono grandi (`docs/DECISIONI.md` 2026-10-26 (1)).
- **Dal 24/11 sedici dei nostri hanno l'illustrazione di [RepDB](https://github.com/RepDB/exercise-dataset)** (*«Trova
  un GitHub per CrossFit con immagini degli esercizi e caricalo sull'app»*): nove del CrossFit (wall ball, burpee,
  double under, thruster con bilanciere, muscle-up alla sbarra, pistol squat, piegamenti a V, strappo con manubrio,
  SkiErg) e sette degli altri (nordic curl, bulgarian split squat, affondo laterale, bird dog, side plank, Copenhagen
  plank, dead hang), ognuno guardato a vista contro il suo disegno. Nel catalogo il campo `illustration` (l'id di RepDB e
  le pose, una o due); lo stesso strumento le scarica al commit fissato `f12da458`. **La licenza** (RepDB Free Tier
  v1.0): gratis nelle app, anche a pagamento, con il collegamento visibile «Exercise data by RepDB (repdb.co)», che sta
  nel piè di pagina; niente ridistribuzione come raccolta (il repository resta privato) e niente modelli generativi.
  ~~Restano col manubrio, di proposito, quelli che RepDB disegna diversi (toes to bar, hollow hold, swing americano, stacco
  sumo con tirata alta, girata e spinta con manubrio) e quelli che non ha~~ (`docs/DECISIONI.md` 2026-11-24).
- **Dal 04/12 un disegno può essere nostro** (Luca, con il disegno di un thruster con kettlebell nello stesso stile: *«Thruster
  con kettlebell»*, poi *«Migliora definizione e risoluzione»*): `illustration.repdb` con il prefisso `own-`
  (`own-kettlebell-thruster`, una posa) dice che il file è nel repository e non viene da RepDB; `tools/exercise-photos.py` non lo
  scarica. Il disegno è ripulito da una cattura (sfondo uniforme, contorni affilati, 480 e 256 punti). Le foto di
  `Kettlebell_Thruster` se ne sono andate: le foto restano a quindici esercizi.
- **Dal 24/11, nello stesso giorno, uno stile solo e un'immagine per ogni esercizio** (*«Sostituisci tutte le immagini
  realistiche per avere un solo stile»*, *«Ogni esercizio deve avere un immagine correlata SEMPRE»*): 188 dei 204 hanno
  il disegno di RepDB - i 134 di free-exercise-db con l'equivalente esatto, le 19 varianti vicine, i 16 nostri di prima e
  gli altri 19 nostri con il disegno più vicino - in `static/img/esercizi/disegni/`; i 16 di free-exercise-db senza
  equivalente tengono la foto. L'abbinamento è stato guardato a vista, coppia per coppia. **Un esercizio nuovo nasce con
  la sua immagine**: `EveryCatalogPhotoIsThereTest` è rossa altrimenti (`docs/DECISIONI.md` 2026-11-24 (2)).
- **Dal 24/11, ancora lo stesso giorno, 78 esercizi interi di RepDB** (*«Aggiungi gli 80 di CrossFit»*): kettlebell,
  anelli, L-sit, muscle snatch, battle rope e alcuni a corpo libero che il catalogo non aveva, con `source` `repdb` e l'id di
  RepDB: 282 in tutto. Da RepDB il nome inglese, il livello, i muscoli, i lati e il disegno; nostri i nomi italiani, la
  classificazione e le istruzioni, che rivede Davide. **Non servono ancora nessuna disciplina** (`serves` vuoto): con quelle
  proposte il costruttore cambiava il primo esercizio in 1.042 spazi su 6.921, alcuni in peggio; le decide Davide, dal
  foglio con la proposta (`docs/DECISIONI.md` 2026-11-24 (3)).

## 4. I dati: un file, una tabella, e il catalogo in memoria

**Rivisto con l'architetto il 04/10** (Luca: *«usa un architetto per chiedere quando hai un dubbio»*). La prima
stesura metteva tutti i dati del catalogo in migrazioni SQL generate da un JSON: due copie degli stessi dati, e
ogni nome corretto diventava una migrazione immutabile, con gli apostrofi italiani dentro SQL generato, dove una
migrazione sbagliata non fa partire l'applicazione. La scelta è la via di mezzo: **il JSON è l'unica sorgente, il
database ne tiene gli id, la memoria tutto il resto**. È anche la lettura letterale di Luca: *«caricare in memoria
db gli esercizi»*.

### 4.1 Il file: `src/main/resources/catalogo/esercizi.json`

L'unica sorgente, rivista da Davide in un diff. Per ogni esercizio:

| Campo | Cosa | Lotto |
|---|---|---|
| `id` | l'id della sorgente (`Barbell_Squat`; dal 24/11 anche di RepDB, `kettlebell-swing-clean`), o `own_…` per i nostri (con gli id di prima fino al 12/11: rimasti nel file, ritirati, DECISIONI 2026-11-12 (2), fino al 14/11, quando V228 li ha tolti); `[A-Za-z0-9_-]{1,80}` | 1 |
| `source` | `free-exercise-db`, `own` o, dal 24/11, `repdb` (sui 35 ritirati, fino al 14/11, il nome di prima) | 1 |
| `nameIt`, `nameEn` | il nome nelle due lingue, tutti e due obbligatori, al più 120 caratteri | 1 |
| `aliases` | **i sinonimi univoci**, nelle due lingue: collegano un nome scritto a mano a questo esercizio («panca piana», «bench press flat»). Unici in tutto il catalogo | 1 |
| `searchWords` | **le parole di ricerca**: suggeriscono soltanto, non collegano mai («panca», «curl», «rematore» stanno su più esercizi) | 1 |
| `pattern` | lo schema di movimento (§5.3) | 1 |
| `equipment`, `level` | dalla sorgente; dal 25/11 gli attrezzi che free-exercise-db chiamava tutti `OTHER` hanno il loro (`RINGS` 9, `SLED` 5, `ROPE` 5 - la fune, la corda per saltare, le battle rope -, `SANDBAG` 3, e la trazione con l'elastico in `BANDS`), perché il filtro «Attrezzo» li cerca per nome; in `OTHER` restano i 10 senza un attrezzo suo (trap bar, ruota, sbarra, box, TRX). `TheCatalogFiltersTest` rifiuta un `OTHER` che nel nome dice il suo attrezzo | 1 |
| `retired` | tolto: non si propone più, non si cancella mai | 1 |
| `role`, `technique`, `unilateral`, `load`, `minPlace`, `serves` | ruolo nella seduta, tecnica 1-3, un lato, cosa carica (`ExerciseLoad`), il luogo più povero dove si fa (corretto a mano: le trazioni vogliono una sbarra), le discipline che serve (§5.9) | 2 |
| `limb` | dove lavora (10/12, Davide): `LEGS`, `ARMS` o `NEUTRAL`, obbligatorio. Decide la casella della seduta - «Gamba singola», «Braccio singolo», niente sul neutro. Prima stesura dal carico (`HEAVY_LEGS` e `LIGHT_LEGS` gambe, `UPPER` braccia, il resto neutro), da correggere a mano voce per voce | 2 |
| `cueIt`, `cueEn` | come si esegue, una o due frasi, testo semplice | 2 |
| `dose` | come si conta una serie: `REPS`, `SECONDS` (un plank, il vogatore), `METRES` (la slitta, i trasporti) | 2 |

Sinonimi univoci e parole di ricerca sono **due liste** (architetto): «panca» da solo non può collegare, perché
legherebbe la panca con manubri alla piana con il bilanciere. **Le parole degli atleti non diventano mai sinonimi**:
un nome libero può contenere cose personali («panca, spalla dx operata»).

### 4.2 Il database: una tabella sola, e due colonne

- **`V138__the_exercise_catalog.sql`**: `exercise_catalog(id VARCHAR(80) PRIMARY KEY, name_it VARCHAR(120) NOT NULL,
  name_en VARCHAR(120) NOT NULL, retired BOOLEAN NOT NULL DEFAULT FALSE)`. Niente dati nella migrazione.
- **`V139__a_card_exercise_knows_its_catalogue_entry.sql`**: `catalog_id VARCHAR(80) REFERENCES exercise_catalog(id)`
  e `catalog_linked_by VARCHAR(10) CHECK IN ('CHOICE', 'ALIAS', 'ATHLETE')` (`MODEL` tolto il 05/10: il modello non
  collega i nomi liberi) su `training_plan_exercises`
  (i nomi dell'enum `CatalogLinkedBy`, come ogni enum salvato come testo);
  `catalog_id` anche su **`workout_exercise_notes`**, perché i record della palestra si leggono dalle sedute
  (`GymRecordRepository.bestLifts`) e un esercizio aggiunto in palestra non ha una riga della scheda (architetto).
  Ogni chiave esterna con il suo indice (`EveryForeignKeyIsIndexedTest`); nullabili, nessun riempimento.
  > **[05/10, Luca]** `ATHLETE` è uscito dall'enum con «Collega» e «Scollega» (§7.4): `V140` ha sciolto i collegamenti
  > che portavano quel segno, e nessuno lo scrive più. Il vincolo di `V139` lo ammette ancora - una migrazione applicata
  > non si cambia - e non serve una migrazione nuova per un valore che nessuno scrive.
- **Chi riempie la tabella: `ExerciseCatalogLoader`, all'avvio**, dopo Flyway e prima del traffico (un bean con
  `@DependsOn("flywayInitializer")`, non `ApplicationReadyEvent`, che arriva a porta già aperta). Le cinque
  condizioni dell'architetto:
  1. **Mai ritirare un id perché manca dal JSON.** `retired` si scrive nel JSON; un elenco committato degli id
     pubblicati (`src/test/resources/catalogo-id-pubblicati.txt`) può solo crescere, e una prova lo confronta con il
     JSON. Così un rollback a un'immagine vecchia non ritira gli id nuovi, e il codice vecchio davanti a un id che non
     conosce mostra la colonna `name`.
  2. **Non scrive niente se niente è cambiato**: `INSERT … ON CONFLICT (id) DO UPDATE … WHERE (name_it, name_en,
     retired) IS DISTINCT FROM (EXCLUDED…)`, righe ordinate per id, una transazione sola con `SET LOCAL lock_timeout =
     '5s'` e `pg_advisory_xact_lock`, per due container che partono insieme. Il vecchio container non si blocca:
     aggiornare colonne che non sono chiave è compatibile con i controlli delle chiavi esterne.
  3. **Prima del traffico, dopo Flyway**, e senza cicli fra bean (`TheBeansHaveNoCycleTest`).
  4. **Se fallisce, l'applicazione non parte**, come una migrazione: per questo il JSON lo valida prima una prova
     unitaria (id unici, due nomi, lunghezze, niente markup, sinonimi unici, enum validi).
  5. **L'indice in memoria si costruisce dal JSON**, non rileggendo la tabella: `ExerciseCatalog.of(lista)` nelle prove,
     senza database.
- **Chi cancella, e quando** (`src/main/resources/db/CLAUDE.md`): il catalogo non cresce con gli atleti; nessuna riga si
  cancella mai. Le colonne nuove stanno sulla scheda e sulla seduta e se ne vanno con loro (`CASCADE` che c'è già).

### 4.3 In memoria

`ExerciseCatalog`: le righe del JSON, una volta all'avvio, in mappe immutabili per id e per nome o sinonimo, e un elenco
delle chiavi di ricerca (gli schemi si filtrano scorrendo le righe: sono 169; il 05/10 lo scan del ramo ha trovato
scritto «per schema e per parola», che non c'erano). Circa 170 righe, meno di un megabyte (282 dal 24/11, ancora sotto il
megabyte). **Non è una cache** nel senso di `CacheConfig` (un risultato
ricalcolabile con un tetto e una scadenza): sono dati di riferimento fissi, che cambiano solo con un rilascio, cioè
con un riavvio. Lo dice il javadoc. Nessuna query per proporre una scheda, nessuna per un sinonimo o una ricerca.

### 4.4 Le due lingue, e la ricerca

Luca: *«gli esercizi devono avere sia nome italiano che inglese a seconda della lingua impostata, ovviamente la
ricerca deve funzionare a prescindere dalla lingua»*.

- **Si mostra il nome nella lingua dell'atleta** (`AthleteLanguage`, quella che l'atleta ha impostato), con le
  istruzioni di esecuzione nella stessa lingua. Chi passa all'inglese vede «Barbell bench press» dove vedeva
  «Panca piana con bilanciere», sulle schede, nel tracker, nello storico, in «Sostituisci».
- **Quale nome cambia con la lingua, e quale no.** Un esercizio scelto dal catalogo (`catalog_linked_by =
  choice`: da Myono, da «Sostituisci», dai suggerimenti mentre si scrive) si mostra **sempre** dal catalogo,
  nella lingua del momento: la colonna `name` tiene il nome di quando è stato scelto e non si legge per
  mostrarlo. Un nome **scritto dall'atleta** resta il suo, in qualunque lingua (la regola 6): sotto, piccolo,
  «collegato a» dice l'esercizio del catalogo nella lingua del momento.
  > **[05/10, Luca]** «Collegato a» non c'è: *«lo user non deve sapere collegato a»*. Un nome che il catalogo
  > riconosce si salva con il nome standard (§7.3), uno che non riconosce è un esercizio a sé; DECISIONI 2026-10-05 (13).
- **Un posto solo decide il nome da mostrare**: `ExerciseNames.shown(row, lingua)`. Le pagine, lo storico, la
  cartolina da condividere e i prompt lo chiamano tutti; una prova rifiuta un template che stampa `name` di un
  esercizio della scheda senza passare da lì (il modello è `EveryCoachKeepsTheHealthBoundaryTest`: un elenco di
  eccezioni con il perché).

> **[05/10, scan del ramo]** **Non fatto**: il nome mostrato non cambia con la lingua. Le schede tengono il nome di quando
> l'esercizio è stato scelto (nella lingua dell'atleta di quel momento), e `ExerciseNames` non c'è; DECISIONI 2026-10-04
> (23) lo rimandava al lotto 6, che non l'ha fatto. Fatte la ricerca e la chat nelle due lingue, che sono quello che
> Luca ha precisato il 04/10: *«se al modello chiedo il record di panca piana, lo deve trovare sia se lo scrivo in ing
> o in italiano»*. Il nome che cambia con la lingua **non si fa**: Luca, 05/10, «non serve» (DECISIONI 2026-10-05 (8)).
- **La ricerca trova in tutte e due le lingue**, sempre: nell'interfaccia italiana «bench» trova «Panca piana con
  bilanciere», in quella inglese «panca» trova «Barbell bench press»; il risultato si mostra nella lingua
  impostata. Si cerca nei nomi e nei sinonimi di tutte e due le lingue, normalizzati, per parola e per inizio di
  parola («pan» trova «panca»), in memoria (§4.3). Nessuna query, nessuna chiamata.
- **Lo stesso vale per collegare un nome scritto a mano** (§7): i sinonimi delle due lingue, e al modello i
  candidati con i due nomi.
- **Al modello** gli esercizi arrivano con l'id e il nome nella lingua dell'atleta: è la lingua in cui scrive il
  perché della scheda.
- **Le prove del lotto 1**: ogni esercizio ha i due nomi (le istruzioni nelle due lingue arrivano con il lotto 2);
  nessun alias porta a due esercizi; ogni esercizio si trova con il suo nome italiano e con quello inglese
  (`TheExerciseCatalogTest`).

### 4.5 La chat: «il record di panca piana», in tutte e due le lingue

Luca: *«se al modello chiedo il record di panca piana, lo deve trovare sia se lo scrivo in inglese o in
italiano»*.

**Oggi non lo trova.** `CoachLongView.getExerciseHistory` confronta il testo così com'è (minuscole, «contiene»):
«bench press» non trova una scheda con «Panca piana». E i record della palestra (`HistoryAndRecordsService.gymRows`)
si raggruppano per nome scritto: «Panca piana» in una scheda e «Bench press» in un'altra sono due record.

**Dopo, in due tempi.**
- **Dal lotto 1, con i soli sinonimi.** Il nome che il modello passa allo strumento («bench press», «panca», «Panca
  piana») si cerca nel catalogo in tutte e due le lingue (§4.4). Trovato l'esercizio, si cercano le righe delle
  schede dell'atleta il cui nome normalizzato è **uno qualunque** dei suoi nomi e sinonimi, nelle due lingue: la
  «Panca piana» scritta a mano a settembre si trova chiedendo «bench press», anche prima che le schede abbiano un
  `catalog_id`. Lo stesso per i record: `getRecordsAndRaces` prende un nome facoltativo, risolto allo stesso modo,
  e ogni riga della palestra porta il nome dell'atleta (il nome nell'altra lingua per il modello non c'è: con la
  scala basta quello, DECISIONI 2026-10-04 (23)). Senza un esercizio del catalogo che corrisponde, resta il confronto
  di oggi.
- **Dal lotto 6, con il collegamento.** Lo storico e i record della palestra si raggruppano per `catalog_id`
  quando c'è (per nome quando no): «Panca piana» e «Bench press» diventano un record solo, con il nome nella
  lingua impostata.

**Esatto, simile, o niente: una scala in Java, e il modello solo in fondo** (Luca, regola 10). Lo strumento cerca
così, per lo storico di un esercizio e per i record:
1. **Esatto** (Java): lo stesso esercizio del catalogo - collegato con `catalog_id`, o scritto con uno dei suoi
   nomi o sinonimi nelle due lingue - oppure lo stesso nome scritto, normalizzato. «Record panca» trova la «Panca
   piana» e la «Bench press» dell'atleta. Lo strumento risponde `match: exact`.
2. **Simile** (Java): nessuno esatto, ma esercizi dell'atleta con una parola in comune o che comincia allo stesso
   modo, dopo i sinonimi: «panca» → «panca personal», che l'atleta ha scritto lui e non è nel catalogo. Lo
   strumento risponde `match: similar`, i simili (al più tre, i più vicini prima) con il loro record, e una frase
   scritta dal server nella lingua dell'atleta da dire prima: *«Non ho un esercizio che si chiama "panca"; il più
   simile è "panca personal"»*. La descrizione dello strumento dice al modello di dirla e di non presentare il
   simile come quello chiesto. Se l'atleta risponde «sì, è quello», la domanda dopo è esatta.
3. **Niente** (ibrido): Java non trova né esatti né simili - «il record di distensioni», con una scheda che dice
   «chest press». Lo strumento risponde `match: none` con i nomi degli esercizi delle schede dell'atleta (al
   più quaranta; non solo quelli con un carico, come diceva questa riga fino al 05/10), e il modello, che è già nella conversazione, sceglie quello che significa la stessa cosa e
   richiama lo strumento con quel nome, oppure dice che non c'è. Nessuna chiamata in più pagata a parte: è un
   giro di strumenti dello stesso turno, dentro i tetti di `BoundedToolRounds`.

Il nome che arriva dal modello è un dato, non un comando: si cerca in memoria fra i nomi del catalogo, e le righe
si leggono con la proprietà dentro la query, come oggi. **La prova**: con una scheda che dice «Panca piana», lo
strumento trova lo stesso storico con «panca piana», «Panca», «bench press» e «Barbell bench press», nell'interfaccia
italiana e in quella inglese; un record scritto a mano come «Bench press 1RM» si trova chiedendo «panca»; con la
sola «panca personal», «record panca» risponde `similar` con la frase del server; con la sola «chest press»,
«distensioni» risponde `none` con l'elenco.

## 5. Come costruisce una scheda un personal trainer: le regole, con le fonti

Un PT segue le variabili di programmazione della NSCA: **analisi dei bisogni, scelta degli esercizi,
frequenza, ordine, carico e ripetizioni, volume, recuperi**, e poi la progressione
([NSCA, cap. 17](https://www.ptpioneer.com/personal-training/certifications/nsca-cscs/cscs-chapter-17/)). Ogni
passo qui sotto dice da dove prende i dati in Myono e quale regola applica. **I numeri sono proposte da
confermare con Davide.**

### 5.1 L'analisi dei bisogni: cosa sa Myono dell'atleta

| Il PT chiede | Myono lo sa da |
|---|---|
| Che obiettivo hai | lo scopo del builder; gli obiettivi (`users.getGoals`); la gara segnata (date) |
| Da quanto ti alleni | l'esperienza del builder; altrimenti lo storico delle sedute di palestra e dei carichi |
| Infortuni, limitazioni | le tre domande (`AthleteIntake.limitations`), gli infortuni aperti e guariti da poco |
| Che altri sport fai, quanto, quando | le discipline dichiarate con i km o le sedute a settimana e il livello (`AthleteDiscipline`), gli obiettivi (maratona, Hyrox, OCR…), la prossima gara segnata, le sedute in calendario attorno ai giorni scelti |
| Quanto tempo hai, quando | i giorni e la durata del builder, «Stile di vita e orari» |
| Dove ti alleni, con cosa | il luogo del builder |
| Cosa ti piace, cosa no | le preferenze del builder, con le sue parole |
| Come stai andando | le abitudini: aderenza, giorni saltati, sonno, stress, fatica, dolore dopo corse di fila, volume |
| Cosa hai già fatto | le schede in corso e i carichi per esercizio (il ritratto, `For.GYM_CARD`) |

### 5.2 Frequenza e divisione

- **Ogni grande gruppo muscolare almeno due volte a settimana**: è il centro della posizione dell'ACSM del 2026
  ([ACSM 2026](https://acsm.org/resistance-training-guidelines-update-2026/),
  [Newswise](https://www.newswise.com/articles/acsm-unveils-landmark-2026-resistance-training-guidelines-first-update-in-17-years)),
  e la frequenza dei principianti è due o tre volte a settimana
  ([ACSM 2009](https://www.sportgeneeskunde.com/wp-content/uploads/ACSM-Position-Stand-Progression-Models-in-Resistance-Training-for-Healthy-Adults.pdf)).
- **La divisione dai giorni** (quando lo scopo è «Myono decide»), proposta:

| Giorni | Principiante | Intermedio o esperto |
|---|---|---|
| 1 | total body | total body |
| 2 | total body A/B | total body A/B |
| 3 | total body A/B/C | total body, o spinta/tirata/gambe se lo scopo è la massa |
| 4 | alto/basso ×2 | alto/basso ×2 |
| 5 | alto/basso + total body | alto/basso + spinta/tirata/gambe |
| 6 | spinta/tirata/gambe ×2 | spinta/tirata/gambe ×2 |

- **Chi corre tre o più volte a settimana**: total body o alto/basso, mai un giorno di sole gambe pesanti.
  L'interferenza fra corsa e forza cresce con la frequenza e la durata della corsa
  ([Wilson 2012, sintesi](https://ctyeh.com/articles/11865?lang=en)).
- **Una scheda sola** («Una sola» nel builder): sempre total body.

### 5.3 La scelta: schemi di movimento, non muscoli

Un PT riempie una seduta per **schemi di movimento**, e solo dopo pensa ai muscoli. Gli schemi del catalogo
(`pattern`): squat, hinge, una gamba, isolamento di coscia, polpacci, spinta orizzontale, isolamento del petto,
spinta verticale, spalle, tirata orizzontale, tirata verticale, bicipiti, tricipiti, core, trasporti, esplosivi,
condizionamento.

Ogni divisione ha il suo **scheletro**: per ogni giorno, la lista degli spazi da riempire, nell'ordine. Per
esempio, proposta:
- **Total body A**: squat · spinta orizzontale · hinge · tirata verticale · una gamba · core.
- **Total body B**: hinge · spinta verticale · squat · tirata orizzontale · una gamba · core.
- **Alto**: spinta orizzontale · tirata orizzontale · spinta verticale · tirata verticale · bicipiti · tricipiti.
- **Basso**: squat · hinge · una gamba · isolamento di coscia · polpacci · core.

E tre regole sulla settimana: **spinta e tirata almeno pari** (le spalle); **ogni schema principale almeno due
volte** quando i giorni lo permettono; **lo stesso esercizio non si ripete in due giorni** della stessa
settimana, salvo «una scheda sola».

### 5.4 L'ordine

**Prima gli esplosivi, poi i multiarticolari, poi i monoarticolari; prima i grandi gruppi, poi i piccoli; il
core in fondo** (NSCA; ACSM 2009). L'ordine lo decide lo scheletro, non il modello.

### 5.5 Carico, ripetizioni, recuperi

**Mai un carico in chili** (regola di oggi, `GymPlanWriter`): l'atleta lo scrive alla prima seduta. Le
ripetizioni e i recuperi, proposta per scopo ed esperienza:

| Scopo | Principali | Accessori | Recupero |
|---|---|---|---|
| Principiante, qualunque scopo | 2-3 × 8-12 | 2 × 10-12 | 60-90" |
| Forza | 3-5 × 3-6 | 2-3 × 8-10 | 2-3' sui principali, 60-90" sugli accessori |
| Massa | 3-4 × 6-10 | 3 × 10-15 | 90-120" sui principali, 60" sugli accessori |
| Dimagrire tenendo il muscolo | 3 × 8-12 | 2-3 × 12-15 | 45-75", accessori anche in coppia |
| Condizione per altri sport | 2-3 × 6-10 | 2 × 10-15, core e trasporti | 60-90" |
| Rientro dopo una pausa | 2 × 10-12, lontano dal cedimento | 1-2 × 12 | 60-90" |

Le fonti: per i principianti 1-3 serie da 8-12 ripetizioni, due o tre volte a settimana, recuperi di 2-3 minuti
sui multiarticolari pesanti (ACSM 2009); per tutti, carichi pesanti per la forza e più volume per la massa,
con un'aderenza che conta più della prescrizione perfetta (ACSM 2026).

> **[14/10]** **Sulla scheda un numero solo, mai un intervallo** (Luca: *«le schede proposte devono avere rep fisse, non
> range 6-10 o 10-15»*): `GymSkeleton.dosage` scrive il centro dell'intervallo della tabella, arrotondato al numero che si
> usa in sala - principiante 10 e 12, forza 5 e 8, massa 8 e 12, dimagrire 10 e 15, condizione 8 e 12, rientro 10 e 12 -, i
> secondi 40″ e i metri 25 m. La tabella sopra resta la fonte. Le parole dell'atleta possono chiedere schemi in ogni seduta e
> un numero di esercizi: lo scheletro li aggiunge, li tiene anche oltre i minuti, e riempie con gli accessori dei muscoli
> della seduta (`GymSkeleton.COMPLETES`). I giorni della settimana li sceglie Myono dalle volte (`GymBuilder.chooseDays`).
> Tutte proposte da rivedere con Davide. `docs/DECISIONI.md` 2026-10-14 (1).
>
> **[02/11]** **I recuperi dalle ripetizioni, con le regole di Luca, e sempre sulla griglia delle schede** (da 60 a 300
> secondi, ogni 30): fino a 7 ripetizioni 180, a 8 150 (*«L'otto sta nella forza»*), 9-10 120, 11-12 90, oltre 12 - e ogni
> esercizio a tempo o a metri - 60 (`GymSkeleton.restFor`). La colonna «Recupero» della tabella sopra non vale più per le
> schede che scrive Myono: la forza da 5 aveva 150 e gli altri 75, 105 e 45, fuori griglia. Con i recuperi più lunghi due
> principali da quattro serie non stanno in mezz'ora: tolti gli accessori, una serie in meno al più lungo, mai sotto due
> (non quando l'atleta ha chiesto quanti esercizi almeno). `docs/DECISIONI.md` 2026-11-02 (39).
>
> **[28/11]** **Superato dal 28/11: le dosi non le scrive più Java.** `GymSkeleton.dosage`, `GymSkeleton.COMPLETES` e
> `GymSkeleton.restFor` non ci sono più, e nemmeno `GymPlanWriter` e `GymBuilder.chooseDays`. Serie, ripetizioni, recuperi,
> quanti esercizi e i giorni della settimana li decide il modello che progetta la scheda (`GymDesigner`), leggendo queste
> stesse regole in `GymRules.TEXT`: un numero solo di ripetizioni (E), i recuperi dalle ripetizioni sulla griglia dei 30
> secondi (F), il conto dei minuti (G). Il server tiene i numeri nei limiti e i recuperi sulla griglia, e non accetta carichi
> (`GymCardCheck`). **Una dose è cambiata e Davide la deve rileggere**: la palestra al servizio di uno sport di resistenza
> (la riga «Condizione per altri sport», corsa, bici, Hyrox) era 3×8 sui fondamentali, ora è 3-4×5 lontano dal cedimento,
> senza isolamento per le braccia. `docs/DECISIONI.md` 2026-11-28 (9), `DA-FARE.md` §112.

### 5.6 Il volume, e la durata

- **Serie per muscolo alla settimana**: la risposta cresce con le serie, e dieci o più fanno più di cinque-nove
  ([Schoenfeld 2017](https://researchgate.net/profile/Brad-Schoenfeld/publication/305455324_Dose-response_relationship_between_weekly_resistance_training_volume_and_increases_in_muscle_mass_A_systematic_review_and_meta-analysis/links/59dc0269458515e9ab4527d6/Dose-response-relationship-between-weekly-resistance-training-volume-and-increases-in-muscle-mass-A-systematic-review-and-meta-analysis.pdf)).
  Proposta: principiante 6-10, massa 10-16, forza e condizione 6-10, chi corre 3+ volte gambe 6-8.
- **La durata la tiene Java**: riscaldamento 8 minuti, poi per ogni serie il lavoro (circa 40") più il
  recupero. Gli spazi dello scheletro si riempiono finché la somma sta nei minuti scelti: 30' sono circa 4
  esercizi, 60' circa 6, 90' circa 8. Un accessorio che non ci sta si toglie, un principale mai. *(05/10, Luca:
  «scrivila ora»)* Nello spazio a una gamba il lavoro di ogni serie conta due volte, una per lato: 12 esercizi su 13
  di quello schema sono a un lato, e lo scheletro conta i minuti prima di sapere quale. Da rivedere con Davide.

### 5.7 Lo sport accanto, le abitudini, gli infortuni

Qui la scheda smette di essere un modello da manuale e diventa di quell'atleta:

- **Gambe pesanti il giorno prima di una seduta dura**: no. La regola c'è già (`WeekRearranger`, l'avviso del
  builder). Sul giorno prima delle ripetute o del lungo lo scheletro scambia gli spazi di gambe pesanti con
  gambe leggere, core e parte alta.
- **Corsa e palestra nello stesso giorno, quando l'atleta le tiene separate** (`WeekHabits.apart`): il passo
  dei giorni lo dice sotto la casella, prima di scegliere.
- **Un giorno saltato spesso** (`WeekHabits.oftenSkipped`): lo stesso, «il mercoledì lo salti spesso».
- **Aderenza bassa** (`habit.adherence.missed`): sedute più corte di uno spazio, perché la scheda che si fa
  vale più di quella perfetta (ACSM 2026).
- **Sonno, stress o fatica bassi** (`habit.checkin.*`): le prime due settimane una serie in meno sui
  principali, e lontano dal cedimento.
- **Dolore dopo due corse di fila** (`habit.after.run.consecutive.sore`): niente gambe pesanti accanto a due
  giorni di corsa.
- **Volume in salita** (`habit.volume.rising`): niente aumento di serie in questa scheda.
- **Infortuni e limitazioni**: si escludono gli esercizi che caricano la zona, in modo prudente (§6, passo B).
  Non è una diagnosi e non è un consiglio medico: è una scheda che non mette il bilanciere sulla spalla
  operata. Il confine della salute (`SecureCoachPrompt.HEALTH_BOUNDARY`) resta.

### 5.8 Progressione e riscaldamento

- **Doppia progressione**: si sale di ripetizioni dentro l'intervallo, poi di carico. L'app già tiene i carichi
  serie per serie e li riscrive sulla scheda (`WorkoutSessionService`).
- **Riscaldamento**: generale, poi due serie leggere sul primo principale. Una riga fissa in cima alla scheda,
  scritta da Java.

### 5.9 Le discipline dell'app: la palestra per lo sport

Luca: *«gli esercizi che scegli devono tenere conto anche delle varie discipline che abbiamo nella nostra app»*.
Un PT parte dallo sport: la palestra di chi corre non è quella di chi nuota. Le discipline dell'app sono quelle
di `SportType`; per ognuna, cosa la palestra deve allenare, cosa evitare, e la fonte (dove non c'è una fonte, è
pratica comune da confermare con Davide).

| Disciplina | Cosa allena la palestra | Cosa evita, e quando | Fonte |
|---|---|---|---|
| **Corsa** (`RUNNING`) | forza pesante e pliometria leggera per l'economia di corsa; una gamba (split squat, step-up, affondi), hinge (stacco rumeno), polpacci e soleo, tibiali, anche (monster walk), core anti-rotazione | gambe pesanti il giorno prima di ripetute o lungo (c'è già); il volume sulle gambe scende quando salgono i km | economia di corsa migliore del 2-8% nella maggior parte degli studi con forza pesante, esplosiva o pliometrica ([Blagrove 2018](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC5889786/)) |
| **Trail** (`TRAIL`) | come la corsa, più l'eccentrica del quadricipite per le discese (split squat e affondi lenti in discesa), caviglie (polpacci, tibiali, una gamba), trasporti per lo zaino | come la corsa | pratica comune, da confermare |
| **Bici** (`CYCLING`) | forza pesante sulle gambe (squat, leg press, una gamba, hinge), due volte a settimana per costruire, una ogni 7-10 giorni per mantenere; e parte alta e core per la postura | gambe pesanti il giorno prima di un'uscita dura | 4-12 RM, 3 serie, ~2' di recupero, 2 a settimana per sviluppare e 1 ogni 7-10 giorni per mantenere, da Rønnestad e Mujika 2014 ([sintesi](https://www.frontiersin.org/articles/10.3389/fspor.2022.860685/full)) |
| **Nuoto** (`SWIMMING`) | rotatori esterni della spalla (rotazione esterna con manubrio, cavo o elastico), scapole (face pull, band pull apart, alzate posteriori, scaption), dorsali, core | troppa spinta sopra la testa; spalle pesanti il giorno prima di una seduta dura in vasca | lo squilibrio fra rotatori interni ed esterni è un fattore di rischio di infortunio alla spalla nei nuotatori ([PMC10679734](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC10679734/)) |
| **Camminata, trekking** (`WALKING`, `HIKING`) | resistenza delle gambe (step-up, affondi, una gamba), polpacci, trasporti (farmer's walk, per lo zaino), core | niente di particolare | pratica comune, da confermare |
| **Hyrox** (`HYROX`) | le otto stazioni: SkiErg, sled push, sled pull, burpee broad jump, vogatore, farmer's carry, affondi con sandbag, wall ball; forza resistente di gambe e presa; la parte alta per SkiErg e sled pull | le stazioni a fine scheda, mai al posto dei multiarticolari; vicino alla gara, mantenimento | il formato ufficiale, 8 × 1 km di corsa e una stazione dopo ognuno ([le stazioni](https://fitnessvolt.com/roxrace/stations/)) |
| **OCR** (`OCR`) | presa (dead hang, farmer's walk, corda), trazioni, trasporti, affondi, esplosivi | come la corsa per le gambe | pratica comune, da confermare |
| **CrossFit** (`CROSSFIT`) | i sollevamenti (power clean, hang clean, clean and press, push press, thruster), la ginnastica (trazioni, dip, verticali), i multiarticolari | i sollevamenti solo da esperienza oltre i due anni e livello almeno intermedio | pratica comune, da confermare |
| **Palestra** (`STRENGTH`) | è la palestra stessa: nessuno spazio in più | — | — |
| **Allenamento, altro** (`TRAINING`, `OTHER`) | niente di specifico | — | — |

**Come entra nella scheda.**
- **La disciplina principale** è quella con più volume a settimana (km o sedute di `AthleteDiscipline`), o quella
  della gara che l'atleta prepara (un obiettivo maratona, Hyrox, OCR). Le altre pesano meno.
- **Uno spazio della disciplina** in ogni seduta, due se l'obiettivo è quello sport: lo riempie un esercizio con
  quella disciplina in `serves`, dopo i principali e prima del core.
- **Il punteggio dei candidati** (§6, passo D) premia gli esercizi che servono le discipline dell'atleta, pesati
  sul volume di ognuna: chi corre 40 km e nuota una volta ha soprattutto esercizi da corridore.
- **Vicino alla gara** (una gara segnata nei prossimi 14 giorni della disciplina principale): mantenimento, una
  seduta pesante ogni 7-10 giorni e volume ridotto (Rønnestad e Mujika). Proposta, da confermare.
- **I limiti dello sport** (la colonna «cosa evita») diventano filtri del passo D e scambi dello scheletro, come le
  gambe pesanti prima delle ripetute.

## 6. L'algoritmo: cosa fa Java, cosa fa il modello

> **[28/11]** **Superato dal 28/11: questa sezione è l'algoritmo di prima.** Con i passi A-F uscivano schede povere - il
> goblet squat come fondamentale di un intermedio, i piegamenti al posto della panca per chi corre - e dei perché che non
> stavano in piedi, perché a scrivere il perché era chi non aveva scelto la scheda. Oggi: **A** `GymNeeds` non c'è più, la
> richiesta è `GymBrief` e il resto è il ritratto (`AthletePortrait`); **B** le parole non passano più da un vocabolario
> chiuso (`GymWordsReader`, corsia `gym-words`, tolti): arrivano così come sono a chi progetta; **C** lo scheletro
> (`GymSkeleton`) non c'è più: divisione, ordine, serie, ripetizioni e recuperi li decide il modello dalle regole di
> `GymRules.TEXT`; **D** niente più punteggi né quattro candidati: il modello riceve tutto il catalogo, da cui Java toglie
> solo dei fatti (`GymCatalogue`: il luogo, un dolore forte da 6 in su, la spalla da 3 in su o con un infortunio aperto; il
> livello non toglie niente); **E** `GymPlanFromCatalog` non c'è più: progetta `GymDesigner`, e un esercizio che non va si
> richiede al modello, solo quello, fino a due volte, poi esce dalla scheda (`GymCardCheck`); **F** il ripiego senza
> modello non c'è più: la pagina lo dice e si riprova. `docs/prodotto/MODELLO.md` §6, `docs/DECISIONI.md` 2026-11-28 (9).

Java fa la struttura e i filtri; il modello fa solo quello che Java non sa leggere (le parole) e la scelta
finale fra pochi candidati, con il perché. Ogni risposta del modello è controllata dal server, e **senza il
modello il builder funziona lo stesso** - se l'atleta non ha scritto parole da leggere: con delle preferenze, delle
limitazioni o degli infortuni aperti, senza modello la proposta non c'è (passo B, e DECISIONI 2026-10-05 (2)).

**A. Il bisogno, in Java** (`GymNeeds`): dal brief e dal contesto (§5.1), un oggetto con giorni, divisione,
spazi, minuti, livello, luogo, scopo, giorni prima di una seduta dura, abitudini che contano, esercizi già
fatti con il loro carico.

**B. Le parole, dal modello, solo se ci sono.** Preferenze, limitazioni e infortuni sono testo libero, e una
negazione («niente stacco da terra») o una zona («spalla destra operata») Java non la legge in modo sicuro.
Una chiamata breve li traduce in vincoli chiusi: `{excludeIds, excludePatterns, excludeMuscles,
avoidOverhead, avoidSpinalLoad, avoidJumps, preferIds}` (fatti nel lotto 3: i nomi da escludere, gli schemi, «niente
sopra la testa» e i nomi chiesti; `excludeMuscles`, `avoidSpinalLoad` e `avoidJumps` no - il catalogo non ha i muscoli,
e il carico sulla schiena e i salti passano dagli schemi esclusi). Il server accetta **solo** id del catalogo e valori
degli enum, butta il resto. Il risultato si tiene **per atleta e per impronta del testo** (la chiave nomina
l'atleta: `CacheKeyTenantTest`), con tetto e scadenza come ogni cache: una seconda proposta con le stesse parole
non paga. Senza testo libero, nessuna chiamata. **Se la lettura fallisce e ci sono limitazioni o infortuni**,
non si propone niente e la pagina dice di riprovare: una scheda che ignora una spalla operata è peggio di
nessuna scheda.

**C. Lo scheletro, in Java**: la divisione (§5.2), gli spazi di ogni giorno (§5.3) nell'ordine (§5.4), lo
spazio della disciplina (§5.9), serie, ripetizioni e recuperi (§5.5), gli scambi del giorno prima di una seduta
dura e i limiti di ogni sport (§5.7, §5.9), il mantenimento vicino alla gara, e il conto dei minuti (§5.6).

**D. I candidati, in Java**: per ogni spazio, il catalogo filtrato (schema giusto, luogo, livello non sopra
l'esperienza, tecnica bassa per un principiante, nulla di escluso al passo B, gambe leggere dove serve) e
ordinato per punteggio: serve le discipline dell'atleta, pesate sul volume di ognuna (+, §5.9), lo ha già fatto e
ha un carico (continuità, +), è un base del suo schema (+), varietà fra i giorni (lo stesso esercizio altrove, −),
equilibrio fra un lato e due. I primi quattro. *(05/10: l'equilibrio è mezzo punto in meno a un esercizio a un lato
fuori dallo spazio a una gamba e da quello della disciplina - a pari merito vince il gemello a due lati, e il tempo
contato resta vero; DECISIONI 2026-10-05 (9).)*

**E. La scelta e il perché, dal modello: è la chiamata che c'è già oggi.** Riceve il ritratto (come oggi), il
brief e lo scheletro con i quattro candidati di ogni spazio (id e nome), e risponde con un id per spazio,
**scelto fra i quattro**, il nome di ogni scheda e il suo «Perché questa scheda». Il server controlla ogni id
contro i candidati di quello spazio; un id fuori lista prende il primo candidato. Il perché passa da
`CoachTopicPolicy.screen`, come oggi. **Come si esegue non lo scrive più il modello**: viene dal catalogo,
tradotto e rivisto una volta.

**F. Il ripiego**: modello spento, budget esaurito, risposta illeggibile → il primo candidato di ogni spazio e
un perché fisso dai messaggi («Total body per tre giorni, i multiarticolari prima»). La pagina lo dice in una
riga. È la regola della casa: un fornitore giù fa dire qualcosa a una funzione, non fa una pagina rotta.

**G. Si scrive**: le schede con `catalog_id` e `catalog_linked_by = choice`; nella proposta in sessione, per ogni
esercizio, anche gli altri tre candidati, che diventano le prime proposte di «Sostituisci».

> **[05/10, lotto 3]** Tre cose fatte diversamente da qui sopra. Al passo B il modello risponde con **nomi** e non con
> id: gli id dei 169 esercizi nel prompt costavano circa tremila token a lettura, e i nomi li risolve
> `ExerciseCatalog.meaning` nelle due lingue, come nella chat; e **ogni** parola non letta ferma la proposta, anche le
> sole preferenze. Al passo E una risposta **trattenuta** dai controlli fa il ripiego, non un errore. Al passo G gli
> altri tre candidati **non** si tengono in sessione: «Sostituisci» li ricalcola da Java (lotto 4). DECISIONI
> 2026-10-05 (2).

**Il costo**: oggi una chiamata con il ritratto (3.500-4.500 token in entrata) e circa 2.500 in uscita, perché
il modello scrive anche le note di esecuzione. Dopo: la stessa chiamata, con circa 1.500 token in più di
candidati e circa 600 in uscita; più la lettura delle parole, 400-600 token, solo quando ci sono e solo la
prima volta. Il totale scende, perché l'uscita costa quattro volte l'entrata (`AiSpendMeter`).

> **[05/10, scan del ramo]** Misurato sul codice del lotto 3: i candidati sono circa 1.500 token con due o tre schede e
> 2.400-3.000 con sei; l'uscita circa 180 per scheda (circa 1.100 con sei, tetto 1.500); la lettura delle parole ha un
> tetto di 600 (era 300, e una risposta tagliata fermava la proposta). In più il secondo controllo sulla scelta.

## 7. Collegare gli esercizi scritti a mano, e il menu a tendina

Luca: *«quando scrivo un nome a mano, devo avere una lista a tendina per scegliere l'esercizio, l'utente può cliccare
per autocomplete, così riduciamo i nomi esercizi che non sono nel catalogo»*, e *«se lo user non seleziona un
esercizio tra la lista e inserisce un testo a caso, quello viene trattato come esercizio a sé; mettere un consiglio
sotto o sopra l'input di preferire il nome che trova nella lista»*. Rivisto con l'architetto il 04/10.

### 7.1 Dove si scrive un nome a mano

1. La nuova scheda, righe vive e stampo: `fragments/plan-create.html` (`exercises[i].name`), rinumerata da `reindex`
   in `app.js`; porta a `TrainingPlanService.createStarted`.
2. Il foglio «Modifica scheda»: `fragments/plan-builder.html` (`data-plan-field="exercise-name"`), rinumerato da
   `renumber`; porta a `saveAll` → `applySnapshot` / `mergeFields`. *(Dal 05/10 il foglio non c'è: il nome si scrive
   nella carta della scheda, `plan-builder.html :: nameField`, un esercizio per modulo, e porta a `saveAll` →
   `mergeFields`; DECISIONI 2026-10-05 (12).)*
3. Il tracker, l'esercizio aggiunto in seduta: `fragments/workout-tracker.html` (`hx-post` all'uscita dal campo);
   porta a `WorkoutSessionService.saveExercise`, e `keepAddedExercises` lo copia nella scheda.
4. Il record scritto a mano: `history/records.html` (`label`), al lotto 6.

### 7.2 Il menu a tendina: il catalogo nel browser, filtrato da `app.js`

Scartati il `<datalist>` (il filtro lo fa il browser sul testo: «bench» non trova mai «Panca piana», e non porta un
id) e una ricerca sul server a ogni lettera (una richiesta a ogni pausa, dal telefono in palestra, con risposte fuori
ordine e un limite per atleta da tenere). Scelta, dell'architetto:
- > **[04/10, fatto]** L'indirizzo è fisso, `GET /esercizi/catalogo.json`, con un giorno di cache privata e
  > l'impronta nell'`ETag` (304): l'impronta nell'indirizzo andava scritta in ogni pagina, e un catalogo vecchio di un
  > giorno non sbaglia, perché gli id non spariscono (DECISIONI 2026-10-04 (24)). Il testo qui sotto è la proposta
  > dell'architetto.
- **Il catalogo come JSON**, `GET /esercizi/catalogo-{impronta}.json`, costruito da `ExerciseCatalog` in memoria:
  per ogni esercizio l'id, i due nomi, e le chiavi di ricerca già normalizzate da Java. Indirizzo **autenticato**,
  `Cache-Control: private, max-age=31536000, immutable`, circa 8 KB compressi; l'impronta è lo SHA-256 del contenuto,
  quindi cambia il catalogo, cambia l'indirizzo. Si scarica al primo campo toccato, poi niente rete.
- **Una normalizzazione sola**: le chiavi le calcola Java con la funzione della chat; lo script normalizza solo la
  domanda (accenti via, minuscole) e confronta per inizio di parola. Una prova confronta le due.
- **Aggancio per delega**: `data-catalog-field` sul campo, stampi compresi, e un `focusin` sul documento: le righe
  clonate e gli scambi HTMX funzionano senza riagganci.
- **L'elenco**: uno solo, sotto il campo attivo, nel flusso della pagina (dentro il `<dialog>` del foglio, fuori dal
  `<label>`). ARIA combobox 1.2: frecce, Invio sceglie e non invia, Esc chiude l'elenco e **non** il foglio. Da due
  lettere, al più sei righe alte 44, il nome nella lingua dell'interfaccia e sotto l'altro nome quando è quello che ha
  trovato.
  > **[09/10, fatto]** Dopo le sei del catalogo, **tutti** i nomi che l'atleta ha scritto, nelle schede e negli
  > allenamenti, che non sono del catalogo e corrispondono, con «Dai tuoi inserimenti» sotto (`GET /esercizi/miei.json`, suoi soltanto, `no-store`, riletto a ogni campo
  > toccato); l'elenco scorre oltre 320 punti. Sceglierne uno lascia vuoto l'id (DECISIONI 2026-10-09 (11)).
- **Il tocco non toglie il fuoco** (`pointerdown` con `preventDefault`): altrimenti «pan» all'uscita dal campo e
  «Panca piana» alla scelta sono due salvataggi sulla stessa riga, la trappola della spunta persa (26/09). Nel tracker
  la scelta lancia un evento che salva subito; l'uscita dal campo, dopo, riscrive lo stesso nome (htmx ricorda il
  valore per ogni evento): due scritture uguali, nessun danno (scan del ramo, 05/10).
- **L'id viaggia in un campo nascosto** (`exercises[i].catalogId`, `catalogId` nel tracker), rinumerato con il nome;
  lo script lo svuota appena il testo non è più il nome scelto.
- **Il consiglio**, sotto il campo: *«Scegli dalla lista: lo storico e i record lo riconoscono in tutte e due le
  lingue. Un nome nuovo resta un esercizio a sé.»* Mai un blocco (regole 6 e 9). All'uscita dal campo, se il testo
  non è collegato ma c'è un candidato forte, una riga da toccare: «Intendevi Panca piana con bilanciere?».
- **Senza script**: il campo di testo di oggi e il collegamento per sinonimi fatto dal server al salvataggio. Nessun
  comando morto.

### 7.3 Il server: il collegamento segue il nome

Una regola in un posto solo, `CatalogLink`:
- **Nome non mandato**: non si tocca niente.
- **Nome uguale a quello salvato, senza un id nuovo**: il collegamento resta com'è.
- **Id valido e nome che è uno dei suoi due**: `choice`. Valido vuol dire la forma giusta, presente nel catalogo, non
  ritirato; il nome normalizzato uguale a `nameIt` o `nameEn`.
- **Tutto il resto** (id ignoto o ritirato, o «Panca piana stretta» dopo aver scelto «Panca piana»): l'id si butta, il
  nome resta dell'atleta, e si prova il sinonimo univoco in memoria (`alias`, o niente).
- **Un id sbagliato non rifiuta mai il salvataggio** (una pagina aperta prima di un rilascio lo manda) e non si scrive
  nel registro.

Si applica in `createStarted`, `mergeFields` (e fino al 05/10 `applySnapshot`, andato con il foglio), `saveExercise`; `copyInto` e `keepAddedExercises`
copiano il collegamento; `createScanned`, `appendScanned` e `createDrafted` provano i soli sinonimi. Il foglio
rimandato indietro per un valore sbagliato («5000 kg») tiene la scelta (`TypedSheet`).

> **[05/10, Luca]** **Un nome riconosciuto prende il nome standard.** *«Se metto panca piana ma abbiamo Panca Piana deve
> diventare nome standard»*, e *«i nomi devono essere case insensitive»*: un nome scritto (o riscritto, anche solo
> nelle maiuscole) che è un nome o un sinonimo del catalogo si salva con il nome del catalogo nella lingua
> dell'atleta (`CatalogLink.standardName`), su ogni strada (`TrainingPlanService.addNamed`, `CatalogLink.follow`). Non
> il nome libero, che resta un esercizio a sé, e non quello collegato dall'atleta con «Collega». `V140` lo ha fatto una
> volta per gli esercizi delle schede già collegati per sinonimo. DECISIONI 2026-10-05 (11).
>
> **[05/10, Luca]** **Lo decide il nome, e solo lui**: *«se lo user seleziona un nome dal menu a tendina o scrive un
> nome identico (case insensitive) deve essere collegato automaticamente, se invece scrive un nome che non esiste deve
> essere trattato come un esercizio a sé, in modifica deve poter cambiare nome con le stesse regole del menù a
> tendina»*. Un sinonimo vale come un nome. Rinominare con un nome libero scioglie il collegamento; «Collega» non c'è
> più (§7.4). DECISIONI 2026-10-05 (13).

### 7.4 I nomi che restano liberi

1. **Il modello, una volta** (lotto 5): per i nomi senza sinonimo, Java prende i 10-15 esercizi più vicini e il modello
   sceglie uno di loro o «nessuno», dove `ExerciseReader` già legge cosa carica un esercizio; si rilegge solo quando il
   nome cambia.
2. **L'atleta corregge**: sotto l'esercizio, piccolo, «collegato a: Panca piana con bilanciere · cambia»
   (`catalog_linked_by = athlete`, che una rilettura non sovrascrive).
3. **Le schede che ci sono già** si collegano a fette, con i soli sinonimi; il modello solo per quelle che si aprono
   di nuovo.
4. **Non collegato** resta com'è oggi, con la sua lettura del carico.

> **[05/10, lotto 5]** Fatti i punti 2, 3 e 4, con il parere di un architetto. Il **punto 1, il modello, è rimandato**:
> con il menu a tendina, il builder e i sinonimi i nomi liberi che restano vengono da foto, bozze della chat e menu
> ignorati, e un collegamento sbagliato del modello unisce in silenzio due record (`bestLifts` raggruppa per
> esercizio). **Luca, 05/10: non si fa** (DECISIONI 2026-10-05 (8)); `MODEL` è uscito dall'enum e dal vincolo di
> `V139` prima che arrivasse in produzione. Il punto 2 sta nella pagina della scheda e non in «Modifica scheda»:
> lì il nome e l'id nascosto si seguono, e un secondo campo per riga toccava i salvataggi del foglio. «Scollega» scrive
> `ATHLETE` senza id, e il vincolo di `V139` lo ammette. Il punto 3 gira all'avvio, non a ogni apertura, e collega anche
> le sedute già fatte: senza, la panca di prima e quella di adesso erano due righe nei record.
>
> **[05/10, Luca]** Il punto 3 ha fatto il suo giro al primo avvio in produzione (102 esercizi delle schede e 29 delle
> sedute) ed è **tolto**: rileggeva a ogni avvio i nomi liberi di tutti, per non trovare niente, e l'unico caso in cui
> avrebbe collegato ancora qualcosa - un sinonimo nuovo nel catalogo - è quello che Luca esclude: *«se lo user non li ha
> collegati sono esercizi a sé»*. Un nome si collega quando si scrive. DECISIONI 2026-10-05 (11).
>
> **[05/10, Luca]** E il **punto 2 è tolto**: *«Lo user non deve sapere collegato a»*, e «Collega», «Scollega» e
> «collegato a» *«togli tutto»*. Il collegamento lo decide il nome (§7.3); `V140` ha sciolto i collegamenti fatti a mano,
> con le sedute che «Collega» aveva portato con sé. Un nome che il catalogo non riconosce è un esercizio a sé, e
> «Panca personal» resta «Panca personal». DECISIONI 2026-10-05 (13).
>
> **[07/12, Luca]** Un'eccezione al punto 3, per nome: sette nomi della scheda «Ipertrofia» sono diventati sinonimi (due
> ambigui con la scelta di Luca: «Pec fly» la pectoral machine, «Flessioni delle gambe» il leg curl sdraiato), e `V276` ha
> collegato una volta le schede e le sedute già salvate con quei nomi, lasciando il nome com'era. La regola resta per tutti
> gli altri nomi liberi. DECISIONI 2026-12-07 (2).


### 7.5 Il catalogo con i filtri (25/11)

Un foglio, quattro posti (`docs/DECISIONI.md` 2026-11-25 (5)): il «+» della scheda e della seduta (più scelte, che partono con il
modulo come `catalogId`, o il nome scritto come `name`), i cursori accanto a un nome (una scelta, scritta nel campo come una
del menu a tendina), il «+» della creazione guidata (le carte le fa il browser) e «Sostituisci» (sotto ai simili, i soli
contati allo stesso modo: `GymCandidates.countedAlike`).
- **Le voci**: Zona dai muscoli principali (`Muscle.zone`), Attrezzo (`Equipment.tool`: l'EZ col bilanciere, «nessuno» col
  corpo libero), Tipo dallo schema (`Pattern.kind`). Solo le voci che il catalogo ha, nell'ordine degli enum.
- **Le righe**: `CatalogSheet`, scritte dal server all'apertura (`GET /esercizi/scegli?modo=tanti|uno`), con le voci nei
  `data-*` e le chiavi di ricerca normalizzate da `ExerciseCatalog.normalize`; i più usati dall'atleta nell'ultimo anno in
  cima (`RecentTrainingRepository.mostUsed`).
- **Lo script**: `static/js/catalogo.js`, le regole pure provate in `mobile/tests/catalogo.test.mjs`. Chi apre il foglio
  porta `data-catalog-open`; la scelta va a `form[data-catalog-adds]`, al campo di `data-catalog-for`, o alle carte
  (`data-catalog-cards`).

## 8. «Sostituisci»

Sotto ogni esercizio, nelle linguette della proposta e sulla scheda: un foglio con 3-4 esercizi **simili** -
stesso schema, stesso muscolo principale, fattibili nel luogo dell'atleta, non esclusi dalle sue limitazioni -
calcolati da Java, nessuna chiamata. Un tocco sostituisce l'esercizio e tiene serie, ripetizioni e recuperi.
Il server controlla che l'id sia fra quelli proposti e che la scheda sia dell'atleta (la proprietà dentro la
query, come ovunque). Senza script, il foglio è una pagina (`?sostituisci=`), come le altre.

> **[05/10, lotto 4]** Fatto sulla scheda soltanto: le linguette della proposta si creano insieme e si correggono dopo,
> una per una, come ha deciso il builder del 04/10. I simili non guardano le limitazioni dell'atleta - leggerle vuol
> dire il modello, e il foglio deve aprirsi senza: sono lo stesso movimento, e sceglie l'atleta. Il luogo la scheda non
> lo sa: vengono prima quelli che si fanno dove si fa l'esercizio di prima. Il carico si toglie. DECISIONI 2026-10-05
> (4). **[05/10, scan del ramo]** I simili si contano anche allo stesso modo - ripetizioni, secondi o metri - perché
> la sostituzione tiene le ripetizioni: un plank sostituito con un dead bug restava «30-45"». Un esercizio che non ne ha
> (il farmer's walk, il solo trasporto a metri) apre il foglio con la frase che lo dice. DECISIONI 2026-10-05 (7).

## 9. Le barre a trattini

**Un componente solo, quello dell'onboarding**: un trattino per passo, alto 5, fatti pieni, quello in corso pieno
e largo il doppio con il bagliore, gli altri vuoti; sopra, a destra, «Passo 2 di 4» e il nome del passo. Dove va:

| Dove | Oggi | Dopo |
|---|---|---|
| Onboarding | trattini | il componente comune, com'è (il riferimento) |
| Check-up | trattini alti 3, senza quello in corso | il componente comune |
| Crea una nuova scheda | pallini con il nome di ogni tappa | trattini; «Passo 2 di 4 · Giorni» sopra; le tappe si rinumerano come oggi (2 per la scheda scritta a mano, 4 per Myono) |
| Fogli a passi («Nuova seduta», «Segna una gara») | solo «Passo 1 di 2» | trattini sotto l'occhiello |

Una prova tiene la regola: ogni barra di avanzamento delle pagine rese usa la classe comune, e nessuna regola del
foglio disegna un pallino di avanzamento. `PlanCreateWizardTest.progressUsesTheExistingAddExerciseComponent`, che
oggi chiede i pallini con il nome, **si sposta** sulla regola nuova. Il 2026-10-04 (20) di `DECISIONI.md` prende
una nota datata: la barra coerente con quella dell'app è quella a trattini.

## 10. Sicuro

- **Nessuna chiamata esterna in produzione**: il catalogo si importa a mano da un commit fissato; la licenza
  sta scritta accanto.
- **Il catalogo non si scrive da nessuna pagina**: nessun endpoint lo modifica; cambia solo con un rilascio. Il JSON
  per il browser è in sola lettura, autenticato, uguale per tutti e senza niente di nessuno.
- **Un id che arriva da un modulo non si crede**: `CatalogLink` lo controlla in memoria (forma, esistenza, non
  ritirato, nome che corrisponde) e lo butta altrimenti, senza rifiutare il salvataggio e senza scriverlo nel registro.
- **Ogni risposta del modello è chiusa**: id del catalogo che il server ha offerto, valori degli enum; il resto
  si butta. Il perché passa da `CoachTopicPolicy`; le istruzioni di esecuzione sono testo fisso, quindi niente
  consigli di salute scritti al volo.
- **Le parole dell'atleta restano dal lato dell'atleta** nei prompt (`UnnamedMedicines` le trova lì), e non
  entrano mai nel catalogo comune.
- **Le cache nominano l'atleta**; il catalogo in memoria non ha niente di nessuno.
- **Le istruzioni si stampano con `th:text`** (`UnescapedOutputTest`); l'import rifiuta un testo con markup.
- **Niente dati personali nelle migrazioni**: solo il catalogo.

## 11. Scalabile

- **Proporre una scheda non fa query sul catalogo**: è in memoria. Lo storico dell'atleta (esercizi fatti, carico
  più alto, ultima volta) è **una** query raggruppata per `catalog_id`, non una per esercizio.
- **Al più due chiamate al modello per proposta**, la prima solo con testo libero e solo la prima volta; tutte
  da `AiBudgetGuard`, come ogni altra. In più il secondo controllo sulla scelta, come per ogni testo che l'atleta
  legge: si paga, e non conta fra le sue interazioni (scan del ramo, 05/10).
- **Collegare i nomi liberi** costa zero chiamate: i sinonimi in Java, e il resto resta un esercizio a sé (il modello
  sui nomi liberi non si fa, e «Collega» è tolto: Luca, 05/10).
- **Le migrazioni sono additive**, le colonne nuove nullabili, con il loro indice; nessun riempimento dentro la
  migrazione.

## 12. I lotti

Ogni lotto finisce come il flusso di `CLAUDE.md`: prove viste fallire, suite verde da pulito, le IT sul banco locale
quando c'è una query o una migrazione, documenti nello stesso commit, catture a 390 e 360 per l'interfaccia, un commit
sul ramo appena è verde. Codice semplice (Luca, 04/10: *«codice semplice e capibile, no pattern troppo complessi»*):
classi con una responsabilità che si dice in una riga, nessuna interfaccia con un'implementazione sola, nessuna
fabbrica per un prodotto solo. Le regole della §5 sono scritte da Claude dalle fonti, su delega di Luca (04/10:
*«inizia l'implementazione»*), come le regole dei piani del 03/10; Davide le rivede (`DA-FARE.md` §33).

**Lotto 0 - Le barre a trattini.** Il componente dell'onboarding diventa comune (§9); la creazione scheda, il check-up
e i fogli a passi lo usano. Prove: ogni barra resa usa la classe comune; nessuna regola disegna un pallino di
avanzamento; la creazione scheda ha 2 trattini sulla strada scritta a mano e 4 su quella di Myono. Catture.

**Lotto 1 - Il catalogo.** `catalogo/esercizi.json` (appendice A: id, nomi, sinonimi univoci, parole di ricerca,
schema, attrezzo, livello), `V138`, `ExerciseCatalogLoader`, `ExerciseCatalog` (di sola lettura, `of(lista)`), la
ricerca nelle due lingue, `catalogo-id-pubblicati.txt`. Prove: il JSON valido (le condizioni della §4.2), ogni
esercizio trovato con il nome dell'altra lingua, ogni schema con i suoi esercizi; la scrittura all'avvio sul banco
locale (una seconda partenza non scrive niente; un id tolto dal JSON non si ritira). Niente interfaccia. «Ogni schema
con un esercizio a corpo libero e uno in palestra» passa al lotto 2, con `minPlace`: è lì che il luogo si scrive, e
l'isolamento della coscia e del petto a corpo libero non ce l'hanno.

**Lotto 1b - Il collegamento, la chat, il menu.** In due commit:
- *senza interfaccia*: `V139`, `CatalogLink` in tutte le strade di scrittura (§7.3), `bestLifts` per
  `COALESCE(catalog_id, nome)`, e la scala esatto/simile/niente negli strumenti della chat (§4.5) - una query sola per i
  nomi distinti dell'atleta (al più 200), parole vuote escluse, prefisso da tre lettere, al più tre simili, la frase
  scritta dal server;
- *con l'interfaccia*: il JSON per il browser e il menu a tendina nei punti 1-3 della §7.1, con il consiglio (§7.2).
  Catture.

**Lotto 2 - Le regole da PT in Java.** Il JSON prende `role`, `technique`, `unilateral`, `load`, `minPlace`, `serves`,
`cueIt`, `cueEn`. `GymNeeds`, lo scheletro, le tabelle della §5, le discipline (§5.9), i candidati, i minuti; tutto
senza database e senza modello, provato su atleti tipo: principiante a casa due giorni, chi corre quattro volte e fa
palestra due, trail, bici, nuoto tre volte, Hyrox quattro giorni a tre settimane dalla gara, OCR, CrossFit esperto,
massa cinque giorni, spalla operata.

**Lotto 3 - Lo scrittore.** Il passo B (le parole libere in vincoli chiusi) e il passo E (la scelta fra quattro, il
perché) della §6, il ripiego senza modello (il primo candidato e un perché fisso), le schede scritte con `catalog_id`
e le note di esecuzione dal catalogo. Dietro **`GYM_PLAN_FROM_CATALOG_ENABLED`**, acceso per default (architetto: è il
lotto in cui sono in gioco le regole e la qualità delle schede); spento, lo scrittore di oggi, tenuto fino alla data
scritta in `DA-FARE.md`. Riga in `OPERAZIONI.md`; `MODELLO.md` §1 e §6. *(05/10: l'interruttore e lo scrittore di
prima per il builder sono tolti, Luca: «toglila subito»; DECISIONI 2026-10-05 (9).)*

**Lotto 4 - «Sostituisci».** §8: nelle linguette della proposta e sulla scheda; i simili da Java.

**Lotto 5 - I nomi che restano liberi.** §7.4.

**Lotto 6 - Lo storico e i record per esercizio.** Lo storico di un esercizio per `catalog_id` fra schede diverse; il
record scritto a mano con il menu a tendina (§7.1, punto 4) e collegato come gli altri.

## 13. Stato dei lotti

| Lotto | Stato |
|---|---|
| 0. Le barre a trattini | **fatto** (04/10, DECISIONI 2026-10-04 (21)) |
| 1. Il catalogo | **fatto** (04/10, DECISIONI 2026-10-04 (22)) |
| 1b. Il collegamento, la chat, il menu | **fatto** (04/10, DECISIONI 2026-10-04 (23) e (24)); il menu attende il via di Luca per `main` |
| 2. Le regole da PT in Java | **fatto** (05/10, DECISIONI 2026-10-05) |
| 3. Lo scrittore | **fatto** (05/10, DECISIONI 2026-10-05 (2)); la strada vecchia tolta il 05/10 (DECISIONI 2026-10-05 (9)) |
| 4. «Sostituisci» | **fatto** (05/10, DECISIONI 2026-10-05 (4)): sulla scheda, non nelle linguette della proposta |
| 5. I nomi che restano liberi | **fatto senza il modello** (05/10, DECISIONI 2026-10-05 (6)): collega, cambia, scollega, e le righe di prima con i sinonimi; il modello (5b) **non si fa** (Luca, 05/10, DECISIONI 2026-10-05 (8)); il giro all'avvio tolto (11), e «Collega», «Scollega» e «collegato a» tolti lo stesso giorno: lo decide il nome (DECISIONI 2026-10-05 (13)) |
| 6. Lo storico e i record per esercizio | **fatto** (05/10, DECISIONI 2026-10-05 (5)): il record a mano si collega dal nome, senza colonna; il nome mostrato nella lingua del momento (§4.4) non si fa (Luca, 05/10) |
| 2 e 3, dal 28/11 | **superati** (28/11, DECISIONI 2026-11-28 (9)): la scheda la progetta il modello con le regole come contesto (`GymDesigner`, `GymRules`, `GymCatalogue`, `GymCardCheck`); lo scheletro, i candidati a punteggio, la lettura delle parole e il ripiego senza modello sono tolti. Resta in `DA-FARE.md` §112 |
| Scan del ramo | **fatto** (05/10, DECISIONI 2026-10-05 (7)): tre revisori, i rilievi corretti con le loro prove; quello che resta è in `DA-FARE.md` §33 |

## Appendice A — La selezione proposta

Dal dataset del 04/10 (commit `f00c92c7`), ogni nome verificato: **152 da free-exercise-db e 15 nostri**, 167 in
tutto, divisi per schema. *(Dal lotto 2 i nostri sono 17, 169 in tutto: il pike push-up e le Y-T-W da proni, per la
palestra a corpo libero.)* Livello (della sorgente): 107 principiante, 39 intermedio, 6 esperto. Attrezzi: manubri 31,
bilanciere 29, corpo libero 21, cavi 19, macchine 19, altro 13, kettlebell 8, elastici 3, bilanciere EZ 2, palla
medica 2, fitball 1, nessuno 4. Le discipline che ogni esercizio serve (`serves`) si scrivono nel lotto 2, con la
tabella della §5.9. Davide la rivede (`DA-FARE.md` §33): togliere, aggiungere, correggere un nome italiano.

> **[10/10, Hyrox e CrossFit]** 35 esercizi in più, **204 in tutto (169 da free-exercise-db e 35 nostri)**. Luca: *«prepara
> l'aggiunta mirata ma che sia comunque completa al 100% per Hyrox e una grande dose per CrossFit»*, *«se qualche esercizio
> non è presente nel catalogo ma è un esercizio fondamentalmente di Hyrox e CrossFit, mettilo»*, *«assicurati che non ci
> siano duplicazioni»*, *«fai delle ricerche su internet»*. Le otto stazioni dell'Hyrox c'erano già tutte; entrano la
> preparazione che le fonti nominano. **Hyrox**: Standing Long Jump e Backward Drag (la slitta all'indietro), e nostri il
> sandbag alla spalla e lo step-down; e l'Hyrox fra le discipline dello stacco a una gamba e della camminata laterale con
> l'elastico. **CrossFit, da free-exercise-db**: Clean (girata completa), Clean and Jerk (slancio), Snatch, Power Snatch,
> Hang Snatch, Split Jerk, Power Jerk (push jerk), Overhead Squat, Snatch Balance, Clean Pull, Snatch Pull, Muscle Up (agli
> anelli), Ring Dips, Battling Ropes, Sit-Up. **CrossFit, nostri** (la fonte non li ha): thruster con bilanciere, sumo
> deadlift high pull, toes to bar, trazioni kipping, chest to bar, muscle-up alla sbarra, double under, wall walk, sit-up
> alla GHD, pistol squat, camminata in verticale, devil press, strappo con manubrio, girata e spinta con manubrio, swing
> americano, affondi camminati con peso sopra la testa. **Sinonimi**: «thruster» passa al bilanciere; «box jump over» al
> box jump, «bar facing burpee» e «lateral burpee» al burpee (varianti dello stesso esercizio, non voci nuove); lo SkiErg
> serve anche il CrossFit; «Air bike» ha l'attrezzo «macchina» (in free-exercise-db quell'id è un crunch a terra). Lasciati
> fuori perché nessuna fonte li dà come fondamentali: wall sit, trasporti in front rack, suitcase carry, L-sit, V-up; e le
> varianti con il kettlebell di strappo e tirata alta sumo, già coperte da manubrio e bilanciere. Gli esercizi nuovi sopra la
> testa sono in `GymCandidates.OVERHEAD`, e le parole dei nomi nuovi in `ExerciseTable` (cosa carica un esercizio, senza
> chiederlo al modello). DECISIONI 2026-10-10.
>
> **[28/11]** L'elenco degli esercizi sopra la testa è ora `GymCatalogue.OVERHEAD` (era `GymCandidates.OVERHEAD`): con un
> dolore alla spalla da 3 in su, o un infortunio aperto alla spalla, escono dal catalogo che il modello riceve, insieme alle
> spinte e alle tirate verticali.
>
> **[10/10, (2)] I muscoli.** Ogni voce ha anche `primaryMuscles` e `secondaryMuscles`, dai gruppi di free-exercise-db più
> il tibiale: i principali si aggiungono alle zone del dolore dello schema e arrivano al modello accanto a ogni candidato, e
> un esercizio collegato prende il carico dalla sua voce invece che dal nome. DECISIONI 2026-10-10 (2).

> **[05/10, lotto 2]** Due esercizi nostri in più, 169 in tutto (152 e 17): **piegamenti a V** (spinta verticale) e
> **Y-T-W a terra** (scapole), perché a corpo libero non c'erano una spinta sopra la testa per principianti né una
> tirata.

> **[04/10, lotto 1]** La proposta ne aveva 153: **Lying Triceps Press** è uscita al momento di scrivere il file,
> perché nella sorgente è la stessa French press della EZ-Bar Skullcrusher, e i due nomi italiani si sarebbero
> collegati tutti e due a «french press» (un sinonimo porta a un esercizio solo).

| Schema | Quanti | Esercizi |
|---|---|---|
| Squat (dominanza di ginocchio) (`SQUAT`) | 11 | Barbell Squat, Front Barbell Squat, Goblet Squat, Dumbbell Squat, Bodyweight Squat, Box Squat, Leg Press, Hack Squat, Smith Machine Squat, Front Squats With Two Kettlebells, Chair Squat |
| Hinge (dominanza d'anca) (`HINGE`) | 14 + 1 | Barbell Deadlift, Romanian Deadlift, Stiff-Legged Dumbbell Deadlift, Trap Bar Deadlift, Sumo Deadlift, Kettlebell One-Legged Deadlift, Good Morning, Barbell Hip Thrust, Barbell Glute Bridge, Single Leg Glute Bridge, Hyperextensions (Back Extensions), Pull Through, Glute Ham Raise, Superman; **nostri:** Nordic hamstring curl |
| Una gamba, e le anche (`SINGLE_LEG`) | 10 + 3 | Dumbbell Lunges, Barbell Lunge, Barbell Walking Lunge, Bodyweight Walking Lunge, Dumbbell Rear Lunge, Elevated Back Lunge, Split Squat with Dumbbells, Dumbbell Step Ups, Barbell Step Ups, Monster Walk; **nostri:** Bulgarian split squat, Sandbag lunge (Hyrox), Lateral lunge |
| Isolamento di coscia (`KNEE_ISOLATION`) | 4 | Leg Extensions, Lying Leg Curls, Seated Leg Curl, Ball Leg Curl |
| Polpacci e tibiali (`CALVES`) | 5 + 1 | Standing Calf Raises, Seated Calf Raise, Standing Dumbbell Calf Raise, Calf Press On The Leg Press Machine, Dumbbell Seated One-Leg Calf Raise; **nostri:** Tibialis raise |
| Spinta orizzontale (`HORIZONTAL_PUSH`) | 13 | Barbell Bench Press - Medium Grip, Barbell Incline Bench Press - Medium Grip, Dumbbell Bench Press, Incline Dumbbell Press, Decline Barbell Bench Press, Machine Bench Press, Leverage Chest Press, Close-Grip Barbell Bench Press, Pushups, Incline Push-Up, Decline Push-Up, Push-Ups - Close Triceps Position, Dips - Chest Version |
| Isolamento del petto (`CHEST_ISOLATION`) | 6 | Dumbbell Flyes, Incline Dumbbell Flyes, Cable Crossover, Low Cable Crossover, Butterfly, Flat Bench Cable Flyes |
| Spinta verticale (`VERTICAL_PUSH`) | 8 | Standing Military Press, Seated Barbell Military Press, Dumbbell Shoulder Press, Arnold Dumbbell Press, Machine Shoulder (Military) Press, Push Press, Two-Arm Kettlebell Military Press, Handstand Push-Ups |
| Spalle, cuffia dei rotatori e trapezi (`SHOULDER_ISOLATION`) | 14 | Side Lateral Raise, Seated Side Lateral Raise, Cable Seated Lateral Raise, Front Dumbbell Raise, Reverse Flyes, Reverse Machine Flyes, Cable Rear Delt Fly, Face Pull, Barbell Shrug, Dumbbell Shrug, External Rotation, External Rotation with Band, Band Pull Apart, Dumbbell Scaption |
| Tirata orizzontale (`HORIZONTAL_PULL`) | 9 | Bent Over Barbell Row, One-Arm Dumbbell Row, Bent Over Two-Dumbbell Row, Seated Cable Rows, T-Bar Row with Handle, Leverage Iso Row, Inverted Row, Dumbbell Incline Row, Alternating Renegade Row |
| Tirata verticale (`VERTICAL_PULL`) | 9 | Pullups, Chin-Up, Band Assisted Pull-Up, Wide-Grip Lat Pulldown, Close-Grip Front Lat Pulldown, V-Bar Pulldown, Underhand Cable Pulldowns, Straight-Arm Pulldown, Rope Climb |
| Bicipiti (`BICEPS`) | 8 | Barbell Curl, EZ-Bar Curl, Dumbbell Bicep Curl, Hammer Curls, Incline Dumbbell Curl, Preacher Curl, Concentration Curls, Standing Biceps Cable Curl |
| Tricipiti (`TRICEPS`) | 8 | Triceps Pushdown, Triceps Pushdown - Rope Attachment, Cable Rope Overhead Triceps Extension, EZ-Bar Skullcrusher, Standing Dumbbell Triceps Extension, Tricep Dumbbell Kickback, Dips - Triceps Version, Bench Dips |
| Core (`CORE`) | 14 + 4 | Plank, Dead Bug, Pallof Press, Hanging Leg Raise, Flat Bench Lying Leg Raise, Ab Roller, Barbell Ab Rollout - On Knees, Cable Crunch, Crunches, Reverse Crunch, Russian Twist, Mountain Climbers, Push Up to Side Plank, Kettlebell Turkish Get-Up (Squat style); **nostri:** Side plank, Hollow body hold, Copenhagen plank, Bird dog |
| Trasporti e presa (`CARRY`) | 2 + 1 | Farmer's Walk, Sandbag Load; **nostri:** Dead hang |
| Esplosivi e sollevamenti (`POWER`) | 10 | One-Arm Kettlebell Swings, Box Jump (Multiple Response), Freehand Jump Squat, One-Arm Medicine Ball Slam, Medicine Ball Chest Pass, Kettlebell Thruster, Dumbbell Clean, Power Clean, Hang Clean, Clean and Press |
| Condizionamento (`CONDITIONING`) | 7 + 5 | Sled Push, Sled Drag - Harness, Sled Row, Rowing, Stationary, Air Bike, Rope Jumping, Bicycling, Stationary; **nostri:** Wall ball (Hyrox), Burpee, Burpee broad jump (Hyrox), SkiErg, Sled pull (Hyrox, a corda) |

## Fonti

- [free-exercise-db, il dataset](https://github.com/yuhonas/free-exercise-db) e la sua scheda su
  [apis.io](https://apis.io/providers/free-exercise-db/)
- [wger, documentazione](https://wger.readthedocs.io/) (scartato per la licenza dei dati)
- [ACSM, le linee guida del 2026](https://acsm.org/resistance-training-guidelines-update-2026/), e la notizia su
  [Newswise](https://www.newswise.com/articles/acsm-unveils-landmark-2026-resistance-training-guidelines-first-update-in-17-years)
- [ACSM 2009, Progression Models in Resistance Training for Healthy Adults](https://www.sportgeneeskunde.com/wp-content/uploads/ACSM-Position-Stand-Progression-Models-in-Resistance-Training-for-Healthy-Adults.pdf)
- [NSCA, la programmazione dell'allenamento di forza (riassunto del cap. 17)](https://www.ptpioneer.com/personal-training/certifications/nsca-cscs/cscs-chapter-17/)
- [Schoenfeld et al., volume settimanale e ipertrofia](https://researchgate.net/profile/Brad-Schoenfeld/publication/305455324_Dose-response_relationship_between_weekly_resistance_training_volume_and_increases_in_muscle_mass_A_systematic_review_and_meta-analysis/links/59dc0269458515e9ab4527d6/Dose-response-relationship-between-weekly-resistance-training-volume-and-increases-in-muscle-mass-A-systematic-review-and-meta-analysis.pdf)
- [Wilson et al. 2012, l'interferenza fra corsa e forza (sintesi)](https://ctyeh.com/articles/11865?lang=en)
- [Blagrove et al. 2018, la forza e la corsa di media e lunga distanza](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC5889786/)
- [La forza pesante negli sport di resistenza, sintesi che riprende Rønnestad e Mujika 2014](https://www.frontiersin.org/articles/10.3389/fspor.2022.860685/full)
- [La spalla dei nuotatori e il lavoro a secco sui rotatori](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC10679734/)
- [Le otto stazioni dell'Hyrox](https://fitnessvolt.com/roxrace/stations/)

## Il nome scritto a mano riconosciuto (10/12)

`ExerciseCatalog.recognised(nome)` riconosce in Java un nome scritto a mano: la chiave (nome o sinonimo) più specifica le cui
parole, senza le parole di legame, cominciano tutte come una parola del nome; una chiave di una parola sola solo come prima
parola. Dà la miniatura, la spiegazione e il gruppo di partenza di una riga scritta a mano, senza collegarla. Un nome vero che non
si riconosce o si riconosce male si aggiusta con un sinonimo qui, non con una regola nuova (`docs/DECISIONI.md`, 2026-12-10 (10)).

