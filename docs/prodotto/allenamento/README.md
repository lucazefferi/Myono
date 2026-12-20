# La guida all'allenamento

La base di conoscenza da cui partono i piani di allenamento di Myono (dicembre 2026). Le regole di Java che
scrivono i piani di corsa (`PlanWriter`, `RaceSessions`, `ProgrammeWriter`, `Periodisation`) devono seguirla;
dove se ne discostano, il perché sta in `docs/DECISIONI.md`. Le regole di allenamento le decide Davide.

| File | Cosa c'è | Per chi |
|---|---|---|
| [`GUIDA-CORSA.md`](GUIDA-CORSA.md) | la guida completa della corsa: livelli e capacità dell'atleta, zone e ritmi, tipi di seduta, progressioni (volume, lungo, scale delle sedute, scarico, rientri dopo una pausa o un infortunio), periodizzazione, metodi dei principali allenatori, test, metriche, condizioni (caldo, quota, età, dolore) | il team, e chi cambia le regole dei piani |
| [`CORE.md`](CORE.md) | il nucleo comune a tutte le discipline, in forma corta: i dati che arrivano dall'app, i livelli, le regole di sicurezza, il formato del piano | il modello, quando scrive o adatta un piano |
| [`MODULO-CORSA.md`](MODULO-CORSA.md) | il modulo della corsa da aggiungere al nucleo: zone, sedute, limiti numerici, preset | il modello, insieme al nucleo |
| [`TEMPLATE-MODULO.md`](TEMPLATE-MODULO.md) | come si scrive il modulo di un'altra disciplina (ciclismo, nuoto, forza…) | il team |

L'app non legge questi file mentre gira. Le regole entrano nell'app solo quando il codice o un prompt le
riprendono. Se il nucleo e il modulo andranno nel prompt del modello, il cambio si scrive in
`docs/prodotto/MODELLO.md` e i costi in `docs/prodotto/LIMITI.md`.

Quando una regola cambia, si corregge qui, nello stesso commit che cambia il codice che la applica.
