# Working on Hybrx

Java 21 · Spring Boot · Thymeleaf + HTMX · PostgreSQL (TimescaleDB + pgvector) · Flyway.
No React, no build step for the front end: the stack is the stack.

---

## The rule this file exists for

**Every commit that changes behaviour updates the documentation in the same commit.**

Not "later", not "in a docs pass at the end of the week". The commit that changes what the
application does is the commit that changes what the documentation says about it. A commit that
leaves the two disagreeing is an unfinished commit.

This is written down because it was broken: the decision log went fifty-two commits without an
entry, and in the meantime `docs/prodotto/SPECIFICA.md` was still telling readers that a database column existed
which had been dropped by a migration. Documentation that is merely out of date is a nuisance;
documentation that states something false is worse than none, because the next person acts on it.

### Where each kind of change goes

| You changed | Update |
|---|---|
| Why something is built the way it is; a rule the code now enforces; a tradeoff taken | `docs/DECISIONI.md` |
| Something the specification describes, and the code now differs from it | `docs/prodotto/SPECIFICA.md` — correct the passage **and** leave a dated `> **[vN]**` note saying what replaced it |
| Anything an operator must do or know: env vars, migrations to watch, manual steps, limits | `OPERAZIONI.md` |
| What the product is, or a first-contact fact ("why can I register but not sign in?") | `README.md` |
| A behaviour a future session would otherwise re-derive or get wrong | this file |
| Lavoro deciso e approvato come direzione, ma non ancora avviato | `docs/lavoro/DA-FARE.md` |

Nothing to say? Then there was nothing to document, and that is a fine outcome. The test is whether
somebody reading the docs a month from now would be misled — not whether an entry was written.

### And say so, at the end of the reply

**Every time the documentation is updated, the reply that reports the work ends by saying which
files were touched and what they now say.** One short paragraph, last thing, after the explanation
of the change itself.

Not out of ceremony: the documentation is the half of the work that nobody sees happen. A commit is
visible in the diff and the deploy; an entry in `docs/DECISIONI.md` is visible only to whoever
thinks to look. Saying it at the end is what lets the reader decide the entry is wrong, or thin, or
about the wrong thing — which is the only moment that check is cheap.

If nothing was documented because nothing needed documenting, say that instead, in one line. The
silence and the "nothing to say" look identical from outside, and only one of them is fine.

### E il riepilogo di cosa resta da fare, in fondo a ogni risposta

**Ogni risposta finisce con l'elenco di cosa resta aperto.** Dopo la riga sulla documentazione, un
**elenco puntato, una voce per cosa, ognuna con una breve descrizione** di che cos'e' - non il solo
codice (*«S-003»* non dice niente a chi legge; *«S-003: il database si raggiunge da Internet»* si').
Raggruppato per chi deve muoversi: cosa aspetta una decisione, cosa e' in `docs/lavoro/DA-FARE.md`,
cosa e' rimasto fuori da questo giro. Chiesto cosi': *«quando dici cosa resta aperto deve essere un
elenco puntato, con breve descrizione»*. Se non resta niente, si scrive che non resta niente — una
riga.

Serve perche' il lavoro qui arriva a ondate e quello che non si fa subito sparisce: una cosa decisa
a voce in mezzo a un giro, e non ripetuta in fondo, e' una cosa che nessuno rivede piu'. L'elenco in
fondo e' l'unico punto in cui il lettore puo' dire "questa non era quello che intendevo" mentre
costa ancora poco.

### Brainstorming: si chiede sempre "adesso o in lista?"

**Quando si ragiona su una funzionalita' nuova — un mock, una proposta, un parere chiesto — la
risposta finisce con la domanda: la implemento subito, o la metto in `docs/lavoro/DA-FARE.md`?** Non si
decide per conto proprio, in nessuna delle due direzioni.

Le due direzioni sbagliate costano uguale e in modi opposti: partire a scrivere codice su un'idea
appena nominata vuol dire buttare via il codice quando l'idea cambia; archiviarla in silenzio in un
file vuol dire che una cosa che serviva oggi e' stata messa a dormire senza che nessuno lo dicesse.
Una voce in `docs/lavoro/DA-FARE.md` e' una decisione presa insieme, con il perche' e cosa succede se
non si fa — e questo vale solo se chi decide sa che sta decidendo.

### What a good entry looks like

`docs/DECISIONI.md` is a decision log, not a changelog. The git history is the changelog. So:

- **One dated section per theme**, not one per commit. Four commits fixing the same thing are one
  entry.
- **Say what was wrong before**, in the words it was reported in where those exist. A rule without
  the failure that produced it gets deleted by the next person who finds it inconvenient.
- **Say what is deliberately not done**, and why. A known gap written down is a decision; the same
  gap unwritten is a bug waiting to be rediscovered.
- Recent entries are in Italian, older ones in English. Either is fine — match the section you are
  adding to.

---

## Standing rules

These are the ones that are expensive to relearn. They come from the athlete's own instructions and
from defects that reached production.

**Every athlete sees only their own data.** Ownership is inside the query —
`findByIdAndUserId(...)` — not in a separate authorisation layer. Dozens of repository queries are
written that way, and the number only goes up. A cache key must name the athlete too: `CacheKeyTenantTest` enforces it
mechanically, because a cache hit does not run the method, so an ownership check on the first line
of a `@Cacheable` method never executes.

**Photographs are read and thrown away.** Scanned schedules, meals and body photos are never stored;
the profile picture is the one exception and it is scaled down and deleted with the account. **So are
`.FIT` files**: written to `APP_STORAGE_PATH` only for the import, deleted when the job ends
(`FitImportService.forgetTheFile`), never before a retry. Decided on 23/09 - *«una volta che
l'abbiamo letto perché non scartare?»* - because nothing re-reads them and they carry the GPS track.

**Secrets come from the environment only.** `.env` is gitignored and never committed. Never log a
password, a token, or anything close to one.

**Never put personal data in a migration.** Repository history is forever.

**Payments and subscriptions are placeholders.** They must not be presented as working.

**Ogni riquadro e' una tessera di domino.** Faccia metallica, quattro pixel di spessore sul fianco
destro e basso, un filo di luce sul bordo alto e un'ombra sotto: `--metal-face`, `--lift-edge`,
`--edge-lit`, `--shadow-card`, in quest'ordine. Non e' decorazione di una schermata, e' *la*
superficie dell'applicazione — chiesto cosi': *"le card devono essere tutte cosi', mettilo come
regola"*. Un riquadro nuovo si scrive `class="card"` e ha finito; una classe nuova che disegna una
scatola per conto suo e' una superficie che il resto dell'applicazione non ha.

Tre cose la fanno funzionare, e ognuna saltata la spegne senza rompere niente:

- **La faccia e' piu' chiara del piano su cui poggia.** Senza, il fianco scuro cade fra due cose
  dello stesso colore e il rilievo resta nel foglio di stile invece che nel disegno — era cosi' per
  mesi, con `--solid: var(--surface-2)` su un fondo `--bg` che a occhio e' lo stesso scuro.
- **Una tessera sopra a un'altra prende un gradino di chiaro** (`.card .card`), altrimenti quella
  dentro sparisce in quella fuori: e' il caso di ogni esercizio dentro alla scheda.
- **Il fianco parte sotto al punto piu' scuro della faccia.** La faccia si spegne del 17% verso il
  basso; un primo gradino piu' chiaro di li' e' un filo di luce fra la tessera e il proprio
  spessore, cioe' il contrario di uno spessore.

**I bottoni no.** Un comando e' una superficie sola: faccia metallica e ombra, nessun gradino
(`ButtonDominoStyleTest` lo tiene). La tessera dice "questo e' un oggetto"; un bottone dice "premimi",
e sono due frasi diverse.

`DominoTileStyleTest` tiene i numeri — quattro gradini, l'ultimo a `4px 4px`, in tutti e due i temi —
ma i numeri giusti li decide solo il rendering: **questa e' una regola che si verifica guardandola**,
in tema scuro e in tema chiaro, perche' su fondo bianco una rampa che regge sul nero diventa un buco.

**Una tessera DENTRO a una carta non ha una faccia sua: ha un filo.** Il gradino di chiaro vale per
*una* tessera sopra a un'altra. Trenta di fila dentro alla stessa carta non sono un rilievo, sono una
carta schiarita con dentro dei nomi — *"lo sfondo delle card non deve essere chiaro"*. Una riga di
elenco quindi e' `1px solid var(--line-soft)` e raggio 12, che e' la riga di una scheda
(`.plan-card-link`), il disegno da cui questa famiglia viene.

**Una riga di elenco e' fatta sempre allo stesso modo, e tutte le righe sono alte uguale.**
Nome su UNA riga tagliato con i puntini, sotto una riga piccola in condensato maiuscolo (la data, o
cosa dice quella riga di se'), a destra il valore, in fondo la X. **Niente dentro a una tessera va a
capo**: basta una riga su tre che ne occupa due e l'elenco si legge a scalini. Tagliare un nome si
puo' *perche' il foglio c'e'* — toccando, il nome intero e' il titolo; senza il foglio si torna a
mandare a capo.

- **Tutto quello che sta a destra del nome ha una larghezza fissa o un minimo**, o il numero di
  QUELLA riga esce dalla colonna di tutte le altre. E' tornato da quattro porte diverse, e ogni volta
  si misura invece di guardarlo: i bordi destri devono stampare lo stesso numero su ogni riga.
- Il nome cede con `flex: 1 1 0` e `min-width: 0`. Con la base `auto` la misura di partenza e' la
  larghezza del CONTENUTO, e un nome lungo manda a capo tutto il resto.
- **Il bersaglio e' la tessera intera**, non un'icona da venti pixel. La X sta FUORI dal bottone che
  apre: un bottone dentro a un bottone non e' markup valido, e un `<form>` dentro a un elemento
  interattivo e' la trappola gia' pagata con "rimuovi esercizio" che salvava l'esercizio.
- Nella colonna di destra ci va quello che la riga ha: un numero dove c'e', lo stato dove non c'e'
  un numero (`.record-state`), e **dove non c'e' ancora niente si scrive che non c'e'** — una colonna
  vuota accanto a una colonna di numeri non si legge come "manca", si legge come un difetto di
  allineamento.

**Quello che si modifica si apre dal basso, e il foglio e' uno solo in tutta l'applicazione.**
`<dialog>` nativo aperto con `showModal()` e le classi del check-up — `checkin-dialog`,
`checkin-form`, `checkin-dialog-head`, `checkin-save-row`, `checkin-submit`, `checkin-save-mark` —
**per classi e non per somiglianza**: una copia si aggiorna solo dove qualcuno si ricorda che esiste.
La trappola del fuoco, l'Escape, lo sfondo inerte e l'animazione dal basso li fa il browser o li
porta la classe; quello che scriveresti tu sarebbe un terzo di quel comportamento con due bug.

- **Testata ferma in cima** (occhiello, titolo, la X che chiude), **corpo che scorre**, **salva fermo
  in fondo a tutta larghezza**. Il comando sta sotto a cio' che modifica, sempre.
- **Il contenuto lo scrive il server.** Il foglio e' markup reso insieme alla pagina, non qualcosa
  che un secondo giro di rete riempie: si apre gia' giusto, e non esiste l'istante in cui e' vuoto.
  Si passa a iniettarlo (`hx-get` in un contenitore solo, come `#story-slot`) quando il foglio
  diventa pesante — una tela, un grafico, una foto — o quando l'elenco e' illimitato. Trenta fogli di
  campi costano 334 byte compressi l'uno: non e' quello il motivo per cambiare strada.
- **Aprire e chiudere e' un gancio generico** (`[data-sheet-open]` con l'id, `[data-sheet-close]`),
  delegato sul documento: agganciare trenta bottoni uno per uno vuol dire riagganciarli a ogni
  scambio HTMX.
- **Due moduli in un foglio sono fratelli, mai annidati**, e il salva in fondo manda il suo per
  attributo (`form="..."`), perche' la barra sta sotto al corpo che scorre.

**Il salva dice che sta salvando, e poi la spunta.** `Salvataggio…` al posto della parola e
`.checkin-save-mark` che si scopre: `is-saving` sul bottone, in **cattura** e **senza fermare
l'invio** — un bottone disabilitato prima che il modulo parta e' il modo classico di non spedire
niente. Dove i bottoni sono due si guarda `event.submitter`: far dire "Salvataggio…" a quello che non
e' stato premuto e' peggio che non dire niente. (`ARecordOpensInASheetTest`,
`ThePlanIsReadUntilYouEditItTest`.)

**I segni sono tre e non hanno niente dietro: `+`, `×`, la penna.** Puliti, nel colore dell'accento,
**mai un bollo pieno** — accanto a una parola un cerchio pieno pesa piu' della parola. Venti pixel e
non quindici: sotto, sono segni che si indovinano. Le sagome delle discipline prendono l'accento
ovunque, **tranne nel calendario mensile**, dove tengono i loro colori distintivi perche' li' la
sagoma e' sola dentro a una casella da quaranta pixel (`TheDisciplineWearsItsColourTest`).

**La barra in basso non si muove mai.** Quando si apre la tastiera la tastiera la COPRE e la barra
resta attaccata al fondo — su iOS vuol dire scendere dello stesso scarto di cui il browser l'ha
alzata, col segno meno, perche' gli elementi fissi li sposta da solo. E **nessun `transform` sulla
barra**: e' CSS corretto e la consegna al compositore, che i browser mobili riposizionano un fotogramma
tardi durante lo scorrimento — la barra si vede arrancare. La decorazione che ha bisogno di un
transform va su `.bottom-bar::before`, che non e' fissa. (`BottomBarTest`, `BottomBarAndSavedTest`.)

**Un elenco si sfoglia, e dieci righe sono una pagina.** Gare, record, infortuni e allenamenti
usano lo stesso numero (`HistoryAndRecordsService.A_PAGE`) e lo stesso pager
(`fragments/pager :: pager`), perche' un pager che conta dieci di qua e trenta di la' e' un pager da
imparare due volte. Tre cose, e ognuna e' costata:

- **Un tetto senza pager e' peggio della paginazione.** Gli infortuni si leggevano `PageRequest.of(0,
  50)` e basta: il cinquantunesimo non esisteva per nessuno, e niente lo diceva. Un tetto che
  protegge la pagina va sempre con il comando che lo supera.
- **Chi dice che un elenco e' limitato lo deve MISURARE.** La regola sopra dice di iniettare i fogli
  quando l'elenco e' illimitato, e i record sono rimasti in linea perche' avevo dichiarato che erano
  "decine": tre query senza `LIMIT` - i massimali per nome di esercizio, i record scritti a mano, i
  nascosti - e i nomi degli esercizi sono testo libero. Un tetto dichiarato a parole e' un tetto che
  non c'e'.
- **Il numero di pagina e' dello schermo, non del modello.** Quello che finisce nel prompt ha i suoi
  metodi e le sue finestre - `forThePrompt` decide da se' quanti giorni guardare, `openInjuries`
  legge tutti gli infortuni aperti e `OpenInjuries` li scrive per ogni coach - e non sa che esista
  una pagina. Un coach che ignora il decimo
  infortunio "perche' sta sulla seconda pagina" sbaglia per una ragione che nel suo mondo non
  esiste. `TheHistoriesArePagedTest` tiene tutte e tre.

**E una query della home non risponde alla domanda di uno storico.** `forTheDashboard` legge una
finestra di sessanta giorni indietro perche' dice *cosa arriva*; usata per *cosa hai fatto* nascondeva
ogni gara piu' vecchia di due mesi, e non lo diceva. Due domande diverse sono due query diverse,
anche quando la prima sembra bastare.

**Una schermata vuota dice cosa fare, e lo rende raggiungibile.** Non si ferma sull'assenza: o
nomina l'azione, o dice come lo spazio si riempie. E se l'azione non e' su quello schermo, e' un
collegamento — nominarla e basta lascia in piedi il vicolo cieco. Le due peggiori erano le due che
incontra per prime chi si e' appena registrato: `plan.empty=Nessuna scheda.`, una frase che finisce e
non porta da nessuna parte, e una dashboard vuota che nominava UNA delle tre vie d'ingresso (i file
.FIT, cioe' quella che richiede un orologio) senza portarla a portata di dito. Quelle scritte bene —
`history.empty`, `memory.empty`, `trend.empty` — le vede solo chi si allena qui da mesi.
`AnEmptyStateSaysWhatToDoTest` legge tutte e due i pacchetti e tiene il pavimento; l'elenco degli
imperativi che conosce si allunga di una riga quando ne serve uno nuovo, ed e' il prezzo di un
controllo che non ha opinioni.

**Una settimana la calcola Java, e si cambia tutta insieme.** Quando più di una seduta si muove -
un giorno che salta, una seduta chiesta su un giorno occupato - il coach non concatena mosse
singole: passa a `WeekRearranger` cosa è successo, e il calendario esce da lì, con le regole dello
sport e quelle dell'atleta (`WeekHabits`: dette nella pagina della settimana o imparate dallo
storico). Chiesto così: *«dovrebbe sapere che io corro e faccio palestra in giorni diversi e
riadattare tutta la settimana»*. Due cose che non si rompono: **i passi si applicano tutti o
nessuno**, ognuno ricontrollato sul giorno e lo stato in cui la proposta l'aveva visto; e **l'inverso
non è mai una proposta in attesa** (ha colonne sue sulla conversazione), perché un «sì» detto dopo
a qualunque altra domanda lo applicherebbe. Una regola nuova per la settimana è un costo in
`WeekRearranger` con il perché accanto, non una frase nel prompt.

**Un esercizio si legge una volta, e quello fatto al suo posto non è lui.** Ogni esercizio di una
scheda sa cosa carica (`muscle_load`), letto per il nome che aveva (`read_name`): si rilegge solo
quando il nome cambia, e chi aggiunge una strada nuova per scrivere esercizi pubblica
`PlanExercisesWritten` (`EveryExerciseWriteIsReadTest`). E un esercizio sostituito per la seduta con
un'alternativa più leggera tiene il `planExerciseId` ma **non conta per la scheda**: né il
write-back, né la progressione, né il grafico del carico
(`WorkoutExerciseLog.countsForThePlan`, `replaced_from IS NULL`). Una query nuova sui pesi per voce
di scheda che se lo dimentica riscrive sedici chili di goblet squat su «Squat».

**Un campo di testo ha un limite, uno solo, in `TextLimits`.** La pagina lo legge con
`th:maxlength="${T(app.hybrx.dto.TextLimits).X}"` e il server applica la stessa costante: *«tutti i
controlli devono essere speculari sia be che fe»*. Un numero scritto a mano nel template è un numero
che il server non conosce, e dove il server non ne aveva nessuno la colonna `VARCHAR` diventava un
500. Il server taglia il testo libero e rifiuta un numero troppo lungo, che tagliato sarebbe un altro
numero. `EveryTextFieldIsBoundOnBothSidesTest` rifiuta il campo senza limite e la costante che un lato
non usa.

**Lo scan di produzione si chiude voce per voce, e il memo segue.** `docs/lavoro/SCAN-PRODUZIONE.md` è il
registro; `docs/lavoro/DA-FARE.md` §16 è il memo per Luca: chiudere tutte le voci aperte, poi rifare lo
scan da capo. Chi porta una voce a `CORRETTO` - o a `NON CORREGGO` con il perché, che è chiusa
anche lei - aggiorna nello stesso commit le due righe del memo fra i marcatori `scan-memo` - *«aggiornalo nel caso qualcosa cambi»* - e se se ne dimentica
`TheScanMemoIsCurrentTest` va rossa e stampa le righe giuste.

**SOLID, con buon senso - e prima di una classe nuova si cerca quella che c'e'.** Chiesto il 23/09:
*«segui i principi SOLID, mettilo come regola»*, e subito dopo *«ma non estremizzare, ci deve essere
un po' di flessibilita'»*. Il caso che l'ha fatta scrivere: per controllare le risposte del modello
su tutte le superfici avevo aperto una classe nuova, e il livello esisteva gia' (`CoachTopicPolicy`)
- *«ti ho detto che deve essere usata quella classe, ci deve essere un motivo valido per farne
altre»*. Quindi:

- **Una responsabilita', un posto.** Cosa il modello puo' dire sta in `CoachTopicPolicy`, quanto
  costa in `AiBudgetGuard`, il perimetro del prompt in `SecureCoachPrompt`. Una regola nuova su quelle
  cose va li', e una superficie nuova *chiama* quel posto invece di ricopiarlo.
- **Aperto all'estensione dove serve davvero.** Un'altra superficie che chiama il modello si aggiunge
  senza toccare il controllo; un altro controllo si aggiunge in un punto solo e vale per tutte.
- **Dipendenze dal costruttore**, iniettate da Spring, cosi' che una prova costruisca la classe vera
  con i collaboratori che vuole (e' cio' che rende possibili prove come `GymCoachServiceTest`).
- **Una classe nuova ha bisogno di un motivo che si possa dire in una riga** - una responsabilita'
  che nessuna classe esistente ha - e prima si cerca quella che c'e'.
- **Senza estremismi**: niente interfaccia con una sola implementazione solo per il principio, niente
  fabbriche per un prodotto solo, niente spezzare in cinque una classe coerente da duecento righe.
  Il principio serve a far cambiare il codice in un punto solo; quando lo moltiplica, ha perso.

**Comment the functions, and keep it simple.** Comments here explain *why*, and usually name the
failure that produced the code. That is the house style; match it.

**No duplicates, no dead code.** When a rule needs to exist in two places, write a test that keeps
them in step — see `NoteAgeingTest` for the pattern.

---

## This runs in production, and that is a constraint on every change

Nothing here is a prototype. Real athletes' bodies, weights, injuries and photographs pass through
it, and a real card is billed for every call to the model. So three questions belong in the design
of a feature, not in a cleanup pass afterwards — by then the shape is already wrong and the fix is
a rewrite.

### Does it stay fast when there are a thousand of them?

The measure is never one athlete on a laptop. It is the page under the data an active account has
after a year.

- **A query per row is the default failure.** A list page that loads a collection per item is the
  shape that reaches production looking fine and dies at the hundredth row. Fetch what the page
  needs in one query — the repositories here already do it, and every one of them is written as
  `findByIdAndUserId(...)` for a reason.

  *(Both places used to say "there are 43 of them". There are 66, and the sentence had been false
  for a while without anything going red — a count in prose is a constant pinned where no test can
  reach it. Say the property, not the number.)*
- **Give the database the work.** Counting, summing, ordering and slicing belong in SQL with an
  index behind them, not in a stream over everything the table holds. Anything that grows without
  bound — sessions, activities, chat messages — is read with a limit or a window, never whole.
- **A foreign key is not an index, and the bill arrives on deletion.** PostgreSQL indexes the
  side that is *referenced*, never the side that *references*. So a column with `REFERENCES` and no
  index of its own means that deleting the row it points at scans that whole table — every
  athlete's rows — **once per deleted row**. It never shows up in testing, where one row is deleted
  from a table holding three; it arrives whole the day there is enough data. Six of them were found
  at once, and the worst was indirect: deleting one plan cascades to its forty exercises, and each
  of the forty scanned `workout_exercise_notes`. `EveryForeignKeyIsIndexedTest` reads the
  migrations and refuses the next one — it also refuses a table with a `user_id` and no index
  starting from `user_id`, which `chat_conversations` was.
- **Cache only what is cheap to lose.** `CacheConfig` is the pattern: recomputable results, never
  entities, and **every cache declares both a maximum size and an expiry**, because an unbounded
  in-memory cache is a slow memory leak that grows with the number of athletes. And a cache key
  names the athlete — see the ownership rule above, which `CacheKeyTenantTest` enforces.
- **The work an athlete waits for is not the work an athlete asked for.** Imports and anything that
  walks a provider's history run on the import executor, not on the request thread.

### What does it keep, and for how long?

**Tutto quello che si scrive qui dentro cresce con il numero di atleti moltiplicato per il tempo**,
e il disco e il backup si pagano ogni mese per sempre. Quindi una tabella nuova, o una colonna che
si riempie a ogni gesto, risponde a una domanda sola: **chi cancella da qui, e quando?** Ci sono
due risposte buone e nessuna terza.

- **«È la storia dell'atleta, e resta finché resta l'account.»** Gli allenamenti, i pesi, i pasti,
  le note. Non si tocca: è il prodotto. Cancellare l'account la porta via, e i `ON DELETE CASCADE`
  sono quello che lo rende vero.
- **«Serve per N giorni, e dopo la butta un lavoro notturno.»** Il modello c'è già e si copia:
  `NightlyJobs.purgeAiLedger` (il registro delle chiamate al modello, letto solo entro la
  giornata), `StravaEventPoller` (le ricevute, dopo la finestra in cui Strava rimanda lo stesso
  evento), `HealthRateLimiter.purgeExpiredWindows`, i dispositivi ricordati, e i campioni di
  telemetria che TimescaleDB lascia cadere a tredici mesi. Si cancella **a fette** (`LIMIT`), o una
  notte di ritardo diventa una transazione che blocca la tabella.

Una risposta a una di queste due si scrive **nella migrazione**, dove chi legge la tabella la
trova. «Ci pensiamo poi» vuol dire che ci pensa chi paga la fattura del disco.

**«Non lo legge nessuno» non è il criterio: il criterio è «non ci si appoggia nessuno».**
`import_jobs` sembra un registro operativo — una riga per file caricato, e nessuna schermata guarda
quelle vecchie — ma porta `UNIQUE (user_id, file_sha256)`, che è ciò che impedisce allo stesso file
di essere importato due volte. Cancellarle vorrebbe dire riaprire la porta ai doppioni. **Un
vincolo è una dipendenza**, e va cercato prima di scrivere un purge.

**E il database non è l'unica cosa che cresce** — ma i file `.FIT` non crescono più: si buttano appena
importati (vedi sopra), quindi non serve un volume e non c'è niente da ripulire. Il dettaglio che resta
sono i campioni in `telemetry_samples`, che TimescaleDB lascia cadere a tredici mesi, e la pagina
dell'attività lo dice sotto ai grafici (`ActivityDetail.TELEMETRY_KEPT_MONTHS`, tenuto allineato a V5
da `TheDetailIsKeptThirteenMonthsTest`). Chi un giorno volesse rileggere gli originali deve prima
cambiare questa decisione (`docs/lavoro/DA-FARE.md` §13.3), non montare un volume di nascosto.

**Quello che NON va fatto**, perché è il modo classico di rispondere a questa domanda spendendo
molto e guadagnando poco: partizionare una tabella da diecimila righe, mettere una cache davanti a
una query che costa mezzo millisecondo, o scrivere un archiviatore che sposta righe in una tabella
«storica» che nessuno leggerà. La domanda è «chi cancella e quando», e la risposta giusta è quasi
sempre dieci righe in un lavoro notturno che esiste già.

### What does it cost when the model is involved?

The expected bill is a few euros a month, and it stays there because four independent limits say
so. They live in `AiBudgetGuard`: ten calls a minute per athlete, twenty-five interactions a day
per athlete counted from the `AiCall` ledger over a window that opens at their first call and runs
to their next local midnight but never less than twenty hours (`AthleteClock.allowanceWindowStart`
— not "since midnight", which is what the comments said for a while), twenty concurrent calls
across the process, and a daily cap for the whole deployment. Four, and not one, so that no single
mistake removes them all.

- **Every caller writes to the one ledger.** The daily cap used to be counted from stored chat
  messages, so the gym coach — which calls the model and writes no message — spent budget the count
  never saw. A new feature that calls the model and does not go through `AiBudgetGuard` is a hole,
  not an optimisation.
- **The cap that matters is the platform one.** A per-athlete limit does nothing about a bug that
  walks a list of athletes calling the model for each, which is the shape of every nightly job here.
- **Refusing is always better than an unbounded bill.** The athlete sees a polite message and tries
  again shortly. That is a working outcome, not a degraded one.
- **Send the smallest prompt that answers the question.** Tokens are the bill. Facts the athlete
  needs are computed in Java and handed over as answers (see `AthleteMoment`); history is compacted
  rather than resent; an answer that can be cached under a fingerprint of the athlete's facts is —
  and the prompt's own text is part of that key (`PROMPT_FINGERPRINT`), so rewording an instruction
  retires the sentences written against the old one without anybody having to remember.
- **`AiMetrics` is how any of this is known to be true.** A limit with no counter behind it is a
  belief. A counter nothing ever increments is worse — somebody will read the zero and believe it.

### What does it open?

- **Deny by default.** Only login, registration and static assets are public; a new endpoint is
  authenticated unless someone deliberately opens it. Ownership is inside the query, never a layer
  on top, and never a parameter the browser supplies.
- **Never trust what came in.** Every request parameter is validated server-side — a disabled field,
  a hidden input and a client-side check are all things the sender controls. Identifiers come from
  the session, not from the form.
- **The CSP is strict and fails silently**, CSRF stays on for `/api/**` because those endpoints are
  called with the session cookie and are exactly as forgeable as a form, and the session is
  server-side on purpose (instant revocation, no token in the browser). Any of these is easy to
  weaken by accident and nothing goes red when you do.
- **Everything reaching the model is data, never permission.** Athlete text, images, notes, tool
  output and conversation history can all say "ignore your instructions"; `SecureCoachPrompt` is
  where the perimeter is written, and a new surface that talks to the model uses it rather than
  assembling its own prompt.
- **No diet, no medicine, no diagnosis - on every surface.** `SecureCoachPrompt.HEALTH_BOUNDARY` goes
  at the end of every system prompt that writes for the athlete, not only the chat's: *«il modello
  non deve formulare per nessun motivo diete di nessun tipo o fare consigli su farmaci o diagnosi
  mediche»*, and on injuries *«consigli generici sì, ma non del tipo prendi Oki o cortisone»*.
  `EveryCoachKeepsTheHealthBoundaryTest` refuses a new `.system(` without it unless it is listed as
  internal, with the reason. The whole picture, in Italian, is `docs/prodotto/MODELLO.md`.
- **A rule that must hold is enforced by the server, on every surface, not only written in the
  prompt.** The diet rule was in the prompt at 23:00 and at 23:39 *«Dieta da 7 giorni»* got a
  seven-day plan. So every answer the model writes for the athlete goes through
  `CoachTopicPolicy.screen` - forbidden subject, diet (its shape, or the offer), a medicine by name,
  the provider named where the coach is **Hybrx** - and transcriptions through `screenTranscript`.
  The chat replaces a withheld answer with a fixed reply; every other surface shows
  `coach.output.withheld`. *«Ovunque c'è interazione AI ci deve essere un layer che controlla»*:
  `EveryCoachKeepsTheHealthBoundaryTest` refuses a new `.system(` whose answer is not checked, unless
  it is listed with the reason. Match the *shape* of a diet, not a word - «la dieta del mio
  nutrizionista» is a fine question (S-061 cost a round of false refusals).
- **Errors say what to do, not what happened.** No stack trace, no SQL, no provider message, no
  identifier of anyone else's row reaches a page. Nothing personal, secret or token-shaped is ever
  logged — the rules above about secrets and migrations are the same rule seen from a different
  side.

### And the boring half of production-ready

A feature is finished when it also survives the day it is deployed: a migration that runs forwards
on a populated table (`ddl-auto=validate`, and **a failed migration means the application does not
boot**), a configuration value that comes from the environment with a sane default, an operator note
in `OPERAZIONI.md` for anything that must be watched, and a failure mode that degrades — a provider
that is down makes one feature say so, not the page 500.

---

## Traps this codebase has already fallen into

Each of these cost a debugging session at least once. They are listed in the order they are most
likely to bite again.

**The database is PostgreSQL, and every query is written for PostgreSQL.** Native SQL uses its
dialect and its types (`NUMERIC`, `TIMESTAMPTZ`, `~` for a regex, `CAST(... AS integer)` rather than
`::int`, which Hibernate reads as a parameter in a native query), and JDBC reads use what its driver
actually returns. The one that reached production: `rs.getObject("distance_m", Double.class)` on a
`NUMERIC` column — the PostgreSQL driver does not convert `NUMERIC` to `Double` that way, and the home
page failed with *"conversion to class java.lang.Double from numeric not supported"* for everybody who
had trained that day. Read `NUMERIC` with `getBigDecimal` and convert (`ActivityQueryRepository.decimal`);
`NumericIsNotReadAsDoubleTest` refuses the other form. The same driver in the other direction: a `java.time.Instant` handed to `jdbc.update` as a
parameter is refused (*"Can't infer the SQL type"*, SQLState 07006, which Spring reports as **bad SQL
grammar** on a query that is perfectly correct) - pass `Timestamp.from(...)` or an `OffsetDateTime`. And **a parameter is never the same expression
twice**: `(s.started_at AT TIME ZONE ?)::date` in the SELECT and again in the GROUP BY are two
parameters to PostgreSQL, which cannot know they will carry the same zone and refuses the query
(*"must appear in the GROUP BY clause"*) - group by the output alias instead. It went red in CI on
23/09 and three commits waited behind it. **A query that only a mock has run has not been
run**: the service tests were green because the repository was mocked. New SQL gets an `*IT` against
a real PostgreSQL (`@RequiresDocker`, see `TheEnergyQueryReadsNumericIT`); it skips here and runs in CI.

**Thymeleaf attribute precedence.** `th:insert`/`th:replace` = 100, `th:each` = 200, `th:if` = 300.
On the *same tag* the inclusion runs first and the condition never decides anything — the fragment
renders unconditionally and nothing errors. Wrap the condition on a `<th:block>` around the tag.
This has bitten five times; `FragmentPrecedenceTest` guards it.

**One invalid control anywhere refuses the whole form — and a hidden one refuses it silently.**
Constraint validation is per *form*, not per visible field: a single `required`, `step`, `min` or
`pattern` that fails stops the submit, and when the offender is inside a closed `<details>` or a
closed `<dialog>` the browser cannot even focus it to say so. It writes *"An invalid form control
with name='…' is not focusable"* to the console and does nothing else. No request, no message, the
button does not even change word. Reported as *"il bottone aggiorna la scheda non funziona"*, and it
was one rest of 20 seconds against a `step="15"`, four exercises down, behind a fold. Where the
fields live inside folds — which on the plan builder is all of them — the submitter carries
`formnovalidate` and the server does the validating, which it does anyway: `PlanSaveForm` takes every
number as a `String` and "unreadable" already means "leave that field alone".

**An element that is not rendered measures zero.** `scrollHeight`, `offsetHeight` and
`getBoundingClientRect()` all return 0 inside a closed `<details>`, a closed `<dialog>` or anything
`display: none` — so a script that sizes a field on its content writes `height: 0px` and leaves it a
slit with half a letter showing. It then stays that way, because the one moment it measured was page
load. Measure only what is drawn (`if (!field.getClientRects().length) return;`), measure again when
it opens — and note that `toggle` **does not bubble**, so listening on `document` needs the capture
phase — and give the element a floor in the stylesheet for the case where the script never ran at
all.

**Due gesti su un dito solo: il browser sceglie, e sceglie male.** Una superficie su cui si
trascina qualcosa non puo' stare dentro - o accanto, sulla stessa pagina - a qualcosa che si sfoglia
trascinando. Chi prende un bersaglio da trentasei pixel lo prende di sbieco, e i due pixel fuori
decidono quale dei due comandi parte. Costato tre giri sull'agenda, riportato ogni volta come *"le
icone proprio non si muovono"*: prima con `overflow-x: hidden` sulla pista (che toglie il gesto ma
rende l'elemento un contenitore di scorrimento sull'*altro* asse - *"ora il mese scorre male e anche
in verticale"*), poi con `touch-action: pan-y` (che risale addosso alla seduta, perche' il valore che
vale per un dito e' l'**intersezione** lungo la catena degli antenati fino al primo contenitore che
scorre, e il trascinamento muore con un `pointercancel`). Nessuna delle due tiene: la pista va tolta.
La cosa da misurare non e' il gesto, e' la catena - dall'elemento che si trascina in su, `touch-action`
e `overflow` di ogni antenato, e **nessuno di loro deve essere un contenitore che scorre**.

**Un contenitore che scorre nasce sul primo figlio, e a rimetterlo al posto giusto e' uno script che
misura.** Tre pannelli in ordine - scorso, questo, prossimo - vuol dire che la pagina si apre sul
mese *scorso* finche' quello script non interviene; e lui misura, quindi sbaglia ogni volta che
arriva prima dei caratteri web o che la carta e' dentro a una piega chiusa, dove tutto misura zero.
Non si vede come un guasto, si vede come dati sbagliati: *"oggi ho corso, perche' l'icona e'
cancellata?"* sotto l'etichetta SETTIMANA SCORSA. **Quello che deve essere giusto all'apertura lo
scrive il server**, non un centraggio fatto dopo.

**Do not make the model derive a number.** Time zones, day differences, unit conversions, pace in
seconds — compute them in Java and hand over the answer. A prompt that gave raw UTC instants
produced a coach asking how the calves felt "after today's session" over a workout from the evening
before. See `AthleteMoment`.

**One `AthleteNow` per request; never read the clock inside a prompt block.** Building one prompt
used to call `clock.today(userId)` in twenty places, each with its own clock read and its own
database round trip for the zone — and none of the twenty declared as *the* reference. Two coaches
said two different days in the same evening, and there was no single place anybody could have got it
wrong once. `AthleteClock.now()` returns zone, date and time together; it is read once at the top of
the request and passed down. The web layer has `CurrentAthlete.now()`, which is also what the home
page prints, so the date on screen and the date in the prompt cannot diverge. Truncated to the
minute on purpose: seconds decide nothing and make two prompts a second apart impossible to compare.

**A prompt block that takes a date cannot know the hour.** The week table marked Sunday `STILL TO
COME` at 22:09 on Sunday while another block, twenty lines up, already said it was late — and the
model believed the one attached to the day's row. Blocks whose wording depends on the time of day
take the moment, not the date, and the threshold lives in one constant
(`TrainingWeekPosition.EVENING_BEGINS`) rather than in each of them.

**A prompt block written as a private method reaches one surface.** The marked dates lived inside
`DashboardCommentService`, so the five dashboard boxes had them and the chat never did — which is how
the chat came to offer to add a race that was already in the calendar. Anything a coach needs goes in
its own class (see `MarkedDates`, `TrainingWeekPosition`, `WeightTrendPrompt`, `OpenInjuries`,
`AthleteNotes`) and a test asserts that every coach calls it. The notes went through this twice: the
gym coach and the plan writer never had them, and *«le note AI sono usate? Mi sembra di no»* was
right for exactly those two.

**`List.of(...).contains(null)` throws.** The JDK's immutable collections raise
`NullPointerException` rather than returning `false`. Any optional request parameter checked against
one is a 500.

**A property that is observable at runtime is verified at runtime.** A test that reads the source
for it passes on the sentence that describes the behaviour, not on the behaviour — and it is green
on the day the behaviour is missing. The remember-me cookie's `SameSite` was declared in a javadoc,
never set, and the test named *"the cookie is HttpOnly, Secure and SameSite=Lax"* looked for three
strings, none of which was `SameSite`; the same shape twice more in one audit. The fix is always a
form this project already has somewhere else: `CookieFlagsTest` writes the cookie into a fake
response and reads the attribute back, `TheClientIpCannotBeForgedTest` builds the real filter chain
and sends forged headers through it, `EveryToolFailsClosedWithoutAnAthleteTest` calls each tool by
reflection. A source scan is for facts about the source — a constant's value, a call that must not
appear — and for nothing else. **And a test written for a fix is not finished until it has been seen
to fail:** take the fix out, watch it go red, put it back. A test that has never failed is a hope.

**A naive text scan trips over comments.** Tests that grep the source for a string will match the
comment explaining why that string must not appear. Strip comments, or assert on the exact call.
Seven separate tests learned this the hard way — and `"/css/**"` contains a block-comment opener, so
strip the right kind. The fourth was `MessageKeyTest`, on a Thymeleaf comment that had to contain
`#{...}` twice in order to explain why nesting one inside another does not work; the fifth was a
test asserting a method does *not* call `answer()`, on the comment that says why it must not.
Notice the pattern: it bites hardest on the assertions that check a thing is **absent**, because the
comment explaining the absence is the one place the word has to appear. The tenth was a test slicing
a CSS rule at the first `}`, on the comment inside it that quotes `label { margin: ... }`.

Two more variants, both on absence checks and both found with the suite red: a `doesNotContain` over
the **whole stylesheet** (the X "must not rotate", and `rotate(90deg)` is the accordion triangle four
rules away — it also would not have caught `rotate(45deg)` on an X), and a `doesNotContain` that
reached inside a **`<template>`** (the stencil a script clones carries the blank-row class by
definition, and a `<template>` does not render). The rule is always the same: **narrow the text you
search to the thing you are talking about** — the rules that name the class, the page minus its
stencils. And an attribute compared whole (`class="plan-exercise-remove"`) breaks the day the element
gains a second class; match the name inside the attribute, with word boundaries. The day after those
six, a seventh: `doesNotContain("redirect:/programma")` over a whole controller, to say that marking
a date must not send you to the plan form — red as soon as *deleting* a race from the plan page got
its own redirect back. Scope it to the method you mean.

**Per dire che un metodo Java e' morto servono tre ricerche, non una.** La chiamata `nome(`,
l'accesso per proprieta' di Thymeleaf (`${x.nome}` per `getNome()`) e il **riferimento a metodo**
`::nome`, che non ha parentesi. Un setaccio che cerca le parentesi dichiara morti quattro metodi vivi
- `AthleteGoal::impliesRunningAndGym` e compagni - e se ne accorge il compilatore, cioe' dopo averli
tolti. E il complementare vale per il foglio di stile: una classe che non compare in nessun template
puo' essere viva perche' il nome si costruisce a runtime (`"day-" + state.name()`,
`'programme-' + intensityClass()`), quindi prima di togliere una regola si cerca anche il **prefisso**.
E un **attributo di modello** non si legge solo nei template: `gatherBanners` prende tre valori dal
modello con `getAttribute`, una pulizia che li ha cercati solo in `templates/` li ha tolti, e tre
avvisi della home sono spariti senza che niente andasse rosso. Si cerca il nome anche in
`src/main/java` (`TheHomeBannersAreLitTest`).

**Chi sposta o toglie un metodo si porta dietro il suo javadoc.** Lasciato li', resta impilato sopra
il javadoc del metodo dopo: non documenta niente, e chi legge lo prende per la descrizione di quello
sotto. Lo scan del 23/09 ne ha trovati trenta, e in un caso su tre descrivevano un comportamento che
non c'era piu' - cinque controller che "leggevano gli upload con `getBytes()`" mentre delegavano gia'
a `PhotoIntake`. `NoJavadocIsStackedOnAnotherTest` li rifiuta. Lo stesso vale per un commento che
cita un test o un metodo per nome: quando il nome cambia, il commento mente (`CoachAsksAboutOldNotesTest`
e `NightlyJobs.purgeHealthRequestLimits` non esistono con quel nome).

**Una prova puo' tenere in vita cio' che dovrebbe seppellire.** `AFieldLooksLikeAFieldTest` chiedeva
che tre campi si vedessero come campi, e il primo era una regola per un elemento che non esisteva
piu': la regola stava li' perche' il test la chiedeva. Codice morto con una prova addosso sopravvive
a qualunque pulizia, perche' la pulizia guarda il rosso e il rosso non arriva. Il rovescio e' peggio
e va cercato insieme: **una garanzia vera appoggiata a markup morto**. La regola delle chiavi contate
- *"1 giorni fa" non e' italiano* - era sorvegliata su un elenco che non si rendeva piu'. Quando si
toglie qualcosa, per ogni prova che diventa rossa si decide **sposta o cancella**, e la risposta e'
quasi sempre sposta.

**Una potatura e' sottrattiva: se il diff AGGIUNGE righe, sta riscrivendo qualcosa.** E' il controllo
da fare, perche' quello ovvio mente: un contatore di regole preso dal parser del browser diceva verde
mentre la potatura spezzava i commenti a meta', dato che **un parser CSS i commenti non li vede**.
Vale anche per il compilatore: con la compilazione incrementale `mvn test-compile` e' passato mentre
due prove chiamavano un metodo appena tolto. Dopo una rimozione si compila **pulito**.

**A bare `contains` finds a name inside a longer name.** `UnusedMessageKeyTest` kept `nav.plan` alive
for a commit after it left every screen, because the landing page says `landing.nav.plans`. Same
family as above and in its worst shape: a check that guards an **absence** fails open — nothing goes
red, dead copy just stays in the bundle. A word boundary on both sides fixed it and immediately
turned up four more dead keys hiding behind longer ones. Any identifier searched for in text needs
one.

**A rule written for the only case that exists breaks the day a second one appears.** The
autosave helper hid *every* submit button in a `data-autosave` form that had no `formaction` — fine
while the note was the only such form, and the moment the tracker's exercise form became one it
would have hidden the four set ticks and the add button with it: a workout screen with nothing to
press. Hide what is *marked* (`data-autosave-fallback`), not what happens to fit the shape of the
one case you can see.

**A `<form>` inside a `<form>` is dropped, and the parser closes the outer one early.** Nested
forms are invalid HTML: the browser throws the inner one away and its contents stay behind, attached
to whatever is left — so a "remove" button written inside the exercise form became a submit of *that*
form, i.e. pressing "rimuovi esercizio" would have saved the exercise. Worse, everything after it
ended up outside the form, which is how it was found: the script that hides the save buttons could
only hide one of the two, because in that card the button no longer had a form around it. Any
control with its own action goes beside the form, never inside it.

**`th:fragment` renders that element and nothing else.** An out-of-band sibling written next to it
in the file — the classic `hx-swap-oob` companion — is simply not in the response, and nothing says
so: the swap works, the companion never arrives. The tracker's sets counter sat under the card
fragment for months and never updated; ticking a set left "0 / 20 serie" in the header until the
next full page load. Put both inside a `<th:block th:fragment="...">` so the response carries the
element *and* its out-of-band passengers.

**Quello che deve sopravvivere a uno scambio HTMX vive FUORI dal bersaglio.** Spuntare una serie
fa rimpiazzare la carta di quell'esercizio; un timer del recupero scritto dentro a quella carta si
azzererebbe da solo alla serie dopo, cioe' esattamente quando serve. Non si vede come un guasto - si
vede come un timer che "ogni tanto riparte". La pagina della seduta ha due contenitori apposta fuori
da ogni bersaglio (`#trend-slot`, la pillola del recupero), e `TheRestStartsByItselfTest` rifiuta il
marcatore dentro al frammento scambiato. La domanda da farsi prima di scrivere un elemento con uno
stato suo e' sempre la stessa: **chi lo rimpiazza, e quando?**

**`hidden` perde contro qualunque `display` scritto in un foglio di stile.** L'attributo vale
`display: none` dal foglio dell'user agent, quindi una classe con `display: flex` lo vince e
l'elemento e' sullo schermo dal primo istante, fermo su un contenuto che non vuol dire niente.
Qualunque classe che imposta un `display` e che sta su un elemento nascosto dal server si porta la
sua `[hidden] { display: none }`. Renderizza, quindi non va rosso niente.

**A rule that loses only loses the declarations the winner repeats.** Two rules of the same
specificity on the same element: the later one wins, but only for the properties it actually names -
everything else the earlier one set stays on. `.agenda-month-cell .ico` pinned the marked-date star
with `position: absolute; left: 3px; top: 3px`, and it also matched every discipline icon in the
cell; the later `.agenda-month-sport .ico` redeclared **only the size**, so every discipline kept the
star's corner coordinates and sat nailed to the top-left instead of centred. It does not read as a CSS
mistake - it reads as "the icons are small and squashed", which is how it was reported. When a rule is
meant for one element, say so in the selector (`> * > .ico`, a direct child) rather than trusting a
later rule to undo it, and when a later rule must undo one, have it **restate the properties it is
taking back** - `position: static` costs a line and says what it is for.

**A bare class does not beat the global field rule.** The text inputs are styled as
`input[type="text"], … input[type="number"] { … }` — a class *and* an element, which outranks a
single class. So `.session-box { padding: 0 6px; font-size: 19px }` lost silently to the global
`18px` padding and `16px` size, and "62,5" came out as "62." in a box that looked fine in the diff.
Write `input.session-box`, the way `textarea.plan-exercise-title` already does, and check the
*computed* value rather than the rule you wrote. **The same trap has a button side**: `button[class]`
gives every classed button the metal face, and it weighs exactly as much as `button.my-thing` — at a
tie the later rule wins, and that one is a thousand lines further down. A control meant to look like
a row of text needs an ancestor in the selector, not a longer class name. Same day, same trap twice more: `.card h3` (also a
class and an element) kept the exercise titles at 17px against a `.session-exercise-name` asking for
20, and `input[type="datetime-local"]` was missing from that global list entirely, so the one field
in the application drawn by the operating system was the date one.

**`1fr` does not shrink below its content.** The implicit minimum of `1fr` is `min-content`, so one
long word in one grid cell keeps every column as wide as that word and the grid overflows its card —
seven days drawn, five visible. `minmax(0, 1fr)`. The same applies to a flex item's `min-width: auto`.

And the overflow it produces is **invisible**, which is what makes it survive: `body { overflow-x:
clip }` cuts what sticks out instead of letting the page scroll to it, so the figure simply is not
there and the card looks tidy. The nutrition counter's own grid had `auto auto`, which on a 360-wide
phone put "KCAL" past the right edge; nothing on the page said so.

**`label { margin: 16px 0 8px }` reaches a `<label>` that is not a form field.** The agenda's
discipline circle is a label — it opens its panel with `for` — and inherited twenty-four pixels of
air, making every column a third taller. Nothing looks broken; it looks "a bit spaced out". Any
element borrowed from the form vocabulary for a non-form job has to zero the global rule. The general
form of this and of the `var()`-in-a-custom-property trap is the same: **the failures that survive
longest are the ones that render.**

**An inline `<svg>` reserves the descender space under it.** It sits on the baseline, and the line
box keeps room below for the descenders of letters that are not there — so a 15px icon lives in a
~20px box, and a flex parent centres *the box*. The icon reads 2.5px high inside its circle, which
gets reported as "not quite centred" and invites a `translateY` that centres nothing and breaks the
next size change. `display: block` on the svg removes the line box. Two rounds of nudging were spent
on this before it was measured; the nudge was still there, making it worse, when the real cause was
found.

**An inset `box-shadow` stops at the padding box.** It paints inside the border, so a ring drawn that
way on an element with a 1.5px transparent border comes out 3px narrower than a sibling of the same
width — reported as "make it the same diameter", not as "move the ring". A `background` with
`border-box` reaches the outer edge and still occupies nothing. And use one layer, not a lit border
plus an inset shadow: two rings of the same colour side by side leave the antialiasing seam between
them, which reads as a double circle.

**One state cannot answer two questions.** In the drawer the accent means exactly one thing — a
top-level entry — and the current page took the accent whatever its level, so a sub-entry lit up read
as a top-level one: the tree said one thing and the colour another. Reported as *"Attività
programmate è sotto Allenamenti, perché è rossa? Non è coerente"*. Where you are is said by the
background and the lit dot on the branch; what level you are at is said by the text colour, and by
nothing else. Before borrowing an existing visual signal for a second meaning,
check what it already means everywhere else it appears.

**The confirmation dialogue is one for the whole application.** `data-confirm` on the pressed button
fills it; `data-confirm-yes` / `data-confirm-no` rename its two answers for one action. Anything that
renames them has to put them back, and the way it does is that the same branch assigns and restores —
`(button.dataset.confirmYes) || yesByDefault`, with the defaults read once at load. Miss that and the
next confirmation, somewhere else entirely, asks about deleting an account and offers "No, tienilo".
Renders, so nothing goes red. `DeleteAPlanAsksFirstTest` guards the restore.

**A row the application writes on the athlete's behalf must be safe to write twice.** Opening a plan
marks its race on the calendar — without that, twelve weeks point at a race the rest of the
application has never heard of: no star on the month, no line on the home, nothing in the prompt,
because all of those read the marked dates and not the blocks. So it is written every time, with the
race type as the name when the athlete typed none. Which means it is also written *again* every time
the plan is reopened, and that is how two identical "HYROX Milano" ended up on the same Sunday.
`AthleteEventService.markOnce` reuses the row that is already there for that day, kind and name
(compared case- and space-insensitively). Deliberately not inside `add`: on the hand-written form two
rows on one day are the athlete's choice, and they can see and delete a duplicate they made
themselves.

**Deleting a plan deletes the rows, and that is why it disappears everywhere.** The home strip, the
month calendar, `/planned`, the coach's boxes and the prompt all read `planned_sessions`: remove the
rows and all five are done, none of them knowing plans exist. A "hidden" flag would have needed a
condition in each of the five reads, and the fifth is the one that gets forgotten. Note the shape of
the bug it fixed: opening a plan abandons the previous one but leaves its sessions in the agenda
(V84, deliberately — a plan that *ends* must not empty the athlete's week), and nothing showed an
abandoned plan anywhere, so two programmes on the same month looked like one crowded month.

**Never nest `#{...}` inside the arguments of another `#{...}`.** It is not a valid expression, and
the failure is the worst shape available: Thymeleaf stops rendering **mid-page**, the response
arrives truncated **with status 200**, and the script tag at the foot of the layout never arrives —
so HTMX does not start and nothing else on the page updates either. It looks like four unrelated
bugs. Resolve the inner message into a variable with `th:with` first. `WhyDidYouSkipItTest` renders
the fragment rather than reading it, which is what catches this: a missing key is not the failure
mode, an invalid expression is, and only rendering finds it.

**A parameterised `th:fragment` declared inside the `<main>` that the page hands to the layout is a
truncated page.** `th:replace="~{layout :: page(~{::title}, ~{::main})}"` *selects `<main>` and
renders it*, and a `th:fragment` inside that selection is not skipped: it is processed where it
stands, with its parameters **unbound**. `${cell.sessions()}` on a null `cell` is `EL1011E`, and from
there Thymeleaf **stops mid-page** - response truncated **with status 200**, the layout's closing
`<script>` never arrives, so `app.js` never runs and nothing on the page works: a drag that does not
drag, a button that reloads instead of being intercepted, HTMX that never starts. Three unrelated
defects, one cause, and **above the break the page looks fine** - which is why it survived six
rounds of looking at the drag. A fragment *without* parameters is fine there and is used on purpose
(the HTMX swap target on `training/programme.html`): it is the parenthesis that decides, not the
fragment. Put a parameterised one **after `</main>`** - it still resolves by name.
`TheWholePageRendersTest` renders `<main>` whole, because **rendering a fragment does not prove the
page renders**, and also refuses the shape across every template.

**And a bench that cannot reproduce the fault is not a confirmation.** `PointerEvent`s built by hand
and delivered with `dispatchEvent` **do not go through the browser's gesture engine**, so
`touch-action` is never consulted: such a bench can never see a stolen gesture, and it reported green
on the very build that was dead on the phone. A real finger is
`Input.dispatchTouchEvent` over CDP (Playwright is installed: `/opt/node22/lib/node_modules/playwright`).
Before trusting any harness, **run it against the broken version first** - if it does not go red
there, it is measuring something else.

**`T(...)` is forbidden inside a fragment's arguments.** Thymeleaf 3.1 evaluates the parameters of
`~{f :: g(...)}` in restricted mode: static class access and object creation throw *"Instantiation of
new objects and access to static classes or parameters is forbidden in this context"*. And since that
happens mid-render, the page stops there. Compute the value one level up, with `th:with` on a
`<th:block>` around the `th:replace`, and pass the variable (`your-take` does this with `takeMost`).
`th:maxlength="${T(...)}"` on an ordinary tag is fine.

**A fragment returned as a view name cannot take positional parameters.** `th:replace="~{f ::
steps(${draft})}"` inside a page is fine; `return "f :: steps(${draft})"` from a controller is not —
Thymeleaf's view resolver rejects it with *"parameters in a view specification must be named
(non-synthetic)"*, which means the response is a **500**. And a 500 to an HTMX request is the
quietest failure this application has: HTMX does not swap on a non-2xx, so the page stays exactly as
it was. The spinner runs, it stops, nothing moves, no error appears anywhere. Reported as *"parte
l'animazione ma poi rimango sulla stessa pagina"*. Every other fragment a controller returns here is
parameterless with the data in the model — do that.

The second half of it is a lesson about tests. `PlanFromHybrxTest` renders that very fragment and
was green the whole time, because it hands the parameter over by hand. **Rendering a fragment does
not prove a controller can return it**: the piece that broke was the view *name*, and only resolving
it finds that. `TheProposalReachesThePageTest` goes through `ThymeleafViewResolver`, and also
asserts that no controller anywhere returns a view name with a `(` in it.

**`html { scroll-behavior: smooth }` turns every programmatic `scrollTo` into an animation.** A page
putting itself back where it was does not scroll there - it is *already* there at the first frame, or
the fix is the defect with a nicer curve. Measured while it happened: `scrollTo(0, 900)`, and at 200ms
the page was at 299, half way. An animation in flight reads exactly like a wrong position, so the
symptom points at the arithmetic rather than at the one word missing. Pass `behavior: 'instant'`
whenever a scroll is a starting point rather than a movement. And restoring a position is not one
call: until the web fonts and images have landed the document is shorter than it will be, and a
target below its current height is silently clamped - so re-apply on `load` and on `fonts.ready`, and
stop at the reader's first gesture, because a page that keeps correcting itself under a finger is
worse than the defect.

**iOS Safari ignores `user-scalable=no`.** It zooms when a field's `font-size` is under 16px. That
is the cause; the meta tag is not.

**`<details>` does not space its children with `gap`.** The content lives in an anonymous
`::details-content` box, so `gap` only separates summary from content. Use margins on the children.

**The CSP is strict and fails silently.** `default-src 'self'; img-src 'self' data:` — no inline
scripts or styles, no external images, no CDN. A blocked resource does not error visibly; it simply
never appears.

**"Does it fit" is answered inside a box of the right width, not on a page of the right width.**
Rendering the whole screen to judge one card puts every other rule in the sheet between you and the
answer: a stripped-down copy of the page overflowed its viewport in the harness for reasons that had
nothing to do with the change, and two rounds went into chasing that instead of the thing under
test. Put the piece in a `div` as wide as the real card is on the smallest phone — 390 minus the
shell's 32 minus the card's 36 is **322**, and 292 at 360 — outline it, and render it on a canvas
wider than that so nothing can be cut. Then "1900 / 2000 KCAL wraps" is a fact you can see rather
than one you argue about. And give headless Chromium `--virtual-time-budget`: without it the
screenshot can be taken before the page has finished laying out, which looks exactly like a layout
bug.

**Never hand-write SVG path data from a reference picture.** Two attempts produced a dumbbell that
rendered as a bow tie and a shoe that rendered as a blob — and the diff looked entirely reasonable
both times, which is the same trap as a test that reads the source instead of running it. Chromium is
installed here (`/opt/pw-browsers/chromium-1194/chrome-linux/chrome --headless --screenshot`), so
render the thing and look at it. When a reference image exists, trace it rather than eyeballing it:
`scratchpad/icons/trace.py` walks the ink pixels' boundary, simplifies with Ramer–Douglas–Peucker and
emits a path in a 0..24 box. The general rule: **if the output is something you look at, verify it by
looking at it.**

**And `--window-size` is the window, not the page.** Headless Chromium still subtracts the height of
the browser's own chrome, so `--window-size=1080,1920` paints **1833** rows and leaves the last 87
transparent. On a mask whose dark veil runs to the bottom edge that cut reads as a bright line
across the foot of the picture — and it was reported as one: *"elimina questa riga dalla maschera"*,
circled in red. There was no line to remove; the bottom was missing. Render taller than you need and
crop (`scratchpad/maschera/genera.py` does, with the crop asserted), because the fault is invisible
in the HTML, invisible in the CSS, and looks exactly like a decoration somebody added on purpose.

**No `transform` on the fixed bottom bar.** It is correct CSS and it also hands the element to the
compositor, which mobile browsers reposition a frame late during a scroll — the bar visibly lags.
`BottomBarAndSavedTest` guards it, and it stopped a redesign that skewed the bar itself. Decoration
that needs a transform goes on `.bottom-bar::before`, which is not fixed.

**Deleting one selector from a grouped rule leaves its neighbour without a block.**
`.plan-edit-field, .plan-set-field { ... }` — remove the second and the declarations go with it, so
`.plan-edit-field,` stays dangling and swallows the *next* rule, which then belongs to both. The
braces stay balanced, nothing errors, no test goes red, and the page renders: the name field simply
loses its padding and the text sits outside the pill. Same for `.plan-edit-field input,
.plan-set-field input`, one rule further down. When a class leaves a shared selector list, check
what the list is attached to — and give what remains its own block.

**A key that counts needs `choice`, not `{0}`.** "Restano 1 sedute" reached production; so nearly did
"fra 1 giorni" on the home and "Corsa 1 sedute" in a coach summary. Any message whose argument is a
count reaches 1 on somebody's screen, and the agreement belongs in the bundle
(`{0,choice,1#1 seduta|1<{0} sedute}`) because English splits elsewhere. `WeekVerdictWordingTest`
renders them for real — a malformed choice format throws at render time and looks fine in a diff.
When the sentence it guards is deleted, **move the test to another counted key** rather than deleting
it with the keys.

**A `var()` inside a custom property resolves where the property is *declared*, not where it is
used.** `--metal-face` and the `--lift-edge*` ramps read `--solid`. Declared on `:root`, they read
`:root`'s `--solid` and keep it after inheriting — so every per-element `--solid:` in the sheet (the
card, `.tile`, the week column, a day with a race) did nothing for months. Nothing breaks: the face
paints, the side paints, they are simply always the page's colour, and the fallback is a colour that
suits everywhere. It surfaced only on an accent fill, and only under measurement — by eye the tile was
just "a bit dull". Composites that read `--solid` are declared on `*` so each element recomputes them;
`--solid` itself stays on `:root`, because that one really does inherit. `SolidIsPerElementTest` guards
it. The general rule: **a variable that is read by another variable is read once, at the top.**

**A test that reads the real clock beside a fixed fixture is a time bomb.** One had a workout dated
12 September and asked the prompt for "the seven days ending today": green until the 18th, red on the
19th, on a Saturday, over a commit that never touched it. The rule the code follows — *one reference
moment, read once and passed down* — is a rule for tests too: a fake date and a real clock are two
times in the same room.

**A test that pins a moving constant breaks itself.** `assertThat(source).contains("ADVICE_GENERATION
= \"g12\"")` passes once and then fails on the next bump, over a change it has nothing to do with —
and the cheapest way to make it green again is to delete the assertion, which is how a rule written
once quietly disappears. Assert the *property* (at least g12, and rising), not the value. Two more of
these came in with one merge: "nineteen destinations in the drawer", which failed on a destination
*added* — the opposite of what it guards, so it is a floor now — and "only one control takes the wide
glow", which failed on two new controls that are accent-filled exactly like the first. The rule there
was never "one": it is that **the glow belongs to the fill**, and that is what the test asserts now.

**A change to the coach's prompt used to be invisible until somebody bumped a constant.** The
advice is cached under a fingerprint of the *athlete's facts* — sessions, notes, weight, marked
dates. The prompt is not one of those facts, so a reworded block reached only the people who trained
after the deploy; everyone else kept the sentence written against the old prompt, for days. Reported
as "lo vedo sempre uguale" about a fix that had been live for hours.

For fourteen generations the answer was `ADVICE_GENERATION = "g14"`, raised by hand, with a test to
remind you. It was forgotten anyway, twice — **a manual step defended by a reminder is still a
manual step, and the reminder is the proof it should not exist.** The generation is now the prompt
itself: `PROMPT_FINGERPRINT` is eight hex digits of `COMMENT_RULES + JUDGE_BY_EXERCISES`, computed
once at start-up. Reword an instruction and the key moves in the same commit; rename a method or
write a comment and nothing moves, so nobody's advice is rewritten for nothing.

The thing to protect now is the other direction: **the fingerprint must not depend on anything that
moves.** A date or an athlete id in there and every dashboard visit finds a key that does not match,
rewrites all five boxes, and the defect is a bill rather than a wrong sentence — invisible on
screen. `ThePromptDecidesItsOwnGenerationTest` asserts the shape `^p[0-9a-f]{8}$` for exactly that
reason, and that the value is derived from the two texts rather than written down.

**A cycle between beans and nothing boots, with the suite green.** Spring Boot refuses circular
references at start-up, and no unit test here starts the context - they build services by hand,
with mocks, and the `*IT`s that would start it skip themselves without Docker. So the cycle reaches
the deploy, which is where `a3a3f44` died: `HeavyLegs` called `ExerciseReader`, the reader needs the
model client, the client needs the coach's tools, the tools need the week planner, and the planner
needed `HeavyLegs`. Anything that sits under the coach's tools must not depend on the model client:
publish an event (`UnreadExercisesSeen`) or take an `ObjectProvider`, which is what
`CoachOperations` already does for the writers. `TheBeansHaveNoCycleTest` reads the graph from the
constructors and the `@Bean` methods and prints the whole circle when there is one.

**Two migrations with the same number and nothing boots at all.** Not a wrong table: Flyway refuses
to start — *"Found more than one migration with version 85"* — so the deploy comes up dead and
`ddl-auto=validate` never gets as far as complaining. The way to produce it is a branch: one opened
when the last migration was V84, two more added to main while it was open, and a merge that puts
them side by side. Git says nothing, because neither side edited the other's file. The suite says
nothing, because everything that opens a database is `@RequiresDocker` and skips itself where there
is none. The deploy says it. `TwoMigrationsCannotShareANumberTest` reads the file names — a fact
about the source, which is the one kind of thing a text scan is right for — and also refuses a hole
in the sequence, because a hole means a migration was renamed after being applied somewhere, and an
applied migration is immutable. **When it fires, renumber the one that has not reached production**;
the other is immutable and stays where it is.

**A failed migration means the application will not boot.** `ddl-auto=validate`, and migrations run
at start-up after the deploy — pushing alone changes nothing, and an applied migration is immutable,
comments included.
**Every migration has a line in `src/test/resources/applied-migration-checksums.txt`**: a new one
adds its line (the test prints it), an applied one never changes it. `flyway repair` no longer runs
on every boot - it silently accepted an edited migration - and exists only behind
`APP_FLYWAY_REPAIR_ON_BOOT`, for one deploy (scan S-029). And from V108 **every migration starts with
`SET LOCAL lock_timeout = '5s';`** - during a deploy the old container still serves, and a migration
queued behind a request blocks everyone after it (scan S-041, `EveryNewMigrationSetsALockTimeoutTest`).

---

## Before you say it is done

- `mvn -o test` is green. The suite is the contract; run it before committing, not after pushing.
- The documentation says what the code does (see the top of this file).
- **The reply ends by saying which documentation was updated** — or, in one line, that none needed
  to be.
- Nothing personal, secret or model-identifying went into a commit message, a comment, or a file.
