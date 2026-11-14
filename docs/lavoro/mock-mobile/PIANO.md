# Il piano di lavoro: dal mock mobile al codice

Scritto il 25/09/2026, su richiesta di Luca: *«procedi con la home dopo, devi fare un piano di lavoro per
aggiornare lo stile al nuovo mock, non farlo su main fallo su un branch staccato da main»*. Il mock è
in questa cartella ([`README.md`](README.md), [`SCHERMATE.md`](SCHERMATE.md)); la decisione è la §23
di [`DA-FARE.md`](../DA-FARE.md).

## Dove si lavora

- **Su un ramo staccato da `main`**, `claude/mock-pagina-3-sistemare-t1p01b`. `main` non si tocca: la
  grafica nuova ci arriva con una pull request, quando Luca decide, e non prima.
  Luca, 25/09: *«non fate merge in master finché non è tutto finito e funzionante, ti dico io quando
  farlo»*. Niente merge, niente pull request da unire, niente push su `main` senza il suo via.
- **Si va avanti da soli, taglio dopo taglio.** Luca, 26/09: *«non ti devo dire io andare avanti … io ti
  dico solo push su main»*. Finito un taglio (suite verde, documenti, push sul ramo) si comincia il
  successivo senza chiedere; la sola cosa che si aspetta da lui è il via per `main`. Le domande vere -
  una funzione «Nuovo», una regola che il mock contraddice - non fermano il lavoro: si prende il
  default di questo piano, e la domanda va nell'elenco di cosa resta aperto.
- **Il via per `main` è arrivato dopo il taglio 7.** Luca, 27/09: *«quando hai finito 7 fai merge»*. Finite le
  correzioni del 7 dopo le quattro verifiche - la suite e le IT verdi, i documenti - il ramo va su `main` con
  i tagli 1-7 e i difetti di produzione corretti lungo la strada (DA-FARE §23). I tagli 8, 9 e 10 ripartono da
  `main`, su un ramo loro, con la stessa regola: su `main` quando Luca lo dice. **Fatto il 27/09**: `ced9c9d` su
  `main` alle 03:25 UTC, deploy Railway `870b221d` SUCCESS, nessuna migrazione (la CI di GitHub è caduta in tre
  secondi senza partire, come dal 25/09). I tagli 8, 9 e 10 lavorano sul ramo e arrivano con un secondo merge. **L'8 e il 9 sono su `main` il 27/09**
  (Luca: *«Ok porta in main»*, *«8 e 9»*): `d17a35b`, deploy Railway `138a0b2f` SUCCESS alle 12:34 UTC, nessuna
  migrazione; il 10 arriva dopo. Lo stesso giorno su `main` anche lo stile di bottoni e riquadri, il monitor sulla
  home con «Registra un pasto» e la carta «Ultima sessione» (`216508c`, deploy `3e44b35b`), fatti in copie separate
  mentre il 10 andava avanti sul ramo (Luca: *«committa tutto quello che finisce se non dipende da un altro sviluppo»*).
- **La copia di `main` di prima** è il ramo `backup/main-prima-della-grafica-2026-09-25` (commit
  `b1406e3`); le pagine di prima sono fotografate in
  [`docs/archivio/2026-09-25-pagine-prima-del-mock.md`](../../archivio/2026-09-25-pagine-prima-del-mock.md).
- **`main` si porta nel ramo** all'inizio di ogni taglio (un merge, non un rebase), perché le pagine
  continuano a cambiare là: il ramo che si allontana da `main` diventa una pull request che nessuno
  riesce a leggere. **Il 02/10 il 10 è stato ribasato** invece (Luca: *«Prima fai un rebase partendo da main»*): il ramo
  aveva solo i due commit del 10 sopra `main` più le unioni, e `main` era avanti di 174 commit. Il rebase li ha
  rimessi in fila sopra `main` (`e8d6b3e`, `faaa5aa`) e le note della specifica sono diventate [v4.73] e [v4.74];
  il ramo è stato spinto con `--force-with-lease`, la copia di prima è il ramo locale `backup-prima-rebase-10`.

## Come si porta una pagina (vale per ogni taglio)

1. **Le decisioni prima del codice.** Ogni «Da decidere» della schermata in `SCHERMATE.md` ha una
   risposta, o il default scritto qui sotto.
2. **Niente funzioni nuove di rimbalzo.** Quello che `SCHERMATE.md` segna «Nuovo» non entra con il
   ridisegno: si decide una per una, e se passa è un commit a parte.
3. **Le classi che ci sono.** Il kit (`kit.css`) è un disegno, non codice: si riusano le classi di
   `app.css` e `checkin.css` (la mappa componente → classe è nella ricognizione del 25/09, riassunta
   sotto), e una classe nuova nasce solo se non c'è niente di equivalente.
4. **Le prove.** Quelle che fissano il markup di oggi si riscrivono dicendo la ragione nuova, non si
   cancellano; ogni comportamento nuovo ha la sua prova, vista rossa prima del codice.
   `NoTemplateCarriesInlineCodeTest` (dalla pagina C) tiene la CSP: niente stile o script in linea.
5. **Il controllo a occhio** (skill `controllo-ui`): l'app di prova locale, a 360 e 390 punti, nei due
   temi, con e senza JavaScript, un dito vero dove c'è un gesto. **E con le sette tavolozze** (rosa,
   verde, arancio, tiffany, volt, menta, bianco e nero): la grafica nuova non ne toglie nessuna, e un
   colore scritto a mano invece di un gettone dell'accento (`--accent`, `--accent-text`) è un difetto.
   Luca, 26/09: *«ovviamente mantieni anche gli altri temi colorati»*.
6. **I documenti nello stesso commit**: DECISIONI.md (con il titolo nel sommario), SPECIFICA.md dove
   descrive la pagina, la riga di `SCHERMATE.md` («passata nel codice il …», con le differenze dal
   mock), questo piano (il taglio fatto).
7. **Un taglio, un commit** (o pochi, uno per pagina), con `mvn -o -q clean test` verde.

**Il metodo è quello completo, per ogni taglio, anche per le pagine solo grafiche.** Luca, 25/09: *«usa il
metodo che non causa regressioni»*. Cioè: un piano scritto e attaccato da due scettici (regole e pagina;
server, prove e documenti); l'implementazione; quattro verifiche indipendenti (server e sicurezza,
regole e documenti, il comportamento vero nel browser anche senza JavaScript, le prove - con almeno
quattro prove chiave fatte diventare rosse togliendo il codice che proteggono); le correzioni; una
verifica finale con la suite pulita. È più lento, e lo è di proposito: ogni taglio deve poter andare su
`main` senza rompere niente.

**Dal taglio 6 il metodo segue il rischio.** Luca, 26/09: *«procedi con modalità semplice per 8 e 9»*,
dopo aver visto che cosa trovava ogni verifica nei tagli 1-5 (il browser col dito i difetti veri, il
server e la sicurezza solo difetti bassi). I tagli 6 (corpo e cibo), 7 (check-up e coach) e 10
(ingresso) restano con il metodo completo, perché scrivono dati, chiamano il modello o toccano
l'accesso. Gli 8 (storico e record) e 9 (account) vanno con il **metodo semplice**: un piano con una
critica sola; prima i difetti che ci sono già, in un commit a parte; il codice; due verifiche, il
browser col dito e una che unisce server, regole e documenti con una decina di mutazioni; le
correzioni. Nel 9 la verifica unica guarda apposta le tre azioni che non si annullano: «Elimina
l'account», «Ricomincia da zero», «Elimina i dati importati».

**Niente su `main` prima della fine.** Luca, 26/09, quando gli è stato proposto di portare subito le
correzioni dei difetti di produzione trovati nei tagli (la spunta persa, la virgola dei carichi, il
carico cancellato, il coach pagato su una seduta chiusa): *«no per ora non portare su main»*.
Restano sul ramo, elencate in `DA-FARE.md` §23, e arrivano con il resto. **Il 27/09 la fine è il taglio 7**
(*«quando hai finito 7 fai merge»*): il metodo per i tagli dopo resta quello deciso il 26/09 - **8 e 9 con il
metodo semplice, 10 (l'ingresso) con quello completo**.

## Le regole che valgono finché Luca non decide diversamente

Dove il mock va contro una regola scritta dell'applicazione, **vince la regola**; il mock resta la
proposta. Default decisi il 25/09 («vanno bene i default»):

| Punto | Default |
|---|---|
| Le righe degli elenchi | ogni riga con il suo bordo, come oggi (`.record-tile`); non la tessera con il filo del mock |
| La riga piccola sotto il nome | in maiuscolo condensato, come `.record-sub` |
| Togliere una riga | la X sulla riga, come oggi; il `⋯` non entra |
| Indietro e Avanti nei fogli a passi | affiancati nei fogli (come la pagina C); nell'onboarding restano in colonna |
| L'avviso «completa il profilo» | resta finché la cosa non è fatta; non si chiude |
| La scheda | ogni serie esplicita anche se uguali; niente «3 × 8» su una riga |
| «Esegui scheda» | resta anche sulla riga dell'elenco |
| «Termina allenamento» | in alto, come ha chiesto Davide, finché lui non decide |
| Il menu | cassetto laterale con i gruppi del mock; la pagina di riquadri resta una proposta |
| Il bottone principale | nel flusso, sotto il titolo (come la pagina C); fermo sopra la barra solo dove oggi c'è già (`.save-float`) |

## L'ordine dei tagli

| # | Taglio | Schermate | Pagine e frammenti | Dipende da |
|---|---|---|---|---|
| 1 | **Gare, eventi e obiettivi** (fatto) | 05, 05b–05d | `training/programme.html`, `fragments/athlete-events.html`, il foglio a passi in `app.js` | — |
| 2 | **La home** (fatto) | 01 | `dashboard/index.html` e i suoi frammenti (`readiness-hero`, `running-workout`, `next-workout`, `week-strip` con `eventRow` e `nextDates`, `home-today`, `daily-check-in`) | 1 |
| 3 | **Agenda** (fatto) | 03, 03b, 04 | `training/planned.html`, `training/weekly.html`, `fragments/planned-actions.html` | 2 (la settimana a caselle) |
| 4a | **Schede** (fatto) | 06, 07, 08 | `plan/list.html`, `plan/new.html`, `plan/index.html`, `fragments/plan-create.html`, la parte in lettura e la porta del foglio di `fragments/plan-builder.html` | 2 |
| 4b | **Tracker** (fatto) | 11, 11b, 10 | `session/index.html`, `fragments/workout-tracker.html` | 4a |
| 5 | **Storico e attività** (fatto) | 09, 12, 12b, 12c, 13, 26 | `session/list.html`, `fragments/workout-history.html`, `activity/detail.html`, `importer/index.html`, `fragments/import-jobs.html`, `fragments/manual-activity.html` | 4 |
| 6 | **Corpo e cibo** (fatto) | 14, 14b, 15, 15b, 18 | `weight/index.html`, `diet/index.html` (con il monitor che arriva dalla home), `user/goals.html` | 2 |
| 7 | **Check-up e coach** (fatto) | 02, 02b, 22, 23, 24 | `check-up/index.html`, `fragments/daily-check-in.html`, `ai/coach.html`, `chat/index.html`, `ai/memory.html` | 2 |
| 8 | **Storico e record** (fatto) | 19, 20, 20b, 21 | `history/*` | 5 |
| 9 | **Account** (fatto) | 27, 27b, 25, 28, 30, 00 | `user/profile.html`, `connections/index.html`, `user/privacy.html`, `error/*`, il cassetto in `layout.html` | 2 |
| 10 | **Ingresso** (fatto) | 40–43, 50, 51 | `onboarding/*`, `fragments/onboarding-shell.html`, `auth/*` | — |

**Le fondamenta passano con i tagli, non prima.** La testata di pagina (`.page-top`, titolo grande e una
riga), il foglio a passi e la guardia CSP nascono con il taglio 1; ogni taglio dopo riusa quello che
c'è e aggiunge solo quello che gli serve. Un «taglio zero» che riscrive `app.css` in blocco romperebbe
decine di prove senza che nessuna pagina migliori.

### Il taglio 2, la home, nel dettaglio

**Cosa diventa, nel mock** (schermata 01): la condizione con il check-up; l'allenamento in corso con il
suo timer; «Oggi» come elenco (la seduta del giorno, il check-up, la prossima gara); la settimana a
sette caselle; quattro numeri (sonno, passi, calorie, peso); il coach con il suo campo; l'ultima
attività.

**Fatto il 26/09, con queste differenze** (il dettaglio in `SCHERMATE.md`, riga 01, e in
`docs/DECISIONI.md`, 2026-09-26 (2), con «Dopo le verifiche»): la testata con la data e il saluto;
l'anello in una carta con cosa misura, lo stato e la pastiglia del check-up, sotto l'allenamento in
corso e poi il coach con il suo campo; «I tuoi numeri» subito dopo (settimana, bruciate, passi, sonno:
niente peso né calorie); «Oggi» con il check-up e «Com'è andata?» (niente seduta del giorno); la
settimana con **la prossima data sotto la striscia**, dove la vogliono due frasi di Luca, e le altre
dietro a «+ altre N»; e in fondo tutto come prima, con i sette giorni aperti (Davide) e il volume
piegato. L'avviso del profilo e `layout.html` non sono stati toccati.

**Default per le decisioni della home**
- **Il monitor del cibo resta in home**, aperto e com'era, finché il taglio 6 non lo porta in
  `/diet`: toglierlo prima vorrebbe dire che per qualche giorno non sta da nessuna parte. **Chiuso il
  26/09 con il taglio 6**: lo stesso commit lo toglie dalla home e lo mette su «Alimentazione», e sulla
  home resta una porta. **Superato il 27/09** (Luca: «E rimetti il monitor nutrizionale esteso in
  homepage»): il monitor è su tutte e due le pagine, lo stesso (DECISIONI 2026-09-27 (8)). Stessa cosa
  per il volume settimanale e i «sette giorni»: restano finché la loro pagina non c'è, i sette giorni
  aperti e non pieghevoli (Davide), il volume piegato come prima.
- **L'avviso del profilo** non si chiude (regola di `layout.html`).
- **`eventRow`** (la riga di una gara, condivisa con `/programma`) si ridisegna qui, in tutte e due le
  pagine insieme: «il box deve essere identico» è una richiesta di Luca.
- **«Modifica» sulla riga della gara si leggeva male nel chiaro** con volt: usava
  `--accent-2`, che per volt è quasi bianco e nel tema chiaro non si scurisce (visto il
  26/09, c'era anche su `main`). **Chiuso** con il ridisegno di `eventRow` (26/09): la riga usa
  `--accent-text`, i segni delle date sulla striscia, nell'agenda e nel mese `--accent-2-text`, e
  `TheHomeRowsFollowThePaletteTest` lo tiene.
- **La carta dell'ultima seduta** tiene i lap (b1406e3) e «Vedi dettagli attività» con la tessera da
  4px (eccezione voluta, `src/main/resources/CLAUDE.md`). *(27/09: dalla regola nuova di Luca è un
  bottone della casa - metallo bombato, bordo tagliato, sei pixel e poi quattro - e la sua copia della
  materia è uscita dal foglio; DECISIONI 2026-09-27 (7).)*

**Le prove che toccano la home** (da riscrivere, non cancellare): `DashboardShapeTest` (l'ordine delle
carte), `DashboardBoxesTest`, `LastSessionLayoutTest`, `LoadTilesTest`, `ReadinessRingAlwaysTest`,
`WeekStrip*Test`, `TodaysPlanIsNamedOnceTest`, `NutritionCardTest` e le prove della barra delle
calorie, `MoreDatesOnTheCalendarTest`, `ARaceComesOffTheCalendarTest`.

### Il taglio 3, l'agenda, nel dettaglio

**Cosa diventa, nel mock** (schermate 03, 03b, 04): «Agenda» con «3 di 5 sedute fatte»; la settimana
a sette caselle; «Le sedute» come righe; gli allenamenti registrati come righe senza «Elimina»; «Come
organizzi la settimana» e «Chiedi una settimana a Myono» come righe; il mese; il `+` in alto che apre
il foglio «Nuova seduta» a due passi; il foglio di una seduta con tre numeri, la nota, tre riquadri e
«Elimina» in rosso in fondo.

**Fatto il 26/09, con queste differenze** (il dettaglio in `SCHERMATE.md`, righe 03, 03b e 04, e in
`docs/DECISIONI.md`, 2026-09-26 (3)): il titolo resta «Attività programmate»; la settimana resta la
piega con il promemoria, le frecce (ora 44 punti) e il `+` su ogni giorno non passato; **la scheda di una seduta è
un pannello sotto la settimana ridisegnato come il foglio 03b, non un foglio modale** (il cerchio
acceso e «sposta l'icona» chiedono la settimana viva), con Sposta, Salta ed Elimina in fila e
«Modifica» sotto; gli allenamenti registrati sono righe con la X; niente «Le sedute»; le righe dei
piani, delle abitudini (che ora apre il foglio anche senza script) e di «Chiedi una settimana»; il
mese com'era; in fondo «Fuori da questa settimana» come righe che aprono il loro pannello. **Il foglio
«Nuova seduta» sta su `/programmazione`**, dove l'inserimento a mano vive per richiesta di Luca, e il
`+` e il mese ci portano con il giorno. **Dopo le quattro verifiche** (lo stesso giorno, DECISIONI
2026-09-26 (3), «Dopo le verifiche»): un rifiuto si vede e non perde niente, il tocco dopo un
trascinamento arriva al primo colpo, lo stato delle righe fuori settimana sta in coda alla riga
piccola.

**Default presi, da far decidere** (in DA-FARE §23): il nome «Agenda»; il foglio «Nuova seduta» anche
sull'agenda; «Le sedute» (da chiedere anche a Davide); «3 di 5 sedute»; «Elimina» in rosso; i giorni
passati fra le pastiglie.

**Le prove che toccano l'agenda**: `TheSessionPanelIsTheSheetTest`, `TheSheetArrivesOpenWhereItWasAskedTest`,
`ANewSessionIsASheetTest`, `ANewSessionComesBackWhereItWasWrittenTest`, `NothingOnTheAgendaIsDrawnTwiceTest`,
`TheAgendaRowsTest`, `TheAgendaTakesAFingerTest`, `TheTapAfterADragArrivesTest` (nuove); `OneSessionAtATimeTest`, `AgendaPageTest`,
`TheWeekIsBlocksNotRowsTest`, `TheAgendaWeekIsBrowsableTest`, `TapADayOnTheHomeTest`,
`TheWholePageRendersTest`, `SaveFloatTest`, `AgendaGripSideTest`, `TheHomeRowsFollowThePaletteTest`
(le altre). Il render delle pagine per le prove stava in `AgendaPages`; dal taglio 4a il motore è
`TemplatePages`, e `AgendaPages` tiene i modelli dell'agenda (in `src/test`).

### Il taglio 4, schede e tracker, diviso in due

Il più grosso: quattro pagine, circa tremila righe di template, oltre sessanta prove sul markup e due
gesti col dito. **Si divide**: 4a le schede, che hanno un gesto solo (il trascinamento, che non si
tocca) e fissano la forma dell'esercizio in lettura; 4b il tracker, il più usato e il più delicato, su
una base già provata, con un piano rivisto sulle critiche del 26/09.

**Cosa diventa, nel mock** (06, 07, 08): la libreria come righe con la presa e «Me la scrive Myono»;
la scheda nuova in un foglio a tre strade (Myono, a mano, la foto); la scheda come una riga per
esercizio («3 × 8 · recupero 90″»), «Esegui scheda» fermo sopra la barra, modifica ed elimina nella
penna e nel `⋯`.

**4a, fatto il 26/09, con queste differenze** (il dettaglio in `SCHERMATE.md`, righe 06, 07 e 08, e in
`docs/DECISIONI.md`, 2026-09-26 (4)): la libreria è una carta di righe con la presa a sinistra e
**«Esegui» in coda** alla riga; «Crea una nuova scheda» pieno sotto il titolo; la riga di Myono; **niente
riga della foto** su `/plans`. **`/plans/new` resta una pagina**, a due passi, con **tre carte** nell'ordine
di prima e la foto nel suo pannello. La scheda: la testata con il conto, «Esegui scheda» ed «Elimina»
sotto il titolo, **una riga per serie** nella tabella di prima, numerata da 1 e con «60» e «62,5»,
«Modifica scheda» in fondo, che **apre il foglio anche senza script** (`?modifica=true`). Il carico si
legge con la virgola ovunque, tracker compreso, tranne la pagina dei record (taglio 8). Dopo le quattro
verifiche: il salva del foglio con un valore fuori limite non scrive niente e torna com'era scritto (prima
cancellava il carico della serie), una scheda vuota non si esegue nemmeno con una richiesta a mano, e
«Crea una nuova scheda» è una tessera alta 54 (dal 27/09 un bottone bombato con il fianco da quattro,
come tutti: DECISIONI 2026-09-27 (7)).

**Default presi, da far decidere** (in DA-FARE §23): il foglio dal `+` per una scheda nuova; «Gli
ultimi allenamenti» e «In corso» sulla libreria; «Esegui» fermo, la penna e il `⋯`; la riga della foto
su `/plans`; l'icona della palestra sulle righe; «3 × 8» in una riga (Davide).

**Le prove che toccano le schede**: `TheLibraryRowsTest`, `TheLibraryTakesAFingerTest`,
`ANewPlanHasThreeWaysTest`, `ThePlanEditOpensWithoutAScriptTest`, `ThePlanReadsItsNumbersTest`,
`EveryLoadIsWrittenOneWayTest` (nuove); `PlanLibraryOrderTest`, `PlanImportPlacementTest`,
`PlanCreateWizardTest`, `PhotoUploadTest`, `WaitingAnimationTest`, `TheBuilderSaysWhyAfterARedirectTest`,
`LiftedRowStaysInItsListTest`, `ThePlanIsReadUntilYouEditItTest`, `TheHomeRowsFollowThePaletteTest`
(le altre). Il motore delle prove che rendono sta in `TemplatePages`, i modelli delle schede in
`GymPages` (in `src/test`).

**4b, fatto il 26/09, in due passi, e corretto dopo le verifiche** (`docs/DECISIONI.md`, 2026-09-26 (5) e
(6), con i loro «Dopo le verifiche», e (7), la spunta persa; il dettaglio in
`SCHERMATE.md`, righe 10, 11 e 11b). **Prima i difetti** che perdevano dati o rompevano la pagina,
riprodotti e corretti (il carico che diventava NULL, la virgola, il recupero da 20 s, la pillola dopo
«Termina», le sedute chiuse o sparite sotto la pagina, «Rimuovi esercizio» che raddoppiava la pagina).
**Poi il ridisegno**: la testata della 11 (l'occhiello, il nome una volta, il tempo a 46, «3 / 15 serie»
e la barra), un markup e due stati; il disco con il numero su ogni esercizio e nel riepilogo (1..N di
seguito); la carta «La seduta»; il riepilogo come righe con un segno per serie; la spunta alta come le
scatole; il carico nella scatola con la virgola; i segni in `--accent-text`. **Con queste differenze**, ognuna
per una richiesta scritta di Davide o una regola: la testata non è ferma, «Termina» resta in alto, il
recupero resta la pillola sopra la barra, niente conto sulla riga del nome, un segno per serie, il punto
che non pulsa, e **11b non si porta** (il foglio cambierebbe il gesto centrale).

**Default presi, da far decidere** (in DA-FARE §23): la testata ferma (D1); «Termina» in basso e il
recupero dentro all'esercizio (D2); il foglio della serie 11b (D3); «il 2 di 5» e la serie dopo accesa
(D4); il conto di un esercizio (D5); il disco pieno sull'esercizio aperto (D6); il punto che pulsa
(D7); volume, confronto, «Carichi saliti», Condividi e `⋯` sulla seduta finita (D9); la spunta 56 × 56
(D11); «max 62,5 kg» nel riepilogo (D12, Davide). La virgola nella scatola del tracker è confermata da Luca
il 26/09: *«virgola ok»*.

**Le prove che toccano il tracker**: `TheTrackerHeadTest`, `TheExerciseCardHeadTest`,
`AFinishedWorkoutReadsTest`, `TheTrackerTakesAFingerTest`, `TheLoadInTheBoxSavesAsItWasTest` (nuove);
`TrackerSetRowTest`, `TheRestStartsByItselfTest`, `SessionCounterTest`, `AnExerciseSaysItIsDoneTest`,
`EveryLoadIsWrittenOneWayTest`, `EveryTrackerFieldValidatesOnItsWayOutTest`, `TheHomeRowsFollowThePaletteTest`,
`WeekVerdictWordingTest` (le altre); dopo le verifiche `ATickIsNotLostToTheFieldLeftIT` (su PostgreSQL),
`ACardComesBackOpenWithoutAScriptTest`, `TheCoachAtTheEndIsSaidOnceTest`. I modelli delle sedute stanno in
`TrackerPages` (in `src/test`).

### Il taglio 5, storico e attività, nel dettaglio

**Cosa diventa, nel mock** (09, 12, 12b, 12c, 13, 26): lo storico con il filtro, le righe per settimana e
l'allenamento aperto in cima; l'attività con il numero grande, il tempo effettivo come riga che apre il
foglio 12b, condividi tondo ed «Elimina» nel `⋯`; `/import` come un'area da toccare e gli import come righe.

**Fatto il 26/09, in due passi, come il 4b.** **Prima i difetti** (`docs/DECISIONI.md`, 2026-09-26 (8)):
il foglio manuale che dallo storico finiva sulla home e perdeva i valori, il tempo effettivo respinto che
tornava vuoto con la frase fuori schermo (e «5.0» una pagina 404), l'icona condividi invisibile nel chiaro,
la pagina oltre la fine che diceva «nessun allenamento», «Attività eliminata.» che non si vedeva. **Poi il
ridisegno** (2026-09-26 (9)): lo storico con la testata e una riga, «Inserisci attività manualmente» sotto
come collegamento (senza script apre il foglio), le righe della casa con condividi e la X in una colonna loro,
la riga piccola che non perde i minuti; l'attività con il nome come titolo, le caselle di prima, il tempo
effettivo in vista, grafici e lap identici, «Elimina» quieto in fondo; `/import` con l'area da toccare, la riga
dei file cancellati e gli import come righe. **Con queste differenze**, ognuna per una richiesta scritta o una
regola: condividi e la X restano sulla riga; il tempo effettivo resta una carta (12b non si porta); niente
carta dei numeri del mock (a 360 non sta, e le caselle sono quelle della home); niente filtro, totali, righe per
settimana, allenamento fermo in cima, `⋯`, pastiglia della sorgente, «Quella sera», caricare appena scelti.

**Default presi, da far decidere** (in DA-FARE §23; `S5-` perché «D1…D5» nel codice del taglio sono i difetti
della (8)): i comandi sulla riga (S5-D1, decisa da Luca il 26/09: *«Cifre allineate»*, la colonna resta larga
uguale su ogni riga); la carta dei numeri (S5-D2); le righe per settimana e l'allenamento in
cima (S5-D3); il foglio 12b (S5-D4); «Schede» fuori dalla testata (S5-D5); «Elimina attività» quieto e in fondo
(S5-D6); lo storico prima dei suoi fratelli di «Storico e record» (S5-D7); il record nella riga piccola (S5-D8,
chiusa dopo le verifiche: la corona con «Record» al posto dell'ora, e sotto il titolo della pagina).

**Dopo le verifiche (26/09, DECISIONI 2026-09-26 (9))**: nessun punto morto sulla riga dello storico (i comandi
alti quanto la riga, e dove un comando manca il posto lo prende condividi o il collegamento, con la cifra ferma
nella sua colonna); il record sul telefono; il «?» di `/import` a 44; gli esiti di un caricamento che non
restano «In coda». Le prove in più: `Cascade` (chi vince nel foglio di stile, per un elemento vero),
`TheHistoryTakesAFingerTest` riscritta su di lei, `SharingAWorkoutTest`, `ActivityServiceSourcesTest`.

**Le prove che toccano lo storico e le attività**: `TheHistoryRowsTest`, `TheHistoryTakesAFingerTest`,
`AnEmptyHistorySaysWhereToGoTest`, `TheActivityPageReadsLikeTheMockTest`, `TheImportPageTest`,
`AManualActivityComesBackWhereItWasWrittenTest` (nuove); `TheEffectiveTimeFormTest`,
`TheSheetArrivesOpenWhereItWasAskedTest`, `PowerAndCadenceReachTheWorkoutPageTest`, `TheHomeRowsFollowThePaletteTest`,
`LastSessionLayoutTest`, `ShareIsAlwaysColouredTest`, `TheHomeTakesAFingerTest`, `HistoryDeleteTest`,
`AFormSendsWhatItsHandlerReadsTest`, `TheWholePageRendersTest`, `EveryChartOnTheWorkoutPageIsServedTest` (le altre).
I modelli stanno in `HistoryPages` e `ActivityPages` (in `src/test`), con i controller veri.

### Il taglio 6, corpo e cibo, nel dettaglio

**Cosa diventa, nel mock** (14, 14b, 15, 15b, 18): il peso di oggi grande con i due cambi, il grafico, il
promemoria come riga, il foglio della pesata con − e +; una pagina sola per il cibo di oggi e il piano del
nutrizionista, i pasti come righe, il foglio del pasto con Scrivi / Fotografa e i numeri a mano; gli obiettivi
come riquadri da toccare.

**Fatto il 26/09, in due passi, come il 4b e il 5.** **Prima i difetti** (`docs/DECISIONI.md`, 2026-09-26 (10)):
il rifiuto della carta del cibo che senza script non arrivava, la virgola nel peso e nei km, il pasto della
scheda che si perdeva (anche fra due modifiche nello stesso istante), i colori che sparivano nel chiaro, due
frasi false. **Poi il ridisegno** (2026-09-26 (11)): il monitor su `/diet`, «Alimentazione», con la testata e le
barre di prima, il parere, i pasti come righe e il piano del nutrizionista sotto; sulla home **una porta** con la
cifra e il `+` che apre il foglio del pasto lì; ogni cosa che si scrive in un foglio dal basso, aperto dal
server senza script; un rifiuto con lo script che entra nel foglio senza scambiarlo; il parere del mattino
scritto quando si apre «Alimentazione»; `/weight` con la carta di oggi, il grafico identico e le impostazioni
come righe; `/goals` con la testata fuori dalla carta. **Con queste differenze**, ognuna per una richiesta
scritta o una regola: niente numeri di un pasto scritti a mano né Scrivi / Fotografa (Davide), niente − e +
(il campo con la virgola), niente pesate come righe, niente riquadri degli obiettivi (Davide), niente macro
sulle righe dei pasti (Davide), il messaggio di Davide intero (com'era nella pagina, che non è parola per
parola: S6-D22), «Registra il peso» e «Aggiungi un pasto» nel flusso.

**Dopo le quattro verifiche (26/09)**, corretto nello stesso lavoro (DECISIONI (10) e (11), «Dopo le
verifiche»): senza script i fogli aperti dal server arrivavano con la testa sotto la barra in alto (`dialog[id]`
nel gruppo di `section[id]`, 90 punti); i nomi dei pasti avevano 110 punti a 360 (ora 138: le carte di `/diet`
tengono le tessere a 6 punti dal bordo); «e altri 1»; le sagome delle discipline nell'accento, come chiede Luca;
la carta di Davide che senza la lettura delle foto si contraddiceva; la barra «Calorie» e le cifre dei sette
giorni nel chiaro; il `+` della porta disegnato; «Indietro» a 44 su tutte le pagine; i km a un indice di tre
cifre; il parere del mattino pagato due volte e perso dopo un pasto.

**Default presi, da far decidere** (in DA-FARE §23, `S6-D1` … `S6-D24`): i più grossi sono la porta al posto del
monitor (S6-D1, Luca) e il nome «Alimentazione» (S6-D2, Luca); sette sono di Davide (i numeri a mano, gli
obiettivi a riquadri, le macro sulla riga, il messaggio intero, e dopo le verifiche il suo messaggio com'è
scritto, la carta senza la lettura delle foto, la cifra sotto zero).

**Le prove che toccano corpo e cibo**: `TheWeightPageReadsLikeTheMockTest`, `TheWeightSheetComesBackAsTypedTest`,
`TheFoodPageHoldsTheMonitorTest`, `TheHomeKeepsADoorToFoodTest` (dal 27/09 `TheHomeHoldsTheMonitorTest`), `AMealIsASheetTest`, `TheMealRowsTest`,
`TheNutritionAdviceLivesOnTheFoodPageTest`, `TheGoalsPageTest`, `TheFoodPageTakesAFingerTest`,
`TheFoodPageAsksOnlyForItsAdviceTest` (il ridisegno); `TheBodyWeightTakesACommaTest`,
`ARefusedTargetComesBackAsTypedTest`, `ARefusedMealKeepsItsWordsTest`, `TheMonitorSaysWhenMealsCannotBeEstimatedTest`,
`TheCoachStaysAfterAMealTest`, `AnEmptyDietSaysWhatIsThereTest`, `ADietMealEditComesBackAsTypedTest`,
`AMealEditDoesNotLandOnANewerPlanTest`, `TwoDietMealEditsBothLandIT`, `TheBodyAndFoodColoursReadInTheLightTest`,
`TheBodyPagesSayWhatIsTrueTest` (i difetti); dopo le verifiche `TheMorningAdviceIsPaidOnceTest`,
`TheFoodAnswersLandWhereTheyAreAskedTest`, `TheFoodSheetsSettleAfterASwapTest` (una guardia sul sorgente, detta
tale) e `ASheetOpenedByTheServerStartsBelowTheBarTest`. I modelli stanno in `BodyPages` e `HomePages` (in `src/test`), con i
controller veri.

### Il taglio 7, check-up e coach, nel dettaglio

**Cosa diventa, nel mock** (02, 02b, 22, 23, 24): la carta di oggi con i cinque valori e un bottone, i cinque
grafici come righe di una carta; il foglio a passi; i toni come due controlli a segmenti; la chat a tutta pagina
con la casella ferma sopra la barra; le note come righe.

**Fatto il 26/09, in due passi, come il 4b, il 5 e il 6.** **Prima i difetti** (`docs/DECISIONI.md`, 2026-09-26
(12)): la domanda della chat rifiutata che spariva, quella scritta durante l'attesa, il doppio tocco, «Sì» su una
proposta scaduta che pagava il modello, «Nuova conversazione» che riapriva l'ultima, la nota rifiutata, il
check-up mandato tre volte e riletto con le stesse parole, il rifiuto sotto la barra, le date da macchina. Con
un banco nuovo: una seconda istanza con un fornitore finto su 127.0.0.1 che conta le richieste, e nessuna chiamata
al fornitore vero. **Poi il ridisegno** (2026-09-26 (13)): `/check-up` con la testata, la carta «Oggi» senza piega
con cinque cerchi e «Andamento» in una carta sola a righe; `/coach` con due controlli a tre pastiglie e la riga del
livello sotto; `/chat` senza tessera, la testata con il `+`, le conversazioni come righe; `/memory` a righe, con
aggiungere e correggere in due fogli aperti anche dal server (`?aggiungi`, `?nota=`) e tre scritture che sono
moduli veri. **Con queste differenze**, ognuna per una richiesta scritta o una regola: la casella a due piani nel
flusso (*«largo quanto il messaggio precedente»*), il salva dei toni con la barra, il foglio del check-up in una
colonna (cinque tocchi), «Tue considerazioni» chiusa, niente domande suggerite, niente `⋯` sulle note.

**Default presi, da far decidere** (in DA-FARE §23, `T7-D1` … `T7-D21`); nessuno ha fermato il lavoro.

**Le correzioni dopo le quattro verifiche, il 27/09** (DECISIONI 2026-09-26 (12) e (13), «Dopo le verifiche»):
il «Sì» doppio senza script che scriveva nel filo una frase falsa, la carta «Nuove note» della home senza stile,
la barra «Salva» dei toni che copriva le pillole appena toccate, «7/30/90» che riportavano in cima, una `/memory`
aperta prima del rilascio che riceveva la pagina intera dentro all'elenco (ora `HX-Redirect`), «Salva» su una nota
non cambiata che pagava, la didascalia di una foto senza tetto, la foto senza testo letta per le note,
«Conversazioni» a 44; e le prove che restavano verdi con il difetto rimesso (le mutazioni della verifica, rifatte
nella copia: tutte rosse, o verdi per la ragione giusta e scritta). Dopo queste il ramo va su `main`.

**Le prove che toccano check-up e coach**: `TheCheckUpPageReadsLikeTheMockTest`, `TheCoachTonesAreTwoControlsTest`,
`TheChatPageReadsLikeTheMockTest`, `TheNotesAreRowsTest`, `CoachAndChatTakeAFingerTest`,
`ThePhotoOfANoteComesBackToItsSheetTest`, `TheHomeKeepsItsCheckUpDoorsTest` (il ridisegno);
`ARefusedQuestionComesBackTest`, `ANewConversationIsNewTest`, `OneTapOneQuestionTest`,
`AStaleYesNeverReachesTheModelTest`, `AStrangersConversationIsNotAnsweredTest`, `ARefusedNoteKeepsItsWordsTest`,
`ARefusedCheckUpIsInViewTest`, `TheCheckUpDatesAreWrittenForPeopleTest`, `TheCheckUpReadsOnlyNewWordsTest`,
`TheSameWordsAreReadOnceIT`, `TheChatHasADailyPaceTest`, e le due guardie sul sorgente
`WhatYouTypeWhileItAnswersStaysTest` e `TheCheckUpIsSentOnceTest` (i difetti). I modelli stanno in `CoachPages`
(in `src/test`), con i controller veri.

### Il taglio 8, storico e record, nel dettaglio

Con il **metodo semplice** (Luca, 26/09): un piano, una critica sola accolta per intero, prima i difetti in un lavoro
loro, poi il ridisegno. **I difetti** (DECISIONI 2026-09-27 (1)): il «+» dei record che mandava `value` due volte (un
nuoto da 1500 m salvato 0,15 m: in produzione, e una query in lettura per Luca in DA-FARE §23), i rifiuti che aprivano
il foglio sbagliato o sparivano (il risultato, la correzione, il record, l'infortunio), un numero illeggibile che
cancellava il risultato salvato, «1.0» nelle ore della durata che era una pagina 404, le tre pagine in sola lettura
senza script, la pagina persa dopo ogni salvataggio, due doppi tocchi che erano una pagina d'errore. **Il ridisegno**
(2): le tre pagine con `.page-top` e il comando sotto, le gare con la riga di `/programma`, infortuni e record come
righe della casa con la cifra a destra e la X alta quanto la riga, le cifre allineate, il carico con la virgola; le
carte chiuse dei record restano. Le dieci domande del taglio (S8-D1…S8-D10), i Nuovi e le proposte non portate sono in
DA-FARE §23. **Dopo le verifiche** (27/09, la (2), «Dopo le verifiche»): la X della testa del foglio di un infortunio
e di un record a 44, il «+» dei record e degli infortuni e il foglio di un record che partono una volta, la distanza e
il dislivello di un risultato con la virgola, «Togli» nel foglio di una gara che resta sulla sua pagina.

### Il taglio 9, l'account, nel dettaglio

Con il **metodo semplice**: un piano (scritto su `f743f5e`, ancora valido dopo i tagli 7 e 8, che queste pagine non le
toccano), una critica sola accolta per intero, prima i difetti, poi il ridisegno; le tre azioni che non si annullano
provate su un database a parte, mai sui dati di Giulia. **I difetti** (DECISIONI 2026-09-27 (3)): il consenso ai dati
della salute ritirato che una pagina rimasta aperta ridava, «Elimina i dati importati» morto senza script e assente a
chi aveva dati, la cancellazione del telefono in tre transazioni, un `.FIT` a metà che sopravviveva al reset, la
seconda cancellazione dell'account su «Non trovato», il gettone CSRF rifiutato su «Non trovato», le pagine d'errore
senza l'aspetto dell'atleta, la virgola e i rifiuti del profilo, le frasi false davanti al reset e all'eliminazione.
**Il ridisegno** (4): il profilo a righe con un foglio per ogni cosa, che scrive solo i suoi campi (D4); `/connections`
con quello che il telefono ha letto scritto dal server; `/privacy` con la copia per email e l'abbonamento «In arrivo»;
le pagine d'errore del mock 30; il cassetto con i gruppi del mock e l'aspetto di sempre. Le diciassette domande
(T9-D1…T9-D17) e i Nuovi non portati sono in DA-FARE §23. **Dopo le tre verifiche** (codice, browser, azioni che
non si annullano; DECISIONI (3) e (4), «Dopo le verifiche»): «Elimina l'account» non va più in deadlock con un
`.FIT` o un caricamento a metà, e il servizio esterno e i file dopo il commit; la sessione chiusa dal limite dice
`/login?expired` e non la frase inglese di Spring; la frase del servizio esterno nel reset è vera; la conferma non si apre su un
modulo rifiutato; e le tre decisioni di Luca arrivate intanto - la salute in cima su `/connections` (T9-D8), la
carta dell'abbonamento dice il piano (T9-D10), via le tre API della salute che non scrivono (T9-D7).

### Il taglio 10, l'ingresso, nel dettaglio

Con il **metodo completo** (Luca, 26/09: tocca l'accesso e scrive i dati del corpo): un piano scritto su `5ada574`,
due critiche - le regole e la pagina, il server con le prove e i documenti - accolte per intero, e un ripiano sul
codice di `d17a35b` dopo il taglio 9 (`/terms` era già aperto, la virgola del profilo e il salvataggio a campi c'erano
già, e la configurazione li riusa). Prima i difetti, poi il ridisegno; la registrazione e la configurazione provate su
un database e un'istanza a parte, mai sui dati di Giulia. **I difetti** (DECISIONI 2026-09-27 (5)): la registrazione
con il gettone scaduto che finiva sull'accesso (un modulo scaduto ha due porte: `StaleVisit`), l'indirizzo perso a ogni
accesso sbagliato, il sospeso che leggeva di aspettare, tre errori di battitura che chiudevano l'ora della rete, i
sedici anni muti e contati nel fuso della macchina, la virgola della configurazione, i vincoli del browser nelle aree
che si chiudono, Invio che lanciava «Analizza», le note rifiutate che sparivano, le frasi false. **Il ridisegno** (6):
l'accesso e la registrazione dei mock 50 e 51 senza tessera, con la beta chiusa detta prima dei campi; il guscio della
configurazione con il conto e le barre in quattro stati; il benvenuto a tre righe con i passi veri; il corpo con la
riga del nome che si apre sul posto; le discipline come tessere in una colonna; la fine con ogni uscita che chiude.
Le venticinque domande (T10-D1…T10-D25) e i Nuovi non portati sono in DA-FARE §23.

## Cosa non fa questo piano

- **Non porta su `main`.** La pull request è una decisione di Luca, dopo aver visto le pagine sul ramo.
- **Non porta le funzioni «Nuovo»** del mock: ognuna si decide per conto suo.
- **Non tocca la vetrina pubblica né le pagine legali.**

## A che punto è

| # | Taglio | Stato |
|---|---|---|
| 1 | Gare, eventi e obiettivi | **fatto** (25/09): DECISIONI 2026-09-25 (28) |
| 2 | La home | **fatto** (26/09): DECISIONI 2026-09-26 (2); il percorso morto del polling tolto a parte, 2026-09-26 (1) |
| 3 | Agenda | **fatto** (26/09): DECISIONI 2026-09-26 (3) |
| 4a | Schede | **fatto** (26/09): DECISIONI 2026-09-26 (4) |
| 4b | Tracker | **fatto** (26/09): DECISIONI 2026-09-26 (5), i difetti, (6), il ridisegno, e (7), la spunta persa trovata dalle verifiche |
| 5 | Storico e attività | **fatto** (26/09): DECISIONI 2026-09-26 (8), i difetti, e (9), il ridisegno |
| 6 | Corpo e cibo | **fatto** (26/09): DECISIONI 2026-09-26 (10), i difetti, e (11), il ridisegno |
| 7 | Check-up e coach | **fatto** (26/09): DECISIONI 2026-09-26 (12), i difetti, e (13), il ridisegno; le correzioni dopo le verifiche il 27/09; **su `main` e in produzione con i tagli 1-6 il 27/09** |
| 8 | Storico e record | **fatto** (27/09) sul ramo, con il metodo semplice: DECISIONI 2026-09-27 (1), i difetti, e (2), il ridisegno; le correzioni dopo le due verifiche indipendenti nella (2); **su `main` e in produzione dal 27/09** (`d17a35b`) |
| 9 | Account | **fatto** (27/09) sul ramo, con il metodo semplice: DECISIONI 2026-09-27 (3), i difetti, e (4), il ridisegno; **su `main` e in produzione dal 27/09** (`d17a35b`) |
| 10 | Ingresso | **fatto** (27/09) sul ramo, con il metodo completo: DECISIONI 2026-09-27 (5), i difetti, e (6), il ridisegno; le correzioni dopo le quattro verifiche il 02/10, sopra `main` ribasato; **sul ramo: su `main` quando lo dice Luca** (*«punto 10 no»*) |
