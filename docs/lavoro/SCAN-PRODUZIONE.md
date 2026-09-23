# Scan di produzione — registro

Un registro solo, per tutti i giri. Ogni voce ha un id stabile (`S-001`…) che non si riusa, uno
stato, e il modo in cui è stata verificata. Nessuna correzione è stata fatta durante lo scan: le
correzioni arrivano a lotti, approvati uno per uno.

**Stati.** `APERTO` · `CORRETTO (commit)` · `VERIFICATO (giro n)` — corretto e ricontrollato in un
giro successivo · `NON CORREGGO` — con il perché; conta come chiusa, perché è una decisione presa ·
`IN SOSPESO` — aspetta una decisione di qualcuno che la nomina; conta come aperta.

**Verifica.** `VERIFICATO` vuol dire visto: una riga di log di produzione, una metrica, una prova
eseguita, o una catena di codice letta per intero dal punto d'ingresso all'effetto. `PLAUSIBILE`
vuol dire ragionato ma non visto, e dice cosa manca per vederlo.

**Gravità.** `CRITICO` — rompe una funzione per tutti, o costa senza limite, o espone dati di
salute · `ALTO` — rompe qualcosa di reale o apre una porta, con una condizione · `MEDIO` — difetto
vero con impatto limitato, o un tetto che non regge la crescita · `BASSO` — igiene, difesa in
profondità.

## Stato

**Giro 1: tutte le aree scritte** (S-001…S-084). Verificate: Railway, CI, configurazione, iniezioni
e log, superficie e autenticazione, mobile, GDPR e deploy, database, rate limit, tetti AI e costi,
codice morto, bug visti nei log di produzione, bug funzionali nel codice recente, logiche di
business, coerenza dei commenti. Corrette su richiesta: S-058 (`c8e6abf`), S-060 (`ca2d456`), S-084 (i
commenti), S-061 (il filtro della chat), S-059 (gli infortuni al coach), S-001 (l'impronta a
lunghezza fissa, dopo che la correzione di S-059 l'aveva fatta traboccare per tutti i riquadri).
Trovata strada facendo: S-085. Restano il confronto con i vecchi audit e il giro 2.

## Contesto del giro 1 (2026-09-23)

- **Istantanea del codice analizzato**: ramo `snapshot/pre-scan-2026-09-23` = `924325d`.
- **L'ambiente Railway chiamato `production` oggi è di test, e diventerà la produzione** così com'è.
  Quindi ogni voce di configurazione Railway qui sotto è una voce di produzione, non di un banco.
- **Strava verrà tolto.** I difetti che stanno solo nel codice Strava non si correggono: si
  chiudono con la rimozione (vedi la voce di rimozione nel lotto proposto). Restano nel registro
  solo se toccano altro.
- Fonti: il codice a `924325d`; Railway in sola lettura (configurazione dei servizi, **solo nomi**
  delle variabili, metriche a 7 giorni, log di deploy e HTTP); GitHub Actions (esiti e log della
  CI su `main`). Nessun valore segreto letto o riportato.

## Railway in numeri (7 giorni, fino al 2026-09-23 01:00 UTC)

| Cosa | Valore |
|---|---|
| Richieste HTTP | 7.888 — 2xx 5.939 · 3xx 1.523 · 4xx 258 · **5xx 168 (2,1%)** |
| Di cui 5xx su `POST /dashboard/comment/plans` | **75** — vedi S-001 |
| Latenza p50 / p95 / p99 | ~35–165 ms / 0,7–4,4 s / 2,3–8,4 s (le code sono le chiamate al modello) |
| App: memoria media / massima / limite | 0,49 GB / 1,09 GB / 2 GB (misurati con heap `-Xmx512m`; dal 23/09 `-Xmx1536m` e limite 3 GB, 5 vCPU) |
| App: CPU media / massima / limite | 0,014 / 1,04 / 6 vCPU |
| App: disco | 0 — **nessun volume montato** (S-005) |
| Postgres: disco usato / volume | 0,134 GB / **0,5 GB** (S-008) |
| Postgres: memoria media | 0,08 GB |
| Deploy su `main` nelle ultime 24 ore | ~30, uno per push |

I 4xx sono quasi tutti `499` (il client chiude mentre il modello scrive), non errori dell'app.

**Dove cadono i 5xx.** 75 su `POST /dashboard/comment/plans` (S-001). 52 su `GET /dashboard`: 38 fra
le 00 e le 06 del 23/09 (il 500 NUMERIC, corretto da `924325d`, più i 502 dei deploy di quella
notte) e 14 sparsi, da 1 a 3 per fascia di sei ore, che coincidono con i deploy (S-004). Nessuno su
`/dashboard/comment/{load,last_session,nutrition}`, `/chat`, `/diet`, `/planned` (1), `/profile`,
`/check-in`, `/api/health/workouts`. Restano ~40 su percorsi con un id dentro, che le metriche non
raggruppano.

---

## Registro

<!-- Le voci sono in ordine di id, non di gravità: la sintesi per gravità è in fondo. -->

### S-001 — Il consiglio del riquadro «Schede» non si salva mai: 500 a ogni home, e una chiamata al modello buttata ogni volta
**CRITICO · VERIFICATO (log e metriche di produzione, aritmetica sul codice) · CORRETTO (impronta a lunghezza fissa, `DashboardCommentService.storable`; DECISIONS 23/09 (3))**

- **Dove**: `DashboardCommentService.java:566` (`PROMPT_FINGERPRINT`), `:616` e `:626` (`factsFor`),
  `:712` (`comments.write`); colonna `dashboard_comments.facts_fingerprint varchar(64)`
  (`V28__advice_facts_fingerprint.sql:20`); `DashboardSummary.java:383`.
- **Cosa succede**: l'impronta dei fatti del riquadro PLANS è lunga
  `9 (p+8) + 1 + (W+26) + 1 + 8 + 1 + 8 + 1 + S + 1 + 8 = 64 + W + S` caratteri, dove W sono le cifre
  della percentuale della settimana (≥ 1, `null` = 4) e S la fascia del giorno (`am`/`pm` = 2,
  `eve` = 3). **Sempre ≥ 67**, per qualunque atleta e a qualunque ora. Il commit `85f3ffe`
  (2026-09-21 16:54) ha sostituito `g14` (3 caratteri) con `p` + 8 esadecimali (9): prima il
  riquadro stava dentro ai 64 quasi sempre, dopo mai.
- **Visto in produzione**: `ERROR: value too long for type character varying(64)` sull'`INSERT INTO
  dashboard_comments … ON CONFLICT (user_id, box)`, da `DashboardCommentRepository.write:82`.
  `POST /dashboard/comment/plans`: prima del 21/09 pomeriggio 2xx; **da allora 0 risposte 2xx e 74
  risposte 5xx**. È quasi metà di tutti i 5xx della settimana.
- **Scenario**: l'atleta apre la home → il riquadro chiede il consiglio (`hx-trigger="load"`) → il
  modello risponde (≈3 s, già pagato e scritto nel registro delle chiamate) → la scrittura
  fallisce → 500 → HTMX non sostituisce niente e la riga «sto scrivendo» resta lì per sempre. Alla
  visita dopo non c'è niente di salvato, quindi si ricomincia.
- **Impatto**:
  - funzionale: il riquadro Schede è vuoto per tutti da due giorni;
  - **soldi e budget**: ogni apertura della home spende una chiamata del cestino «consigli»
    (16 al giorno per atleta). Dopo 16 aperture il cestino è vuoto e **smettono di aggiornarsi anche
    gli altri quattro riquadri**, per tutto il giorno;
  - piattaforma: con ~125 atleti che aprono la home 16 volte al giorno, il riquadro rotto da solo
    consuma il tetto giornaliero di piattaforma (2000 chiamate, S-007) e **da lì il coach è spento
    per tutti**, chat compresa. Costo diretto basso (gpt-4o-mini: ~0,1 cent a chiamata), costo
    funzionale totale.
- **Perché nessuna prova l'ha visto**: `ThePromptDecidesItsOwnGenerationTest` fissa la forma
  `^p[0-9a-f]{8}$`, ma nessuna prova misura la lunghezza dell'impronta completa contro la colonna.
  Gli altri quattro riquadri stanno a `55 + W + S` ≤ 63: margine di uno o due caratteri.
- **Correzione proposta**: l'impronta completa diventa un digest di lunghezza fissa (per esempio
  `p`+8 davanti e 32 esadecimali del resto), così nessun pezzo aggiunto domani può farla crescere;
  una prova calcola l'impronta di **ogni** riquadro nel caso peggiore (W = `null`, S = `eve`) e ne
  confronta la lunghezza con quella dichiarata dalla migrazione. In più, se la scrittura fallisce,
  il consiglio già pagato va mostrato lo stesso invece di diventare un 500. Prova vista fallire:
  quella sulla lunghezza, contro il codice di oggi.
- **Sforzo**: piccolo (≤ 1 ora). Nessuna migrazione.
- **Poi è peggiorato, per mano della correzione di S-059.** Il 23/09 alle 09:31 UTC l'impronta degli
  infortuni ha aggiunto nove caratteri alla parte condivisa: gli altri quattro riquadri sono passati
  da `55 + W + S` a `64 + W + S`, cioè oltre i 64 anche loro. Log di produzione: lo stesso
  `value too long for type character varying(64)` su ogni scrittura; la home ferma su «Hybrx sta
  rifacendo questa lettura» in tutti i riquadri — riportato con due schermate: *«È bloccato così»*.
  Era esattamente il margine «di uno o due caratteri» scritto qui sopra.
- **Correzione fatta**: `DashboardCommentService.storable` salva `PROMPT_FINGERPRINT` + `-` + 32
  esadecimali di SHA-256 dei fatti interi: 42 caratteri per ogni riquadro, qualunque cosa entri nei
  fatti. Prova: `ScheduleFingerprintTest.theStoredFingerprintFitsItsColumn`, vista fallire sul codice
  di prima, misura l'impronta **che il servizio accetta** (non una copia) per le schede e per un
  riquadro comune. **Non fatto**: mostrare il consiglio già pagato quando la scrittura fallisce lo
  stesso — con la lunghezza fissata la scrittura non ha più un modo noto di fallire, e resta aperto
  come difesa in profondità.

### S-002 — La CI su `main` è rossa da settimane, e Railway pubblica comunque ogni push
**ALTO · VERIFICATO (GitHub Actions, configurazione Railway) · CORRETTO — la CI è verde su `main` dal 23/09 (IT comprese: `ItUsers` con la guardia `EveryItUsesTheOneUserBuilderTest`, `HealthSyncIT` riscritto, l'`Instant` passato a JDBC in `TheVolumeLiftedIsRealSqlIT`), e dal 23/09 Railway aspetta la CI prima di pubblicare: `checkSuites: true` sul servizio `Hybrx`, letto da Railway, e i deploy restano in WAITING finché la CI non finisce (`OPERAZIONI.md` §6.4)**Manca solo «Wait for CI» su Railway**, da accendere adesso che la CI è verde (`OPERAZIONI.md` §6.4); lo strumento di Railway di questa sessione non espone quell'impostazione: si accende a mano in Settings → Source**

- **Dove**: `.github/workflows/ci.yml` (fase `failsafe:verify`); servizio Railway `Hybrx`,
  `source.checkSuites: false`.
- **Cosa succede**: le prove unitarie passano, **le prove d'integrazione (51, con PostgreSQL vero in
  Docker) no**: 4 fallimenti e 5 errori sull'ultimo run (`35802427093`). Rossa in tutti i campioni
  presi dal 2026-08-31 al 2026-09-23; l'ultimo run verde trovato è del 2026-08-27. Railway non
  aspetta la CI (`checkSuites: false`), quindi ogni push va in produzione a prescindere.
- **Le prove che falliscono, e perché**:
  - `TheEnergyQueryReadsNumericIT`, `TheVolumeLiftedIsRealSqlIT`: il loro utente di prova non
    riempie `users.health_consent_at`, che è `NOT NULL`. **Non hanno mai eseguito la query che
    dovevano provare.** La correzione del 500 NUMERIC (`924325d`) è quindi in produzione senza la
    prova su PostgreSQL che il suo messaggio di commit dichiarava.
  - `HealthSyncIT` (4): chiama `DELETE /api/health/steps`, tolto di proposito il 21/09 (`b280a4e`,
    sostituito da `DELETE /api/health/imports`), e cerca nella pagina attributi che il ridisegno
    della carta Salute ha tolto. Tra le prove rotte c'è anche quella di proprietà: *un altro atleta
    non può cancellare i dati del primo* — oggi non è eseguita da nessuna parte sul percorso nuovo.
- **Impatto**: la regola di `CLAUDE.md` «una query si prova su PostgreSQL» non è rispettata nei
  fatti, perché le IT si scrivono qui dove non c'è Docker e nessuno le vede fallire. Una CI sempre
  rossa non distingue più un difetto nuovo da quelli vecchi: `TwoMigrationsCannotShareANumberTest`
  e le altre guardie girano, ma un loro rosso passerebbe inosservato. E con `checkSuites: false` la
  migrazione sbagliata arriva in produzione anche con la CI rossa.
- **Correzione proposta**: (1) riparare le tre prove (utente di prova con `health_consent_at`, un
  unico costruttore di utenti per tutte le IT; `HealthSyncIT` sul percorso `/imports`, con la prova
  di proprietà riscritta lì); (2) CI verde; (3) su Railway **«Wait for CI»** (`checkSuites: true`),
  così un push con la CI rossa non viene pubblicato. Il punto 3 è un'impostazione del servizio,
  non codice.
- **Sforzo**: medio (2–3 ore per le prove; l'impostazione è un clic).

### S-003 — PostgreSQL è raggiungibile da Internet
**MEDIO · VERIFICATO (Railway: TCP proxy) · NON RISOLTO — rimandato per decisione (23/09, *«per ora lascio porta aperta»*): `DB_URL` usa l'indirizzo interno (verificato da Luca), quindi togliere il proxy non rompe niente; perché, come e cosa succede se non si fa in `docs/lavoro/DA-FARE.md` §13.9**

- **Dove**: servizio `Postgress + Timescale`, TCP proxy pubblico `…proxy.rlwy.net:<porta>` → 5432,
  stato `ACTIVE`; variabile `DATABASE_PUBLIC_URL` presente.
- **Scenario**: chiunque può tentare l'accesso al database che contiene dati sanitari (art. 9
  GDPR): peso, misure, infortuni, sonno, sesso, chat. Oggi lo protegge solo la password generata da
  Railway, che è lunga e casuale. Basta però una fuga di quella password — un `.env` copiato, uno
  screenshot, un client sul portatile — perché il database sia aperto a chiunque, senza passare
  dall'app.
- **Perché MEDIO e non ALTO**: serve la password, e non ho trovato traccia che sia uscita. È difesa
  in profondità, ma su dati di categoria speciale.
- **Correzione proposta**: togliere il TCP proxy (l'app usa la rete privata `timescaledb`); per
  l'accesso occasionale da fuori si riattiva a tempo, o si usa `railway connect`. Da verificare
  prima: che `DB_URL` dell'app punti all'host privato e non al proxy (non ho letto il valore).
- **Sforzo**: minimo (impostazione Railway).

### S-004 — Nessun healthcheck: 502 a ogni deploy, e una migrazione fallita spegne il sito invece di fermare il deploy
**ALTO · VERIFICATO (log HTTP di Railway, configurazione) · CORRETTO (codice: `GET /healthz` sulla porta del servizio (`ReadinessController`: `SELECT 1` con un secondo di tempo, risposta ricordata un secondo, nessun dettaglio; `TheDeployCanAskIfWeAreReadyTest`, vista fallire senza il ricordo). Railway, impostato il 23/09 su richiesta: healthcheck `/healthz`, timeout 300, `RAILWAY_DEPLOYMENT_DRAINING_SECONDS=45` sul servizio `Hybrx`, in vigore dal deploy successivo (`OPERAZIONI.md` §6.4))**

- **Dove**: servizio `Hybrx`, nessun `healthcheckPath`. Actuator espone `health` con le sonde
  (`management.endpoint.health.probes.enabled=true`) ma sulla porta di gestione `9091`
  (`application.properties:303`), non su quella del servizio.
- **Visto in produzione**: `GET /dashboard` → `502`, `upstreamErrors: connection refused` sulla
  nuova istanza, alle 00:28:05 del 23/09, pochi secondi dopo un deploy: Railway ha mandato traffico
  al contenitore nuovo prima che Spring ascoltasse. Con ~30 deploy al giorno, succede ~30 volte.
- **Lo scenario che conta**: una migrazione che fallisce all'avvio. Senza healthcheck Railway
  considera attivo il deploy nuovo appena il contenitore parte, e spegne il vecchio: il sito è giù
  finché qualcuno non se ne accorge. Con l'healthcheck il deploy nuovo non passa, e il vecchio
  continua a servire. Flyway su PostgreSQL applica ogni migrazione in una transazione, quindi il
  vecchio codice resta coerente con lo schema.
- **E la documentazione**: `OPERAZIONI.md:458-470` consiglia `/login` come healthcheck, che non
  tocca il database; sul servizio però non è configurato nemmeno quello. Il tempo fra `SIGTERM` e
  `SIGKILL` (`RAILWAY_DEPLOYMENT_DRAINING_SECONDS`) non è impostato: secondo la documentazione di
  Railway il valore predefinito è 0, quindi lo spegnimento ordinato di Spring (30 s) non ha tempo di
  finire le richieste in corso. Una chat già pagata al fornitore viene troncata. *(PLAUSIBILE: il
  predefinito l'ho letto nella documentazione, non misurato.)* Nessuna di queste impostazioni è
  versionata: niente `railway.json` nel repository.
- **Correzione proposta**: un percorso di prontezza sulla porta del servizio, che esegue un
  `SELECT 1` con timeout e non dà dettagli, e `healthcheckPath` su Railway;
  `RAILWAY_DEPLOYMENT_DRAINING_SECONDS=45`; tutto in un `railway.json` versionato, così la
  configurazione del deploy sta nel diff. Da verificare con un deploy di prova che l'healthcheck
  passi.
- **Sforzo**: piccolo.

### S-005 — I file `.FIT` stanno sul disco effimero del contenitore, e la documentazione dice il contrario
**MEDIO · VERIFICATO (configurazione Railway, codice) · CORRETTO (deciso il 23/09 di non conservare gli originali: ogni `.FIT` si cancella appena il suo lavoro finisce, `FitImportService.forgetTheFile`, `AFitFileIsReadAndThrownAwayTest` vista fallire; quindi il volume non serve. Un import fallito non blocca più il ricaricamento dello stesso file, `ImportPipelineIT.aFailedFileCanBeUploadedAgain` in CI. Documentazione e informativa allineate)**Il volume è rimandato per decisione del 23/09**: nessun codice rilegge gli originali, si monta quando un lavoro dovrà farlo, `DA-FARE.md` §13.3)**Da decidere**: volume su `/data/fit` o non tenere gli originali (§6.3bis)**

- **Dove**: `FitFileStorage` scrive in `APP_STORAGE_PATH` (variabile presente; `Dockerfile` crea
  `/data/fit`); il servizio `Hybrx` **non ha volumi montati** (il database sì). `OPERAZIONI.md:75`,
  `:286`, `:364`, `:379`, `:480`, `:998`, `:1063` e `CLAUDE.md` («I file `.FIT` stanno su un volume e
  ci restano finché l'account esiste») dicono che c'è un volume persistente.
- **Cosa succede**: gli originali si perdono a ogni deploy, cioè a ogni push su `main`.
- **Lo scenario peggiore**: `UploadService` salva il file e mette in coda il lavoro; `ImportJobPoller`
  lo prende fino a 5 s dopo, forse da un altro contenitore: durante il deploy vecchio e nuovo
  convivono, e ognuno ha il suo disco. Il file non c'è → `GarminFitParser` alza
  `FitParsingException("Cannot read stored file")` → il lavoro va in `FAILED` con **«Il file è
  danneggiato o non è un file di attività riconosciuto»**, che è falso. L'atleta lo ricarica → **il
  vincolo `UNIQUE (user_id, file_sha256)` su `import_jobs` lo rifiuta come doppione per sempre**. Il
  file resta inimportabile.
- **E il rovescio**: cancellare una singola attività (`ActivityService.java:206-218`) non cancella
  il suo file, che contiene la traccia GPS. Oggi il deploy lo porta via per caso; con un volume
  resterebbe fino alla cancellazione dell'account, e questo caso non è scritto da nessuna parte.
- **Cosa non si perde oggi**: nessun codice rilegge l'originale dopo l'import. Però la decisione
  aperta in `docs/lavoro/DA-FARE.md` («tenerli o no») e la voce §3.4 («pace drop dal file .FIT»)
  partono dal presupposto che gli originali ci siano.
- **Correzione proposta** (una delle due, da decidere): **(a)** un volume Railway su `/data/fit`,
  come dice la documentazione; **(b)** non tenere gli originali: si importa dalla memoria nella
  stessa richiesta, o si tiene il file in una colonna finché il lavoro non è chiuso. In tutti e due
  i casi un lavoro fallito per un motivo non legato al file non deve bloccare il ricaricamento, e la
  documentazione si allinea nello stesso commit. Con (b) sparisce anche il vincolo al passaggio a
  più repliche.
- **Sforzo**: (a) minimo più la documentazione; (b) medio.

### S-006 — Il tetto giornaliero a token della piattaforma è spento in produzione
**MEDIO · VERIFICATO (nomi delle variabili Railway, configurazione) · IN PARTE — le due condizioni che il registro chiedeva prima di accenderlo sono fatte: il registro non gonfia più i token (S-052) e un turno ha un tetto di completamenti (S-050). **Manca il valore** di `AI_DAILY_PLATFORM_TOKEN_CAP` su Railway, da una settimana di registro dopo il 24/09 (`OPERAZIONI.md` §8 e §6.3bis)**

- **Dove**: `app.ai.daily-platform-token-cap=${AI_DAILY_PLATFORM_TOKEN_CAP:0}`; la variabile non
  esiste sul servizio, quindi vale 0, cioè spento.
- **Scenario**: il tetto di piattaforma conta le **righe del registro** (2000 al giorno), ma una riga
  di chat può valere fino a 6 completamenti (5 giri di strumenti più la risposta) e una foto migliaia
  di token. Il tetto a chiamate limita quante volte si parla al fornitore; nessuno limita **quanto**
  gli si dice.
- **Impatto in €**: vedi «Costi» in fondo al registro. Senza S-050, il tetto a 2000 righe tiene il
  caso peggiore fra 13 e 80 $ al giorno (a seconda di quante righe sono scansioni di dieci foto).
  **Con S-050 il caso peggiore non ha tetto nostro**: 10–20 $ per turno, e il limite diventa quello
  al minuto dell'account del fornitore (216–432 $ al giorno a 2 M token al minuto).
- **Correzione proposta**: impostare `AI_DAILY_PLATFORM_TOKEN_CAP` su Railway a un valore scelto dal
  conto mensile che si accetta, **dopo** S-052 (oggi il registro gonfia i token e il tetto
  scatterebbe a caso) e con il controllo anche a metà turno (S-050).
- **Sforzo**: minimo (decisione più variabile).

### S-007 — Il tetto di piattaforma (2000 chiamate al giorno) spegne il coach per tutti già verso i 130 atleti
**MEDIO · VERIFICATO (configurazione) + PLAUSIBILE (stima d'uso) · IN PARTE — il tetto ha una variabile con nome, `AI_DAILY_PLATFORM_CALL_CAP` (predefinito 2000). **Valore impostato su Railway il 23/09: `1000`** sul servizio `Hybrx`, per una beta di al massimo dieci atleti (dieci al massimo di ogni tetto fanno circa 800 al giorno; nel caso peggiore ~30 $ al mese), in vigore dal deploy successivo; da alzare con gli atleti (`OPERAZIONI.md` §6.3bis e §8). L'avviso all'80% - un'email a noi sviluppatori, mai all'atleta - è in `docs/lavoro/DA-FARE.md` §13.8, deciso il 23/09**

- **Dove**: `application.properties:208` `app.ai.daily-platform-call-cap=2000`, scritto senza
  variabile d'ambiente con nome. Si può comunque cambiare con `APP_AI_DAILYPLATFORMCALLCAP`, per il
  binding rilassato di Spring.
- **Scenario**: un atleta con uso tipico (8 consigli, 3 domande, mezza foto, l'analisi notturna)
  scrive circa 15,5 righe al giorno. **Con circa 130 atleti attivi il tetto si esaurisce**, e da lì
  chat, foto e piani sono rifiutati per tutti fino a mezzanotte; a 1000 atleti sarebbe rifiutato
  l'87% delle richieste. È il comportamento voluto per un tetto di sicurezza, ma il numero è tarato
  su «venti atleti» (lo dice il commento). Con S-001 aperto il tetto arriva ancora prima.
- **Correzione proposta**: una variabile d'ambiente con nome (`AI_DAILY_PLATFORM_CALL_CAP`), un
  valore scelto per la base utenti al lancio, e una soglia di allarme sull'80% (c'è già il contatore
  in `AiMetrics`?). Da decidere insieme a S-006.
- **Sforzo**: minimo.

### S-008 — Il volume di PostgreSQL è da 500 MB
**MEDIO · VERIFICATO (Railway) + PLAUSIBILE (proiezione) · NON RISOLTO — azione su Railway**: ingrandire il volume del database e mettere un allarme sull'uso del disco (`OPERAZIONI.md` §6.3bis)**

- **Dove**: volume del servizio `Postgress + Timescale`, 500 MB; oggi 134 MB usati.
- **Proiezione**: in 7 giorni +1,5 MB con una manciata di atleti attivi. Assumendo ~0,75 MB per
  atleta a settimana (telemetria, sessioni, chat), 100 atleti riempiono il volume in circa 5
  settimane e 1000 in meno di una. A disco pieno PostgreSQL smette di scrivere: **l'app è giù per
  tutti**, e non fa nemmeno il login, che scrive la sessione.
- **Misurato il 24/09** (query del proprietario dalla scheda Data di Railway, e l'uso del disco da
  Railway su 7 giorni): dei 134 MB, **32 MB sono WAL** e **45 MB i quattro database** (`railway` 18,
  `postgres` 10, `template1` 10, `template0` 7); i ~57 MB restanti sono fuori dai database (non
  misurati: probabilmente i log di PostgreSQL e lo spazio del filesystem). **I dati veri dell'app
  sono ~2–3 MB** dopo circa quattro settimane di un atleta che la usa sul serio: le tabelle più grandi
  sono `ai_calls` 800 kB, `ai_memory` 512 kB, una chunk di telemetria 336 kB, `chat_messages` 264 kB,
  `workout_set_logs` 216 kB. Il disco intero cresce di ~1,4 MB a settimana. Quindi ~0,5–0,75 MB per
  atleta a settimana, in linea con la stima sotto: il volume ha ~370 MB liberi, che 10 atleti
  riempiono in anni e 100 in 5–7 settimane. **Il sbagliato era leggere i 134 MB come dati**: quasi
  tutti sono il costo fisso di un PostgreSQL con TimescaleDB e PostGIS.
- **Cosa manca per dire VERIFICATO**: la crescita per atleta misurata su più atleti. Dipende
  soprattutto dai campioni di telemetria dei file `.FIT` e di Strava, e Strava verrà tolto.
- **Correzione proposta**: portare il volume a una dimensione proporzionata al lancio (Railway lo
  permette senza fermo) e mettere un allarme sull'uso del disco. In `docs/archivio/2026-09-13-crescita-database.md` la crescita
  attesa per tabella, da confrontare.
- **Sforzo**: minimo (impostazione) più l'allarme.

### S-009 — Nell'ambiente che diventerà produzione ci sono un servizio di carico e gli account di prova
**MEDIO · VERIFICATO (Railway, solo nomi) · CORRETTO (23/09: il proprietario ha tolto `hybrx-loadtest-runner`, verificato - nell'ambiente restano `Hybrx` e il database. L'account di prova e la lista `AI_UNLIMITED_ACCOUNTS` restano come sono, per decisione del proprietario del 24/09: niente da fare)**

- **Dove**: servizio `hybrx-loadtest-runner` nello stesso ambiente (ramo
  `codex/loadtest-20260829`, regione `sfo`, ultimo deploy fallito), con variabili `TEST_EMAIL` e
  `TEST_PASSWORD`: esiste quindi un account di prova nel database che diventerà di produzione.
  `AI_UNLIMITED_ACCOUNTS` elenca 2 account (letto dal log d'avvio: *«AI daily cap disabled for 2
  configured account(s)»*).
- **Scenario**: al passaggio in produzione restano un servizio che, se ripartisse, colpirebbe l'app
  vera; un account con password nota a chi ha configurato il test; e due account esenti dal tetto
  giornaliero (non da quello di piattaforma, che resta: `AiBudgetGuard.dailyCap`).
- **Correzione proposta**: togliere il servizio di carico dall'ambiente, cancellare l'account di
  prova (e i suoi dati) e rivedere la lista degli esenti, prima del passaggio.
- **Sforzo**: minimo (operazioni da operatore).

### S-010 — Immagine TimescaleDB vecchia
**BASSO · PLAUSIBILE · IN PARTE — **procedura pronta, aggiornamento non fatto**: cambia i file sul volume del database e l'ultimo passo (`ALTER EXTENSION timescaledb UPDATE`) richiede un accesso diretto al database che questa sessione non ha. Backup, ripristino provato, tag `pg16-ts2.x` più recente, estensione aggiornata: `OPERAZIONI.md` §6.1**

- **Dove**: `ghcr.io/railwayapp-templates/timescale-postgis-ssl:pg16-ts2.13`.
- **Perché PLAUSIBILE**: TimescaleDB 2.13 è di fine 2023; non ho potuto consultare da qui l'elenco
  delle vulnerabilità note per quella versione. PostgreSQL 16 riceve correzioni minori a ogni
  trimestre, e un'etichetta ferma non le prende.
- **Correzione proposta**: aggiornare l'immagine prima del lancio, con un backup subito prima e una
  prova delle migrazioni sulla versione nuova.
- **Sforzo**: piccolo, ma con finestra di manutenzione.

### S-011 — File estranei tracciati nella radice del repository
**BASSO · VERIFICATO · CORRETTO (tolti i cinque file; `.gitignore` con `.env.*` (tranne l'esempio) e `__pycache__/`)**

- **Dove**: `index.html` (37 KB, una pagina statica di prova), `finita.png` e `icone-lettura.png`
  (schermate di banco con dati inventati, niente di personale), e un file di 1,7 KB il cui nome è un
  frammento di codice Java (`orkout.startTime().isAfter(window.end())|…`), creato per sbaglio da un
  comando di shell (commit `9665ffe`). E `tools/__pycache__/*.pyc`. Nessuno finisce nell'immagine:
  il `Dockerfile` copia solo `pom.xml` e `src`. Il `.gitignore` ignora `.env` ma non `.env.*`,
  mentre il `.dockerignore` sì.
- **Correzione proposta**: rimuoverli; `.env.*` e `__pycache__/` nel `.gitignore`.
- **Sforzo**: minimo.

### S-012 — Il tetto di 8 KB sul webhook pubblico si aggira con un percorso codificato, e il processo si spegne senza login
**ALTO · VERIFICATO (banco con filtro, controller e flag JVM veri; codice riletto) · CORRETTO (il filtro confronta il percorso decodificato (`UrlPathHelper.getPathWithinApplication`, come gli altri due filtri), quindi `/webhooks/%73trava` ha lo stesso tetto di 8 KB. Chiuso senza aspettare la rimozione di Strava (S-021), che resta la strada decisa. `TheWebhookBodyIsBoundedTest.anEncodedPathIsStillBounded`, vista fallire (200 invece di 413))**

- **Dove**: `WebhookBodyLimitFilter.java:27` confronta `PATH` con `request.getRequestURI()`, che è il
  percorso **grezzo**; il mapping del filtro (`SecurityConfig.java:464`), Spring Security e Spring MVC
  lavorano sul percorso **decodificato**.
- **Scenario**: `POST /webhooks/%73trava` arriva a `StravaWebhookController` (`permitAll`, fuori da
  CSRF), ma `shouldNotFilter` dice «non è il mio percorso»: niente controllo del `Content-Length`,
  niente rifiuto del corpo a pezzi. Jackson deserializza tutto il corpo prima del controller.
- **Visto sul banco**: `/webhooks/strava` con 20 MB → 413; `/webhooks/%73trava` con gli stessi 20 MB
  → arriva al controller. Tre richieste parallele da ~228 MB → `OutOfMemoryError` e, con
  `-XX:+ExitOnOutOfMemoryError` del `Dockerfile`, il processo termina. Ripetuto, è un fermo per tutti
  gli atleti, da chiunque, senza account.
- **Non verificato**: se il proxy di Railway normalizza `%XX` o limita il corpo prima dell'app. Se lo
  fa, lo scenario non è sfruttabile da fuori.
- **Correzione proposta**: la rimozione di Strava toglie l'endpoint. Se la rimozione non è
  imminente: niente controllo del percorso in `shouldNotFilter` (il mapping lo fa già, sul percorso
  decodificato), corpo letto con un tetto (`readNBytes(MAX+1)`, come `HealthRequestFilter`), prova
  con `%73`.
- **Sforzo**: piccolo.

### S-013 — L'id di sottoscrizione del webhook si indovina senza limiti, e con quello si falsificano eventi
**MEDIO · VERIFICATO (banco: 1.500 tentativi in 4 s, nessun 429) + PLAUSIBILE (effetto su Strava) · IN PARTE — da una sorgente sola non si indovina più: dopo 10 id sbagliati in un'ora quella sorgente riceve 429 su tutto, id giusto compreso, quindi la risposta non dice più quale fosse quello giusto (`StravaWebhookControllerTest.guessingTheSubscriptionIdStopsAnswering`, vista fallire). **Resta** l'indovinare distribuito su molti indirizzi: lo chiude la rimozione di Strava (S-021)**

- **Dove**: `StravaWebhookController.java:81`: il controllo dell'id viene prima di ogni limite; id
  sbagliato 403, id giusto 400/200.
- **Scenario**: trovato l'id, un `update` falso per un atleta collegato fa cancellare l'attività
  importata **prima** di riscaricarla (`StravaSyncService.java:205-208`); se lo scaricamento fallisce
  la cancellazione resta. Con l'id si possono anche riempire la coda e la quota Strava condivisa.
- **Correzione proposta**: la rimozione di Strava.

### S-014 — Upload `.FIT`: i file si leggono in memoria prima di controllarne la dimensione
**MEDIO · PLAUSIBILE (codice e aritmetica, non eseguito) · CORRETTO (il controller guarda la dimensione dichiarata di ogni parte prima di copiarla, e le legge una alla volta: un file oltre i 4 MiB riceve il suo rifiuto senza essere letto (`UploadService.tooLarge`). Non fatto: i limiti multipart restano globali (le foto ne hanno bisogno), e le parti grandi stanno su tmpfs, fuori dall'heap. `AnOversizedFitIsNeverReadTest`, vista fallire)**

- **Dove**: `ImportController.java:127`: `getBytes()` su ogni parte prima di `FitFileValidator`
  (tetto 4 MiB). I limiti multipart sono 25 MB per file e 64 MB per richiesta
  (`application.properties:35,40`); le parti oltre soglia finiscono in `/dev/shm`, cioè in RAM.
- **Scenario**: un atleta con un account manda 10 richieste da 64 MB insieme, entro il suo limite
  di 10 all'ora: sono ~640 MB di heap contro 512 → `OutOfMemoryError` → processo terminato.
- **Correzione proposta**: controllare `file.getSize()` e il totale della richiesta prima di leggere
  (come fa già `PhotoIntake`); abbassare i limiti multipart della sola pagina di import vicino al
  tetto vero (15 × 4 MiB); cancellare il file quando un lavoro fallisce per sempre (oggi resta, vedi
  anche S-005).
- **Sforzo**: piccolo.

### S-015 — Foto del profilo: 50 megapixel decodificati in un heap da 512 MB
**MEDIO · PLAUSIBILE (aritmetica, immagine non costruita) · CORRETTO (la decodifica è condivisa con le foto per il modello (`ImageShrink`, S-048) e legge un pixel ogni n quando l'immagine è più del doppio del necessario. Misurato: ridurre una foto da 12 MP a 256 px alloca meno di 20 MB, contro 73 MB decodificandola intera. `AProfilePhotoIsDecodedSmallTest`, vista fallire)**

- **Dove**: `ProfilePhotoService.java:67` (`MAX_DECODED_PIXELS = 50 M`), mentre si conservano 256 px.
- **Scenario**: un'immagine appena sotto il tetto sono ~200 MB decodificati (4 byte per pixel), ~400
  MB in RGBA a 16 bit per canale: due caricamenti insieme bastano per l'`OutOfMemoryError`.
- **Correzione proposta**: decodificare già ridotta (`ImageReadParam.setSourceSubsampling`) oppure
  abbassare il tetto a 12–16 MP, e un semaforo che lasci decodificare una o due immagini alla volta.
- **Sforzo**: piccolo.

### S-016 — Gli errori del client diventano 500 con una traccia ERROR, anche sul webhook pubblico
**BASSO · VERIFICATO (MockMvc sul controller e sui gestori veri; codice riletto) · CORRETTO (400 per JSON illeggibile e parametri mancanti, 415 per il formato, in tutti e due i gestori, con una riga info. `AClientMistakeIsNotOurErrorTest` sulla catena vera di Spring MVC, vista fallire (tre 500))**

- **Dove**: `GlobalApiExceptionHandler.java:53` e `GlobalMvcExceptionHandler.java:93` prendono
  `Exception.class`: JSON malformato, `Content-Type` sbagliato, parametro mancante → 500 e
  `ERROR Unhandled exception`.
- **Impatto**: chiunque può riempire i log e sporcare il tasso di 5xx che si guarda per capire se
  l'app sta bene (la tabella in cima conta anche questi).
- **Correzione proposta**: 400 con log a livello info per `HttpMessageNotReadable`,
  `HttpMediaTypeNotSupported`, `MissingServletRequestParameter`, `ServletRequestBinding`.
- **Sforzo**: piccolo.

### S-017 — `from` con `{x}` su `/appearance` dà 500
**BASSO · VERIFICATO (codice riletto) · CORRETTO (`safeReturnPath` rifiuta le graffe e torna alla home. `ABraceInTheReturnPathIsNotAnErrorTest`, vista fallire)**

- **Dove**: `AppearanceController.java:55`: `"redirect:" + safeReturnPath(from)`, e `safeReturnPath`
  (`:70-81`) accetta le graffe; `RedirectView` le prende per variabili del modello e lancia
  `IllegalArgumentException`. Solo l'atleta stesso può provocarlo (POST con CSRF).
- **Correzione proposta**: rifiutare `{` e `}` in `safeReturnPath`.
- **Sforzo**: minimo.

### S-018 — Gli accessi falliti non lasciano traccia
**BASSO · VERIFICATO (ricerca nel codice) · CORRETTO (`FailedLoginHandler`: una riga SECURITY con IP e pseudonimo salato a ogni accesso fallito, mai email o password. `AFailedLoginLeavesALineTest` legge la riga dal logger, vista fallire)**

- **Dove**: `SecurityConfig.java:240-243`: il gestore del fallimento reindirizza e basta; il log
  SECURITY registra solo quando scatta il limitatore. Un tentativo lento di indovinare la password
  di un account non lascia niente.
- **Correzione proposta**: registrare l'evento con lo pseudonimo dell'email (`pseudonym()` c'è già in
  `LoginThrottleFilter`) e l'IP.
- **Sforzo**: piccolo.

### S-019 — `spring.session.timeout=30m` non fa niente
**BASSO · VERIFICATO (nessuna dipendenza `spring-session` nel `pom.xml`) · CORRETTO (proprietà tolta: senza spring-session non la leggeva niente; i 30 minuti restano, dal predefinito di Spring Boot per `server.servlet.session.timeout`)**

- **Dove**: `application.properties:50`. Il timeout in vigore è quello di Tomcat
  (`server.servlet.session.timeout`), che per caso vale anch'esso 30 minuti: cambiare questa riga non
  cambierebbe niente.
- **Correzione proposta**: rinominare la proprietà.
- **Sforzo**: minimo.

### S-020 — Catena di fornitura della CI e delle immagini
**BASSO · VERIFICATO (lettura dei file) · CORRETTO (action di `ci.yml` fissate per commit; il job di build dell'app con sola lettura e `persist-credentials: false`, la pubblicazione in due job suoi; npm in `dependabot.yml`; `native-oauth.js` nel filtro dei percorsi; e le due immagini del `Dockerfile` fissate per impronta `@sha256`, lette da due mirror indipendenti che danno la stessa. `native-projects.test.mjs` e `TheImagesArePinnedByDigestTest`, viste fallire)**Manca il digest delle immagini del `Dockerfile`**: Docker Hub ha risposto 429 da qui, e un digest non letto sarebbe inventato**

- **Dove**: `ci.yml:33,40,55` fissa le action per etichetta (`@v4`), `mobile.yml` per SHA;
  `mobile.yml:31` dà `contents: write` a tutto il job, anche sulle pull request, mentre girano `npm` e
  `gradle` (codice di terzi): serve solo al passo di pubblicazione. Il checkout non ha
  `persist-credentials: false`, quindi quel token resta leggibile in `.git/config` per tutti i passi.
  Le immagini di base del `Dockerfile` sono fissate per etichetta, non per digest. `dependabot.yml`
  copre maven, github-actions e docker, ma **non npm**: `mobile/` non riceve proposte. Il filtro
  `paths` di `mobile.yml` non include `native-oauth.js`, quindi il suo test non gira quando cambia.
- **Scenario**: una dipendenza di build compromessa (un plugin gradle, il CLI di Capacitor) legge il
  token e fa push su `main`; con `checkSuites: false` (S-002) quel push va in produzione.
- **Correzione proposta**: SHA e digest; `contents: read` e `persist-credentials: false` sul job di
  build; il passo di pubblicazione in un job suo, l'unico con il permesso di scrittura; npm in
  `dependabot.yml`.
- **Sforzo**: piccolo.

### S-021 — La rimozione di Strava
**Voce di lavoro, non un difetto · decisa (2026-09-23) · APERTO**

- «Strava andrà tolto». Chiude S-012 e S-013, e il ritorno OAuth mobile (sotto), e con loro il
  codice più esposto dell'applicazione:
  l'unico endpoint pubblico che scrive, un poller, un client con quota condivisa, il cifrario dei
  token, quattro variabili segrete (`STRAVA_*` su Railway) e le tabelle dei collegamenti.
- **Cose da non sbagliare**, da decidere quando si fa:
  - cosa succede alle attività già importate da Strava. Sono storia dell'atleta, quindi restano,
    ma perdono la sorgente che le aggiornava;
  - la revoca dei token presso Strava prima di cancellarli;
  - la sottoscrizione al webhook da cancellare presso Strava, o continuerà a chiamare un
    endpoint che non c'è più;
  - le informative (privacy, `README.md`) che nominano Strava;
  - la migrazione che toglie le tabelle, con il perché scritto dentro.
- **E due difetti di esercizio, chiusi dalla stessa rimozione** (VERIFICATI sul banco del
  subagente): il poller (`StravaEventPoller.java:39,55`) drena fino a 360 eventi ogni 15 minuti
  contro le 100 letture che Strava concede **all'intera applicazione**, e un 429 blocca tutti gli
  atleti; `syncConnection` (`StravaSyncService.java:344`) inghiotte ogni errore, quindi l'evento si
  chiude come fatto e non riparte, e per un `update` la copia locale è già stata cancellata.
- **Il ritorno OAuth mobile, chiuso dalla stessa rimozione** (MEDIO, VERIFICATO sul codice,
  PLAUSIBILE lo sfruttamento). `StravaConnectionController.java:186-187` usa sempre lo schema
  `hybrx://`, e `native-oauth.js:12` rifiuta tutto il resto. Quindi il ritorno «verificato» con App
  Link e Universal Link, che `docs/prodotto/APP-MOBILE.md:176-178` dà per attivo, non entra mai in funzione.
  Un'app malevola che registra `hybrx://` può ricevere il `code` di Strava. Se Strava resta, la
  correzione è il ritorno https quando le variabili `MOBILE_*` sono impostate; altrimenti va corretto
  `APP-MOBILE.md`.

### S-022 — Un numero come `1e-64000000` tiene occupato un core per decine di secondi, e uno più lungo spegne il processo
**ALTO · VERIFICATO (misurato qui a scala ridotta; misurato dal subagente fino a 46 s) · CORRETTO (ogni decimale scritto da qualcuno passa da `Decimals.parse` (al più 12 cifre, virgola spostata al più di 6 posti, controllo prima di ogni conto): i dieci punti che facevano `new BigDecimal(testo)`, un convertitore unico per tutti i moduli (`LocaleConfig.addFormatters`), il peso e i km passati dal modello. `AHugeExponentCostsNothingTest` con un secondo di tempo, vista fallire (peso oltre il secondo, modulo che lasciava passare), e una guardia sul sorgente; DECISIONS 23/09 (9))**

- **Dove**: `WeightLogService.java:89` (`setScale` **prima** del controllo d'intervallo),
  `PlannedSessionService.java:1744-1745`, `DisciplineChoice.java:150-152` (massimali in `/goals` e
  `/welcome/sports`), `CoachOperations.java:913` (km passati dal modello). Stessa forma in quattro
  punti.
- **Scenario**: `POST /weight` con `weightKg=1e-64000000`. Spring lo converte in `BigDecimal`
  senza errori; `setScale(2)` deve dividere per 10^64000000 prima che il codice scopra che il peso è
  fuori intervallo.
- **Misurato**: qui `setScale(2)` costa 0,6 s con `1e-2000000`, 0,8 s con `1e-4000000` e 2,1 s
  con `1e-8000000`, e cresce più che linearmente. Il subagente, con il binding vero di Spring, ha
  misurato 18 s a `1e-32000000` e 46,5 s con 418 MB a `1e-64000000`. Con `1e-500000000`, cioè 14
  byte, la stima è di minuti: poche richieste così occupano tutti i thread portanti dei thread
  virtuali, e l'heap da 512 MB finisce (`ExitOnOutOfMemoryError`).
- **Condizione**: serve un account attivo (la registrazione nasce `PENDING` e si attiva a mano), o
  una sessione rubata. Per questo ALTO e non CRITICO.
- **Già chiuso in parte** da S-060 (2026-09-23): sui campi numerici scritti come testo e lunghi al più
  7 caratteri l'esponente non può essere grande. Restano il peso, il valore di un record e
  `CoachOperations`.
- **Correzione proposta**: un parser comune (`BoundedDecimal.parse`) che rifiuta `scale()` e
  `precision()` fuori da una soglia **prima** di qualunque aritmetica, usato nei quattro punti; una
  prova per punto con `1e-64000000` che deve rispondere in pochi millisecondi (vista fallire oggi
  per timeout).
- **Sforzo**: piccolo.

### S-023 — Il limite di tre sessioni per account non limita niente
**BASSO · VERIFICATO (banco con `SessionRegistryImpl`; codice riletto) · CORRETTO (`CurrentUserPrincipal` è uguale per id dell'atleta, e il registro delle sessioni è un bean usato da `maximumSessions(3)`: due accessi dello stesso atleta sono un principal solo. `APasswordChangeClosesTheOtherSessionsTest`, vista fallire)**

- **Dove**: `SecurityConfig.java:298` `maximumSessions(3)`; `CurrentUserPrincipal` non ridefinisce
  `equals`/`hashCode`, e il registro delle sessioni usa il principal come chiave. Ogni accesso
  costruisce un principal nuovo, quindi ogni accesso sembra un utente diverso: cinque accessi dello
  stesso account, cinque principal, nessuna sessione scaduta.
- **Perché conta**: è la base di S-024. Oggi il registro non sa trovare le sessioni di un atleta.
- **Correzione proposta**: `equals`/`hashCode` sull'id utente, e una prova che al quarto accesso la
  prima sessione scade.
- **Sforzo**: piccolo.

### S-024 — Cambiare password non chiude le altre sessioni
**MEDIO · VERIFICATO (codice: nessun `expireNow` né `getAllSessions` in `src/main`) · CORRETTO (dopo il cambio password `SessionTerminator.endOtherSessions` fa scadere le altre sessioni dell'atleta e tiene quella corrente; la cancellazione dell'account chiude tutte. L'azzeramento dei dati non tocca le credenziali e non chiude niente, di proposito. `APasswordChangeClosesTheOtherSessionsTest`, vista fallire)**

- **Dove**: `UserService.changePassword` revoca solo i dispositivi ricordati (remember-me); lo
  stesso vale per il reset e per la cancellazione dell'account, che chiude solo la sessione
  corrente.
- **Scenario**: l'atleta si accorge che qualcuno usa il suo account e cambia password. La sessione
  dell'intruso resta valida, e se viene usata almeno ogni 30 minuti non scade mai.
- **Correzione proposta**: dopo S-023, far scadere tutte le sessioni dell'atleta tranne quella
  corrente su cambio password, reset e cancellazione.
- **Sforzo**: medio.

### S-025 — Il limite sui tentativi di accesso è per IP, non per account
**MEDIO · VERIFICATO (codice) + PLAUSIBILE (le due strade che dipendono dal proxy) · CORRETTO (un terzo secchio per il solo account (20 tentativi ogni 15 minuti da qualunque indirizzo); un IPv6 conta per la sua /64; la pulizia degli header legge tutte le righe di `X-Forwarded-For` prima di prendere l'ultimo passaggio, quindi va bene comunque il proxy le scriva, e nasconde `X-Forwarded-Prefix`. Prezzo accettato: chi attacca può tenere bloccato l'accesso di un account per un quarto d'ora. `ALoginIsLimitedPerAccountTest` (catena vera), quattro prove viste fallire una per una)**

- **Dove**: `LoginThrottleFilter.java:76-77`: secchi `ip` e `ip+email`, nessuno per il solo
  account.
- **Scenario**: chi ha molti indirizzi (una botnet, o un blocco IPv6 /64 che ne contiene miliardi)
  prova 5 password al minuto **per indirizzo** contro lo stesso account, senza tetto complessivo.
  Il limitatore tiene al massimo 100.000 chiavi, quindi riempirlo di chiavi nuove può cacciare i
  contatori già presenti.
- **Da provare contro il proxy vero**: (a) `ForwardedHeaderHygieneFilter` (`:66,77`) legge la sola
  prima riga di `X-Forwarded-For`. **Sul banco** (filtro vero più `ForwardedHeaderFilter`) con una
  riga unita l'IP è quello vero, con due righe separate è quello dichiarato dal client: se il proxy
  di Railway aggiunge il suo valore come riga separata, l'IP lo decide il client (vedi anche S-055). (b) Un `X-Forwarded-Prefix` con `;` o `//` farebbe sembrare il
  percorso diverso da `/login` al filtro, ma non a Spring Security.
- **Correzione proposta**: un secchio per il solo account (per esempio 10 tentativi ogni 15 minuti,
  con attesa crescente) e uno per /64; le righe `X-Forwarded-For` unite prima di scegliere l'ultimo
  passaggio; `X-Forwarded-Prefix` e `X-Forwarded-Host` tolti, perché nessun proxy nostro li imposta.
  Va con S-018 (i fallimenti oggi non si registrano).
- **Sforzo**: medio.

### S-026 — La registrazione dice se un'email è già registrata
**BASSO · VERIFICATO (messaggi) · CORRETTO (ATakenEmailLooksLikeANewOneTest: un indirizzo gia' registrato riceve lo stesso «Account creato», lo stesso reindirizzamento e lo stesso BCrypt di uno nuovo, e non si scrive niente; la corsa fra due iscrizioni risponde uguale. `RegistrationIT` controlla anche che l'hash del proprietario non cambi. Vista fallire)**

- **Dove**: `RegistrationService.java:83`. Email già presente → «Registrazione non riuscita: i dati
  non sono validi o sono già in uso»; email libera → «Account creato», con un account `PENDING` a
  nome di chi possiede quell'indirizzo. La differenza si legge nel testo, non solo nei tempi (in più
  il ramo «libera» calcola un BCrypt, ~250 ms).
- **Perché BASSO**: 3 tentativi all'ora per IP, beta chiusa. È anche il compromesso che fanno quasi
  tutti.
- **Correzione proposta**: da decidere. La forma pulita è la conferma via email: la stessa risposta
  in tutti e due i casi, e un messaggio nella casella. Oggi non c'è l'invio di email.
- **Sforzo**: grande, se si fa bene; niente, se si accetta.

### S-027 — Le verifiche della password a sessione aperta non hanno limite
**MEDIO · VERIFICATO (nessun limitatore nei controller; BCrypt misurato ~300 ms) · CORRETTO (`PasswordAttempts`: cinque verifiche al minuto per atleta, un secchio solo per cambio password, azzeramento dei dati e cancellazione dell'account, chiesto prima di BCrypt; oltre, «Troppi tentativi, riprova fra un minuto». `ThePasswordCannotBeGuessedTest`, vista fallire)**

- **Dove**: `/profile/password` (`ProfileController.java:174`), `/profile/reset` (`:207`),
  `/privacy/delete-account` (`PrivacyController.java:43`): ognuna controlla la password corrente
  con BCrypt a costo 12 (~300 ms di CPU), senza `RateLimiter`. `LoginThrottleFilter` copre solo
  `POST /login`.
- **Scenario**: chi ha rubato una sessione indovina la password corrente e rende l'accesso
  permanente. Oppure un account attivo manda in ciclo password sbagliate: una ventina di richieste
  in parallelo tengono occupati i 6 vCPU del contenitore.
- **Correzione proposta**: 5 tentativi al minuto per atleta.
- **Sforzo**: piccolo.

### S-028 — La landing promette un limite di foto che il codice non applica
**BASSO · VERIFICATO (messaggi e configurazione) · NON CORREGGO (per ora: i piani d'abbonamento sono in costruzione, decisione del 23/09 - «i piani di abbonamento per ora non è un problema, sono in fase di costruzione». Il testo si riallinea quando i piani esistono)**

- **Dove**: `landing.plans.free.2=3 scansioni foto in tutto, come benvenuto`; il codice applica
  `daily-photo-cap=5` **al giorno**, e i due piani coincidono. È la regola «i pagamenti e gli
  abbonamenti sono segnaposto e non si presentano come funzionanti», vista dal lato dei limiti.
- **Correzione proposta**: allineare il testo alla realtà, o toglierlo finché i piani non esistono.
- **Sforzo**: minimo.

### S-029 — `flyway.repair()` a ogni avvio: una migrazione già applicata si può cambiare senza che niente lo dica
**MEDIO · VERIFICATO (codice, prova) · CORRETTO (il repair all'avvio è spento, resta solo come interruttore d'emergenza (`APP_FLYWAY_REPAIR_ON_BOOT`, DEPLOYMENT §6.3); `AppliedMigrationChecksumTest` tiene il checksum di tutte le 107 migrazioni in un registro a cui si aggiungono righe, e rifiuta anche una migrazione rinominata o tolta. `FlywayRepairsOnlyWhenAskedTest`; tutte e due viste fallire (un commento aggiunto a V1, il repair sempre acceso))**

- **Dove**: `FlywayConfig.java:29-31` esegue `repair()` e poi `migrate()` a ogni avvio. Il javadoc
  dice che `AppliedMigrationChecksumTest` impedisce di modificare una migrazione applicata, ma la
  prova fissa il checksum di **due** file (V61, V62) su 105.
- **Scenario**: qualcuno ritocca una migrazione già in produzione, anche solo un commento, o ne
  rinomina una. All'avvio `repair` riallinea il checksum, o segna la vecchia come cancellata, e il
  deploy parte. La modifica non gira mai in produzione ma gira su ogni database nuovo: la CI, un
  ambiente nuovo, un ripristino. Gli schemi divergono in silenzio. `CLAUDE.md` dice che una migrazione
  applicata è immutabile, «comments included», e oggi nessuno lo fa rispettare. Per la rinomina, il
  caso peggiore: la migrazione rinominata risulta nuova e si applica una seconda volta.
- **Correzione proposta**: togliere `repair()` dall'avvio (o metterlo dietro una variabile
  d'ambiente per l'emergenza per cui è nato), ed estendere la prova dei checksum a tutte le
  migrazioni, con un file di checksum che si aggiorna solo aggiungendo righe.
- **Sforzo**: piccolo.

### S-030 — L'APK distribuito agli atleti pilota è una build di debug
**MEDIO · VERIFICATO (workflow) · APERTO**

- **Dove**: `.github/workflows/mobile.yml:84-92` pubblica `app-debug.apk` nella release fissa
  `android-debug`. Il nome del file dice `not-for-distribution`, ma lo usano atleti veri.
- **Scenario**: con il telefono di un atleta in mano e il debug USB attivo, `adb shell run-as
  app.hybrx.mobile` legge i cookie della WebView, compreso `hybrx-remember` (30 giorni): account e
  dati sanitari. Un'app debuggable accetta anche un debugger.
- **Correzione proposta**: una build release firmata (`HYBRX_KEYSTORE_*` dai segreti di GitHub) in un
  job manuale, e smettere di pubblicare il debug.
- **Sforzo**: medio.

### S-031 — Android: niente backup su cloud, ma il trasferimento da telefono a telefono copia la sessione
**BASSO · VERIFICATO (manifest) + documentazione Android · CORRETTO (`prepare.mjs` scrive `data_extraction_rules.xml` che esclude ogni dominio da cloud e trasferimento, e lo aggancia al manifest; `native-projects.test.mjs` vista fallire sul progetto vecchio. Arriva nell'app alla prossima build)**

- **Dove**: `mobile/scripts/prepare.mjs:181` imposta `android:allowBackup="false"`, ma nessuna
  `dataExtractionRules`. Con targetSdk 36, da Android 12 in poi il trasferimento fra dispositivi
  ignora `allowBackup` e copia i dati dell'app, cookie remember-me compreso.
  `mobile/tests/native-projects.test.mjs:33` promette «cannot back up the session».
- **Correzione proposta**: `android:dataExtractionRules` che esclude tutto, da cloud e da
  trasferimento.
- **Sforzo**: piccolo.

### S-032 — L'informativa e la richiesta d'accesso iOS non dicono quello che l'app legge
**BASSO · VERIFICATO · CORRETTO (informativa IT/EN a «fino a 500», versione 1.7; la richiesta d'accesso iOS nomina il sonno. `ThePolicySaysWhatThePhoneReadsTest` prende il tetto dal plugin, vista fallire)**

- **Dove**: `legal/privacy-policy-it.html:133` (e `-en.html:117`) promette «fino a 100 riepiloghi
  allenamento»; il codice ne legge fino a 500 (`HybrxHealthPlugin.kt:34` `MAX_WORKOUTS = 500`, lo
  Swift `limit: 501`, `health-sync.js` che manda a blocchi da 100). La stringa
  `NSHealthShareUsageDescription` (`prepare.mjs:190`) nomina passi e allenamenti e **non il sonno**,
  che invece si legge. La revisione dell'App Store può fermarsi su questo, e l'informativa è un
  impegno preso con l'atleta.
- **Correzione proposta**: allineare i testi al codice, o il codice ai testi.
- **Sforzo**: minimo.

### S-033 — Nell'app i link `mailto:` non fanno niente, e sono il canale per esercitare i diritti GDPR
**BASSO · VERIFICATO (codice nativo) · CORRETTO (`mailto:` apre l'app della posta su Android (`ACTION_SENDTO`) e iOS, solo da una pagina nostra. `security-boundary.test.mjs`, vista fallire; compila nella CI dell'app)**

- **Dove**: `HybrxHealthPlugin.kt:80-88` (`shouldOverrideLoad`) apre fuori solo `https` e blocca il
  resto; lo Swift fa lo stesso. I `mailto:` dell'informativa, dei termini e del piè di pagina
  (`layout.html`) vengono ingoiati senza messaggio.
- **Correzione proposta**: aprire `mailto:` con `Intent.ACTION_SENDTO` e `UIApplication.open`.
- **Sforzo**: piccolo.

### S-034 — Diritto di accesso e portabilità senza strumento; il consenso non dice a quale testo
**MEDIO · VERIFICATO · APERTO**

- **Dove**: l'export sincrono è stato tolto (`OPERAZIONI.md:39-53`: «gestiti operativamente tramite
  il canale di contatto»), ma nel repository non c'è né uno script né una procedura per farlo.
  Il javadoc di `PrivacyPolicyController.java:21` parla ancora di un export. `users.health_consent_at`
  registra **quando**, non **a quale versione** dell'informativa. L'informativa promette di
  richiedere il consenso quando il testo cambia, e oggi non c'è modo di sapere chi ha accettato
  cosa.
- **Perché MEDIO**: i dati sono sanitari (art. 9), il consenso va dimostrato (art. 7.1) e una
  richiesta di accesso ha un mese di tempo (art. 12.3). Il giorno in cui arriva, oggi si scrivono
  query a mano su trenta tabelle.
- **Correzione proposta**: uno script SQL di export per `user_id`, provato con una IT, e una colonna
  con la versione del consenso accettato.
- **Sforzo**: medio.

### S-035 — Capacitor espone a qualunque script della pagina un'interfaccia che scrive cookie, anche `HttpOnly`
**BASSO · VERIFICATO (sorgente di Capacitor 8.5.2 in `mobile/node_modules`) · CORRETTO (`prepare.mjs` scrive una `MainActivity` che toglie `CapacitorCookiesAndroidInterface` prima del primo caricamento. `native-projects.test.mjs` vista fallire sul progetto vecchio; compila nella CI dell'app, arriva alla prossima build)**

- **Dove**: `CapacitorCookies.java:23` registra `CapacitorCookiesAndroidInterface` con
  `addJavascriptInterface`, e `setCookie` (`:42`) è raggiungibile anche con il plugin disattivato.
- **Perché BASSO**: oggi è coperto dalla CSP (`default-src 'self'`, niente frame esterni) e dalla
  navigazione limitata all'origine. Ma un XSS sull'origine diventerebbe una fissazione di sessione:
  i dati sanitari del telefono finirebbero nell'account di chi attacca.
- **Correzione proposta**: `removeJavascriptInterface` in `MainActivity`, applicato da
  `prepare.mjs`.
- **Sforzo**: piccolo.

### S-036 — Variabili d'ambiente lette dal codice e non documentate
**BASSO · VERIFICATO · CORRETTO (tutte le variabili lette sono in `.env.example` e in `OPERAZIONI.md` §6.3; «two replicas» corretto in una, con il perché. `EveryVariableIsDocumentedTest`, vista fallire)**

- Assenti da `OPERAZIONI.md`: `AI_DAILY_PHOTO_CAP`, `APP_AI_CHAT_MODEL`, `APP_AI_INSIGHT_CRON`,
  `APP_SLOW_REQUEST_MS`, `STRAVA_BASE_URL`, `RAILWAY_DEPLOYMENT_DRAINING_SECONDS` (S-004). Assenti da
  `.env.example`: 26, fra cui `HEALTH_SYNC_ENABLED`, `MOBILE_*`, `COOKIE_SECURE`, `UPLOAD_TMP_DIR`,
  `APP_STORAGE_PATH`, `REMEMBER_ME_DAYS`. Tre di quelle impostate su Railway sono fra le non
  documentate.
- `OPERAZIONI.md:582` stima i costi con «two replicas»; il servizio ne ha una. Con due repliche
  tutti i limiti in memoria (il limitatore, i posti di concorrenza, il lock per atleta dei tetti AI)
  raddoppierebbero, e i file `.FIT` (S-005) finirebbero su due dischi: non è una frase innocua.
- **Correzione proposta**: completare le due liste; una prova che confronta le `${VAR}` di
  `application.properties` con `.env.example`.
- **Sforzo**: piccolo.

### S-037 — Cambiare i bersagli settimanali a metà settimana manda la home in 500 fino al lunedì
**CRITICO · VERIFICATO (banco con `PgResultSet` e `JdbcTemplate` veri; catena di codice riletta) · CORRETTO (`findForWeek` prende il livello con un `LEFT JOIN user_disciplines`; `SharedMappersReadWhatTheQuerySelectsTest` rifiuta ogni mapper condiviso che legge una colonna non selezionata, vista fallire sulle cinque colonne; `TheFrozenWeekKeepsTheLevelIT` esegue la query su PostgreSQL; DECISIONS 23/09 (9))**

- **Dove**: `UserDisciplineRepository.java:204-212` (`findForWeek`) seleziona `discipline,
  weekly_km, weekly_sessions, NULL AS same_day_as`; il `map` condiviso (`:214-227`) legge anche
  `years_training`, `pace_1k_s_km`, `pace_5k_s_km`, `best_squat_kg`, `best_bench_kg`. Il livello
  dichiarato è arrivato con `5655c93` (2026-09-22, V96), che ha allungato il `map` e non questa
  query.
- **Scenario**: l'atleta cambia sedute o km settimanali di una disciplina, da martedì in poi →
  `replaceAll` → `freezeThisWeek` scrive `week_targets` per la settimana in corso → da quel momento
  ogni `findForWeek` lancia `PSQLException: The column name years_training was not found in this
  ResultSet`. `DashboardService.plannedWeek` (`:320`) e `NextWorkoutService.forAthlete` (`:92`, via
  `UserService.disciplinesForWeek`) non la catturano: **la home va in 500 a ogni apertura fino al
  lunedì dopo**, quando la settimana nuova non ha più righe congelate. Cadono con lei i riquadri del
  coach e la proposta della settimana.
- **Perché nessuna prova l'ha visto**: `MappedColumnsExistTest` confronta un mapper con la sua
  query, non un mapper condiviso da due query diverse; nessuna IT esegue `findForWeek`.
- **Correzione proposta**: il livello è dell'atleta, non della settimana: `LEFT JOIN
  user_disciplines` per le cinque colonne. Attenzione: `NULL AS years_training` **non** basta, il
  driver rifiuta `Integer` da `text` anche sul NULL; servono i cast (`NULL::smallint`,
  `NULL::numeric`). IT di regressione: `replaceAll` con un cambio, poi `findForWeek`, su PostgreSQL
  vero.
- **Mitigazione da operatore**, se servisse prima della correzione: cancellare le righe di
  `week_targets` della settimana in corso restituisce la home, e toglie solo la non-retroattività
  di questa settimana.
- **Sforzo**: piccolo.

### S-038 — Una chiamata HTTP di embedding dentro una transazione del database
**MEDIO · VERIFICATO (codice) + PLAUSIBILE (esaurimento del pool) · CORRETTO (la nota di una gara segnata e di una seduta spiegata si scrive dopo il commit e su un altro thread (`MemoryService.rememberAfterCommit` → evento `NoteToRemember`, `@Async @TransactionalEventListener`): la chiamata di embedding non tiene più una connessione del pool, e un inserimento fallito non fa saltare la gara. `ANoteIsWrittenAfterTheCommitTest`, vista fallire)**

- **Dove**: `AthleteEventService.add` / `markOnce` / `change` (`@Transactional`) → `remember`
  (`:227-237`) → `MemoryService.rememberIfNew` → `model.embed(...)` (`:237`); lo stesso da
  `PlannedSessionService.explainSkip` e da `CoachOperations.confirmPendingChange`.
- **Scenario**: il fornitore di embedding rallenta (timeout di lettura 60 s). Ogni richiesta che
  segna una gara o spiega una seduta saltata tiene una connessione del pool (10, attesa massima 3 s,
  `application.properties:16-17`) per tutta la chiamata: dieci così e ogni altra pagina fallisce in
  3 s. In più, un errore dell'`INSERT` in `ai_memory`, catturato in `rememberIfNew`, lascia la
  transazione esterna abortita e fa saltare il salvataggio dell'evento.
- **Correzione proposta**: la nota si scrive dopo il commit (`@TransactionalEventListener(AFTER_COMMIT)`
  o `@Async`), come fa già `NutritionService.correct`.
- **Sforzo**: piccolo/medio.

### S-039 — Il tetto di 500 sedute per atleta cancella la storia, e con lei i record
**MEDIO · VERIFICATO (codice e aritmetica) · CORRETTO (tolto il tetto di 500 sedute e la cancellazione della più vecchia: il ciclo di «Esegui» contro cui era nato lo ferma già la regola di una seduta in corso alla volta. Una seduta resta finché resta l'account, e con lei i record. `WorkoutSessionServiceTest.nothingIsDeletedToMakeRoom`, vista fallire)**

- **Dove**: `WorkoutSessionService.java:73` (`MAX_SESSIONS_PER_USER = 500`) e `makeRoom`
  (`:254-265`), chiamato a ogni `start`.
- **Scenario**: 4,5 sedute a settimana sono 500 in circa 2 anni e un mese. Da lì ogni seduta nuova
  cancella la più vecchia, con serie, note e la riga in `activities`, e senza dirlo. I massimali di
  palestra (`GymRecordRepository.bestLifts`) e i trend di carico si calcolano da quelle righe, quindi
  **un record può sparire**. È in contrasto con la regola di `CLAUDE.md`: «è la storia dell'atleta,
  e resta finché resta l'account». La decisione è in `DECISIONI.md`, ma è precedente ai record
  (V101-V102), che adesso ci si appoggiano.
- **Correzione proposta**: il tetto serve contro un ciclo di «Esegui», non contro chi si allena da
  anni. Quindi un limite di frequenza su `start` (un ciclo lo ferma quello) e un tetto di decenni,
  oppure rifiutare invece di cancellare, come `HealthWorkoutService.MAX_STORED_PER_PROVIDER`.
- **Sforzo**: piccolo.

### S-040 — La ricerca delle note simili usa un indice HNSW globale e filtra l'atleta dopo
**MEDIO · PLAUSIBILE (dipende dal piano scelto) · CORRETTO (l'indice HNSW globale è tolto (V108, con `lock_timeout`): la ricerca parte dall'indice per atleta e calcola la distanza esatta sulle sue note, al massimo 500. `SchemaMigrationIT.aiMemoryIsSearchedPerAthlete` (gira in CI con PostgreSQL vero))**

- **Dove**: `AiMemoryRepository.java:60` (`findSimilar`), indice `idx_ai_memory_embedding` (V1).
  Serve sia il richiamo delle note nel prompt sia il controllo dei doppioni in `rememberIfNew`.
- **Scenario**: se il pianificatore usa l'HNSW, prende circa `ef_search = 40` vicini **di tutti gli
  atleti** e poi scarta quelli degli altri. Il coach riceve meno note del dovuto, o nessuna, e i
  doppioni passano. Il rischio è più alto adesso, con pochi atleti.
- **La prova che lo vede**: una IT con 20 atleti da 200 note, 5 note dell'atleta A vicine al vettore
  `q`, `ANALYZE`; `findSimilar(A, q, …)` deve dare lo stesso risultato che con
  `enable_indexscan = off`.
- **Correzione proposta**: togliere l'indice HNSW. Per atleta ci sono al massimo qualche centinaio
  di righe, e una scansione esatta sull'indice per `user_id` è esatta ed economica (e si risparmia
  il costo dell'indice a ogni scrittura).
- **Sforzo**: piccolo.

### S-041 — Le migrazioni su tabelle vive prendono i lock senza `lock_timeout`
**MEDIO · PLAUSIBILE · CORRETTO (da V108 ogni migrazione comincia con `SET LOCAL lock_timeout = '5s'` (`EveryNewMigrationSetsALockTimeoutTest`, vista fallire su una migrazione di prova senza); la regola è in DEPLOYMENT e in CLAUDE.md. Le migrazioni fino a V107 sono applicate e immutabili: il rischio che descrivono resta per quelle, ma sono già passate)**

- **Dove**: V104 (41 tabelle in una transazione sola) e ogni migrazione futura della stessa forma.
- **Scenario**: durante il deploy il contenitore vecchio serve ancora. La migrazione prende
  `activities` in esclusiva e aspetta `users`; una richiesta della home tiene `users` e aspetta
  `activities`: deadlock. PostgreSQL ne abortisce una. Se abortisce la migrazione, l'avvio fallisce,
  e senza healthcheck (S-004) il sito è giù.
- **Correzione proposta**: `SET LOCAL lock_timeout = '5s'` in testa alle migrazioni che toccano
  tabelle vive, una tabella per migrazione quando si può, e la regola in `OPERAZIONI.md`.
- **Sforzo**: piccolo.

### S-042 — Una resa della home costa 60-90 query
**MEDIO · VERIFICATO (conteggio statico sul bytecode) + PLAUSIBILE (numero a runtime) · IN PARTE — il fuso, la lettura più ripetuta (una ventina per resa della home), si legge una volta al minuto per atleta (`AthleteClock`, cache limitata a 10.000 voci e 1 minuto, dimenticata quando il browser riporta un fuso nuovo; `TheZoneIsReadOncePerMinuteTest`, vista fallire: 20 letture invece di una). **Resta**: il profilo riletto da più servizi e una transazione per servizio; e il conteggio a runtime con un proxy sul `DataSource`, che richiede PostgreSQL e non è stato fatto**

- **Dove**: `DashboardController.dashboard` e i servizi che chiama: 51 punti distinti che toccano un
  repository, 33 metodi `@Transactional` attraversati (una transazione ciascuno), 28 chiamate che
  rileggono `users` per chiave (`AthleteClock.zoneOf/today/now`, `UserService.getProfile`,
  `getMacroTargets`). Più una query per ogni allenamento non valutato e per ogni seduta fatta
  nell'app, entro i due giorni mostrati.
- **Impatto**: a mille atleti è il costo della pagina più aperta. Non è un difetto oggi, ma è il
  carico del lancio.
- **La prova che lo misura**: un proxy di test sul `DataSource` che conta le `prepareStatement` su
  due `GET /dashboard`, con la soglia fissata dopo la prima misura. **Scritta il 23/09**
  (`TheHomeCountsItsQueriesIT`): **misurato in CI, 64 query alla prima apertura e 53 alle
  successive**, con cinque allenamenti recenti - la stima di 60-90 era pessimista. Soglia a 60.
- **Correzione proposta**: un solo `AthleteNow` e un solo profilo per richiesta, passati ai servizi.
  È la regola di `CLAUDE.md` per i prompt, estesa alla pagina.
- **Sforzo**: medio.

### S-043 — Query che leggono tutta la storia dell'atleta a ogni ricalcolo
**BASSO · VERIFICATO (SQL) + PLAUSIBILE (costo) · CORRETTO (limite inferiore su `start_time` nei due grafici settimanali; il lavoro notturno con `EXISTS` per atleta. `TheHistoryIsReadWithABoundIT` su PostgreSQL vero, in CI (non vista fallire in locale: qui non c'è Docker))**

- **Dove**: i grafici settimanali (`ActivityQueryRepository.java:299` e `:354`) legano le attività
  alla settimana con `date_trunc('week', a.start_time AT TIME ZONE ?) = w.week_local`, che non usa
  nessun indice: ogni ricalcolo del riepilogo legge due volte tutte le attività dell'atleta. Stessa
  famiglia, senza cache: `personalBests` (a ogni pagina di storico), `distanceProgress`, `records`.
  Il lavoro notturno `UserActivitySummaryRepository.findEngagedSince` (`:51`) scandisce quattro
  tabelle di tutti gli atleti, perché nessun indice comincia dalla data.
- **Correzione proposta**: un limite inferiore su `start_time` nella giunzione; `EXISTS` per atleta
  nel lavoro notturno.
- **Sforzo**: piccolo.

### S-044 — Il purge del registro delle chiamate al modello si ferma a 20.000 righe per notte
**BASSO · VERIFICATO (costanti) · CORRETTO (fette finché tornano piene, dentro a `PURGE_BUDGET` (2 minuti) e sotto `MAX_PURGE_PASSES`; un warn se resta arretrato. `AiLedgerPurgeTest.aBacklogBeyondTheOldCeilingIsCleared`, vista fallire)**

- **Dove**: `NightlyJobs.java:84-88`: 4 passate da 5.000. A 15-30 righe per atleta al giorno il
  pareggio è fra 700 e 1.300 atleti attivi; oltre, la conservazione «90 giorni» smette di valere e
  l'unico segnale è un log fisso «Purged 20000».
- **Correzione proposta**: fette finché la fetta torna piena, con un budget di tempo invece di un
  numero di passate.
- **Sforzo**: piccolo.

### S-045 — Le date dei record sono quelle UTC, non quelle dell'atleta
**BASSO · VERIFICATO (SQL) · CORRETTO (`records`, `distanceProgress` e `bestLifts` prendono il fuso dell'atleta (`AT TIME ZONE ?`, e `toInstant().atZone(zone)` per la progressione). `ARecordIsOnTheAthletesDayIT` su PostgreSQL vero: si salta qui, gira in CI; non vista fallire in locale. Tolta la lettura dei record da `/sessions`, che non li mostrava più)**

- **Dove**: `ActivityQueryRepository.java:535`, `GymRecordRepository.java:58,67` usano `AT TIME ZONE
  'UTC'`; `ActivityQueryRepository.java:648-652` usa il fuso della JVM. Il javadoc di
  `HistoryAndRecordsService` promette «il giorno dell'atleta».
- **Scenario**: una corsa all'una di notte a Roma è un record del giorno prima. `distanceProgress`
  finisce nel prompt con il fuso dell'host.
- **Correzione proposta**: la zona dell'atleta come parametro, come fanno già le altre query.
- **Sforzo**: piccolo.

### S-046 — Ordinamenti con `LIMIT` che non decidono i pari merito
**BASSO · VERIFICATO (SQL) + PLAUSIBILE (impatto) · CORRETTO (`, id` in coda ai tre ordinamenti (`p.id` per le schede). `ATieIsBrokenTheSameWayTest`, vista fallire)**

- **Dove**: `WeekProgressRepository.java:169` (`ORDER BY last_run ASC NULLS FIRST LIMIT`: le schede
  mai usate sono tutte pari, e il suggerimento sulla home può cambiare da una resa all'altra);
  `ActivityQueryRepository.java:60` e `TrainingHistoryRepository.java:110` (`ORDER BY … DESC LIMIT/
  OFFSET` senza secondo criterio: a parità di istante una riga si ripete o salta fra due pagine).
- **Correzione proposta**: `, id` in coda (e `position` per le schede).
- **Sforzo**: minimo.

### S-047 — Tre indici doppioni, e un endpoint che accetta una mappa senza limite
**BASSO · VERIFICATO (migrazioni, codice) · CORRETTO (V109 toglie i tre indici doppi (chiavi esterne coperte da UNIQUE e chiave primaria, `EveryForeignKeyIsIndexedTest` verde); `moveAll` rifiuta oltre 50 sedute (`MOST_MOVES_AT_ONCE`). `AWeekIsMovedWithinReasonTest`, vista fallire)**

- `idx_provider_connections_owner` duplica `uq_provider_connection_owner` (V6, va via con Strava);
  `idx_athlete_results_event` è coperto da `uq_athlete_results_event` (V99);
  `idx_weight_entries_user_day` duplica la chiave primaria `(user_id, weighed_on)` (V42). Ognuno è
  una scrittura in più a ogni `INSERT`.
- `POST /planned/move` (`PlannedSessionController.moveMany`, `:370`) accetta una mappa di spostamenti
  senza un numero massimo: almeno due query per voce in una transazione sola. Il limite c'è solo
  nel numero di parametri di Tomcat.
- **Correzione proposta**: `DROP INDEX` in una migrazione; rifiutare oltre, per esempio, 50 voci.
- **Sforzo**: minimo.

### S-048 — Una richiesta legittima con sei foto fa terminare il processo per OutOfMemory
**ALTO (era CRITICO fino a `-Xmx1536m`, 23/09) · VERIFICATO (banco rieseguito qui con `OpenAiChatModel` vero e i flag JVM di produzione) · CORRETTO (ogni foto per il modello passa da `ImageShrink.forTheModel` in `PhotoIntake`: JPEG entro 2048 px (il primo passo del fornitore), decodifica con sottocampionamento. Sei foto da 12 MP escono sotto un terzo del peso. Residuo dichiarato: HEIC e WebP, che il JDK non decodifica, passano intere entro il tetto di 10 MB. `SixPhonePhotosFitTest`, vista fallire)**

- **Dove**: `PhotoIntake.java:96`, `AiPhotoRules.java:31` (10 MiB per immagine), `PhotoLimits.java:35`
  (6 immagini per richiesta), `Dockerfile` (`-Xmx512m -XX:+ExitOnOutOfMemoryError`).
- **Causa**: Spring AI 1.1.8 (`OpenAiChatModel.createRequest` → `ModelOptionsUtils.merge`) converte
  l'intera richiesta in una stringa JSON e la rilegge, base64 delle foto compreso. Ogni 10 MB di
  foto diventano circa 100 MB di heap transitorio (il profilo del subagente: 281 MB di `char[]`
  per due foto).
- **Visto**: con 150 MB di heap già occupati, che è il probabile fondo dell'app, 1, 2 e 4 foto da
  4 MB passano con un picco di 150–180 MB; **6 foto da 4 MB (normali foto di un telefono) →
  `Terminating due to java.lang.OutOfMemoryError`**. Con 6 da 10 MB muore anche a heap vuoto.
- **Scenario**: un atleta fotografa una scheda alimentare di sei pagine, che è la richiesta più
  grande che l'app accetta. Nessun attaccante. Il processo muore: tutte le sessioni, che stanno in
  memoria, sono perse, e gli import in corso finiscono `FAILED`. Railway lo fa ripartire. Si ripete
  fino a 5 volte al giorno per account (il tetto foto).
- **L'heap è salito a 1536 MB il 23/09** (vedi DECISIONS, «L'heap sale a 1536 MB»). Sei foto da
  10 MB sono ~600 MB di picco, quindi con 2 GB di heap una richiesta passa, e ne bastano tre insieme
  per lo stesso esito. Alzare l'heap la porta da «una richiesta normale» a «qualche richiesta
  contemporanea», cioè da CRITICO ad ALTO, e costa memoria in ogni picco: la causa è la copia JSON
  del base64, e la correzione qui sotto serve comunque.
- **Correzione proposta**: ridimensionare e ricomprimere ogni foto prima del modello (lato lungo
  ~1600–2000 px, JPEG ~300 KB: `ProfilePhotoService.readBounded` sa già farlo); abbassare
  `MAX_IMAGE_BYTES`; un semaforo per le richieste con foto (una o due alla volta). La prova: il banco
  qui sopra, portato in `src/test`, deve passare con sei foto da 10 MB a `-Xmx512m`.
- **Sforzo**: medio.

### S-049 — Un errore del database mentre si prenota una chiamata perde per sempre un posto di concorrenza
**ALTO · VERIFICATO (codice riletto; banco del subagente con `OneShotCoach` e `AiBudgetGuard` veri) · CORRETTO (le tre prenotazioni (`reserve`, `reservePhoto`, `reserveAdvice`) non lanciano più: con il registro giù rifiutano (`SYSTEM_BUSY`, un avviso nel log, un contatore), e ogni chiamante passa dal ramo che rilascia il posto. Una correzione per gli undici punti; `ADatabaseHiccupDoesNotLeakASlotTest`, vista fallire; DECISIONS 23/09 (9))**

- **Dove**: nove punti prendono il posto (`tryAcquireCallSlot`) e poi chiamano `reserve*` **fuori**
  dal `try/finally` che lo rilascia: `ChatService.java:374→382`, `OneShotCoach.java:127→132`,
  `GoalTextReader`, `ScheduleVisionService`, `DietVisionService`, `MealEstimateService`,
  `PhotoReadingService`, `GymPlanWriter`, `PlanProposalService`.
- **Scenario**: il pool delle connessioni si esaurisce per un attimo (attesa massima 3 s, vedi anche
  S-038) o PostgreSQL si riavvia. Ogni `reserve` che lancia un'eccezione si tiene il suo posto: dopo
  20, **ogni funzione AI risponde «occupato» a tutti** finché il processo non riparte. Nessun log lo
  dice.
- **Correzione proposta**: prenotare prima di prendere il posto, come fa già `SelfReportNotes`, o
  spostare la prenotazione dentro il `try`. Una prova con un `reserve` che lancia.
- **Sforzo**: piccolo.

### S-050 — Il tetto di 5 giri di strumenti per turno non è un tetto: un turno di chat può fare completamenti senza limite
**ALTO · VERIFICATO (il meccanismo: banco rieseguito qui, 60 completamenti in un turno) + PLAUSIBILE (che il modello vero continui) · CORRETTO (oltre il tetto il modello riceve l'avviso una volta; se chiede ancora, `BoundedToolRounds.RoundsSpent` chiude il turno: al massimo 7 completamenti. Il turno interrotto scrive i giri nel registro (`AiBudgetGuard.recordRounds`) e dice all'atleta di dividere la domanda. `BoundedToolRoundsTest.askingAfterTheNoteEndsTheTurn`, `ATurnCutShortIsStillBilledTest`, viste fallire)**

- **Dove**: `BoundedToolRounds.java:84-87` e `spentBudgetResult` (`:111-120`). Oltre il quinto giro
  risponde a ogni strumento «budget spent», ma restituisce la conversazione **senza `returnDirect`**,
  quindi il ciclo di Spring AI continua finché il modello chiede strumenti.
- **Visto**: con un fornitore finto che chiede sempre uno strumento, **60 completamenti per un
  turno**, registrati come una riga del registro.
- **Scenario**: un messaggio costruito per far richiamare strumenti al modello, o un modello
  confuso. Il limite vero diventa la finestra di contesto: circa 2000 giri e circa 136 M token, cioè
  **10–20 $ per un solo turno**. Nessun tetto lo ferma: quello a token è spento (S-006) e comunque
  si controlla solo prima del turno; quello di piattaforma conta righe, e il turno ne vale una. Venti
  turni così tengono occupati tutti i posti.
- **Correzione proposta**: oltre il tetto, `returnDirect(true)` o un'eccezione dedicata che chiude il
  turno; un tetto rigido di completamenti per turno; il tetto a token controllato anche a metà
  turno.
- **Sforzo**: piccolo.

### S-051 — La corsia dei consigli (16 al giorno) si azzera cambiando fuso orario
**MEDIO · VERIFICATO (codice riletto; banco del subagente) · CORRETTO (la corsia dei consigli conta dalla finestra dell'atleta (`AthleteClock.activeWindowStart` per il controllo, `allowanceWindowStart` per la prenotazione), non dalla mezzanotte del fuso di adesso; `POST /timezone` ha un limite di 20 all'ora. `ChangingTheZoneResetsNothingTest`, vista fallire)**

- **Dove**: `AiBudgetGuard.java:448-449` (`adviceAllowance`) e `:539-540` (`reserveAdvice`) contano
  da `clock.startOfToday(userId)`, cioè dalla mezzanotte **del fuso di adesso**, non dalla finestra
  fissata `allowanceWindowStart`. È esattamente il difetto che il commento di `dailyCap` racconta e
  corregge per la corsia delle 25, e che qui è rimasto. Anche `writesLeftToday` del riquadro guarda
  la data locale. `POST /timezone` (`TimeZoneController`) non ha limiti.
- **Scenario**: ogni ora si sceglie il fuso in cui mezzanotte è appena passata e si preme «chiedi»
  sul riquadro nutrizione: circa 384 consigli al giorno invece di 16. Sei account attivi bastano per
  esaurire il tetto di piattaforma e spegnere il coach per tutti (S-007).
- **Correzione proposta**: `allowanceWindowStart` anche qui; un limite su `/timezone`.
- **Sforzo**: piccolo.

### S-052 — Il registro gonfia i token dei turni con strumenti, fino a decine di volte
**MEDIO · VERIFICATO (banco rieseguito qui) · CORRETTO (il registro scrive la usage finale e basta, che Spring AI accumula già su tutti i giri; `BoundedToolRounds` tiene l'ultimo valore visto invece della somma, e serve solo per il turno che finisce senza risposta. Tolto il `recordSpend` a quattro argomenti. `BoundedToolRoundsTest`, vista fallire (28.000 invece di 7.000). DEPLOYMENT §8: la storia dal 20 al 23/09 sovrastima la chat)**

- **Dove**: `BoundedToolRounds.java:78-82` somma la usage di ogni giro, ma in Spring AI 1.1 la usage
  di ogni risposta è già cumulativa; `ChatService.java:405` aggiunge poi la somma alla usage finale,
  anch'essa cumulativa.
- **Visto**: 59 giri → 9,24 M token sommati, più i 347.200 della risposta finale = 9,59 M scritti
  nel registro. Con 3 giri reali, 2,4 volte il vero.
- **Impatto**: il tetto a token di piattaforma (S-006), se lo si accende, scatta a caso; e un turno
  che finisce in eccezione non registra nessun token.
- **Correzione proposta**: registrare solo la usage finale. Va fatta **prima** di accendere
  `AI_DAILY_PLATFORM_TOKEN_CAP`.
- **Sforzo**: piccolo.

### S-053 — Il self-report dimezza le domande in chat: ~12 al giorno invece di 25
**MEDIO · VERIFICATO (codice riletto; banco del subagente: 25 messaggi, 12 risposte, 25 righe) · CORRETTO (corsia sua: `reserveNoteRead` scrive `notes:`, tetto `app.ai.daily-note-read-cap` (30, `AI_DAILY_NOTE_READ_CAP`) e tetto della piattaforma sopra; le venticinque escludono `notes:%`; il posto di concorrenza si prende prima della riga. `ReadingANoteIsNotAQuestionTest`, `SelfReportNotesTest.noSlotNoRow`, viste fallire)**

- **Dove**: `ChatService.java:370` chiama `SelfReportNotes.readAndRemember` prima della propria
  prenotazione; `SelfReportNotes.java:127` prenota `"self-report"` nella corsia delle 25. Ogni
  messaggio di almeno 20 caratteri costa due righe. E `:127→136` scrive la riga **prima** di sapere
  se c'è un posto libero: senza posto, la chiamata non parte ma la riga resta.
- **Da dove viene**: l'audit di settembre (C-1) ha deciso di contare il self-report, perché era una
  chiamata che nessun tetto vedeva. Giusto il contarla; il dove si può discutere.
- **Correzione proposta**: una corsia sua (un prefisso, come foto e consigli) o un conteggio a metà;
  il posto preso prima della riga.
- **Sforzo**: piccolo.

### S-054 — Tetti AI: tre difetti minori della stessa famiglia
**BASSO · VERIFICATO (banchi del subagente; codice riletto) · CORRETTO (due su quattro, gli altri due decisi: `ReentrantLock` al posto di `synchronized` con i thread virtuali (`TheBudgetLockDoesNotPinTest`); un voto illeggibile non si richiede per un giorno (`WorkoutEffectivenessServiceTest.anUnreadableAnswerIsNotAskedAgainAtOnce`, vista fallire). Non fatti di proposito, con il perché in `DECISIONI.md`: l'atomicità del tetto di piattaforma fra atleti diversi, e i tentativi ripetuti su timeout, che restano PLAUSIBILE)**

- **`synchronized` intorno all'I/O del database con i thread virtuali di Java 21**
  (`AiBudgetGuard.java:503/518/534`): il thread portante resta bloccato (`-Djdk.tracePinnedThreads`
  → `reason:MONITOR`). Sotto carico alimenta S-049. Correzione: `ReentrantLock`.
- **Il tetto di piattaforma non è atomico fra atleti diversi** (`:307-316`, il lock è per atleta):
  con tetto 50 e 400 atleti in parallelo passano 53–77 chiamate. Qualche decina su 2000, trascurabile
  in €.
- **Tentativi ripetuti** (`max-attempts=2`) su timeout o 5xx: il fornitore può fatturare anche la
  risposta che non abbiamo ricevuto, con una riga sola nel registro. PLAUSIBILE.
- **Un voto del modello che non si interpreta non si salva** (`WorkoutEffectivenessService.grade`), e
  si richiede a ogni visita fino al tetto dei consigli: la forma di S-001 in piccolo. PLAUSIBILE.

### S-055 — Il limitatore in memoria: una cache sola da 100.000 chiavi per tutti i limiti
**BASSO · VERIFICATO (banco del subagente) · CORRETTO (i limiti di un'ora o più in una cache loro, che la piena di chiavi al minuto non tocca. `AnHourlyLimitIsNotWashedOutTest`, vista fallire sulla cache unica)**

- **Dove**: `RateLimiter.java:25-28`. Il login crea la chiave per email anche quando la richiesta è
  già rifiutata (l'`&` di `LoginThrottleFilter.java:76-77`).
- **Scenario**: circa 300.000 richieste rifiutate ed economiche con chiavi nuove cacciano un secchio
  esaurito e non toccato: i limiti **orari** (foto 20/h, registrazione 3/h, check-in 12/h) tornano
  pieni. I limiti al minuto non ci guadagnano niente. Memoria stabile (~60 MB).
- **Correzione proposta**: cache separate per i limiti orari, o i limiti orari nel database (come
  `HealthRateLimiter`).
- **Sforzo**: piccolo/medio.

### S-056 — Il dettaglio di una corsa si interrompe a metà pagina, con stato 200
**ALTO · VERIFICATO (log di produzione, template attuale) · CORRETTO (il passo lo scrive `Pace.perKm`, una copia sola per le quattro che c'erano; il template non ha più l'espressione con l'apostrofo; `TheWholePageRendersTest.aRunDetailRendersToTheEnd` rende la pagina per intero, vista fallire con lo stesso errore dei log di produzione; DECISIONS 23/09 (9))**

- **Dove**: `templates/activity/detail.html:32`: `… + ''' ' + …`. Nelle espressioni di Thymeleaf
  l'apostrofo dentro un letterale si scrive `\'`, non `''`, e il parser rifiuta l'espressione.
- **Visto in produzione** (2026-09-22 19:56): `TemplateProcessingException: Could not parse as
  expression … (template: "activity/detail" - line 32, col 23)`, seguito da *«Cannot render error
  page … as the response has already been committed»*: la richiesta risulta `200`.
- **Scenario**: ogni attività con un passo, cioè ogni corsa e camminata. È la trappola scritta in
  `CLAUDE.md`: la pagina arriva troncata con stato 200, sopra alla riga del passo sembra a posto,
  sotto non c'è niente, e non arriva nemmeno lo `<script>` in fondo al layout, quindi niente sulla
  pagina funziona. Dal 22/09 il nome sulla carta dell'ultima sessione porta proprio lì (`998a7c7`).
  La riga c'è almeno dal 13/09 (il confine della storia disponibile qui).
- **Perché nessuna prova l'ha visto**: `TheWholePageRendersTest` rende le pagine, ma evidentemente
  non questa con un'attività che ha un passo.
- **Correzione proposta**: `'\' '`, o meglio il passo formattato in Java come nel resto
  dell'applicazione; una prova che rende `activity/detail` con una corsa vera.
- **Sforzo**: minimo.

### S-057 — Un rinnovo del remember-me in parallelo butta fuori l'atleta con un 500
**MEDIO · VERIFICATO (log di produzione, configurazione) + PLAUSIBILE (la causa) · CORRETTO (`GracefulRememberMeServices`: il token appena ruotato vale ancora 30 secondi per le richieste già partite; una discordanza vera fuori da quella finestra resta un furto (token cancellati) ma finisce al login invece che in un 500. E una sessione scaduta per il limite esce solo da quel dispositivo (`SecurityConfig.expiredSessionLogout`). `ARememberedDeviceSurvivesARaceTest` e `AnExpiredSessionSignsOutOneDeviceTest`, viste fallire (la prima con lo stesso `CookieTheftException` dei log di produzione))**

- **Visto in produzione** (2026-09-22 16:49): `CookieTheftException: Invalid remember-me token
  (Series/token mismatch)` arrivato fino al servlet, cioè un 500.
- **Dove**: `SecurityConfig.java:410-426`: `PersistentTokenBasedRememberMeServices` senza gestione
  del furto. Spring, quando vede una serie con un token vecchio, **cancella tutti i token
  dell'atleta** e rilancia l'eccezione.
- **Causa probabile**: non un furto, una gara. La sessione è scaduta (30 minuti), la pagina fa
  partire più richieste insieme (la home ne fa fino a cinque, una per riquadro), la prima rinnova
  il token e le altre arrivano con quello vecchio. L'atleta vede un errore e si ritrova fuori su
  **tutti** i dispositivi.
- **Correzione proposta**: tollerare per qualche secondo il token appena sostituito (la variante
  «grace period» che molte applicazioni usano), e una pagina di accesso invece del 500 quando il
  furto è vero.
- **Sforzo**: piccolo/medio.

### S-058 — Tre avvisi della home spenti per errore il 22/09
**MEDIO · VERIFICATO (codice e commit) · CORRETTO (lotto S-058, 2026-09-23: «rimettili»)**

- **Dove**: `DashboardController.gatherBanners` (`:528-547`) legge dal modello `weightReminderDue`,
  `nothingChosenYet` e `weekWrapUp`, e nessuno li imposta più: `373c280` (2026-09-22) li ha tolti
  come «sei attributi calcolati a ogni caricamento e letti da nessuno», cercandoli solo nei
  template. Li leggeva il Java.
- **Effetto**: in produzione non compaiono più il promemoria del peso, l'avviso «nessun obiettivo
  scelto» e quello di fine settimana. Nessuna prova va rossa: `WeekWrapUpTest` legge il sorgente e
  il bundle, `WeightReminderFlowTest` chiama il metodo a mano.
- **È la regola di `CLAUDE.md`** («per dire che un metodo Java è morto servono tre ricerche») vista
  dal lato degli attributi di modello: un attributo si legge anche con `getAttribute`.
- **Correzione fatta**: rimessi i tre `addAttribute`, accettando le due letture per apertura.
  `TheHomeBannersAreLitTest` esegue il controller e guarda `setupBanners`; vista fallire prima della
  correzione (3 casi su 4). In `CLAUDE.md` la regola delle tre ricerche ora nomina anche gli attributi
  di modello.
- **Sforzo**: piccolo.

### S-059 — Gli infortuni che l'atleta registra non arrivano al coach, e la documentazione dice il contrario
**ALTO · VERIFICATO (nessun chiamante di `openInjuries`; nessun prompt legge `athlete_injuries`) · CORRETTO (`OpenInjuries` in tutti e cinque i coach; DECISIONS 23/09 (2))**

- **Dove**: `HistoryAndRecordsService.openInjuries` (`:450-454`) non ha chiamanti in `src/main`.
  `CoachPrompt`, `GymCoachPrompt`, `DashboardCommentService`, `AiCoachToolCatalog` parlano di
  infortuni solo come **note di memoria**, quelle che il coach ricava dalla chat. La tabella
  `athlete_injuries`, cioè la pagina «Storico → Infortuni», non la legge nessun prompt.
- **La documentazione dice il contrario**: `CLAUDE.md` («`openInjuries` legge tutti gli infortuni
  aperti… un coach che ignora il decimo infortunio…»), `docs/prodotto/SPECIFICA.md:2085`, `docs/DECISIONI.md`. La
  prova `TheHistoriesArePagedTest.theCoachIsNotPaged` legge il sorgente, quindi è verde.
- **Scenario**: l'atleta segna «tendine d'Achille, aperto» nella pagina degli infortuni e il giorno
  dopo chiede al coach la seduta: il coach non lo sa, e può proporre ripetute in salita. Per
  un'applicazione che allena persone vere è il difetto con le conseguenze più fisiche del registro.
- **Correzione proposta**: portare gli infortuni aperti nel contesto di ogni coach, in una classe sua
  come `MarkedDates` (la regola di `CLAUDE.md` sui blocchi dei prompt), con una prova che ogni coach
  la chiami. Oppure, se non deve succedere, correggere le tre frasi. Da decidere, ma la prima sembra
  quella promessa.
- **Sforzo**: piccolo/medio.

### S-060 — Limiti dei campi di testo scritti due volte, e cinque campi senza limite sul server
**MEDIO · VERIFICATO (prove a runtime viste fallire sul codice di prima) · CORRETTO (lotto «limiti speculari», 2026-09-23)**

- **Chiesto**: *«metti dei limiti a tutte le input di testo»*, *«tutti i controlli devono essere
  speculari sia be che fe»*.
- **Cosa c'era**: 77 campi di testo, 15 senza `maxlength` (accesso, registrazione, profilo, tre
  dell'iscrizione). I limiti del server erano scritti a mano, separati da quelli della pagina. Non
  c'era nessun limite sul server per il nome e la nota di un infortunio (`VARCHAR(120)`,
  `VARCHAR(1000)`), per il nome e la nota di un record (`VARCHAR(120)`, `VARCHAR(500)`) e per la nota
  del feedback sul programma (`VARCHAR(600)`): una richiesta scritta a mano faceva un 500, come
  S-001. La domanda veloce sotto ai riquadri si fermava a 500 nella pagina e a 2000 sul server.
- **Correzione fatta**: `TextLimits` è l'unica fonte. Ogni campo di testo la legge con `th:maxlength`
  e il server applica la stessa costante; i cinque campi scoperti sono tagliati alle loro colonne.
  I numeri scritti come testo (distanza di un risultato, km di base, massimali dell'iscrizione, km e
  minuti di una seduta) si rifiutano se sono più lunghi della casella. Le prove:
  `EveryTextFieldIsBoundOnBothSidesTest`, `TheServerStopsWhereThePageStopsTest`, `PaceIsTwoBoxesTest`.
- **Effetto su S-022**: sui campi numerici corti (6–7 caratteri) il limite di lunghezza chiude anche
  la forma `1e-9999…`. S-022 resta aperto per il peso (`type="number"`, legato a `BigDecimal`), per il
  valore di un record (12 caratteri bastano per `1e-999999999`) e per il numero passato dal modello in
  `CoachOperations`.
- **Fuori da questo giro**: i campi `type="number"` (il browser ignora il loro `maxlength`, il server
  li lega a tipi numerici con `@Min`/`@Max`) e gli altri controlli speculari (obbligatorietà,
  formato).

### S-061 — Il filtro della chat rifiuta domande da allenatore: «Mi fa male il ginocchio», «Come faccio a dimagrire?»
**ALTO · VERIFICATO (rieseguito qui sulla classe vera) · CORRETTO (filtro a lista nera, perimetro nel prompt; vedi DECISIONS 23/09)**

- **Dove**: `CoachTopicPolicy.allows` (`:160-169`), applicato da `ChatService.java:315` prima del
  modello. È una lista di parole ammesse, e passa solo ciò che ne contiene una; l'eccezione vale per
  la risposta a una domanda del coach, non per il primo messaggio.
- **Visto qui**: rifiutate «Mi fa male il ginocchio», «Ho mal di schiena», «Sono stanco, cosa
  faccio?», «Come faccio a dimagrire?», «Voglio perdere 3 chili», «Quanto devo mangiare stasera?»,
  «Ho dormito male stanotte», «E domani cosa faccio?». Passano «Che allenamento faccio oggi?» e
  «Quanti km devo correre domenica?». Sul banco del subagente sono passate 5 domande realistiche su 20.
- **Impatto**: il coach risponde «non sono un motore di ricerca» proprio alle domande più frequenti,
  e su dolore e infortuni, dove un consiglio (vedere un medico, cosa evitare) conta di più.
- **Correzione proposta**: da decidere. Nel codice tenere solo i divieti espliciti (la lista nera) e
  lasciare il perimetro al prompt di `SecureCoachPrompt`; oppure allargare molto il vocabolario e
  tenere conto della conversazione. In tutti e due i casi un corpus di domande vere come prova.
- **Sforzo**: medio.

### S-062 — Nelle settimane dopo la fine del mese spostare una seduta è rifiutato, con un messaggio falso
**ALTO · VERIFICATO (E2E del subagente; codice riletto) · CORRETTO (il limite dello spostamento è la domenica dell'ultima settimana che l'agenda fa sfogliare (`lastMovableDay`, la stessa costante `FURTHEST_WEEK`), e il messaggio dice il limite vero; `AMoveReachesEveryShownWeekTest`, vista fallire sul caso del 23/09; DECISIONS 23/09 (9))**

- **Dove**: `PlannedSessionService.moveTo` (`:942-946`) rifiuta i giorni dopo
  `lastDayOnTheCalendar(today)` (`:701`), cioè la domenica dopo la fine del mese corrente. Da
  `812f7ba` l'agenda si sfoglia fino a 12 settimane e più, con trascinamento e «Salva» in ognuna.
- **Scenario**: il 23/09, su `/planned?settimana=3`, si trascina una seduta e si salva: «Puoi
  spostare una seduta solo nei sette giorni mostrati», il giorno era fra quelli mostrati, niente
  cambia. A fine mese succede già dalla settimana dopo.
- **Correzione proposta**: la stessa finestra che la pagina disegna; un messaggio vero.
- **Sforzo**: piccolo.

### S-063 — Ogni azione sull'agenda riporta alla settimana corrente
**MEDIO · VERIFICATO dal subagente (E2E), non riletto qui · CORRETTO (la pagina ricorda nella sessione la settimana e il mese che mostrava (valori scelti e limitati dal server, non dal modulo), e ogni ritorno all'agenda ci riporta (`PlannedSessionController.agendaWhereItWas`); lo scroll lo rimette già `app.js`, che guarda solo il percorso. `TheAgendaComesBackToTheSameWeekTest`, vista fallire)**

- `PlannedSessionController` (`answer()` `:605`, `move` `:489`, `moveMany` `:516-520`): i moduli non
  portano `settimana`/`mese`, e dopo eliminare, saltare o spostare si atterra su «questa settimana»
  con lo scroll di prima: sembra che il gesto non sia servito. Correzione: i due parametri nei moduli
  e nel redirect, validati.

### S-064 — Il calendario del mese non mostra le gare oltre [-60, +180] giorni
**MEDIO · VERIFICATO (codice riletto; E2E del subagente) · CORRETTO (la pagina legge le date segnate dell'intervallo che mostra, settimana e mese insieme, con una query sola (`AthleteEventService.between`); la finestra della home resta alla home. `TheMonthShowsEveryMarkedDateTest`, vista fallire)**

- `PlannedSessionController:97` usa `events.forTheDashboard()`, la finestra della home, per un mese
  che si sfoglia di ±12. È la trappola di `CLAUDE.md` «una query della home non risponde alla domanda
  di uno storico». Correzione: le date segnate dell'intervallo della griglia.

### S-065 — Salute: un allenamento con una distanza minima fa fallire tutto il lotto, a ogni sincronizzazione
**MEDIO (solo con `HEALTH_SYNC_ENABLED=true`) · VERIFICATO (E2E del subagente; colonna riletta) · CORRETTO (una porta sola per le sei sorgenti: il costruttore di `NewActivity` rende vuoto un passo più lento di un'ora al km (`Pace.storable`) e un dislivello negativo o oltre 20.000 m; niente più overflow sulla colonna, quindi il lotto del telefono si salva. `HealthWorkoutServiceTest.aDistanceByAccidentIsNotAPace`, vista fallire)**

- `HealthWorkoutService.normalize:141` calcola il passo `durata / km` senza limite, e
  `avg_pace_s_km` è `NUMERIC(6,1)`: uno yoga di 30 minuti con 10 m dà *numeric field overflow* → 500,
  e il resto del lotto non si salva. Il telefono rimanda la stessa finestra, quindi la
  sincronizzazione resta bloccata. Correzione: passo nullo sopra un tetto, dislivello nel suo
  intervallo.

### S-066 — La carta palestra perde il quarto riquadro quando il voto non arriva
**BASSO · VERIFICATO dal subagente (E2E) · CORRETTO (la risposta alla POST del voto, quando il coach non risponde, tiene il riquadro e dice «Non disponibile ora» (`ratingAsked`). `TheGymCardAlwaysHasFourTilesTest.aGradeThatDoesNotComeKeepsItsSquare`, vista fallire)**

- `WorkoutEffectivenessController:39-49` e `fragments/effectiveness.html:28-58`: con il voto nullo il
  frammento non rende niente, e lo scambio toglie il riquadro. Contro la regola «sempre quattro».

### S-067 — Date in inglese nell'interfaccia italiana
**BASSO · VERIFICATO (codice riletto) · CORRETTO (`AthleteTimeFormat` prende il locale della richiesta (`ThemeAdvice`, `LocaleContextHolder`): mesi e giorni nella lingua della pagina, i pattern numerici invariati. `AthleteTimeFormatTest.namesAreInTheAthletesLanguage`, vista fallire)**

- `AthleteTimeFormat.format` usa `Locale.ROOT` (`:49`), e il suo javadoc dice che nessuno passa
  lettere; `last-session.html:217` passa `'d MMM'` («23 Sep» sulla home) e `running-workout.html:60`
  `'EEE dd/MM HH:mm'`. Correzione: il formato nella lingua dell'atleta, e una prova che rifiuti
  lettere nei pattern di `format`.

### S-068 — Una seduta inserita a mano risulta «misurata»
**BASSO · VERIFICATO dal subagente (codice) · CORRETTO (`isMeasured` esclude anche MANUAL, le cui calorie sono una stima nostra. `DailyEnergyServiceTest.aHandWrittenWorkoutIsNeverMeasured`, vista fallire)**

- `ActivityQueryRepository.TrainedEnergy.isMeasured:208-209` esclude `IN_APP` ma non `MANUAL`, che
  salva una stima (`ManualActivityService:148-152`): sparisce l'etichetta «Stima».

### S-069 — «1 esercizi · 3 serie»
**BASSO · VERIFICATO · CORRETTO (`plan.exerciseSets`, e le due sorelle `plan.exerciseCount` e `history.count`, con `choice` e un ramo per lo zero, in tutte e due le lingue. `WeekVerdictWordingTest.theExercisesAgree`, vista fallire)**

- `plan.exerciseSets={0} esercizi · {1} serie` (`messages_it.properties:660`) senza `choice`.

### S-070 — Le calorie che arrivano dal telefono sono già attive, e il server le tratta come totali
**ALTO · VERIFICATO (Android: codice del plugin; server riletto) + PLAUSIBILE (iOS) · CORRETTO (all'arrivo dal telefono le calorie attive diventano totali (`HealthWorkoutService.totalKcal` → `RestingMetabolism.totalKcal`, sulla durata intera). Residuo dichiarato: le righe già salvate dal telefono restano attive, ricalcolarle è una decisione aperta. `HealthWorkoutServiceTest.thePhonesActiveCaloriesAreStoredAsTotal`, vista fallire (620 invece di 708))**

- **Dove**: il plugin Android legge `ActiveCaloriesBurnedRecord` (`HybrxHealthPlugin.kt:486`), iOS
  `totalEnergyBurned` di un `HKWorkout` (`.swift:434`, che per Apple è energia attiva); il server le
  salva come arrivano, e da `819a25c` le calorie salvate sono **totali**: `DailyEnergyService`
  toglie il riposo (`RestingMetabolism.activeKcal`).
- **Scenario** (banco del subagente): 700 kcal attive in 60 minuti → il monitor ne conta 612; 300 in
  90 minuti di palestra → 167; 150 in un'ora di camminata → 62. La carta scrive «Calorie totali 700»
  invece di ~789.
- **Correzione proposta**: all'arrivo, per le sorgenti del telefono, `RestingMetabolism.totalKcal
  (attive, durata)`; e una decisione sulle righe già salvate.
- **Sforzo**: piccolo (medio con il ricalcolo).

### S-071 — Nessun file `.FIT` diventa «palestra»: la forza è salvata come TRAINING
**ALTO · VERIFICATO (codice riletto; banco del subagente con l'SDK FIT) · CORRETTO (il parser legge il sottosport: `TRAINING` + `STRENGTH_TRAINING` è palestra. Residuo dichiarato: le righe già importate si correggono solo rileggendo i file (vedi S-005). `AGymWatchFileIsGymTest` (file scritto con l'SDK FIT), vista fallire)**

- `GarminFitParser.java:115` mappa solo `session.getSport()`; la palestra Garmin è `sport=TRAINING`,
  `sub_sport=STRENGTH_TRAINING`, e il sottosport non si legge. Le sedute di pesi da orologio non
  contano come palestra nella settimana, non chiudono le sedute pianificate e non si fondono con
  quella fatta nell'app: il monitor conta due volte. Correzione: leggere il sottosport. Le righe già
  salvate non si recuperano senza gli originali (S-005).

### S-072 — Una seduta chiusa nell'app dopo che l'orologio l'ha già sincronizzata diventa un doppione
**MEDIO · VERIFICATO dal subagente (percorso letto) · CORRETTO (`InAppWorkoutHistory.record` passa da `ActivityService.createWithResult`, cioè dalla fusione dei doppioni come ogni altra sorgente; e nella fusione le calorie stimate dell'app non sovrascrivono quelle misurate dall'orologio. `DuplicateWorkoutMergeTest.anInAppSessionJoinsTheWatchRow` vista fallire (320 invece di 455); `InAppWorkoutHistoryTest` riscritta sulla porta comune)**

- `InAppWorkoutHistory.java:55-86` salva senza passare da `DuplicateWorkoutMerge`. Doppio storico,
  doppie calorie, doppia fatica nella prontezza.

### S-073 — Il METCON del programma non si chiude mai con una seduta dell'app o del telefono
**MEDIO · VERIFICATO dal subagente (percorso letto) · CORRETTO (`SportType.closes()`: un allenamento di forza chiude anche una seduta TRAINING, cioè il METCON, sempre dopo la disciplina esatta; una regola sola per l'arrivo dell'allenamento, la seduta scritta dopo e la striscia della settimana. Un HIIT non chiude la forza. `AMetconClosesWithTheGymTest`, vista fallire)**

- `ProgrammeService.java:259` scrive il METCON come TRAINING; la chiusura vuole lo stesso sport
  (`PlannedSessionService.claim`, `closeIfAlreadyDone`, l'arrivo di un allenamento).
- **Riletto il 23/09, e la frase di prima era vera a metà.** Il tracker dell'app scrive sempre
  STRENGTH (`InAppWorkoutHistory:77`), quindi un METCON fatto col tracker non lo chiude mai. Ma
  telefono, orologio e Strava dipendono dal tipo scelto sull'orologio (`SportType.normalize`,
  `GarminFitParser.mapSport`): «Forza», «Functional strength», «CrossFit» → STRENGTH; «HIIT»,
  «Cross training», «Cardio», «Workout» → TRAINING, che il METCON lo chiude già. Scrivere il METCON
  come STRENGTH aggiusterebbe il primo caso e romperebbe il secondo: la correzione giusta è che il
  METCON si chiuda con tutti e due.

### S-074 — Una serie «8-10» spuntata senza toccarla: 10 per la progressione, zero per tonnellaggio e calorie
**MEDIO · VERIFICATO dal subagente (banco) · CORRETTO (una forbice «8-10» vale il suo numero più basso dappertutto: per la progressione (le fatte si leggono dal più basso, quindi sale solo con la cima chiusa davvero), per il tonnellaggio della carta e della cartolina e per le calorie (`COUNTED_REPS` e le due query, con il valore letto dal numero in testa). `ARangeTickedAsIsTest` vista fallire; `GymEnergyFromTheWorkTest` tiene uguali regola Java e le due SQL; `TheVolumeLiftedIsRealSqlIT` aggiornata (CI))**

- Il campo nasce con il testo del piano; la progressione prende il numero più alto, il tonnellaggio
  scarta ciò che non è un numero. La progressione sale senza che la cima sia stata chiusa.

### S-075 — La barra «le tue domande» conta da mezzanotte, il tetto conta da un'altra finestra
**MEDIO · VERIFICATO (codice riletto: `AiBudgetGuard.java:424` contro `:276`) · CORRETTO (la barra conta dalla stessa finestra del tetto, e barra, chat e commenti della palestra dicono la stessa cosa: «si azzera entro 24 ore dalla prima domanda della giornata», che è vero (la finestra dura da 20 a 24 ore). `ChangingTheZoneResetsNothingTest.theBarCountsLikeTheCap`, vista fallire)**

- La finestra del tetto si apre alla prima domanda e dura almeno 20 ore; la barra conta dalla
  mezzanotte; la chat dice «si azzera tra 24 ore». Tre promesse diverse, nessuna vera. Si lega a
  S-051 e ai commenti sbagliati di S-084.

### S-076 — Record di corsa: una corsa più corta batte una distanza vera
**MEDIO · VERIFICATO (SQL riletto) · CORRETTO (le fasce partono dal 99% della distanza (4.950 per i 5 km, 9.900, 20.890, 41.770; 990 per il km) nelle tre query che le usano; sopra resta il margine, perché più lungo vuol dire solo più lento. `PersonalBestTest` vista fallire; `AShortRunIsNotARecordIT` su PostgreSQL vero (gira in CI))**

- Fasce `BETWEEN 4700 AND 5500` (5 km), `9500 AND 10900`, `20500 AND 22000`, sulla durata grezza
  (`ActivityQueryRepository.java:485-487`, `:550-553`, `:620-622`): 4,75 km in 21:50 è il record dei
  5 km contro un 5,0 km in 22:30. Correzione: un minimo appena sotto la distanza, o il tempo
  riportato alla distanza.

### S-077 — Peso: «7 giorni» può voler dire 50 giorni
**MEDIO · VERIFICATO dal subagente (banco) · CORRETTO (la settimana si confronta con una pesata fra 7 e 14 giorni fa, il mese fra 30 e 60; più vecchia è un'altra tendenza e la riga non c'è, sulla pagina e nel prompt (`WeightLogService.changeOver`). `AWeekIsAWeekTest`, vista fallire)**

- `WeightLogService.java:214,220` confronta con la lettura più recente fra quelle di almeno N giorni,
  in 60 giorni; `WeightTrendPrompt.java:39` la scrive come «over the last 7 days».

### S-078 — Obiettivo calorico scritto a mano: carboidrati e grassi restano quelli della stima
**MEDIO · VERIFICATO dal subagente (banco) · IN SOSPESO per Davide (23/09 - «78 lascia per Davide»; la domanda è in `docs/lavoro/DA-FARE.md` §13.6)**

- `NutritionTargets.java:234`: con 2000 kcal fissate le barre sommano 2744 kcal.

### S-079 — La seduta pianificata dopo l'allenamento resta «saltata» per la home e per il coach
**MEDIO · VERIFICATO dal subagente (percorso letto) · CORRETTO (`PlannedSessionService.closeIfAlreadyDone`: una seduta scritta, spostata o riscritta da un programma su un giorno già iniziato si chiude con l'allenamento dello stesso sport di quel giorno, se nessun'altra seduta lo reclama già. Chiamato da `schedule`, `adopt`, `moveTo`, lo spostamento di `explainSkip` e `ProgrammeService.saveToCalendar`. `AWorkoutAlreadyDoneClosesTheSessionTest`, vista fallire)**

- La chiusura avviene solo all'arrivo di un allenamento nuovo; `missed()` guarda lo stato. Tre modi:
  scrivere a posteriori, trascinare su oggi una seduta già corsa, `saveToCalendar` che cancella anche
  quella di oggi già fatta.

### S-080 — Tre imprecisioni del modello calorico ai margini
**BASSO · VERIFICATO dal subagente (banchi) · IN SOSPESO per Davide (23/09 - «80 deve vedere Davide»; le tre domande sono in `docs/lavoro/DA-FARE.md` §13.5)**

- Il tetto dei 180 minuti non vale per il riposo: una seduta rimasta aperta 14 ore scrive «Calorie
  totali 1475».
- Una seduta scritta a posteriori in 3 minuti vale 78 kcal invece di 236.
- Fra le 00:00 e le 03:00 il monitor mette i pasti di un giorno contro l'allenamento di un altro
  (`NutritionCardModel:60,78`): da decidere quale confine vale.

### S-083 — Il menu promette un abbonamento che non esiste
**BASSO · VERIFICATO · NON CORREGGO (per ora: stessa decisione di S-028 - i piani d'abbonamento sono in costruzione, e la voce di menu si riallinea con loro)**

- `menu.account=I tuoi dati e abbonamento` porta a `/privacy`, dove non c'è nessun piano: contro la
  regola «i pagamenti non si presentano come funzionanti».

### S-084 — Circa 58 commenti e javadoc che dicono il falso sul codice
**MEDIO · VERIFICATO (ogni voce riletta sul codice prima di correggerla) · CORRETTO (lotto dei commenti)**

- Chiesto: *«assicurati che la java doc e i commenti nel codice siano coerenti con il codice»*.
- I tre temi che pesavano di più, tutti corretti:
  - il tetto AI descritto come «si azzera a mezzanotte» (`AiBudgetGuard`, `AthleteClock`,
    `application.properties`, `CLAUDE.md`, e la voce V71 di `DECISIONI.md` con una nota);
  - il «due volte al giorno per riquadro» che non esiste più (`DashboardCommentService`,
    `DashboardBox`, `DashboardCommentController`, `box-comment.html`, `application.properties`);
  - `health_request_limits` «senza chiave esterna», che la chiave esterna ce l'ha dalla V91
    (`HealthRateLimiter`, `GdprService`).
- Poi: test e metodi citati che non esistono, un endpoint rimosso, cifre in contrasto con la costante
  accanto (orari, token, MB, settimane, campi), la formula MET di prima in `WorkoutEnergyEstimate`, il
  cookie `Secure` in locale, `openInjuries` «letto dal coach» in cinque posti (S-059), e **trenta
  javadoc impilati** sopra il membro sbagliato. Ora li rifiuta `NoJavadocIsStackedOnAnotherTest`,
  vista fallire sul codice di prima.
- Un solo falso allarme del subagente: `TrainingPlanService.recent` la home la legge davvero.
- **Solo commenti.** Dove il commento raccontava un comportamento voluto e il codice fa altro, adesso
  dice cosa succede e rimanda alla voce: S-075, S-085, S-059, S-067. Il codice non è stato toccato.

### S-085 — Il consiglio del mattino sul cibo quasi non parte
**MEDIO · VERIFICATO (eseguito sulla classe vera: `BoxAdvice.needsRewriting`) · CORRETTO (per il riquadro di un giorno solo il giorno girato si guarda prima dell'impronta, quindi il consiglio del cibo di ieri sera si riscrive la mattina dopo anche con la fascia del giorno cambiata. Resta da decidere se la fascia del giorno debba riscrivere il cibo anche dentro la stessa giornata. `BoxAdviceTest.theMorningFoodAdviceIsWritten`, vista fallire)**

- **Cosa si vede**: dopo le 03:00 il riquadro del cibo è vuoto finché l'atleta non preme il bottone.
  Il consiglio che «si scrive da solo quando gira il giorno di alimentazione» (`DashboardBox.NUTRITION`,
  `box-comment.html`) parte solo se l'ultimo era stato scritto di mattina e nessun allenamento è
  cambiato da allora.
- **Perché**: `needsRewriting` controlla per prima cosa l'impronta dei fatti, e per un riquadro di un
  giorno solo (il cibo) un'impronta cambiata vuol dire *no*. L'impronta porta anche la fascia del
  giorno (`AthleteMoment.stretchOfDay`: am/pm/eve), quindi un consiglio scritto ieri sera ha «eve» e
  alle otto di stamattina l'impronta dice «am»: si esce con *no* prima di guardare che il giorno è
  girato, e `isAbout` nasconde quello vecchio. Eseguito con jshell su `target/classes`: giorno girato
  e fascia diversa → `false`; giorno girato e stessa fascia → `true`; mostrabile → `false`.
- **Correzione proposta**: per il riquadro del cibo, controllare il giorno girato prima
  dell'impronta; e una prova che scriva un consiglio in fascia «eve» e chieda alle 08:00 del giorno
  dopo. Da decidere se la fascia del giorno debba riscrivere anche il cibo (oggi `maxWritesPerDay` a
  sei è pensato per questo, e non succede).

### S-086 — La settimana riorganizzata dalla chat: la palestra «saltata» resta in programma, e la corsa spostata appare sbarrata
**ALTO · VERIFICATO (screenshot di produzione del 23/09 alle 14:17; codice riletto) · CORRETTO (su un giorno non passato una seduta da fare vince su una saltata, e nel cerchio va quella da fare; il riquadro «In programma» non elenca le saltate (`DayPlan`); sull'agenda la saltata ha il segno delle saltate; la chat dice «la tolgo (puoi rimetterla)». `ASkippedSessionIsNotTheWholeDayTest` sul caso delle schermate e `TheWholePageRendersTest.aSkippedSessionLooksSkippedOnTheAgenda`, viste fallire; DECISIONS 23/09 (9))**

- **Cosa si vede**, riportato con quattro schermate: *«ho chiesto alla chat di spostare un allenamento
  di corsa e dice che lo avrebbe spostato a giovedì e annullato la palestra, tuttavia nella
  programmazione settimanale risulta ancora palestra e corsa; inoltre nella settimana in home
  risultano palestra e corsa giovedì sbarrate come non eseguite, oggi è mercoledì»*. La chat ha
  proposto «Ripetute 8 km: da mercoledì a giovedì · Forza di giovedì: salta», l'atleta ha confermato,
  e la risposta è stata «Fatto».
- **Cosa è successo davvero nel database: quello che la chat aveva detto.** Le ripetute sono su
  giovedì e la palestra di giovedì è `SKIPPED` con motivo `CHOSE_NOT_TO`: un DROP del
  pianificatore è un «saltata di proposito», non una cancellazione (`WeekRearrangementService`,
  `case "DROP" -> row.skip(SkipReason.CHOSE_NOT_TO)`), così si può tornare indietro. Lo conferma la
  terza schermata: aprendo la palestra di giovedì il foglio offre «Rimettila», che compare solo su
  una seduta saltata. **Il difetto è di lettura, in tre posti che disegnano una seduta saltata come
  se non lo fosse, o come se rendesse saltato tutto il giorno.**
  1. **La striscia della home sbarra tutto il giorno** (`PlannedSessionService`, costruzione di
     `WeekAtAGlance.Day`): una seduta saltata di proposito accende `plannedAndGone` anche su un giorno
     futuro («skipped counts on the day it was skipped»), e lo stato del giorno dà la precedenza a
     `MISSED` su `AHEAD`. Giovedì ha una seduta saltata e una ancora da fare: il giorno diventa
     `MISSED`, il cerchio (la corsa, prima nell'ordine di lettura) si disegna sbarrato, e la palestra
     sotto è sbarrata anche lei. Così la corsa appena spostata sembra «non eseguita» un giorno prima
     di arrivarci.
  2. **Il riquadro «In programma» della home elenca anche la seduta saltata**
     (`DashboardController`, `weekPlans` da `plannedBetween` senza filtro; `week-strip.html`,
     `th:each="booked : ${plan.sessions()}"`): «domani: Palestra 60 min, spalle e tricipiti · Corsa 8
     km», come se la palestra ci fosse ancora.
  3. **La pagina della settimana disegna la seduta saltata uguale alle altre** (`planned.html`,
     l'icona dell'agenda ha solo `agenda-item-done`, nessuno stato «saltata»): la palestra di giovedì
     ha la stessa icona piena della corsa. L'elenco sotto la distingue (`planned-skipped`), la
     griglia no.
- **Perché nessuna prova l'ha visto**: le prove della settimana riorganizzata
  (`TheWeekIsRearrangedAsAWholeTest`) guardano le righe scritte nel database, e lì è tutto giusto;
  nessuna rende la home o l'agenda dopo un DROP su un giorno futuro.
- **Correzione proposta** (un lotto, nessuna migrazione):
  1. Stato del giorno: su un giorno che non è passato, una seduta ancora da fare vince su una saltata
     di proposito (`AHEAD` prima di `MISSED`); resta sbarrata **solo la disciplina saltata**, non il
     cerchio. Un giorno passato resta com'è.
  2. Il riquadro «In programma» non elenca le sedute saltate, o le elenca sbarrate con «Saltata ·
     Rimettila» - da decidere quale delle due. Lo stesso vale per il pannello del giorno su
     `/planned`, che legge le stesse righe.
  3. Nell'agenda la seduta saltata prende una classe sua (sbarrata o spenta, come nella striscia
     della home), così le due viste dicono la stessa cosa.
  4. La chat dice «Forza di giovedì: la tolgo (puoi rimetterla)» invece di «salta», che l'atleta ha
     letto come «annullata»: è la parola che ha fatto aspettare una palestra sparita.
  - **Prove**: il caso delle schermate rifatto per intero - mercoledì, ripetute spostate a giovedì
    sopra una palestra saltata - e poi la striscia (giovedì `AHEAD`, corsa non sbarrata, palestra
    sbarrata), il riquadro «In programma» e l'agenda resi davvero; viste fallire sul codice di oggi.
- **Sforzo**: piccolo-medio (mezza giornata), tutto in lettura e nei template.

---

## Codice morto (giro 1)

Dal subagente, con un grafo delle chiamate sul bytecode (chiamate dirette, riferimenti a metodo,
override) e le tre ricerche testuali di `CLAUDE.md` su ogni candidato. Ho ricontrollato io i punti
che cambiano il comportamento (S-058, S-059); il resto è **da riverificare riga per riga al momento
della potatura**, che si fa in un lotto suo, compilando pulito.

| Categoria | Cosa | Righe |
|---|---|---|
| Java, metodi | getter di entità mai letti (`getUserId` su 16 entità, token di `AiCall`/`ChatMessage`, …), metodi di DTO, 9 finder di repository, 13 metodi di servizio e overload senza chiamanti | ~250 |
| Java, record e campi | componenti di record mai letti (`ActivityDetail` ne ha 6 che la query seleziona per niente), 3 costanti, 2 campi iniettati e mai letti, 8 logger dichiarati e mai usati | ~120 |
| CSS | `.event-list`/`.event-row` (~90 righe, tenute vive da `ARaceComesOffTheCalendarTest`), `.flag`, `.exercise-move`, `.checkin-card-head`, `.checkin-feedback`, i sei `@font-face` di Manrope e Barlow Condensed (più ~100 KB di font), `--lift` | ~170 |
| JS e icone | un ramo su `.plan-set-empty` che nessuno produce, `icon('water')` | 6 |
| File | S-011 | 4 file |
| Trovati nel lotto dei commenti | `WorkoutSessionService.history` e `PAGE_SIZE`, `AthleteResultService.history` e `A_PAGE` (senza chiamanti); `HealthRateLimiter.forget` (ridondante dalla V91, la cascata fa lo stesso); `WeekProgressRepository.addTickedByHand` (la spunta a mano non esiste più: aggiunge di rado un giorno che `activities` non abbia già) | ~40 |
| Solo nei test | `CoachTools.updateAthleteNote`/`closeAthleteNote` e la catena che li serve (non esposti al modello), una dozzina di overload di comodo | ~150, togliendo le prove |

**Da decidere prima di potare**, perché non sono codice morto ma funzioni spente o promesse:
S-058 (i banner), S-059 (gli infortuni), la tabella `macro_cycle_feedback` che si scrive e non si
legge (V83 promette che il coach la legge), le colonne scritte e mai lette
(`macro_cycles.target_time_seconds`, `planned_sessions.skip_reason`, i token in `chat_messages`,
doppioni di `ai_calls`, `users.intake_updated_at`), i campi `observedAt` delle API salute che il
client non legge.

**Documentazione che nomina cose inesistenti**: `CLAUDE.md` cita `NightlyJobs.purgeAiLedger` (si
chiama `purgeOldAiCalls`), `scratchpad/icons/trace.py` (è `tools/trace_icon.py`) e
`scratchpad/maschera/genera.py` (non esiste; c'è `docs/prodotto/maschere/rendi.mjs`);
`docs/archivio/2026-09-13-sincronizzazione-automatica.md:274-286` descrive al presente un'interfaccia che non esiste.

---

## Costi: modello e server

### Il modello

Stime del giro 1, dal banco sui costi (dimensioni dei prompt misurate sulle costanti, prezzi di
listino). **Il modello in produzione è `gpt-4o-mini`** (confermato dal proprietario il 23/09; il
valore di `APP_AI_CHAT_MODEL` non l'ho letto). Prezzi: 0,15 $ per milione di token in ingresso,
0,60 in uscita; una foto in alta risoluzione ~25.500 token. Con `gpt-4.1-mini` il testo costerebbe
circa 2,7 volte, con `gpt-4o` circa 17. Cambio 1 $ = 0,86 €.

| Una chiamata | $ |
|---|---|
| consiglio di un riquadro (~6k token di ingresso) | 0,0011 |
| domanda in chat (~15k per completamento) | 0,0037 |
| lettura di un self-report | 0,0002 |
| pasto da una foto | 0,0043 |
| scheda alimentare di 6 foto | 0,027 |
| programma di 10 foto | 0,040 |

| Atleti attivi | Uso tipico (~15,5 righe al giorno ciascuno) | Tetti pieni (46 righe) |
|---|---|---|
| 10 | ~6 €/mese, 155 righe al giorno | ~76 €/mese |
| 100 | ~60 €/mese, 1.550 righe: a ridosso del tetto di 2000, oltre con S-001 | fermo al tetto: ~330 €/mese |
| 1000 | ~78 €/mese **pagati**, ma l'87% delle richieste rifiutato dal tetto (S-007) | ~600 €/mese alzando il tetto |

**Caso peggiore.** Con i tetti come sono e senza S-050: 13–80 $ al giorno. Una persona sola arriva
a ~1 $ al giorno con S-051. **Con S-050 non c'è un tetto nostro**: vedi S-006. Le analisi notturne
sono una chiamata per atleta, in fila, e a 1000 atleti occupano metà del tetto di piattaforma.

### Il server (Railway)

Listino Railway letto oggi (docs.railway.com/pricing/plans): RAM 10 $ per GB al mese, CPU 20 $ per
vCPU al mese, volume 0,15 $ per GB al mese, traffico in uscita 0,05 $ per GB; le build non si pagano.
Sopra c'è l'abbonamento: **Hobby 5 $ al mese con 5 $ di consumo inclusi**, **Pro 20 $ con 20 $
inclusi**; si paga il maggiore fra abbonamento e consumo. **Il progetto è su Hobby** (confermato
dal proprietario il 23/09).

**Oggi, misurato (7 giorni, campioni orari).**

| Servizio | Misura | Al mese |
|---|---|---|
| App `Hybrx` — RAM | media 1,07 GB, minima 0,41, massima 3,7. La media è gonfiata dai ~30 deploy al giorno, durante i quali girano due container; a regime è ~0,5 GB | 5–11 $ |
| App — CPU | media 0,014 vCPU | 0,3 $ |
| `Postgres + Timescale` — RAM e CPU | 0,08 GB, 0,001 vCPU | 0,9 $ |
| Volume Postgres | 0,13 GB usati su 0,5 | < 0,1 $ |
| Traffico in uscita | ~0,2 GB a settimana | < 0,1 $ |
| `hybrx-loadtest-runner` | tolto il 23/09 (S-009) | 0 $ |
| **Totale consumo** | | **~6–12 $** |

Quindi oggi la bolletta del server, su Hobby, è **~6–12 $ al mese (5–10 €)**: i primi 5 $ sono
l'abbonamento, il resto è consumo oltre l'incluso.

**L'heap da 512 MB era temporaneo — dal 23/09 è 1536 MB, con il limite del container a 3 GB e
5 vCPU (DECISIONS, `OPERAZIONI.md`) — e il limite del container non si paga.** Con 3 GB e 5 vCPU il
caso peggiore è 30 $ + 100 $ = 130 $ al mese per replica. Il proprietario (23/09):
l'heap a 512 MB è una scelta provvisoria, e su Railway il servizio ha 8 GB e 8 vCPU. Letto oggi da
Railway il limite del servizio `Hybrx` è **2 GB e 6 vCPU** (`MEMORY_LIMIT_GB`, `CPU_LIMIT`, 24 ore):
o gli 8/8 sono ancora da impostare, o sono un'altra impostazione. In tutti e due i casi vale la
stessa regola: **Railway fattura la memoria e la CPU usate, non il limite.** Il limite è il tetto
della bolletta nel caso peggiore — 8 GB e 8 vCPU tenuti pieni tutto il mese sono 80 $ + 160 $ =
**240 $ al mese per replica**, 2 GB e 6 vCPU sono 140 $ — non una spesa fissa.

Quello che decide la bolletta vera è **quanta memoria la JVM si prende e quanta ne restituisce**, e
la lezione è già scritta nel `Dockerfile`: con l'heap in percentuale del container (55% di 8 GB) la
JVM teneva 4,4 GB, e con un solo atleta attivo 3,96 $ su 4,14 erano memoria. Da qui tre regole, se
l'heap sale:

- **Un `-Xmx` esplicito**, non una percentuale: il limite del container si cambia altrove, e con la
  percentuale cambia anche la bolletta senza che nessuno tocchi una riga.
- **Tenere `G1PeriodicGCInterval` e i rapporti 10/25**, che sono quello che fa restituire l'heap al
  sistema quando l'applicazione è ferma. Con quelli, alzare `-Xmx` costa nei picchi e quasi niente a
  riposo: a vuoto la JVM sta intorno a 0,45–0,5 GB qualunque sia il tetto.
- **Il container almeno 0,5–0,8 GB sopra `-Xmx`**: metaspace, thread e buffer nativi stanno fuori
  dall'heap. Con il limite a 2 GB di oggi, l'heap non può andare oltre ~1,2–1,5 GB.

E una cosa che costa zero: un **limite di spesa e un avviso** nella fatturazione di Railway, così che
un difetto (S-050, un ciclo) non arrivi a quei 240 $ senza che nessuno lo veda. La voce
che conta è la memoria della JVM, che è quasi tutta fissa: `-Xmx512m` più metaspace e thread fanno
~0,5 GB anche a vuoto. La CPU e il traffico sono quasi zero.

**Proiezione.** PLAUSIBILE: CPU, traffico e disco crescono con gli atleti, e il punto di partenza è
«una manciata» di atleti attivi, quindi il coefficiente per atleta è grezzo. Assunzioni: CPU e
traffico proporzionali alle richieste; disco a ~0,75 MB per atleta a settimana (S-008), contato dopo
un anno; heap alzato (1–2 GB) come previsto, con la GC che lo restituisce a riposo, quindi la memoria
media è quella usata e non il tetto. I backup del volume non sono contati.

| Atleti attivi | App (RAM + CPU) | Postgres (RAM + CPU) | Volume dopo 12 mesi | Traffico | **Consumo** | **Bolletta Hobby** | **Bolletta Pro** |
|---|---|---|---|---|---|---|---|
| oggi | ~0,5–1 GB + 0,014 vCPU → 5–11 $ | ~1 $ | 0,13 GB → < 0,1 $ | < 1 GB → < 0,1 $ | **~6–12 $** | 6–12 $ (5–10 €) | 20 $ (17 €) |
| 10 | 0,6 GB + 0,03 vCPU → ~7 $ | ~1 $ | 0,4 GB → 0,1 $ | 2 GB → 0,1 $ | **~8 $** | ~8 $ (7 €) | 20 $ (17 €) |
| 100 | 0,7–1 GB + 0,1–0,3 vCPU → 9–16 $ | 0,2 GB → ~2 $ | 4 GB → 0,6 $ | 16 GB → 0,8 $ | **~12–20 $** | 12–20 $ (10–17 €), finché il volume sta sotto i 5 GB | 20 $ (17 €) |
| 1000 | 1,5–3 GB + 0,5–3 vCPU → 25–90 $ | 0,5–1 GB + 0,1–0,3 vCPU → 7–16 $ | 40 GB → 6 $ | 160 GB → 8 $ | **~46–120 $** | non ci sta (volume oltre 5 GB) | 46–120 $ (40–105 €) |

**Hobby o Pro.** Pro costa 20 $ al mese e ne include 20 di consumo, quindi **fino a circa 100 atleti
la bolletta Pro è ferma a 20 $** (17 €), mentre Hobby costa 5–20 $ a seconda del consumo: la
differenza è al massimo 15 $ al mese, e si annulla verso i 100 atleti. Oltre, i due piani costano
uguale perché paga il consumo. Quello che Pro dà in più, e che conta qui: il volume fino a 1 TB
(Hobby si ferma a 5 GB), più repliche (42 contro 6), le immagini tenute 120 ore invece di 72 per
tornare indietro a un deploy, collaboratori nel progetto, e i dati del volume tenuti 90 giorni
invece di 60 dopo una disdetta. Il passaggio a Pro diventa **obbligatorio** quando il database
supera i 5 GB (S-008), e conviene **prima** del lancio vero se serve un secondo collaboratore o una
seconda replica.

Due soglie che non sono costi, ma decidono il piano:
- **Hobby tiene al massimo 5 GB di volume, e oggi il volume è da 0,5 GB.** Il primo passo, dentro
  Hobby, è allargarlo (S-008); poi, con la crescita di S-008, 100 atleti arrivano ai 5 GB in circa
  15 mesi e 1000 in circa 6 settimane: da lì serve Pro, o il database smette di scrivere.
- **A 1000 atleti un'istanza con 512 MB di heap non bastava** (S-048 la mandava fuori memoria con
  sei foto). Dal 23/09 l'heap è 1536 MB, dentro la forchetta 1–2 GB che la riga 1000 conta, e il
  limite del container è 3 GB dal 23/09 (con 2 GB non ci stava). Una seconda replica raddoppia la
  voce App, e richiede prima M-7 dell'audit di settembre (tetti in memoria di un'istanza sola).

### Il totale: modello più server

| Atleti attivi | Modello (uso tipico) | Server Hobby | Server Pro | **Totale con Hobby** | **Totale con Pro** | Per atleta (Pro) |
|---|---|---|---|---|---|---|
| 10 | ~6 € | ~7 € | 17 € | **~13 €** | **~23 €** | ~2,3 € |
| 100 | ~60 € | 10–17 € | 17 € | **~70–77 €** | **~77 €** | ~0,8 € |
| 1000, tetto di piattaforma com'è | ~78 € (87% delle richieste rifiutate, S-007) | — | 40–105 € | — | **~120–185 €** | — (il servizio non funziona) |
| 1000, tetto alzato | ~600 € | — | 40–105 € | — | **~640–705 €** | ~0,65–0,7 € |

Il server è **metà o più della bolletta con 10 atleti (tre quarti con Pro), un sesto-un quinto con
100, un decimo con 1000**: la parte
fissa (la JVM accesa, l'abbonamento) pesa finché gli atleti sono pochi, poi comanda il modello.
Fuori da questi conti, perché non sono server: l'account sviluppatore Apple (99 $ l'anno) e Google
Play (25 $ una volta) per l'app mobile, e il dominio.

## Cosa non ho potuto verificare (giro 1)

- **Il database di produzione dall'interno**: righe per tabella, indici non usati, piani di
  esecuzione, account presenti. Si potrebbe fare solo con la password (tramite il proxy pubblico o
  `railway connect`), e la regola del giro è di non leggere valori segreti. Da fare con l'operatore
  presente, se serve.
- **Il valore di `APP_AI_CHAT_MODEL`**, da cui dipendono tutte le cifre in € delle chiamate al
  modello. Il proprietario dice `gpt-4o-mini` (23/09), e le stime usano quello; il valore della
  variabile non l'ho letto. Anche il piano Railway (Hobby) è dichiarato, non letto.
- **Il valore di `DB_URL`**: se punta al proxy pubblico invece che alla rete privata, S-003 non si
  chiude togliendo il proxy.
- **Backup del database**: Railway non espone in sola lettura la politica dei backup del volume.
- **Le prove d'integrazione**: qui non c'è Docker, quindi le IT le ho viste solo nei log della CI.
- **~40 risposte 5xx su percorsi con un id** (`/sessions/{id}/…`, `/activities/{id}` e simili): le
  metriche HTTP non raggruppano per modello di percorso, e i log di Railway si leggono un deploy
  alla volta (una cinquantina al giorno). Lo strumento di Railway che li avrebbe aggregati ha
  risposto «limite d'uso raggiunto».
- **Il proxy di Railway**: se normalizza i percorsi `%XX` (S-012), se limita il corpo delle
  richieste, come tratta `X-Forwarded-For`, `X-Forwarded-Prefix` e `X-Forwarded-Host` (S-025). Si
  vede solo mandando quelle richieste all'app vera, e non l'ho fatto: sarebbe un attacco alla
  produzione. Da fare con un ambiente di prova su Railway, o con l'operatore d'accordo.
- **Se S-048 è già successo in produzione**: un `OutOfMemoryError` si vede nei log del deploy in cui è
  avvenuto, e i deploy sono una cinquantina al giorno. La memoria massima della settimana (1,09 GB
  del contenitore) non basta a dirlo. Il tier del fornitore del modello (token al minuto) e il
  budget mensile dell'account, che decidono il vero tetto di S-050.
- **Il tempo reale fra `SIGTERM` e `SIGKILL`** e le altre impostazioni di deploy che non compaiono
  nella configurazione letta (S-004).
- **La regione e la cifratura a riposo** promesse dall'informativa, il contratto con il fornitore
  del modello (conservazione dei dati), se il repository è privato (gli APK di debug sono allegati
  alle release, S-030) e se `main` ha una protezione di ramo.
