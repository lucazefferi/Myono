# Le classifiche settimanali, mensili e annuali

Stato: **progetto, non ancora avviato** (DA-FARE §131). Chiesto da Luca il 24/12/2026: *«dobbiamo inserire classifiche settimanali
e mensili per kg sollevati, km corsi, numero di allenamenti completati»*, poi *«E annuali»*.

## Cosa si classifica

Tre classifiche, ognuna per la **settimana** (da lunedì a domenica), il **mese** e l'**anno**:

| Classifica | Cosa si somma | Da dove |
|---|---|---|
| Kg sollevati | il volume: peso per ripetizioni di ogni serie fatta | palestra, CrossFit, Hyrox fatti in app (le serie spuntate) |
| Km corsi | i km degli allenamenti di corsa e trail | registrati dal vivo in app o arrivati da un dispositivo (Salute, Health Connect, `.FIT`) |
| Allenamenti completati | quanti allenamenti chiusi | ogni sport, ogni fonte |

Il periodo si conta nel fuso di Roma per tutti, come il mese dei piani (`RenewalMonth`): una classifica con un confine diverso per
ogni atleta non sarebbe la stessa gara.

## Chi c'è, e chi la vede

- **Due viste, come il Feed**: «Seguiti» (tu e chi segui) e «Tutti» (ogni atleta che non nasconde i suoi allenamenti).
- **Chi ha scelto «Nascondi i miei allenamenti»** in «Follower» non compare in «Tutti», solo fra chi lo segue; chi ha bloccato o è
  bloccato non si vede.
- **Si può uscire dalle classifiche** con un interruttore suo, accanto a quello del Feed: fuori, non si compare e non si vede la
  propria posizione in «Tutti».
- **Chi ha 16-17 anni**: compare solo in «Seguiti». *Da confermare con Luca.*
- Ogni riga: posizione, foto, nome dell'iscrizione, il numero. Niente altro dell'allenamento (le regole di «Persone», §124).
- **La tua posizione c'è sempre**, anche fuori dai primi: «Sei 34° su 210».

## Le regole che tengono la gara onesta

- **Contano solo i numeri che l'app crede.** Un allenamento scritto a mano conta fra gli allenamenti completati, non per i km e i
  kg: con un campo di testo ognuno farebbe 500 km. I km valgono da un dispositivo o dalla corsa dal vivo (che il server controlla
  già: `LiveWorkoutService`), i kg dalle serie spuntate in app, con i carichi dentro le misure che il server accetta (`SetFields`).
  *Da confermare con Luca.*
- **Un allenamento conta una volta**: quello unito da più fonti è una riga sola (`DuplicateWorkoutMerge`).
- **Un allenamento eliminato esce** (il Cestino), e rientra se ripristinato.
- Un tetto per allenamento contro gli errori dei dispositivi (per esempio più di 100 km in una corsa non conta), da scrivere con
  Davide.

## Come si fa senza fermare il database

- **Una query per classifica e periodo, per tutti**, mai una per atleta: la somma la fa PostgreSQL, con `LIMIT` per i primi e una
  seconda lettura per la propria posizione (`src/main/java/app/myono/repository/CLAUDE.md`). Con un `*IT` per ognuna.
- **Le somme si tengono in una tabella** (atleta, periodo, classifica, numero), aggiornata quando un allenamento si chiude, si
  unisce o si elimina, e rifatta di notte per la settimana, il mese e l'anno in corso: la pagina legge le righe pronte.
- La cache, se serve, ha tetto e scadenza (`CacheConfig`); la chiave dice il periodo, la vista e, per «Seguiti», l'atleta
  (`CacheKeyTenantTest`).
- Nessun dato nuovo da chiedere: si usano quelli che l'app ha già. L'informativa va aggiornata (chi vede il tuo nome e i tuoi
  numeri).

## Dove si vede

- Una pagina `/classifiche`: in alto settimana, mese e anno, sotto le tre classifiche come pastiglie, poi «Seguiti» e «Tutti»; dal menu e
  da una carta nel Feed della Home. **Il mock prima**, in Bento e in Vetro.
- **A fine settimana, mese e anno** una riga in «Notifiche» a chi è salito sul podio o ha migliorato la sua posizione, sul
  telefono come le altre (`SocialPush`). *Da decidere con Luca.*
- Si collega al resoconto (`RESOCONTI.md`): la posizione della settimana, del mese e dell'anno entra nel resoconto dello stesso periodo.

## In che ordine

1. La tabella delle somme, il suo aggiornamento e le tre query, con le prove (anche le IT).
2. La pagina con «Seguiti», «Tutti», la propria posizione e l'interruttore per uscire; informativa.
3. Le notifiche di fine periodo e la riga nel resoconto.

## Da decidere ancora

- Chi ha 16-17 anni in «Tutti» o no (Luca).
- Se gli allenamenti scritti a mano valgono anche per km e kg (Luca).
- I tetti per allenamento contro gli errori (Davide).
- Le notifiche di fine periodo (Luca).
- Il mock della pagina (Luca).
