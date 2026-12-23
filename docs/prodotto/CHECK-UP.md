# Check-up giornaliero

## Obiettivo e terminologia

Il Check-up raccoglie in circa 20 secondi cinque segnali soggettivi dell'atleta:

1. qualità del sonno;
2. stanchezza generale;
3. indolenzimento muscolare/DOMS;
4. stress;
5. motivazione.

La UI usa sempre il nome **Check-up**. I nomi tecnici storici (`DailyCheckIn`, `checkin.*`,
`/check-in`) restano interni per non introdurre una migrazione distruttiva di classi, chiavi e
segnalibri. Non viene calcolato un punteggio soggettivo composito: questi dati affiancano, senza
sovrascriverlo, il readiness score oggettivo derivato dal carico.

## Scelte UX/UI

- Ogni metrica usa cinque pulsanti da almeno 44 px. Un tap è più rapido e preciso di uno slider e,
  non essendoci valori preselezionati, permette di distinguere “scelto” da “mai toccato”.
- Il form è un bottom sheet basato su `<dialog>` nativo. Focus trap, tasto Escape e semantica modale
  sono gestiti dal browser; testata, avanzamento e salvataggio restano raggiungibili col pollice.
- I distretti anatomici DOMS sono nascosti e disabilitati finché DOMS non è strettamente maggiore
  di 1. Tornando a 1, JavaScript deseleziona i chip; il servizio e il vincolo SQL azzerano comunque
  il mask, quindi una request alterata non conserva zone obsolete.
- Il testo libero è facoltativo e limitato a 500 caratteri: dal 03/11 è «Come stai oggi?», in cima al foglio (sotto),
  e non impedisce mai il salvataggio delle cinque metriche rapide. «Tue considerazioni», il campo chiuso in fondo, non
  c'è più.
- Salva si abilita soltanto dopo cinque scelte esplicite (lo spegne `checkin.js`; dal 26/09 non il
  server, perché il foglio aperto senza script si possa mandare: lì un modulo incompleto lo fermano i
  `required` delle cinque scale, e poi il server). Le micro-interazioni durano 120–180 ms e
  usano soltanto `transform`, `opacity`, colore e ombra; `prefers-reduced-motion` le disattiva.
- In Home, finché il check-up di oggi non è fatto, ci sono due porte che aprono lo stesso foglio
  (dal 26/09, schermata 01 del mock): una pastiglia «Check-up» subito sotto lo stato di prontezza
  («CONDIZIONE: OTTIMA», «MEDIA», ecc., dal 23/12), accanto all'anello, e una riga «Check-up giornaliero» con «5 tocchi ·
  20 s» sotto e «Da fare» a destra, nella carta «Oggi». Il foglio è uno solo, dentro alla pastiglia.
  Dopo il salvataggio tutte e due scompaiono dalla Home. La pastiglia è disegnata alta 32 punti e
  prende il dito su 46. Senza JavaScript sono collegamenti a `/check-up?compila=true`, che manda il
  foglio già aperto come pannello nella pagina; con lo script `checkin.js` ferma il collegamento e
  apre il foglio sul posto. Arrivato aperto dal server, `?compila=true` lo toglie dall'indirizzo la strada
  generica dei fogli (`data-sheet-autoopen-drop` in `app.js`; fino al taglio 7 lo faceva `checkin.js` per
  conto suo), e la X è un collegamento a `/check-up`, che chiude anche senza script; sulla Home la X resta
  il bottone che chiude il foglio lì. La pagina `/check-up`, raggiungibile dal menu e dai link brevi della chat,
  conserva il riepilogo e permette sempre di riaprire l'editor: anche il suo «Inizia il check-up» è
  un collegamento a `?compila=true`, e un salvataggio respinto (troppi in un'ora, valori non validi)
  torna con il foglio aperto e l'errore dentro, con o senza script: all'ancora della frase
  (`/check-up#checkin-errore`, sotto la barra in alto; dal 26/09, taglio 7 - senza script era a 736 punti
  su 800, sotto la barra in basso), e con lo script portata in vista (`data-arrive-here`, solo su questa
  pagina), prima delle cinque scale.
- **La pagina `/check-up`** (26/09, taglio 7, mock 02): la testata con il giorno del check-up come occhiello,
  il titolo, una riga e il «?» che apre la spiegazione e come leggere l'andamento. La carta «Oggi» non si
  piega: lo stato nell'angolo, **cinque cerchi** - tratteggiati e vuoti finché il check-up non c'è, poi con
  il valore («4/5»), nell'accento e non nei colori di significato delle scale - con il nome corto sotto,
  le zone DOMS, l'avvertenza e il comando («Inizia il check-up» o «Modifica il check-up di oggi»).
  «Andamento» è una sezione con i tre intervalli (7, 30, 90 giorni) e una carta sola con una riga per
  segnale: il nome e la direzione, l'ultimo valore grande con il suo giorno, e sotto la curva. Un intervallo
  ricarica la pagina sull'andamento (`#checkup-history`), non in cima: sotto la carta di oggi la fila sta sotto la
  barra di un telefono, e tornare in cima non mostrava nessun grafico (27/09, dopo le verifiche del taglio). La
  curva passa sopra un giorno senza check-up: le ascisse seguono le date, ma il vuoto non si disegna. (Fino al 26/09 in Home c'era una card compatta, espandibile e
  richiudibile, sotto lo stato di prontezza.)
- **Il salva parte una volta** (26/09, taglio 7): tre tocchi a 150 ms erano tre POST. `checkin.js` segna il
  modulo al primo invio e ferma gli altri, senza spegnere il bottone prima che parta; «Indietro» (una pagina
  tornata dalla cache) toglie il segno, o il salva resterebbe fermo. L'avanzamento «0/5» è dello script: il
  server lo manda nascosto, perché senza script restava a zero con le scelte fatte.
- Tutte le stringhe visibili sono nei bundle principali `messages.properties` e
  `messages_it.properties`. JavaScript non contiene testo utente e non richiede nuove librerie.

### «Come stai oggi?» (03/11)

Luca: *«Checkup giornaliero deve aprirsi con una pillola o box per inserimento testo come prima cosa assoluta, per segnalare
dolori fastidi o altri dati rilevanti, con tasto di invio immediatamente lì che non chiude checkup ma invia solo il testo»*.
La prima cosa del corpo che scorre è una carta (`fragments/daily-check-in :: say`): la domanda, una riga, **la casella in
testa** con la freccia accanto (la casella della chat, che cresce con il testo fino a sei righe e poi scorre dentro), e sotto
**la chat**, con le bolle della pagina della chat, dalla più vecchia alla più nuova. Ogni giro si aggiunge in fondo e spinge giù
le cinque domande: niente si sovrappone.

- **Un modulo suo** (`POST /check-up/scrivi`, campo `testo`), fratello di quello dei cinque valori (`#checkin-five`, che il
  salva in fondo manda per attributo): manda solo il testo, e il foglio resta aperto con le scelte fatte. Con HTMX la risposta è
  il giro, aggiunto in fondo alla chat; senza script torna `/check-up?compila=true#checkin-say`. Vuoto si rifiuta con la frase
  nella carta, e la casella resta com'era.
- **Le frasi le legge Java** (`CheckUpWords`): la zona dalle parole chiuse di `BodyArea`, il lato da `BodyArea.Side.namedIn`, il
  dolore da un elenco («fa male», «dolore», «fastidio», «fitta», «contrattura»…; non «ho dormito male»; gonfio solo con una zona)
  che una negazione vicina spegne, il cambio di programma da un altro («non posso» o «non riesco» verso l'allenarsi, «impegno»,
  «salto», «sposto», «niente allenamento»…), il giorno da «oggi», «domani», «dopodomani» e dai nomi. Nessuna chiamata al modello.
- **La risposta la scrive il server** (`CheckUpTalk`), nella bolla del coach: per un dolore con la zona «Ginocchio, lato destro ·
  quanto fa male adesso?» con la scala dei dolori di tutta l'app (`pain-pills :: first`); il numero (`POST /check-up/dolore`) si
  segna come «Aggiungi un dolore» (`ChatService.newPainFromCheckUp`: due righe in chat, la proposta di `PainAdaptation`), e al
  posto della scala arriva la risposta. Quando una proposta aspetta un sì, una riga sola - «Ho una proposta per 2 sedute: la
  trovi in chat.», contata (`checkin.say.proposal`, le sedute da `CoachOperations.sessionsProposedFor`) - e «Apri in chat»: il
  riepilogo sta in chat, sopra ai bottoni (03/11). Con un'altra proposta già aperta, la frase che lo dice e «Apri in chat»;
  senza proposta, la risposta corta di sempre. Per un dolore senza zona chiede
  dove. Per un cambio di programma «Riorganizza la settimana» (`/planned?ripianifica` sul giorno detto, se è di questa
  settimana o della prossima): porta via dal foglio, e il check-up non salvato resta «da fare» in «In programma». Il resto:
  «Aggiunto al check-up di oggi» o «Lo tengo con il check-up di oggi».
- **Le parole vanno dove andavano «Tue considerazioni»**: nella colonna `feedback` di oggi, che il coach legge, aggiunte sotto
  le altre (nel tetto di 500 se ne vanno le righe più vecchie) e lette per le note solo se nuove. Con il check-up già salvato
  subito (`DailyCheckInService.addWords`); senza, aspettano nella sessione e le scrive il salvataggio. Il salvataggio non legge un
  campo `feedback` del modulo, e senza parole in attesa quelle di oggi restano.
- **I giri stanno nella sessione** per il giorno del check-up e per l'atleta, al più 12: riaprendo il foglio ci sono ancora.
  Ogni frase conta sui check-up dell'ora (12), un numero sui messaggi del giorno.

### Moduli frontend

- `templates/fragments/daily-check-in.html`: la card di `/check-up` con il riepilogo, le due porte
  della Home (`door`, `row`) e il foglio (`dialog`, scritto una volta: «Come stai oggi?» con la sua chat (`say`, `sayTurn`,
  `sayError`), scale e DOMS);
- `static/js/checkin.js`: apertura/chiusura (le porte si agganciano su tutta la pagina, perché in
  Home la riga di «Oggi» sta fuori dalla pastiglia che porta il foglio), completamento e avanzamento,
  vincolo DOMS, feedback di invio (un invio solo, anche dopo «Indietro») e selezione accessibile dei
  punti dello storico;
- `static/css/checkin.css`: la pastiglia della Home (`.checkin-door`), il foglio aperto senza
  script, layout mobile, target touch, colori semantici, micro-interazioni e small multiple dello
  storico;
- `templates/check-up/index.html`: la testata, la carta di oggi (dal frammento) e «Andamento», con i
  grafici 7/30/90 giorni in una carta a righe;
- `DailyCheckInTrendView`: modello immutabile che trasforma date e valori 1–5 in coordinate SVG
  senza inventare un punteggio aggregato.

## Flusso HTTP e persistenza

Il browser non invia mai `user_id` né la data da salvare. Il controller prende l'identità da
`CurrentUserProvider` e il servizio calcola il giorno percepito con `AthleteClock`.

- `POST /check-in`: salvataggio dalla Home e redirect a `/dashboard`;
- `POST /check-up`: salvataggio dalla pagina dedicata e redirect a `/check-up`; un rifiuto a
  `/check-up#checkin-errore`;
- `POST /check-up/scrivi` e `POST /check-up/dolore` (dal 03/11): una frase di «Come stai oggi?» e il numero di un suo dolore
  (`CheckUpTalkController`), con HTMX il giro e senza script il foglio aperto;
- entrambi chiamano lo stesso metodo validato del controller e lo stesso servizio transazionale.

`daily_check_ins` usa la chiave composta `(user_id, check_in_date)`. L'upsert PostgreSQL
`INSERT ... ON CONFLICT DO UPDATE` mantiene una sola riga mutabile per atleta e giorno locale:
`created_at` conserva la prima creazione, mentre `updated_at` cambia a ogni modifica. Scale, mask
DOMS e lunghezza del feedback sono vincolati anche nel database.

**Le parole si scrivono dopo i numeri, e si leggono solo se sono cambiate** (26/09, taglio 7). L'upsert
scrive le cinque scale e le zone, e lascia il feedback com'è (nullo per un giorno nuovo);
`DailyCheckInRepository.writeFeedback` lo scrive con `WHERE feedback IS DISTINCT FROM :f`, nella stessa
transazione e sotto il lucchetto della riga che l'upsert ha preso. Una riga cambiata vuol dire parole
nuove, e solo allora `SelfReportNotes` le legge (una chiamata pagata): prima ogni salvataggio le rileggeva, e un
doppio tocco le pagava due volte. Due salvataggi nello stesso istante con le stesse parole: il secondo aspetta
il primo, trova le parole già scritte e non legge (`TheSameWordsAreReadOnceIT`). Una lettura saltata - nessun
posto libero, il tetto delle note - non si riprova salvando le stesse parole.

## Storico e grafici

I Check-up completati restano in `daily_check_ins` come storico dell'atleta: non esiste una
scadenza automatica. Il reset dei dati e la cancellazione dell'account li rimuovono secondo i
confini già documentati. Correggere la giornata corrente aggiorna la stessa riga e non crea un
duplicato.

La pagina `/check-up` mostra intervalli allow-listed di 7, 30 o 90 giorni. Il browser sceglie solo
l'intervallo; `user_id`, data finale e data iniziale vengono derivati lato server da
`CurrentUserProvider` e `AthleteClock`. La query applica contemporaneamente tenant e intervallo,
ordina per `check_in_date` e non restituisce righe di altri atleti o date future.

Le date sono scritte per le persone, nella lingua della pagina («28 ago»; nella tabella per lo screen reader
«24 settembre 2026»): fino al 26/09 erano «2026-08-28», il `toString()` di un `LocalDate`.

Le cinque metriche sono cinque small multiple SVG distinti sulla scala originale 1–5. Sonno e
motivazione dichiarano che un valore alto è migliore; stanchezza, DOMS e stress dichiarano
l'opposto. Non viene calcolato alcun readiness soggettivo o punteggio medio. Le ascisse rispettano i
giorni reali, quindi una giornata senza Check-up rimane un vuoto temporale invece di diventare un
dato inventato.

Ogni punto è raggiungibile con tocco, mouse, Invio e barra spaziatrice. Il dettaglio mostra data e
valore; per i DOMS mostra anche i distretti anatomici tradotti. Un titolo SVG e una tabella
visivamente nascosta mantengono i valori leggibili con tecnologie assistive e senza JavaScript.
Colori, date, etichette e periodi sono nei bundle IT/EN; nessuna libreria grafica esterna viene
caricata.

## Finestra rigorosa di 48 ore

`DailyCheckInService.recent()` estrae l'ultima riga dell'atleta ordinata per `updated_at DESC` e la
passa al coach soltanto se:

```text
updated_at > now - 48 ore
```

Un record vecchio esattamente 48 ore è quindi scaduto. Modificare il Check-up odierno aggiorna la
stessa riga e rinnova la finestra; non esistono “note temporanee” derivate dal Check-up.

## Note Permanenti: salvataggio e timestamp

Il percorso di creazione verificato è:

```text
POST /memory
  → MemoryController.add()
  → MemoryService.addNote()
  → AiMemoryRepository.save()
  → ai_memory
```

La migrazione `V62` aggiunge `ai_memory.updated_at`, valorizza le righe storiche con il loro vero
`created_at` e solo dopo imposta `NOT NULL` e il default. Un trigger aggiorna `updated_at` a ogni
modifica. In questo modo il deploy non fa apparire tutte le note storiche come appena modificate.

`MemoryPersistenceFlowIT` attraversa controller, servizio, embedding simulato e PostgreSQL reale;
controlla `user_id`, contenuto, `created_at` e `updated_at`. Per un ambiente già avviato è disponibile
anche lo smoke test autenticato:

```bash
BASE_URL=http://localhost:8080 \
COOKIE_JAR=/tmp/myono.cookies \
CSRF_TOKEN='token-della-sessione' \
USER_ID='uuid-dello-stesso-account' \
DB_URL='postgresql://...' \
./scripts/debug-memory-note-flow.sh
```

Lo script valida l'UUID, usa variabili `psql` invece di interpolazione SQL, crea file temporanei con
`mktemp`, rimuove soltanto la riga-marcatore e non stampa nota, cookie, token o embedding.

## Blocco esatto del System Prompt

Il seguente testo è il contratto inserito in `CoachPrompt`:

```text
DAILY CHECK-UP PRIORITY AND SAFETY
10. When a RECENT DAILY CHECK-UP block is present, treat it as the highest-priority
    subjective context for today's micro-cycle decisions. It is self-reported context,
    not a diagnosis and not a replacement for objective readiness or any non-negotiable
    safety rule. "High" stress or fatigue means 4 or 5 on the supplied scale. If DOMS
    is above 2 together with stress >= 4, fatigue >= 4 or another adverse signal,
    proactively propose recalculating today's session, reducing load or taking recovery
    before prescribing more load. Do not invent a composite score.
11. The check-up block is deliberately invisible as a data source in your wording. Never
    say that you read a check-up, queried a database, inspected a record or received a
    system block. Use the information naturally, as you would use something the athlete
    told you. If no recent check-up is supplied, use the standard objective readiness
    context and do not imply that a subjective check-up exists.
12. Every check-up is timestamped by the server. Only the latest check-up with an update
    strictly less than 48 hours old is supplied; one exactly 48 hours old is expired.
    Never infer or reconstruct an expired check-up from memory.

INVESTIGATING OLD INJURY NOTES
13. Permanent athlete notes are dated. If an open note mentions an injury, pain or
    functional limitation and createdAgeDays is at least 56, investigate before carrying
    the old limitation forward. Ask naturally in the athlete's language. In Italian, the
    intended form is: "Vedo che mesi fa avevi segnato un problema a [distretto]. Ti dà
    ancora fastidio o l'hai risolto?" By 84 days this question is mandatory unless
    updatedAgeDays is below 56 and the updated content explicitly reconfirms that it is
    still active. This is investigation, not a diagnosis or clearance to train. Never
    silently assume an old injury is active.
14. If the athlete explicitly and unambiguously says in the CURRENT message that the old
    problem is resolved, take it as resolved for the rest of this conversation and call
    suggestSections with NOTES, so they can update or delete the note themselves: you
    cannot change or delete an existing note. If it is merely improving or still present,
    keep treating it as unresolved and invite the athlete to update the note.
15. Never expose note ids, timestamps as database fields, tool names or internal storage
    details to the athlete.
```

Il contesto delle note fornisce `createdAgeDays` e `updatedAgeDays` già calcolati dal server, oltre
alle date di creazione e dell'eventuale ultimo aggiornamento. Il modello non deve fare calcoli di
calendario.

## Chi chiude una nota vecchia: l'atleta

Fino al 24/09 c'era uno strumento, `delete_user_note`, con cui il modello cancellava una nota quando
l'atleta diceva che il problema era risolto: conferma letterale nel messaggio, niente negazioni, un id
uscito da una ricerca dello stesso turno. Controllava tutto tranne una cosa: che la nota parlasse di
quello che l'atleta aveva detto. «Il ginocchio è guarito» cancellava ogni nota uscita dalla ricerca -
«operato al menisco» e «asma da sforzo» comprese, tre su tre (scan S-100) - e `MODELLO.md` diceva
intanto che le note esistenti il modello non le tocca. (Lo diceva anche una regola del prompt di
sicurezza, che però al modello non arrivava: S-141.)

Ora le note esistenti sono in sola lettura per il modello: le cerca, ne aggiunge una dalle parole che
l'atleta ha appena scritto, e basta. Quando l'atleta dice che un problema è risolto il coach lo
tratta come risolto per il resto della conversazione e apre la pagina delle note
(`suggestSections` con NOTES), dove la chiude o la cancella l'atleta, vedendo quale. Il catalogo
degli strumenti è una lista esplicita, e `AiCoachToolCatalogBoundaryTest` rifiuta qualunque
strumento che cambi o cancelli una nota.

## Sicurezza e manutenzione

- Validazione ripetuta ai confini DTO, servizio, entità e PostgreSQL.
- Feedback, note e risultati dei tool restano dati non fidati dentro il delimitatore del prompt.
- Nessun dato sanitario viene scritto nei log applicativi o nello smoke test.
- Controller → Service → Repository resta l'unico percorso di scrittura.
- La finestra di 48 ore usa un `Clock` iniettabile nei test per verificare anche il limite esatto.
- I test coprono UX, traduzioni, tenant isolation, upsert, timestamp, negazioni e allowlist dei tool.

### Immutabilità delle migrazioni applicate

`V61` e `V62` sono già registrate nella cronologia Flyway di produzione e non devono più essere
modificate, nemmeno nei commenti: Flyway include anche questi ultimi nel checksum. Ogni futura
evoluzione dello schema deve usare una nuova versione progressiva (`V63`, `V64`, ...), senza
`repair` automatici o riscrittura della cronologia.

Le rinomine esclusivamente visive, come “Check-in” → “Check-up”, appartengono a template, bundle
di traduzione e documentazione applicativa: non devono propagarsi retroattivamente nei file SQL.

`AppliedMigrationChecksumTest` conserva i checksum applicati in produzione e fa fallire la CI se
una delle due risorse cambia accidentalmente. L'aggiornamento di questi valori è ammesso soltanto
come procedura operativa esplicita e verificata sul database, mai come soluzione automatica a una
validation failure.
