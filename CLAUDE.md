# Working on Myono (renamed on 09/11; the Java package is `app.myono` since 12/11; the bundle id and the names in `docs/lavoro/REBRANDING.md` §3.2 keep the old name)

Java 21 · Spring Boot · Thymeleaf + HTMX · PostgreSQL (TimescaleDB + pgvector) · Flyway.
No React, no build step for the front end: the stack is the stack.

Questo file ha le regole che valgono **ovunque**. Quelle di una parte del codice stanno nel
`CLAUDE.md` della sua cartella, che Claude Code carica quando lavora lì; le procedure che si ripetono
sono skill in `.claude/skills/`. La mappa di tutti e due è in fondo. I documenti, con il loro tipo e
quando si aggiornano, sono elencati in `docs/README.md`.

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

| Hai cambiato, o deciso | Va in |
|---|---|
| Il perché di una scelta; una regola che il codice ora fa rispettare; un compromesso preso | `docs/DECISIONI.md`, una sezione datata per tema |
| Qualcosa che la specifica descrive, e il codice ora fa diversamente | `docs/prodotto/SPECIFICA.md`: si corregge il passaggio **e** si lascia una nota datata `> **[vN]**` che dice cosa l'ha sostituito |
| Cosa fa o non fa il modello: un prompt, un controllo del server sulle risposte; un tetto o un contatore | `docs/prodotto/MODELLO.md`; i tetti in `docs/prodotto/LIMITI.md` (`TheLimitsPageIsCurrentTest`) |
| Come funziona una funzionalità che ha un documento suo | il suo file in `docs/prodotto/` |
| Tutto quello che chi gestisce Railway deve fare o sapere: variabili, migrazioni da tenere d'occhio, passi a mano, limiti | `OPERAZIONI.md` |
| Cos'è il prodotto, o un fatto del primo contatto («perché mi registro ma non entro?») | `README.md` |
| Un comportamento che una sessione futura rifarebbe da capo o sbaglierebbe, in tutto il progetto | questo file |
| … solo in una parte del codice | il `CLAUDE.md` di quella cartella |
| Una procedura che si ripete | una skill in `.claude/skills/` |
| Una regola che deve reggere per forza | una prova (o l'hook in `.claude/settings.json`), e la frase che dice perché |
| Lavoro deciso e approvato come direzione, ma non ancora avviato | `docs/lavoro/DA-FARE.md` |
| Una voce dello scan trovata o chiusa | `docs/lavoro/SCAN-PRODUZIONE.md`, e il memo in `DA-FARE.md` (skill `scan-voce`) |
| Un documento nuovo, spostato o archiviato | `docs/README.md` |

Nothing to say? Then there was nothing to document, and that is a fine outcome. The test is whether
somebody reading the docs a month from now would be misled — not whether an entry was written.

### Il flusso di lavoro, da una richiesta a «fatto»

Chiesto il 24/09: *«mi interessa creare un flusso di lavoro standard»*. Vale per ogni richiesta.

0. **Che cos'è.** Una *domanda* ha per risposta una risposta, e nessun commit. Un'*idea* o un parere
   finisce con «adesso o in lista?» (sotto). Un *difetto* si riproduce prima di correggerlo. Un
   *lavoro deciso* («procedi», «fai la B») finisce con un commit.
1. **Capire prima di scrivere**: il codice che si tocca, il `CLAUDE.md` della sua cartella, e la
   classe che c'è già prima di aprirne una nuova. Di un difetto si trova la causa, e la si dice con le
   parole di chi l'ha segnalato: un sintomo spento non è una causa trovata.
2. **La prova, vista fallire**: la si toglie, diventa rossa, la si rimette.
3. **Il codice**, il più piccolo che risolve.
4. **Verificare**: `mvn -o test` verde; un'interfaccia si guarda (skill `controllo-ui`); una query
   nuova ha il suo `*IT`.
5. **Documentare nello stesso commit**, con la tabella qui sopra.
6. **Un ramo nuovo da `main` per ogni sviluppo nuovo**; una richiesta semplice o legata alla precedente resta sul ramo
   in corso. **Su `main` si arriva solo con una pull request, mai con un push diretto** (Luca, 12/11, come in Fedelix): la CI parte sulla PR, e si unisce
   con il ramo aggiornato a `main`, la revisione del codice e l'ok di Luca (**dal 10/12 la revisione la fa Claude stesso; quella di un agente indipendente solo quando Davide o Luca la chiedono**); **dal 27/11 la CI non ferma l'unione** (Davide: *«ignora sempre la CI»*): conta la suite intera verde in locale, con le IT e SpotBugs, e si dice com'era la CI (skill `rilascio`). Poi deploy `SUCCESS`, che arriva a webapp, iOS e Android. **Un lavoro finito si committa subito** sul
   suo ramo (27/09). **Dal 22/12 anche quello in corso si salva: un commit a ogni pezzo e subito il push sul suo ramo**,
   mai su `main` e senza PR (Luca: *«committa periodicamente sul branch così non rischiamo più di perdere ore di lavoro»*,
   dopo una giornata in locale persa con la macchina della sessione; skill `rilascio`, passo 0). **Un'interfaccia nuova si mostra prima** (30/09: *«attendi mia
   conferma per fare push e merge su main, prima voglio i mockup»*): mock o catture, poi si aspetta il via.
   **Un mock confermato o una cosa decisa si implementa sempre, e «spingi tutto» la porta su `main`** (Luca, 16/12: *«tutto
   ciò che decidiamo, mock che confermo ecc vanno SEMPRE implementati e uniti su main all'ordine "spingi tutto"»*, dopo un
   mock delle schede nella proposta del piano confermato e mai scritto): un sì a un mock è un lavoro deciso, non un'idea da
   tenere a mente. Si scrive subito, sul ramo in corso, e al «spingi tutto» va su `main` con il resto; se resta qualcosa di
   confermato e non ancora scritto, la risposta lo dice prima del push.
   **Prima di ogni push, una revisione del codice** di quello che si spinge, e i dubbi si dicono (Luca, 08/11; skill `rilascio`, passo 3b). **Dopo ogni unione su `main` la risposta dice la versione da vedere in app** (Davide, 27/11; skill `rilascio`, passo 8).
7. **Rispondere sempre e solo in italiano** (Luca, 09/10: *«Scrivi in italiano, metti la regola»*): ogni frase, le domande
   a scelta, le catture e il riepilogo, mai a metà in inglese; sempre nella stessa forma, corta: cosa è cambiato, detto per
   chi usa l'app, e cosa deve fare lui (la sezione qui sotto).
8. **Chiudere**: la voce esce da `DA-FARE.md` o diventa `CORRETTO` nello scan; chi ha segnalato un
   difetto riprova dopo il deploy.

**Chi decide.** Luca decide cosa si fa, in che ordine, e tutto quello che non si annulla: cancellare
un servizio o dei dati, cambiare una variabile su Railway, aprire o chiudere una porta. Davide decide
le regole di nutrizione e di allenamento. Claude propone, ed esegue quello che è deciso.

### In fondo a ogni risposta: cosa è cambiato, cosa devi fare tu, e basta

Luca, 05/12, con due sessioni aperte: *«Alla fine di ogni cosa che fai non mi scrivere un elenco infinito da fare, non da
fare, cosa c'è da fare, cosa non ho fatto, cosa aspetta, cosa non aspetta. Dimmi solo cosa hai cambiato, cosa devo fare io e
basta.»* Quindi due parti, brevi: **cosa ho cambiato** (per chi usa l'app; i documenti toccati in una riga, perché sono la
metà del lavoro che non si vede), e **cosa devi fare tu** (una decisione, una prova sul telefono, un via; se niente, «niente»).
Niente elenco di quello che resta aperto, niente promemoria di `DA-FARE.md`: quello che non si fa adesso sta lì, e lo si
riprende quando lo chiede lui. Fino al 05/12 ogni risposta finiva con i documenti, l'elenco aperto per gruppi e il promemoria
dei punti 56-65: troppo da leggere, e il filo si perdeva.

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

- **One dated section per theme**, not one per commit: four commits fixing the same thing are one entry.
- **Say what was wrong before**, in the words it was reported in where those exist. A rule without
  the failure that produced it gets deleted by the next person who finds it inconvenient.
- **Say what is deliberately not done**, and why. A known gap written down is a decision; the same
  gap unwritten is a bug waiting to be rediscovered.
- Recent entries are in Italian, older ones in English. Either is fine — match the section you are
  adding to.
- **Il titolo va anche nel sommario per tema** in cima al file, sotto il suo tema
  (`TheDecisionsHaveASummaryTest` lo chiede).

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
`.FIT` files**: written to `app.storage.path` only for the import, deleted when the job ends
(`FitImportService.forgetTheFile`), never before a retry. Decided on 23/09 - *«una volta che
l'abbiamo letto perché non scartare?»* - because nothing re-reads them and they carry the GPS track.

**Secrets come from the environment only.** `.env` is gitignored and never committed. Never log a
password, a token, or anything close to one.

**Never put personal data in a migration.** Repository history is forever.

**Payments and subscriptions are placeholders.** They must not be presented as working. **Garmin non dà API a nessuno: un collegamento diretto a Garmin non si propone mai** (Luca, 30/11: *«non te lo voglio ripetere mai più»*); un suo allenamento arriva da Salute o Health Connect quando Garmin Connect si aggiorna sul telefono, o da un `.FIT`. **E tutto quello che legge il telefono funziona uguale su iPhone e su Android** (Luca, 15/12: *«sempre tutto deve funzionare uguale da iPhone ad Android»*): una lettura nuova si scrive sui due, con la stessa regola, o dice dove e perché no (`APP-MOBILE.md`, `native-projects.test.mjs`). **E dentro l'app nessuna frase dice «beta» o nomina l'altro telefono** (02/01, per l'App Store): una frase che li dice ha la gemella `.app` o `.ios`, scelta con `nativeApp` o `phoneStore` (`TheAppSaysNoBetaAndNamesOneStoreTest`).

**Lo scan di produzione si chiude voce per voce, e il memo segue.** `docs/lavoro/SCAN-PRODUZIONE.md` è il
registro; `docs/lavoro/DA-FARE.md` §16 è il memo per Luca: chiudere tutte le voci aperte, poi rifare lo
scan da capo. Chi porta una voce a `CORRETTO` - o a `NON CORREGGO` con il perché, che è chiusa
anche lei - aggiorna nello stesso commit le due righe del memo fra i marcatori `scan-memo` - *«aggiornalo nel caso qualcosa cambi»* - e se se ne dimentica
`TheScanMemoIsCurrentTest` va rossa e stampa le righe giuste.

**Comment the functions, and keep it simple.** Comments explain *why*, and usually name the failure
that produced the code. **Dal 09/12 sono in inglese, sopra la classe o il metodo, e corti** (Luca: *«i commenti sempre in
inglese e solo sempre sopra la classe o al metodo, commenti non troppo lunghi a meno che non sia di vitale importanza, nei
metodi solo se strettamente necessario»*): dentro un metodo solo quello senza cui la riga si sbaglia. Un commento nuovo o
toccato segue la regola; i vecchi si riscrivono quando si tocca il loro codice, non di passaggio. I documenti restano in
italiano. **E il commento segue il codice**:
chi cambia quello che un metodo fa corregge nello stesso commit il suo javadoc e ogni commento che lo
descrive - *«documentare il codice e aggiornare la Java doc obsoleta, sono due regole»* (24/09). Il
23/09 erano 58 i commenti che dicevano il falso (S-084 dello scan).

**No duplicates, no dead code.** When a rule needs to exist in two places, write a test that keeps
them in step — see `NoteAgeingTest` for the pattern.

**Una potatura e' sottrattiva: se il diff AGGIUNGE righe, sta riscrivendo qualcosa.** E' il controllo
da fare, perche' quello ovvio mente: un contatore di regole preso dal parser del browser diceva verde
mentre la potatura spezzava i commenti a meta', dato che **un parser CSS i commenti non li vede**.
Vale anche per il compilatore: con la compilazione incrementale `mvn test-compile` e' passato mentre
due prove chiamavano un metodo appena tolto. Dopo una rimozione si compila **pulito**.

---

## This runs in production, and that is a constraint on every change

Nothing here is a prototype. Real athletes' bodies, weights, injuries and photographs pass through
it, and a real card is billed for every call to the model. So four questions belong in the design
of a feature, not in a cleanup pass afterwards — by then the shape is already wrong and the fix is
a rewrite.

Ogni domanda ha le sue regole per intero nella cartella dove morde:

- **Regge con mille atleti?** Una query per riga è il difetto di partenza, il lavoro va al database, e
  ogni cache ha un tetto e una scadenza: `src/main/java/app/myono/repository/CLAUDE.md` e
  `src/main/java/CLAUDE.md`.
- **Cosa tiene, e per quanto?** Chi cancella da qui, e quando: `src/main/resources/db/CLAUDE.md`.
- **Quanto costa quando c'è di mezzo il modello?** I tetti in `AiBudgetGuard`, un registro solo:
  `src/main/java/app/myono/service/CLAUDE.md`.
- **Cosa apre?** Negato per default, ogni input verificato dal server, niente di personale nei log:
  `src/main/java/CLAUDE.md`; e ogni risposta del modello controllata dal server, su ogni superficie:
  `src/main/java/app/myono/service/CLAUDE.md`.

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

Dal 24/09 stanno nel `CLAUDE.md` della cartella dove mordono, e Claude Code li carica quando lavora lì:

| File | Cosa c'è |
|---|---|
| `src/main/java/CLAUDE.md` | Java: SOLID con buon senso, cache, cosa apre (sicurezza), metodo morto e javadoc, due gesti sulla stessa riga (`@DynamicUpdate`), `List.of(...).contains(null)`, cicli fra bean |
| `src/main/java/app/myono/service/CLAUDE.md` | il modello e il dominio: costi e tetti, i controlli del server sulle risposte, `AthleteNow`, i blocchi del prompt e la sua impronta, la settimana in Java, gli esercizi letti una volta, le righe scritte due volte, cancellare una scheda |
| `src/main/java/app/myono/repository/CLAUDE.md` | SQL su PostgreSQL: dialetto, `NUMERIC`, `Instant`, `GROUP BY`, una query per riga, il lavoro al database |
| `src/main/resources/CLAUDE.md` | l'interfaccia: la tessera domino, i bottoni, le righe di elenco, il foglio dal basso, il salva, i tre segni, la barra, gli elenchi a pagine, la schermata vuota, i limiti dei campi, le chiavi che contano |
| `src/main/resources/templates/CLAUDE.md` | Thymeleaf e HTMX |
| `src/main/resources/static/CLAUDE.md` | CSS e JavaScript |
| `src/main/resources/db/CLAUDE.md` | le migrazioni, e cosa tiene il database e per quanto |
| `src/test/CLAUDE.md` | come si scrive una prova qui |

Le procedure sono skill in `.claude/skills/`: si caricano quando servono, o con `/nome`.

| Skill | A cosa serve |
|---|---|
| `rilascio` | dalla suite verde al deploy `SUCCESS` su Railway |
| `controllo-ui` | guardare un'interfaccia: la larghezza giusta, le tavolozze, un dito vero |
| `anti-slop` | prima di mostrare un mock: i dieci segni dell'aspetto «fatto dall'IA» e le regole di chi rifinisce, lette con le nostre |
| `scan` | lo scan di produzione, per il giro 2 e i successivi |
| `scan-voce` | una voce dello scan che cambia stato, e il memo che la segue |
| `foto-carta` | una foto nuova per le carte della Home: inquadratura, filtro, nome nuovo |
| `short-content-setting` | il video breve per i social da una foto: 3 secondi in loop, fumo che scorre, logo con glitch |
| `security-audit` | l'audit di sicurezza completo, la skill di Cloudflare presa da Fedelix (23/11): ricognizione, caccia, verifica, report fuori dal repo |

E un hook, in `.claude/settings.json`: prima di ogni `git commit` di Claude Code compila e lancia le prove veloci
(documenti, struttura, migrazioni). Nato dal commit che ha lasciato rossa la prova del memo, il 24/09.

---

## Before you say it is done

- `mvn -o test` is green. The suite is the contract; run it before committing, not after pushing.
- The documentation says what the code does (see the top of this file).
- **The reply ends by saying which documentation was updated** — or, in one line, that none needed
  to be.
- Nothing personal, secret or model-identifying went into a commit message, a comment, or a file.
