# Audit di sicurezza — settembre 2026

> **Archivio — fotografia del 22/09/2026, non aggiornata.** Lo stato vero della sicurezza è nel
> registro `docs/lavoro/SCAN-PRODUZIONE.md`. Il confronto voce per voce fra questo documento e il
> registro non è ancora stato fatto: è il primo passo del giro 2 dello scan.

Audit completo della repository, in sola lettura: **nessun file di codice è stato modificato**.
L'unico file creato è questo.

Condotto su `main` a `7048b5e`, con il working tree che conteneva una sola modifica non committata
(`GarminFitParser.java`, rimozione di una riga vuota — nessuna rilevanza di sicurezza).

> **Stato al 2026-09-20 — remediation completata, due voci aperte per scelta.** Chiusi con codice,
> prova e documentazione: **C-1**, **C-2**, **A-1**, **A-2**, **A-3** (codice allineato
> all'informativa), **A-4**, **M-1**, **M-2**, **M-3**, **M-4**, **M-5**, **M-6**, **M-7**, **M-8**,
> **M-9**, **M-10**, **M-11**, **M-13**, **B-1**…**B-10**, **B-12** (`.dockerignore` e checksum; le
> immagini restano su tag, vedi B-12).
>
> **Aperti**, e nessuno dei due si chiude scrivendo codice: **B-11**, la cifratura a riposo, che
> vuole una dichiarazione scritta del fornitore — nel frattempo la riga di `docs/SPEC.md` è stata
> corretta e dice che non è verificata; e il residuo di **M-7** per una seconda istanza, che vuole
> una riga di quota nel database e non serve finché l'istanza è una. Entrambi in
> `docs/FUTURE_IMPL.md` §4, con cosa fare e cosa succede se non si fa.
>
> **M-9 va letto insieme alla sua nota**: la CVE resta aperta finché non si va a Spring AI 2.0.1
> (cioè Spring Boot 4); quello che è chiuso è la sua raggiungibilità, perché ogni `@Tool` adesso
> rifiuta un contesto senza atleta. Il dettaglio di ogni chiusura è in `docs/DECISIONS.md` («La
> remediation dell'audit di sicurezza», primo e secondo lotto).

**Rapporto con le revisioni precedenti.** `docs/SECURITY-REVIEW.md` contiene già tre passate, l'ultima
sull'intero `main` a `7c90c32`. Da allora sono passati **111 commit**. Questo audit non ripete quelle
passate: dove confermano, lo dico in una riga; il contributo sta in ciò che è cambiato nel frattempo,
in ciò che quelle passate non avevano guardato, e in due punti dove **un documento afferma qualcosa
che il codice non fa**.

**Metodo.** Nove aree analizzate in parallelo (A–I), poi consolidate e deduplicate. Ogni finding è
stato riletto lungo l'intero percorso chiamante prima di entrare qui; quelli che non reggevano sono
stati scartati, e due affermazioni di agenti si sono rivelate sbagliate e sono corrette più sotto.
Dove ho potuto **misurare invece di stimare**, l'ho fatto: l'occupazione di heap del parser FIT e il
comportamento del sanificatore HTML sono numeri eseguiti, non dedotti.

---

## 1. Mappa della superficie d'attacco

### 1.1 Stack e deploy

| | |
|---|---|
| Linguaggio / runtime | Java 21, thread virtuali abilitati |
| Framework | Spring Boot **3.5.16** (ultima release OSS della linea 3.5), Spring Security 6.5.11 |
| Presentazione | Thymeleaf + HTMX 2.0.4, **nessun SPA, nessun build step**, tutto self-hosted |
| Persistenza | PostgreSQL + TimescaleDB + pgvector, Flyway (84 migrazioni), `ddl-auto=validate` |
| AI | Spring AI 1.1.8 → OpenAI (`gpt-4o-mini`, `text-embedding-3-small`) |
| Altro | Garmin FIT SDK 21.205.0, Caffeine, commonmark, OWASP java-html-sanitizer |
| Build | Maven, Dockerfile multi-stage, utente non root (uid 1001), `-Xmx512m` |
| Deploy | **Due percorsi documentati**: Railway (§6 di `DEPLOYMENT.md`) e VPS con Caddy (`compose.yml`) — *dal 2026-09-17 solo Railway: il secondo percorso, `compose.yml`, `compose.dev.yml` e `deploy/Caddyfile` sono stati cancellati* |

Dimensioni: 355 sorgenti Java main, 301 test, 73 template, 32 repository, 108 servizi, 42 controller.

**Topologia.** Caddy pubblica 80/443 e inoltra solo a `app:8080`. PostgreSQL e la porta di management
9091 non sono pubblicate. La JVM gira con `-XX:+ExitOnOutOfMemoryError` — dettaglio che diventa
importante nel finding **C-2**.

### 1.2 Punti di ingresso esterni

**129 mapping HTTP su 42 controller.** La forma è coerente e volutamente conservativa: **37 `@GetMapping`
in sola lettura, 92 `@PostMapping` per tutto ciò che cambia stato**. Ho enumerato tutti i GET: nessuno
crea, modifica, cancella, invia o spende. Il caso più delicato è gestito esplicitamente —
`ChatController` accetta `?ask=` ma non invia, perché «un GET non deve mai spendere una chiamata a
pagamento: un browser può seguirlo senza che nessuno l'abbia chiesto».

| Superficie | Autenticazione | Controllo |
|---|---|---|
| `/`, `/login`, `/login/throttled`, `/register`, `/privacy-policy`, `/terms` | **nessuna** | throttle su login e registrazione (per IP) |
| `/css/**`, `/js/**`, `/vendor/**`, `/fonts/**`, `/img/**`, `/manifest.json`, `/favicon.*`, `/error/**` | **nessuna** | asset statici nel jar |
| `GET /webhooks/strava` | **nessuna** | `hub.verify_token`, confronto a tempo costante, **nessun rate limit** |
| `POST /webhooks/strava` | **nessuna**, **esente da CSRF** | rate limit globale + `subscription_id` |
| tutto il resto (≈113 mapping) | sessione | `.anyRequest().authenticated()` + ownership nella query |
| `/actuator/**` su :9091 | nessuna, **ma solo su quella porta** | `AND(toAnyEndpoint(), getLocalPort()==9091)`, non pubblicata |

**Ingressi non HTTP:** 6 job `@Scheduled` (poller import FIT, watchdog, poller eventi Strava, purghe e
insight notturni), 5 `@EventListener`, 1 `@Async` (`SelfReportNotes` — vedi **C-1**), e la
registrazione della subscription Strava all'avvio.

### 1.3 Identità e tenancy

Modello **single-tenant per atleta**: non esistono organizzazioni né team. L'identità viene
esclusivamente dal `SecurityContext` via `CurrentUserProvider` → `CurrentUser(UUID id, email,
displayName, Role)`. Ruoli: `USER` / `ADMIN`, ma **non esiste alcun `@PreAuthorize`, `hasRole` o `th:if`
che verifichi `ADMIN`** — non c'è superficie privilegiata, quindi non c'è escalation verticale possibile.

Il confine dei dati è **dentro la query**: 56 finder derivati con vincolo `...UserId...` più 52 predicati
`user_id = ?` nel SQL nativo. Verificato: nessun controller accetta un'identità dal client (grep su
`userId`, `athleteId`, `ownerId`, `tenantId`, `role`, `isAdmin` come parametri di richiesta → **zero
risultati**).

**Stato dell'account.** Ogni registrazione nasce `PENDING` e **non può accedere** finché un operatore
non scrive `ACTIVE` a mano (`UserAccount.java:238`, `AuthController.java:118`). Myono è oggi una beta
chiusa. Questo **abbassa realmente la severità di ogni finding che richiede autenticazione**, e l'ho
tenuto in conto in tutta la classificazione: l'attaccante autenticato non è "chiunque su Internet", è
un beta tester attivato o una sessione rubata. Al lancio pubblico quelle severità salgono di un
gradino.

### 1.4 Dati sensibili e segreti

**Dati.** Peso, misure corporee, percentuale di grasso, sesso, infortuni e dolori, pasti e nutrizione,
sedute di allenamento, check-in quotidiani, conversazioni con il coach, file `.FIT` **con traccia GPS**,
foto profilo. Sotto GDPR è in larga parte categoria particolare (art. 9). *Nota:* `CyclePhase` **non**
è il ciclo mestruale — è la fase di periodizzazione (`BASE`/`BUILD`/`PEAK`/`TAPER`); l'applicazione non
raccoglie dati mestruali.

**Segreti.** Tutti da variabile d'ambiente con default vuoto: `DB_PASSWORD`, `OPENAI_API_KEY`,
`STRAVA_CLIENT_ID`, `STRAVA_CLIENT_SECRET`, `STRAVA_WEBHOOK_VERIFY_TOKEN`,
`STRAVA_TOKEN_ENCRYPTION_KEY`. `.env` è in `.gitignore` e **non è mai stato committato** (verificato
sull'intera history). `.idea/` non è tracciato. I file `.FIT` reali in `data/` non sono tracciati; le
tre fixture `.fit` committate sono **sintetiche** — le ho decodificate: zero punti GPS,
`manufacturer=255`, nessun numero di serie, timestamp tondi.

---

## 2. Sintesi esecutiva

Questa è una base di codice **matura sul piano della sicurezza**, e va detto prima dei finding perché
è il contesto che li rende leggibili: deny-by-default reale, ownership dentro la query senza
eccezioni raggiungibili, CSRF ovunque tranne un endpoint macchina, CSP stretta senza `unsafe-inline`,
token Strava in AES-GCM con IV casuale per chiamata, BCrypt 12, zero SQL injection, zero XSS
sfruttabile, zero SSRF. Tre revisioni precedenti hanno fatto un lavoro serio e i guardrail che hanno
lasciato (`PublicPathsTest`, `UnescapedHtmlTest`, `CacheKeyTenantTest`) funzionano davvero.

**I rischi che contano sono tre, e nessuno è una vulnerabilità classica.**

1. **Una completion a pagamento sfugge a tutti i tetti di spesa** perché è etichettata come
   embedding, dietro un endpoint senza rate limit. È l'unico punto dove il controllo dei costi —
   il rischio che questo progetto ha preso più sul serio di ogni altro — non c'è.
2. **Un upload `.FIT` da ~7 MB esaurisce l'heap e termina il processo.** Il tetto di sicurezza è
   configurato a un valore **aritmeticamente irraggiungibile**: servirebbero 641 MB di heap per
   arrivare a valutarlo, e l'heap è 512 MB. Misurato, non stimato.
3. **Il webhook Strava, non autenticato, cancella definitivamente dati** su indicazione del body.
   Rischio già dichiarato e accettato in `DEPLOYMENT.md`; il contributo qui è mostrare che la
   barriera che lo rendeva accettabile — un `subscription_id` trattato come segreto — non lo è.

Sotto, tre punti in cui **la documentazione afferma il falso**: l'informativa privacy promette che il
nome dell'atleta non raggiunge OpenAI (lo raggiunge), un javadoc dichiara un `SameSite` che non viene
impostato, e un test il cui nome promette di verificarlo non lo verifica. Per un progetto la cui
regola numero uno è che la documentazione non menta, sono findings a pieno titolo.

---

## 3. Findings

Ogni voce è marcata **CONFERMATA** (ho letto o eseguito l'intero percorso) o **DA VERIFICARE** (dipende
da configurazione o runtime che non ho potuto ispezionare, e in quel caso dico esattamente cosa
controllare).

---

### CRITICO

#### C-1 — Una completion a pagamento è registrata come embedding, dietro un endpoint senza rate limit

**Severità: Critico.** È l'unico punto dell'applicazione dove una chiamata a `gpt-4o-mini` sfugge
**contemporaneamente** al tetto per atleta, al tetto di piattaforma e a ogni rate limiter. Il controllo
della spesa è la difesa che questo progetto ha costruito con più cura — un ledger, quattro tetti, una
metrica `ai.refusals`, un `AiCallMeteringTest` che fallisce la build se un servizio chiama il modello
senza nominare il budget — e questo è il buco in mezzo.

**File:riga** — `src/main/java/app/myono/service/SelfReportNotes.java:118-130`, raggiunto da
`src/main/java/app/myono/service/DailyCheckInService.java:157-159` via
`src/main/java/app/myono/controller/DailyCheckInController.java` (`POST /check-up`, `POST /check-in`).

```java
// SelfReportNotes.java:118-130 — l'unico cancello e' il semaforo di concorrenza
if (!budget.tryAcquireCallSlot()) { ... return; }
try {
    java.util.UUID callId =
            budget.recordCall(userId, AiBudgetGuard.UNCAPPED_PREFIX + "self-report");
    var response = client.prompt()
            .system(language.instructionFor(userId) + EXTRACTION_PROMPT)
            .user(text)
            .call()          // <-- completion vera, fatturata
            .chatResponse();
```

`UNCAPPED_PREFIX` vale `"embed:"` (`AiBudgetGuard.java:156`) ed è escluso dal conteggio sia del tetto
per atleta sia del tetto di piattaforma (`AiBudgetGuard.java:260`, `:292`, `:395`). Non c'è
`checkAllowance`, non c'è `reserve`, e `DailyCheckInController` **non ha alcun rate limiter**
(verificato: grep su `rateLimiter`/`tryConsume` in quel file → zero risultati).

**L'invariante che viene rotta.** `UNCAPPED_PREFIX` non è sbagliato in sé: `MemoryService.java:160` e
`:190` lo usano correttamente per veri `model.embed(...)`, e il commento accanto spiega perché è
sicuro — *«A recall only happens inside a completion, and completions are what the daily cap counts —
so capping those bounds these too»*. La regola è: **scoperto va bene solo perché sta sempre dietro
qualcosa di coperto.** `SelfReportNotes` la rompe due volte: è una completion, non un embedding, e il
suo chiamante `/check-in` non spende nulla di contato (verificato: `DailyCheckInService` non nomina mai
`budget`). Il javadoc della classe afferma *«It cannot be looped either: it only ever runs behind an
act that is itself rate-limited»* — falso per questo chiamante.

**Scenario d'attacco.** Un beta tester attivato, o chi ne abbia rubato la sessione, prende cookie e
token CSRF e cicla:

```
POST /check-in
sleepQuality=3&fatigueLevel=3&sorenessLevel=1&stressLevel=3&motivationLevel=3&feedback=<2000 caratteri>
```

Ogni POST fa un upsert sulla stessa riga e lancia `readAndRemember` in `@Async`: **la risposta HTTP
torna subito**, quindi l'attaccante non aspetta il modello. Con i thread virtuali abilitati l'unico
freno è il `Semaphore(20)`.

**Impatto e stima economica.** Prompt ~430 token più fino a 2.000 caratteri scelti dall'utente ≈ 1.000
token di input; output ~30 token. A listino `gpt-4o-mini` ($0,150/1M input, $0,600/1M output) →
**$0,00017 a chiamata**. Throughput = 20 permessi / latenza:

| Latenza per chiamata | Chiamate/ora | **Costo/ora** | Costo/giorno |
|---|---|---|---|
| 0,8 s | 90.000 | **$15,3** | $367 |
| 1,5 s | 48.000 | **$8,2** | $197 |

Contro l'aspettativa scritta in `AiBudgetGuard` (*«a few euros a month»*), e **senza che nessun
contatore se ne accorga**: né la barra dell'atleta, né il tetto di piattaforma, né l'allarme
`securityLog.warn("AI platform daily cap reached")`. Il danno collaterale è peggiore della bolletta: i
20 permessi sono gli stessi di chat, commenti della home e lettura foto, quindi per tutta la durata
dell'abuso **ogni altro atleta riceve `chat.error.busy`**.

**Remediation.**
1. In `SelfReportNotes.java:124` togliere `UNCAPPED_PREFIX` e far passare la chiamata da
   `budget.reserve(userId, "self-report")`, così che entrambi i tetti la vedano.
2. Aggiungere in `DailyCheckInController` lo stesso `rateLimiter.tryConsume(...)` già usato da
   `ImportController:95`.
3. Rendere meccanica l'invariante: un test nello stile di `AiCallMeteringTest` che fallisca se un
   `recordCall(UNCAPPED_PREFIX + …)` sta accanto a un `client.prompt()` anziché a un `model.embed()`.
   La regola oggi è scritta in un commento di `MemoryService` e non è imposta da niente.

**CONFERMATA** — percorso letto per intero, dal controller al ledger.

---

#### C-2 — Il tetto del parser FIT è aritmeticamente irraggiungibile: un upload da ~7 MB termina il processo

**Severità: Critico.** Un singolo upload uccide la JVM, e il meccanismo di retry lo rifà da solo fino a
tre volte. Non serve un file costruito ad arte: basta un file grande.

**File:riga** — `src/main/java/app/myono/service/fit/GarminFitParser.java:76-110`, `Dockerfile:79`,
`src/main/java/app/myono/service/ImportJobPoller.java:104-107,135-141`.

```java
private FitMessages decode(Path file) {
    try (InputStream in = Files.newInputStream(file)) {
        return new FitDecoder().decode(in);   // tutto il file materializzato in heap, qui
    } ...
}

private List<ParsedSample> readSamples(FitMessages messages, Path file) {
    List<RecordMesg> records = messages.getRecordMesgs();
    if (records.size() > maxSamples) {        // il controllo arriva una riga troppo tardi
        throw new FitParsingException(...);
```

Il commento sopra dichiara che il conteggio dei campioni è limitato «perché il parsing gira su input
non fidato». Il limite però è valutato **dopo** che `FitDecoder.decode` ha costruito l'intera
`List<RecordMesg>`. `FitFileValidator` controlla solo l'estensione e i quattro byte magici.

**Misurato, non stimato.** Ho decodificato la fixture reale `cycling-no-power.fit` con lo stesso SDK
(`com.garmin:fit:21.205.0`), misurando l'heap trattenuto con GC forzata prima e dopo:

```
file = 51.441 byte, records = 2.700   ->  19,1 byte per record sul filo
heap trattenuto = 3,5 MB              ->  1.345 byte di heap per RecordMesg
```

Da cui, con `-Xmx512m` (`Dockerfile:79`):

| | |
|---|---|
| Record che stanno nell'heap | 512 MB / 1.345 B ≈ **399.000** |
| Dimensione del file che li produce | **≈ 7,3 MB** |
| Tetto configurato `app.import.max-samples` | **500.000** record |
| Heap necessario per **arrivare a valutare** il tetto | **641 MB** |

**Il tetto non può scattare.** Per raggiungere 500.000 record servono 641 MB di heap; l'heap è 512 MB.
La JVM muore sempre prima della riga che dovrebbe proteggerla. Il limite multipart è 25 MB per file e
20 file per richiesta — più di tre volte quanto basta.

**Scenario d'attacco.** Un atleta attivato carica su `POST /import` un `.fit` da 8 MB.
`Dockerfile:79` imposta `-XX:+ExitOnOutOfMemoryError`: l'`OutOfMemoryError` **termina il processo**,
non il thread, e `ImportJobPoller:104` cattura solo `RuntimeException`, quindi nulla lo intercetta. Al
riavvio la riga resta `RUNNING`; `requeueStuckJobs` gira ogni 120 s e dopo `STUCK_AFTER = 10 min` la
rimette in coda, fino a `app.import.max-attempts=3`. **Un file = fino a tre terminazioni complete del
processo.** Con 20 file per richiesta e 10 richieste/ora, un solo account ne mette in coda 200 all'ora.

**Impatto.** Non è una bolletta: è **indisponibilità totale del servizio per tutti gli atleti**, a
ripetizione. Le sessioni vivono in memoria, quindi ogni crash disconnette chiunque non abbia un
dispositivo ricordato. Dall'esterno è indistinguibile da un memory leak finché qualcuno non guarda la
coda. Costo per l'attaccante: zero. **E non serve un attaccante**: un file legittimo abbastanza lungo
produce lo stesso esito, il che rende questo tanto un difetto di disponibilità quanto di sicurezza.

**Remediation.**
1. Sostituire `FitDecoder.decode(in)` con l'API a listener dell'SDK (`Decode` + `MesgBroadcaster` +
   `RecordMesgListener`), incrementando un contatore e lanciando `FitParsingException` **appena**
   supera `maxSamples`, senza mai tenere la lista intera in memoria.
2. Ricalibrare `app.import.max-samples` su un valore che l'heap possa raggiungere — meglio ancora,
   derivarlo da `Runtime.maxMemory()`, così che non torni irraggiungibile al prossimo cambio di `-Xmx`.
3. Abbassare il tetto di dimensione per i `.fit`: un file legittimo di due ore sta sotto 1 MB, e 25 MB
   è il limite multipart generico, non una scelta su questo formato.
4. Non rimettere in `RUNNING` un job che ha già terminato il processo una volta.

**CONFERMATA** — il difetto di ordine (cap dopo la decodifica) è letto nel codice; i numeri sono
misurati con l'SDK reale. Non ho eseguito l'exploit contro un'istanza viva: il margine è di 3,4× sul
file da 25 MB, quindi la conclusione regge con ampiezza, ma la dimensione minima esatta va confermata
su staging.

---

### ALTO

#### A-1 — Il webhook Strava, non autenticato, cancella definitivamente dati su indicazione del body

**Severità: Alto.** Endpoint `permitAll` ed esente da CSRF, che accetta l'identità della vittima dal
body e provoca perdita di dati irreversibile. Non è Critico solo perché richiede di indovinare un
intero.

**File:riga** — `src/main/java/app/myono/controller/StravaWebhookController.java:49-71` →
`src/main/java/app/myono/service/strava/StravaSyncService.java:141-165` e `:256-269`.

```java
// StravaWebhookController.java:63 — l'unica barriera
if (!subscription.registered() || event.subscriptionId() != subscription.id()) {
    return ResponseEntity.status(403).build();
}
...
sync.acceptWebhook(event.ownerId(), ...);   // :70 — owner_id viene dal body

// StravaSyncService.java:145-165
StravaConnection connection = connections.findByAthleteId(athleteId).orElse(null);
if (connection == null) { return; }
if ("athlete".equals(objectType)) {
    if (authorizationWithdrawn) {
        forget(connection, "authorization withdrawn on Strava");   // :151
    }
    return;
}
if ("delete".equals(aspectType)) {
    deleteImported(connection.userId(), objectId);                 // :162
```

`forget()` (`:256-269`) esegue in transazione `activityService.deleteAllFromSource(userId, SOURCE)` +
`connections.forgetEvents(...)` + `connections.delete(userId)`.

**Scenario d'attacco.** Chiunque su Internet, senza account:

1. Legge l'id Strava della vittima dal profilo pubblico (`strava.com/athletes/<id>` — è nell'URL).
2. Enumera `subscription_id`. La difesa è un rate limiter **globale** (`"webhook:strava"`, 300/min):
   ~432.000 tentativi/giorno, e ogni tentativo sbagliato restituisce un 403 pulito — **un oracolo
   perfetto**. Gli id di subscription Strava sono interi sequenziali a 6–7 cifre; non sono un segreto
   (l'applicazione stessa li scrive in chiaro nei log a INFO, `StravaWebhookRegistrar:116,130,137,144`).
3. Invia:

```
POST /webhooks/strava
{"object_type":"athlete","aspect_type":"update","owner_id":<id vittima>,"object_id":1,
 "subscription_id":<N>,"event_time":1758000000,"updates":{"authorized":"false"}}
```

**Impatto.** Tutte le attività importate da Strava della vittima cancellate e la connessione rimossa.
**In buona parte irreversibile**: al riaggancio `syncConnection` (`:278-280`) rilegge solo gli ultimi
30 giorni, quindi lo storico più vecchio è perso. Con `{"object_type":"activity","aspect_type":
"delete"}` si cancella una singola attività mirata. Un solo `subscription_id` indovinato vale per
**tutti** gli atleti del deployment, perché la subscription è una per applicazione.

**Contesto onesto: il rischio è già dichiarato e accettato.** `DEPLOYMENT.md:646-649` lo scrive:
*«A known residual hardening item remains around destructive Strava webhook events (`delete` and
`authorized=false`): they are not currently confirmed through a separate provider lookup… This is an
accepted residual risk for now and should be revisited before a higher-risk/public-scale launch.»*
Il contributo di questo audit non è la scoperta, è la **quantificazione**: l'analisi dà per scontato
che `subscription_id` sia una barriera, mentre è enumerabile in ore grazie all'oracolo 403/200 e
all'assenza di throttling per sorgente. È l'elemento che può cambiare la valutazione del rischio
residuo, e lo segnalo perché la decisione di accettarlo è stata presa con un'altra stima del costo.

**Remediation.** Il punto non è irrobustire l'id, è che un payload non firmato non deve innescare
un'azione distruttiva:
1. Far sì che i due rami distruttivi **confermino il fatto con una lettura all'API Strava** usando il
   token dell'atleta, prima di cancellare: `client.refresh(...)` che risponde 401 ⇒ revoca reale;
   `client.activity(token, objectId)` che risponde 404 ⇒ cancellazione reale. Il commento a
   `StravaSyncService:143` dice già *«the worker still fetches authoritative data with the token»* —
   vale per `create`/`update`, non per questi due.
2. In subordine o in aggiunta: esporre il callback su un path con un segmento segreto ad alta entropia
   (`/webhooks/strava/<random a 128 bit>`), registrato presso Strava tramite `StravaWebhookRegistrar`,
   dato che Strava consegna esattamente all'URL registrato.
3. Rendere il rate limit per `owner_id` oltre che globale.

**CONFERMATA** — percorso letto per intero da tre analisi indipendenti e riverificato direttamente.

---

#### A-2 — L'header `Forwarded` (RFC 7239) è falsificabile: il throttle di login si aggira e il log di sicurezza si avvelena

**Severità: Alto.** Annulla l'unico controllo anti-brute-force sull'unico endpoint non autenticato che
porta dentro, e rende non attendibile la traccia d'audit che dovrebbe rilevarlo.

**Questo finding corregge due analisi.** Due delle nove aree hanno riportato lo stesso effetto
attribuendolo a `X-Forwarded-For`. **Quella via è chiusa**: la documentazione ufficiale di Caddy dice
che `reverse_proxy` gestisce esattamente tre header (`X-Forwarded-For`, `-Proto`, `-Host`) e che
*«by default, the proxy will ignore their values from incoming requests, to prevent spoofing»*. Senza
`trusted_proxies`, un `X-Forwarded-For` inviato dal client viene scartato. La via aperta è un'altra, e
nessuna delle due analisi l'aveva isolata correttamente.

**File:riga** — `src/main/java/app/myono/util/ClientIpResolver.java:19-22`,
`src/main/java/app/myono/security/LoginThrottleFilter.java:71-81`,
`src/main/java/app/myono/controller/AuthController.java:99-103`, `deploy/Caddyfile`,
`src/main/resources/application.properties` (`server.forward-headers-strategy=framework`).

```java
public String resolve(HttpServletRequest request) {
    String remoteAddr = request.getRemoteAddr();
    return remoteAddr != null ? remoteAddr : "unknown";
}
```

Il javadoc sopra afferma che questo è sicuro perché *«we must not parse the header ourselves: doing so
would trust a value the client can freely set»*. Il ragionamento è giusto e la conclusione no: con
`forward-headers-strategy=framework` è **Spring** a parsarlo, e Spring non ha alcuna nozione di proxy
fidati.

**La catena, verificata a livello di bytecode** (`spring-web-6.2.19.jar`):

```
ForwardedHeaderUtils.parseForwardedFor:
   33: ldc  #13   // String "Forwarded"        <-- letto PER PRIMO, ha la precedenza
   35: invokevirtual HttpHeaders.getFirst
   52: invokestatic  StringUtils.tokenizeToStringArray
   55: iconst_0                                 <-- elemento piu' a sinistra
  ...
  205: ldc  #164  // String "X-Forwarded-For"   <-- solo come ripiego
  227: iconst_0
```

e `ForwardedHeaderFilter$ForwardedHeaderExtractingRequest` sovrascrive `getRemoteAddr()`,
`getRemoteHost()`, `getRemotePort()`, `getScheme()` e `getServerName()` con i valori così ottenuti.

**Caddy non tocca l'header `Forwarded`.** Non è fra i tre che gestisce, quindi lo inoltra verbatim;
Spring lo legge con precedenza su `X-Forwarded-For`. La protezione di Caddy su `X-Forwarded-For` è
irrilevante, perché quel ramo non viene nemmeno raggiunto.

**Scenario d'attacco.** Password guessing contro un account noto, con un header diverso a ogni
tentativo:

```
POST /login
Forwarded: for=198.51.100.7
username=mario@example.com&password=...
```

`LoginThrottleFilter:76-77` costruisce le chiavi `login:ip:198.51.100.7` e
`login:ip-email:198.51.100.7|mario@example.com`: ogni tentativo apre bucket nuovi e **nessuno dei due
limiti scatta mai**. Lo stesso vale per `register:ip:` (`AuthController:99`).

**Impatto.** Brute force e credential stuffing illimitati contro BCrypt-12. Non esiste verifica email
né blocco account, quindi l'unico freno residuo è il costo CPU dell'hash — che diventa esso stesso un
vettore: ~250 ms di CPU per tentativo su un container con heap 512 MB significa che una manciata di
richieste concorrenti satura il processore e rallenta ogni pagina per tutti. In più
`securityLog.warn("Login rate limit exceeded ip={}", ip)` registra un IP scelto dall'attaccante: la
traccia che dovrebbe identificarne l'origine è scrivibile da lui. Effetto collaterale che peggiora le
cose: i bucket stanno in una Caffeine con `maximumSize(100_000)`, quindi ruotare IP falsi **sfratta i
bucket legittimi**, azzerando i contatori di chi attacca davvero da un IP solo.

**Remediation.**
1. Nel `Caddyfile`, dentro il blocco `reverse_proxy`: `header_up -Forwarded` per eliminare l'header
   che Caddy altrimenti ignora, e `header_up X-Forwarded-For {remote_host}` per sostituire anziché
   accodare. In alternativa `servers { trusted_proxies static private_ranges }` nel blocco globale.
2. **Difesa in profondità lato applicazione**, che è la parte che manca davvero: un solo file di
   deploy non deve reggere da solo un controllo di sicurezza, e su Railway quel file non è nemmeno in
   gioco. `ClientIpResolver` dovrebbe scartare gli elementi non attendibili in testa alla catena, o
   leggere l'ultimo hop.
3. Il test che manca è descritto dal commento stesso: inviare sei `POST /login` con un `Forwarded`
   falsificato e pretendere un 429. Oggi `LoginThrottleFilterTest:47` **mocka** `ClientIpResolver`,
   quindi nessun test copre questo percorso.

**CONFERMATA** per il lato Spring (bytecode) e per il fatto che Caddy non gestisce `Forwarded`
(documentazione ufficiale). **DA VERIFICARE** l'ultimo anello su ciascun ambiente reale, perché non ho
potuto eseguire il proxy: `curl -H 'Forwarded: for=198.51.100.7' https://<dominio>/login -d '...'`
ripetuto 40 volte con valori diversi; se non arriva mai un 429, è confermato in produzione. Va rifatto
**separatamente su Railway**, il cui edge proxy non è Caddy e per il quale le fonti pubbliche si
contraddicono sul trattamento di questi header.

---

#### A-3 — Il nome dell'atleta raggiunge OpenAI, mentre l'informativa privacy dichiara il contrario

**Severità: Alto.** La gravità non è tecnica: è che un identificatore diretto viaggia **attaccato a
dati di categoria particolare** (peso, BMI, grasso corporeo, sesso, infortuni dalle note) verso un
responsabile extra-SEE, e il documento su cui l'interessato ha prestato consenso esplicito ex art. 9.2.a
dice che quel dato non parte.

**File:riga** — `src/main/java/app/myono/service/CoachPrompt.java:272`, contro
`src/main/resources/templates/legal/privacy-policy-it.html` punto 5.

```java
// CoachPrompt.java:271-272
StringBuilder context = new StringBuilder("\nATHLETE\n");
context.append("- Name: ").append(profile.displayName()).append('\n');
```

Il javadoc dello stesso metodo, nove righe sopra, dichiara: `@return a short block appended to the
system prompt; contains no identifiers`. L'informativa dice: *«Non gli mandiamo il tuo indirizzo email,
**il tuo nome**, la tua password né i tuoi file originali»*. Il blocco raggiunge davvero il provider:
`ChatService.java:443` lo inserisce in `UNTRUSTED ATHLETE CONTEXT` e lo spedisce.

**Scenario concreto.** Un atleta si registra con "Nome visualizzato" = il proprio nome (il campo è
etichettato `field.displayName=Nome visualizzato`, accetta 80 caratteri, niente lo scoraggia). Apre la
chat. Nella richiesta a OpenAI partono in un unico prompt: nome, età, peso, altezza, sesso, BMI, grasso
corporeo stimato e le note che il coach tiene su di lui — cioè, letteralmente, *«ha una borsite alla
spalla destra da marzo»*. Chi abbia accesso ai log del fornitore o all'account organizzativo legge una
cartella clinica sportiva con un nome sopra. L'atleta ha spuntato una casella che gli prometteva
l'opposto.

**Non è una dimenticanza, è intenzione documentata.** `CoachPromptTest.java:98` è un test intitolato
*«the prompt does not leak identifiers to the provider»* che asserisce
`assertThat(context).contains("Luca")`, con il commento *«What goes to the provider is a first name and
an age»*. Codice e test sono d'accordo fra loro; è l'informativa a dire un'altra cosa. Le altre
superfici non mandano il nome — `DashboardCommentService` invia il sesso ma non `displayName`. È solo
la chat, ed è la superficie più usata.

**Remediation.** Decidere quale delle due verità tenere e allineare l'altra **nello stesso commit**:
- **Se la promessa va tenuta** (preferibile, costa una riga): togliere la riga 272, correggere il
  javadoc, e girare `CoachPromptTest` in `doesNotContain("Luca")`. Il coach perde il vocativo e
  nient'altro.
- **Se il nome serve al tono**: correggere il punto 5 dell'informativa, aggiornarne data e versione, e —
  poiché la modifica riguarda il trasferimento su cui il consenso è stato dato — **richiederlo**, come
  promette il punto 12 dell'informativa stessa.

**CONFERMATA** — codice, javadoc, test e testo dell'informativa letti e confrontati direttamente.

---

#### A-4 — Nessun timeout sul client HTTP di OpenAI

**Severità: Alto.** Una connessione appesa trattiene per sempre uno dei 20 permessi; venti le
esauriscono tutte, e l'unico rimedio è il riavvio.

**File:riga** — `src/main/java/app/myono/config/AiConfig.java` (nessun `RestClient` personalizzato),
da confrontare con `src/main/java/app/myono/config/StravaConfig.java:17-24`:

```java
// Strava: timeout espliciti
HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(client);
requests.setReadTimeout(Duration.ofSeconds(10));
```

Per OpenAI non c'è nulla. Verificato con una ricerca su tutto `src/main` per
`RestClientCustomizer`, `ClientHttpRequestFactory`, `connect-timeout`, `read-timeout`, `connectTimeout`,
`readTimeout` escludendo Strava: **zero risultati**. L'asimmetria fra i due client è essa stessa la
prova che si tratta di una svista.

**Scenario.** Non serve un attaccante: basta un incidente di rete verso `api.openai.com` che accetti
la connessione e non risponda (blackhole, middlebox, degrado del provider). Ogni chiamata resta
bloccata in `client.prompt()…call()`; `budget.releaseCallSlot()` è nel `finally`, ma il `finally` non
viene mai raggiunto. Dopo 20 chiamate **tutte** le funzioni AI rispondono `SYSTEM_BUSY`
permanentemente, e anche `tryAcquireBatchSlot` fallisce, quindi saltano i job notturni.
`spring.ai.retry.max-attempts=2` non aiuta: un retry richiede che il primo tentativo fallisca, e un
hang non fallisce mai.

**Impatto.** Nessun costo monetario — anzi, la spesa va a zero perché nessuna chiamata si completa. Il
costo è l'indisponibilità di chat, commenti della home e lettura foto **fino al riavvio manuale**,
senza un log che ne dica la causa.

**Remediation.** Dichiarare un `RestClientCustomizer` (o `spring.http.client.connect-timeout` /
`read-timeout`) con valori espliciti — 5 s di connect e 60 s di read sono coerenti con i `max-tokens`
fino a 6.000 di `DietVisionService` — e aggiungere un tetto complessivo sul permesso: se una chiamata
supera N secondi, il permesso va rilasciato comunque.

**CONFERMATA** sul lato repository (nessun timeout configurato). **DA VERIFICARE** se Spring AI 1.1.8
imponga un default proprio non visibile da qui: ispezionare a runtime il `ClientHttpRequestFactory`
effettivamente iniettato in `OpenAiApi`.

---

### MEDIO

#### M-1 — Il cookie `‹nome-di-prima›-remember` esce senza `SameSite`, e il test che dovrebbe garantirlo non lo controlla

**Severità: Medio.** La difesa in profondità manca su una credenziale persistente a 30 giorni. Non è
sfruttabile oggi per CSRF — il token regge e nessun GET scrive — ma tre documenti affermano il
contrario, quindi nessuno andrà a controllare.

**File:riga** — `src/main/java/app/myono/config/SecurityConfig.java:372-374` e `:380-394`;
`src/test/java/app/myono/security/RememberMeTest.java:82-95`.

Il javadoc dichiara: *«**SameSite=Lax**, set through the cookie customiser rather than left to the
default»*. **Il customiser non esiste.** `setCookieCustomizer(...)` non è mai chiamato, non c'è alcun
bean `CookieSameSiteSupplier` (grep su tutto `src/main/java` → zero), e
`server.servlet.session.cookie.same-site=lax` configura il `SessionCookieConfig` del container, quindi
riguarda **solo `JSESSIONID`**.

Il bytecode di `AbstractRememberMeServices.setCookie` (spring-security-web 6.5.11) è definitivo:

```
  25: Cookie.setMaxAge      35: Cookie.setPath
  90: Cookie.setSecure      96: Cookie.setHttpOnly   <-- HttpOnly si', dal framework
 105: Consumer.accept       <-- il customiser, qui no-op
 114: addCookie
```

Nessun `setAttribute("SameSite", …)`. Quindi **`HttpOnly` c'è** (lo mette Spring: quella parte del
javadoc è vera per caso), **`Secure` c'è**, **`SameSite` non c'è**.

**E il test che porta il nome giusto non asserisce nulla in proposito:**

```java
@DisplayName("the cookie is HttpOnly, Secure by default and SameSite=Lax")
void theCookieIsProtected() throws IOException {
    String config = read(CONFIG);
    assertThat(config).contains("services.setUseSecureCookie(secure)");
    // ...nome del cookie, deleteCookies. Mai HttpOnly. Mai SameSite.
}
```

Legge il sorgente come testo e cerca tre stringhe, nessuna delle quali è `SameSite`. È **esattamente**
la trappola già scritta in `CLAUDE.md` — un test che legge il sorgente invece di eseguirlo — ed è
tanto più notevole perché `CookieFlagsTest`, nello stesso progetto, verifica la stessa proprietà
**eseguendo** (`assertThat(cookie.getAttribute("SameSite")).isEqualTo("Lax")`), ma solo per `LANG` e
`‹nome-di-prima›_look`. Il cookie che è davvero una credenziale è l'unico dei tre non coperto.

**Scenario.** Firefox non applica il default `SameSite=Lax` ai cookie che non lo dichiarano. Una
vittima con "mantieni l'accesso" attivo e sessione scaduta visita una pagina ostile contenente
`<img src="https://www.myono.it/dashboard">`: il browser allega `‹nome-di-prima›-remember` (non `JSESSIONID`, che è
Lax), il filtro remember-me autentica la richiesta, apre una sessione e ruota il token. Oggi il danno
diretto è nullo perché **nessun `@GetMapping` scrive** — l'ho verificato su tutti e 37. Ma l'intera
tenuta poggia su due invarianti che nessun test protegge: che nessun GET scriva mai, e che nessuna
esenzione CSRF si allarghi.

**Remediation.** Una riga nel bean:

```java
services.setCookieCustomizer(cookie -> cookie.setAttribute("SameSite", "Lax"));
```

e **spostare l'asserzione in `CookieFlagsTest`**, che il cookie lo scrive in una
`MockHttpServletResponse` e ne rilegge gli attributi. Correggere nello stesso commit il javadoc di
`SecurityConfig:372` e la riga A07 di `docs/SECURITY-REVIEW.md`, che afferma *«cookie HttpOnly +
Secure + SameSite=Lax — sessione, remember-me e lingua»*.

**CONFERMATA** — bytecode di Spring Security 6.5.11 più assenza di customiser in tutto il progetto.

---

#### M-2 — La cancellazione dell'account non ripulisce `persistent_logins`: l'email resta, e un vecchio cookie può entrare in un account nuovo

**Severità: Medio.** Cancellazione incompleta (art. 17) più un percorso di accesso improprio.

**File:riga** — `src/main/java/app/myono/service/UserService.java:151-154`,
`src/main/java/app/myono/service/GdprService.java:104-108`,
`src/main/resources/db/migration/V49__remember_me.sql:26-31`.

```java
@Transactional
public void deleteAccount(UUID userId) {
    users.deleteById(userId);          // il javadoc promette "every row that belongs to it"
}
```

`persistent_logins` **non ha chiave esterna** verso `users` — è la tabella di Spring, chiavata sullo
`username VARCHAR(320)`, cioè sull'email come testo — quindi nessuna cascade la raggiunge. La stessa
classe sa come si fa: `UserService.java:551`, dentro `changePassword`, chiama
`rememberedDevices.removeUserTokens(account.getEmail())`. **Quel metodo ha esattamente un chiamante**
(verificato) e non è il percorso di cancellazione. Non esiste alcun job di pulizia: `NightlyJobs` purga
`ai_calls` e i receipt Strava, mai questa tabella.

**Due conseguenze.**
1. Dopo una cancellazione richiesta ai sensi del GDPR, l'indirizzo email dell'atleta e la data
   dell'ultimo accesso per dispositivo **restano a tempo indefinito**, in un'applicazione il cui
   `PrivacyController` esiste per garantire il contrario. L'informativa promette *«Alla cancellazione
   dell'account: subito»*.
2. Se lo stesso indirizzo si registra di nuovo entro i 30 giorni di validità — un indirizzo aziendale
   riassegnato, o semplicemente la stessa persona che ricrea l'account — un cookie `‹nome-di-prima›-remember`
   rimasto su un vecchio dispositivo trova ancora la sua serie in tabella, supera il controllo del
   token, e `loadUserByUsername(email)` risolve verso il **nuovo** account. Chi aveva quel telefono in
   mano entra in un account che non è quello per cui il cookie era stato emesso, senza password.

**Remediation.** In `GdprService.deleteAccount`, prima di `users.deleteAccount(userId)` (l'email va
letta finché la riga esiste): `rememberedDevices.removeUserTokens(account.getEmail())`. Estendere
`RememberMeTest` a coprire entrambi i percorsi. Separatamente, aggiungere in `NightlyJobs` una
`DELETE FROM persistent_logins WHERE last_used < now() - interval '30 days'`, altrimenti i 30 giorni
dichiarati restano una proprietà del solo cookie e non della tabella.

**CONFERMATA.**

---

#### M-3 — La cancellazione dell'account lascia `provider_events` e non revoca l'autorizzazione Strava

**Severità: Medio.** Stessa famiglia di M-2, ma qui il rimedio esiste già scritto e commentato: non
viene semplicemente chiamato dal percorso di cancellazione.

**File:riga** — `src/main/java/app/myono/repository/StravaConnectionRepository.java:100`,
`src/main/java/app/myono/service/GdprService.java:107-108`.

Il javadoc di `forgetEvents(long athleteId)` descrive il problema con precisione: *«These rows are
keyed by the Strava athlete id, not by our user id, so nothing deletes them on their own — not the
connection's removal, **not even the cascade that fires when the Myono account is deleted**. Left alone
they outlive the account they came from.»* Il metodo è corretto e ha un solo chiamante, il privato
`StravaSyncService.forget(...)`, raggiunto solo dal webhook di deauthorization e dal pulsante
Disconnetti. `GdprService.deleteAccount` non passa di lì. Il purge notturno non chiude il buco:
`purgeSettledBefore` filtra `WHERE status <> 'PENDING'`, e un evento PENDING per un atleta cancellato
non potrà mai essere lavorato, quindi resta per sempre.

**Scenario.** Un atleta collega Strava e poi cancella l'account senza premere prima Disconnetti.
Restano: (a) righe in `provider_events` con il suo id Strava pubblico, gli id delle sue attività e i
timestamp di quando si è allenato — un registro di quando quella persona si è mossa, associabile a un
profilo pubblico; (b) su Strava, **Myono resta un'applicazione autorizzata** con scope
`activity:read_all`, perché `client.revoke(...)` è chiamato solo da `disconnect()`.

**Remediation.** In `GdprService.deleteAccount`, prima di `users.deleteAccount(userId)`, chiamare
`stravaSync.disconnect(userId)` — che già revoca, cancella la connessione e chiama `forgetEvents`, ed è
tollerante all'assenza di connessione. Una riga, su un percorso già coperto da test. Estendere poi il
purge ai PENDING orfani.

**CONFERMATA.**

---

#### M-4 — Le foto dei pasti non passano dalla corsia delle foto, e aggirano il tetto costruito per loro

**Severità: Medio.** Non è un attacco spettacolare: è una perdita continua e per costruzione
invisibile, perché nel ledger quelle righe assomigliano a domande di testo.

**File:riga** — `src/main/java/app/myono/service/MealEstimateService.java:232-239`, da confrontare con
`src/main/java/app/myono/service/ChatService.java:268-270`.

```java
// ChatService — la regola, applicata correttamente
AiBudgetGuard.Refusal refusal = photos.isEmpty()
        ? budget.checkAllowance(userId)
        : budget.photoAllowance(userId);

// MealEstimateService — stessa situazione, corsia sbagliata
AiBudgetGuard.Refusal refusal = budget.checkAllowance(userId);
UUID callId = budget.recordCall(userId, "meal-estimate");   // niente PHOTO_PREFIX
```

Il commento in `ChatService` enuncia la regola per esteso: *«Una domanda con una foto è una chiamata
con una foto, qualunque schermata l'abbia mandata»*. `MealEstimateService` è la schermata che non la
rispetta: costruisce `media` dalle immagini e poi conta la chiamata fra le 25 interazioni generiche
anziché fra le 5 foto.

**Impatto economico.** 25 chiamate × 2 immagini = **50 immagini/giorno** per atleta invece delle 5
previste. A ~$0,0038 per immagine su `gpt-4o-mini`: $0,19/giorno/atleta contro i ~$0,019 che il tetto
intendeva imporre — **un fattore 10 esatto sulla corsia costruita per evitarlo**. Con 100 atleti:
$570/mese invece di $57.

**Remediation.** Replicare la forma di `ChatService`, e aggiungere un test nello stile di
`NoteAgeingTest` che asserisca che **ogni** servizio che costruisce un `Media` passa da
`photoAllowance`. È la stessa classe di difetto che `MarkedDates` e `TrainingWeekPosition` risolvono
per i prompt: una regola che vive in un metodo raggiunge una superficie sola.

**CONFERMATA.**

---

#### M-5 — Il rate limit del webhook è globale e viene consumato prima di ogni controllo

**Severità: Medio.** Interruzione silenziosa della sincronizzazione per tutti gli atleti, a costo zero
per l'attaccante.

**File:riga** — `src/main/java/app/myono/controller/StravaWebhookController.java:49-53`.

```java
public ResponseEntity<Void> event(@RequestBody WebhookEvent event) {
    if (!rateLimiter.tryConsume("webhook:strava", 300, Duration.ofMinutes(1))) {
```

Tre problemi in cinque righe. **(a)** La chiave `"webhook:strava"` è **una sola per tutto il
deployment**: non nomina alcun soggetto, quindi l'attaccante e Strava condividono lo stesso bucket.
**(b)** Il token viene consumato **prima** del controllo su `subscriptionId` (riga 63), quindi anche
le richieste che verranno respinte con 403 hanno già speso. **(c)** `@RequestBody` è risolto da Jackson
**prima** che il corpo del metodo giri, e non esiste alcun limite di dimensione per i body JSON
(`spring.servlet.multipart.*` riguarda i multipart): ogni richiesta viene deserializzata per intero
prima di ricevere il 429, quindi il limitatore non limita la parte costosa.

**Scenario.** Chiunque, senza autenticazione e senza indovinare nulla, invia 5 POST/secondo con un
corpo qualsiasi. Esaurisce i 300 token del minuto e li riconsuma al minuto successivo, per sempre.
Ogni notifica vera di Strava riceve 429; Strava ritenta un numero limitato di volte e poi scarta
l'evento. **Gli allenamenti smettono di arrivare per tutti gli atleti**, e dall'esterno è
indistinguibile da una settimana senza allenamenti: nessun errore, nessun avviso, e il 429 non viene
nemmeno loggato.

**Remediation.** Spostare `tryConsume` **dopo** il controllo `subscriptionId`; affiancare una chiave
per sorgente (`"webhook:strava:ip:" + ip`) e una per `owner_id`; tenere il bucket globale come secondo
limite molto più largo; rifiutare per `Content-Length` sopra qualche KB in un filtro che giri prima di
MVC; loggare il rifiuto su `securityLog`.

**CONFERMATA.**

---

#### M-6 — Ogni fotografia passa dal disco in chiaro, prima e dopo che il codice la veda

**Severità: Medio.** Alzata da bassa perché le immagini sono foto del corpo, di pasti e di referti —
art. 9 — e perché la regola scritta del progetto e l'informativa dichiarano entrambe che su disco non
finiscono.

**Due difetti distinti, stessa causa: due default del runtime che nessuno ha spento.**

**(a) Spoolatura multipart di Tomcat** — `src/main/resources/application.properties:33-38`. Mancano
`spring.servlet.multipart.file-size-threshold` e `.location`. Verificato nei metadati di
`spring-boot-autoconfigure-3.5.16.jar`: il default di `file-size-threshold` è `'0B'`, cioè **nessuna
parte resta in memoria**. Tomcat scrive ogni file caricato in `java.io.tmpdir` prima che il controller
venga invocato. `PhotoIntake.from(...)` chiama `upload.getBytes()` — cioè rilegge un file già su disco.
Il doppio passaggio di quella classe, scritto per non allocare heap prima di aver giudicato la
dimensione, è preceduto da una scrittura su filesystem che nessuno ha configurato.

**(b) Cache su disco di `ImageIO`** — `src/main/java/app/myono/service/ProfilePhotoService.java:173`.
Il javadoc della classe rivendica che il re-encoding *«removes the EXIF block, so the GPS coordinates
of the athlete's kitchen do not travel into the database along with their face. That is a privacy
property, not a size optimisation»*. La proprietà vale per il database, non per il disco.
`ImageIO.setUseCache(false)` non compare da nessuna parte; con la cache attiva — il default —
`createImageInputStream` restituisce un `FileCacheImageInputStream` che **copia lo stream intero in un
file temporaneo**. Quel file è l'originale dal telefono, **blocco EXIF intatto, coordinate GPS
incluse**. Il JPEG ripulito da 256 px arriva solo dopo.

**Scenario.** Un'atleta carica un selfie scattato in casa. Per la durata della richiesta esistono su
disco il suo volto ad alta risoluzione e, nei metadati, la latitudine e longitudine della stanza. Chi
ha una shell nel container in quella finestra ha volto e indirizzo. Sono finestre, non persistenza —
il `close()` cancella — ma `-XX:+ExitOnOutOfMemoryError` con `-Xmx512m` significa che un OOM durante un
caricamento multiplo termina la JVM **senza che la cancellazione venga eseguita**, e il finding C-2
mostra che un OOM non è ipotetico.

**Remediation.** `spring.servlet.multipart.location` su un `tmpfs` (`/dev/shm/uploads`, con `mkdir` e
`chown appuser` nel `Dockerfile`), più `ImageIO.setUseCache(false)` all'avvio e un test che lo
asserisca. Entrambe le correzioni lasciano intatta la logica di `PhotoIntake`, a differenza
dell'alternativa di alzare `file-size-threshold`, che impegnerebbe l'heap **prima** dei controlli —
esattamente ciò che quel doppio passaggio esiste per evitare.

**CONFERMATA** — default di Spring Boot letti nei metadati del jar, comportamento di `ImageIO`
verificato eseguendolo.

---

#### M-7 — Tutti i tetti AI sono check-then-act, senza contatore atomico

**Severità: Medio.** Reale e sistematica, ma con superamento limitato: la riporto con i numeri onesti.

**File:riga** — `src/main/java/app/myono/service/AiBudgetGuard.java:233-268`, `:289-301`, `:413-424`,
`:471-474`.

Fra la `SELECT count` e la `INSERT` di `recordCall` non c'è transazione, lock né contatore atomico, e
con i thread virtuali la concorrenza non costa nulla all'attaccante. **Ma il superamento è contenuto**,
e vale la pena dirlo: per il tetto da 25, `checkAllowance` consuma prima il bucket bucket4j
`"ai:minute:" + userId`, che **è** atomico, quindi il burst si ferma a ~34 chiamate/giorno invece di
25. Per l'advice il limitatore al minuto è deliberatamente assente, quindi lì 20 richieste concorrenti
passano tutte: ~20 chiamate extra, ≈ $0,016/giorno/atleta. In denaro è poco. Va sistemato perché è
**l'invariante che questa classe esiste per garantire**, e cresce linearmente con il numero di account.

**Remediation.** Rendere la prenotazione atomica: una riga di quota per (utente, giorno) aggiornata con
`UPDATE … SET spent = spent + 1 WHERE spent < :cap`, con la decisione presa dal numero di righe
toccate. `reserve()` ha già la forma giusta ma non è atomico: renderlo tale e farci passare tutti i
chiamanti chiude anche `adviceAllowance` e `photoAllowance`.

**CONFERMATA.**

---

#### M-8 — Il tetto di piattaforma conta chiamate, non token, e una chiamata non è una chiamata

**Severità: Medio.** Non è un bug: è l'unità di misura sbagliata, e il numero che ne esce contraddice
l'aspettativa scritta nel codice.

**File:riga** — `application.properties` (`app.ai.daily-platform-call-cap=2000`),
`src/main/java/app/myono/config/AiConfig.java:48-50`,
`src/main/java/app/myono/service/AiBudgetGuard.java:521-539`.

Due amplificazioni si sommano dentro una sola riga di ledger. **(a)** `ChatClient.builder(model)
.defaultTools(toolCatalog)` allega **42 `@Tool`** a ogni turno; gli schemi sono rispediti a ogni round
trip e Spring AI ripete finché il modello chiede strumenti — **nel repository non esiste alcun tetto di
iterazioni**. Un turno con 3 giri è 4 completion fatturate e **una** riga in `ai_calls`. **(b)**
`recordSpend(callId, response)` riceve solo il `ChatResponse` finale, quindi `inputTokens`/`outputTokens`
sottostimano sistematicamente i turni con strumenti: il ledger che il codice presenta come *«the real
spend»* non lo è.

**Stima.** Un round trip porta ~7.000–9.000 token di input (system prompt + blocco allenamento +
contesto + 42 schemi + storico) → ~$0,0012. Turno senza strumenti ≈ $0,0016; con 3 giri ≈ $0,005. Il
tetto da 2.000 chiamate/giorno vale quindi **$10–15 al giorno, $300–450 al mese** — e sale a
~$15/giorno se fossero letture di schede alimentari. Il commento in `AiBudgetGuard` dice *«a few euros
a month»*: **il tetto progettato sta due ordini di grandezza sopra l'aspettativa dichiarata**, e non
serve alcun abuso per arrivarci.

**Remediation.** Affiancare al tetto per chiamate un tetto per **token**, usando le colonne che
`recordSpend` già popola; sommare l'uso di tutti i round trip; fissare un numero massimo di giri di
tool per turno.

**CONFERMATA** per il codice e il conteggio. **DA VERIFICARE** il numero medio reale di giri in
produzione: si legge confrontando i token fatturati da OpenAI con `SUM(input_tokens + output_tokens)`
su `ai_calls`.

---

#### M-9 — Spring AI 1.1.8: invocazione di tool non dichiarati via prompt injection, senza correzione OSS

**Severità: Medio** (sarebbe Alto se l'attenuante sotto non reggesse — vedi la nota).

**File:riga** — `pom.xml:24` (`<spring-ai.version>1.1.8</spring-ai.version>`).

[CVE-2026-59318](https://spring.io/security/cve-2026-59318), pubblicata il 2026-08-20. **Verificata
direttamente alla fonte**: affette 1.0.0–1.0.9, **1.1.0–1.1.8**, 2.0.0. Corretta in **2.0.1 (OSS)**;
1.1.9 e 1.0.10 esistono **solo per clienti Enterprise Support** e non sono su Maven Central. Difetto:
`DefaultToolCallingManager` ricade sul resolver globale dei tool, quindi «un tool non reso disponibile
alla richiesta corrente può essere invocato» tramite prompt injection.

**Perché è raggiungibile qui.** `AiConfig.java:49` costruisce due client sullo stesso modello:

```java
return new CoachClient(
        ChatClient.builder(model).defaultTools(toolCatalog).build(),
        ChatClient.builder(model).build());        // <-- "senza tool"
```

`CoachClient.withoutTools()` è usato da dieci servizi, e sono proprio quelli la cui materia prima è
**contenuto non fidato**: `PhotoReadingService` (foto di una scheda di allenamento), `DietVisionService`
e `MealEstimateService` (foto di pasti), `GoalTextReader`, `PlanProposalService`, `GymPlanWriter`.
Un atleta che fotografa una scheda con sopra scritto il nome di un tool esercita esattamente la
condizione dell'advisory: una richiesta che non ha dichiarato alcun tool, su un contesto dove il
resolver globale li conosce tutti — inclusi i sei di scrittura (`applyPendingChange`,
`prepareGoalChanges`, `rememberAboutAthlete`, …).

**L'attenuante, e perché non la do per scontata.** `toolContext(...)` compare solo in
`ChatService.java:501`. I percorsi `withoutTools()` non ne passano nessuno, quindi un tool dispacciato
lì si troverebbe senza `userId` — la chiave su cui `CoachTools` fonda la proprietà del dato. Il danno
atteso è quindi più vicino a «chiamate fallite e round trip fatturati» che a una scrittura sul conto di
un altro atleta. **Ma questo dipende dal fatto che ogni `@Tool` fallisca chiuso in assenza di quella
chiave, e quella verifica metodo per metodo non è stata fatta.** Se anche un solo tool trattasse la
chiave assente come «nessun filtro», questo finding salirebbe ad Alto e diventerebbe cross-tenant.

**Remediation.** L'unico percorso OSS completo è Spring AI 2.0.1, che richiede Spring Boot 4 — cioè la
migrazione già prevista, non una patch. Il contenimento applicabile **oggi, senza cambiare versione**:
far fallire esplicitamente ogni `@Tool` che non trovi `USER_ID_KEY` nel `ToolContext`, così la ricaduta
sul resolver globale non ha nulla da eseguire. È anche la verifica che chiude l'incertezza qui sopra.

**CONFERMATA** per l'advisory (letta su spring.io) e per la presenza dei due client. **DA VERIFICARE**:
il modo di fallimento di ciascun `@Tool` in assenza di `USER_ID_KEY`, in `AiCoachToolCatalog` e
`CoachTools`. È la verifica che decide la severità.

---

#### M-10 — La strategia dei pin manuali copre quattro dipendenze, e tre sono già indietro

**Severità: Medio** (strutturale: è la causa dei finding di supply chain che seguono).

**File:riga** — `pom.xml:26-34`.

Il commento nel pom è **accurato nella diagnosi**: Spring Boot 3.5.16 è l'ultima release OSS della
linea 3.5, e le correzioni successive vanno fissate a mano. Ho verificato che **gli override funzionano
davvero** — la domanda che conta, perché un nome di proprietà sbagliato non fa nulla e nessuno se ne
accorge. Il BOM genitore `spring-boot-dependencies-3.5.16.pom` dichiara esattamente
`jackson-bom.version` (2.21.4), `log4j2.version` (2.24.3), `logback.version` (1.5.34),
`postgresql.version` (42.7.11), `tomcat.version` (10.1.55): **i quattro nomi usati nel pom sono quelli
giusti**, e il repository locale lo conferma con entrambe le versioni presenti (`tomcat-embed-core`
10.1.55 **e** 10.1.57; `jackson-databind` 2.21.4 **e** 2.21.5).

Il problema è la **copertura**:

| Proprietà | Fissata a | Disponibile OSS | Stato |
|---|---|---|---|
| `tomcat.version` | 10.1.57 | **10.1.59** | indietro — 11 CVE, nessuna raggiungibile oggi |
| `jackson-bom.version` | 2.21.5 | **2.21.6** | indietro — CVE-2026-83557, non raggiungibile |
| `postgresql.version` | 42.7.12 | 42.7.13 | indietro, nessun CVE noto |
| `log4j2.version` | 2.25.5 | 2.25.5 | corrente (e `log4j-core` non è nemmeno sulla classpath) |
| **`logback.version`** | **non fissata** | 1.5.38 | **1.5.34**, due advisory, nessuna raggiungibile |
| `spring-framework` | impossibile | — | **6.2.19**, 6.2.20 esiste solo Enterprise |
| `spring-security` | impossibile | — | **6.5.11**, 6.5.12 esiste solo Enterprise |

Ho verificato direttamente che `logback.version` **è** una proprietà che il BOM genitore usa e che il
progetto non la sovrascrive: è il pin che manca, non una svista di analisi.

Le ultime due righe sono il finding vero: per Spring Framework e Spring Security **non esiste alcun pin
possibile**, perché le patch post-EOL non sono pubblicate in OSS. Oggi nessuna delle advisory aperte è
raggiungibile in questa applicazione — le ho scorse una per una: richiedono SpEL in modalità compilata,
SSE, DPoP, WebAuthn o un Authorization Server, e qui non c'è nulla di tutto ciò. Il finding è che
**quel numero cresce a ogni trimestre e la leva per rispondere non esiste** fino a Boot 4.

**Remediation.** Immediata, quattro righe: `tomcat.version` → 10.1.59, `jackson-bom.version` → 2.21.6,
`postgresql.version` → 42.7.13, e aggiungere `<logback.version>1.5.38</logback.version>`. Strutturale:
scrivere in `docs/DECISIONS.md` la decisione su cosa si fissa a mano, cosa si accetta come gap fino a
Boot 4, **e con quale data di revisione** — oggi va dedotta da un commento nel pom.

**CONFERMATA** (nomi delle proprietà e versioni effettive verificati contro il BOM genitore e il
repository locale).

---

#### M-11 — La CI non scansiona le dipendenze, mentre `DEPLOYMENT.md` lo dichiara obbligatorio

**Severità: Medio.** È il moltiplicatore di M-10: quei tre aggiornamenti mancanti sarebbero arrivati
da soli.

**File:riga** — `DEPLOYMENT.md:717-718` contro `.github/workflows/ci.yml` e l'intera `.github/`.

`DEPLOYMENT.md` elenca fra gli open readiness items: *«**Dependency/CVE scanning must remain part of
release review**, including transitive Maven dependencies and any suppression file.»* Nel repository
non esiste nulla che lo faccia: nessun `dependabot.yml`, nessun `dependency-check-maven`, nessun
`cyclonedx-maven-plugin` configurato (quindi nessun SBOM). La parola «remain» presuppone un processo
che non è mai stato meccanizzato.

**Sul workflow stesso**, quattro annotazioni in ordine di peso: (a) nessun blocco `permissions:`, quindi
il `GITHUB_TOKEN` eredita il default dell'organizzazione — se è ancora «read and write», ha scrittura
per tutta la durata di un `mvn -B verify` che esegue plugin e test di terze parti; (b) azioni su tag
major mutabili e datati (`checkout@v4`, `setup-java@v4`, `upload-artifact@v4`, contro v7/v6/v7
correnti) anziché per SHA; (c) `persist-credentials` lasciato al default `true`, quindi il token finisce
in `.git/config` e resta leggibile a tutto ciò che gira dopo — inutile qui, dato che il workflow non fa
push; (d) il trigger `push` include `claude/**`, quindi ogni push di un agente esegue la build con
quel token.

**Verifiche negative, che sono quelle che contavano di più:** **nessuna** interpolazione di input non
fidato dentro un blocco `run:`; **non** si usa `pull_request_target` ma `pull_request`, quindi una PR da
fork gira senza segreti e in sola lettura; l'artefatto caricato è limitato ai report di test e non
include mai `.git/`, quindi il token del punto (c) non è mai stato esfiltrato.

**Remediation.** Un `.github/dependabot.yml` con `maven`, `github-actions` e `docker` costa sei righe e
copre anche (b). `permissions: contents: read` in testa al workflow, e `persist-credentials: false`.
Allineare poi `DEPLOYMENT.md:717` a ciò che il repository fa davvero — oggi quella riga descrive un
processo che non esiste.

**CONFERMATA.**

---

### BASSO

Le voci che seguono sono reali e verificate, ma nessuna è sfruttabile da sola. Le tengo compatte.

| # | Finding | File | Sostanza | Stato |
|---|---|---|---|---|
| **B-1** | `/programma/apri` collega un `eventId` altrui | `ProgrammeController.java:144,170,177` → `MacroCycleService.java:131` | Scrittura cross-tenant reale: `eventId` arriva dalla request e non è verificato, mentre il ramo gemello due righe sotto crea l'evento sotto `currentUser`. **Impatto oggi nullo** — `MacroCycle.getEventId()` non ha alcun lettore in tutto il progetto. Diventa una fuga (nome della gara altrui nella pagina o nel prompt) appena qualcuno usa quel getter. Rimedio: risolverlo con `events.view(currentUser.get().id(), eventId, …)`, come già fa la riga 108. | CONFERMATA come scrittura, **non** come divulgazione |
| **B-2** | `max-length=72` conta caratteri, BCrypt conta byte | `PasswordPolicy.java:52-57` | Il javadoc dice «72-character ceiling is BCrypt's own input limit»: il limite di BCrypt è **72 byte UTF-8**. Una passphrase di 72 caratteri accentati è ~90 byte: BCrypt ne usa 72, gli ultimi ~14 caratteri non proteggono nulla, e **la password funziona digitata a metà**. Verificato che Spring non rimedi a valle (bytecode di `BCryptPasswordEncoder.encode`: nessun controllo di lunghezza). Colpisce solo chi sceglie passphrase lunghe e non-ASCII — cioè, per definizione, gli utenti più attenti. Rimedio: misurare `password.getBytes(UTF_8).length`. | CONFERMATA |
| **B-3** | `emailHash` non è un hash | `LoginThrottleFilter.java:81` | `securityLog.warn("… emailHash={}", email.hashCode())` — `String.hashCode()` è a 32 bit, senza sale, verificabile con una moltiplicazione. Il nome promette una pseudonimizzazione che il valore non dà: chi legge i log può confermare che una persona nominata ha un account. Rimedio: SHA-256 troncato con sale per-deploy, o togliere il campo — per un log di rate limit l'IP è già la chiave utile. | CONFERMATA |
| **B-4** | L'handshake GET del webhook non è limitato | `StravaWebhookController.java:35-46` | Il `rateLimiter` c'è solo nel `@PostMapping`. Il GET è un oracolo 200/403 sul `hub.verify_token` senza tetto sui tentativi. Il confronto è a tempo costante (`MessageDigest.isEqual`), quindi il timing non perde nulla, e il solo verify token non basta a creare una subscription — ma se il token è stato scelto a mano, un dizionario lo trova. Rimedio: stesso rate limiter, con chiave per IP, e imporre in `DEPLOYMENT.md` che il token sia **generato**. | CONFERMATA |
| **B-5** | `StravaProperties.enabled()` accetta una chiave malformata | `StravaProperties.java:40-42` | `present()` controlla solo non-null e non-blank; la validazione vera (32 byte dopo il base64) è in `TokenCipher.key()` e scatta alla prima cifratura. Con `STRAVA_TOKEN_ENCRYPTION_KEY=cambiami` il pulsante "Collega" compare, l'atleta attraversa il consenso Strava, e fallisce al ritorno **avendo già concesso il permesso** — esattamente l'esito che il javadoc di `enabled()` dichiara di voler evitare. Rimedio: validare la forma in `enabled()`, o all'avvio con un `@PostConstruct` che fallisca rumorosamente. | CONFERMATA |
| **B-6** | I guardiani dell'output non escapato non coprono tutte le forme | `UnescapedOutputTest.java:44`, `UnescapedHtmlTest.java:42` | Entrambe le regex richiedono il doppio apice, quindi restano fuori `th:utext='…'`, `data-th-utext="…"` e l'inline non escapato `[(${…})]`. **Oggi non esiste una sola occorrenza** di nessuna delle tre (verificato), quindi non c'è niente da sfruttare — ma è un controllo che sorveglia un'**assenza** e quindi **fallisce in apertura**: il quinto `th:utext` scritto in una di quelle forme non farebbe diventare rosso nulla. È la trappola già censita in `CLAUDE.md`. Rimedio: allargare il pattern a `(?:data-)?th:utext=["']…["']` e `\[\(…\)\]`. | CONFERMATA come lacuna del controllo |
| **B-7** | `app.strava.base-url` non è validato | `StravaConfig.java:25`, `StravaClient.java:125` vs `StravaConnectionController.java:74` | L'autorizzazione è cablata su `https://www.strava.com`, ma lo **scambio del token** segue la proprietà configurata. Se `STRAVA_BASE_URL` venisse alterato, l'atleta vedrebbe il consenso sul dominio autentico e non noterebbe nulla, mentre `client_id`, `client_secret` e il codice andrebbero altrove. Non raggiungibile da input di richiesta (verificato); è il raggio d'azione di una compromissione dell'ambiente o di un errore d'operatore. Nessun controllo di schema: un `http://` è accettato. Rimedio: pretendere `https` e un host in allowlist all'avvio. | CONFERMATA come debolezza di configurazione |
| **B-8** | Il `redirect_uri` OAuth è costruito dall'Host della richiesta | `StravaConnectionController.java:159-167` | `request.getScheme()` + `request.getServerName()`, entrambi influenzabili via l'header `Forwarded` (vedi A-2). **Non è un furto d'account**: l'endpoint è autenticato, l'attaccante avvelena solo la propria richiesta, e Strava rifiuta un `redirect_uri` fuori dal dominio registrato. Il difetto è strutturale: `app.public-base-url` esiste già proprio per questo e `StravaWebhookRegistrar.callbackUrl()` lo usa correttamente — due metodi omonimi nella stessa integrazione calcolano lo stesso indirizzo da due fonti diverse, e una viene dalla richiesta. | CONFERMATA |
| **B-9** | Il re-hash delle password al login non esiste | `SecurityConfig.java:421-423` | Il commento promette che con `DelegatingPasswordEncoder` «users are re-hashed on their next successful login». `DaoAuthenticationProvider` lo fa **solo** se esiste un bean `UserDetailsPasswordService`: grep su tutto `src/` → zero, e `DatabaseUserDetailsService` non la implementa. Oggi inerte (un solo encoder, un solo costo). Diventa un problema il giorno in cui si alza il costo: si crederà che la migrazione sia in corso mentre non parte nulla. Rimedio: implementare l'interfaccia, **o** correggere il commento — la cosa da non lasciare è la frase attuale, perché è precisamente ciò su cui qualcuno costruirà un piano. | CONFERMATA |
| **B-10** | `bucket4j-core` 8.10.1 è l'ultima versione di un artefatto ritirato | `pom.xml:130-134` | Nessuna advisory, e il groupId `com.bucket4j` **non è un typosquat** (è quello ufficiale dalla 8.0.0). Il punto: l'artefatto è stato ritirato alla 8.10.1 (apr 2024) e non riceverà mai una correzione. Il successore su Java 21 è `com.bucket4j:bucket4j_jdk17-core`. Il rate limiting qui è un controllo di sicurezza — sta davanti a BCrypt contro il brute force — quindi non va lasciato su un binario morto. | CONFERMATA |
| **B-11** | `docs/SPEC.md` rivendica una cifratura at-rest non verificata | `docs/SPEC.md:1169` | *«cifratura at rest a livello volume»* è l'**unica** contromisura dichiarata per i dati sanitari a riposo, che nel database stanno tutti in chiaro (peso, check-in, chat, note, misure, sesso, più i `.FIT` con la traccia GPS). È una proprietà dell'infrastruttura Railway, non deducibile dal repository. Va ottenuta la dichiarazione scritta del fornitore e citata accanto a quella riga — o la riga va corretta. | **DA VERIFICARE** |
| **B-12** | Dockerfile e immagini su tag mobili, checksum Maven in modalità `warn` | `Dockerfile:8,13,16` | Il buono va detto: gira **non-root** (`USER 1001`), **nessun segreto nei layer** (si copiano solo `pom.xml` e `src`), devtools escluso dal repackage. Le annotazioni: immagini su tag mobili anziché digest (compromesso a doppio taglio — irriproducibile, ma prende le patch JVM a ogni ricostruzione); **`.dockerignore` assente**, innocuo oggi perché non c'è `COPY . .`, ma diventa una fuga di `.env` e `.git/` il giorno in cui qualcuno la scrive; `mvn` gira con la politica di checksum di default (`warn`, non `fail`) — rimedio: `-C` su entrambe le invocazioni e sulla CI. | CONFERMATA |

**Asset front-end vendorizzati — verificati, nessun finding.** `htmx.min.js` è htmx 2.0.4 e
`chart.min.js` è Chart.js 4.4.7; **entrambi gli SHA-256 corrispondono esattamente** ai tarball npm
ufficiali (le uniche differenze sono 14 CRLF introdotti da `core.autocrlf=true` su questo checkout —
la stessa causa dei fallimenti noti dei test di view su Windows). Nessuna CVE su nessuna delle due.
Manca però qualunque **registrazione di provenienza**: nessun URL, nessuna nota di versione, nessun
checksum. Con una CSP che non ammette CDN, questi file resteranno dove sono finché qualcuno non se ne
ricorda. Un `vendor/README` con URL, versione e SHA-256 renderebbe l'aggiornamento un controllo invece
di un'archeologia. Nota di merito per l'aggiornamento: **htmx 2.0.5 ha spostato la cache di history da
`localStorage` a `sessionStorage`** — fino a dieci pagine renderizzate che oggi persistono fra riavvii
su un dispositivo condiviso, il che è di per sé un argomento allineato a «ogni atleta vede solo i propri
dati».

---

#### M-12 — `compose.dev.yml` pubblica PostgreSQL su tutte le interfacce con credenziali scritte nel repository

**Severità: Medio.** Non è produzione, ma il database di sviluppo di questa applicazione contiene dati
personali reali: `AI_UNLIMITED_ACCOUNTS` esiste proprio perché «testare un coach vuol dire fargli
domande» con account veri.

**File:riga** — `compose.dev.yml:14-15` e `:19`.

```yaml
    ports:
      - "5432:5432"
    environment:
      POSTGRES_PASSWORD: myono   # local only; production reads it from .env
```

**Scenario.** La forma `"5432:5432"` fa il bind su `0.0.0.0`, non sulla loopback. Su Linux Docker
inserisce le proprie regole nella catena `DOCKER` di iptables, che **scavalca UFW**: il firewall host
risulta attivo e la porta è comunque raggiungibile. Uno sviluppatore che lancia
`docker compose -f compose.dev.yml up -d` su un portatile in coworking, o su un VPS di staging, espone
il database a chiunque sia sulla stessa rete, con credenziali `myono`/`myono` scritte qui. E
l'isolamento fra atleti in questo progetto sta **nelle query applicative**, non in una row-level
security policy: una connessione `psql` non lo attraversa affatto.

**Remediation.** Una riga: `- "127.0.0.1:5432:5432"`. Nessuna rotazione richiesta (la password è
locale e pubblica per progetto), ma va considerata compromessa ogni istanza di quel database che sia
mai stata raggiungibile da una rete non fidata.

**CONFERMATA** per il binding e le credenziali. **DA VERIFICARE** se sia mai stato eseguito su una rete
non fidata — è un fatto operativo, non ispezionabile dal repository.

> **Stato al 2026-09-17 — chiusa.** `compose.dev.yml` è stato cancellato insieme al percorso VPS. Il
> comando che lo sostituisce (`README.md`, `DEPLOYMENT.md §5`) pubblica su `127.0.0.1:5432:5432`,
> quindi la remediation è applicata nel sostituto e non solo aggirata dalla rimozione. Resta vero il
> "da verificare": ogni istanza di quel database mai raggiungibile da una rete non fidata va
> considerata compromessa, e questa cancellazione non lo cambia.

---

#### M-13 — La catena `permitAll` dell'actuator è tenuta al sicuro dalla sola configurazione, e nessun test la vincola

**Severità: Medio.** La configurazione **attuale è corretta**; è la sua stabilità a non essere
garantita.

**File:riga** — `src/main/java/app/myono/config/SecurityConfig.java:117-131`, `application.properties`.

La regola è scritta bene, e va confermata: `new AndRequestMatcher(EndpointRequest.toAnyEndpoint(),
request -> request.getLocalPort() == managementPort)` è un **AND**, non un OR, quindi il `permitAll`
può applicarsi solo a traffico che è insieme un endpoint actuator *e* arrivato sulla porta di
management. Il default `${management.server.port:-1}` copre il caso «proprietà assente», perché nessuna
richiesta arriva sulla porta −1: **fallisce chiuso**, che è il verso giusto.

**Il problema è che l'intera sicurezza di quel `permitAll` dipende da una variabile d'ambiente.**
`DEPLOYMENT.md:355` lo vieta a parole — *«Do not move the actuator endpoints onto the public application
port simply to satisfy the platform health check»* — proprio perché è la scorciatoia naturale quando
una piattaforma pretende un health check sulla porta pubblica. Chi la prende, impostando
`MANAGEMENT_SERVER_PORT=${PORT}` senza toccare una riga di codice, rende `/actuator/health`, `/info`,
`/metrics` e `/prometheus` **pubblici e non autenticati su Internet**, e nulla diventa rosso.

L'impatto sarebbe ricognizione, non violazione di dati: ho verificato che le metriche personalizzate
(`AiMetrics.java:39-58`, `ImportMetrics.java:33-39`) hanno tag esclusivamente a bassa cardinalità e non
identificanti (`outcome`, `reason`, `type`, `status`), che `health.show-details` non è impostata
(default `never`), che `/actuator/info` restituisce `{}` e che `env`, `configprops`, `heapdump`,
`threaddump` e `loggers` non sono esposti.

**Remediation.** Un test che fallisca se `management.server.port` è assente, uguale a `server.port`, o
se `management.endpoints.web.exposure.include` contiene `*`. Il progetto usa già questo schema per
regole molto meno costose (`CacheKeyTenantTest`, `FragmentPrecedenceTest`, `SolidIsPerElementTest`);
qui una regola di sicurezza è affidata a una frase in un documento.

**CONFERMATA** quanto all'assenza del guard (nessun test in `src/test/java` cita `management.server.port`
o `managementChain`). La configurazione attuale è corretta e non è esposta.

---

## 4. Problemi sistemici

Quattro schemi che si ripetono. Sono più importanti dei singoli finding, perché ognuno spiega **perché**
più di un finding esiste e si chiude con una correzione sola.

### 4.1 — Un test che legge il sorgente invece di eseguirlo

`CLAUDE.md` censisce già questa trappola («una scansione testuale inciampa nei commenti») e la
descrive nella sua forma peggiore: **morde più forte sulle asserzioni che verificano un'assenza, perché
falliscono in apertura** — niente diventa rosso, il controllo smette semplicemente di guardare.
L'audit l'ha trovata tre volte:

| Occorrenza | Cosa promette | Cosa fa davvero |
|---|---|---|
| `RememberMeTest.theCookieIsProtected` (M-1) | *«the cookie is HttpOnly, Secure by default and SameSite=Lax»* | cerca tre stringhe nel sorgente; **non asserisce né HttpOnly né SameSite**, e SameSite non è impostato |
| `UnescapedOutputTest` / `UnescapedHtmlTest` (B-6) | chiudere l'elenco dell'output non escapato | regex che richiede il doppio apice: `th:utext='…'`, `data-th-utext` e `[(${…})]` passano inosservati |
| `LoginThrottleFilterTest:47` (A-2) | coprire il throttle di login | **mocka** `ClientIpResolver`, quindi il percorso che decide l'IP non è mai esercitato |

**Correzione architetturale unica.** Il progetto sa già fare la cosa giusta e lo fa altrove:
`CookieFlagsTest` **scrive** il cookie in una `MockHttpServletResponse` e ne rilegge gli attributi;
`WhyDidYouSkipItTest` **renderizza** il frammento invece di leggerlo. La regola da rendere esplicita in
`CLAUDE.md`: **una proprietà osservabile a runtime si verifica a runtime.** Una lettura del sorgente è
ammessa solo per proprietà che a runtime non esistono (per esempio: «questo metodo non viene chiamato»).
I tre test sopra vanno spostati sulla forma che il progetto già possiede.

### 4.2 — La documentazione afferma cose che il codice non fa

Questo è il problema sistemico più serio, perché è precisamente la regola che `CLAUDE.md` esiste per
imporre: *«documentazione che afferma qualcosa di falso è peggio di nessuna, perché il prossimo ci
costruisce sopra»*. Sei occorrenze:

| Dove | Afferma | Realtà | Finding |
|---|---|---|---|
| `privacy-policy-it.html` §5 | «non gli mandiamo … il tuo nome» | `CoachPrompt.java:272` lo manda | A-3 |
| `CoachPrompt.java:245` (javadoc) | `contains no identifiers` | la riga sotto aggiunge il nome | A-3 |
| `SecurityConfig.java:372` (javadoc) | `SameSite=Lax, set through the cookie customiser` | il customiser non esiste | M-1 |
| `docs/SECURITY-REVIEW.md` §A07 | «cookie HttpOnly + Secure + SameSite=Lax — sessione, **remember-me** e lingua» | vero per due su tre | M-1 |
| `ClientIpResolver.java:13-25` (javadoc) | delegare a Spring evita di fidarsi di un valore che il client può impostare | Spring si fida dell'header `Forwarded` | A-2 |
| `UserService.java:151` (javadoc) | `every row that belongs to it` | `persistent_logins` non ha FK, non viene toccata | M-2 |
| `SecurityConfig.java:421` (javadoc) | «users are re-hashed on their next successful login» | manca il `UserDetailsPasswordService` | B-9 |
| `DEPLOYMENT.md:717` | la scansione CVE «**must remain** part of release review» | rimossa dalla CI in `2bc21a1` (26 ago 2026) | M-11 |

**Correzione architetturale unica.** Ognuna va corretta **nello stesso commit** della correzione di
codice corrispondente, come già impone `CLAUDE.md`. Ma il modo di non ripeterlo è un altro: quattro di
queste otto sono affermazioni su una **proprietà osservabile** (il cookie ha SameSite; il prompt non
contiene il nome; l'IP non è falsificabile; la cancellazione svuota ogni tabella), cioè esattamente le
affermazioni che §4.1 dice di verificare eseguendo. **Un'affermazione di documentazione su una proprietà
osservabile dovrebbe avere un test che la esegue, e il test dovrebbe citare il documento.** È già il
mestiere di `ThePromptAndItsGenerationTest`, che lega una proprietà del prompt a un'azione obbligatoria.

### 4.3 — Un'invariante mantenuta a mano, che una sola chiamata rompe in silenzio

Tre finding hanno la stessa forma: una regola vera, scritta in un commento, che nessun meccanismo
impone, e un chiamante che non la rispetta.

| Invariante | Dove è scritta | Chi la rompe | Finding |
|---|---|---|---|
| «scoperto va bene solo perché sta dietro qualcosa di coperto» | commento in `MemoryService` | `SelfReportNotes` + `/check-in` | **C-1** |
| «una domanda con una foto è una chiamata con una foto, qualunque schermata l'abbia mandata» | commento in `ChatService:268` | `MealEstimateService:232` | M-4 |
| «i due rami distruttivi devono confermare con una lettura autorevole» | implicita in `StravaSyncService:143` | i rami `delete` e revoca | A-1 |

**Correzione architetturale unica.** È lo schema che il progetto ha già risolto altrove e sa nominare:
`CLAUDE.md` racconta come `MarkedDates` e `TrainingWeekPosition` siano nati perché *«un blocco di prompt
scritto come metodo privato raggiunge una superficie sola»*, e come `NoteAgeingTest` tenga in passo due
posti che devono concordare. Le tre invarianti sopra meritano lo stesso trattamento: un test che
enumeri **tutti** i chiamanti e pretenda che ognuno passi dal punto giusto — «ogni servizio che
costruisce un `Media` passa da `photoAllowance`», «ogni `recordCall(UNCAPPED_PREFIX + …)` sta accanto a
un `model.embed()`, mai a un `client.prompt()`».

### 4.4 — Un controllo di sicurezza che poggia su un solo file di configurazione, senza rete sotto

Tre finding dipendono interamente da un file di deploy o da una variabile d'ambiente, senza alcuna
difesa applicativa di riserva:

- **A-2** — il throttle di login regge solo se il proxy neutralizza gli header `Forwarded`. Il
  `Caddyfile` non lo fa, e **su Railway quel file non è nemmeno in gioco**.
- **M-13** — il `permitAll` dell'actuator regge solo finché `MANAGEMENT_SERVER_PORT ≠ PORT`.
- **M-6** — la regola «le foto non toccano il disco» regge solo se due default del runtime vengono
  spenti, e non lo sono.

**Correzione architetturale unica.** Due percorsi di deploy documentati (Railway e Caddy) significano
che **nessun controllo di sicurezza deve dipendere dalla configurazione di uno solo dei due**. Dove la
difesa è configurativa, serve una verifica applicativa che fallisca rumorosamente all'avvio: un
`@PostConstruct` che rifiuti di partire se la porta di management coincide con quella pubblica; un
`ClientIpResolver` che non si fidi ciecamente di ciò che il framework gli consegna. Il costo è basso e
la proprietà smette di dipendere da quale dei due ambienti sia attivo.

---

## 5. Cosa NON ho potuto verificare

L'elenco è parte del risultato: senza, «tutto a posto» e «non ho guardato» si somigliano.

**Nessuna prova a runtime contro un'istanza viva.** È il limite più importante. La prima revisione in
`docs/SECURITY-REVIEW.md` fu *misurata* contro un'applicazione in esecuzione con un database vero — «did
the row change». Questo audit ha letto il codice fino ai chiamanti e ha **eseguito componenti isolati**
(il parser FIT con l'SDK reale per misurare l'heap; il sanificatore HTML contro 32 payload; il bytecode
di Spring per il cookie e per l'header `Forwarded`), il che è più di una lettura ma meno di una prova
end-to-end.

**Non ho eseguito `mvn -o test`.** L'incarico era in sola lettura. Va inoltre notato che su questo
checkout Windows circa 19 test di `app.myono.view` falliscono per i fine riga CRLF, il che avrebbe reso
l'esito ambiguo proprio sui test dell'allow-list dell'output. Le affermazioni sui test in questo
documento riguardano **cosa asseriscono**, non se passano — e M-1 è esattamente il caso di un test che
**passa** senza verificare la proprietà che gli dà il nome.

**Il comportamento reale dell'edge proxy** (A-2). Ho confermato che Spring legge `Forwarded` con
precedenza (bytecode) e che Caddy non gestisce quell'header (documentazione ufficiale). Non ho potuto
eseguire il proxy — Docker non è attivo su questa macchina. Test diretto, un minuto:
`curl -H 'Forwarded: for=198.51.100.7' -d 'username=a@b.c&password=x' https://<dominio>/login`
ripetuto 40 volte con valori diversi; se non arriva mai un 429, è confermato. **Va rifatto
separatamente su Railway**, dove il proxy è un altro e le fonti pubbliche si contraddicono.

**Quale dei due percorsi di deploy è effettivamente in produzione.** Il repository contiene sia
`compose.yml` con Caddy sia una sezione Railway in `DEPLOYMENT.md §6`, e i commenti nel `Dockerfile`
parlano di fatture Railway. Diversi finding cambiano peso a seconda della risposta.

> **Risposta, 2026-09-17: Railway, e adesso è l'unico.** `compose.yml`, `compose.dev.yml` e
> `deploy/Caddyfile` sono stati cancellati. Due conseguenze sui finding di sopra, in direzioni
> opposte: `M-12` si chiude, e `A-2` **peggiora** — la remediation poggiava per metà sul `Caddyfile`,
> che non c'è più, quindi resta solo la difesa lato applicazione, che non è stata scritta.

**Le impostazioni del repository e della piattaforma GitHub**: il default di *Workflow permissions*
(M-11), l'eventuale persistenza del segreto inutilizzato `NVD_API_KEY` dopo `2bc21a1`, la visibilità
pubblica o privata del repository (che decide la severità di M-12), le branch protection rules.

**I valori effettivi delle variabili d'ambiente in produzione.** In particolare: se
`MANAGEMENT_SERVER_PORT` sia mai stata portata sulla porta pubblica (M-13), se `APP_PUBLIC_BASE_URL`
sia valorizzata — se fosse vuota, nessuna subscription verrebbe registrata e **A-1 non sarebbe
sfruttabile su quel deploy** — e il valore reale di `strava_subscription.id`, che decide se A-1 costa
ore o settimane.

**La chiusura transitiva completa delle dipendenze.** `mvn -o dependency:tree` non è eseguibile:
`maven-dependency-plugin` non è nel repository locale e l'incarico vietava di andare in rete per la
build. La verifica è stata fatta leggendo il BOM genitore in `.m2` e le versioni effettivamente
risolte, il che dà certezza sul primo livello e sulle librerie elencate, **non** su una dipendenza di
quarto livello che nessuna delle due prove tocca. Per chiuderla: `mvn dependency:tree -Dverbose`, o il
`cyclonedx-maven-plugin` che il BOM già gestisce.

**Se i volumi Railway siano cifrati a riposo** (B-11) e **se il DPA con OpenAI esista e l'account sia
configurato per la non-conservazione**: entrambe questioni contrattuali, non deducibili dal codice.

**Il contenuto storico delle colonne che oggi vengono sanificate in scrittura**
(`dashboard_comments.comment`, `ai_summary`, `ai_feedback`). Tre dei quattro `th:utext` sanificano in
scrittura, quindi una riga scritta prima che la sanificazione esistesse resterebbe grezza per sempre.
Nel repository non c'è traccia di un percorso non sanificato, ma la prova definitiva è una query: la
policy non ammette **alcun** attributo, quindi qualunque riga contenente `<tag attributo=` è anteriore
al sanificatore.

**Il modo di fallimento di ogni `@Tool` senza `USER_ID_KEY`** (M-9). È la verifica che decide se quel
finding è Medio o Alto.

**Un attaccante con accesso in scrittura diretto al database** non è nel modello di minaccia coperto.

---

## 6. Piano di remediation, per rapporto impatto/sforzo

### Subito — poche righe, impatto alto

| # | Azione | File | Sforzo |
|---|---|---|---|
| 1 | Togliere `UNCAPPED_PREFIX` da `SelfReportNotes` e far passare la chiamata da `budget.reserve(...)`; aggiungere un rate limiter su `DailyCheckInController` | `SelfReportNotes.java:124`, `DailyCheckInController` | **1 riga + 3** |
| 2 | ~~Legare il Postgres di sviluppo alla loopback~~ — **fatto il 2026-09-17**: il file è stato cancellato e il comando che lo sostituisce parte già su `127.0.0.1` | ~~`compose.dev.yml:15`~~ `README.md` | **fatto** |
| 3 | `setCookieCustomizer(c -> c.setAttribute("SameSite", "Lax"))`, e correggere javadoc + `SECURITY-REVIEW.md` | `SecurityConfig.java:380-394` | **1 riga + 2 doc** |
| 4 | `removeUserTokens(email)` e `stravaSync.disconnect(userId)` nel percorso di cancellazione account | `GdprService.java:104-108` | **2 righe** |
| 5 | Decidere su A-3 e allineare codice e informativa nello stesso commit | `CoachPrompt.java:272` **o** `privacy-policy-*.html` | **1 riga + doc** |
| 6 | Timeout espliciti sul client OpenAI | `AiConfig.java` | **~5 righe** |
| 7 | Foto dei pasti sulla corsia `photoAllowance` | `MealEstimateService.java:232-239` | **2 righe** |
| 8 | Aggiornare i quattro pin: tomcat 10.1.59, jackson 2.21.6, postgresql 42.7.13, **aggiungere** logback 1.5.38 | `pom.xml:26-34` | **4 righe** |
| 9 | `permissions: contents: read` e `persist-credentials: false` in CI | `.github/workflows/ci.yml` | **2 righe** |
| 10 | `ImageIO.setUseCache(false)` e `spring.servlet.multipart.location` su tmpfs | avvio + properties + Dockerfile | **3 righe** |

### A breve — richiedono una modifica di struttura

11. **Riscrivere il parsing FIT in streaming** (C-2) con `Decode` + `MesgBroadcaster`, e ricalibrare
    `max-samples` su `Runtime.maxMemory()`. È il finding con l'impatto più alto e lo sforzo più alto
    del gruppo, ma finché resta, un upload è un riavvio.
12. **Chiudere i due rami distruttivi del webhook** (A-1) con una verifica autorevole verso Strava
    prima di cancellare, e rendere il rate limit per `owner_id`, spostandolo dopo il controllo di
    sottoscrizione.
13. **Difesa in profondità sull'IP** (A-2). Era `header_up -Forwarded` nel `Caddyfile` **e** un
    `ClientIpResolver` che non si fidi ciecamente. **Dal 2026-09-17 il `Caddyfile` non esiste più**,
    quindi la prima metà è caduta e non resta una difesa in profondità: resta una difesa sola, ed è
    quella lato applicazione, che non è ancora stata scritta. L'audit già notava che «su Railway quel
    file non è nemmeno in gioco» — adesso non è in gioco da nessuna parte, il che alza questa voce
    invece di chiuderla. Più il test d'integrazione che il commento descrive già.
14. **Verificare il fallimento chiuso di ogni `@Tool`** senza `USER_ID_KEY` (M-9): decide una severità
    e vale come contenimento del CVE Spring AI fino a Boot 4.
15. **Prenotazione atomica dei tetti AI** (M-7) e tetto per token accanto a quello per chiamate (M-8).

### Strutturale — ciò che impedisce il ripetersi

16. **Spostare a runtime i tre test che leggono il sorgente** (§4.1), sulla forma che `CookieFlagsTest`
    e `WhyDidYouSkipItTest` già usano.
17. **Un test per ciascuna invariante mantenuta a mano** (§4.3), nello stile di `NoteAgeingTest`.
18. **Un `@PostConstruct` che rifiuti di partire** se `management.server.port` coincide con
    `server.port` (M-13), e la stessa forma per ogni controllo oggi solo configurativo (§4.4).
19. **Reintrodurre la scansione delle dipendenze** (M-11): `dependabot.yml` costa sei righe e copre
    anche il pinning delle action. Allineare `DEPLOYMENT.md:717` a ciò che il repository fa davvero — e
    notare che Dependabot **non** avrebbe visto le due advisory logback, quindi la revisione umana resta
    necessaria e va scritta come tale.
20. **Una voce in `docs/DECISIONS.md`** sulla strategia post-EOL di Boot 3.5: cosa si fissa a mano,
    cosa si accetta come gap fino a Boot 4, e **con quale data di revisione**. Oggi va dedotta da un
    commento nel pom.

---

## 7. Cosa è stato verificato ed è corretto

Elencato perché in un audit il silenzio e il «non ho guardato» si somigliano, e perché è la ragione per
cui la lista sopra è corta.

- **Isolamento per atleta: regge.** 131 mapping tracciati, 56 finder con vincolo utente e 52 predicati
  `user_id = ?` letti. Nessun endpoint accetta un'identità dal client. Le risorse annidate
  (`/plans/{planId}/exercises/{exerciseId}/sets/{setId}`) passano sempre dall'aggregato con
  `findByIdAndUserId` e poi navigano in memoria — è il punto in cui questo tipo di applicazione di
  solito cede. I due finder senza vincolo utente sono raggiungibili solo da job schedulati. Le due sole
  annotazioni `@Cacheable` hanno l'atleta in chiave.
- **Nessuna SQL injection.** I due soli punti in cui una stringa entra nel testo SQL fuori da un
  placeholder sono un nome di colonna da un enum a sette costanti e un nome di tabella iterato da una
  costante privata. Le query pgvector passano il literal **come parametro** (`embedding <=> ?::vector`).
  Nessun controller accetta `Pageable` o `Sort` dalla request, quindi il classico buco dei property
  name attaccabili non esiste.
- **Nessuna XSS sfruttabile.** I quattro `th:utext` sono tracciati fino al punto di scrittura e passano
  tutti dal sanificatore OWASP, che consente 20 elementi e **zero attributi**. Verificato **eseguendolo**
  contro 32 payload, inclusi i vettori mXSS classici (`noscript`, `mglyph`), `<base>`, `<meta refresh>`
  e `javascript:`/`data:` in Markdown: nessun attributo è sopravvissuto, e `script`/`style`/`iframe`
  hanno il contenuto eliso. Zero `innerHTML`/`eval` nel JS statico; zero `hx-vals`; `allowEval:false`
  nella config HTMX. La foto profilo è ri-codificata in JPEG con content-type costante e `nosniff`.
- **Nessun SSRF.** Un solo client HTTP in uscita (Strava), con path costanti e segmenti variabili
  tipizzati `long`. Nessuna funzione «scarica da questa URL». Il client JDK non segue i redirect. Nessun
  `TrustManager` o `HostnameVerifier` permissivo in tutto il sorgente. Sei punti di redirect letti: tutti
  vincolati a liste chiuse o a validazione di path locale.
- **OAuth Strava: corretto.** `state` da 32 byte di `SecureRandom`, in sessione, **rimosso
  incondizionatamente** all'ingresso della callback (quindi monouso anche su ritorno invalido),
  confrontato con `MessageDigest.isEqual`. Lo `scope` è verificato per voci separate, non con
  `contains`. Il codice di autorizzazione non viene mai loggato.
- **Crittografia dei token Strava: corretta, e nel punto in cui questo codice di solito sbaglia.**
  `AES/GCM/NoPadding`, chiave da 32 byte con rifiuto esplicito se la lunghezza non torna, **IV da 12
  byte generato da `SecureRandom` a ogni `encrypt`**, tag a 128 bit. Nessun IV costante, nessun riuso.
- **Casualità: nessun difetto.** Zero `java.util.Random`, `Math.random()`, `ThreadLocalRandom` in tutto
  `src/main/java`. Gli UUID v7 (prevedibili per costruzione) sono usati **solo** come chiave primaria:
  nessun URL pubblico porta un id, non esistono link di condivisione né capability token, e la foto
  profilo è servita da una rotta **senza id**.
- **Nessun segreto è mai stato committato.** Scansione a livello di blob su **tutti i 5.451 blob
  testuali** mai entrati nel repository (869 commit, `main` più 55 branch remoti), su sei famiglie di
  chiavi più hash bcrypt, hex a 40 caratteri e base64 da 32 byte. Zero. `.env` mai committato, `.idea/`
  mai committato e privo di `dataSources.xml`. **Nessun dato personale in nessuna delle 84 migrazioni**,
  su tutta la storia. Le tre fixture `.fit` sono sintetiche (decodificate: zero GPS, nessun seriale).
- **Nessun fail-open sui segreti mancanti.** Chiave Strava vuota → `IllegalStateException`; connettore
  spento finché non ci sono tutte e tre le variabili. `OPENAI_API_KEY` vuota → chat ed embedding
  disattivati prima che il contesto esista.
- **CSRF: completo, incluso HTMX** — che è dove queste applicazioni perdono di solito. Il layout rende
  i due meta tag e `app.js` registra **un solo listener globale** su `htmx:configRequest`; tutti i form
  usano `th:action` (quindi anche l'hidden field), e i due `fetch` manuali **si fermano** se i meta tag
  mancano. Fail-closed in ogni ramo. L'esenzione è chirurgica: un solo path, non un prefisso.
- **Nessun `@GetMapping` scrive**, su tutti e 37 — verificato uno per uno. `ChatController` accetta
  `?ask=` ma non invia, con il commento che spiega perché.
- **Header di sicurezza: presenti ed efficaci**, e verificati da un test d'integrazione che interroga
  una risposta vera (`WebSecurityIT:89-102`): `nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy:
  no-referrer`, `Permissions-Policy`, CSP senza `unsafe-inline` né `unsafe-eval`, HSTS un anno.
  `.defaultsDisabled()` non è mai chiamato.
- **Actuator: esposto correttamente.** Nessun dato personale sugli endpoint (tag a bassa cardinalità
  verificati uno per uno), `health.show-details` al default `never`, `env`/`heapdump`/`threaddump`/
  `loggers` non esposti, 9091 non pubblicata da compose né proxata da Caddy.
- **Superficie AI a prova di prompt injection sul piano della tenancy.** Nessuno dei tool esposti al
  modello dichiara un `userId`: l'id è messo nel `ToolContext` dal server e riletto con fallimento duro.
  I due soli UUID accettati dal modello finiscono in query vincolate anche per `user_id`.
- **`AI_UNLIMITED_ACCOUNTS` non è aggirabile**: confronto per **appartenenza esatta a un insieme**, non
  `String.contains` — e l'email non è modificabile (nessun `setEmail`, nessun endpoint di cambio,
  indice unico su `lower(email)`).
- **`PublicPathsTest` funziona davvero**: l'elenco atteso corrisponde riga per riga a `SecurityConfig`,
  compresi `/terms` e `/webhooks/strava`. Il guardrail è vivo, non decorativo.
- **Dockerfile**: non-root (`USER 1001`), nessun segreto nei layer, devtools escluso dal repackage.
- **Asset vendorizzati integri**: SHA-256 di htmx 2.0.4 e Chart.js 4.4.7 **identici** ai tarball npm
  ufficiali.
- **Nessuna ReDoS**: ogni `Pattern.compile` è su una costante, nessuno è costruito da input utente.
- **Nessuna deserializzazione insicura, nessun XXE, nessun command injection, nessun LDAP/XPath**: zero
  occorrenze di `ObjectInputStream`, default typing, parser XML, `Runtime.exec`, `ProcessBuilder`,
  `SpelExpressionParser` in tutto `src/main/java`.

---

*Audit in sola lettura. Nessun file di codice, configurazione o test è stato modificato; questo
documento è l'unico file creato.*

