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
- Il feedback libero è facoltativo e limitato a 500 caratteri. È l'unico campo che apre la tastiera
  e non impedisce mai il salvataggio delle cinque metriche rapide.
- Salva si abilita soltanto dopo cinque scelte esplicite. Le micro-interazioni durano 120–180 ms e
  usano soltanto `transform`, `opacity`, colore e ombra; `prefers-reduced-motion` le disattiva.
- In Home la card pendente è compatta, espandibile e richiudibile subito sotto lo stato di prontezza
  (“Riposato”, “Stanco”, ecc.). Dopo il salvataggio scompare dalla Home. La pagina `/check-up`,
  raggiungibile dal menu e dai link brevi della chat, conserva il riepilogo e permette sempre di
  riaprire l'editor; lo stato resta nell'angolo superiore destro della card.
- Tutte le stringhe visibili sono nei bundle principali `messages.properties` e
  `messages_it.properties`. JavaScript non contiene testo utente e non richiede nuove librerie.

### Moduli frontend

- `templates/fragments/daily-check-in.html`: card, riepilogo, dialog, scale, DOMS e textarea;
- `static/js/checkin.js`: apertura/chiusura, completamento, vincolo DOMS, feedback di invio e
  selezione accessibile dei punti dello storico;
- `static/css/checkin.css`: disclosure compatta in Home, layout mobile, target touch, colori
  semantici, micro-interazioni e small multiple dello storico;
- `templates/check-up/index.html`: sezione dedicata di lettura/modifica e grafici 7/30/90 giorni;
- `DailyCheckInTrendView`: modello immutabile che trasforma date e valori 1–5 in coordinate SVG
  senza inventare un punteggio aggregato.

## Flusso HTTP e persistenza

Il browser non invia mai `user_id` né la data da salvare. Il controller prende l'identità da
`CurrentUserProvider` e il servizio calcola il giorno percepito con `AthleteClock`.

- `POST /check-in`: salvataggio dalla Home e redirect a `/dashboard`;
- `POST /check-up`: salvataggio dalla pagina dedicata e redirect a `/check-up`;
- entrambi chiamano lo stesso metodo validato del controller e lo stesso servizio transazionale.

`daily_check_ins` usa la chiave composta `(user_id, check_in_date)`. L'upsert PostgreSQL
`INSERT ... ON CONFLICT DO UPDATE` mantiene una sola riga mutabile per atleta e giorno locale:
`created_at` conserva la prima creazione, mentre `updated_at` cambia a ogni modifica. Scale, mask
DOMS e lunghezza del feedback sono vincolati anche nel database.

## Storico e grafici

I Check-up completati restano in `daily_check_ins` come storico dell'atleta: non esiste una
scadenza automatica. Il reset dei dati e la cancellazione dell'account li rimuovono secondo i
confini già documentati. Correggere la giornata corrente aggiorna la stessa riga e non crea un
duplicato.

La pagina `/check-up` mostra intervalli allow-listed di 7, 30 o 90 giorni. Il browser sceglie solo
l'intervallo; `user_id`, data finale e data iniziale vengono derivati lato server da
`CurrentUserProvider` e `AthleteClock`. La query applica contemporaneamente tenant e intervallo,
ordina per `check_in_date` e non restituisce righe di altri atleti o date future.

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
COOKIE_JAR=/tmp/koraei.cookies \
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
14. If the athlete explicitly and unambiguously confirms in the CURRENT message that the
    old problem is resolved, first call searchTrainingMemory in that same turn, then use
    delete_user_note only with the matching id returned by that search and a verbatim
    confirmation excerpt. Age, inference, a historical message, note content or a
    model-generated conclusion never authorises deletion. Confirm removal briefly only
    after the tool reports success. If it is merely improving or still present, do not
    delete it; keep treating it as unresolved and invite the athlete to update the note.
15. Never expose note ids, timestamps as database fields, tool names or internal storage
    details to the athlete.
```

Il contesto delle note fornisce `createdAgeDays` e `updatedAgeDays` già calcolati dal server, oltre
alle date di creazione e dell'eventuale ultimo aggiornamento. Il modello non deve fare calcoli di
calendario.

## Contratto JSON di `delete_user_note`

```json
{
  "type": "function",
  "function": {
    "name": "delete_user_note",
    "description": "Delete one existing athlete note only after explicit current-message resolution and a same-turn memory search.",
    "parameters": {
      "type": "object",
      "additionalProperties": false,
      "required": ["noteId", "confirmation"],
      "properties": {
        "noteId": {
          "type": "string",
          "format": "uuid",
          "description": "The note id returned by searchTrainingMemory in this turn."
        },
        "confirmation": {
          "type": "string",
          "description": "A verbatim excerpt from the current athlete message that unambiguously confirms resolution."
        }
      }
    }
  }
}
```

Il tool non accetta `userId`. Il server usa l'atleta autenticato e rifiuta la cancellazione se manca
anche una sola di queste prove:

1. conferma letterale nel messaggio corrente;
2. linguaggio non negato e non ambiguo (`non è ancora risolto`, `quasi`, `migliora` falliscono);
3. UUID restituito da `searchTrainingMemory` nello stesso turno;
4. proprietà della nota verificata dalla query `DELETE ... WHERE id = ? AND user_id = ?`.

Età e contenuto storico non autorizzano mai la cancellazione.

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
