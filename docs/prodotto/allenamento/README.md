# La guida all'allenamento

La base di conoscenza da cui partono i piani di allenamento di Myono (dicembre 2026). Le regole di Java che
scrivono i piani di corsa (`PlanWriter`, `RaceSessions`, `ProgrammeWriter`, `Periodisation`) devono seguirla;
dove se ne discostano, il perché sta in `docs/DECISIONI.md`. Le regole di allenamento le decide Davide.

| File | Cosa c'è | Per chi |
|---|---|---|
| [`GUIDA-CORSA.md`](GUIDA-CORSA.md) | la guida completa della corsa: livelli e capacità dell'atleta, zone e ritmi, tipi di seduta, progressioni (volume, lungo, scale delle sedute, scarico, rientri dopo una pausa o un infortunio), periodizzazione, metodi dei principali allenatori, test, metriche, condizioni (caldo, quota, età, dolore) | il team, e chi cambia le regole dei piani |
| [`CORE.md`](CORE.md) | il nucleo comune a tutte le discipline, in forma corta: i dati che arrivano dall'app, i livelli, le regole di sicurezza, il formato del piano | il modello, quando scrive o adatta un piano e quando progetta una scheda di palestra |
| [`MODULO-CORSA.md`](MODULO-CORSA.md) | il modulo della corsa da aggiungere al nucleo: zone, sedute, limiti numerici, preset | il modello, insieme al nucleo |
| [`GUIDA-PALESTRA.md`](GUIDA-PALESTRA.md) | la guida completa della palestra (21/12): livelli e forza relativa, intensità (%1RM, RIR), volume per gruppo, frequenza, recuperi, scelta e ordine degli esercizi, divisioni, obiettivi, metodi, progressioni, scarico e stallo, test, metriche, dolore e infortuni, popolazioni speciali, l'algoritmo di una scheda, la bibliografia; nel §20 dove non diceva la stessa cosa delle regole di Davide, e come l'ha deciso Luca il 21/12 | il team, Davide, e chi cambia le regole delle schede |
| [`MODULO-PALESTRA.md`](MODULO-PALESTRA.md) | le regole delle schede di palestra, da aggiungere al nucleo (dal 21/12 tutte le regole di Davide con le risposte di Luca: circa 7.500 token, 10.000 con il nucleo): zone, livelli, sedute, dosi, recuperi, dolore, limiti | il modello che progetta le schede, insieme al nucleo |
| [`TEMPLATE-MODULO.md`](TEMPLATE-MODULO.md) | come si scrive il modulo di un'altra disciplina (ciclismo, nuoto, forza…) | il team |

**Dal 20/12 `CORE.md` e `MODULO-CORSA.md` sono nel prompt del modello** che legge «Cambia qualcosa», sotto la proposta di un piano
(`PlanNoteReader`, con `TrainingGuide`), per i piani con corsa o trail: il `pom.xml` li copia nel classpath
(`guida/`) e il `Dockerfile` li porta nell'immagine. Quindi:

- **una modifica a questi due file cambia il prompt** al deploy dopo, per tutti, e un prompt più lungo costa: i token in
  più per piano sono in `docs/prodotto/LIMITI.md`, e cosa legge il modello in `docs/prodotto/MODELLO.md`;
- **spostarli o rinominarli ferma la build** (il `pom.xml` e il `Dockerfile` li cercano qui) e, senza di loro,
  l'applicazione non parte; `.dockerignore` li lascia passare per nome;
- `TheNoteShapesThePlanWeeksTest` confronta il prompt con i due file.

**Dal 21/12 `CORE.md` e `MODULO-PALESTRA.md` sono anche il prompt del modello che progetta le schede di palestra**
(`GymDesigner`, con `TrainingGuide.gym`), al posto delle regole che stavano nel codice (`GymRules.TEXT`): valgono le stesse tre cose
di sopra, e il costo è in `LIMITI.md`. `TheCoachDesignsTheGymCardsTest` confronta il prompt con i due file, e
`GymCatalogueTest.theGuidesPainBandsAreTheCatalogues` tiene le fasce del dolore uguali a quelle che il catalogo applica.

Gli altri file l'app non li legge: le loro regole entrano solo quando il codice le riprende, come `GUIDA-PALESTRA.md`, la guida
completa da cui viene il modulo. Le contraddizioni elencate nel suo §20, una per riga con la fonte, Luca le ha decise il 21/12
(§20.4).

Quando una regola cambia, si corregge qui, nello stesso commit che cambia il codice che la applica.
