# «Nuovo piano»: prima le schede, poi i mesi — la specifica

La §114 di `DA-FARE.md`. Scritta il 29/11 dopo la segnalazione di Luca, **da leggere e approvare prima di implementare**:
niente di quello che segue è nel codice. L'analisi è di tre letture indipendenti del codice (funzionale, architettura,
sviluppo), unite qui; dove una cosa non è provata lo dice.

## 1. Cosa ha segnalato Luca (29/11), testuale

*«Quando nel piano di allenamento seleziono che le schede deve fare Myono e poi faccio proponi piano, mi va subito sulla
pagina dove mi fa vedere tutti i giorni con il calendario, ma non mi fa vedere quale scheda ha creato. [...] non avrebbe più
senso [...] che prima di reindirizzarmi sulla pagina dei mesi crei le schede, poi decido se le schede vanno bene, altrimenti
le modifico ed eventualmente poi se vanno bene faccio avanti, me le fa vedere nel calendario [...] nella pagina del
calendario avevo cliccato inserisci nel calendario, ma non funziona, rimane in quella pagina.»*

E le due decisioni, lo stesso giorno: *«l'annulla dopo le schede, le cancella, perché ovviamente non le ho confermate, ma
sarebbe bello poterle anche modificare»*.

## 2. Com'è oggi

1. **Il modulo** (`PlanBookController.save`, `training/plan-new.html`), con «Nuove, me le scrive Myono».
2. **La proposta** (`GET /piani/proposta`, `PlanProposals.propose`: la creazione vera in una transazione che si annulla):
   i mesi con le palestre segnate, **senza schede**; una riga dice solo che diventeranno schede alla conferma.
3. **«Sì, metti a calendario»** (`POST /piani/conferma` → `createNow`): scrive il piano, poi **nella stessa richiesta**
   chiede le schede al coach (`GymBuilder.writeForAPlan` → `GymDesigner`, una chiamata al modello e fino a due
   riparazioni), le salva e le attacca al piano (`PlanBookService.attachMyonoCards`).

**Cosa è successo in produzione alle 20:02** (registro di Railway): la conferma è durata **50,5 secondi** sul server e ha
salvato il piano e 3 schede con 18 esercizi; a **31 secondi** chi aspettava ha chiuso la richiesta (HTTP 499). L'atleta è
rimasto sulla proposta senza un segno. **Chi ha chiuso a 31 secondi non è stabilito**: nel codice non c'è un tempo di 30
secondi su quella strada (non nel wrapper dell'app, non in Tomcat, non in Cloudflare, che chiude a 100 secondi). È certo
invece perché non si vedeva niente: il modulo della conferma non ha l'attesa (`data-waiting`), solo `data-send-once`.

## 3. Come deve diventare

1. **Il modulo**, com'è.
2. **«Le tue schede»** (pagina nuova, `/piani/schede`), solo quando Myono ne deve scrivere:
   - **l'attesa**: «Sto scrivendo le tue N schede: ci vuole circa un minuto». Il lavoro gira in sottofondo: se il telefono
     perde la richiesta, la pagina riprende da sola;
   - **le schede**, in linguette come nella creazione guidata, ognuna con il suo «Perché questa scheda» e
     **«Modifica o integra questa scheda»**, che apre l'editor di sempre;
   - **«Avanti»** porta ai mesi; **«Annulla»** butta tutto e torna a «Piani»;
   - se il coach non riesce (assente, tetto di spesa, risposta non usabile): la frase che lo dice, **«Riprova»**, e
     **«Avanti senza schede»** (le palestre restano quelle del piano, come succede oggi in silenzio). Nessuna scheda di
     ripiego, come deciso il 28/11.
3. **La proposta dei mesi**, com'è, più **il nome della scheda di ogni giorno di palestra**, in un elenco sotto ogni mese
   («Lun · Parte alta A»), e il ritorno «Torna alle schede».
4. **«Sì, metti a calendario»**: scrive piano e schede insieme, **senza chiamare il modello**: è questione di un secondo.
   Ha comunque l'attesa. Un secondo tocco porta al piano già creato, non al modulo.

**Quando il passo delle schede c'è**

| Caso del modulo | Passo «schede» |
|---|---|
| Solo palestra con «Nuove», o atleta senza schede sue (la domanda non si vede: `plan-new.html:300`) | sì, una per palestra a settimana |
| «Uso le mie», meno schede che palestre | sì, solo quelle che mancano; le sue si vedono nominate, non si modificano da lì |
| «Uso le mie», tante o più schede che palestre | no, dritto ai mesi |
| Più discipline con la palestra | sì, quante le volte della palestra |
| Verso una gara con obiettivo (maratona, mezza, Hyrox) | no: quelle schede non le usa |
| Scopo «Gara» senza obiettivo e disciplina palestra | sì |
| Senza palestra, o generatore spento | no |
| Dalla configurazione iniziale o da un evento | come sopra; alla fine si torna dove si tornava |

**Cosa tiene e cosa butta le schede scritte**
- «No, cambio qualcosa» sui mesi **le tiene**: cambia solo i giorni e i desideri, mai quante palestre.
- Tornando al modulo e rimandandolo, **si tengono** se non sono cambiati il numero di palestre e le schede spuntate;
  altrimenti si riscrivono (una chiamata nuova).
- «Annulla», la sessione scaduta (30 minuti) o un deploy **le buttano**: non sono mai state nel database. Dopo una
  scadenza si torna al modulo, compilato com'era, con la frase che lo dice (oggi si torna senza una parola).

## 4. Il disegno tecnico

**Dove stanno le schede fra un passo e l'altro: nella sessione, mai nel database prima del «Sì».** È come fa già la
creazione guidata (`TrainingPlanController`, `BuilderProposal`). Scartate: righe «bozza» in `training_plans` (ogni
lettura delle schede - libreria, tetti, prompt - dovrebbe filtrarle: è il «flag nascosto» che il progetto ha già
scartato per i piani, più migrazione, pulizia notturna, Cestino e GDPR). Così «Annulla» non ha niente da cancellare.

**Come gira il modello: in sottofondo, con una pagina che chiede «è pronta?».** Farlo dentro la richiesta, come la
creazione guidata oggi, è il difetto segnalato spostato di un passo: gli stessi 50 secondi.

- **Classe nuova `PlanCardDrafts`** (servizio): tiene, per atleta e gettone, il lavoro di scrittura fra la richiesta che lo
  avvia e quella che lo ritira. Stati `WRITING`, `READY(schede)`, `FAILED(chiave)`; in memoria, con tetto e scadenza di 30
  minuti, la chiave nomina l'atleta. Un lavoro solo per atleta e gettone. Un `WRITING` più vecchio di circa 150 secondi
  si legge come fallito, perché l'esecutore in sottofondo può scartare un lavoro senza dirlo.
- **`GymBuilder.proposeForAPlan(userId, count, alongside)`**: la prima metà di `writeForAPlan` di oggi (chiede, non scrive).
- **`PlanBookController`**: `PendingPlan` porta anche le schede di Myono, il gettone e l'impronta (palestre mancanti,
  schede spuntate).

| Indirizzo | Cosa fa |
|---|---|
| `POST /piani` | com'è; con schede da scrivere avvia il lavoro e va a `/piani/schede`, altrimenti a `/piani/proposta` |
| `GET /piani/schede` | attesa che si aggiorna ogni 3 secondi (senza script, un ricarico), poi le linguette, o la frase del rifiuto |
| `POST /piani/schede/{n}/edit`, `POST /piani/schede/{n}` | l'editor della creazione guidata sulla scheda n, letta dal server (`TrainingPlanService.editedCard`) |
| `POST /piani/schede/riprova` | riavvia la scrittura |
| `POST /piani/proposta/annulla` | toglie proposta e schede dalla sessione e dal deposito |
| `GET /piani/proposta` | com'è, con le schede dentro |
| `POST /piani/conferma` | scrive piano e schede in una transazione, senza modello |

- **La proposta è per costruzione quello che la conferma scrive.** In `PlanProposals` una strada sola: crea il piano,
  scrive le schede della sessione (`GymBuilder.createAll`), le attacca (`attachMyonoCards`); la proposta la esegue e
  annulla, la conferma la esegue e la tiene. Così **piano e schede nascono insieme o per niente** (oggi il piano nasce
  anche se le schede falliscono).
- **Il nome della scheda per giorno**: `Proposal` prende una mappa giorno → nome, dalle righe scritte nella transazione
  annullata.
- **I template**: `fragments/plan-create.html` ha gli indirizzi della creazione guidata scritti dentro; linguette ed
  editor vanno resi riusabili con l'indirizzo di base passato da fuori.
- **Migrazioni: nessuna.** Alla conferma le righe sono quelle di oggi.

**Costo del modello.** Una chiamata (più le riparazioni) arrivando su `/piani/schede`, dentro `AiBudgetGuard`, nella
corsia di oggi: non costa più di adesso, e si paga prima di sapere se il piano si conferma (oggi dopo). «Riprova» consuma
il limite orario del modulo. «No, cambio qualcosa» e «Sì» non chiamano il modello. Da scrivere in `docs/prodotto/LIMITI.md`
e `MODELLO.md` nello stesso commit.

## 5. Tre difetti trovati nell'analisi, da correggere nello stesso lavoro

1. **Meno giorni spuntati che sedute chieste: il piano ne scrive meno e non lo dice.** `PlanWriter` tiene
   `min(sedute, giorni liberi)` (righe 699-700), e né «Metto X su Y» né altro lo contano. *Proposta*: nella proposta la
   frase «Metto 3 allenamenti a settimana su 5: hai scelto 3 giorni», e le schede scritte sono 3, non 5. Da decidere (§7).
2. **Sette palestre con «Nuove» oggi non scrivono nessuna scheda, in silenzio**: una bozza ne accetta al più sei
   (`TrainingPlanService.MAX_COACH_PLANS_PER_DRAFT`), e così oltre le 50 schede per atleta. *Proposta*: i tetti si
   controllano prima di chiamare il modello, e la pagina lo dice. Da decidere cosa fare con 7 (§7).
3. **Una scheda modificata fino a restare senza esercizi** oggi passa l'editor e blocca tutto alla creazione: va
   rifiutata nel passo, con la frase.

**Il «5 chieste, 3 messe» di Luca resta non spiegato fino in fondo.** Il generatore con 5 a settimana e tutti i giorni
liberi ne scrive 5 (provato). Le palestre solo di lunedì, mercoledì e sabato dicono che i giorni spuntati erano quei
tre (difetto 1). Ma «3 schede» nella frase e le 3 salvate vogliono dire che al server sono arrivate 3 palestre da
scrivere, e il codice non abbassa mai il 5 da solo: o l'ultimo invio aveva 3 a settimana, o «Uso le mie» con 2 schede
spuntate su 5 (è la scelta di partenza per chi ha schede, e lo script spunta le prime da solo). Senza la richiesta di
quel momento non si può dire quale. Con il flusso nuovo il numero si vede prima, nel passo delle schede.

## 6. I lotti, nell'ordine

1. **L'attesa sulla conferma di oggi** (piccolissimo, subito utile): `data-waiting` su «Sì, metti a calendario».
   **Fatto il 29/11** (DECISIONI 2026-11-29 (4)). Il secondo tocco che porta al piano già creato passa al lotto 6.
2. **Giorni e sedute** (piccolo): il difetto 1.
3. **I tetti detti prima** (piccolo): i difetti 2 e 3.
4. **La scrittura in sottofondo** (medio): `PlanCardDrafts`, `proposeForAPlan`, la pagina d'attesa.
5. **Il passo «Le tue schede»** (grande): linguette, editor, riprova, annulla.
6. **I mesi con i nomi e il «Sì» veloce** (medio): la strada unica in `PlanProposals`.

I lotti 1-3 vanno da soli. I lotti 4-6 vanno insieme su `main`: a metà il flusso non sta in piedi.

**Da mostrare a Luca prima di scrivere il codice** (catture o mock, Bento e Galassia, 360 e 402): l'attesa; le linguette
con una scheda aperta; l'editor; il rifiuto del coach con «Riprova»; i mesi con i nomi delle schede; il caso «mancano 2
schede accanto alle tue»; la frase dei giorni. Sette linguette a 360 punti non ci stanno: va disegnato.

**Prove da scrivere** (ognuna vista fallire): le schede si scrivono in sottofondo, un lavoro solo; «cambio qualcosa» e lo
stesso modulo non richiamano il coach; la conferma non chiama il modello e non scrive due volte; l'annulla non lascia
niente; su PostgreSQL, la proposta lascia zero righe e scrive le stesse righe della conferma, e senza posto per le
schede non nasce nemmeno il piano; le pagine rese (attesa, linguette, rifiuto, mesi con i nomi).

**Rischi da guardare in sviluppo**: un ciclo fra bean (`PlanProposals` → `GymBuilder`; `TheBeansHaveNoCycleTest`); le
letture JDBC dopo le scritture JPA nella transazione annullata (serve il flush); l'evento `PlanExercisesWritten`, che parte
solo dopo un commit e quindi non con la proposta (da provare); la riga di registro «Stored … gym plans», che a ogni
apertura della proposta direbbe il falso; la doppia conferma insieme; il peso della sessione con sette schede.

## 7. Le decisioni di Luca (29/11)

1. **Giorni meno delle sedute**: una frase nella proposta («Metto 3 allenamenti a settimana su 5: hai scelto 3 giorni»),
   e Myono scrive tante schede quante le sedute che entrano. Non un rifiuto nel modulo.
2. **Sette palestre a settimana**: al più 6 schede, che ruotano; la pagina lo dice. Il tetto non si alza.
3. **Coach non riuscito**: «Riprova» e «Avanti senza schede».
4. **La creazione guidata delle schede** va sulla scrittura in sottofondo dopo, in un lavoro a parte (da mettere in
   `DA-FARE.md` quando questo è fatto).
5. **Nomi uguali** a schede che l'atleta ha già: si aggiunge un numero («Parte alta 2»).
6. **Il lotto 1 si fa subito**, da solo: l'attesa su «Sì, metti a calendario».

Resta la lettura della specifica intera prima dei lotti 2-6.
