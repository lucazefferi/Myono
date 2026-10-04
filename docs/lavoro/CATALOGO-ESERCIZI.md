# Il catalogo degli esercizi, e la scheda costruita come la costruirebbe un personal trainer

**Registro di lavoro. Scritto il 04/10/2026, non ancora avviato.** È il piano della voce §33 di `DA-FARE.md`.
Quando un lotto passa nel codice, la sua riga in fondo (§13) lo dice, il perché va in `docs/DECISIONI.md`, e
i documenti vivi (`docs/prodotto/SPECIFICA.md`, `docs/prodotto/MODELLO.md`) si correggono nello stesso commit.
Questo file **non** descrive com'è l'applicazione oggi: la §2 è una fotografia del 04/10.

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
   seconda metà è una regola di tutto il progetto, scritta anche in `src/main/java/app/hybrx/service/CLAUDE.md`.

**Chi decide cosa.** Le tabelle della §5 (serie, ripetizioni, recuperi, volume, le regole per chi corre) sono
**regole di allenamento**: le decide Davide (`CLAUDE.md`, «Chi decide»). Questo piano le propone con le fonti
accanto; nessuna va in produzione senza il suo sì. Lo stesso vale per la selezione degli esercizi (appendice A)
e per i nomi italiani.

## 2. Fotografia del 04/10: com'è oggi

- **Il nome di un esercizio è testo libero** (`TrainingPlanExercise`: *«No catalogue to pick from»*). Lo scrive
  il modello quando Hybrx propone una scheda (builder e chat, `GymPlanWriter`), l'atleta quando la scrive a mano,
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
- **Niente foto** (Luca). Il catalogo tiene le istruzioni scritte, tradotte. Se un giorno si vorranno le foto,
  sono nello stesso commit della sorgente, con la stessa licenza.

## 4. I dati: le tabelle, e il catalogo in memoria

### 4.1 Due tabelle globali, nessuna riga personale

**`exercise_catalog`** - un esercizio per riga:

| Colonna | Cosa | Da dove |
|---|---|---|
| `id` | `VARCHAR(80)` chiave, l'id della sorgente (`Barbell_Squat`), o `hybrx_` per i nostri | sorgente |
| `source` | `free-exercise-db` o `hybrx`, con `CHECK` | import |
| `name_it`, `name_en` | il nome nelle due lingue dell'app, **tutti e due obbligatori** (`NOT NULL`) | l'inglese ripulito dalla sorgente («Barbell Bench Press - Medium Grip» → «Barbell bench press»), l'italiano tradotto; rivisti da Davide |
| `pattern` | lo schema di movimento (§5.3), enum con `CHECK` | curato |
| `role` | principale, secondario, accessorio, core, condizionamento | curato |
| `mechanic`, `level`, `force` | dalla sorgente, enum con `CHECK` | sorgente |
| `equipment` | l'attrezzo | sorgente |
| `min_place` | il luogo più povero dove si fa (`GymPlace`): corpo libero < casa con manubri < palestra piccola < palestra | calcolato dall'attrezzo, **corretto a mano**: le trazioni sono «a corpo libero» per la sorgente, ma serve una sbarra |
| `primary_muscles`, `secondary_muscles` | `TEXT[]` | sorgente |
| `load` | che cosa carica, l'`ExerciseLoad` che c'è già (gambe pesanti, gambe leggere, sopra, core, condizionamento) | curato; sostituisce la lettura di `ExerciseTable` per gli esercizi del catalogo |
| `technique` | 1-3, quanta tecnica chiede (uno squat con il bilanciere 3, una leg press 1) | curato |
| `serves` | `TEXT[]` delle discipline (`SportType`) per cui l'esercizio è scelto apposta: lo step-up per la corsa e il trail, la rotazione esterna per il nuoto, il wall ball per l'Hyrox. Vuoto per gli esercizi generali | curato (§5.9), rivisto da Davide |
| `unilateral` | un lato per volta | curato |
| `instructions_it`, `instructions_en` | come si esegue, testo semplice | tradotto e rivisto |
| `retired` | tolto dal catalogo ma ancora citato da una scheda: non si propone più, non si cancella | versioni |

**`exercise_catalog_alias`** - i sinonimi, `(alias, exercise_id, lang)`, con l'alias normalizzato (minuscole,
senza accenti, senza punteggiatura) e **unico in tutte e due le lingue insieme**: «panca» e «bench press» portano
allo stesso esercizio, e nessun alias porta a due. `lang` (`it`, `en`) serve solo a chi li rivede: la ricerca li
usa tutti, qualunque sia la lingua impostata (§4.4). I due nomi sono anche loro alias, scritti dall'import. Li scriviamo noi, con Davide.
**Le parole degli atleti non diventano mai sinonimi di tutti**: un nome libero può contenere cose personali
(«panca, spalla dx operata»), e una tabella condivisa le mostrerebbe ad altri.

**`training_plan_exercises`** prende due colonne: `catalog_id` (nullo, con chiave esterna **e il suo indice**,
`EveryForeignKeyIsIndexedTest`) e `catalog_linked_by` (`choice` scelto dal catalogo, `alias`, `model`,
`athlete`, con `CHECK`). Il nome resta la colonna `name`, quello che l'atleta legge.

**Chi cancella, e quando** (`src/main/resources/db/CLAUDE.md`): il catalogo non cresce con gli atleti, cresce
con le versioni; non si cancella mai una riga citata, si segna `retired`. Le due colonne nuove stanno sulla
scheda e se ne vanno con lei (`CASCADE` che c'è già). Niente lavoro notturno nuovo.

### 4.2 Le migrazioni

- **I dati del catalogo stanno in una migrazione SQL** (`V138__the_exercise_catalog.sql`: le tabelle e la
  versione 1), generata dallo strumento di import. Le versioni dopo sono migrazioni nuove (un `INSERT ... ON
  CONFLICT (id) DO UPDATE` per riga cambiata, `retired` per una tolta): una migrazione applicata è immutabile.
- **Il sorgente curato** sta in `tools/catalogo/esercizi.json` (selezione, nomi, sinonimi, schemi,
  istruzioni): è il file che Davide rivede in un diff. Due copie degli stessi dati sono due liste che si
  allontanano, quindi una prova rigenera l'SQL dal JSON e lo confronta con le migrazioni applicate
  (`TheCatalogueMigrationMatchesItsSourceTest`, il modello è `NoteAgeingTest`).
- **Le regole delle migrazioni** valgono tutte: `SET LOCAL lock_timeout = '5s'`, la riga in
  `applied-migration-checksums.txt`, ogni enum scritto come testo nel suo `CHECK` (`EveryStoredEnumFitsItsCheckIT`),
  niente dati personali. `V139__a_card_exercise_knows_its_catalogue_entry.sql` aggiunge le due colonne a
  `training_plan_exercises`: nullabili, nessun riempimento nella migrazione (centinaia di migliaia di righe un
  giorno: si collegano dopo, a fette, §7).

### 4.3 In memoria

`ExerciseCatalog`, un servizio che legge le due tabelle **una volta all'avvio** e tiene mappe immutabili: per
id, per schema, per sinonimo. Sono circa 160 righe, meno di un megabyte. **Non è una cache** nel senso di
`CacheConfig` (un risultato ricalcolabile con un tetto e una scadenza): sono dati di riferimento fissi, che
cambiano solo con una migrazione, cioè con un rilascio, cioè con un riavvio. Lo si scrive nel javadoc, perché
chi legge «ogni cache ha un tetto e una scadenza» non lo prenda per un buco. Nessuna query per proporre una
scheda, nessuna per un sinonimo.

### 4.4 Le due lingue, e la ricerca

Luca: *«gli esercizi devono avere sia nome italiano che inglese a seconda della lingua impostata, ovviamente la
ricerca deve funzionare a prescindere dalla lingua»*.

- **Si mostra il nome nella lingua dell'atleta** (`AthleteLanguage`, quella che l'atleta ha impostato), con le
  istruzioni di esecuzione nella stessa lingua. Chi passa all'inglese vede «Barbell bench press» dove vedeva
  «Panca piana con bilanciere», sulle schede, nel tracker, nello storico, in «Sostituisci».
- **Quale nome cambia con la lingua, e quale no.** Un esercizio scelto dal catalogo (`catalog_linked_by =
  choice`: da Hybrx, da «Sostituisci», dai suggerimenti mentre si scrive) si mostra **sempre** dal catalogo,
  nella lingua del momento: la colonna `name` tiene il nome di quando è stato scelto e non si legge per
  mostrarlo. Un nome **scritto dall'atleta** resta il suo, in qualunque lingua (la regola 6): sotto, piccolo,
  «collegato a» dice l'esercizio del catalogo nella lingua del momento.
- **Un posto solo decide il nome da mostrare**: `ExerciseNames.shown(row, lingua)`. Le pagine, lo storico, la
  cartolina da condividere e i prompt lo chiamano tutti; una prova rifiuta un template che stampa `name` di un
  esercizio della scheda senza passare da lì (il modello è `EveryCoachKeepsTheHealthBoundaryTest`: un elenco di
  eccezioni con il perché).
- **La ricerca trova in tutte e due le lingue**, sempre: nell'interfaccia italiana «bench» trova «Panca piana con
  bilanciere», in quella inglese «panca» trova «Barbell bench press»; il risultato si mostra nella lingua
  impostata. Si cerca nei nomi e nei sinonimi di tutte e due le lingue, normalizzati, per parola e per inizio di
  parola («pan» trova «panca»), in memoria (§4.3). Nessuna query, nessuna chiamata.
- **Lo stesso vale per collegare un nome scritto a mano** (§7): i sinonimi delle due lingue, e al modello i
  candidati con i due nomi.
- **Al modello** gli esercizi arrivano con l'id e il nome nella lingua dell'atleta: è la lingua in cui scrive il
  perché della scheda.
- **Le prove del lotto 1**: ogni esercizio ha i due nomi e le istruzioni nelle due lingue; nessun alias porta a due
  esercizi; ogni esercizio si trova con il suo nome italiano nell'interfaccia inglese e con quello inglese
  nell'interfaccia italiana.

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
  e ogni riga della palestra porta il nome nella lingua dell'atleta e, per il modello, anche quello nell'altra
  lingua. Senza un esercizio del catalogo che corrisponde, resta il confronto di oggi.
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
   «chest press». Lo strumento risponde `match: none` con i nomi degli esercizi dell'atleta che hanno un carico (al
   più quaranta), e il modello, che è già nella conversazione, sceglie quello che significa la stessa cosa e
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
passo qui sotto dice da dove prende i dati in Hybrx e quale regola applica. **I numeri sono proposte da
confermare con Davide.**

### 5.1 L'analisi dei bisogni: cosa sa Hybrx dell'atleta

| Il PT chiede | Hybrx lo sa da |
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
- **La divisione dai giorni** (quando lo scopo è «Hybrx decide»), proposta:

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

### 5.6 Il volume, e la durata

- **Serie per muscolo alla settimana**: la risposta cresce con le serie, e dieci o più fanno più di cinque-nove
  ([Schoenfeld 2017](https://researchgate.net/profile/Brad-Schoenfeld/publication/305455324_Dose-response_relationship_between_weekly_resistance_training_volume_and_increases_in_muscle_mass_A_systematic_review_and_meta-analysis/links/59dc0269458515e9ab4527d6/Dose-response-relationship-between-weekly-resistance-training-volume-and-increases-in-muscle-mass-A-systematic-review-and-meta-analysis.pdf)).
  Proposta: principiante 6-10, massa 10-16, forza e condizione 6-10, chi corre 3+ volte gambe 6-8.
- **La durata la tiene Java**: riscaldamento 8 minuti, poi per ogni serie il lavoro (circa 40") più il
  recupero. Gli spazi dello scheletro si riempiono finché la somma sta nei minuti scelti: 30' sono circa 4
  esercizi, 60' circa 6, 90' circa 8. Un accessorio che non ci sta si toglie, un principale mai.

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

Java fa la struttura e i filtri; il modello fa solo quello che Java non sa leggere (le parole) e la scelta
finale fra pochi candidati, con il perché. Ogni risposta del modello è controllata dal server, e **senza il
modello il builder funziona lo stesso**.

**A. Il bisogno, in Java** (`GymNeeds`): dal brief e dal contesto (§5.1), un oggetto con giorni, divisione,
spazi, minuti, livello, luogo, scopo, giorni prima di una seduta dura, abitudini che contano, esercizi già
fatti con il loro carico.

**B. Le parole, dal modello, solo se ci sono.** Preferenze, limitazioni e infortuni sono testo libero, e una
negazione («niente stacco da terra») o una zona («spalla destra operata») Java non la legge in modo sicuro.
Una chiamata breve li traduce in vincoli chiusi: `{excludeIds, excludePatterns, excludeMuscles,
avoidOverhead, avoidSpinalLoad, avoidJumps, preferIds}`. Il server accetta **solo** id del catalogo e valori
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
equilibrio fra un lato e due. I primi quattro.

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

**Il costo**: oggi una chiamata con il ritratto (3.500-4.500 token in entrata) e circa 2.500 in uscita, perché
il modello scrive anche le note di esecuzione. Dopo: la stessa chiamata, con circa 1.500 token in più di
candidati e circa 600 in uscita; più la lettura delle parole, 400-600 token, solo quando ci sono e solo la
prima volta. Il totale scende, perché l'uscita costa quattro volte l'entrata (`AiSpendMeter`).

## 7. Collegare gli esercizi scritti a mano

Come deciso nella discussione (§1, regola 6), **il nome resta quello dell'atleta**:

1. **I sinonimi**: il nome normalizzato si cerca fra gli alias del catalogo, in tutte e due le lingue (§4.4).
   «Panca» e «bench» → panca piana. In memoria, gratis, la maggior parte dei casi.
2. **Il modello, una volta**: per il resto Java prende i 10-15 esercizi più vicini al testo e il modello sceglie
   uno di loro o «nessuno». Si fa dove `ExerciseReader` già legge cosa carica un esercizio, nello stesso giro:
   si rilegge solo quando il nome cambia (`read_name`), a transazione chiusa, in un lotto per scheda.
3. **L'atleta corregge**: sotto l'esercizio, piccolo, «collegato a: Panca piana con bilanciere · cambia». La sua
   scelta (`catalog_linked_by = athlete`) una rilettura non la sovrascrive, come `set_by_athlete` per il carico.
4. **Non collegato** resta com'è oggi, con la sua lettura del carico.
5. **Le schede che ci sono già** si collegano a fette (`SlicedPurge` è il modello del ciclo), prima con i soli
   sinonimi; il modello solo per quelle che si aprono di nuovo.

E **mentre si scrive** un esercizio a mano, sotto il campo compaiono i suggerimenti del catalogo, cercati in
tutte e due le lingue e mostrati in quella impostata: scelto da lì, il collegamento è esatto da subito, e il nome
segue la lingua (§4.4).

## 8. «Sostituisci»

Sotto ogni esercizio, nelle linguette della proposta e sulla scheda: un foglio con 3-4 esercizi **simili** -
stesso schema, stesso muscolo principale, fattibili nel luogo dell'atleta, non esclusi dalle sue limitazioni -
calcolati da Java, nessuna chiamata. Un tocco sostituisce l'esercizio e tiene serie, ripetizioni e recuperi.
Il server controlla che l'id sia fra quelli proposti e che la scheda sia dell'atleta (la proprietà dentro la
query, come ovunque). Senza script, il foglio è una pagina (`?sostituisci=`), come le altre.

## 9. Le barre a trattini

**Un componente solo, quello dell'onboarding**: un trattino per passo, alto 5, fatti pieni, quello in corso pieno
e largo il doppio con il bagliore, gli altri vuoti; sopra, a destra, «Passo 2 di 4» e il nome del passo. Dove va:

| Dove | Oggi | Dopo |
|---|---|---|
| Onboarding | trattini | il componente comune, com'è (il riferimento) |
| Check-up | trattini alti 3, senza quello in corso | il componente comune |
| Crea una nuova scheda | pallini con il nome di ogni tappa | trattini; «Passo 2 di 4 · Giorni» sopra; le tappe si rinumerano come oggi (2 per la scheda scritta a mano, 4 per Hybrx) |
| Fogli a passi («Nuova seduta», «Segna una gara») | solo «Passo 1 di 2» | trattini sotto l'occhiello |

Una prova tiene la regola: ogni barra di avanzamento delle pagine rese usa la classe comune, e nessuna regola del
foglio disegna un pallino di avanzamento. `PlanCreateWizardTest.progressUsesTheExistingAddExerciseComponent`, che
oggi chiede i pallini con il nome, **si sposta** sulla regola nuova. Il 2026-10-04 (20) di `DECISIONI.md` prende
una nota datata: la barra coerente con quella dell'app è quella a trattini.

## 10. Sicuro

- **Nessuna chiamata esterna in produzione**: il catalogo si importa a mano da un commit fissato; la licenza
  sta scritta accanto.
- **Il catalogo non si scrive da nessuna pagina**: nessun endpoint lo modifica; cambia solo con una migrazione.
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
  da `AiBudgetGuard`, come ogni altra.
- **Collegare i nomi liberi** costa zero chiamate per i nomi comuni, e una per nome per gli altri, una volta.
- **Le migrazioni sono additive**, le colonne nuove nullabili, con il loro indice; nessun riempimento dentro la
  migrazione.

## 12. I lotti

Ogni lotto finisce come il flusso di `CLAUDE.md`: prove viste fallire, suite verde, documenti nello stesso
commit, catture per l'interfaccia, il via di Luca per `main`.

| Lotto | Cosa | Serve prima |
|---|---|---|
| **0. Le barre a trattini** | §9. Piccolo, indipendente dal resto | niente |
| **1. Il catalogo** | lo strumento di import, la selezione (appendice A), i nomi, i sinonimi e le istruzioni in italiano e in inglese, `V138`, `ExerciseCatalog` in memoria con la ricerca nelle due lingue, `ExerciseNames.shown`, gli strumenti della chat che trovano un esercizio e un record con il nome in tutte e due le lingue (§4.5), le prove sui dati (id unici, due nomi per esercizio, sinonimi unici nelle due lingue insieme, ogni esercizio trovato con il nome dell'altra lingua, enum validi, niente markup, ogni schema con almeno un esercizio per ogni luogo) | il sì di Davide sulla selezione e sui nomi |
| **2. Le regole del PT in Java** | `GymNeeds`, lo scheletro, le tabelle della §5, lo spazio e i limiti di ogni disciplina (§5.9), i candidati, il conto dei minuti; le prove su atleti tipo: principiante a casa 2 giorni, chi corre 4 volte e fa palestra 2, chi fa trail, chi va in bici, chi nuota 3 volte, Hyrox 4 giorni a tre settimane dalla gara, OCR, CrossFit esperto, massa 5 giorni, spalla operata | il sì di Davide sulle tabelle della §5 e della §5.9 |
| **3. Lo scrittore** | il passo B (le parole) e il passo E (la scelta fra i candidati, il perché); il ripiego senza modello; `V139` e `catalog_id` scritto; `MODELLO.md` §1 e §6 | lotti 1 e 2 |
| **4. «Sostituisci»** | §8, nella proposta e sulla scheda | lotto 3 |
| **5. I nomi scritti a mano** | §7: sinonimi, modello, correzione, suggerimenti mentre si scrive, le schede che ci sono già | lotto 1 |
| **6. Lo storico e i record per esercizio** | la progressione e i record di «Panca piana» fra schede diverse e nelle due lingue, per `catalog_id` (§4.5) | lotto 5 |

## 13. Stato dei lotti

| Lotto | Stato |
|---|---|
| 0. Le barre a trattini | da fare |
| 1. Il catalogo | da fare |
| 2. Le regole del PT in Java | da fare |
| 3. Lo scrittore | da fare |
| 4. «Sostituisci» | da fare |
| 5. I nomi scritti a mano | da fare |
| 6. Lo storico e i record per esercizio | da fare |

## Appendice A — La selezione proposta

Dal dataset del 04/10 (commit `f00c92c7`), ogni nome verificato: **153 da free-exercise-db e 15 nostri**, divisi
per schema. Livello: 107 principiante, 40 intermedio, 6 esperto. Attrezzi: manubri 31, bilanciere 29, corpo
libero 21, cavi 19, macchine 19, altro 13, kettlebell 8, elastici 3, bilanciere EZ 3, palla medica 2, fitball 1,
nessuno 4. Le discipline che ogni esercizio serve (`serves`) si scrivono nel lotto 1, con la tabella della §5.9.
Davide la rivede prima del lotto 1: togliere, aggiungere, dare il nome italiano.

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
| Tricipiti (`TRICEPS`) | 9 | Triceps Pushdown, Triceps Pushdown - Rope Attachment, Cable Rope Overhead Triceps Extension, Lying Triceps Press, EZ-Bar Skullcrusher, Standing Dumbbell Triceps Extension, Tricep Dumbbell Kickback, Dips - Triceps Version, Bench Dips |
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
