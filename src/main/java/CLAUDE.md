# Regole: il codice Java

Si carica quando Claude Code lavora in `src/main/java/` o sotto. Le regole che valgono ovunque sono nel
`CLAUDE.md` in radice, che ha anche la mappa di tutti gli altri.

## Classi e codice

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

**`List.of(...).contains(null)` throws.** The JDK's immutable collections raise
`NullPointerException` rather than returning `false`. Any optional request parameter checked against
one is a 500. **E ogni id che può mancare**: il `planExerciseId` di un esercizio aggiunto durante la seduta, cercato nel
`Set.of` delle voci sotto un dolore, fermava «Termina» con un 500 (06/11, `AnExerciseEasedForAPainTest`).

**Un record copia le collezioni che riceve, quindi si costruisce quando sono complete** (13/11, SpotBugs a zero).
Ogni record con una `List`, un `Set` o una `Map` le copia nel costruttore compatto, in una vista che non si cambia e che
tiene i null (`x == null ? null : Collections.unmodifiableList(new ArrayList<>(x))`): una lista riempita dopo aver
creato il record non arriva al record. `ChatDay.group` lo faceva, e la chat si vedeva senza messaggi. Un record nuovo
nasce con la copia: SpotBugs la chiede (`EI_EXPOSE_REP`).

**Un campo ripetuto letto come `List<String>` si spezza sulla virgola quando arriva una volta sola.** Con un valore solo
Spring converte la stringa in elenco dividendola alle virgole: «14,2» diventa «14» e «2», due righe (25/10, il foglio delle
analisi, visto con `TheLabPagesRenderTest.theFormArrivesAsWritten`). Un modulo con campi ripetuti che possono portare una
virgola - un numero italiano, un testo - si legge con `@RequestParam MultiValueMap<String, String>` (`LabController.save`).

**Per dire che un metodo Java e' morto servono tre ricerche, non una.** La chiamata `nome(`,
l'accesso per proprieta' di Thymeleaf (`${x.nome}` per `getNome()`) e il **riferimento a metodo**
`::nome`, che non ha parentesi. Un setaccio che cerca le parentesi dichiara morti quattro metodi vivi
- `AthleteGoal::impliesRunningAndGym` e compagni - e se ne accorge il compilatore, cioe' dopo averli
tolti. Una quarta strada il compilatore non la vede: una prova che prende il metodo **per nome**
(`getMethod("ask", ...)`). Il 24/09 la compilazione pulita era verde e la suite no: per questo dopo
una potatura si esegue tutto, non si compila soltanto. E una quinta, che non vede nemmeno la suite:
un record servito come JSON, i cui componenti li legge **per nome** uno script (`app.js`,
`health-sync.js`) da quello che scrive Jackson - `TelemetrySeries.offsets` non ha un chiamante in
Java e senza di lui i grafici sono vuoti. `TheJsonTheScriptsReadKeepsItsNamesTest` tiene quei nomi.
E il complementare vale per il foglio di stile: una classe che non compare in nessun template puo'
essere viva perche' il nome si costruisce a runtime (`"day-" + state.name()`,
`'programme-' + intensityClass()`), quindi prima di togliere una regola si cerca anche il
**prefisso**.
E un **attributo di modello** non si legge solo nei template: `gatherBanners` prende tre valori dal
modello con `getAttribute`, una pulizia che li ha cercati solo in `templates/` li ha tolti, e tre
avvisi della home sono spariti senza che niente andasse rosso. Si cerca il nome anche in
`src/main/java` (`TheHomeBannersAreLitTest`).

**Un campo che il modulo non manda arriva nullo, e l'handler non lo scrive.** Tre volte nello
stesso giro, tutte silenziose: la nota di un record (S-143), la nota della seduta che «Termina» non
porta (S-146), l'ora e la durata di una gara che il modulo di modifica non aveva (S-147) - l'handler
leggeva il parametro, riceveva null e cancellava quello che c'era. Quando un modulo perde un campo,
l'handler perde il parametro nello stesso commit. Quando un handler serve pagine che chiedono cose
diverse, chi salva dice cosa la sua pagina ha chiesto (`AthleteDiscipline.Asked`, S-148), e solo lì
il vuoto cancella. `AFormSendsWhatItsHandlerReadsTest` tiene le coppie in cui l'assenza cancellava.

**Due gesti della stessa pagina sono due transazioni sulla stessa riga, e una riga intera riscritta
rimette quello che l'altra ha appena scritto.** La spunta persa (26/09): scrivo il carico e tocco subito la
spunta, l'uscita dal campo e la spunta partono nello stesso istante, e il salvataggio del campo - che la
spunta non la manda - riscriveva la serie intera con la spunta com'era quando l'aveva letta: a schermo
spuntata, nel database no, 7 volte su 30. Un'entità che la pagina salva da più di un gesto porta
`@DynamicUpdate` (`WorkoutSetLog`, e prima `UserAccount` per S-101, e dal 05/10 `TrainingPlanExercise`: la lettura del
carico in sottofondo cancellava un collegamento al catalogo, `ALinkIsNotLostToTheLoadReadingIT`; e `WorkoutExerciseLog`: un
salvataggio del tracker a metà cancellava la spunta di un altro gesto, `TwoGesturesOnAWorkoutRowIT`; e `TrainingPlan` e
`TrainingPlanSet`, con la scheda che si modifica dove si legge: il titolo e ogni carta si salvano con richieste loro, e
una carta rimetteva il nome di prima sopra al titolo appena cambiato, `ATitleIsNotLostToACardIT`), e ciascun gesto scrive le colonne che
cambia; una colonna che un gesto solo deve scrivere si può anche aprire con un `UPDATE` suo. Si prova con
una IT che intreccia le due transazioni (`ATickIsNotLostToTheFieldLeftIT`), non con i mock: la riga intera
la scrive Hibernate al commit.

**Quello che sta fuori dal database viene dopo il commit.** Un file cancellato dal disco o una chiamata a un
fornitore non tornano indietro con la transazione: fatti prima, una cancellazione
dell'account fallita lasciava l'account senza i suoi file e scollegato (verifiche del taglio 9, 27/09). Si fanno
dopo, solo se la riga se n'e' andata davvero, e un loro fallimento si scrive nel registro invece di diventare un
500 su un lavoro riuscito (`GdprService.forgetTheFiles`).

**Un gestore d'eccezione non ha gli advice.** I metodi `@ModelAttribute` dei `@ControllerAdvice` (il tema,
il colore, il cassetto, «Uso di oggi») girano per un handler, non per un `@ExceptionHandler`: le pagine
d'errore uscivano rosa, senza tema, con «MENU» nel cassetto e un bottone solo nel selettore del colore
(taglio 9, D1, 27/09). Una pagina resa da `GlobalMvcExceptionHandler` prende il modello da `LayoutModel`, che
chiama gli stessi metodi degli advice; sul 500 senza toccare il database. E un indirizzo a cui la sicurezza
manda (`setErrorPage("/error/403")`) va servito da un controller, o il forward finisce su «Non trovato»
(`ForbiddenPageController`, E7). `AnErrorPageWearsTheAthletesLookTest`.

**Chi sposta o toglie un metodo si porta dietro il suo javadoc.** Lasciato li', resta impilato sopra
il javadoc del metodo dopo: non documenta niente, e chi legge lo prende per la descrizione di quello
sotto. Lo scan del 23/09 ne ha trovati trenta, e in un caso su tre descrivevano un comportamento che
non c'era piu' - cinque controller che "leggevano gli upload con `getBytes()`" mentre delegavano gia'
a `PhotoIntake`. `NoJavadocIsStackedOnAnotherTest` li rifiuta. Lo stesso vale per un commento che
cita un test o un metodo per nome: quando il nome cambia, il commento mente (`CoachAsksAboutOldNotesTest`
e `NightlyJobs.purgeHealthRequestLimits` non esistono con quel nome). Per i `{@link}` lo dice il
compilatore: `-Xdoclint:reference/private` nel `pom.xml` ferma la build su un link a qualcosa che
non c'e' piu' - o a una classe che il file non importa, e allora si scrive il nome completo.

**A cycle between beans and nothing boots, with the suite green.** Spring Boot refuses circular
references at start-up, and no unit test here starts the context - they build services by hand,
with mocks, and the `*IT`s that would start it skip themselves without Docker. So the cycle reaches
the deploy, which is where `a3a3f44` died: `HeavyLegs` called `ExerciseReader`, the reader needs the
model client, the client needs the coach's tools, the tools need the week planner, and the planner
needed `HeavyLegs`. Anything that sits under the coach's tools must not depend on the model client:
publish an event (`UnreadExercisesSeen`) or take an `ObjectProvider`, which is what
`CoachOperations` already does for the writers. `TheBeansHaveNoCycleTest` reads the graph from the
constructors and the `@Bean` methods and prints the whole circle when there is one.

**Jackson 3 (dal 18/10) solleva dove Jackson 2 rispondeva vuoto.** `asText()` su un oggetto, `asInt()` su un testo che
non è un numero e `textValue()` su un nodo che non è testo sono eccezioni: in una risposta del modello, cioè in JSON che
non decidiamo noi, si scrive la forma con il default (`asString("")`, `asInt(0)`, `stringValue(null)`). `JacksonException`
non è più controllata, e i default dell'applicazione restano quelli di Jackson 2 (`spring.jackson.use-jackson2-defaults`:
con quelli di Jackson 3 il catalogo degli esercizi non si leggeva). Una prova che costruisce un mapper a mano usa
`TestJson.mapper()`.

**Dietro Cloudflare l'indirizzo è `CF-Connecting-IP`, e solo con il segreto** (21/11, `OriginGate`): l'ultimo passaggio di
`X-Forwarded-For` è Cloudflare per tutti. Chi legge l'indirizzo passa da `ClientIpResolver.resolve`, che lo prende dalla porta;
`CF-Connecting-IP` letto altrove lo scrive chiunque chiami Railway direttamente (`OriginGateTest`).

**Un indirizzo IPv6 arriva fra parentesi quadre** (Spring Framework 7): `getRemoteAddr()` dà `[2001:db8::1]`, e si legge
solo da `ClientIpResolver.resolve`, che le toglie. Letto altrove, ogni indirizzo di una /64 diventava un secchio suo
(`ALoginIsLimitedPerAccountTest`, 18/10).

## Le cache

- **Cache only what is cheap to lose.** `CacheConfig` is the pattern: recomputable results, never
  entities, and **every cache declares both a maximum size and an expiry**, because an unbounded
  in-memory cache is a slow memory leak that grows with the number of athletes. And a cache key
  names the athlete — see the ownership rule above, which `CacheKeyTenantTest` enforces.

### What does it open?

- **Deny by default.** Only login, registration and static assets are public; a new endpoint is
  authenticated unless someone deliberately opens it. Ownership is inside the query, never a layer
  on top, and never a parameter the browser supplies.
- **Una pagina degli admin sta sotto `/admin/`, e basta** (22/11, «Utenti» e «App»): `AdminGate`, registrato sul percorso,
  chiede ad `AdminAccounts` con l'id della sessione e per chiunque altro risponde «Non trovato», come un indirizzo che non
  c'è. Una rotta nuova lì sotto è chiusa da sé; un controllo per metodo, `hasRole("ADMIN")` o un comando in chat sono le
  strade che questa scelta chiude (`TheAdminPagesIT`). Un errore che arriva prima del cancello - il metodo sbagliato, un 405
  - per chi non è admin è «Non trovato» anche lui (`AdminGate.hides`, in `GlobalMvcExceptionHandler`). Un dato di più atleti che quelle pagine mostrano non va in cache.
- **Un limite si conta sul soggetto giusto.** Un atleta con `RateLimiter.tryConsumeFor(id, ...)`,
  sul ripiano degli atleti; uno sconosciuto con `tryConsume` e la sua **rete**
  (`ClientIpResolver.networkOf`: un IPv6 è un /64 intero). Una chiave di atleta fra quelle degli
  sconosciuti si fa cacciare dalla loro piena, e un indirizzo esatto è un secchio nuovo a ogni
  richiesta (giro 3, S-152; `AnAthletesLimitIsNotWashedOutByStrangersTest`).
- **Never trust what came in.** Every request parameter is validated server-side — a disabled field,
  a hidden input and a client-side check are all things the sender controls. Identifiers come from
  the session, not from the form.
  **Nemmeno un consenso**: `consent: true` nel corpo di un caricamento della salute lo scrive il mittente,
  e bastava - una pagina rimasta aperta ridava un consenso appena ritirato (taglio 9, D6). Il consenso che
  vale è quello tenuto dal server, letto nella stessa transazione della scrittura
  (`HealthConsentRepository.readUnderConsent`), e chi cancella lo toglie per primo
  (`AWithdrawnConsentIsNotGivenBackIT`) - tutte e tre le strade: `PhoneImports`, il reset e l'account
  (`AccountResetRepository.takeTheGates`). L'account non lo faceva, e con un caricamento a metà era un deadlock
  (verifiche del taglio 9, `AnAccountDeletionWaitsForTheWorkInFlightIT`). **E una lettura spenta** da «I tuoi consensi»
  (23/10, `phone_reads_off`) la guarda il caricamento prima del cancello e non scrive niente: la pagina che la salta è una
  comodità, non il confine (`ASwitchedOffReadingIsNotWrittenTest`, `TheConsentSwitchesIT`).
- **Una sessione chiusa dal registro ha la sua strategia** (`SecurityConfig.expiredSession`): senza, la quarta
  sessione, il cambio della password e l'account cancellato altrove rispondevano 200 con la frase inglese di Spring,
  anche all'API. Non e' la sessione *non valida* (`StaleVisit`): due porte diverse (taglio 9, `WebSecurityIT`).
- **Un modulo scaduto ha due porte anche lui.** Una richiesta senza il cookie del gettone CSRF
  (`MissingCsrfTokenException`: il browser chiuso, i cookie cancellati) Spring la manda alla **strategia della sessione
  non valida**; solo un gettone che non combacia con il cookie arriva al gestore degli accessi negati. Il piano
  del taglio 10 correggeva la seconda, e la registrazione scaduta avrebbe continuato a finire sull'accesso: il caso che
  succede e' il primo (critica del server, E1). Le regole stanno in un oggetto solo che fa tutte e due (`StaleVisit`), e
  tutte e due chiedono prima chi è: chi ha fatto l'accesso prende il 403. Si provano sulla catena vera (`WebSecurityIT`,
  MockMvc con i filtri di Spring): una catena di filtri costruita a mano non ha il cablaggio di `CsrfConfigurer`, ed e'
  verde anche sulla porta sbagliata. **E un flash scritto da un filtro** passa dal gestore del DispatcherServlet
  (`BoundedFlashMaps`, al piu' cinque per sessione, S-201) con la pagina di arrivo dichiarata (`setTargetRequestPath`):
  un `new SessionFlashMapManager()` non ha tetto, e senza destinazione il flash lo prende la prima richiesta della
  sessione. Per chi non è entrato un flash non c'è più (sotto).
- **Chi non è entrato non ha una sessione, mai** (14/11, «fai come Fedelix»). Le sessioni stanno in memoria per
  mezz'ora, e ogni risposta a uno sconosciuto che ne apriva una era un modo di riempirla (giro 10, S-238 e S-202; e la
  registrazione scaduta con il suo flash, in un ciclo da un indirizzo solo). Il gettone CSRF sta nel cookie
  `__Host-XSRF` (`FormTokens`: `HttpOnly`, `Secure`, `SameSite=Lax`, `Path=/`), e un rifiuto si disegna con un
  **inoltro della richiesta rifiutata**, mai con un redirect e un flash: l'accesso sbagliato a `/login/refused`
  (`FailedLoginHandler`), la registrazione senza gettone a `/register/expired` (`StaleVisit`), la registrazione che
  passa va a `/login?registered`. Un percorso di inoltro è suo, perché l'inoltro tiene il metodo, ed è in
  `PUBLIC_PAGES`. Un cookie morto si cancella, non si sostituisce. Il gettone cambia all'accesso con la password, non al
  rientro del «ricordami» (`SecurityConfig.rotateAtSignIn`). **E un modulo da un altro sito non riceve un cookie**:
  il `SameSite=Lax` dell'atleta non parte, e un `Set-Cookie` nella risposta - la sessione, il gettone - sostituiva il
  suo. `StaleVisit` lo riconosce da `Sec-Fetch-Site` (o dall'`Origin`) e risponde 403 dov'è, e `FormTokens` con la
  stessa domanda non scrive il gettone. Si prova sul Tomcat vero, per HTTP (`ASessionOpensOnlyWhereItIsCountedIT`):
  MockMvc non scrive `Set-Cookie: JSESSIONID` e non esegue gli inoltri.
- **Un filtro prima di quello di «Mantieni l'accesso» chiede di chi è il cookie, e non lo usa** (14/11): `UploadGate` sta
  prima del controllo del gettone, quindi prima del rientro dal cookie, e un atleta ricordato con la sessione scaduta
  perdeva la foto sulla pagina d'accesso. Si chiede con `GracefulRememberMeServices.rememberedUsername`, che legge e basta:
  un secondo `autoLogin` sulla stessa richiesta ruota il token due volte, e la seconda rotazione è un furto (via i token
  dell'atleta su ogni dispositivo).
- **Un invio di file ha un numero massimo, e oltre quello si rifiuta prima di aprirne uno** (Luca, 25/11, con 36 foto scelte
  sotto «fino a 6»: *«ogni selettore di file deve avere un controllo sia front-end che backend e rifiutare subito la richiesta
  se il numero di file è maggiore del max senza nemmeno leggerli, per non consumare memoria»*). Il numero è una costante sola
  per superficie (`PhotoIntake.Most`: chat, grafici, pasto, scheda alimentare, analisi e referti, schede; gli import con
  `ImportController.MAX_FILES_PER_REQUEST`), e l'handler lo chiede **in cima, prima di ogni tetto, consenso o lettura**
  (`PhotoIntake.overTheMost`): un invio rifiutato non consuma il tetto dell'ora e non apre un file. `PhotoIntake.from` vuole il
  numero (il compilatore lo chiede) e lo ricontrolla prima di guardare le misure; il servizio che legge tiene il suo per chi
  non passa da lì. Fino al 25/11 lo contavano solo i servizi, dopo che ogni foto era stata copiata e decodificata. Un endpoint
  nuovo che riceve file fa lo stesso, e il suo selettore porta il numero (`src/main/resources/CLAUDE.md`;
  `PhotoIntakeTest`, `OneUploadForReportsAndLabsTest`, `EveryFileChooserHasItsMostTest`).
- **Il BCrypt è uno alla volta, e mai dentro una transazione** (14/11, `BoundedPasswordEncoder`): un posto, due secondi
  di attesa, poi `ServerBusyException` (503, `Retry-After: 5`, «Troppe richieste in questo momento»); e una rete ha al
  più un calcolo in fila. Un servizio nuovo che controlla o calcola una password lo fa fuori da `@Transactional` - due
  secondi di attesa con una connessione in mano fermano il pool - e un rifiuto «occupato» non è un tentativo:
  `LoginThrottleFilter` restituisce i gettoni (`TheHashIsOutsideTheTransactionTest`, `ABusySignInIsNotAnAttemptTest`).
- **Una riga di registro per un rifiuto ha il tetto del rifiuto** (14/11): un rifiuto non costa niente a chi lo manda,
  e una riga `SECURITY` per ognuno riempiva il registro. Si scrive solo per `RateLimiter.Answer.FIRST_REFUSAL`, il
  primo di una chiave nella sua finestra (`RateLimiter.consume`).
- **La posizione si chiede solo dalle pagine della corsa** (10/10): `PagePermissions` scrive la `Permissions-Policy` scegliendo dal
  percorso, `geolocation=(self)` sui soli `GET /allenamento/corsa` e, dal 12/10, `GET /allenamento/ripetute`. Un secondo scrittore accanto a quello di Spring non scrive
  niente (Spring scrive per primo, e solo se l'intestazione non c'è): una pagina nuova che chiede un permesso del telefono va
  lì, con la sua prova (`TheLocationIsOnlyForTheRunTest`, `WebSecurityIT`). È difesa in profondità, non il confine: WebKit
  non la applica, e la barriera è la CSP. La fotocamera (07/12, quella del pasto) è su ogni pagina tranne la corsa, non solo
  sulla home: la home arriva anche senza ricaricare, e un documento tiene l'intestazione con cui è nato.
- **Un corpo JSON che scrive dati si legge con un tetto e un lettore severo** (10/10, la corsa dal vivo): `BoundedBody` prima di
  Jackson - un `@RequestBody` legge tutto quello che arriva -, e un `ObjectReader` suo che rifiuta campi in più o in meno,
  chiavi doppie, decimali e null (`LiveWorkoutController.RUN_READER`): l'ObjectMapper di Spring Boot li accetta tutti. E su
  `/api` una sessione scaduta risponde con un **rimando**, non con un 401: lo script usa `redirect: 'manual'`, o il rimando
  seguito fino alla pagina d'accesso è un 200 (`health-sync.js`, `run.js`). **Un campo nuovo in quel corpo rompe le pagine già
  aperte**: il lettore severo rifiuta il corpo di prima, e una corsa a metà durante il rilascio prendeva un 400. Il corpo di
  prima si legge con un secondo lettore, altrettanto severo, finché una pagina di prima può esistere, e poi si toglie
  (`RunBodyBefore`: dal lotto 1b, e dal 13/12 il corpo di prima della traccia; `OPERAZIONI.md` 6.1decies).
- **The CSP is strict and fails silently**, CSRF stays on for `/api/**` because those endpoints are
  called with the session cookie and are exactly as forgeable as a form, and the session is
  server-side on purpose (instant revocation, no token in the browser). Any of these is easy to
  weaken by accident and nothing goes red when you do.

- **Errors say what to do, not what happened.** No stack trace, no SQL, no provider message, no
  identifier of anyone else's row reaches a page. Nothing personal, secret or token-shaped is ever
  logged — the rules above about secrets and migrations are the same rule seen from a different
  side.
