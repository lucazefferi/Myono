# Il contesto del coach: finestre, abitudini derivate, meno token

**Registro di lavoro - fatto il 03/10/2026, nello stesso giorno** (Luca: *«procedi»*, *«devi solo
implementare il tutto»*). Il perché di ogni lotto è in `docs/DECISIONI.md` 2026-10-03 (25), (26), (27) e
(8); i documenti vivi sono corretti; quello che è stato lasciato fuori sta nella tabella in fondo (§10).
Il piano resta qui com'era scritto, perché è la forma in cui è stato deciso. *(09/10: `PlanProposalService`, la settimana
proposta, non c'è più - L7, `docs/DECISIONI.md` 2026-10-09 (7): le righe che lo citano sono la storia.)*
*(28/11: nemmeno `GymPlanWriter` c'è più - le schede di palestra le progetta `GymDesigner`, che riceve lo stesso ritratto
(`AthletePortrait`), `docs/DECISIONI.md` 2026-11-28 (9): anche le righe che citano `GymPlanWriter.contextFor` sono la storia.)*

**Registro di lavoro.** Scritto il 03/10/2026 dall'analisi chiesta da Luca (*«collegati al repo e fai uno
scan per vedere come adattare a questa logica»*, poi *«fai i consigliati, lo scopo è consumare meno token
[…] fammi un report iper dettagliato che poi posso far implementare»*). È il piano della voce §30 di
`DA-FARE.md`. Quando un lotto passa nel codice, la sua riga in fondo (§10) lo dice, e il perché va in
`DECISIONI.md`; i documenti vivi (`docs/prodotto/SPECIFICA.md`, `docs/prodotto/MODELLO.md`) si correggono
nello stesso commit. Questo file **non** descrive com'è l'applicazione oggi: per quello, §2 è una
fotografia del 03/10 e va letta come tale.

Tutti i numeri di riga sono del 03/10/2026, `main` a `3ff3d551`. Chi implementa li ricontrolla.

---

## 1. Le tre regole decise da Luca, e il criterio

1. **Una nota è un fatto derivato dai dati strutturati, mai la copia di una riga che c'è già.** *«Le note
   aperte non devono salvare dati che sono presenti nelle tabelle, ma devono diventare dei dati derivati
   […] tipo "Luca solitamente quando corre due giorni di fila riporta dolore al ginocchio"; non deve salvare
   fatti già nella tabella tipo "ha una gara il 3 maggio"»* (03/10).
2. **Le abitudini entrano sempre nel contesto, e il coach ne tiene conto quando risponde, agisce, propone.**
   *«Devono diventare delle abitudini che il coach ha capito da te, una derivata calcolata dai dati
   strutturati, e devono sempre entrare nel contesto dei prompt»* (03/10).
3. **Ogni tanto si rimettono in discussione**, perché potrebbero non essere più vere (03/10).
4. **Chi costruisce un piano o una scheda tiene conto di tutto: abitudini e dati strutturati.** *«Quando
   costruisce un piano o una scheda deve tenere conto di tutte le info, abitudini e dati strutturati»* (03/10).
   È la superficie dove il risparmio di token conta meno, perché una scheda si scrive una volta ogni settimane,
   e dove un dato mancante costa di più, perché resta scritto per dodici settimane (lotto F).

E il criterio che tiene insieme tutto: **lo scopo è consumare meno token.** Il dettaglio grezzo entra solo
per il periodo breve, il lungo entra come aggregato calcolato da Java, il resto si prende con uno strumento
quando la domanda lo chiede. Ogni riga che si aggiunge al blocco fisso la pagano tutti a ogni domanda; uno
strumento lo paga solo chi lo chiama. Niente di nuovo: è la regola di `src/main/java/app/myono/service/CLAUDE.md`
(*«Send the smallest prompt that answers the question»*), applicata fino in fondo.

Il principio di fondo è lo stesso della bozza «AI adattiva» del 03/10 (§25 e §26 di `DA-FARE.md`): **decide il
server, il modello racconta**. Qui vale per le abitudini: Java conta dalle tabelle, Java scrive la frase, il
modello la legge. Le abitudini diventano anche **fatti di Java** per la piramide della §25 e per
`WeekRearranger` (§5, lotto B8): così «tenerne conto quando agisce» vale anche per le azioni che il modello non
vede.

---

## 2. Fotografia del 03/10: cosa riceve ogni superficie

Letto nel codice, non nei documenti. Le costanti sono quelle vere.

### 2.1 I quattro strati del pacchetto, e dove Myono sta

| Strato | Cosa c'è oggi | Giudizio |
|---|---|---|
| **Profilo statico** | età, peso, altezza, FC max, sesso, stile di vita, tipo di atleta, discipline con bersagli, obiettivi; infortuni aperti (`OpenInjuries.MOST = 12`, nota a 240 caratteri); note aperte (`AthleteNotes.MOST = 60`) | giusto, ma le 60 note sono il blocco più pesante e più incerto |
| **Stato corrente** | settimana in agenda (7 righe), posizione nella settimana, date segnate da 60 giorni indietro a 180 avanti (`AthleteEventService.DAYS_BEHIND = 60`, `DAYS_AHEAD = 180`), schede recenti (3) | giusto; i 60 giorni indietro sono più del necessario |
| **Dettaglio recente** | chat: 5 sedute (`DashboardService.RECENT_ACTIVITIES = 5`) e 20 messaggi (`ChatService.HISTORY_TURNS = 10`, ×2); proposta settimana: 14 giorni (`PlanProposalService.HISTORY_DAYS = 14`); riquadri home: 7 giorni; coach palestra: la sola seduta appena fatta, serie per serie | **le finestre di 14 e 7 giorni sono finte** (§2.3); la palestra non vede la volta prima |
| **Storico aggregato** | 8 settimane di volume (`DashboardService.VOLUME_WEEKS = 8`), peso a 7 e 30 giorni, recupero su 7 giorni, rapporto acuto/cronico, prontezza, progressione per distanza, bilancio energetico | giusto per la corsa; **niente per la palestra** (il carico massimo per esercizio esiste solo nei riquadri, la tendenza su 12 sedute solo nell'interfaccia, l'1RM stimato non esiste) |

### 2.2 Chi chiama il modello, e con quale contesto

| Superficie | Classe (riga di `.system(`) | Contesto dell'atleta | Tetto in uscita |
|---|---|---|---|
| Chat | `ChatService.java:638` | regole fisse (22.814 caratteri, in cache dal 25/09) + toni + lingua + peso/recupero/energia; poi un messaggio utente con profilo, 60 note, obiettivi, cibo di oggi, check-up < 48 h, 12 infortuni, `CoachPrompt.recentTraining` (settimana, date segnate, 8 volumi, 5 sedute); 20 messaggi; 20 strumenti a richiesta | 1.400 token |
| Cinque riquadri della home | `OneShotCoach.java:179` da `DashboardCommentService:825` | `contextFor` (riga 872): adesso, profilo, progressione, date, infortuni, obiettivi, 4 sedute di forma di corsa, 60 note, 3 sedute di palestra con 12 esercizi, «ultimi 7 giorni», totali della settimana, tabella della settimana, piani (4), verdetto, consigli degli altri riquadri | 1.500 token |
| Coach palestra | `OneShotCoach` da `GymCoachService:101` | la seduta, serie per serie (`GymCoachPrompt.exerciseContext` / `sessionContext`), 12 infortuni, 60 note. **Niente storia** | 1.500 token |
| Scrittura schede | `GymPlanWriter.java:211` | `contextFor` (riga 338): intake, infortuni, 60 note, età/sesso/peso/stile di vita, giorni, split, focus, obiettivi, bersagli delle altre discipline. **Niente storico, niente carichi, niente date segnate** | 4.200 token |
| Proposta della settimana | `PlanProposalService.java:235` | `contextFor` (riga 513): intake, novità, profilo, discipline, dovuto, obiettivi, 60 note, 12 infortuni, «14 giorni» di sedute, «4 settimane» di schema (`PATTERN_WEEKS = 4`), rapporto di carico, sedute già in agenda | 900 token |
| Voto alla seduta | `WorkoutEffectivenessService:188` | la seduta + 8 precedenti dello stesso sport (`COMPARISON_SESSIONS = 8`), note | una parola |
| Abitudine notturna | `NightlyJobs.java:380` | `HabitEvidence.asPrompt()`: fatti già contati (aderenza 4 settimane, tendenza dei km, peso, check-up 28 giorni, cibo 28 giorni). **Una frase per notte** | breve |
| Riassunto notturno della chat | `ChatCompactionService:225` | oltre 100 messaggi, tiene 60, riassume al più 200 per notte in una nota da 480 caratteri | breve |
| Lettura delle parole dell'atleta | `SelfReportNotes.java:152` | il testo (al più 2.000 caratteri), nessun contesto | una frase |

Non hanno contesto dell'atleta e non cambiano: lettura del pasto, trascrizione della dieta, lettura della
foto, schede dalle foto, lettura degli esercizi, lettura degli obiettivi, secondo controllo.

### 2.3 I difetti trovati dallo scan

- **Quattro finestre finte su una pagina da 10 righe.** `TrainingHistoryService.page(userId, 0)` restituisce
  `PAGE_SIZE = HistoryAndRecordsService.A_PAGE = 10` righe. Le leggono e poi filtrano per data:
  `PlanProposalService.java:618` («ultimi 14 giorni») e `:638` («schema delle ultime 4 settimane», due letture
  identiche nella stessa chiamata), `DashboardCommentService.java:1707` («ultimi 7 giorni») e `:2820` («oggi e
  ieri», riquadro del cibo). Un atleta che si allena sei volte a settimana vede «4 settimane di abitudini»
  costruite su dieci giorni, e la settimana proposta sale di carico senza saperlo.
- **Il coach della palestra non vede la volta prima** dello stesso esercizio: non può dire «sei salito di 2,5 kg
  rispetto a lunedì».
- **Chi scrive le schede non conosce i carichi**: `GymPlanWriter.contextFor` non legge né lo storico né il
  carico massimo per esercizio, che `DashboardCommentService.heaviestOf` (riga 2987) calcola già.
- **Note che copiano tabelle** (§3).
- **Due commenti e la specifica dicono il falso**: `AthleteNotes.java:27` e `ChatService.java:558` dicono che le
  note chiuse «restano cercabili con `searchTrainingMemory`», ma `AiMemoryRepository.findSimilar` (riga 71)
  esclude `resolved_at IS NOT NULL`, e **nessun codice chiude mai una nota**: `resolved_at` (V52) lo scrive
  solo `reopen`, a `NULL`.
- **L'età con l'orologio del server**: `CoachPrompt.java:304` e `GymPlanWriter.java:354` usano
  `LocalDate.now()`, contro la regola di `AthleteNow`.

### 2.4 La memoria vettoriale, oggi

Una tabella, `ai_memory` (V1: `embedding VECTOR(1536)`, `text-embedding-3-small`), senza indice vettoriale dal
23/09 (V108, scan S-040: ricerca esatta per atleta, al più 500 righe). **Dal 23/09 nessun prompt è riempito per
somiglianza**: tutte le note aperte entrano, perché «come imposto la settimana?» non trovava «ho mal di gamba»
(DECISIONI 2026-09-23 (7)). La somiglianza serve a due cose: il controllo dei doppioni in scrittura
(`MemoryService.storeUnlessSaid`, distanza 0,12 sui 5 vicini) e lo strumento `searchTrainingMemory` (3 recenti +
5 simili sopra 0,70). Gli embedding costano una riga nel registro (`embed:*`) e nessun tetto li ferma. **Non
serve un database vettoriale dedicato, e con le abitudini a chiave servirà ancora meno** (§4, lotto B1).

---

## 3. Chi scrive note oggi, e cosa ne diventa

| Chi scrive | Sorgente | Cosa scrive | Il dato è già in | Decisione |
|---|---|---|---|---|
| `AthleteEventService.remember` (riga 260) | `SELF_REPORT` | «Ha in programma una gara il 03/05/2026: Milano» | `athlete_events`, e nel prompt da −60 a +180 giorni | **si toglie** (lotto B3). Era una scelta deliberata di settembre: l'atleta aveva cercato la gara fra le note e non l'aveva trovata. Con la regola 1 si rovescia; la visibilità resta alla pagina «Gare, eventi e obiettivi», casa unica delle date dal 21/09 |
| `PlannedSessionService.skip` (riga 1537) | `SELF_REPORT` | «Infortunio: … (corsa prevista il …)» | il motivo in `planned_sessions.skip_reason` (V76); **le parole dell'atleta da nessuna parte** | **colonna `skip_note`** sulla seduta, letta dal blocco della settimana; niente nota (lotto B3). *Default, da confermare* |
| `SelfReportNotes` (chat, check-up, note dell'allenamento) | `SELF_REPORT` | una frase per mesi: dolore, allergie, preferenze, **«una gara, un obiettivo, un cambio di routine»** | gare in `athlete_events`, obiettivi in `goals` | **il prompt smette di chiedere gare, obiettivi e date**; tiene dolori, allergie, vincoli, circostanze durature (lotto B3). Il dolore resta: la tabella degli infortuni la scrive l'atleta o il coach con una proposta, e una frase scritta nel check-up non può aprire una proposta. *Da rivedere quando il check-up saprà proporre un infortunio (fuori da questo piano)* |
| `GoalTextReader` → `MemoryService.rememberGoals` | `PROFILE` | la frase libera degli obiettivi, una sola, sostituita | `goals` (gli id, non la sfumatura) | **resta**: è una riga, e la frase dice cose che gli id non dicono. *Default* **Uscito il 28/12**: la frase libera degli obiettivi non la chiede più nessuno (DECISIONI 2026-12-28 (17)) |
| `ChatCompactionService` | `CHAT_SUMMARY` | riassunto di una conversazione vecchia | è parlato, non derivato | **resta come tipo separato**, etichettato «cosa vi siete detti», con l'invecchiamento. *Default, da confermare* |
| `/memory`, `saveAthleteNote` (fino al 28/12 anche l'onboarding) | `CHAT_NOTE` | parole dell'atleta, a sua richiesta | da nessuna parte | **resta**: è la sua scelta. Unico tipo che la ricerca per somiglianza serve ancora |
| `NightlyJobs.generateHabitInsights` | `INSIGHT` | **una** frase per notte, scelta dal modello fra i fatti contati | niente: è derivata | **diventa il cuore**: tutte le abitudini, a chiave, scritte da Java (lotto B2) |

Dopo il piano la pagina della memoria ha due sezioni: **«Cosa il coach ha capito di te»** (abitudini, `INSIGHT`,
a chiave) e **«Cosa gli hai detto»** (`CHAT_NOTE`, `SELF_REPORT`, `CHAT_SUMMARY`, `PROFILE`).

---

## 4. Le finestre scelte

Scelte il 03/10 (*«le finestre scegli le consigliate»*). Dove la finestra è già giusta lo dice la colonna.

| Superficie | Dettaglio grezzo | Aggregati pronti (Java) | Rispetto a oggi |
|---|---|---|---|
| **Chat** | ultime 5 sedute; 20 messaggi | 8 settimane di volume; peso 7/30 gg; recupero 7 gg; **tutte le abitudini (≤ 20)**; note dell'atleta ≤ 30 | uguale, salvo le note: 60 → 20 abitudini + 30 note. Palestra con uno strumento nuovo (lotto C3) |
| **Proposta della settimana, seduta di domani (§25)** | 14 giorni di sedute, **per data** (tetto di sicurezza 40 righe) | 4 settimane di schema **per data** (tetto 80 righe); 8 di volume; rapporto acuto/cronico; abitudini | dichiarato così, ma letto su 10 righe (lotto A) |
| **Scrittura schede, e piano di un blocco** | ultime 2 esecuzioni per esercizio delle schede in corso (≤ 24 esercizi); 14 giorni di sedute | **il ritratto completo** (lotto F): carico massimo per esercizio su 12 settimane; 4 settimane di schema; 8 di volume; rapporto acuto/cronico; peso 7/30 gg; recupero 7 gg; check-up aggregato su 28 gg; record per area e ultime gare; infortuni aperti e guariti nelle ultime 12 settimane; date segnate nei 180 giorni avanti; **tutte le abitudini** e le note | oggi la scheda non ha niente di questo, la settimana ne ha una parte (lotti C2, F) |
| **Commento alla seduta di palestra** | la seduta; **l'ultima esecuzione degli stessi esercizi**, una riga ciascuno | abitudini | oggi solo la seduta (lotto C1) |
| **Riquadri della home** | 7 giorni **per data** (tetto 20 righe); «oggi e ieri» per data | 8 settimane di volume; progressione per distanza; abitudini | la finestra c'è, il tetto da 10 righe no (lotto A) |
| **Master Plan, nuovo blocco (§26)** | nessuno | 4-8 settimane del ciclo chiuso; record; gare; abitudini | da scrivere con la §26, non qui |
| **Abitudini, di notte** | aderenza e check-up su 4 settimane (già); **correlazioni su 12 settimane**, almeno 3 ricorrenze | | 4 settimane, una frase per notte → tutte le abitudini, Java (lotti B2, B7) |
| **Date segnate** | **da 30 giorni indietro** a 180 avanti | | 60 indietro. Le gare passate stanno in `getRecordsAndRaces` (lotto D) |
| **Note dell'atleta** | rimesse in discussione a 56 e 84 giorni (`NoteAgeing`, già) | | uguale; in più lo strumento che le chiude (lotto B6) |

Tre regole trasversali:
- **I dati dell'atleta in un prompt stanno entro 3.000-4.000 token.** Le regole fisse della chat sono già
  circa 6.000, in cache a metà prezzo. La riga di log `logThePromptsWeight` (`ChatService.java:682`) dice il
  peso di ogni blocco in caratteri: si misura prima e dopo ogni lotto.
- **Le abitudini entrano tutte**, perché sono poche (dieci o quindici per un atleta attivo, zero per chi ha
  appena iniziato) e **sostituiscono** il blocco da 60 note, non si aggiungono.
- **Oltre la finestra si va con uno strumento, mai allargando il blocco.**

---

## 5. I lotti di lavoro

Ogni lotto è un commit o pochi, indipendente dagli altri salvo dove è scritto. Per ciascuno: cosa, dove, come,
la prova vista fallire, i documenti nello stesso commit, il risparmio stimato. Le stime in token sono stime
(circa 4 caratteri per token in inglese, 3,5 in italiano), non misure: la misura la dà `ai_calls` dopo.

### Lotto A — Le finestre per data, non per pagina

**Cosa.** Le quattro letture di §2.3 leggono un intervallo di date con un tetto di sicurezza, in una query, e
`PlanProposalService` legge una volta sola invece di due.

**Dove.**
- `TrainingHistoryRepository`: nuovo metodo `findSince(UUID userId, Instant from, int limit)`, stesso `SELECT`
  di `findPage` con `AND when >= :from`, `ORDER BY when DESC LIMIT :limit`. L'owner nella query, come tutto.
- `TrainingHistoryService`: nuovo `since(UUID userId, LocalDate from, ZoneId zone, int limit)` che converte il
  giorno in `Instant` con la zona dell'atleta (l'`AthleteNow` della richiesta, non `LocalDate.now()`).
- `PlanProposalService.java:617-640`: una lettura `since(today.minusDays(28), 80)`; i 14 giorni sono un filtro in
  memoria su quella lista; `appendWeeklyPattern` riceve la stessa lista. Il commento del metodo dice perché 28
  e non 14: lo schema settimanale vuole quattro settimane intere.
- `DashboardCommentService.java:1707`: `since(today.minusDays(6), 20)`. Riga `2820`:
  `since(today.minusDays(1), 10)`.
- `CoachTools.getRecentWorkouts` resta a pagina: lì il modello chiede «le ultime N».

**Costanti.** `PlanProposalService.PATTERN_WEEKS = 4` e `HISTORY_DAYS = 14` restano; nuove
`MOST_ROWS_FOR_PATTERN = 80` (quattro settimane a venti sedute, chi fa di più è un caso da strumento) e
`DashboardCommentService.MOST_ROWS_LAST_WEEK = 20`. I tetti sono difese contro un importatore impazzito, non
finestre: il commento lo dice.

**La prova.** `TheWindowIsByDateNotByPageTest` (unit, con il servizio finto): dodici allenamenti negli ultimi 14
giorni, tutti e dodici nel testo della proposta; e con il `page(…, 0)` al posto di `since` la prova è rossa
perché ne vede dieci. Una `*IT` per `findSince` sul PostgreSQL del banco: ventuno righe, `from` a sette giorni,
tornano solo le sette dentro, e l'owner cambia e tornano zero.

**Documenti.** `docs/prodotto/MODELLO.md` §6 («Cosa vede il coach»): «gli ultimi 7 giorni» e «14 giorni» ora
sono veri, con la nota del 03/10; `DECISIONI.md`: una sezione, «Le finestre erano una pagina», con il sintomo
(«4 settimane su dieci giorni»); `docs/lavoro/SCAN-PRODUZIONE.md`: una voce nuova, chiusa nello stesso commit
con la skill `scan-voce`.

**Token.** Per chi si allena poco, zero differenza. Per chi si allena molto il blocco **cresce** (fino a ~80
righe × ~45 caratteri ≈ 900 token nella proposta della settimana, chiamata rara): è il prezzo di una finestra
vera. Lo si dice.

**Stima.** Mezza giornata.

### Lotto B — Le abitudini al posto delle note

Il cuore. Sei passi, nell'ordine; B1-B4 vanno insieme in un commit o in commit consecutivi sullo stesso ramo,
perché togliere le copie (B3) senza la chiave (B1-B2) lascia le abitudini a invecchiare.

#### B1 — La chiave, e l'embedding facoltativo (migrazione V129)

```sql
-- V129__a_habit_has_a_key.sql
ALTER TABLE ai_memory ADD COLUMN habit_key VARCHAR(60);
COMMENT ON COLUMN ai_memory.habit_key IS
  'Per le abitudini derivate dai dati (source = INSIGHT): la chiave del fatto, es. after.run.consecutive.sore.knee. '
  'Una per atleta: la notte sostituisce la riga con la stessa chiave e toglie quelle che i dati non reggono piu''. '
  'NULL per le note dell''atleta.';
CREATE UNIQUE INDEX uq_ai_memory_habit ON ai_memory (user_id, habit_key) WHERE habit_key IS NOT NULL;
ALTER TABLE ai_memory ALTER COLUMN embedding DROP NOT NULL;
COMMENT ON COLUMN ai_memory.embedding IS
  'Solo per le note che si cercano per somiglianza (le parole dell''atleta). Un''abitudine a chiave non ne ha: '
  'il doppione lo ferma la chiave, non la distanza.';
ALTER TABLE planned_sessions ADD COLUMN skip_note VARCHAR(500);
COMMENT ON COLUMN planned_sessions.skip_note IS
  'Le parole dell''atleta quando salta la seduta. Prima finivano in ai_memory come nota: copiavano skip_reason e la data.';
```

Niente dati personali nella migrazione (regola di casa). `ddl-auto=validate`: le entità cambiano nello stesso
commit (`AiMemory` se esiste come entità; `PlannedSession.skipNote`). Le righe `INSIGHT` esistenti restano
senza chiave: la prima notte le sostituisce (B2) e **cancella quelle senza chiave** di sorgente `INSIGHT`, una
volta, con un `DELETE … WHERE source = 'INSIGHT' AND habit_key IS NULL` nel job, non nella migrazione (il job
sa qual è la notte giusta; la migrazione no). `OPERAZIONI.md`: la migrazione da tenere d'occhio, e che la prima
notte dopo il deploy riscrive le abitudini di tutti.

`AiMemoryRepository.findSimilar`: aggiungere `AND embedding IS NOT NULL`. `findAll` / `listOpen`: ordinano le
abitudini prima delle note? No: l'ordine lo decide il blocco del prompt (B4), la query resta per data.

#### B2 — Tutte le abitudini, a chiave, scritte da Java

**Oggi** (`NightlyJobs.java:256-427`): per ogni atleta attivo negli ultimi 7 giorni, `evidenceFor` conta i fatti
(`HabitEvidence`, `WeightEvidence`, `CheckInEvidence`, `NutritionEvidence`), e **se ce n'è almeno uno il
modello ne sceglie uno e lo scrive** in una frase, poi `rememberIfNew` (doppione per somiglianza). Le altre
abitudini aspettano le notti dopo; una caduta resta e invecchia.

**Domani.**
- I fatti diventano tipizzati: `record HabitFact(String key, HabitKind kind, Map<String, Object> args)`, con
  `key` stabile (es. `adherence.running.all-done`, `adherence.running.missed-a-third`, `volume.running.rising`,
  `weight.falling`, `checkin.sore.knee`, `checkin.sleep.poor`, `nutrition.protein.under`). Le quattro classi
  `*Evidence` restituiscono `List<HabitFact>` invece di `List<String>`. **Questo è il «registro dei fatti» di
  `DA-FARE.md` §1, in piccolo**: lo stesso fatto non può esistere con due chiavi.
- La frase la scrive Java: `HabitSentences.of(HabitFact, SupportedLanguage)` legge da `messages_it.properties`
  / `messages.properties` (`habit.adherence.running.all-done = Tende a fare tutte le corse che mette in agenda.`).
  **Senza numeri e senza date** nella frase, come già chiede il prompt di oggi («no percentage, no count»): la
  frase così è **stabile da una notte all'altra** finché il fatto regge, e questo tiene ferma la cache dei
  riquadri (vedi «La cache», sotto).
- `MemoryService.replaceHabit(userId, key, sentence)`: `INSERT … ON CONFLICT (user_id, habit_key) DO UPDATE SET
  content = EXCLUDED.content, updated_at = now()` solo se il testo è cambiato (`WHERE ai_memory.content IS
  DISTINCT FROM EXCLUDED.content`), sorgente `INSIGHT`, `embedding NULL`. E `dropHabitsNotIn(userId,
  Set<String> keys)`: le abitudini che stanotte non reggono spariscono (regola 3). Nessun embedding, nessuna
  chiamata al modello, nessuna riga `AiCall`.
- **Il modello esce dal job.** `generateHabitInsights` non chiama più `coach.withoutTools()`; `reserveService`
  e lo slot batch non servono. `AiMetrics` perde il contatore `insight` e guadagna `habits.written` /
  `habits.dropped` (un tetto senza contatore è una credenza: il `CLAUDE.md` dei servizi).
- **Il tetto**: `MOST_HABITS_PER_ATHLETE = 20`. Se i fatti sono di più, vincono quelli di sicurezza (B7) poi
  per ordine di famiglia; il resto non si scrive e il log lo dice.
- **Annunciare l'abitudine caduta**: *default no*, sparisce in silenzio. Se Luca vuole il «non ti capita più
  il ginocchio dopo due corse di fila», è una riga nel blocco del prompt per 7 giorni (`dropped_at` sulla
  riga invece del `DELETE`) e si fa in un lotto a parte.

**La cache dei riquadri.** `DashboardCommentService.PROMPT_FINGERPRINT` (riga 630) entra nella chiave con
l'impronta delle note. Oggi le note cambiano di rado; le abitudini si riscrivono ogni notte, **ma la frase è la
stessa se il fatto è lo stesso**, quindi l'impronta non si muove. È il motivo per cui la frase la scrive Java e
non il modello: una frase riscritta dal modello cambierebbe una parola a notte e farebbe riscrivere cinque
riquadri a tutti ogni mattina, cioè una bolletta invisibile (è esattamente il difetto che
`ThePromptDecidesItsOwnGenerationTest` difende dall'altro lato). **Prova**: `AHabitThatHoldsKeepsTheFingerprintTest`:
due notti con gli stessi fatti, stessa impronta; un fatto che cade, impronta diversa.

**Prove.** `HabitSentencesTest` (ogni chiave di `HabitKind` ha la sua frase in tutte e due le lingue, nessuna
frase con cifre: una regex); `ReplacingAHabitKeepsOneRowIT` (stessa chiave due notti, una riga; chiave assente
la terza notte, zero righe); `TheNightWritesEveryHabitTest` (quattro fatti, quattro righe, zero chiamate al
modello: il `ChatClient` finto conta zero). Vista fallire: si lancia prima del codice, rossa su «una riga per
notte».

#### B3 — Si spengono le copie

- `AthleteEventService.remember` (riga 260) e la sua chiamata: via, con il javadoc lungo che la giustificava.
  La prova che la copriva cambia verso: `MarkingADateWritesNoNoteTest`.
- `PlannedSessionService.skip` (riga 1537): le parole vanno in `planned_sessions.skip_note` (tagliate a 500,
  `TextLimits.MEMORY_NOTE`); niente `rememberAfterCommit`. Il blocco della settimana del prompt
  (`CoachPrompt.recentTraining` e la tabella dei riquadri) scrive la riga della seduta saltata come oggi, più
  `: «<skip_note>»` quando c'è, dentro la finestra che già mostra. La nota resta leggibile dove la seduta si
  vede (foglio della seduta saltata): da verificare con `controllo-ui`.
- `SelfReportNotes.EXTRACTION_PROMPT` (riga 206): nella lista «write a note ONLY for» si toglie la riga «a
  decision or a plan they announced: a race, a target, a change of routine»; nella lista «write NOTHING for» si
  aggiunge «a race, a date, a goal, a target weight: the app has a place for those and the coach reads it
  there». Il resto resta. **Attenzione**: il prompt cambia → `SelfReportNotesTest` con un caso nuovo («ho la
  maratona il 3 maggio» → `NOTHING`; «da due settimane il ginocchio destro fa male sotto carico» → nota).
- `MemorySource.isGenerated()` resta; il javadoc di `SELF_REPORT` dice cosa non scrive più.

#### B4 — Il blocco del prompt, in due

`AthleteNotes.appendTo` (`AthleteNotes.java:66-99`) scrive oggi un blocco solo, «WHAT THE ATHLETE HAS TOLD THE
COACH, newest first», 60 righe con data, età in giorni e il segno di `NoteAgeing`. Diventa due blocchi, nello
stesso metodo (così `EveryCoachReadsEveryNoteTest` continua a valere per ogni coach senza toccare le sei
chiamate):

```
WHAT THE COACH HAS LEARNED FROM THIS ATHLETE'S DATA (counted from their record; treat as true today):
- Tende a riportare dolore al ginocchio dopo due giorni di corsa consecutivi.
- Fa tutte le corse che mette in agenda.
- …   (al più 20, nessuna data, nessun segno di età)

WHAT THE ATHLETE HAS TOLD THE COACH, newest first. These override every recommendation:
- 2026-09-12 (21 days ago): Reports pain in the right knee under load.
- …   (al più 30: CHAT_NOTE, SELF_REPORT, CHAT_SUMMARY, PROFILE, con NoteAgeing come oggi)
```

Costanti: `AthleteNotes.MOST_HABITS = 20`, `MOST_TOLD = 30` (era `MOST = 60`). L'ordine: prima le abitudini,
perché sono le più stabili fra una domanda e l'altra e il fornitore riusa l'inizio uguale (DECISIONI 2026-09-25
(7)); dentro il messaggio utente della chat il blocco sta dove sta oggi. `ChatService.java:559` usa lo stesso
metodo invece del suo `listOpen().limit(MOST)`.

**Prova.** `EveryCoachReadsEveryNoteTest` resta e si allarga: ogni coach ha i due blocchi.
`AthleteNotesTest`: 25 abitudini → 20 scritte, nessuna cifra, nessuna data; 40 note → 30 scritte con la data.

#### B5 — La pagina della memoria, in due sezioni

`templates/ai/` (la pagina `/memory`, `MemoryController`): la sezione **«Cosa il coach ha capito di te»** elenca
le abitudini, senza modifica del testo (lo scrive Java) ma con **«Non è così»**, che nasconde l'abitudine
(`hidden_at` sulla riga: V129 la aggiunge, `replaceHabit` la conserva, i blocchi del prompt e i fatti di Java
la saltano, il «mostra di nuovo» la toglie). La sezione **«Cosa gli hai detto»** è la pagina di oggi. L'onboarding
che decide se chiedere «altro?» cercando una `CHAT_NOTE` non cambia. L'export dell'atleta
(`AnAthletesDataLeavesWholeIT`) porta tutte e due. Con `controllo-ui`, a 320 px, nei due casi: nessuna abitudine
(«Il coach non ha ancora abbastanza dati per dire qualcosa di te: servono alcune settimane di allenamenti e
check-up») e venti.

#### B6 — Lo strumento che chiude una nota

Oggi `NoteAgeing` fa chiedere al coach a 56 giorni, e a 84 impone di chiedere, ma al «no, è passato»
dell'atleta non succede niente: la nota resta aperta e il coach richiede la settimana dopo. Nuovo strumento
`closeAthleteNote(noteId, because)` in `AiCoachToolCatalog` / `CoachTools`, **come proposta** (due tempi, §7 di
`MODELLO.md`): il server mostra «Chiudo la nota “…”: non è più attuale. Confermi?», al sì scrive `resolved_at`
e `resolved_because` (colonne che esistono dal V52 e che nessuno ha mai scritto). Vale solo per le note
dell'atleta (`habit_key IS NULL`): un'abitudine la chiudono i dati. I due commenti falsi (`AthleteNotes.java:27`,
`ChatService.java:558`) e `SPECIFICA.md` §9.5 si correggono: **una nota chiusa non si cerca, si vede sulla
pagina** fra le chiuse (già oggi `findAll` le ordina dopo). Prova: `ClosingANoteIsAProposalTest`, e
`AClosedNoteLeavesThePromptIT`.

#### B7 — La prima correlazione: due corse di fila, poi dolore

La famiglia nuova, `TrainingAfterEffects` (classe sua, come le altre `*Evidence`), legge **12 settimane**
(`WINDOW_DAYS = 84`) e produce fatti con chiave `after.<schema>.<effetto>.<zona>`:

- **Schema**: `run.consecutive` (due allenamenti di corsa in due giorni di calendario consecutivi, zona
  dell'atleta), `gym.legs` (una seduta di palestra con carico sulle gambe, da `muscle_load`), `long.run` (la
  corsa più lunga della settimana). Si parte da `run.consecutive`; gli altri due sono la seconda ondata.
- **Effetto**: `sore.<area>` (un check-up con quella zona nella maschera `soreness_areas_mask` entro 48 ore dalla
  fine dello schema) oppure `injury.<area>` (un infortunio aperto entro 72 ore). Il dolore riportato nel
  check-up è l'atleta che lo dice: non è una diagnosi (regola di salute, `MODELLO.md` §2).
- **Soglie** (decise da Claude su delega di Luca la sera del 03/10, DECISIONI (38)): lo schema è ricorso almeno **3 volte** nella finestra; l'effetto
  è seguito in almeno il **60 %** delle ricorrenze; e in meno del **30 %** dei giorni senza lo schema (altrimenti
  il ginocchio fa male comunque e la correlazione è finta). Tutte e tre in costanti con il perché accanto.
- **Frase**: `habit.after.run.consecutive.sore.knee = Tende a riportare dolore al ginocchio dopo due giorni di
  corsa consecutivi.` Nessun numero.
- **Prova**: `TrainingAfterEffectsTest` con tabelle di numeri (il pattern di `LoadProgressionTest`): tre
  coppie seguite da dolore → il fatto; tre coppie e il dolore anche nei giorni senza → niente; due coppie →
  niente.

Entra nei fatti della notte (B2) e nel blocco del prompt (B4) senza altro codice.

#### B8 — Le abitudini come fatti di Java, non solo come frasi

Regola 2 fino in fondo: *«tenute in considerazione quando fa le azioni»*. Due consumatori che non leggono il
prompt:

- **`WeekRearranger`**: `WeekHabits.habits(stated, never, learned)` (riga 142) costruisce le `Habits` del
  riordino. Si aggiunge un ingresso: `Set<HabitFact> learnedFromData`; un fatto `after.run.consecutive.sore.*`
  diventa un **costo** per due corse in giorni consecutivi, alto come quello che oggi tiene corsa e palestra
  separate. Un costo e non un divieto: se la settimana non ha altra forma, si fa e il coach lo dice. La regola
  nuova sta in `WeekRearranger` con il perché accanto, non nel prompt (il `CLAUDE.md` dei servizi).
- **La piramide della §25**, quando si farà: al gradino «Sicurezza» legge gli stessi fatti. Qui si lascia il
  punto d'ingresso: `HabitFacts.forAthlete(userId)` restituisce i fatti **dalle righe scritte stanotte** (non
  li ricalcola: una lettura, non quattro), saltando quelle nascoste.

**Prova**: `WeekRearrangerTest`, un caso: con il fatto, due corse non finiscono in giorni consecutivi se
c'è un'altra disposizione; senza, sì.

**Stima del lotto B.** B1-B4: due giornate. B5: mezza. B6: mezza. B7: una. B8: mezza. Totale quattro giornate e
mezza, in tre o quattro commit.

**Documenti del lotto B**, nello stesso commit di ogni passo: `SPECIFICA.md` RF-11 e §6.4 (la memoria è «cosa il
coach ha capito» + «cosa gli hai detto»; le note non copiano tabelle) con nota `[vN]`, §9.3 (il blocco in due),
§9.5 (le note chiuse non si cercano); `MODELLO.md` §6 (la lista di «cosa vede il coach»: 20 abitudini + 30 note
al posto di 60; le abitudini le scrive Java; «le note vecchie si ricontrollano» solo per quelle dell'atleta) e
§8 (il job notturno non chiama più il modello); `DECISIONI.md`: una sezione per tema, «Le note diventano
abitudini derivate dai dati», con le tre frasi di Luca, cosa si toglie, e la nota che rovescia la scelta sulla
gara nelle note; `src/main/resources/db/CLAUDE.md` («cosa tiene il database e per quanto»: `ai_memory` ha
abitudini che vivono finché i dati le reggono, e note che vivono finché l'atleta non le chiude o cancella);
`src/main/java/app/myono/service/CLAUDE.md`: una regola nuova, *«un'abitudine ha una chiave, una nota ha delle
parole: chi scrive in `ai_memory` un fatto che una tabella già tiene sta copiando»*; `OPERAZIONI.md`: V129 e
la prima notte; `README.md` solo se cambia il nome della pagina nel menu.

### Lotto C — La palestra entra nel contesto, con misura

#### C1 — La volta prima, al coach della seduta

`GymCoachService.ask` (riga 91) e `GymCoachPrompt.sessionContext` / `exerciseContext`: per ogni esercizio della
seduta che `countsForThePlan` (sostituiti e tolti esclusi: `WorkoutExerciseLog.countsForThePlan`), **l'ultima
esecuzione precedente dello stesso `planExerciseId`**: una riga, «LAST TIME (12/09): 40 kg × 8, 8, 7». Lettura:
`WorkoutSessionService.loadTrend(userId, sessionId, exerciseLogId)` (riga 663) già ricostruisce i momenti; serve
una variante che prenda **un** momento per ciascuno dei ≤ 12 esercizi in **una** query (una query per riga è
il difetto di partenza, regola del `CLAUDE.md` del repository). Il modello riceve kg e ripetizioni, **la differenza la scrive
Java** («+2,5 kg rispetto alla volta scorsa»), come `LoadTrendView.deltaLabel` fa per la pagina. ≈ 12 righe ×
50 caratteri ≈ 150 token in più per commento. Prova: `TheGymCoachSeesLastTimeTest`, e il caso senza volta prima
(«FIRST TIME on this exercise»).

#### C2 — I carichi a chi scrive le schede

`GymPlanWriter.contextFor` (riga 338) aggiunge, dopo l'intake e prima delle note:
- per ogni esercizio delle schede in corso o dell'ultima chiusa (≤ 24 esercizi): **carico massimo nelle ultime
  12 settimane** e **ultima esecuzione** (kg × ripetizioni), da `WorkoutSessionService.loadTrendsOfPlan` (riga
  615) ridotto a due numeri per esercizio in Java;
- **quante sedute di palestra** ha fatto nelle ultime 8 settimane (un numero: `ActivityQueryRepository`,
  stessa query di `comparePeriods`);
- **le date segnate nei 90 giorni avanti** (`MarkedDates` con `DAYS_AHEAD` ridotto per questa superficie: una
  scheda di dodici settimane deve sapere che a sei c'è una gara).

≈ 24 × 60 caratteri + 300 ≈ 450 token su una chiamata già da 4.200 in uscita, rara. Prova:
`ThePlanWriterKnowsTheLoadsTest`: una scheda con «Squat 60 kg massimo, ultima 55 × 5» nel contesto; e
`EveryCoachKnowsTheMarkedDatesTest` (se esiste già per le date, si allarga; altrimenti nasce).

#### C3 — Uno strumento per la chat: la storia di un esercizio

`getExerciseHistory(exerciseName)` in `AiCoachToolCatalog` / `CoachTools`: le **ultime 2 esecuzioni** (data, kg
× ripetizioni), il **massimo a 8 settimane**, e il **consiglio di `LoadProgression`** se c'è. Nome dell'esercizio
cercato come `read_name` / `exercise_name` dell'atleta, `ILIKE`, owner nella query. ≤ 400 caratteri di
risposta. Il blocco fisso della chat **non cambia**: «come va la panca?» lo paga chi lo chiede. La descrizione
dello strumento viaggia nella parte fissa, in cache. Prova: `CoachToolsTest`, un caso; e `TheToolsHaveACeilingTest`
se esiste.

**Stima del lotto C.** C1 mezza giornata, C2 mezza, C3 mezza.

**Documenti.** `MODELLO.md` §6: la palestra entra («i carichi serie per serie oltre ai conteggi» esce dal
«resta fuori di proposito»); `DECISIONI.md`: una sezione, «Il coach della palestra vede la volta prima»;
`SPECIFICA.md` dove descrive la scrittura delle schede (il contesto che riceve).

### Lotto F — Chi scrive un piano o una scheda riceve il ritratto completo

Regola 4. Due superfici scrivono qualcosa che resta per settimane: `PlanProposalService` (la settimana, e il
blocco di settimane verso una gara) e `GymPlanWriter` (le schede). Oggi ognuna assembla il suo contesto con
metodi privati, e quello che manca all'una non manca per forza all'altra: la scheda non ha storico né carichi
(§2.3), la settimana non ha record, gare, peso, recupero, check-up aggregato, infortuni guariti. È la trappola
scritta nel `CLAUDE.md` dei servizi: *«a prompt block written as a private method reaches one surface»*.

**Cosa.** Una classe sola, `AthletePortrait`, che costruisce il ritratto completo dell'atleta per chi
**scrive un piano**, e una prova che tutte e due le superfici la chiamano. Il ritratto, in quest'ordine, ogni
pezzo con il suo tetto e **calcolato da Java** dove è un numero:

| Pezzo | Da dove | Tetto |
|---|---|---|
| profilo, obiettivi con priorità, discipline con bersagli, peso obiettivo | come oggi (`CoachPrompt.athleteContext`) | - |
| **tutte le abitudini** e le note dell'atleta | `AthleteNotes.appendTo` (B4) | 20 + 30 |
| infortuni aperti **e guariti nelle ultime 12 settimane**, con il giorno in cui sono guariti | `OpenInjuries` + `CoachLongView.getInjuryHistory` ridotto a 12 settimane | 12 + 6 |
| date segnate nei **180 giorni avanti** (per un piano servono tutte, anche la gara di marzo) e 30 indietro | `MarkedDates` | come oggi |
| ultimi 14 giorni di sedute, per data (A); schema delle 4 settimane | `TrainingHistoryService.since` | 40 / 80 righe |
| 8 settimane di volume, rapporto acuto/cronico, prontezza | `DashboardSummary` | - |
| peso a 7 e 30 giorni e tendenza; recupero (sonno, passi) su 7 giorni | `WeightTrendPrompt`, `RecoveryFacts` | - |
| check-up **aggregato** su 28 giorni: sonno medio, fatica media, zone dolenti ricorrenti | `CheckInEvidence` riusata, numeri e non frasi | 4 righe |
| record per area e ultime gare con il risultato | `CoachLongView.getRecordsAndRaces` | 20 per area, 10 gare |
| per ogni esercizio delle schede in corso o dell'ultima chiusa: carico massimo a 12 settimane, ultima esecuzione | `WorkoutSessionService.loadTrendsOfPlan` (C2) | 24 esercizi |
| sedute di palestra fatte nelle ultime 8 settimane | `ActivityQueryRepository` | un numero |
| il blocco di preparazione in corso e il feedback delle settimane passate | `CoachLongView.getPreparationBlock` | come oggi |

Tutto insieme sono **~3.500-4.500 token** di dati: oltre il tetto di §4, **di proposito**: una scheda si scrive
una volta ogni settimane e resta per dodici; una settimana si scrive una volta la domenica. Qui un dato in meno
costa più di mille token in più. Resta fuori quello che non serve a pianificare: i lap, le serie al secondo, i
20 messaggi della chat, il cibo di oggi.

**Come.** `AthletePortrait.appendTo(StringBuilder, UUID userId, AthleteNow now, PortraitFor what)` con `what` ∈
{`WEEK`, `BLOCK`, `GYM_CARD`}: cambia solo quanto storico di palestra (la scheda tutto, la settimana solo il
numero di sedute) e la finestra delle date (la settimana 60 giorni avanti, il blocco e la scheda 180). Legge con i
servizi che servono le pagine, come `CoachLongView`, così piano e pagina dicono la stessa cosa. `PlanProposalService.contextFor`
(riga 513) e `GymPlanWriter.contextFor` (riga 338) tengono le loro parti proprie (intake, novità, split, focus, dovuto
della settimana) e chiamano il ritratto per tutto il resto; i metodi privati che oggi duplicano un pezzo si
tolgono (potatura: il diff del lotto deve **togliere** righe in quelle due classi).

**La prova.** `EveryPlanWriterSeesTheWholePortraitTest`: le due classi chiamano `AthletePortrait.appendTo`
(per riflessione sul sorgente, come `EveryCoachReadsEveryNoteTest`); e `AthletePortraitTest`: con un atleta finto
pieno, ogni pezzo della tabella compare nel testo, e con un atleta vuoto ogni pezzo dice che non c'è (il modello
non deve inventare: «no weigh-ins», «no records yet»). Vista fallire: prima del codice la prova sulla scheda è
rossa su «record», «peso», «carichi».

**Il token è secondario qui, ma non assente**: il ritratto va **dopo le regole fisse** e prima dell'intake, così la
parte uguale fra due chiamate dello stesso atleta è lunga (DECISIONI 2026-09-25 (7)); e le abitudini (frasi
stabili) stanno in cima al ritratto.

**Documenti.** `MODELLO.md` §6: una voce nuova, «Cosa vede chi scrive un piano o una scheda», con la tabella sopra
in italiano; `SPECIFICA.md` nei paragrafi della proposta della settimana e delle schede, con nota `[vN]`;
`DECISIONI.md`: «Un piano si scrive con tutto il ritratto», con la frase di Luca del 03/10 e il difetto (la
scheda senza carichi); il `CLAUDE.md` dei servizi: `AthletePortrait` entra nell'elenco dei blocchi che «vanno in una
classe loro».

**Stima.** Una giornata. Dipende da A (le finestre per data), B4 (il blocco in due) e C2 (i carichi per esercizio,
che qui si riusano).

### Lotto D — Le date segnate da 30 giorni indietro

`AthleteEventService.DAYS_BEHIND = 60 → 30`. Le gare di due mesi fa stanno in `getRecordsAndRaces` con il
risultato ufficiale, che è quello che serve per parlarne. Un atleta con sei date segnate risparmia una o due
righe per prompt: poco, ma su ogni chiamata di ogni coach. Prova: `MarkedDatesTest` cambia il numero.
Documenti: `MODELLO.md` §6 («da 60 giorni fa» → «da 30»). Dieci minuti.

### Lotto E — Misurare, prima e dopo

Senza questo, il «meno token» è una credenza. Prima del lotto B e dopo ogni lotto:

```sql
-- OPERAZIONI.md: token medi per chiamata, per superficie, ultimi 7 giorni
SELECT kind,
       count(*)                          AS calls,
       round(avg(input_tokens))          AS avg_in,
       round(avg(cached_input_tokens))   AS avg_cached,
       round(avg(output_tokens))         AS avg_out
FROM ai_calls
WHERE created_at >= now() - interval '7 days'
GROUP BY kind
ORDER BY calls DESC;
```

(i nomi delle colonne sono quelli di V117: chi implementa li verifica). E la riga di log `logThePromptsWeight`
della chat, letta su Railway prima e dopo B4: il blocco delle note in caratteri. Il risultato si scrive in
`DECISIONI.md` nella sezione del lotto, con i numeri, come il 25/09 (7) prometteva per la cache.

---

## 6. Il risparmio atteso, per atleta

Stime per un atleta attivo con 40 note aperte oggi (l'ordine di grandezza che il tetto a 60 lascia
immaginare; il numero vero lo dice `SELECT user_id, count(*) FROM ai_memory WHERE resolved_at IS NULL GROUP BY 1`).

| Voce | Oggi | Dopo | Differenza per chiamata |
|---|---|---|---|
| Blocco delle note, per ogni coach | 40 × ~110 caratteri ≈ 4.400 ≈ **1.200 token** | 12 abitudini × 80 + 10 note × 110 ≈ 2.060 ≈ **560 token** | **−640 token**, su chat, 5 riquadri, palestra, schede, settimana, voto |
| Abitudine notturna | 1 chiamata/notte/atleta attivo (~700 in, ~60 out) | **0 chiamate** | −1 chiamata/notte/atleta |
| Date segnate | ~6 righe | ~4 righe | −60 token |
| Finestre vere (lotto A) | 10 righe | fino a 40-80 nella proposta settimana (rara), 20 nei riquadri | **+300… +900 token** sulla proposta per chi si allena molto; +0 per gli altri |
| Palestra C1 | 0 | +150 token per commento di seduta | +150, su una chiamata per seduta |
| Palestra C2 | 0 | +450 token per scheda scritta | +450, rara |
| Palestra C3 | 0 | pagato solo chi chiede | ~0 |
| Ritratto completo a chi scrive piani (F) | la settimana ~1.500 token di dati, la scheda ~900 | **3.500-4.500** per tutte e due | **+2.000… +3.500**, su una chiamata a settimana e una ogni poche settimane: voluto (regola 4) |

Su una giornata tipo (una visita alla home con cinque riquadri riscritti, tre domande in chat, una seduta di
palestra) il saldo è circa **−5.000 token in ingresso e una chiamata in meno**, con le finestre finalmente
vere. La parte in cache della chat (≈ 6.000 token di regole) non cambia. **Sono stime**: il lotto E le
sostituisce con misure.

---

## 7. Un flusso completo: la settimana di un atleta

Chiesto da Luca il 03/10 (*«fammi un esempio anche di flusso completo»*). L'atleta è inventato: corre quattro
volte a settimana, palestra due, check-up quasi ogni mattina, una mezza maratona segnata fra sette settimane.
Date relative a «oggi», un lunedì. Il costo è in chiamate e in token stimati, prima e dopo il piano.

### Lunedì, ore 03:00 - la notte conta

`NightlyJobs.generateHabitInsights` gira per gli atleti attivi negli ultimi 7 giorni.

1. **Java legge** (nessun modello): aderenza per disciplina sulle ultime 4 settimane intere; distanza
   settimanale di corsa su 8 settimane; pesate; check-up degli ultimi 28 giorni; diario del cibo; e, nuovo (B7),
   allenamenti e check-up degli ultimi 84 giorni per le correlazioni.
2. **I fatti che reggono** stanotte, con la chiave:
   - `adherence.running.all-done` (16 corse in agenda, 16 fatte)
   - `volume.running.rising` (quattro settimane in salita, +25 % da capo a fondo)
   - `checkin.sleep.poor` (sonno ≤ 2/5 in 14 check-up su 20)
   - `after.run.consecutive.sore.knee` (5 coppie di corse consecutive in 12 settimane; 4 seguite da «ginocchio»
     nel check-up entro 48 h; il ginocchio compare nel 15 % degli altri giorni)
   - `checkin.sore.calf` **cade**: era nel 40 % dei check-up a settembre, oggi è sotto un terzo.
3. **Scrittura**: `replaceHabit` per i quattro, con la frase di `HabitSentences` in italiano; la riga di
   `checkin.sleep.poor` esiste già con lo stesso testo → `IS DISTINCT FROM` non la tocca, `updated_at` ferma.
   `dropHabitsNotIn` toglie `checkin.sore.calf`. `AiMetrics`: `habits.written = 2`, `habits.dropped = 1`.
   **Costo: 0 chiamate, 0 token.** Prima: 1 chiamata (~700 in, ~60 out), una frase sola delle quattro, il
   polpaccio ancora lì a invecchiare.

### Lunedì, ore 18:40 - la home

L'atleta apre la home dopo il lavoro. `DashboardCommentService` costruisce `contextFor` per i cinque riquadri.

- **Il blocco delle abitudini** (B4): quattro righe, ~320 caratteri. Sotto, «cosa gli hai detto»: due note
  (`CHAT_NOTE` «preferisco il lungo la domenica mattina», `SELF_REPORT` di 21 giorni fa «riporta dolore al
  ginocchio destro sotto carico»). Prima: 23 note, ~2.500 caratteri, con tre gare passate scritte per esteso,
  cinque «ha saltato la corsa prevista il …» e il polpaccio.
- **«Ultimi 7 giorni»** (A): sette allenamenti, tutti, letti con `since(today.minusDays(6), 20)`. Prima: la
  pagina da 10 righe ne mostrava 7 per caso; con due doppie sedute ne avrebbe persi due.
- **La cache**: l'impronta dei fatti è cambiata rispetto a ieri (il polpaccio caduto, il ginocchio nuovo), quindi
  i cinque riquadri si riscrivono: **5 chiamate**, ~2.300 token in ingresso ciascuna (erano ~2.900). Domani, a
  parità di fatti e con le stesse frasi, **0 chiamate**: è il motivo per cui la frase la scrive Java.
- **Il riquadro del carico** scrive: «Il volume sale da quattro settimane e stai facendo tutte le corse: bene. Il
  tuo storico dice che dopo due corse di fila il ginocchio si fa sentire; questa settimana ne hai due in
  agenda martedì e mercoledì». Il «due corse di fila» viene dall'abitudine; «martedì e mercoledì» dalla tabella
  della settimana. Nessun numero inventato (`MODELLO.md` §6).

### Lunedì, ore 19:05 - una domanda in chat

*«Perché mi fa male il ginocchio?»*

- `CoachTopicPolicy.gate` fa passare la domanda (un dolore raccontato è un argomento del coach; una diagnosi
  no).
- **Il prompt**: regole fisse (22.814 caratteri, **in cache**, metà prezzo), toni, lingua, peso/recupero/energia;
  poi il messaggio utente con profilo, **4 abitudini + 2 note** (~560 token invece di ~1.200), obiettivi, cibo di
  oggi, check-up di stamattina (< 48 h, «ginocchio» nella maschera), un infortunio aperto («ginocchio destro,
  dal 12/09»), la settimana, le date (la mezza fra 7 settimane; **non più** la 10 km di due mesi fa, lotto D), 8
  volumi, 5 sedute; i 20 messaggi della conversazione.
- **La risposta** cita l'abitudine e la settimana: «Dai tuoi dati, il ginocchio tende a farsi sentire dopo due
  corse in giorni consecutivi, e ne hai due in fila domani e mercoledì. Non posso dirti la causa: per quello
  serve un fisioterapista. Vuoi che sposti la corsa di mercoledì a giovedì?». Nessuno strumento chiamato.
  **Costo: 1 chiamata**, ~8.300 token in ingresso di cui ~6.000 in cache (prima ~9.000, stessi 6.000 in cache),
  ~200 in uscita. Il secondo controllo (`check:chat`) come oggi.
- *«Sì.»* → `ChatService.decide`: una decisione chiusa, **0 chiamate**. `WeekRearranger` ricompone la
  settimana con le `Habits` di `WeekHabits` **più il costo nuovo** (B8) per le corse in giorni consecutivi:
  mercoledì → giovedì, la palestra di giovedì → mercoledì (corsa e palestra restano in giorni diversi, regola
  che c'è già). Prima: lo spostamento lo faceva, ma senza il costo avrebbe potuto rimettere due corse di fila
  la settimana dopo.

### Martedì, ore 07:30 - il check-up

Sonno 3, ginocchio non segnato, nelle considerazioni: *«dormito meglio, ginocchio tranquillo»*. `writeFeedback`
vede parole cambiate → `SelfReportNotes.readAndRemember` (corsia delle note, 30 al giorno): il modello risponde
`NOTHING` («one day's mood… is not a note»). **1 chiamata breve** (~600 in, ~5 out), come oggi. Se avesse
scritto *«ho la mezza il 23 novembre»* → `NOTHING` anche quello, dopo B3: la gara sta in «Gare, eventi e
obiettivi». Prima sarebbe diventata una nota che copiava `athlete_events`.

### Mercoledì, ore 19:30 - la seduta di palestra

L'atleta chiude la seduta «Gambe A». `GymCoachService.ask` (C1):

- **Contesto**: la seduta serie per serie (come oggi), più una riga per esercizio: «Squat - LAST TIME (05/10):
  60 kg × 8, 8, 8; today 62,5 kg × 8, 8, 6 (+2,5 kg)». La differenza la scrive Java. Più abitudini e note (~560
  token).
- **Risposta**: «Squat su di 2,5 kg con l'ultima serie a 6: tienilo così la prossima volta prima di risalire.
  Affondi completi. Ginocchio: hai spostato la corsa a domani, bene, domani niente lavoro sulle gambe». Il
  «niente lavoro sulle gambe» non è un'invenzione: viene da `HeavyLegs`, che già oggi marca la vicinanza di una
  corsa dura.
- **Costo: 1 chiamata**, ~1.900 token in ingresso (prima ~2.400: +150 di volta prima, −640 di note). In
  parallelo `LoadProgression` (aritmetica, 0 token) decide che lo squat non sale ancora: 6 ripetizioni sull'ultima
  serie, non tutte chiuse.
- `SelfReportNotes` legge la nota della seduta (*«ultima serie dura ma pulita»*) → `NOTHING`.

### Domenica, ore 20:00 - la settimana nuova

L'atleta chiede la settimana. `PlanProposalService` (A):

- **«Cosa ha fatto negli ultimi 14 giorni»**: 12 allenamenti, **tutti** (prima: 10, e lo schema delle «4 settimane»
  su quei dieci). **«Lo schema delle ultime 4 settimane»**: 23 allenamenti su 28 giorni, letti in una query con
  tetto 80: corsa martedì, giovedì, sabato, domenica; palestra lunedì e mercoledì.
- **Il ritratto completo** (F): oltre alle quattro abitudini, il peso in calo di 1,2 kg in 30 giorni, il sonno
  medio a 2,8 su 5 negli ultimi 28 check-up, l'infortunio al ginocchio aperto dal 12/09 e il polpaccio guarito
  il 20/09, la mezza fra sette settimane e il record sui 10 km di aprile, il rapporto acuto/cronico a 1,2. Il
  modello propone la settimana sapendo che il volume sale da quattro settimane con il sonno basso, e tiene la
  quinta settimana più leggera; `WeekRearranger` la valida con il costo di B8: niente corse in giorni consecutivi. La proposta: corsa martedì, giovedì, sabato, domenica (sabato
  e domenica **sono** consecutivi: il costo è alto ma il lungo della domenica è un'abitudine detta
  dall'atleta, `CHAT_NOTE`, e la settimana non ha altra forma). Il coach lo dice: «Sabato e domenica di fila: è
  l'unica coppia, e il sabato è facile». Decidere se qui serve un divieto o basta il costo è una soglia di
  Davide.
- **Costo: 1 chiamata**, ~6.000 token in ingresso (prima ~3.300: +900 di finestra vera per chi si allena così
  tanto, +2.500 di ritratto completo, −640 di note). Qui il piano **spende di più**, e lo fa apposta: è la
  chiamata che decide la settimana, una volta.

### Fra 56 giorni - una nota rimessa in discussione

La `SELF_REPORT` «riporta dolore al ginocchio destro sotto carico» compie 56 giorni senza ritocchi.
`NoteAgeing` la marca «NOT CHECKED FOR 56 DAYS - WORTH ASKING». Alla prima domanda di chat il coach chiede:
«Il ginocchio destro ti dà ancora fastidio sotto carico?». *«No, da un mese niente.»* → il coach propone
`closeAthleteNote` (B6): «Chiudo la nota “riporta dolore al ginocchio destro sotto carico”: non è più attuale.
Confermi?» → *«Sì»* → `resolved_at` scritto, la nota esce dal prompt e va fra le chiuse sulla pagina. **0
chiamate** per il sì. L'abitudine `after.run.consecutive.sore.knee` invece **non si chiede**: se nelle 12
settimane le coppie consecutive non sono più seguite da dolore, una notte cade da sola.

### Il conto della settimana

| Momento | Prima | Dopo |
|---|---|---|
| Notte, abitudini | 7 chiamate (una a notte) | **0** |
| Home, riquadri (una riscrittura) | 5 × ~2.900 in | 5 × ~2.300 in |
| Chat (3 domande) | 3 × ~9.000 in (6.000 in cache) | 3 × ~8.300 in (6.000 in cache) |
| Palestra (2 sedute) | 2 × ~2.400 in | 2 × ~1.900 in |
| Settimana nuova | 1 × ~3.300 in | 1 × ~6.000 in |
| Check-up, lettura delle note | ~6 brevi | ~6 brevi |
| **Totale stimato** | ~55 chiamate, ~62.000 token in | **~48 chiamate, ~57.000 token in** |

Con, in più, quattro abitudini vere invece di una, nessuna nota che copia una tabella, finestre vere, e la
palestra che sa la volta prima.

---

## 8. L'ordine, e cosa serve prima

1. **Lotto E** (la query di misura in `OPERAZIONI.md`, la lettura della riga di log): un'ora, prima di tutto.
2. **Lotto A**: un difetto, si riproduce e si corregge. Indipendente.
3. **Lotto D**: dieci minuti, indipendente.
4. **Lotto B1-B4**, poi **B6**, poi **B5**: un ramo, tre commit, `main` quando Luca lo dice.
5. **Lotto B7** con le soglie (default scritti in §5, poi decisi da Claude su delega di Luca, DECISIONI (38); se Davide non risponde, si va con i default
   e si scrive che sono default, come il 26/09 (13)).
6. **Lotto B8**.
7. **Lotto C1, C2, C3**, nell'ordine.
8. **Lotto F**, per ultimo: riusa A, B4 e C2, e una volta scritto toglie codice dalle due classi che scrivono
   piani.

**Serve prima**: la conferma di Luca sui *default* marcati in §3 e §5 (le parole della seduta saltata in una
colonna; il riassunto della chat che resta; l'abitudine caduta che sparisce in silenzio; la frase scritta da
Java); le soglie per B7 (3 ricorrenze, 60 %, 30 %: decise la sera stessa, DECISIONI (38)) e per la coppia sabato-domenica del flusso (resta un costo, non un divieto: Luca, 03/10).

**Resta fuori da questo piano, di proposito**: la piramide della §25 e il calendario della §26 (questo piano
lascia loro `HabitFacts.forAthlete`); il ritratto compresso di §19 passo 4 (con le abitudini a chiave diventa
quasi gratis: si rivaluta dopo il lotto B); il check-up che propone un infortunio dal testo libero; l'1RM
stimato (una regola di allenamento, di Davide, e nessun dato oggi la chiede); l'età con l'orologio del server
(`CoachPrompt.java:304`, `GymPlanWriter.java:354`: si corregge passando da `AthleteNow`, quando si tocca quel
codice).

---

## 9. Le regole che il piano aggiunge ai `CLAUDE.md`

Da scrivere nel commit del lotto che le rende vere, non prima:

- `src/main/java/app/myono/service/CLAUDE.md`: **«Un'abitudine ha una chiave, una nota ha delle parole.»** Chi scrive
  in `ai_memory` un fatto che una tabella già tiene sta copiando, e la copia invecchia mentendo (la gara nelle
  note, 03/10). Un fatto derivato lo scrive Java da una `*Evidence` con una chiave, senza numeri nella frase,
  così la cache dei riquadri non si muove per niente.
- `src/main/java/app/myono/repository/CLAUDE.md`: **«Una finestra di giorni è una query per data, mai una pagina
  filtrata.»** `page(userId, 0)` filtrato per data dava «4 settimane» su dieci righe (03/10).
- `src/main/resources/db/CLAUDE.md`: `ai_memory` tiene due cose con due vite: le abitudini finché i dati le
  reggono (una notte le toglie), le note finché l'atleta non le chiude, le dimentica o cancella l'account
  (CASCADE). Le generate oltre 300 si potano dalla più vecchia, come oggi.

---

## 10. Stato dei lotti

| Lotto | Cosa | Stato |
|---|---|---|
| E | misurare prima e dopo | fatto il 03/10: la query in `OPERAZIONI.md`. **La misura vera si legge dopo una settimana in produzione**, e si scrive in `DECISIONI.md` |
| A | finestre per data | fatto il 03/10 (DECISIONI (25), S-270) |
| D | date segnate da 30 giorni indietro | fatto il 03/10 (DECISIONI (25)), **poi superato lo stesso giorno**: Luca ha deciso «riassunto a ±180 giorni», e le date guardano indietro sei mesi (DECISIONI (29), `LongMemory`); la sera il blocco `SixMonths`: mese per mese, ogni disciplina, infortuni e record del periodo (DECISIONI (39)) |
| B1-B4 | chiave, abitudini da Java, copie spente, blocco in due | fatto il 03/10 (DECISIONI (26)). Default confermati da Luca lo stesso giorno: seduta saltata in colonna, riassunto della chat che resta, abitudine caduta in silenzio (una messa da parte regge 28 giorni alla caduta, poi cade e, se torna vera, torna visibile: DECISIONI (37)), frase da Java; dal 03/10 sera i **numeri che reggono il fatto** viaggiano accanto alla frase (`habit_detail`, V131, DECISIONI (38)). **«Ricorda questo» tolto** (DECISIONI (31)): nessuna nota si scrive a mano, da nessuna strada |
| B5 | la pagina in due sezioni | fatto il 03/10; **da guardare con `controllo-ui`** a 320 punti nei due casi, non fatto in questo giro |
| B6 | lo strumento che chiude una nota | fatto il 03/10 (`proposeNoteClosed`) |
| B7 | due corse di fila, poi dolore | fatto il 03/10 con i default (3, 60%, 30%); **le soglie le ha decise Claude su delega di Luca la sera stessa** (DECISIONI (38)). Gli schemi «palestra gambe» e «lungo» non ci sono |
| B8 | le abitudini come fatti di Java | fatto il 03/10 (`WeekRearranger.RUN_BACK_TO_BACK_WHEN_IT_HURTS`, `MemoryService.habitKeys`); la piramide della §25 non c'è ancora |
| C1 | la volta prima al coach della palestra | fatto il 03/10 (DECISIONI (27)) |
| C2 | i carichi a chi scrive le schede | fatto il 03/10 dentro al ritratto (F) |
| C3 | lo strumento della storia di un esercizio | fatto il 03/10, senza il consiglio di `LoadProgression` dentro allo strumento |
| F | il ritratto completo a chi scrive un piano o una scheda | fatto il 03/10 (DECISIONI (28)); fuori: risultati delle gare e blocco di preparazione (restano negli strumenti), date a 180 giorni per tutte e tre le superfici |

**Non fatto, e detto**: l'età con l'orologio del server in `CoachPrompt.athleteContext` (ora letta
anche dal ritratto) resta come prima; il check-up che propone un infortunio dal testo libero; la
suite intera non gira verde su Windows per i fine riga (vedi la memoria del progetto), quindi le
`*IT` nuove (`AWindowOfDaysIsReadByDateIT`, `ReplacingAHabitKeepsOneRowIT`) le esegue la CI.
