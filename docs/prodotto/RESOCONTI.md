# Il tuo resoconto: settimanale, mensile e annuale

Stato: **progetto** (DA-FARE §127), deciso da Luca il 24/12/2026. **Fatto il 27/12, prima del resto perché l'anno finiva: «Il tuo
2026»** (`/resoconto/anno`, `YearRecapService`): i numeri dell'anno in storie, dal 27 dicembre al 15 gennaio, e un'immagine da
condividere per ogni storia. Senza il testo del modello, i progressi, il sonno e i confronti con l'anno prima, che restano qui. Come funziona e
cosa conta: `docs/DECISIONI.md` 2026-12-27 (3) e (9), e 2026-12-28 (1) per le frasi, il tipo di sportivo, la classifica e l'età di fitness.

## Da dove nasce

Luca, 24/12, con un post di un'altra app (tre richieste da copiare: «l'anno in rassegna: il mese migliore per il sonno, la serie
di allenamenti più lunga, la vittoria più grande, una cosa su cui lavorare»): *«Prepara un piano per implementare queste analisi
dati in app, in modo che si possano fare dei report settimanali, mensili e annuali all'utente»*. Poi: *«Deve anche palesare i
progressi atletici: miglioramento nel rapporto passo/battito medio negli sport a distanza, miglioramenti nei carichi negli sport
con pesi, miglioramenti nella media sonno ecc.»*

Decisioni del 24/12:

- **lo vedono tutti i piani**, il Gratuito compreso;
- il resoconto della domenica **si aggiunge** alla chiusura della giornata delle 20, non la sostituisce.

## Cosa dice un resoconto

Uno per periodo: la settimana (da lunedì a domenica), il mese, l'anno. Ogni numero è confrontato con il periodo prima; l'anno
confronta anche i mesi fra loro.

| Parte | Cosa mostra |
|---|---|
| Allenamenti | quanti, ore, km, volume della palestra, per sport |
| Costanza | settimane di fila con almeno un allenamento (la serie più lunga), sedute in programma fatte in percentuale |
| Record | i record personali nuovi del periodo, e il miglioramento più grande |
| **Progressi** | sotto, la parte che Luca ha chiesto di mettere in evidenza |
| Sonno | media delle ore, il periodo migliore, notti sotto le 6 ore, regolarità dell'orario se il telefono la manda |
| Cuore | battito a riposo e HRV: medie e tendenza |
| Condizione | media, giorni critici, dolori aperti e chiusi |
| Peso e pasti | come è cambiato il peso, quanti giorni con i pasti registrati; solo cifre, mai un consiglio di dieta |
| Una cosa che non hai notato | un andamento trovato da Java, detto in una frase |
| Una cosa su cui lavorare | per il periodo dopo |

## I progressi

- **Sport a distanza** (corsa, trail, camminata): l'**efficienza aerobica**, cioè il passo diviso il battito medio. Solo sulle
  parti facili e costanti (niente ripetute, gare, salite forti; la pendenza c'è già, `Grade`), confrontando corse dello stesso
  tipo. Si dice così: «a 145 battiti ora corri a 5:40 al km, a ottobre a 6:05». Una linea con la media mobile.
- **Sport con i pesi** (palestra, CrossFit, Hyrox): il **massimale stimato** da peso e ripetizioni per ogni esercizio fatto almeno
  tre volte nel periodo; i tre migliorati di più e il volume totale. Dalla lettura per esercizio che c'è già (`ExerciseHistory`,
  `ExerciseTrends`), senza gli esercizi alleggeriti per un dolore o sostituiti (`WorkoutExerciseLog.countsForThePlan`).
- **Sonno**: la media e come è cambiata, le notti corte, il legame con la condizione del giorno dopo.
- **Cuore**: battito a riposo che scende e HRV che sale sono di solito il segno dell'allenamento che lavora.

**Cosa è un miglioramento vero e cosa è rumore** (le soglie, quante sedute servono per un confronto) **lo decide Davide**, come le
altre regole di allenamento.

## Chi fa cosa

- **I numeri li calcola Java** (una classe sola, `AthleteRecap`, una lettura per periodo, una query per riga mai): il modello non
  ricava un numero (`src/main/java/app/myono/service/CLAUDE.md`).
- **«Una cosa che non hai notato»**: poche regole di Java, ognuna con il suo perché (per esempio il sonno sotto le 7 ore prima
  delle sedute andate peggio; un giorno della settimana sempre saltato; la condizione bassa dopo due giorni duri di fila). Il
  modello sceglie la più utile e la dice. Le regole le decide Davide.
- **Il testo lo scrive il modello**: una chiamata per resoconto, nella spesa del piano e con i controlli del server di ogni
  testo per l'atleta (`CoachTopicPolicy`, la nota sotto). Forma fissa: titolo del periodo, la vittoria più grande, il momento
  migliore, la serie più lunga, la cosa non notata, una cosa su cui lavorare. Scritto una volta e salvato: riaprirlo non costa.
  Per il Gratuito vale il suo tetto: se il testo non si può scrivere, il resoconto mostra i numeri e basta. Va scritto in
  `LIMITI.md` quando nasce.

## Dove si vede, e quando arriva

- **La pagina** `/resoconto?periodo=settimana|mese|anno`: una cifra grande per parte, i grafici di casa (curve con il dito,
  colonne), per l'anno il mese migliore acceso. Dal menu e da una carta sulla Home, in Bento e in Vetro. **Il mock prima**.
- **Quando**: la domenica sera, il primo del mese, il 31/12. Una notifica sul telefono (uguale su iPhone e Android) e un messaggio
  in chat, da un giro programmato con una query per tutti gli atleti.
- **Da condividere**: «Il mio anno» come cartolina, con il disegno di quella degli allenamenti.

## In che ordine

1. I numeri e i progressi (`AthleteRecap`) e la pagina settimanale, senza il modello: funziona già da sola.
2. Il testo del modello e «una cosa che non hai notato».
3. Mese, anno, notifiche e messaggio in chat.
4. ~~La cartolina «Il mio anno»~~ fatta il 27/12, con le storie dell'anno.

## Da decidere ancora

- Le soglie dei progressi e le regole della cosa non notata (Davide).
- Il mock della pagina (Luca).
