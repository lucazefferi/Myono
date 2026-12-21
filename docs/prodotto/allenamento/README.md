# La guida all'allenamento

La base di conoscenza da cui partono i piani di allenamento di Myono (dicembre 2026). Le regole di Java che
scrivono i piani di corsa (`PlanWriter`, `RaceSessions`, `ProgrammeWriter`, `Periodisation`) devono seguirla;
dove se ne discostano, il perché sta in `docs/DECISIONI.md`. Le regole di allenamento le decide Davide.

| File | Cosa c'è | Per chi |
|---|---|---|
| [`GUIDA-CORSA.md`](GUIDA-CORSA.md) | la guida completa della corsa: livelli e capacità dell'atleta, zone e ritmi, tipi di seduta, progressioni (volume, lungo, scale delle sedute, scarico, rientri dopo una pausa o un infortunio), periodizzazione, metodi dei principali allenatori, test, metriche, condizioni (caldo, quota, età, dolore) | il team, e chi cambia le regole dei piani |
| [`CORE.md`](CORE.md) | il nucleo comune a tutte le discipline, in forma corta: i dati che arrivano dall'app, i livelli, le regole di sicurezza, il formato del piano | il modello, quando scrive o adatta un piano |
| [`MODULO-CORSA.md`](MODULO-CORSA.md) | il modulo della corsa da aggiungere al nucleo: zone, sedute, limiti numerici, preset | il modello, insieme al nucleo |
| [`GUIDA-PALESTRA.md`](GUIDA-PALESTRA.md) | la guida completa della palestra (21/12): livelli e forza relativa, intensità (%1RM, RIR), volume per gruppo, frequenza, recuperi, scelta e ordine degli esercizi, divisioni, obiettivi, metodi, progressioni, scarico e stallo, test, metriche, dolore e infortuni, popolazioni speciali, l'algoritmo di una scheda, la bibliografia; nel §20 dove non dice la stessa cosa delle regole di Davide (`GymRules`) | il team, Davide, e chi cambia le regole delle schede |
| [`MODULO-PALESTRA.md`](MODULO-PALESTRA.md) | il modulo della palestra da aggiungere al nucleo (circa 4.800 token, 7.200 con il nucleo: quanto la corsa): zone, livelli, sedute, limiti; dove la guida e `GymRules` non coincidono segue `GymRules` | il modello, insieme al nucleo, **quando sarà deciso** |
| [`TEMPLATE-MODULO.md`](TEMPLATE-MODULO.md) | come si scrive il modulo di un'altra disciplina (ciclismo, nuoto, forza…) | il team |

**Dal 20/12 `CORE.md` e `MODULO-CORSA.md` sono nel prompt del modello** che legge il riquadro di «Nuovo piano»
(`PlanNoteReader`, con `TrainingGuide`), per i piani con corsa o trail: il `pom.xml` li copia nel classpath
(`guida/`) e il `Dockerfile` li porta nell'immagine. Quindi:

- **una modifica a questi due file cambia il prompt** al deploy dopo, per tutti, e un prompt più lungo costa: i token in
  più per piano sono in `docs/prodotto/LIMITI.md`, e cosa legge il modello in `docs/prodotto/MODELLO.md`;
- **spostarli o rinominarli ferma la build** (il `pom.xml` e il `Dockerfile` li cercano qui) e, senza di loro,
  l'applicazione non parte; `.dockerignore` li lascia passare per nome;
- `TheNoteShapesThePlanWeeksTest` confronta il prompt con i due file.

Gli altri file l'app non li legge: le loro regole entrano solo quando il codice le riprende. **Anche la guida e il modulo della
palestra** (21/12): la scheda la scrive `GymDesigner` con le regole di Davide (`GymRules.TEXT`), e il modulo non è nel suo prompt.
Le contraddizioni elencate nel §20 della guida - una per riga, con la fonte - le decide Davide; metterlo nel prompt è una decisione
di Luca, con il suo costo in `LIMITI.md`.

Quando una regola cambia, si corregge qui, nello stesso commit che cambia il codice che la applica.
