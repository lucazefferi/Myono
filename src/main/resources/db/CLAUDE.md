# Regole: le migrazioni, e cosa tiene il database

Si carica quando Claude Code lavora in `src/main/resources/db/` - cioè sulle migrazioni. Sta una
cartella sopra `db/migration/` apposta: lì Flyway vuole solo file che sa leggere
(`TwoMigrationsCannotShareANumberTest`). Le regole che valgono ovunque sono nel
`CLAUDE.md` in radice, che ha anche la mappa di tutti gli altri.

### What does it keep, and for how long?

**Tutto quello che si scrive qui dentro cresce con il numero di atleti moltiplicato per il tempo**,
e il disco e il backup si pagano ogni mese per sempre. Quindi una tabella nuova, o una colonna che
si riempie a ogni gesto, risponde a una domanda sola: **chi cancella da qui, e quando?** Ci sono
due risposte buone e nessuna terza.

- **«È la storia dell'atleta, e resta finché resta l'account.»** Gli allenamenti, i pesi, i pasti,
  le note. Non si tocca: è il prodotto. Cancellare l'account la porta via, e i `ON DELETE CASCADE`
  sono quello che lo rende vero.
- **«Serve per N giorni, e dopo la butta un lavoro notturno.»** Il modello c'è già e si copia:
  `NightlyJobs.purgeOldAiCalls` (il registro delle chiamate al modello, letto solo entro la
  giornata), `HealthRateLimiter.purgeExpiredWindows`, i dispositivi ricordati, e i campioni di
  telemetria che TimescaleDB lascia cadere a tredici mesi. Si cancella **a fette** (`LIMIT`), o una
  notte di ritardo diventa una transazione che blocca la tabella: il ciclo è `SlicedPurge`, e una
  tabella senza id si taglia con `ctid IN (SELECT ctid ... LIMIT ?)`. Fino al 24/09 quattro di
  queste pulizie, citate qui come modello, erano un `DELETE` solo (S-182).

Una risposta a una di queste due si scrive **nella migrazione**, dove chi legge la tabella la
trova. «Ci pensiamo poi» vuol dire che ci pensa chi paga la fattura del disco.

**`ai_memory` ha due vite nella stessa tabella** (V129, 03/10; V131 aggiunge `habit_detail`, i numeri che reggono un'abitudine, riscritti ogni notte e fuori dall'impronta della cache). Le **abitudini** (`habit_key` non
nullo, nessun vettore) vivono finché i dati le reggono: la notte le sostituisce per chiave e toglie
quelle cadute, quindi una riga non invecchia mai - è ricontata. Le **note** (`habit_key` nullo, con il
vettore) vivono finché l'atleta non le chiude, le dimentica o cancella l'account (`CASCADE`); le
generate oltre trecento si potano dalla più vecchia, come prima. Chi scrive in `ai_memory` un fatto
che un'altra tabella già tiene - una gara, una seduta saltata, un obiettivo - sta copiando, e la copia
invecchia mentendo: le parole di una seduta saltata stanno in `planned_sessions.skip_note`, non qui.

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

### Ogni chiave esterna ha il suo indice

- **A foreign key is not an index, and the bill arrives on deletion.** PostgreSQL indexes the
  side that is *referenced*, never the side that *references*. So a column with `REFERENCES` and no
  index of its own means that deleting the row it points at scans that whole table — every
  athlete's rows — **once per deleted row**. It never shows up in testing, where one row is deleted
  from a table holding three; it arrives whole the day there is enough data. Six of them were found
  at once, and the worst was indirect: deleting one plan cascades to its forty exercises, and each
  of the forty scanned `workout_exercise_notes`. `EveryForeignKeyIsIndexedTest` reads the
  migrations and refuses the next one — it also refuses a table with a `user_id` and no index
  starting from `user_id`, which `chat_conversations` was.

### Una migrazione che non parte è un'applicazione che non parte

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
**Una tabella o una colonna che il codice in produzione legge si toglie nel rilascio DOPO quello che smette di
leggerla.** La migrazione gira all'avvio della versione nuova, mentre quella di prima serve ancora le pagine: un `DROP`
nello stesso rilascio le dà un 500 per il minuto dell'avvio, e per sempre se l'avvio nuovo cade dopo la migrazione.
Una colonna che Hibernate mappa la legge ogni entità caricata. Visto preparando l'uscita di Strava (V167, 19/10, DECISIONI
2026-10-19 (9)): prima il codice, deploy `SUCCESS`, poi il `DROP` da solo.
**Every migration has a line in `src/test/resources/applied-migration-checksums.txt`**: a new one
adds its line (the test prints it), an applied one never changes it. `flyway repair` no longer runs
on every boot - it silently accepted an edited migration - and exists only behind
`APP_FLYWAY_REPAIR_ON_BOOT`, for one deploy (scan S-029). And from V108 **every migration starts with
`SET LOCAL lock_timeout = '5s';`** - during a deploy the old container still serves, and a migration
queued behind a request blocks everyone after it (scan S-041, `EveryNewMigrationSetsALockTimeoutTest`).
And every connection carries **`statement_timeout = 30s`** (scan S-135): a migration that can run
longer - an index on a big table, a backfill - sets `SET LOCAL statement_timeout = '10min';` for
itself, or it fails, and a failed migration is an application that does not boot.

**Un valore nuovo di un enum salvato come testo va nel `CHECK` della sua colonna, nella stessa
migrazione.** Altrimenti è un 500 al commit sul primo atleta che lo sceglie, e la suite non lo vede:
costruisce i servizi con i mock. `EveryStoredEnumFitsItsCheckIT` li confronta sul catalogo vero; un
valore che non si salva mai apposta (`SkipReason.MOVED`) sta nel suo elenco, con il punto del codice
che lo impedisce (scan, giro 3, S-191). I campi `@Enumerated` li trova da sola; **un enum scritto come
`String`** (`X.id()` in `UserAccount`, o da JDBC) va nella sua `WRITTEN_AS_TEXT`, e un letterale nel SQL
in `LITERALS`: ogni `CHECK` a elenco del catalogo deve stare in una delle tre, o la prova è rossa; le
definizioni le legge `CheckLists`, che vede le tre grafie di PostgreSQL (`= ANY`, un valore solo, `OR`)
(giro 4: diciassette colonne non le guardava nessuno).
