# Crescita del database — analisi

> **Archivio — fotografia del 13/09/2026, non aggiornata, e in due punti oggi falsa.** I file `.FIT`
> dal 23/09 si cancellano appena importati (qui c'è scritto «mai»), e il disco è stato misurato il
> 24/09: dei 134 MB solo 2–3 sono dati. Lo stato vero è in `docs/lavoro/SCAN-PRODUZIONE.md` (S-008) e
> nella regola «chi cancella da qui, e quando?» (`src/main/resources/db/migration/CLAUDE.md`).

Analisi, non interventi. Nessuna delle raccomandazioni qui sotto è implementata.

Misurato sullo schema reale (V1–V12) su PostgreSQL 16, contando anche gli indici, perché su una
tabella stretta e molto lunga gli indici pesano più dei dati.

**Atleta di riferimento**: 5 sedute a settimana, 1,5 h di media, campionamento 1 Hz — 27.000 campioni
a settimana, 1,4 milioni all'anno.

---

## Riepilogo

| Tabella / risorsa | Ha un limite? | Per atleta / anno | Note |
|---|---|---|---|
| `telemetry_samples` | ✅ compressione + retention 13 mesi | ~30 MB compressi (225 MB grezzi) | dipende da TimescaleDB |
| **file `.fit` su disco** | ❌ **mai cancellati** | **~78 MB** | il consumo evitabile più grande |
| `ai_calls` | ❌ mai ripulita | 1–10 MB | serve solo per le ultime 24 h |
| `provider_events` | ❌ solo alla disconnessione | ~110 KB | serve solo per la deduplica |
| `import_jobs` | ❌ mai ripulita | ~130 KB | l'indice unico è la guardia anti-duplicati |
| `chat_conversations` | ❌ righe vuote restano | trascurabile | più un difetto di UX |
| `chat_messages` | ✅ compaction (tiene 60) | limitata | |
| `ai_memory` | ✅ 500 per atleta | max ~3 MB, stabile | 6.168 byte per riga: è il vettore |
| `workout_sessions` + figlie | ✅ 500 per atleta | limitata | |
| `training_plans` + figlie | ✅ 50 per atleta | limitata | |
| `activities` | dato reale | ~0,1 MB | una riga per allenamento, giusto così |

---

## 1. I file `.fit` non vengono mai cancellati — il problema più grande

`FitFileStorage` scrive il file, `FitImportService` lo legge, e **nessuno lo cancella**. L'unico
`delete` sul percorso normale è in `UploadService`, e scatta solo quando due upload dello stesso file
si accavallano; l'altro è `deleteAllFor` alla cancellazione dell'account (RF-12).

Un `.fit` sta fra 100 KB e 1 MB. A 5 file a settimana, ~300 KB di media: **~78 MB all'anno per
atleta**, che restano lì per sempre. È due o tre volte la telemetria compressa che ne è stata
estratta.

Dopo un import riuscito **niente rilegge quel file**. Le uniche ragioni per tenerlo sono: ri-analizzarlo
se il parser migliora, e l'export GDPR — che però esporta i dati, non i file originali.

**Raccomandazione**: cancellare il file quando il job passa a `COMPLETED`, oppure tenerlo 30 giorni.
È una decisione di prodotto, non pulizia: rinunciare a poter ri-analizzare gli storici è una scelta,
e va fatta consapevolmente. Il primo passo a costo zero è misurare — `du -sh` su `app.storage.path`
dice subito quanto è già cresciuto.

---

## 2. `ai_calls`: serve per 24 ore, viene tenuta per sempre

La tabella esiste per una domanda sola: *quante chiamate ha fatto questo atleta nelle ultime 24 ore*.
`AiBudgetGuard` non guarda mai più indietro. Tutto il resto è peso morto.

Riga ~95 byte + indice `(user_id, created_at)` ~40 → **~135 byte**.

- uso realistico, 20 chiamate al giorno → 7.300 righe/anno → **~1 MB/anno per atleta**
- al tetto, 100 completamenti + gli embedding → fino a 200 righe/giorno → **~10 MB/anno per atleta**

Con 100 atleti al tetto: 7,3 milioni di righe, ~1 GB, per rispondere a una domanda che guarda un
giorno.

**Nota di onestà**: la metering che ho appena aggiunto (`fd632f4`) fa crescere questa tabella **più
in fretta** di prima, perché ora ci finiscono anche gli embedding. Era il prezzo per avere un tetto
che tiene davvero, ma rende la retention più urgente di quanto fosse ieri.

**Raccomandazione**: conservare 90 giorni — abbastanza per il breakdown per `feature` nelle metriche —
e cancellare oltre. Elimina ~97% della tabella senza toccare né il tetto né le metriche.

---

## 3. `provider_events`: 10 anni di chiavi di deduplica per proteggersi da un retry di 30 secondi

Una riga per evento webhook Strava, con `dedup_key` come chiave primaria. Serve a non importare due
volte lo stesso evento quando Strava ritenta. **I retry arrivano entro secondi o minuti.**

Le righe vengono cancellate solo quando l'atleta disconnette l'account
(`StravaConnectionRepository:101`, per `provider_user_id`). Chi resta connesso accumula per sempre:
~200 byte × 550 eventi/anno = **~110 KB/anno per atleta**.

In byte è poco. Il punto è il rapporto: stiamo indicizzando dieci anni di chiavi per una finestra di
deduplica di mezzo minuto.

**Raccomandazione**: retention a 7–30 giorni. C'è già `idx_provider_events_received_at`, quindi la
cancellazione è efficiente e l'indice esiste per questo.

---

## 4. `import_jobs`: qui cancellare cambia il comportamento

Una riga per file caricato, ~500 byte con i tre indici → ~130 KB/anno per atleta. Poco.

Ma attenzione: `uq_jobs_user_hash (user_id, file_sha256)` **è** la guardia anti-duplicati. Cancellare
un job vecchio rende ricaricabile quel file. Non è pulizia, è un cambio di comportamento — magari
desiderabile (a un anno di distanza un ri-upload è probabilmente intenzionale), ma va deciso, non
fatto per sbaglio.

**Raccomandazione**: lasciare stare finché la tabella non conta. Se un giorno serve, cancellare solo
i job `FAILED` più vecchi di 90 giorni: non hanno prodotto nulla, e permettere di ritentare un file
fallito è corretto.

---

## 5. `telemetry_samples`: gestita bene, ma dipende da TimescaleDB

Con l'atleta di riferimento: 1,4 M campioni/anno × ~160 byte (riga ~80 + due indici ~40 ciascuno) =
**~225 MB/anno grezzi**.

Salvata da due cose che V1 e V5 mettono a posto: compressione dopo 30 giorni (questa forma
colonnare comprime bene, 5–15×) e retention a 13 mesi. In regime: **~30–40 MB per atleta**, stabile,
~3–4 GB con 100 atleti. Dato necessario, gestito correttamente.

**Il rischio è nella condizione.** V5 avvolge la retention in un controllo su `pg_extension` e
stampa `TimescaleDB not installed; telemetry retention not applied` se manca — e va avanti senza
errore. Su un PostgreSQL normale la telemetria cresce di 225 MB all'anno per atleta, senza
compressione e senza tetto, **e la migrazione riesce comunque**. Railway usa `timescaledb-ha`, quindi
oggi va bene; è una dipendenza silenziosa, non una svista.

**Raccomandazione**: un health check che verifichi che l'estensione ci sia e che le policy siano
attive. Un `NOTICE` in un log di migrazione di mesi fa non è un posto dove qualcuno guarda.

---

## 6. `chat_conversations`: righe vuote che restano

La compaction cancella i messaggi (`deleteAllInBatch`) ma non la conversazione che li conteneva.
In byte è nulla. Da verificare più come UX che come crescita: se la lista conversazioni le mostra,
l'atleta vede thread vuoti che non può aprire.

---

## Quello che invece è già a posto

Vale dirlo, perché il rischio in una tabella senza tetto è dimenticarsi quali ce l'hanno:

- `chat_messages` — la compaction tiene le 60 più recenti sopra le 100, sostituendo il resto con una
  nota. Limitata per costruzione.
- `ai_memory` — 500 per atleta, con pruning delle generate (`INSIGHT`, `CHAT_SUMMARY`). Da sapere:
  **una riga è 6.168 byte**, quasi tutti il `VECTOR(1536)`, più l'indice HNSW. Al tetto sono ~3 MB
  per atleta. È la riga più costosa dello schema, ed è limitata.
- `workout_sessions` → `workout_exercise_notes` → `workout_set_logs` — 500 sessioni per atleta a
  scorrimento (`0de02f9`), cancellazione a cascata.
- `training_plans` → `training_plan_exercises` → `training_plan_sets` — 50 schede per atleta.
- `activities` — una riga per allenamento fatto. Cresce con l'uso vero, ed è il punto.

---

## In ordine di quanto conta

1. **File `.fit` su disco** — 78 MB/anno/atleta, mai cancellati, mai riletti. Prima cosa da misurare.
2. **Retention su `ai_calls`** — la più grande sproporzione fra quanto si tiene e quanto si usa, e
   peggiorata dalla metering di oggi.
3. **Health check su TimescaleDB** — non cresce niente adesso, ma se quella condizione diventa falsa
   la tabella più grande perde ogni tetto senza dirlo a nessuno.
4. **Retention su `provider_events`** — piccola, banale da fare.
5. **`chat_conversations` vuote** — probabilmente un difetto di UX, non di spazio.
6. **`import_jobs`** — lasciare stare: cancellare cambia il comportamento anti-duplicati.
