# La settimana adattiva — il piano

Il piano della §26 di `DA-FARE.md` («La settimana adattiva», 26/10), chiesto da Luca il 29/10: *«Fai un piano per implementare
tutto»*. Assorbe la §25 (la seduta di domani adattata) e la §3.3 (le reazioni diverse per gara). Il punto di ripristino è il
ramo `backup_pre_adattivita` (`main` a `79591c5a`).

## 1. Le decisioni di Luca (29/10)

- **Fuori, per ora**: Intervals.icu (CTL, ATL, TSB) e le notifiche push.
- **Le soglie** (*«le soglie è spinoso»*; corrette due volte lo stesso giorno, l'ultima così: *«USA le soglie che hai messo su
  oggi»* - le fasce del dolore com'erano - e la stanchezza di un distretto vale come un dolore):

  | Il distretto che la seduta carica… | vale come un dolore | e quindi |
  |---|---|---|
  | è stato allenato nei due giorni prima | da 1 a 2 | niente |
  | è stato allenato nei due giorni prima, con la condizione sotto il 50% | da 3 a 4 | la seduta scende del 20% |
  | è stato allenato il giorno prima, con la condizione sopra il 50% | 5 | la seduta scende del 20% |
  | è stato allenato il giorno prima, con la condizione sotto il 35% | da 6 a 10 | la seduta salta |

  E il dolore vero, segnalato, resta con le sue fasce di oggi: da 1 a 2 niente, da 3 a 5 il 20% in meno, da 6 il salto nei
  primi tre giorni. Le due versioni di prima (saltare con un distretto di ieri e la condizione sotto il 40%; poi con la
  condizione sotto il 35% da sola o un dolore sopra il 4) non valgono più.
- **La condizione considera sempre anche sonno, check-up, andamento dei passi e macro assunti** (Luca, 29/10: *«Condizione
  deve sempre considerare anche sonno, check-up, trend passi e macro assunti»*). Sempre: è il numero dell'anello sulla home,
  quello che leggono i coach e quello delle soglie qui sotto. Come, nella §3.0.
  **Dal 07/11 senza i pasti, e con i dolori e gli infortuni** (Luca: *«le calorie lasciamole fuori»*; **dal 30/12
  l'energia di adesso conta**, DECISIONI 2026-12-30 (2)); e il carico non è più
  la settimana contro il piano o le settimane solite, ma il costo di ogni allenamento e il recupero dell'atleta
  (`docs/DECISIONI.md` 2026-11-07 (9)).
- **La settimana si riconcilia sempre con i piani a lungo termine** (Luca, 29/10: *«La settimana deve sempre rapportarsi coi
  piani di allenamento a lungo termine e cercare di riconciliare tutto, se qualcosa lo impedisce deve comunicarlo a utente e
  proporre soluzioni»*). Come, nella §3.8.
- **Il ricalcolo all'apertura dell'app**, non di notte.
- **I minuti per giorno vengono da «Stile di vita e orari»**, che **non è più una griglia**: Luca, 29/10, *«Elimina la griglia
  degli orari e metti una griglia con i giorni settimanali in alto (L M M G V S D)»*. Toccando un giorno si apre un foglio con
  quanto tempo c'è per allenarsi (da 60 a 600 minuti, a passi di 30, o «Non mi alleno questo giorno»), **in che momenti della
  giornata** (Mattino, Tarda mattinata, Primo pomeriggio, Pomeriggio, Sera: *«menu a tendina con selezione multipla (da 1 a
  tutte le selezioni)»*), e **la disciplina che preferirebbe fare**, **facoltativa e non vincolante**, detta così sul foglio
  (*«mettilo come evidente che sia facoltativo inserirlo e non vincolante»*). Il mock è approvato (*«va bene così poi vedremo
  se ritoccare le grafiche»*). Come, nella §4.
- **La settimana si imposta settimana per settimana**, la domenica o il lunedì, e parte copiata dalla settimana prima; la
  conferma riformula la settimana di allenamento con gli impegni, la condizione, gli allenamenti fatti, le gare e gli eventi.
  **Una settimana non confermata vale come quella copiata** (Luca, 29/10). Una carta sulla home la domenica e il lunedì.
- **Gli aloni restano tolti** (confermato).

## 2. Cosa c'è già, e su cosa si costruisce

| Pezzo | Dove | Cosa dà |
|---|---|---|
| La settimana riorganizzata tutta insieme, con le regole dello sport e le abitudini | `WeekRearranger`, `WeekHabits` | il motore delle proposte: costi, regole che non si violano, inverso per tornare indietro |
| La proposta con conferma e annulla | `WeekRearrangementService` (`propose`, `apply`, `stepsOf`, `fromToday`) | i passi applicati tutti o nessuno, ricontrollati sul giorno e lo stato visti; oggi solo dalla chat |
| La condizione da 0 a 100 | `DashboardSummary.readiness` | il numero dell'anello: dal carico (acuto/cronico), non da sonno o HRV |
| Quali zone carica una seduta | `PainAdaptation.loadedBy` (sport, tipo di seduta, schema ed esercizio del catalogo), `GymPain` | 17 zone (`BodyArea`): spalla, quadricipiti, polpacci… |
| Il dolore che toglie carico per 7 giorni | `PainAdaptation` | la forma di una regola Java con la sua fonte accanto, e `Missing` per quello che non si sa misurare |
| Gli orari | `LifestyleHours`, `LifestyleGrid` (84 caratteri a settimana, `.`/`A`/`L`) | le fasce «allenamento» e «lavoro», settimana tipo o turni: **da sostituire** con i sette giorni (§4) |
| Il check-up | `DailyCheckInService` | sonno, fatica, DOMS con le zone, motivazione, testo libero |
| Il telefono | `HealthSleepService`, `HealthStepsService`, le calorie | sonno, passi e calorie all'apertura dell'app |

## 3. Il motore: decide Java, il modello racconta

Una classe nuova, **`WeekAdaptation`**: una responsabilità che nessuna classe ha, «guardare la settimana ogni mattina e dire
cosa cambierebbe». Chiama le classi che ci sono, non le ricopia.

**3.0 La condizione completa** (fase B0, prima del motore: le soglie della §3.2 la leggono; **fatta il 29/10**). Fino ad allora l'anello era solo il carico
(`DashboardSummary.readiness`: il rapporto acuto/cronico come tetto, il riposo che lo rialza ora per ora, la fatica degli ultimi
tre giorni che lo abbassa). Resta la base, e Java gli toglie dei punti per quello che il carico non vede. **I numeri li ha
proposti Claude e li ha approvati Luca il 29/10** (*«Numeri in griglia vanno bene»*); Davide li può rivedere, e sono costanti:

| Fonte | Quando toglie | Quanto |
|---|---|---|
| **Sonno** della notte, dal telefono (`HealthSleepService`) | sotto le 7 ore / sotto le 6 / sotto le 5 | −5 / −10 / −15 |
| … senza il telefono, la **qualità del sonno** del check-up, solo se è di oggi (01/12: quello di ieri racconta la notte prima) | 2 su 5 / 1 su 5 | −5 / −10 |
| **Check-up** (l'ultimo, entro 48 ore): fatica | 4 su 5 / 5 su 5 | −5 / −10 |
| Check-up: indolenzimento generale (le zone vanno nel dolore equivalente, §3.2) | 4 o 5 su 5 | −5 |
| **Andamento dei passi**: media degli ultimi 3 giorni contro quella dei 28 | oltre il 150% e sopra 15.000 al giorno (carico che l'allenamento non registra) | −5 |
| **Macro assunti ieri** (giorno del cibo, solo se ieri c'è almeno un pasto) | calorie sotto il 70% dell'obiettivo | −5 |
| | carboidrati sotto il 60%, in un giorno con allenamento | −5 |
| | proteine sotto il 70% | −5 |
| **Dolore aperto** più forte (dal 07/11; dal 01/12 per grado, Luca: *«3 punti per ogni grado di dolore»*) | ogni grado da 1 a 10 | −3 per grado, fuori dal tetto (un 8 toglie 24, un 10 toglie 30) |
| **Infortunio aperto** (dal 07/11, invariato il 01/12: *«infortunio deve rimanere come prima»*) | uno o più | −10 |

- **Tetto delle sottrazioni: −30**, tranne il dolore, che si aggiunge (01/12); il numero non scende mai sotto 10, come oggi.
  Fino al 01/12 il dolore toglieva −5 da 3 a 5 e −10 da 6 a 10, dentro al tetto: con il polpaccio a 8 Davide era a 83,
  «Pronto a spingere» (oggi «Ottima»).
- **Un dato che manca non toglie niente**: niente telefono, niente check-up, un giorno di pasti non registrato. La «?» della
  condizione dice da cosa è fatta oggi e cosa manca, invece di nasconderlo.
- **La motivazione del check-up non entra**: non è un dato del corpo, e abbassare la condizione a chi è svogliato gli toglierebbe
  allenamento per la ragione sbagliata.
- **Dove**: una classe sola che compone il numero (`Condition`), che usano l'anello, i coach e la settimana adattiva; i pezzi
  li leggono le classi che ci sono (`HealthSleepService`, `HealthStepsService`, `DailyCheckInService`, `NutritionService`), poche
  letture per visita. **Il numero è uno**: l'anello, la «?» e il prompt dicono la stessa cifra.
- **Cosa cambia per chi la guarda**: la condizione si muove anche nei giorni senza allenamento (una notte corta, un giorno di
  pasti sotto), e la «?» dice perché. Il javadoc di `DashboardSummary.readiness` («a real readiness score would need sleep…»)
  si corregge nello stesso commit.

**3.1 I distretti lavorati di recente.** Per ogni giorno degli ultimi due, le zone caricate da quello che **è stato fatto**:
allenamenti registrati (lo sport → `PainAdaptation.loadedBy(sport)`), sedute di palestra fatte (gli esercizi → zone del
catalogo, `loadedBy(exercise)`), e i DOMS del check-up con le loro zone, che contano come zona lavorata. Una query per tipo
di riga, non una per seduta.
> **Aggiunto il 02/11**: contano anche **le gare segnate** in calendario (`athlete_events`, con la loro disciplina), con o senza
> la corsa dell'orologio - una gara con il solo risultato scritto a mano non era un allenamento, e il giorno dopo non pesava
> (Luca: *«gli allenamenti pesanti e le gare dei giorni prima devono contare un giorno dopo»*). Le zone le legge una classe sola,
> `RecentlyTrained`, per il controllo del mattino e per la seduta in palestra. `docs/DECISIONI.md` 2026-11-02 (26).

**3.2 Le regole di Luca: la stanchezza è un dolore equivalente.** Per ogni seduta da fare **oggi e nei prossimi giorni della
finestra** (§3.4), per ogni zona che carica, Java calcola un'intensità da 0 a 10 come se fosse un dolore, e la passa alle
**fasce del dolore che ci sono già** (`PainAdaptation.Band`): una regola sola per il dolore e per la stanchezza, con la stessa
riduzione e lo stesso salto. Vale la più alta fra il dolore segnalato sulla zona e la stanchezza equivalente.

| Zona allenata… | condizione | dolore equivalente | fascia | si propone |
|---|---|---|---|---|
| il giorno prima | sotto 35 | 6 | `SEVERE` | **saltarla** (`SKIP`), come un dolore forte nei primi tre giorni |
| il giorno prima | da 35 a sotto 50 | 5 | `MODERATE` | **il 20% in meno** (`EASE`) |
| due giorni prima (e non il giorno prima) | sotto 50 | 3 | `MODERATE` | **il 20% in meno** (`EASE`) |
| il giorno prima | 50 o più | 2 | `MILD` | niente: il recupero c'è |
| due giorni prima (e non il giorno prima) | 50 o più | 1 | `MILD` | niente |
| nessuno dei due | - | 0 | - | niente |

**Dal 02/12 la tabella è invertita** (Luca: *«condizione alta uguale meno penalizzazione, condizione bassa più penalizzazione»*;
DA-FARE §118, DECISIONI 2026-12-02 (5)): fino ad allora il giorno prima valeva 5 con la condizione da 50 in su e 3 sotto, e un
anello a 91 faceva alleggerire squat e stacco per una palestra di braccia. **I DOMS del check-up non sono una riga di questa
tabella**: pesano con il loro numero qualunque sia la condizione (`WeekAdaptation.Worked.sore`). Le soglie (35, 50, uno e due giorni) e le intensità equivalenti sono costanti in un posto solo, con la fonte
accanto (Luca, 29/10), e le cambia Davide.

**Le fasce del dolore restano quelle di oggi** (da 1 a 2 niente, da 3 a 5 il 20% in meno, da 6 il salto nei primi tre
giorni): la regola nuova non le tocca, ci passa attraverso. Per un dolore equivalente il «nei primi tre giorni» è sempre
vero: la seduta di cui si parla è quella dopo l'allenamento.

**3.3 I vincoli che ogni proposta rispetta**, in Java:
- **i minuti per giorno** (§4): una seduta non va su un giorno che non ha abbastanza fasce «allenamento»;
- le regole che ci sono già (`WeekRearranger`): niente due giorni duri di fila, le abitudini dette e imparate;
- **le sedute scritte a mano non si toccano**; il motore ci gira intorno.

**3.4 La finestra**: da oggi alla fine della settimana, e la settimana dopo solo di domenica (come la chat oggi,
`TrainingWeek.lastDayTheCoachChanges`).
> **Fatto diversamente (29/10, fase B)**: la regola della §3.2 guarda **solo le sedute di oggi**. «Il giorno prima» di una
> seduta di giovedì è un mercoledì che non è ancora successo; domani la ricalcola l'apertura di domani. E fra le azioni della
> §3.5 la carta usa `EASE` e `SKIP`: `MOVE` resta della pagina degli orari e della chat. La palestra salta (dal 01/12 solo per la stanchezza: un dolore lì lo legge la seduta, DA-FARE §115 B) e non si accorcia
> (il 20% in meno di una scheda è esercizio per esercizio, nella seduta). `docs/DECISIONI.md` 2026-10-29 (8).
> **E nella seduta c'è dal 02/11**: fino ad allora la frase qui sopra lo prometteva e il tracker non lo faceva. È l'avviso sopra
> l'esercizio (`GymPain`), con la stessa tabella della §3.2 e l'anello: «Usa 50 kg» / «Tieni 62,5 kg», e «Fallo con …» quando la
> scheda ha un'alternativa più leggera. `docs/DECISIONI.md` 2026-11-02 (26).

**3.5 Le azioni sono un elenco chiuso**: `KEEP`, `EASE` (con i numeri di Java), `SKIP`, `MOVE` (dal riorganizzatore).
Mai un aumento: il modello non ne può proporre, e nessuna regola ne scrive.

**3.6 Il testo libero del check-up propone, non azzera.** «Ho mal di gambe» passa dalla strada che c'è (`reportPain` e
`PainAdaptation`), e diventa una proposta nella stessa carta.

**3.7 Le reazioni diverse per gara** (§3.3): il lungo di maratona saltato si spezza in due sedute medie nei due giorni dopo,
la palestra saltata in maratona si perde, in Hyrox toglie volume di corsa. Una tabella in Java per tipo di gara. **Viene
dopo il resto** (fase D): le regole sono di Davide.

**3.8 Il piano lungo comanda, e quando non si può si dice.** Le sedute di un piano portano il piano che le ha scritte
(`planned_sessions.macro_cycle_id`) e il loro tipo (`SessionKind`): il lungo (`LONG_RUN`), la qualità (`QUALITY`), la palestra,
la gara. Ogni riformulazione - la conferma della domenica o del lunedì, il controllo del mattino, la chat - parte da quello che il
piano chiede per la settimana e prova a tenerlo tutto:

- **Le sedute chiave** (il lungo, la qualità, la gara e il suo scarico) sono le ultime a cedere: costano di più nel
  riorganizzatore (`WeekRearranger`), si spostano prima di accorciarsi, si accorciano prima di saltare. Le sedute facili cedono
  per prime.
- **Il volume della settimana del piano** (km, minuti, serie) è l'obiettivo: una seduta tolta un giorno si recupera, dove le
  regole lo permettono, sugli altri giorni con tempo libero (i minuti della §4).
- **Gli eventi e le gare** (`AthleteEventService`, le date segnate) sono fissi: lo scarico prima di una gara non si consuma
  per recuperare volume perso, e **nel giorno di una gara non arriva nessuna seduta da un altro giorno**, nemmeno quella
  chiesta a parole (30/10, `WeekRearranger.Ask#races`: la palestra di sabato finiva sulla domenica della 10k).
- **Mai due attività uguali di fila messe dal riorganizzatore, e niente dello sport di una gara il giorno dopo** (30/10, Luca:
  *«Mai mettere due attività consecutive se non lo specifico io»*, e la corsa del lunedì dopo la gara della domenica): una seduta
  spostata non finisce accanto a una della stessa attività o a una gara del suo sport, la domenica prima compresa; il giorno dopo
  una gara la seduta del suo sport si sposta o salta. Quello che l'atleta chiede in un giorno ci va. **E sul piano**: due
  attività uguali di fila che il piano ha scritto così si separano dove c'è un giorno libero, senza mai far saltare una seduta
  per questo (`docs/DECISIONI.md` 2026-10-30 (7)).
- **Quando non si riconcilia** - i minuti della settimana non bastano, la condizione o un dolore tolgono una seduta chiave, un
  impegno cade sul giorno del lungo - **la carta lo dice** con il motivo, in parole («questa settimana il piano chiede 42 km e
  ne hai tempo per 30»), e **propone soluzioni da un elenco chiuso**, che Java calcola e l'atleta sceglie:
  1. spostare la seduta chiave su un altro giorno con il tempo (anche alla settimana dopo, se lì c'è posto);
  2. accorciarla a quello che il giorno permette;
  3. accettare la settimana più leggera, e il piano va avanti com'è;
  4. **ripianificare il resto del blocco**: se le settimane perse sono più d'una, il piano si riscrive dalla settimana dopo
     (`PlanCalendar`), con la gara ferma al suo posto - una proposta come le altre, che dice cosa cambia.
- **Niente cambia senza il tocco dell'atleta**, anche qui; e una soluzione che non tiene le regole (due giorni duri di fila,
  una seduta su un giorno senza tempo) non viene mai proposta.

> **Fatto il 29/10 (B2, seconda parte; `docs/DECISIONI.md` 2026-10-29 (9))**, in `PlanReconciliation`, con queste differenze:
> lo spostamento cerca solo nella settimana (non alla settimana dopo); il volume recuperato è in km di corsa, e solo sulla pagina
> degli orari (il mattino ha il riquadro); «ripianificare» si propone solo con un'altra settimana persa fra le tre prima e se il
> blocco riscritto tiene scarico e picco interi (V184 `macro_cycles.replanned_from`). I numeri - il 20% in più per lento, tre
> settimane di scarico, la metà del mattino - sono proposte di Claude da rivedere con Davide. Le sedute chiave che cedono per
> ultime erano già nei costi del riorganizzatore (`WeekRearranger.Weight.HARD`).

## 4. I minuti per giorno, dai sette giorni di «Stile di vita e orari»

> **Superata il 13/11** (`docs/DECISIONI.md` 2026-11-13 (25); Luca: *«Togliamo la gestione degli orari»*). «Stile di vita e
> orari» non c'è più, e nessun minuto viene dai giorni: un giorno è sì o no, dai giorni «no» dei piani e da un tocco in
> «Riorganizza la settimana» per quella settimana. I minuti restano solo quelli detti a parole. Quello che segue è la storia.

La griglia a fasce (V126) se ne va; al suo posto **una settimana di sette giorni**, uno per riga del modello:

- **per giorno**: le ore per allenarsi, **intere da 1 a 6** (dal 30/10; erano 60–600 minuti a passi di 30) **oppure** il
  riposo, che dal 30/10 è il giorno senza spunta; i momenti della giornata, **da uno a tutti** fra Mattino (6–10), Tarda
  mattinata (10–13), Primo pomeriggio (13–16), Pomeriggio (16–19) e Sera (19–22), o **«Indifferente»**, che è tutti e cinque
  e spegne gli altri; la disciplina preferita, facoltativa, fra quelle dell'app. Il server rifiuta ore fuori scala, un
  momento o una disciplina che non c'è; le ore senza un momento valgono «Indifferente» (ogni tocco salva, `docs/DECISIONI.md`
  2026-10-30 (12));
- **per settimana** (dal lunedì): la settimana in vigore è l'ultima scritta fino a quel lunedì; una settimana nuova parte
  **copiata** da quella prima, e **non confermata vale come copiata**; «Conferma e riformula la settimana» la segna confermata e
  apre la chat con la richiesta scritta. **Con le sedute di un piano** (29/10, prima parte della fase B2, §3.8) la pagina mostra
  il piano messo nei giorni, e la conferma è «Va bene così» (sposta e conferma) o «Tieni il piano com'era» (§4.1);
- **la carta sulla home** la domenica e il lunedì, finché la settimana che viene non è confermata: «Come sarà la tua
  settimana?» e «Imposta la settimana»;
- **dalla griglia di prima**: la migrazione porta ogni atleta che l'ha compilata ai sette giorni (le fasce «A» di un giorno
  fanno i minuti, al più 600, e i momenti dove cadono); un giorno senza fasce «A» è «Non mi alleno»;
- **«Non mi alleno» e i giorni di `/planned`** («Come organizzi la settimana», i giorni in cui non ti alleni mai): **una cosa
  sola dal 29/10** (Luca: *«unifica i giorni in cui non mi alleno»*), «Non mi alleno questo giorno» negli orari; `/planned`
  ci porta, e la V182 vi ha portato le scelte di prima (`docs/DECISIONI.md` 2026-10-29 (7)). La griglia di prima è uscita dal
  database con la V181.

Lo usano tutte le strade che propongono una settimana: la carta del mattino **e la chat** (`proposeWeekRearrangement`), così
le due non si contraddicono. **Un atleta che non ha mai impostato la settimana non ha limiti** (non «zero minuti ovunque»), e
la carta della home glielo chiede - confermato da Luca il 30/10: *«per chi non ha mai impostato orari i giorni vuoti valgono
come disponibili»*; una seduta più lunga dei minuti del suo giorno si propone **dove ci sta**, o accorciata
(`EASE` per tempo), mai sopra. `LifestyleHours` scrive per ogni coach i sette giorni invece delle fasce.

### 4.1 Il piano messo nei giorni, sulla pagina (fatta il 29/10)

Luca, 29/10: *«La settimana deve di default [essere] caricata con le attività previste dal piano a lungo termine, modificata in
base alle disponibilità dell'utente (sempre opzione "va bene così"). Deve essere evidente all'utente l'adattività dei piani»*.
Il disegno è il mock B, scelto con *«Applica b come dici te»*:

- **Due file**: il piano sopra in caselle piccole, la tua settimana sotto; in mezzo un collegamento per ogni seduta spostata,
  con una tinta dell'accento (dalla più chiara alla più scura, in ordine di giorno di partenza) e un tratto suo (pieno,
  tratteggiato, a punti, tratto e punto). Il giorno lasciato e quello d'arrivo hanno il bordo della sua tinta; un filo grigio
  per le sedute che restano; la freccia in basso per una seduta accorciata; barrata nel piano una che salta.
- **Il tocco** su un giorno accende i suoi cambiamenti e fa leggere il perché, a parole e mai con una regola (§5.3);
  **l'arrivo**: le sedute spostate scendono dal piano al giorno nuovo quando la carta entra nello schermo.
- **Il calendario** è `WeekRearranger` con i riposi e i minuti (`WeekRearrangementService.forTheWeek`): si muovono solo le
  sedute di un piano, niente va alla settimana dopo, e i minuti di un giorno valgono per tutte le sue sedute insieme.
- **«Va bene così»** applica tutto o niente e conferma; **«Tieni il piano com'era»** conferma e basta; i passi li ricalcola il
  server, e si applicano solo se sono quelli mostrati.
- **Più di quattro spostamenti** ricominciano dalla prima tinta: il tocco li distingue. Se diventa un problema, il ripiego
  proposto è il numero sulla casella invece della linea (mock «numeri», 29/10).

## 5. La carta del mattino e il ricalcolo all'apertura

**5.1 Quando.** Alla prima apertura della home del giorno dell'atleta (il suo fuso, `AthleteNow`). Il calcolo Java è sempre;
**il modello solo se c'è qualcosa da proporre**, una volta al giorno al più. Una settimana che non cambia non costa niente.

**5.2 Dove si tiene.** Una tabella nuova, **`week_adaptations`** (migrazione V183; il piano diceva V180, che è andata ai sette giorni): l'atleta, il giorno, l'impronta dei fatti
(condizione a fasce di 10, zone di ieri e l'altro ieri, sedute della finestra, griglia), i passi proposti in JSON chiuso,
il testo del modello, lo stato (`PROPOSED`, `APPROVED`, `KEPT`, `STALE`). Chi cancella e quando: si tiene 30 giorni
(serve al coach per «la settimana scorsa ti avevo proposto…»), si cancella con l'account e con «ricomincia da capo», nel
lavoro notturno che pulisce (`src/main/resources/db/CLAUDE.md`). Una riga per atleta al giorno: `UNIQUE (user_id, day)`.
> **Fatto più semplice (29/10, V183)**: niente passi in JSON - si ricalcolano e si confrontano con l'impronta (passi e zone di ieri
> e l'altro ieri; la condizione no, perché risale ora per ora col riposo, e conta già attraverso i passi) - e niente `STALE`: una proposta che cambia nel giorno si riscrive `PROPOSED`, con
> la frase fissa di Java al posto del modello. Gli stati sono `PROPOSED`, `APPROVED`, `KEPT`.

**5.3 La carta sulla home**, sotto la condizione, solo quando c'è una proposta: cosa cambia, seduta per seduta («Giovedì: le
ripetute diventano 30' di lento — polpacci lavorati ieri, condizione 52»), il perché in due righe scritte dal modello, e due
comandi: **«Approva»** e **«Lascia com'è»**.

**Il perché si dice a parole, mai con la regola** (Luca, 29/10, sul primo mock: *«Elimina qualsiasi riferimento a "vale come
un dolore moderato ecc", deve spiegare a parole perché ma in modo colloquiale o tecnico, non logico. Spiegare se ha preso in
considerazione carico, sonno, dolori, condizione ecc»*). Dal 02/11 vale per ogni proposta del coach e per la «?» della
condizione, e anche il «−20%» e il numero del dolore accanto alla seduta escono dalla carta (`docs/DECISIONI.md` 2026-11-02
(29)). Il dolore equivalente e le fasce restano dentro Java: sulla carta
non compaiono né «vale come un dolore», né una soglia, né un «sotto il 50». Il perché lo dice come un allenatore («ieri lo
squat ha caricato le gambe e stanotte hai dormito poco: oggi i quadricipiti non sono ancora freschi»), o in termini tecnici,
e sotto c'è **«Cosa ho guardato»**: una riga per fonte - carico (cosa è stato fatto ieri e l'altro ieri, e quali zone),
sonno, condizione, check-up, dolori, pasti di ieri, passi - con un pallino che dice se ha pesato (arancione), se era in
ordine (accento) o se mancava (grigio, «non ancora fatto oggi»). Le righe le scrive Java dai fatti; il paragrafo del perché
il modello, dagli stessi fatti, con la frase fissa di Java se il modello non risponde. «Approva» applica i passi con `WeekRearrangementService.apply`: tutti o nessuno,
ricontrollati sullo stato visto. Se nel frattempo la settimana è cambiata, la proposta è `STALE` e si ricalcola. Mock prima
(la regola delle interfacce nuove).

**5.4 Il modello scrive solo il messaggio**: riceve le azioni già decise e i fatti che le giustificano, e scrive in italiano
nel tono scelto. Passa dai controlli di sempre: `SecureCoachPrompt.HEALTH_BOUNDARY`, `CoachTopicPolicy.screen`,
`SafeRewrite`, `AiBudgetGuard` con un'etichetta sua (`week-adaptation`) e una riga in `docs/prodotto/LIMITI.md`. Se il
modello non risponde, la carta esce con una frase fissa scritta da Java: la proposta non dipende dal modello.

**5.5 Costo con mille atleti**: al più una chiamata breve al giorno per atleta, e solo per chi ha una proposta. Il calcolo
Java legge poche righe per atleta, alla visita: niente lavoro notturno che cammina su tutti gli atleti.

## 6. Le domande aperte

1. ~~**Le fasce da un'ora o da due?**~~ Superata il 29/10: la griglia se ne va, e i minuti si scrivono per giorno (§4).
2. **Quanto vuol dire «abbassare»**: il 20% in meno, come per un dolore moderato (§3.2), o un'altra percentuale per la
   stanchezza: da Davide.
3. ~~**I numeri della condizione completa**~~ (§3.0): approvati da Luca il 29/10. Con l'HRV (fase E) entrerà anche lei.
4. **Le reazioni per gara** (fase D): la tabella della §3.3 da Davide.

## 7. Le fasi, in ordine

Ogni fase è un ramo da `main`, con prove viste fallire, la suite da pulito, i documenti nello stesso commit e le catture
prima del merge.

| Fase | Cosa | Dipende da | Prove principali |
|---|---|---|---|
| **A** | I sette giorni di «Stile di vita e orari» (§4): la migrazione dalla griglia, il foglio del giorno, la settimana copiata e confermata, la carta della domenica e del lunedì, `LifestyleHours` e la chat che rispetta i minuti | il mock, approvato | 90 minuti e sera = salvati; 30 minuti o nessun momento = rifiutati; la settimana nuova è la copia, e non confermata vale come copia; la griglia con 2 fasce «A» il martedì diventa 240′; una seduta da 90′ non va su un giorno da 60′; mai impostata = nessun limite |
| **B0** | La condizione completa (`Condition`): carico, sonno, check-up, passi, macro di ieri, con il tetto e i dati mancanti neutri; l'anello, la «?» e i coach la leggono | niente: i numeri della §3.0 sono approvati | notte da 5 h 30′ → −10; fatica 5 → −10; ieri senza pasti → niente; tutto insieme non oltre −30; senza telefono né check-up = il carico di oggi |
| **B** | Il motore (`WeekAdaptation`): distretti di ieri e dell'altro ieri, il dolore equivalente, le fasce del dolore che ci sono (`PainAdaptation.Band`), le azioni chiuse | A; domanda 2 per i numeri | quadricipiti ieri e condizione 34 → `SKIP` dello squat; ieri e 42 → `EASE`; ieri e 70 → `EASE`; l'altro ieri e 45 → `EASE`; l'altro ieri e 70 → niente; un dolore 6 segnalato vince su una stanchezza da 3; seduta scritta a mano mai toccata |
| **B2** | La riconciliazione col piano (§3.8): le sedute chiave che cedono per ultime, il volume della settimana come obiettivo, le gare ferme, e i conflitti con il motivo e le soluzioni dall'elenco chiuso (ripianificare il blocco compreso) | B | 30 minuti in meno su una settimana con il lungo → il lungo si sposta, non salta; 42 km chiesti e tempo per 30 → conflitto con le quattro soluzioni; lo scarico prima di una gara mai usato per recuperare |
| **C** | La tabella `week_adaptations` (V183), il ricalcolo all'apertura, la carta «Approva / Lascia com'è», il messaggio del modello con i controlli | B; il mock della carta | una visita al giorno calcola una volta; nessuna chiamata senza proposta; «Approva» applica tutto o niente; `STALE` se la settimana è cambiata; una IT con la migrazione |
| **D** | Le reazioni per gara (§3.3) | C; la tabella di Davide | il lungo di maratona saltato → due medi; la palestra in Hyrox → meno corsa |
| **E** | HRV e frequenza a riposo dal telefono, nel plugin; una versione nuova dell'app negli store; poi nella condizione | C; domanda 3 | la lettura col consenso («I tuoi consensi»), un valore impossibile rifiutato |

**Documenti, fase per fase**: `docs/DECISIONI.md` (una voce per fase, sotto «Allenamenti, schede, programmi, calendario»),
`docs/prodotto/MODELLO.md` (cosa riceve il modello per la carta, e la regola «decide Java»), `docs/prodotto/LIMITI.md` (la
corsia `week-adaptation`), `OPERAZIONI.md` (V183), `docs/prodotto/SPECIFICA.md` (la carta sulla home, con la nota `[vN]`), e
la riga della fase nella tabella qui sotto.

## 8. Lo stato

| Fase | Stato |
|---|---|
| B0 — la condizione completa | **fatta** il 29/10 (`Condition`, `docs/DECISIONI.md` 2026-10-29 (3)) |
| A — i sette giorni degli orari | **fatta** il 29/10 (V180, `WeekAvailabilityService`, `docs/DECISIONI.md` 2026-10-29 (4)); **superata** il 13/11: via gli orari, un giorno è sì o no dai giorni «no» dei piani e da «Riorganizza» (V227, 2026-11-13 (25)) |
| B — il motore e le soglie | **fatta** il 29/10 (`WeekAdaptation`, `RecentTrainingRepository`; solo le sedute di oggi, §3.4; `docs/DECISIONI.md` 2026-10-29 (8)) |
| B2 — la riconciliazione col piano | **fatta** il 29/10: la prima parte, il piano messo nei giorni degli orari con il disegno B e «Va bene così» / «Tieni il piano com'era» (`AdaptedWeekService`, `docs/DECISIONI.md` 2026-10-29 (5)); la seconda, i km persi ripresi sui lenti, lo scarico fermo, «Il piano non torna» con le soluzioni sugli orari e sulla carta del mattino, e la ripianificazione del blocco (`PlanReconciliation`, V184, 2026-10-29 (9)) |
| C — la carta del mattino | **fatta** il 29/10 sul mock approvato (V183 `week_adaptations`, `MorningCheck`, la corsia `advice:week-adaptation`, la pulizia a 30 giorni; `docs/DECISIONI.md` 2026-10-29 (8)), e con la B2 anche il riquadro «Il piano non torna» (2026-10-29 (9)); senza script la carta non c'è |
| D — le reazioni per gara | da fare, aspetta Davide |
| E — HRV e frequenza a riposo | **la lettura fatta** il 09/12: dal telefono col suo consenso, al coach con la media dell'atleta (V278, `docs/DECISIONI.md` 2026-12-09 (5)); serve la versione nuova dell'app; **nella condizione no**, aspetta le soglie di Davide |
| Fuori dalle fasi: «Ripianifica la settimana» | **fatta** il 30/10: dalla home un foglio di Attività programmate dove si scrive perché e come, l'anteprima con le frecce di §4.1 e «Applica» (`WeekRequestReader`, `docs/DECISIONI.md` 2026-10-30 (1)) |
| Lo scan dell'adattività del 30/10 | conflitti, fusioni e miglioramenti in `docs/lavoro/DA-FARE.md` §49: F1 (un motore per chat e «Riorganizza») **fatta il 30/10** (`docs/DECISIONI.md` 2026-10-30 (9)), M1 (la seduta saltata si recupera) **fatta il 30/10** (2026-10-30 (10), V187), il resto in lista |
