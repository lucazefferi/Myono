# Scan di produzione — registro

Un registro solo, per tutti i giri. Ogni voce ha un id stabile (`S-001`…) che non si riusa, uno
stato, e il modo in cui è stata verificata. Nessuna correzione è stata fatta durante lo scan: le
correzioni arrivano a lotti, approvati uno per uno.

**Stati.** `APERTO` · `CORRETTO (commit)` · `VERIFICATO (giro n)` — corretto e ricontrollato in un
giro successivo · `NON CORREGGO` — con il perché.

**Verifica.** `VERIFICATO` vuol dire visto: una riga di log di produzione, una metrica, una prova
eseguita, o una catena di codice letta per intero dal punto d'ingresso all'effetto. `PLAUSIBILE`
vuol dire ragionato ma non visto, e dice cosa manca per vederlo.

**Gravità.** `CRITICO` — rompe una funzione per tutti, o costa senza limite, o espone dati di
salute · `ALTO` — rompe qualcosa di reale o apre una porta, con una condizione · `MEDIO` — difetto
vero con impatto limitato, o un tetto che non regge la crescita · `BASSO` — igiene, difesa in
profondità.

## Stato

**Giro 1 in corso.** Verificate e scritte: Railway, CI, configurazione, iniezioni e log
(S-001…S-021). Ancora da riverificare e scrivere: superficie e autenticazione, rate limit e costi,
database, mobile e GDPR, codice morto. Poi il confronto con i vecchi audit, e il giro 2.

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
| App: memoria media / massima / limite | 0,49 GB / 1,09 GB / 2 GB (heap `-Xmx512m`) |
| App: CPU media / massima / limite | 0,014 / 1,04 / 6 vCPU |
| App: disco | 0 — **nessun volume montato** (S-005) |
| Postgres: disco usato / volume | 0,134 GB / **0,5 GB** (S-008) |
| Postgres: memoria media | 0,08 GB |
| Deploy su `main` nelle ultime 24 ore | ~30, uno per push |

I 4xx sono quasi tutti `499` (il client chiude mentre il modello scrive), non errori dell'app.

---

## Registro

<!-- Le voci sono in ordine di id, non di gravità: la sintesi per gravità è in fondo. -->

### S-001 — Il consiglio del riquadro «Schede» non si salva mai: 500 a ogni home, e una chiamata al modello buttata ogni volta
**CRITICO · VERIFICATO (log e metriche di produzione, aritmetica sul codice) · APERTO**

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

### S-002 — La CI su `main` è rossa da settimane, e Railway pubblica comunque ogni push
**ALTO · VERIFICATO (GitHub Actions, configurazione Railway) · APERTO**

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
**MEDIO · VERIFICATO (Railway: TCP proxy) · APERTO**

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
**ALTO · VERIFICATO (log HTTP di Railway, configurazione) · APERTO**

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
- **Correzione proposta**: un percorso di prontezza sulla porta del servizio (per esempio
  `/actuator/health/readiness` esposto anche sulla porta principale, senza dettagli) e
  `healthcheckPath` su Railway. Da verificare con un deploy di prova che l'healthcheck passi.
- **Sforzo**: piccolo.

### S-005 — I file `.FIT` stanno sul disco effimero del contenitore, e la documentazione dice il contrario
**MEDIO · VERIFICATO (configurazione Railway, codice) · APERTO**

- **Dove**: `FitFileStorage` scrive in `APP_STORAGE_PATH` (variabile presente; `Dockerfile` crea
  `/data/fit`); il servizio `Hybrx` **non ha volumi montati** (il database sì). `DEPLOYMENT.md:75`,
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
- **Cosa non si perde oggi**: nessun codice rilegge l'originale dopo l'import. Però la decisione
  aperta in `docs/FUTURE_IMPL.md` («tenerli o no») e la voce §3.4 («pace drop dal file .FIT»)
  partono dal presupposto che gli originali ci siano.
- **Correzione proposta** (una delle due, da decidere): **(a)** un volume Railway su `/data/fit`,
  come dice la documentazione; **(b)** non tenere gli originali: si importa dalla memoria nella
  stessa richiesta, o si tiene il file in una colonna finché il lavoro non è chiuso. In tutti e due
  i casi un lavoro fallito per un motivo non legato al file non deve bloccare il ricaricamento, e la
  documentazione si allinea nello stesso commit. Con (b) sparisce anche il vincolo al passaggio a
  più repliche.
- **Sforzo**: (a) minimo più la documentazione; (b) medio.

### S-006 — Il tetto giornaliero a token della piattaforma è spento in produzione
**MEDIO · VERIFICATO (nomi delle variabili Railway, configurazione) · APERTO**

- **Dove**: `app.ai.daily-platform-token-cap=${AI_DAILY_PLATFORM_TOKEN_CAP:0}`; la variabile non
  esiste sul servizio, quindi vale 0, cioè spento.
- **Scenario**: il tetto di piattaforma conta le **righe del registro** (2000 al giorno), ma una riga
  di chat può valere fino a 6 completamenti (5 giri di strumenti più la risposta) e una foto migliaia
  di token. Il tetto a chiamate limita quante volte si parla al fornitore; nessuno limita **quanto**
  gli si dice.
- **Impatto in €**: dipende dal modello in `APP_AI_CHAT_MODEL`, che è impostata e di cui non ho letto
  il valore. Caso peggiore giornaliero con 2000 righe × 6 completamenti × ~8.000 token di ingresso
  ≈ 96 M token: con `gpt-4o-mini` circa 15 $ al giorno (~450 € al mese); con un modello della
  fascia di `gpt-4o` circa 250 $ al giorno (~7.000 € al mese). Il caso peggiore richiede un uso
  avverso o un difetto, ma è proprio il caso per cui esiste il tetto di piattaforma. *(Stima da
  confermare con i costi medi per riga misurati: vedi S-0xx del giro costi.)*
- **Correzione proposta**: impostare `AI_DAILY_PLATFORM_TOKEN_CAP` su Railway a un valore scelto dal
  conto mensile che si accetta. È un numero, non codice: `DEPLOYMENT.md` spiega già come.
- **Sforzo**: minimo (decisione più variabile).

### S-007 — Il tetto di piattaforma (2000 chiamate al giorno) spegne il coach per tutti già a qualche centinaio di atleti
**MEDIO · VERIFICATO (configurazione) + PLAUSIBILE (stima d'uso) · APERTO**

- **Dove**: `application.properties:208` `app.ai.daily-platform-call-cap=2000`, scritto senza
  variabile d'ambiente con nome. Si può comunque cambiare con `APP_AI_DAILYPLATFORMCALLCAP`, per il
  binding rilassato di Spring.
- **Scenario**: i riquadri della home si riscrivono da soli: 4 riquadri, fino a 2 volte al giorno
  ciascuno, circa 8 chiamate per atleta attivo al giorno prima di qualunque domanda in chat. **Con
  circa 250 atleti attivi al giorno il tetto si esaurisce con i soli riquadri**, e da lì chat, foto e
  piani sono rifiutati per tutti fino a mezzanotte. È il comportamento voluto per un tetto di
  sicurezza, ma il numero è tarato su «venti atleti» (lo dice il commento).
- **Correzione proposta**: una variabile d'ambiente con nome (`AI_DAILY_PLATFORM_CALL_CAP`), un
  valore scelto per la base utenti al lancio, e una soglia di allarme sull'80% (c'è già il contatore
  in `AiMetrics`?). Da decidere insieme a S-006.
- **Sforzo**: minimo.

### S-008 — Il volume di PostgreSQL è da 500 MB
**MEDIO · VERIFICATO (Railway) + PLAUSIBILE (proiezione) · APERTO**

- **Dove**: volume del servizio `Postgress + Timescale`, 500 MB; oggi 134 MB usati.
- **Proiezione**: in 7 giorni +1,5 MB con una manciata di atleti attivi. Assumendo ~0,75 MB per
  atleta a settimana (telemetria, sessioni, chat), 100 atleti riempiono il volume in circa 5
  settimane e 1000 in meno di una. A disco pieno PostgreSQL smette di scrivere: **l'app è giù per
  tutti**, e non fa nemmeno il login, che scrive la sessione.
- **Cosa manca per dire VERIFICATO**: la crescita per atleta misurata su più atleti. Dipende
  soprattutto dai campioni di telemetria dei file `.FIT` e di Strava, e Strava verrà tolto.
- **Correzione proposta**: portare il volume a una dimensione proporzionata al lancio (Railway lo
  permette senza fermo) e mettere un allarme sull'uso del disco. In `docs/DB-GROWTH.md` la crescita
  attesa per tabella, da confrontare.
- **Sforzo**: minimo (impostazione) più l'allarme.

### S-009 — Nell'ambiente che diventerà produzione ci sono un servizio di carico e gli account di prova
**MEDIO · VERIFICATO (Railway, solo nomi) · APERTO**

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
**BASSO · PLAUSIBILE · APERTO**

- **Dove**: `ghcr.io/railwayapp-templates/timescale-postgis-ssl:pg16-ts2.13`.
- **Perché PLAUSIBILE**: TimescaleDB 2.13 è di fine 2023; non ho potuto consultare da qui l'elenco
  delle vulnerabilità note per quella versione. PostgreSQL 16 riceve correzioni minori a ogni
  trimestre, e un'etichetta ferma non le prende.
- **Correzione proposta**: aggiornare l'immagine prima del lancio, con un backup subito prima e una
  prova delle migrazioni sulla versione nuova.
- **Sforzo**: piccolo, ma con finestra di manutenzione.

### S-011 — File estranei tracciati nella radice del repository
**BASSO · VERIFICATO · APERTO**

- **Dove**: `index.html` (37 KB, una pagina statica di prova), `finita.png` e `icone-lettura.png`
  (schermate di banco con dati inventati, niente di personale), e un file di 1,7 KB il cui nome è un
  frammento di codice Java (`orkout.startTime().isAfter(window.end())|…`), creato per sbaglio da un
  comando di shell.
- **Correzione proposta**: rimuoverli.
- **Sforzo**: minimo.

### S-012 — Il tetto di 8 KB sul webhook pubblico si aggira con un percorso codificato, e il processo si spegne senza login
**ALTO · VERIFICATO (banco con filtro, controller e flag JVM veri; codice riletto) · APERTO — si chiude con la rimozione di Strava (S-021)**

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
**MEDIO · VERIFICATO (banco: 1.500 tentativi in 4 s, nessun 429) + PLAUSIBILE (effetto su Strava) · APERTO — si chiude con la rimozione di Strava (S-021)**

- **Dove**: `StravaWebhookController.java:81`: il controllo dell'id viene prima di ogni limite; id
  sbagliato 403, id giusto 400/200.
- **Scenario**: trovato l'id, un `update` falso per un atleta collegato fa cancellare l'attività
  importata **prima** di riscaricarla (`StravaSyncService.java:205-208`); se lo scaricamento fallisce
  la cancellazione resta. Con l'id si possono anche riempire la coda e la quota Strava condivisa.
- **Correzione proposta**: la rimozione di Strava.

### S-014 — Upload `.FIT`: i file si leggono in memoria prima di controllarne la dimensione
**MEDIO · PLAUSIBILE (codice e aritmetica, non eseguito) · APERTO**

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
**MEDIO · PLAUSIBILE (aritmetica, immagine non costruita) · APERTO**

- **Dove**: `ProfilePhotoService.java:67` (`MAX_DECODED_PIXELS = 50 M`), mentre si conservano 256 px.
- **Scenario**: un'immagine appena sotto il tetto sono ~200 MB decodificati (4 byte per pixel), ~400
  MB in RGBA a 16 bit per canale: due caricamenti insieme bastano per l'`OutOfMemoryError`.
- **Correzione proposta**: decodificare già ridotta (`ImageReadParam.setSourceSubsampling`) oppure
  abbassare il tetto a 12–16 MP, e un semaforo che lasci decodificare una o due immagini alla volta.
- **Sforzo**: piccolo.

### S-016 — Gli errori del client diventano 500 con una traccia ERROR, anche sul webhook pubblico
**BASSO · VERIFICATO (MockMvc sul controller e sui gestori veri; codice riletto) · APERTO**

- **Dove**: `GlobalApiExceptionHandler.java:53` e `GlobalMvcExceptionHandler.java:93` prendono
  `Exception.class`: JSON malformato, `Content-Type` sbagliato, parametro mancante → 500 e
  `ERROR Unhandled exception`.
- **Impatto**: chiunque può riempire i log e sporcare il tasso di 5xx che si guarda per capire se
  l'app sta bene (la tabella in cima conta anche questi).
- **Correzione proposta**: 400 con log a livello info per `HttpMessageNotReadable`,
  `HttpMediaTypeNotSupported`, `MissingServletRequestParameter`, `ServletRequestBinding`.
- **Sforzo**: piccolo.

### S-017 — `from` con `{x}` su `/appearance` dà 500
**BASSO · VERIFICATO (codice riletto) · APERTO**

- **Dove**: `AppearanceController.java:55`: `"redirect:" + safeReturnPath(from)`, e `safeReturnPath`
  (`:70-81`) accetta le graffe; `RedirectView` le prende per variabili del modello e lancia
  `IllegalArgumentException`. Solo l'atleta stesso può provocarlo (POST con CSRF).
- **Correzione proposta**: rifiutare `{` e `}` in `safeReturnPath`.
- **Sforzo**: minimo.

### S-018 — Gli accessi falliti non lasciano traccia
**BASSO · VERIFICATO (ricerca nel codice) · APERTO**

- **Dove**: `SecurityConfig.java:240-243`: il gestore del fallimento reindirizza e basta; il log
  SECURITY registra solo quando scatta il limitatore. Un tentativo lento di indovinare la password
  di un account non lascia niente.
- **Correzione proposta**: registrare l'evento con lo pseudonimo dell'email (`pseudonym()` c'è già in
  `LoginThrottleFilter`) e l'IP.
- **Sforzo**: piccolo.

### S-019 — `spring.session.timeout=30m` non fa niente
**BASSO · VERIFICATO (nessuna dipendenza `spring-session` nel `pom.xml`) · APERTO**

- **Dove**: `application.properties:50`. Il timeout in vigore è quello di Tomcat
  (`server.servlet.session.timeout`), che per caso vale anch'esso 30 minuti: cambiare questa riga non
  cambierebbe niente.
- **Correzione proposta**: rinominare la proprietà.
- **Sforzo**: minimo.

### S-020 — Catena di fornitura della CI e delle immagini
**BASSO · VERIFICATO (lettura dei file) · APERTO**

- **Dove**: `ci.yml:33,40,55` fissa le action per etichetta (`@v4`), `mobile.yml` per SHA;
  `mobile.yml:31` dà `contents: write` a tutto il job, anche sulle pull request, mentre girano `npm` e
  `gradle` (codice di terzi): serve solo al passo di pubblicazione. Le immagini di base del
  `Dockerfile` sono fissate per etichetta, non per digest.
- **Correzione proposta**: SHA e digest; il passo di pubblicazione in un job suo, l'unico con il
  permesso di scrittura.
- **Sforzo**: piccolo.

### S-021 — La rimozione di Strava
**Voce di lavoro, non un difetto · decisa (2026-09-23) · APERTO**

- «Strava andrà tolto». Chiude S-012 e S-013, e con loro il codice più esposto dell'applicazione:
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

---

## Cosa non ho potuto verificare (giro 1)

- **Il database di produzione dall'interno**: righe per tabella, indici non usati, piani di
  esecuzione, account presenti. Si potrebbe fare solo con la password (tramite il proxy pubblico o
  `railway connect`), e la regola del giro è di non leggere valori segreti. Da fare con l'operatore
  presente, se serve.
- **Il valore di `APP_AI_CHAT_MODEL`**, da cui dipendono tutte le cifre in € delle chiamate al
  modello.
- **Il valore di `DB_URL`**: se punta al proxy pubblico invece che alla rete privata, S-003 non si
  chiude togliendo il proxy.
- **Backup del database**: Railway non espone in sola lettura la politica dei backup del volume.
- **Le prove d'integrazione**: qui non c'è Docker, quindi le IT le ho viste solo nei log della CI.
