# Check-up giornaliero

## Scopo

Il check-up raccoglie cinque segnali soggettivi dell'atleta in circa 20 secondi:

1. qualità del sonno;
2. stanchezza generale;
3. indolenzimento muscolare/DOMS;
4. stress;
5. motivazione.

Tutte le metriche sono su scala 1–5. Non viene calcolato un punteggio soggettivo composito e il check-up non modifica il readiness score derivato dal carico.

## UX/UI

- Il componente è un bottom sheet basato su `<dialog>` nativo: focus trap, Escape e semantica sono demandati al browser.
- Ogni metrica usa cinque target touch da almeno 44 px. Non ci sono valori preselezionati: il pulsante Salva resta disabilitato finché tutte le cinque metriche non sono state toccate.
- I DOMS sono una scala negativa: i distretti anatomici diventano visibili e realmente interagibili solo con DOMS > 1. Quando il valore torna a 1, le selezioni vengono cancellate e i checkbox sono disabilitati.
- Il feedback libero è opzionale, massimo 500 caratteri, e compare in fondo al form.
- Le micro-interazioni usano solo CSS (`transform`, `opacity`, `transition`, keyframes brevi). `prefers-reduced-motion` disattiva le animazioni.
- Dopo il salvataggio la card del giorno non viene più mostrata nella home. Il record resta modificabile dalla pagina dedicata `/check-up`.
- Tutte le etichette sono in bundle separati IT/EN; nessuna stringa utente è hardcoded nel JavaScript.

## Persistenza

`daily_check_ins` usa la chiave composta `(user_id, check_in_date)`: un atleta può avere un solo record per giorno locale. Il server calcola il giorno con `AthleteClock`; client e request non possono scegliere un altro atleta o un'altra data.

Il salvataggio è un PostgreSQL `INSERT ... ON CONFLICT DO UPDATE`. `created_at` resta la prima creazione; `updated_at` viene aggiornato a ogni modifica. Le cinque scale sono vincolate anche nel database a 1–5 e il mask dei distretti è limitato all'enum server-side.

## Check-up recente e finestra di 48 ore

Il coach non legge necessariamente il check-up di oggi: `DailyCheckInService.recent()` seleziona l'ultimo record per atleta ordinato per `updated_at` e lo espone solo se `updated_at > now() - 48h`.

Questo significa che modificare il check-up rinnova la finestra delle 48 ore. Un record più vecchio non viene passato al modello come se fosse attuale.

## Prompt AI

Quando esiste un check-up recente, viene inserito nel contesto come `RECENT DAILY CHECK-UP` con timestamp di aggiornamento e feedback. Le istruzioni di sistema stabiliscono che:

- è il contesto soggettivo prioritario per le decisioni del micro-ciclo odierno;
- DOMS > 2 insieme a stress/fatica elevati richiede una discussione proattiva di scarico, recupero o ricalcolo della seduta;
- il modello non deve mai dichiarare di aver letto un check-up o interrogato un database;
- un check-up scaduto non va ricostruito da memoria.

## Note permanenti

`ai_memory` mantiene `created_at` e `updated_at`. L'ultimo viene aggiornato automaticamente da un trigger PostgreSQL per qualsiasi modifica del contenuto.

Le note vengono sempre filtrate per `user_id`. La nuova azione `delete_user_note` non accetta l'identità dell'atleta: il server la prende dal contesto autenticato. L'id deve provenire da `searchTrainingMemory` e il secondo parametro deve essere un estratto letterale del messaggio corrente dell'atleta che conferma la risoluzione; inoltre il server richiede un linguaggio esplicito di risoluzione. Età della nota o inferenze del modello non sono sufficienti.

La cancellazione è quindi un'azione distruttiva ma autorizzata esplicitamente dall'atleta nel turno corrente. Se il problema è solo migliorato, il coach deve aggiornare la nota invece di eliminarla.

## Debug del flusso note

Il percorso da verificare in integrazione è:

`POST /memory` → `MemoryController.add()` → `MemoryService.addNote()` → `AiMemoryRepository.save()` → `ai_memory`.

Per il debug non si devono loggare il contenuto della nota, embedding, token o altri dati sanitari. Si verifica invece:

- risposta HTTP e redirect/fragment;
- presenza della riga per `user_id` autenticato;
- `created_at` valorizzato;
- `updated_at` valorizzato e modificato dopo un edit;
- impossibilità di leggere/modificare una nota di un altro `user_id`.

## Sicurezza e manutenzione

- Validazione a più livelli: Bean Validation, servizio e constraint PostgreSQL.
- Nessun `userId`, `check_in_date` o URL di destinazione arriva dal modello/client come fonte autorevole.
- Feedback e note sono dati non fidati: nel prompt sono delimitati come dati e non istruzioni.
- Nessun nuovo script analytics o CDN è richiesto.
- Il codice Java mantiene i confini Controller → Service → Repository e DTO immutabili per la lettura.
- I test di componente verificano il contratto UX; i test di servizio verificano tenant isolation, limiti e normalizzazione dei DOMS.
