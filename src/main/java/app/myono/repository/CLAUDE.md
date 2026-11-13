# Regole: l'SQL

Si carica quando Claude Code lavora in `src/main/java/app/myono/repository/`, insieme a `src/main/java/CLAUDE.md`. Le regole che valgono ovunque sono nel
`CLAUDE.md` in radice, che ha anche la mappa di tutti gli altri.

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

**L'atleta sta nella query anche quando il metodo lo eredita.** `findById`, `findAllById` e compagni
arrivano con ogni repository di Spring Data, e prendono un id da solo: la settimana leggeva le sedute
così e toglieva quelle degli altri in Java (S-172). Si dichiara `findByUserIdAndIdIn`;
`LayeredArchitectureTest` rifiuta la chiamata. **E un elenco a pagine ordinato su una data ha l'id
come secondo criterio** (`...OrderByStartedOnDescIdDesc`): due righe dello stesso giorno sono pari
merito, e il piano le mette in un ordine qualunque - una passa di pagina o compare due volte (S-046,
S-173).

**Una riga che due richieste possono creare insieme la crea il database.** «C'è già? se no salvo» non regge
al doppio tocco: tutte e due leggono «non c'è», e il secondo `INSERT` urta l'indice unico - una pagina
d'errore sopra al salvataggio riuscito del primo (la X di un record calcolato, il primo «Salva com'è andata»:
taglio 8, 27/09). Si scrive `INSERT … ON CONFLICT DO NOTHING` e poi si legge la riga
(`HiddenRecordRepository.hideOnce`, `AthleteResultRepository.claim`); senza bersaglio quando l'indice è su
un'espressione. Si prova con una IT che intreccia due transazioni sul lucchetto (`TwoSavesOfOneResultIT`).

**Una finestra di giorni è una query per data, mai una pagina filtrata** (03/10). «Gli ultimi 7
giorni» e «oggi e ieri» dei riquadri della home, «gli ultimi 14 giorni» e «le ultime 4 settimane»
della proposta della settimana leggevano `history.page(userId, 0)` - dieci righe - e le filtravano per
data: per chi si allena sei volte a settimana «quattro settimane di abitudini» uscivano da dieci
giorni, e il piano saliva di carico senza saperlo. La finestra è un predicato sulla data nella query
(`TrainingHistoryRepository.findSince`, `TrainingHistoryService.since`); il `LIMIT` che l'accompagna
è una difesa contro un importatore impazzito, scritto come tale, e non la finestra.
`TheWindowIsByDateNotByPageTest` tiene fuori dai servizi la forma vecchia.

**Una query è una costante** (13/11, SpotBugs). Il testo SQL si scrive tutto con costanti, che il compilatore fonde
in una stringa sola, e i valori passano come parametri: allora Find Security Bugs vede che dentro non c'è niente di
estraneo, e segnala il giorno che qualcuno incolla un valore. Quindi niente `.formatted(...)` e niente metodo che
restituisce un pezzo di SQL (`ActivityTime.SQL_A` è una costante, non più `sql("a")`); una lista di valori è un array
solo, `= ANY(CAST(? AS uuid[]))` con `SqlArrays.uuids`, mai un `?` incollato per elemento; due varianti sono due
istruzioni intere scelte da un `if`. Unendo un text block con una costante gli spazi si mettono a mano
(`+ " " + X + " " +`): il text block toglie quello in fondo alla riga. Una query che deve restare costruita (un elenco
di tabelle, un modello usato per più costanti) ha un'eccezione sua in `spotbugs-exclude.xml`, con il motivo e l'ok di
Luca. **E lo statement lo apre JdbcTemplate** (13/11): un array che non è di testo (`numeric[]`, `boolean[]`) si passa con
`jdbc.query/update(SQL, statement -> {...})` e `statement.getConnection().createArrayOf(...)`, non con un
`connection -> connection.prepareStatement(...)`, che lascia lo statement aperto se un `set` fallisce.

**Il conto di un `batchUpdate` qui non conta niente.** Con `reWriteBatchedInserts=true`
(`application.properties`) il driver fonde un lotto di `INSERT` in istruzioni da più righe e risponde
`SUCCESS_NO_INFO` (-2): il caricamento del catalogo diceva «1 rows written» per 167 righe, e uno zero
poteva voler dire tutto (04/10). Chi ha bisogno del numero di righe scritte o cambiate scrive
un'istruzione sola, con gli array e `unnest` (`ExerciseCatalogLoader`), e lo prova con più di una riga
(`TheCatalogueReachesTheDatabaseIT`): con una sola il driver non fonde niente e il conto è giusto.
