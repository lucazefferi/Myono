# Architettura dei documenti

> **PROPOSTA del 24/09 — non ancora applicata.** Descrive come *saranno* organizzati i documenti e i
> file di Claude Code. Finché non è applicata, lo stato vero è quello di oggi: un solo `CLAUDE.md` in
> radice e i file in `docs/` come sono. Quando la si applica, questo file diventa `docs/README.md`
> (l'indice) e questa riga sparisce. Rinominare i file va bene (deciso il 24/09): i nomi nuovi sono
> nella mappa, §3.

Il problema che risolve: 20 file markdown, ~28.000 righe; la stessa cosa detta in tre posti
(sicurezza, comportamento del modello, cose da fare); documenti vecchi che oggi dicono il falso
(`DB-GROWTH.md` dice che i `.FIT` non si cancellano mai; `AUTOMATIC_SYNC.md` dice di partire da
Strava); e un `CLAUDE.md` da 962 righe che Claude Code carica **per intero a ogni sessione**, anche
per cambiare il colore di un bottone.

---

## 1. I principi

1. **Una cosa sta in un posto solo.** Gli altri la linkano, non la ricopiano. Una copia si aggiorna
   solo dove qualcuno si ricorda che esiste.
2. **Ogni file dice in cima che tipo è e quando si aggiorna.** Un lettore deve sapere se sta leggendo
   lo stato di oggi o la fotografia di un giorno.
3. **La regola sta vicino al codice che riguarda.** Una trappola di Thymeleaf serve a chi tocca un
   template, non a chi scrive una migrazione.
4. **Il contesto di Claude costa.** Il `CLAUDE.md` in radice resta sotto le 250 righe; quello che
   serve solo a volte va in un `CLAUDE.md` annidato (si carica lavorando in quella cartella) o in una
   skill (si carica quando serve).
5. **Quello che deve succedere per forza non è una frase.** Va in una prova o in un hook; la frase
   resta, e spiega il perché. È lo stesso principio del controllo sulle risposte del modello: il
   prompt istruisce, il server decide.
6. **Italiano** per tutto quello che si scrive da qui in avanti. Le sezioni vecchie in inglese
   restano come sono: tradurle è riscrivere, e una riscrittura perde pezzi.

## 2. I quattro tipi di documento

| Tipo | Cosa dice | Quando si aggiorna | Esempio |
|---|---|---|---|
| **Regole** (per Claude) | come si lavora qui, e le trappole già pagate | nel commit che corregge un difetto la cui causa tornerebbe | `CLAUDE.md` |
| **Vivi** | com'è l'applicazione **oggi** | nel commit che cambia quello che descrivono | `SPECIFICA.md`, `OPERAZIONI.md` |
| **Registri** | cosa è stato deciso, cosa resta da fare, cosa non va | quando si decide, quando si trova, quando si chiude | `DECISIONI.md`, `DA-FARE.md`, `SCAN-PRODUZIONE.md` |
| **Archivio** | la fotografia di un giorno | **mai**: in cima dice la data e dove sta lo stato vero | i due audit di sicurezza |

## 3. La mappa

```
CLAUDE.md                          REGOLE che valgono ovunque (≤ 250 righe)
README.md                          VIVO: cos'è il prodotto, domande del primo contatto
OPERAZIONI.md                      VIVO: tutto quello che deve fare o sapere chi gestisce Railway
                                   (oggi DEPLOYMENT.md)

src/main/java/CLAUDE.md                        REGOLE Java: metodo morto (tre ricerche), javadoc che
                                               si sposta col metodo, List.of(...).contains(null),
                                               cicli fra bean
src/main/java/app/hybrx/service/CLAUDE.md      REGOLE AI e dominio: costi e tetti, AthleteNow, blocchi
                                               del prompt, impronta del prompt, CoachTopicPolicy,
                                               settimana in Java, esercizio letto una volta, righe
                                               scritte due volte, cancellare una scheda
src/main/java/app/hybrx/repository/CLAUDE.md   REGOLE SQL: dialetto PostgreSQL, NUMERIC, Instant,
                                               GROUP BY, una query per riga, elenchi a pagine, un *IT
                                               per ogni query
src/main/resources/templates/CLAUDE.md         REGOLE Thymeleaf e HTMX: precedenza, #{} dentro #{},
                                               frammenti con parametri, T(...), out-of-band, form nel
                                               form, controllo invalido nascosto, chiavi che contano,
                                               schermata vuota, TextLimits
src/main/resources/static/CLAUDE.md            REGOLE CSS e JS: tessera domino, righe di elenco,
                                               foglio dal basso, salva, i tre segni, barra fissa, e le
                                               trappole CSS (1fr, svg, hidden, label, var(), gap...)
src/main/resources/db/migration/CLAUDE.md      REGOLE migrazioni: lock_timeout, checksum, numeri doppi,
                                               indice su ogni chiave esterna, «chi cancella e quando»,
                                               niente dati personali
src/test/CLAUDE.md                             REGOLE prove: vista fallire, a runtime e non sul
                                               sorgente, trappola dei commenti, contains senza confini,
                                               orologio vero, costante che si muove
mobile/CLAUDE.md                               REGOLE Capacitor

.claude/settings.json              hook prima di `git commit`: compila e lancia le prove veloci
.claude/skills/lavoro/             il flusso standard (§6): da una richiesta a «fatto»
.claude/skills/rilascio/           prove, documenti, commit, push, CI verde, deploy su Railway
.claude/skills/controllo-ui/       Chromium a 322 px, tema chiaro e scuro, dito vero via CDP,
                                   --window-size e --virtual-time-budget
.claude/skills/scan/               il prompt dello scan di produzione, per il giro 2
.claude/skills/scan-voce/          chiudere una voce dello scan e rigenerare il memo

docs/README.md                     INDICE: «cerchi questo → apri quel file» (è questo file)
docs/DECISIONI.md                  REGISTRO: perché le cose sono fatte così (un file solo, con un
                                   sommario per tema in cima)                      ← DECISIONS.md
docs/prodotto/SPECIFICA.md         VIVO: cosa fa il prodotto                       ← SPEC.md
docs/prodotto/MODELLO.md           VIVO: cosa fa e non fa il modello               ← MODEL-BEHAVIOUR.md
                                                                                     + AI-RING-FENCE.md
docs/prodotto/CHECK-UP.md          VIVO: il check-up giornaliero                   ← CHECKUP.md
docs/prodotto/PROMEMORIA-PESO.md   VIVO: il promemoria del peso                    ← WEIGHT-REMINDERS.md
docs/prodotto/APP-MOBILE.md        VIVO: l'app mobile e la salute del telefono     ← MOBILE.md
docs/prodotto/maschere/            VIVO: le maschere della cartolina
docs/prodotto/pitch/               VIVO: il deck
docs/lavoro/DA-FARE.md             REGISTRO: deciso e non ancora fatto             ← FUTURE_IMPL.md
docs/lavoro/SCAN-PRODUZIONE.md     REGISTRO: i difetti trovati, voce per voce      ← PRODUCTION-SCAN.md
docs/archivio/                     ARCHIVIO, con la data nel nome:
                                     2026-09-13-analisi-ux.md                      ← UX-REVIEW.md
                                     2026-09-13-crescita-database.md               ← DB-GROWTH.md
                                     2026-09-13-sincronizzazione-automatica.md     ← AUTOMATIC_SYNC.md
                                     2026-09-17-cambio-nome-hybrx.md               ← HYBRX_CUTOVER.md
                                     2026-09-20-revisione-sicurezza.md             ← SECURITY-REVIEW.md
                                     2026-09-22-audit-sicurezza.md                 ← SECURITY-AUDIT-2026-09.md
```

**I nomi.** Restano come sono solo quelli che Claude Code o GitHub cercano per nome: `CLAUDE.md`,
`README.md`, `SKILL.md`. Tutti gli altri diventano italiani, in maiuscolo con il trattino per i
documenti vivi e i registri, e con la data davanti per l'archivio: il nome dice già che è una
fotografia. Si rinomina con `git mv`, così la storia di ogni file resta; i riferimenti nel codice e
nelle prove si aggiornano nello stesso commit, e alla fine una ricerca dei nomi vecchi deve dare zero.

Il costo dei nomi nuovi: `DEPLOYMENT.md` è nominato da undici file di codice e letto da due prove,
gli altri documenti da sei file in tutto. Si aggiornano con una ricerca e sostituzione, verificata.

## 4. Dove va cosa

La tabella che oggi sta in cima a `CLAUDE.md`, completata. Si legge da sinistra: «ho cambiato questo
→ aggiorno quello».

| Hai cambiato, o deciso | Va in | Come |
|---|---|---|
| Una regola che vale in tutto il progetto | `CLAUDE.md` in radice | con il difetto che l'ha fatta nascere |
| Una trappola che morde solo in una cartella | il `CLAUDE.md` di quella cartella | idem |
| Una procedura che si ripete (scan, rilascio, controllo della UI) | `.claude/skills/<nome>/SKILL.md` | passi numerati, eseguibili |
| Una regola che deve reggere per forza | una prova in `src/test`, o l'hook in `.claude/settings.json` | e la frase nel `CLAUDE.md` giusto, che dice perché |
| Cosa fa il prodotto | `docs/prodotto/SPECIFICA.md` | si corregge il passaggio e si lascia una nota datata `> **[vN]**` |
| Cosa fa o non fa il modello, un prompt, un controllo del server | `docs/prodotto/MODELLO.md` | la regola, la frase che vede l'atleta, la prova che la tiene |
| Come funziona una funzionalità con un documento suo | il suo file in `docs/prodotto/` | — |
| Il perché di una scelta, un compromesso, cosa si è deciso di non fare | `docs/DECISIONI.md` | una sezione datata per tema, non una per commit |
| Una variabile d'ambiente, una migrazione da tenere d'occhio, un passo a mano | `OPERAZIONI.md` | nome della variabile, mai il valore |
| Cos'è il prodotto, una domanda del primo contatto | `README.md` | — |
| Una cosa decisa ma non ancora iniziata | `docs/lavoro/DA-FARE.md` | con il perché e cosa succede se non si fa |
| Un difetto trovato, o chiuso | `docs/lavoro/SCAN-PRODUZIONE.md` | e il memo in `DA-FARE.md` nello stesso commit |
| Un file nuovo, spostato o archiviato | `docs/README.md` | la prova dell'indice lo impone |

**Cosa NON va da nessuna parte:** un riassunto di cosa fa un commit (lo dice git), una copia di un
testo che sta già altrove (si linka), un valore segreto, un dato personale.

## 5. Quando si aggiorna

Quattro momenti, e ogni file ne ha uno solo.

| Momento | File | Regola |
|---|---|---|
| **Nello stesso commit del codice** | `SPECIFICA.md`, `MODELLO.md`, i file di funzionalità, `OPERAZIONI.md`, i `CLAUDE.md`, le skill, `docs/README.md` | un commit che lascia codice e documento in disaccordo è un commit non finito (è la regola di oggi, che resta) |
| **Quando si decide** (con Luca) | `DECISIONI.md`, `DA-FARE.md` | la voce si scrive quando la decisione è presa, non quando il lavoro è finito. Da `DA-FARE.md` una voce si toglie quando è fatta, e il perché va in `DECISIONI.md` |
| **Quando si trova o si chiude** | `SCAN-PRODUZIONE.md` e il memo in `DA-FARE.md` | a ogni giro dello scan, e nel commit che chiude la voce. Una voce chiusa resta, con lo stato |
| **Mai** | `docs/archivio/` | una fotografia non si ritocca. Se oggi è falsa, lo stato vero sta nel documento vivo che la riga in cima nomina |

**E un controllo periodico, a ogni giro dello scan:** i documenti vivi dicono ancora il vero? È la
domanda che ha trovato `DB-GROWTH.md` fermo al 13/09.

## 6. Il flusso di lavoro standard

Chiesto il 24/09: *«mi interessa creare un flusso di lavoro standard»*. Ogni richiesta segue lo
stesso percorso, e la skill `lavoro` lo porta scritto, così non dipende da chi se lo ricorda.

**0. Che cos'è la richiesta.** Quattro casi, e ognuno ha un'uscita diversa:

| La richiesta è | Si fa | Esce con |
|---|---|---|
| una **domanda** («cosa è S-009?», «come funziona il deploy?») | si risponde, dal codice e dai documenti | la risposta; nessun commit |
| un'**idea** o un parere («cosa ne pensi di…») | si propone come la si farebbe | **«adesso o in lista?»**; se in lista, una voce in `DA-FARE.md` |
| un **difetto** (una schermata, «non funziona») | si riproduce prima di correggere | la correzione, e la prova che l'ha vista fallire |
| un **lavoro deciso** («fai la B», «procedi») | si fa | il commit |

**1. Capire prima di scrivere.**
- Leggere il codice che si tocca e il `CLAUDE.md` della sua cartella.
- **Cercare la classe che c'è già** prima di aprirne una nuova (SOLID con buon senso).
- Per un difetto: trovare la **causa** e dirla con le parole di chi l'ha segnalato; un sintomo
  spento non è una causa trovata.

**2. La prova, vista fallire.** Prima o insieme alla correzione, mai dopo. La si toglie, diventa
rossa, la si rimette. A runtime quando il comportamento si osserva a runtime; un `*IT` quando c'è di
mezzo SQL.

**3. Il codice**, il più piccolo che risolve. Una potatura toglie righe; se il diff ne aggiunge, sta
riscrivendo.

**4. Verificare.**
- `mvn -o test` verde (l'hook prima del commit lancia le prove veloci; la suite intera la si lancia a
  mano prima del commit).
- Se tocca l'interfaccia: skill `controllo-ui`, guardandola in tema chiaro e scuro.
- Se tocca il modello: la frase che vede l'atleta e il controllo del server.

**5. Documentare nello stesso commit**, con la tabella «dove va cosa» (§4).

**6. Commit e push**, skill `rilascio`:
- un commit per lotto, messaggio in italiano che dice il perché;
- push sul `main`;
- **CI verde** su GitHub, poi Railway pubblica da solo («Wait for CI»);
- il deploy risulta `SUCCESS` su Railway. Se la CI è rossa si corregge subito: un `main` rosso non
  aspetta.

**7. Rispondere**, sempre con la stessa forma:
1. cosa è cambiato, detto per chi usa l'app;
2. **i documenti toccati** e cosa dicono ora (o «nessuno», in una riga);
3. **cosa resta aperto**, in elenco puntato con una breve descrizione, diviso per chi deve muoversi.

**8. Chiudere.** La voce esce da `DA-FARE.md` o diventa `CORRETTO` nello scan, con il perché in
`DECISIONI.md`. Per un difetto segnalato da una persona: le si chiede di riprovare dopo il deploy.

**Chi decide cosa.** Luca decide cosa si fa, in che ordine, e tutto quello che non si annulla
(cancellare un servizio o dei dati, cambiare una variabile su Railway, aprire o chiudere una porta).
Davide decide le regole di nutrizione e allenamento. Claude propone, esegue quello che è deciso, e
non decide da solo né «subito» né «in lista».

## 7. Il `CLAUDE.md` in radice

Sotto le 250 righe, con queste sezioni e in quest'ordine:

1. **Cos'è e con cosa è fatto** (stack, comandi: `mvn -o test`, come si verifica un'interfaccia).
2. **La regola della documentazione** e la tabella «dove va cosa» (la §4 di questo file, corta).
3. **Il flusso di lavoro** (§6) in dieci righe, con il rimando alla skill `lavoro`, e il formato delle
   risposte: in italiano; alla fine i documenti toccati; poi cosa resta aperto in elenco puntato, con
   una breve descrizione e diviso per chi deve muoversi; per un'idea nuova, «adesso o in lista?».
4. **Le regole che valgono ovunque**: ogni atleta vede solo i suoi dati; foto e `.FIT` si buttano;
   segreti solo dall'ambiente; niente dati personali nelle migrazioni; pagamenti segnaposto; il
   server controlla ogni risposta del modello; SOLID con buon senso; commenti che spiegano il
   perché; niente doppioni e niente codice morto.
5. **Le quattro domande della produzione**, una riga ciascuna, con il rimando al `CLAUDE.md`
   annidato che le sviluppa: regge con mille atleti? chi cancella e quando? quanto costa il modello?
   cosa apre?
6. **La mappa**: quali `CLAUDE.md` annidati esistono, quali skill, dove sono i documenti.

**Il criterio per decidere radice o cartella:** se una regola morde in più di una cartella, sta in
radice. Un `CLAUDE.md` annidato si carica solo lavorando lì, e una regola che serve altrove, messa lì,
per Claude non esiste.

## 8. Le prove che tengono in piedi l'architettura

| Prova | Cosa rifiuta |
|---|---|
| `TheDocsHaveAnIndexTest` (nuova) | un `.md` in `docs/` che non compare nell'indice, e un link dell'indice a un file che non c'è |
| `TheRootRulesStayShortTest` (nuova) | un `CLAUDE.md` in radice oltre le 250 righe |
| `AnArchivedDocSaysSoTest` (nuova) | un file in `docs/archivio/` senza la riga «fotografia del …, lo stato vero è in …» |
| `TheScanMemoIsCurrentTest` (c'è) | un memo che non conta come il registro |
| `EveryVariableIsDocumentedTest` (c'è) | una variabile d'ambiente che `OPERAZIONI.md` non nomina |

## 9. Come si applica

Quattro commit, ognuno verificabile da solo. Solo documenti e configurazione di Claude Code: il codice
dell'applicazione e il deploy non cambiano.

1. **Nomi, cartelle e indice**: i file rinominati con `git mv` nelle cartelle nuove, la riga in cima
   a ogni file dell'archivio, `docs/README.md` con la sua prova, tutti i riferimenti aggiornati (una
   ricerca dei nomi vecchi dà zero).
2. **`CLAUDE.md` diviso**: le regole spostate nei file annidati **senza riscriverle**. Uno script
   verifica che ogni frase del `CLAUDE.md` di oggi si ritrovi, identica, in uno dei file nuovi. Chi
   legge il diff trova righe spostate, non righe nuove.
3. **Skill e hook**: le cinque skill (`lavoro`, `rilascio`, `controllo-ui`, `scan`, `scan-voce`) e
   l'hook prima del commit.
4. **`MODELLO.md` assorbe `AI-RING-FENCE.md`**, e `DECISIONI.md` prende il sommario per tema.

## 10. Cosa non si fa, e perché

- **Spezzare `DECISIONI.md` in un file al mese.** Lo nominano commenti e prove; un sommario in cima
  dà la stessa navigazione senza rincorrere i riferimenti.
- **Tradurre le sezioni vecchie in italiano.** È riscrivere, e una riscrittura perde pezzi.
- **Un wiki fuori dal repository.** Si aggiornerebbe in un posto diverso dal commit, cioè non si
  aggiornerebbe.
- **Rinominare `CLAUDE.md`, `README.md` e `SKILL.md`.** Claude Code e GitHub li cercano con quel nome.
