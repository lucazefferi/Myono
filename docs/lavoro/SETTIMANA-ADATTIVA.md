# La settimana adattiva — il piano

Il piano della §26 di `DA-FARE.md` («La settimana adattiva», 26/10), chiesto da Luca il 29/10: *«Fai un piano per implementare
tutto»*. Assorbe la §25 (la seduta di domani adattata) e la §3.3 (le reazioni diverse per gara). Il punto di ripristino è il
ramo `backup_pre_adattivita` (`main` a `79591c5a`).

## 1. Le decisioni di Luca (29/10)

- **Fuori, per ora**: Intervals.icu (CTL, ATL, TSB) e le notifiche push.
- **Le soglie** (*«le soglie è spinoso»*, e allora la regola è questa; corretta lo stesso giorno: *«Saltare mettilo se
  condizione sotto al 35% o se segnalato dolore sopra al 4»*):
  - si consiglia di **saltare** una seduta quando la **condizione è sotto il 35%**, oppure quando c'è un **dolore segnalato
    sopra il 4** (da 5 in su) su un distretto che la seduta carica;
  - si consiglia di **abbassare il carico** di una seduta che lavora un **distretto lavorato nei due giorni prima**, con la
    **condizione sotto il 60%**.
  - Fino alla correzione il «saltare» era «distretto lavorato il giorno prima e condizione sotto il 40%».
- **Il ricalcolo all'apertura dell'app**, non di notte.
- **I minuti per giorno vengono da «Stile di vita e orari»**: le fasce «allenamento» della griglia. Le fasce oggi sono da
  **due ore** (12 al giorno, V126), non da una: da confermare con Luca (§6).
- **Gli aloni restano tolti** (confermato).

## 2. Cosa c'è già, e su cosa si costruisce

| Pezzo | Dove | Cosa dà |
|---|---|---|
| La settimana riorganizzata tutta insieme, con le regole dello sport e le abitudini | `WeekRearranger`, `WeekHabits` | il motore delle proposte: costi, regole che non si violano, inverso per tornare indietro |
| La proposta con conferma e annulla | `WeekRearrangementService` (`propose`, `apply`, `stepsOf`, `fromToday`) | i passi applicati tutti o nessuno, ricontrollati sul giorno e lo stato visti; oggi solo dalla chat |
| La condizione da 0 a 100 | `DashboardSummary.readiness` | il numero dell'anello: dal carico (acuto/cronico), non da sonno o HRV |
| Quali zone carica una seduta | `PainAdaptation.loadedBy` (sport, tipo di seduta, schema ed esercizio del catalogo), `GymPain` | 17 zone (`BodyArea`): spalla, quadricipiti, polpacci… |
| Il dolore che toglie carico per 7 giorni | `PainAdaptation` | la forma di una regola Java con la sua fonte accanto, e `Missing` per quello che non si sa misurare |
| Gli orari | `LifestyleHours`, `LifestyleGrid` (84 caratteri a settimana, `.`/`A`/`L`) | le fasce «allenamento» e «lavoro», settimana tipo o turni |
| Il check-up | `DailyCheckInService` | sonno, fatica, DOMS con le zone, motivazione, testo libero |
| Il telefono | `HealthSleepService`, `HealthStepsService`, le calorie | sonno, passi e calorie all'apertura dell'app |

## 3. Il motore: decide Java, il modello racconta

Una classe nuova, **`WeekAdaptation`**: una responsabilità che nessuna classe ha, «guardare la settimana ogni mattina e dire
cosa cambierebbe». Chiama le classi che ci sono, non le ricopia.

**3.1 I distretti lavorati di recente.** Per ogni giorno degli ultimi due, le zone caricate da quello che **è stato fatto**:
allenamenti registrati (lo sport → `PainAdaptation.loadedBy(sport)`), sedute di palestra fatte (gli esercizi → zone del
catalogo, `loadedBy(exercise)`), e i DOMS del check-up con le loro zone, che contano come zona lavorata. Una query per tipo
di riga, non una per seduta.

**3.2 Le regole di Luca**, per ogni seduta da fare **oggi e nei prossimi giorni della finestra** (§3.4), in quest'ordine
(la prima che vale decide):

| Quando… | si propone |
|---|---|
| la **condizione è sotto 35** | **saltarla** (`SKIP`) |
| c'è un **dolore segnalato sopra 4** (da 5 a 10) su una zona che la seduta carica | **saltarla** (`SKIP`) |
| la seduta carica una zona **lavorata ieri o l'altro ieri** e la **condizione è sotto 60** | **abbassare il carico** (`EASE`) |

Le soglie (35, 4, 60, due giorni) sono costanti in un posto solo, con la fonte accanto (Luca, 29/10), e le cambia Davide.

**Il dolore ha già le sue fasce** (`PainAdaptation.Band`: da 1 a 2 niente, da 3 a 5 il 20% in meno, da 6 il salto nei
primi tre giorni). La regola di Luca sposta il **5** dal «meno 20%» al «salta»: la fascia si cambia lì, una volta, e vale
per la chat e per la carta del mattino insieme - due soglie diverse per lo stesso dolore sarebbero due risposte diverse
alla stessa domanda. Da 3 a 4 resta il 20% in meno. «Abbassare» vuol dire numeri scritti da Java, non dal modello, e **la regola c'è già**: quella del dolore moderato,
**il 20% in meno** (`PainAdaptation.MODERATE_KEEPS`, 0,8): km arrotondati al mezzo chilometro o minuti ai cinque
(`PainAdaptation.reduced`, i passi `SHORTEN` e `SHORTEN_MIN`), e per la palestra il carico delle serie
(`WorkoutSetLog.easedLoad`, `pain_eased`). Una seduta già alleggerita non si alleggerisce una seconda volta (V146). Se
Davide vuole un'altra percentuale per la stanchezza, è una costante accanto (§6).

**3.3 I vincoli che ogni proposta rispetta**, in Java:
- **i minuti per giorno** (§4): una seduta non va su un giorno che non ha abbastanza fasce «allenamento»;
- le regole che ci sono già (`WeekRearranger`): niente due giorni duri di fila, le abitudini dette e imparate;
- **le sedute scritte a mano non si toccano**; il motore ci gira intorno.

**3.4 La finestra**: da oggi alla fine della settimana, e la settimana dopo solo di domenica (come la chat oggi,
`TrainingWeek.lastDayTheCoachChanges`).

**3.5 Le azioni sono un elenco chiuso**: `KEEP`, `EASE` (con i numeri di Java), `SKIP`, `MOVE` (dal riorganizzatore).
Mai un aumento: il modello non ne può proporre, e nessuna regola ne scrive.

**3.6 Il testo libero del check-up propone, non azzera.** «Ho mal di gambe» passa dalla strada che c'è (`reportPain` e
`PainAdaptation`), e diventa una proposta nella stessa carta.

**3.7 Le reazioni diverse per gara** (§3.3): il lungo di maratona saltato si spezza in due sedute medie nei due giorni dopo,
la palestra saltata in maratona si perde, in Hyrox toglie volume di corsa. Una tabella in Java per tipo di gara. **Viene
dopo il resto** (fase D): le regole sono di Davide.

## 4. I minuti per giorno, dalla griglia degli orari

**`DayAllowance`** (o un metodo di `LifestyleHours`): per ogni giorno, le fasce «A» della griglia in vigore quel giorno
(settimana tipo o turno) × la loro durata = i minuti disponibili. Il vuoto è «non disponibile» (la regola del 30/09), quindi:
- un giorno con fasce «A» ha quei minuti;
- **un atleta che non ha compilato la griglia non ha limiti** (non «zero minuti ovunque»): il motore lo dice nella carta
  («compila Stile di vita e orari per avere le proposte sugli orari»);
- una seduta più lunga dei minuti del suo giorno si propone **dove ci sta**, o accorciata (`EASE` per tempo), mai sopra.

Lo usano tutte le strade che propongono una settimana: la carta del mattino **e la chat** (`proposeWeekRearrangement`), così
le due non si contraddicono.

## 5. La carta del mattino e il ricalcolo all'apertura

**5.1 Quando.** Alla prima apertura della home del giorno dell'atleta (il suo fuso, `AthleteNow`). Il calcolo Java è sempre;
**il modello solo se c'è qualcosa da proporre**, una volta al giorno al più. Una settimana che non cambia non costa niente.

**5.2 Dove si tiene.** Una tabella nuova, **`week_adaptations`** (migrazione V180): l'atleta, il giorno, l'impronta dei fatti
(condizione a fasce di 10, zone di ieri e l'altro ieri, sedute della finestra, griglia), i passi proposti in JSON chiuso,
il testo del modello, lo stato (`PROPOSED`, `APPROVED`, `KEPT`, `STALE`). Chi cancella e quando: si tiene 30 giorni
(serve al coach per «la settimana scorsa ti avevo proposto…»), si cancella con l'account e con «ricomincia da capo», nel
lavoro notturno che pulisce (`src/main/resources/db/CLAUDE.md`). Una riga per atleta al giorno: `UNIQUE (user_id, day)`.

**5.3 La carta sulla home**, sotto la condizione, solo quando c'è una proposta: cosa cambia, seduta per seduta («Giovedì: le
ripetute diventano 30' di lento — polpacci lavorati ieri, condizione 52»), il perché in due righe scritte dal modello, e due
comandi: **«Approva»** e **«Lascia com'è»**. «Approva» applica i passi con `WeekRearrangementService.apply`: tutti o nessuno,
ricontrollati sullo stato visto. Se nel frattempo la settimana è cambiata, la proposta è `STALE` e si ricalcola. Mock prima
(la regola delle interfacce nuove).

**5.4 Il modello scrive solo il messaggio**: riceve le azioni già decise e i fatti che le giustificano, e scrive in italiano
nel tono scelto. Passa dai controlli di sempre: `SecureCoachPrompt.HEALTH_BOUNDARY`, `CoachTopicPolicy.screen`,
`SafeRewrite`, `AiBudgetGuard` con un'etichetta sua (`week-adaptation`) e una riga in `docs/prodotto/LIMITI.md`. Se il
modello non risponde, la carta esce con una frase fissa scritta da Java: la proposta non dipende dal modello.

**5.5 Costo con mille atleti**: al più una chiamata breve al giorno per atleta, e solo per chi ha una proposta. Il calcolo
Java legge poche righe per atleta, alla visita: niente lavoro notturno che cammina su tutti gli atleti.

## 6. Le domande aperte

1. **Le fasce da un'ora o da due?** Oggi sono da due (12 al giorno). Due strade:
   - **tenerle da due**: i minuti sono fasce × 120, nessuna migrazione;
   - **passare a un'ora**: 24 fasce al giorno, una migrazione che raddoppia ogni carattere delle griglie salvate (una fascia
     da due diventa due da una), la pagina `/orari` ridisegnata (24 righe: il giorno e la notte da rivedere) e il mock prima.
2. **Quanto vuol dire «abbassare»**: il 20% in meno, come per un dolore moderato (§3.2), o un'altra percentuale per la
   stanchezza: da Davide.
3. **«Condizione»**: è il numero dell'anello, che oggi viene solo dal carico. Va bene così, o deve entrarci anche il check-up
   (sonno, fatica)? Con l'HRV (fase E) potrebbe entrarci anche lei.
4. **Le reazioni per gara** (fase D): la tabella della §3.3 da Davide.

## 7. Le fasi, in ordine

Ogni fase è un ramo da `main`, con prove viste fallire, la suite da pulito, i documenti nello stesso commit e le catture
prima del merge.

| Fase | Cosa | Dipende da | Prove principali |
|---|---|---|---|
| **A** | I minuti per giorno dalla griglia (`DayAllowance`), usati dalla chat (`proposeWeekRearrangement`) | la risposta alla domanda 1 | un giorno con 2 fasce «A» = 240′; griglia vuota = nessun limite; una seduta da 90′ non va su un giorno da 60′ |
| **B** | Il motore (`WeekAdaptation`): distretti di ieri e dell'altro ieri, le tre soglie, le azioni chiuse, i numeri di «abbassare», e la fascia del dolore spostata (5 → salta) | A; domanda 2 per i numeri | condizione 34 → `SKIP`; dolore 5 al ginocchio → `SKIP` della corsa, dolore 4 → `EASE`; 55 + polpacci l'altro ieri → `EASE` della corsa; 65 senza dolore → niente; seduta scritta a mano mai toccata |
| **C** | La tabella `week_adaptations` (V180), il ricalcolo all'apertura, la carta «Approva / Lascia com'è», il messaggio del modello con i controlli | B; il mock della carta | una visita al giorno calcola una volta; nessuna chiamata senza proposta; «Approva» applica tutto o niente; `STALE` se la settimana è cambiata; una IT con la migrazione |
| **D** | Le reazioni per gara (§3.3) | C; la tabella di Davide | il lungo di maratona saltato → due medi; la palestra in Hyrox → meno corsa |
| **E** | HRV e frequenza a riposo dal telefono, nel plugin; una versione nuova dell'app negli store; poi nella condizione | C; domanda 3 | la lettura col consenso («I tuoi consensi»), un valore impossibile rifiutato |

**Documenti, fase per fase**: `docs/DECISIONI.md` (una voce per fase, sotto «Allenamenti, schede, programmi, calendario»),
`docs/prodotto/MODELLO.md` (cosa riceve il modello per la carta, e la regola «decide Java»), `docs/prodotto/LIMITI.md` (la
corsia `week-adaptation`), `OPERAZIONI.md` (V180), `docs/prodotto/SPECIFICA.md` (la carta sulla home, con la nota `[vN]`), e
la riga della fase nella tabella qui sotto.

## 8. Lo stato

| Fase | Stato |
|---|---|
| A — i minuti per giorno | da fare, dopo la domanda 1 |
| B — il motore e le soglie | da fare |
| C — la carta del mattino | da fare, mock prima |
| D — le reazioni per gara | da fare, aspetta Davide |
| E — HRV e frequenza a riposo | da fare, una versione dell'app negli store |
