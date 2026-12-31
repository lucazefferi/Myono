# I documenti di Myono

L'indice: **cerchi questo → apri quel file**. Ogni documento del progetto è elencato qui, con il suo
tipo e con il momento in cui si aggiorna. Deciso il 24/09 (`DECISIONI.md`, «L'architettura dei
documenti»): prima i file erano 20, sparsi, e alcuni dicevano il falso senza che niente lo
segnalasse.

Due cose non stanno qui, perché sono istruzioni per chi lavora e non documenti da consultare:
- **«Ho cambiato questo: cosa aggiorno?»** e **il flusso di lavoro standard** sono nel
  [`CLAUDE.md`](../CLAUDE.md) in radice, che Claude Code carica a ogni sessione;
- le **regole di ogni parte del codice** sono nei `CLAUDE.md` delle cartelle, e le **procedure** nelle
  skill in `.claude/skills/`. L'elenco completo è nella mappa in fondo al `CLAUDE.md` in radice.

## I quattro tipi

| Tipo | Cosa dice | Quando si aggiorna |
|---|---|---|
| **Regole** | come si lavora qui, e le trappole già pagate | nel commit che corregge un difetto la cui causa tornerebbe |
| **Vivo** | com'è l'applicazione **oggi** | nello stesso commit che cambia quello che descrive |
| **Registro** | cosa è stato deciso, cosa resta da fare, cosa non va | quando si decide, quando si trova, quando si chiude. Si aggiunge; le voci vecchie non si riscrivono, si correggono con una nota datata |
| **Archivio** | la fotografia di un giorno | **mai**. In cima dice la data e dove sta lo stato vero |

## L'indice

**In radice**

| File | Tipo | Cosa c'è |
|---|---|---|
| [`README.md`](../README.md) | vivo | cos'è il prodotto, e le domande del primo contatto |
| [`CLAUDE.md`](../CLAUDE.md) | regole | le regole che valgono ovunque, «dove va cosa», il flusso di lavoro, la mappa dei `CLAUDE.md` e delle skill |
| [`OPERAZIONI.md`](../OPERAZIONI.md) | vivo | tutto quello che deve fare o sapere chi gestisce Railway: variabili, migrazioni, backup, limiti, controlli prima del lancio |

**Il prodotto** — `docs/prodotto/`, tutti vivi

| File | Cosa c'è |
|---|---|
| [`SPECIFICA.md`](prodotto/SPECIFICA.md) | cosa fa il prodotto; dove il codice è cambiato, il passaggio è corretto e ha una nota datata `> **[vN]**` |
| [`LIMITI.md`](prodotto/LIMITI.md) | i limiti: le funzioni del modello con la corsia e il tetto di ciascuna, e i contatori dell'applicazione intera; `TheLimitsPageIsCurrentTest` la confronta con il codice |
| [`MODELLO.md`](prodotto/MODELLO.md) | cosa fa e non fa l'intelligenza artificiale: salute, nome, controlli del server, argomenti, dati, costi; e in fondo (§10) il perimetro della chat con le prove a mano |
| [`CATALOGO-ALLENAMENTI.md`](prodotto/CATALOGO-ALLENAMENTI.md) | il catalogo degli allenamenti di Hyrox e di CrossFit (poi OCR), ognuno in tre versioni per livello, da cui vengono i modelli di «Nuovo circuito» e le sedute di Hyrox e di CrossFit di un piano (DA-FARE §108): la pagina che Davide rilegge, scritta dal file `catalogo/allenamenti.json`; `TheWorkoutCataloguePageIsCurrentTest` la confronta e lascia in `target/` quella giusta |
| [`CHECK-UP.md`](prodotto/CHECK-UP.md) | il check-up giornaliero |
| [`RESOCONTI.md`](prodotto/RESOCONTI.md) | il resoconto settimanale, mensile e annuale con i progressi (passo per battito, carichi, sonno): il progetto del 24/12 (DA-FARE §127); fatto l'anno in storie, «Il tuo 2026» (27/12) |
| [`CLASSIFICHE.md`](prodotto/CLASSIFICHE.md) | le classifiche settimanali, mensili e annuali per kg sollevati, km corsi e allenamenti completati: il progetto del 24/12, da avviare (DA-FARE §132) |
| [`PROMEMORIA-PESO.md`](prodotto/PROMEMORIA-PESO.md) | il promemoria settimanale del peso |
| [`APP-MOBILE.md`](prodotto/APP-MOBILE.md) | l'app mobile (Capacitor) e i dati di salute letti dal telefono |
| [`ALLENAMENTI-IN-ESECUZIONE.md`](prodotto/ALLENAMENTI-IN-ESECUZIONE.md) | le sedute registrate dal vivo nell'app: la corsa, il trail e la bici col GPS del telefono (lotto 1), poi ripetute, Hyrox e CrossFit |
| [`maschere/`](prodotto/maschere/README.md) | le maschere della cartolina da condividere, e come si rigenerano |
| [`pitch/`](prodotto/pitch/README.md) | il deck di presentazione |
| [`allenamento/`](prodotto/allenamento/README.md) | la guida all'allenamento (20/12), la base da cui partono i piani: cosa c'è in ogni file e per chi; nucleo e modulo della corsa sono nel prompt che legge «Cambia qualcosa» sotto la proposta di un piano |
| [`GUIDA-CORSA.md`](prodotto/allenamento/GUIDA-CORSA.md) | la guida completa della corsa: livelli dell'atleta, zone, sedute, progressioni, scarico, rientri, periodizzazione, metodi, test, metriche, condizioni; le regole di `PlanWriter`, `RaceSessions` e `ProgrammeWriter` la seguono |
| [`CORE.md`](prodotto/allenamento/CORE.md) | il nucleo corto comune a tutte le discipline, scritto per il modello: dal 20/12 nel prompt di «Cambia qualcosa» (la proposta di un piano) per corsa e trail |
| [`MODULO-CORSA.md`](prodotto/allenamento/MODULO-CORSA.md) | il modulo della corsa da affiancare al nucleo: zone, sedute, limiti, preset; nel prompt con il nucleo |
| [`GUIDA-PALESTRA.md`](prodotto/allenamento/GUIDA-PALESTRA.md) | la guida completa della palestra (21/12): livelli, intensità, volume, recuperi, esercizi, divisioni, obiettivi, metodi, progressioni, scarico, test, dolore; nel §20 dove non coincideva con le regole di Davide, e le risposte di Luca del 21/12; l'app non la legge (legge il modulo) |
| [`MODULO-PALESTRA.md`](prodotto/allenamento/MODULO-PALESTRA.md) | le regole delle schede di palestra, da affiancare al nucleo: dal 21/12 nel prompt di chi progetta le schede (`GymDesigner`) |
| [`TEMPLATE-MODULO.md`](prodotto/allenamento/TEMPLATE-MODULO.md) | come si scrive il modulo di un'altra disciplina |

**Il lavoro** — `docs/lavoro/`, registri

| File | Cosa c'è | Quando si aggiorna |
|---|---|---|
| [`DA-FARE.md`](lavoro/DA-FARE.md) | l'unica lista di quello che è deciso e non ancora fatto; in fondo la tabella promemoria e il memo dello scan | quando si decide con Luca; una voce esce quando è fatta, e il perché va in `DECISIONI.md` |
| [`carico-sync/`](lavoro/carico-sync/README.md) | il banco di carico della sincronizzazione del telefono (10/12): fino a 999 atleti finti che sincronizzano insieme contro l'app locale, lo script e gli atleti, e come si lancia; i numeri sono in `DECISIONI.md` 2026-12-10 (6) | quando si rifà la misura, o cambiano le richieste della sincronizzazione |
| [`messaggio-tester/`](lavoro/messaggio-tester/README.md) | il messaggio per i tester al primo accesso: il testo completo, le catture del mock e della prima versione, da dove ripartire (DA-FARE §67) | si toglie quando il messaggio è su `main` |
| [`BOZZA-BUILD-B2B.md`](lavoro/BOZZA-BUILD-B2B.md) | la bozza di Myono per i personal trainer (26/11): i ruoli e il collegamento, cosa vede il trainer con il consenso per categoria (le chat e i referti mai, le analisi a scelta), le tre strade da chiudere, la dashboard e due concorrenti (Flash Pump e MyCoachHub, 15/12), le bozze dei piani, i costi e i tetti dell'AI, il prezzo, gli store, gli utenti dai 16 anni, e le valutazioni legale, di prodotto e di sicurezza. Non c'è codice: è una bozza | quando si affina con Luca; quando una parte diventa decisione va in `DECISIONI.md`, quando diventa lavoro in `DA-FARE.md` |
| [`STUDIO-CONCORRENTI.md`](lavoro/STUDIO-CONCORRENTI.md) | lo studio dei concorrenti e delle loro recensioni (25/12): Runna, Whoop, Bevel, Fitbod, Hevy, Strava, Garmin Connect+, MyFitnessPal, Roxfit e le app ibride nuove; le cinque lamentele che tornano, cosa vuol dire per Myono, cosa farei in ordine, con le fonti. Una fotografia, non un registro | non si aggiorna: se ne fa uno nuovo, e quello che Luca decide va in `DA-FARE.md` |
| [`POSIZIONAMENTO.md`](lavoro/POSIZIONAMENTO.md) | come far emergere Myono fra le app fitness (31/12): il documento di Paco con i numeri di Instagram e i tre posizionamenti possibili, le conclusioni di Claude controllate sul codice, e cosa devono decidere Luca e Davide. È una proposta | quando si sceglie: il perché va in `DECISIONI.md`, il lavoro in `DA-FARE.md`, i contenuti in `COMUNICAZIONE.md` |
| [`COMUNICAZIONE.md`](lavoro/COMUNICAZIONE.md) | la lista dei contenuti per i social, separata da `DA-FARE.md`: le regole di ogni contenuto (immagini vere, niente promesse di salute, consenso dei tester, musica con i diritti), la settimana 1: cinque video con copione e lista delle inquadrature, due caroselli, le storie, le didascalie e la sessione di riprese; e il nome da decidere | quando si prepara un contenuto nuovo o si decide il nome |
| [`carosello-lancio/`](lavoro/carosello-lancio/README.md) | il primo carosello di Myono per Instagram, le 16 slide approvate il 09/11 in ordine, con i titoli e le regole del disegno: il riferimento per i caroselli che vengono dopo; gli atleti della landing sono ritagliati da qui (`tools/landing-pictures.py`) | quando un carosello nuovo cambia una regola |
| [`FRASI-DEL-MATTINO.md`](lavoro/FRASI-DEL-MATTINO.md) | cinquanta frasi su sport, fatica, costanza, salute ed equilibrio, una per mattina, per la notifica o la Home (09/11): ognuna con l'autore controllato e la fonte, le frasi famose con l'autore sbagliato e perché sono fuori, quelle in riserva | quando si aggiunge o si toglie una frase; quando la funzione entra nell'app, il perché va in `DECISIONI.md` |
| [`REBRANDING.md`](lavoro/REBRANDING.md) | il piano del cambio di nome in «myono» (04/11): le versioni scelte (il logo 7, l'icona C, la favicon), i controlli sul nome, dove compariva il nome di prima (quello che l'atleta vede e si cambia, quello che non si vede e conviene lasciare, i documenti), l'ordine dei passi e chi fa cosa fra Luca e Claude. Non è fatto niente: è un piano | quando si decide il nome o si fa un passo; quando il cambio è fatto, il perché va in `DECISIONI.md` e il file diventa un archivio |
| [`SCAN-PRODUZIONE.md`](lavoro/SCAN-PRODUZIONE.md) | i difetti trovati dallo scan di produzione, voce per voce, con lo stato | a ogni giro dello scan, e nel commit che chiude una voce (insieme al memo in `DA-FARE.md`) |
| [`SNELLIRE.md`](lavoro/SNELLIRE.md) | il progetto per snellire tutta l'app (28/12): quanto è complessa oggi in numeri, le regole, ogni percorso com'è e come diventa, cosa si perde, l'ordine dei quattro lotti e le decisioni aperte; la prova da toccare è il disegno da seguire | quando si sceglie, e a ogni lotto fatto; il perché va in `DECISIONI.md` |
| [`CONTESTO-E-ABITUDINI.md`](lavoro/CONTESTO-E-ABITUDINI.md) | il piano della §30 di `DA-FARE.md` (03/10): le finestre di contesto scelte per ogni superficie, le note che diventano abitudini derivate dai dati, la palestra nel contesto, il ritratto completo a chi scrive piani; lotto per lotto con file, prove, documenti, e un flusso completo con i token prima e dopo. La §2 è una fotografia del 03/10, non lo stato vivo | quando un lotto passa nel codice, la sua riga nella tabella in fondo lo dice; il perché va in `DECISIONI.md` |
| [`SETTIMANA-ADATTIVA.md`](lavoro/SETTIMANA-ADATTIVA.md) | il piano della §26 di `DA-FARE.md` (29/10): la settimana che si adatta ogni mattina - le decisioni di Luca (le soglie su condizione e distretti lavorati, il ricalcolo all'apertura, i minuti dalla griglia degli orari, tolti il 13/11), cosa c'è già, il motore in Java, la carta «Approva», le domande aperte e cinque fasi | quando una fase passa nel codice, la sua riga nella tabella in fondo lo dice; il perché va in `DECISIONI.md` |
| [`SCHEDE-A-BLOCCHI.md`](lavoro/SCHEDE-A-BLOCCHI.md) | le regole delle schede a blocchi (corsa, nuoto, camminata, trekking, Hyrox), dalle domande «Per Davide» della §37 di `DA-FARE.md` (03/11): le risposte di Luca, cosa fa il codice oggi, le regole proposte con le fonti (ricalibrazione ogni due settimane, scarico e avvicinamento, zone e test, settimana saltata, dolore sui blocchi, ripetute e durate per livello), le domande aperte e sei fasi. La §2 è una fotografia del 03/11 | quando una fase passa nel codice, la sua riga nella tabella in fondo lo dice; il perché va in `DECISIONI.md` |
| [`SCHEDE-PRIMA-DEL-PIANO.md`](lavoro/SCHEDE-PRIMA-DEL-PIANO.md) | la specifica della §114 di `DA-FARE.md` (29/11): in «Nuovo piano» le schede che scrive Myono si vedono e si modificano prima dei mesi - la segnalazione di Luca, com'è oggi e cosa è successo in produzione, il flusso nuovo, il disegno tecnico (schede in sessione, scrittura in sottofondo, «Sì» senza modello), tre difetti trovati, i lotti e le decisioni che servono | quando un lotto passa nel codice lo dice qui, e il perché va in `DECISIONI.md`; approvata e fatta, si archivia |
| [`CATALOGO-ESERCIZI.md`](lavoro/CATALOGO-ESERCIZI.md) | il piano della §33 di `DA-FARE.md` (04/10): il catalogo degli esercizi da free-exercise-db (la selezione, le tabelle, il catalogo in memoria), le regole con cui un personal trainer costruisce una scheda con le fonti, sport per sport per le discipline dell'app, l'algoritmo fra Java e modello, il collegamento dei nomi scritti a mano, «Sostituisci», le barre a trattini; sette lotti. La §2 è una fotografia del 04/10 | quando un lotto passa nel codice, la sua riga nella tabella in fondo lo dice; il perché va in `DECISIONI.md` |
| [`logo-myono/`](lavoro/logo-myono/README.md) | la parola «myono» del 30/10, senza anello e senza riga sotto: sei varianti di colore in SVG, le regole del disegno decise con Luca, dal 04/11 le tre prove di angoli retti che Luca tiene (`angoli/`) il mock dell'icona e della favicon con l'ultima «o» (`icona/`), dal 07/11 **il logo, l'icona dell'app e la favicon ufficiali** in `ufficiale/` (nei colori delle quattro tavolozze, con il PNG da 4000 del logo da condividere) e cosa non è fatto. Non è nell'applicazione: il nome resta quello di allora finché Luca non decide | quando il disegno cambia; quando il nome passa nell'app, il file esce da qui o diventa un archivio |
| [`logo-daena/`](lavoro/logo-daena/README.md) | la parola «dæna» del 04/11, con la «a» e la «e» legate come nella bozza di Luca, disegnata con le regole di «myono»: sei varianti di colore in SVG, le lettere nuove («d», «a», «æ») e cosa non è fatto. Non è nell'applicazione | quando il disegno cambia; quando il nome è deciso, il file esce da qui o diventa un archivio |
| [`logo-nooem/`](lavoro/logo-nooem/README.md) | la parola «nooem» del 04/11, al posto di «Nooen» e «Nuem», con le regole di «myono»: sei varianti di colore in SVG, la «e» e cosa non è fatto. Non è nell'applicazione | quando il disegno cambia; quando il nome è deciso, il file esce da qui o diventa un archivio |
| [`telefono-disegnato/`](lavoro/telefono-disegnato/README.md) | il telefono disegnato e animato dell'apertura della landing, copiato il 07/11 in una pagina che si apre da sola, per riusarlo: le landing dell'08/11 e del 27/12 non lo hanno più | si toglie se non serve più; dall'08/11 è l'unica copia fuori da `main` |
| [`mock-mobile/`](lavoro/mock-mobile/README.md) | la proposta del 25/09 per un'applicazione più da telefono: le regole del disegno, cosa si tiene e cosa si cambia, e le schermate di tutte le pagine ([`SCHERMATE.md`](lavoro/mock-mobile/SCHERMATE.md)) e il piano di lavoro per portarle nel codice ([`PIANO.md`](lavoro/mock-mobile/PIANO.md)); dal 23/10 anche «Scegli la scheda», il modo di iniziare un allenamento ([`inizia/`](lavoro/mock-mobile/inizia/README.md)); dal 10/12 l'esecuzione della scheda più corta, varianti A e B ([`esecuzione-compatta/`](lavoro/mock-mobile/esecuzione-compatta/mock.png), scelta la A), e la carta di un esercizio scritto a mano con il gruppo e «Come si esegue» ([`esercizio-a-mano/`](lavoro/mock-mobile/esercizio-a-mano/esecuzione.png)). Non è codice: è il mock della §23 di `DA-FARE.md` | quando la proposta cambia; quando una pagina passa nel codice, la sua riga di `SCHERMATE.md` lo dice |

**La CI** — `docs/`, viva

| File | Cosa c'è |
|---|---|
| [`ci.md`](ci.md) | come funziona la CI, presa da Fedelix il 13/11 e adattata a `main` solo: quando parte, i quattro lavori passo per passo, il giro notturno del database delle vulnerabilità, un esempio con Trivy, dove è scritto cosa, i segreti, i costi, cosa fare con un pallino rosso. Si aggiorna nel commit che cambia un workflow, il pom della CI o un file delle eccezioni |

**Le decisioni** — registro

| File | Cosa c'è |
|---|---|
| [`DECISIONI.md`](DECISIONI.md) | perché le cose sono fatte così: una sezione datata per tema, con cosa non andava prima e cosa si è scelto di non fare, e in cima **un sommario per tema** di tutte le sezioni. **Ci si scrive a ogni decisione** (e si aggiunge il titolo al sommario); le sezioni vecchie non si riscrivono |

**L'archivio** — `docs/archivio/`, fotografie datate, mai aggiornate

| File | Fotografia di | Lo stato vero è in |
|---|---|---|
| [`2026-09-13-analisi-ux.md`](archivio/2026-09-13-analisi-ux.md) | la home misurata il 13/09 | l'applicazione, e `SPECIFICA.md` |
| [`2026-09-13-crescita-database.md`](archivio/2026-09-13-crescita-database.md) | la crescita del database stimata il 13/09 (in due punti oggi falsa) | `SCAN-PRODUZIONE.md`, S-008 |
| [`2026-09-13-sincronizzazione-automatica.md`](archivio/2026-09-13-sincronizzazione-automatica.md) | la strategia di sincronizzazione del 13/09 (superata il 19/10) | `DECISIONI.md` 2026-10-19 (9) e `APP-MOBILE.md` |
| [`2026-09-17-cambio-nome.md`](archivio/2026-09-17-cambio-nome.md) | la checklist del cambio nome | `OPERAZIONI.md` |
| [`2026-09-20-revisione-sicurezza.md`](archivio/2026-09-20-revisione-sicurezza.md) | la revisione di sicurezza del 20/09 | `SCAN-PRODUZIONE.md` |
| [`2026-09-22-audit-sicurezza.md`](archivio/2026-09-22-audit-sicurezza.md) | l'audit di sicurezza del 22/09 | `SCAN-PRODUZIONE.md` |
| [`2026-09-25-pagine-prima-del-mock.md`](archivio/2026-09-25-pagine-prima-del-mock.md) | ogni pagina dell'applicazione il 25/09, in tutti e due i temi, prima del mock mobile (il codice è il commit `fececa7` di `main`) | l'applicazione |

## I nomi

- Restano come sono solo i nomi che Claude Code o GitHub cercano: `CLAUDE.md`, `README.md`,
  `SKILL.md`.
- Gli altri sono in italiano, in maiuscolo con il trattino (`DA-FARE.md`); quelli dell'archivio hanno
  la data davanti (`2026-09-22-audit-sicurezza.md`): il nome dice già che è una fotografia.
- Si rinomina con `git mv`, così la storia del file resta, e nello stesso commit si aggiornano i
  riferimenti. Non si toccano quelli nelle migrazioni già applicate (immutabili) né quelli dentro
  l'archivio (fotografie).

## Le prove che tengono in piedi questa organizzazione

| Prova | Cosa rifiuta |
|---|---|
| `TheDocsHaveAnIndexTest` | un documento in `docs/` che questo indice non elenca, un link di questo indice a un file che non c'è, e un documento vivo che nomina un `.md` che non esiste più |
| `AnArchivedDocSaysSoTest` | un file d'archivio senza la data nel nome o senza la riga in cima che dice dove sta lo stato vero |
| `TheRootRulesStayShortTest` | un `CLAUDE.md` in radice oltre le 250 righe, un `CLAUDE.md` o una skill che la mappa non nomina, una skill senza nome e descrizione, un `CLAUDE.md` che finisce nel pacchetto dell'applicazione |
| `TheDecisionsHaveASummaryTest` | una sezione di `DECISIONI.md` che il sommario per tema non elenca, o una voce del sommario che non è una sezione |
| `TheScanMemoIsCurrentTest` | un memo dello scan in `DA-FARE.md` che non conta come il registro |
| `EveryVariableIsDocumentedTest` | una variabile d'ambiente che `OPERAZIONI.md` non nomina |

## Cosa non si fa, e perché

- **Spezzare `DECISIONI.md` in un file al mese.** Lo nominano commenti e prove; un sommario in cima dà
  la stessa navigazione senza rincorrere i riferimenti.
- **Tradurre le sezioni vecchie in italiano.** È riscrivere, e una riscrittura perde pezzi.
- **Un wiki fuori dal repository.** Si aggiornerebbe in un posto diverso dal commit, cioè non si
  aggiornerebbe.
- **Riscrivere l'archivio quando diventa falso.** Si scrive il vero nel documento vivo; la fotografia
  dice in cima dove andare a guardarlo.
