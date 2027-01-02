# I limiti: quanto può fare un atleta, e quanto l'applicazione intera

Due tabelle: le funzioni che chiamano il modello, con il limite di ciascuna, e i contatori che valgono per tutta
l'applicazione o per le azioni senza modello. **Si aggiorna nello stesso commit che cambia un limite**:
`TheLimitsPageIsCurrentTest` confronta ogni valore scritto qui con il codice, e va rossa anche quando nasce un limite
o una funzione del modello che qui non c'è.

Come si legge la colonna «Fonte»: `chiave = valore` è il valore in `application.properties`; `Classe.COSTANTE = valore`
è scritto nel codice. La colonna «Produzione» è quello che vale in produzione: lo stesso, o in grassetto quello che
`application-prod.properties` scrive al suo posto. Dal 23/10 (DA-FARE §44) i valori di produzione stanno in quel file e
non più su Railway, quindi ogni limite si cambia con un rilascio; la prova legge la colonna con Spring Boot e il profilo
`prod`, come la legge la produzione.

Verificata sul codice il 23/10/2026; la riga del pasto il 03/11/2026; i token prenotati, gli account illimitati, gli
allarmi, il fusibile e la sezione 3 il 14/11/2026; i tetti per piano e il mese il 22/11/2026 (lotto 4); le
due righe della chat vocale il 25/11/2026; dal 27/11/2026 ogni cifra di spesa è in dollari, come la fattura di OpenAI, e la
parte automatica della spesa ha il suo tetto; dal 28/11/2026 il limite dell'atleta è solo la spesa; il 01/12/2026 sera il
commento in testa che aspetta il check-up, il cibo solo a richiesta (`nutrition-asked`) e la sola chiusura della giornata dal
modello.

> **Dal 28/11 il limite di un atleta è solo la spesa in dollari del suo piano** (il mese, la settimana, il giorno con il
> riporto; DECISIONI 2026-11-28). I contatori per azione - le domande, le foto, i commenti della Home - e il tetto in token del
> giorno sono **spenti** (a zero nella tabella dei valori qui sotto), tranne il tetto in token dell'admin «Senza limiti».
> Dove questa pagina dice «domande: **25** al giorno», «foto: **15**», «commenti: **16**», «5 a settimana» o descrive i loro
> secchi, è la storia e il codice che resta riaccendibile: non ferma più nessuno. Restano i freni contro i picchi (al minuto,
> le foto all'ora, le chiamate contemporanee), il 25% della parte automatica, le riletture per le note e la corsia del servizio.

## 1. Le funzioni dell'atleta che usano il modello

Ogni chiamata è una riga del registro `ai_calls`, con il nome della sua funzione («Nel registro»). Il nome dice la
corsia: senza prefisso è una delle **domande**; `advice:`, `photo:`, `notes:`, `service:`, `embed:`, `check:` sono le
corsie separate. Per il Gratuito, che le domande le conta a settimana, **fra le 5 della settimana c'è solo `chat`**: le
altre righe senza prefisso («domande, come la chat» qui sotto) non hanno un numero suo nel Gratuito e si fermano al tetto in
dollari del piano (22/11, sotto).

| Funzione | Dove nell'app | Nel registro | Corsia e limite (i numeri del piano sono sotto) | Al minuto | Risposta al massimo (token) |
|---|---|---|---|---|---|
| Domanda al coach in chat | Chat, barra del microfono | `chat` | domande: **25** al giorno Pro e prova (15 fino al 24/11), **5 a settimana** Gratuito (i soli messaggi in chat) | 10 | `ChatService.MAX_REPLY_TOKENS = 3000` |
| Domanda in chat con foto, screenshot dell'orologio o dei grafici | Chat, «+» dei grafici dell'allenamento | `photo:chat` | foto: **15** invii al giorno Pro e prova, tutti di fila, **3 a settimana** Gratuito (dal 24/11; una foto non letta non conta) (fino a `ChatService.MAX_PHOTOS = 5` foto, `ChatService.MAX_WORKOUT_PHOTOS = 10` dai grafici) | 10 | come la chat |
| Domanda detta nella chat vocale (25/11, in prova: `VoiceChat`) | Chat, il bottone della chat vocale nella casella | `chat` | domande: **la stessa riga e lo stesso secchio** della domanda scritta, nessun contatore in più per il piano; in più `ChatController.VOICE_TURNS_PER_MINUTE = 4` turni a voce al minuto per atleta, contati prima che qualcosa si scriva o si paghi; le parole dette si rileggono per le note come quelle scritte (nelle 30 letture al giorno) | 10 | `ChatService.MAX_SPOKEN_REPLY_TOKENS = 600` (sopra la soglia da cui una chiamata ragiona; il telefono ne legge al più `ChatController.SPOKEN_CHARS = 900` caratteri) |
| Pasto scritto | Alimentazione, home | `meal-estimate` | domande, come la chat; stesse parole già stimate: gratis | 10 | `MealEstimateService.MAX_REPLY_TOKENS = 1000` (con gli alimenti uno per uno, al più `MealEstimate.MAX_ITEMS = 15`) |
| Pasto con foto | Alimentazione, home | `photo:meal-estimate` | foto, come in chat | 10 | come sopra |
| Scheda alimentare fotografata | Alimentazione → scheda | `photo:diet-scan` | foto, come in chat | 10 | `DietVisionService.MAX_REPLY_TOKENS = 6000` |
| Analisi o referto medico fotografati o in screenshot, anche insieme (fino a `MedicalPaperReader.MAX_PAGES = 6` foto): **una lettura sola dal 24/11**, che dice che cosa sono e manda i valori ad Analisi e il testo clinico a Referti (senza nome, codice fiscale e data di nascita); fino ad allora due letture, `photo:labs-scan` e `photo:reports-scan` | Corpo e nutrizione → Analisi, Referti, e «+ Integra referto» di una voce | `photo:paper-scan` | foto, come in chat; una lettura che non dà niente non conta | 10 | `MedicalPaperReader.MAX_REPLY_TOKENS = 6000` |
| Spiegazione di un referto in parole semplici (20/11, `MedicalReportService.explain`): una chiamata a ogni «Spiegamelo» premuto, scritta sul referto | Referti → pagina del referto | `report-explain` | domande, come la chat | 10 | `OneShotCoach.ROOM_TO_EXPLAIN = 1500` |
| Scheda di palestra fotografata | Allenamenti → nuova scheda | `photo:gym-scan` | foto, come in chat; dal 04/12 con il ragionamento alto (`app.ai.reasoning.cards`) | 10 | `ScheduleVisionService.MAX_REPLY_TOKENS = 5000` |
| Seduta a blocchi fotografata | Allenamenti → nuova seduta | `photo:blocks-scan` | foto, come in chat | 10 | come sopra |
| Schede progettate dal coach (dal 28/11 una strada sola: divisione, giorni, esercizi dal catalogo, serie, recuperi e il perché li decide il modello) | Nuova scheda, la chat, e «Nuovo piano» per le schede di palestra che mancano al piano (`GymBuilder.writeForAPlan`) | `gym-plan` | domande, come la chat; al più 4 chiamate per proposta con una scheda sola: una che la progetta (dal 05/12 sera tre: lo scheletro e le due metà in parallelo, `GymDesigner.inParts`, con l'interruttore `app.ai.cards.single-in-parts` per tornare a una; quindi al più 6, e «Rifai la proposta» resta una), fino a 2 piccole che sostituiscono gli esercizi rifiutati dai controlli (`GymDesigner.REPAIRS = 2`) e, dal 04/12, una piccola che aggiunge gli esercizi chiesti dall'atleta e mancanti (poi li mette Java); dal 05/12 con due o più schede la prima chiamata si divide in uno scheletro della settimana (`GymDesigner.MAX_SKELETON_TOKENS = 3500`; 2500 fino al 01/01, 1500 fino al 23/12: ora sceglie anche gli esercizi di ogni scheda e ragiona i bisogni) e al più 4 chiamate in parallelo, una per gruppo di schede (`GymDesigner.MOST_PARALLEL`, `GymDesigner.MAX_PART_TOKENS = 3000`), quindi al più 8 per proposta, 9 dal 01/01 quando il piano della settimana lascia fuori le gambe e si richiede (`GymDesigner.LEGS_LEFT_OUT`), e una in più dal 01/01 quando l'atleta ha scritto qualcosa, che rilegge le schede con le sue parole (`GymDesigner.answered`, tetto `GymDesigner.MAX_NEEDS_TOKENS = 2500`): al più 10 per proposta, quante ne passano in un minuto; dal 04/12 «Rifai la proposta» sotto la proposta («Vuoi aggiungere o modificare qualcosa? Scrivilo qua») è una proposta nuova, con le stesse chiamate e la stessa corsia; tutte con il ragionamento medio (`app.ai.reasoning.cards-design`, dal 05/12; alto dal 04/12, che riempiva il tetto e lasciava la scheda a metà), tranne lo scheletro di una scheda sola, basso dal 06/12 quando l'atleta non ha scritto niente (`app.ai.reasoning.cards-skeleton`; quello di più schede è tornato a medio il 23/12, perché sceglie gli esercizi); senza modello o budget nessuna scheda di ripiego: la pagina lo dice; dal 05/12 la proposta della creazione guidata gira sul server, una per atleta (un secondo tocco ritrova quella e non ne paga un'altra), al più 8 insieme e 40 in attesa per tutto il processo (`ImportExecutorConfig.GYM_PROPOSAL_WORKERS`, `GYM_PROPOSAL_BACKLOG`; oltre, «occupato»), e resta da prendere al più 15 minuti (`ProposalJobs.KEPT`); **dal 21/12 le regole sono il nucleo e il modulo della palestra** (`TrainingGuide.gym`, `CORE.md` e `MODULO-PALESTRA.md`, al posto di `GymRules.TEXT`): circa **10.000 token di regole per chiamata, 5.400 più di prima** (4.630; contati con il tokenizzatore `o200k_base`), cioè circa **0,05 centesimi di dollaro in più per chiamata**, un decimo quando il fornitore li serve dalla cache (è lo stesso testo per tutti, prima del catalogo); una proposta ne fa da 1 a 8, quindi da 0,05 a circa 0,4 centesimi in più; dal 21/12 (10) i tre metodi del modulo e la riga del metodo scelto da Java aggiungono circa 200 token | 10 | `GymDesigner.MAX_REPLY_TOKENS = 8000` (5000 fino al 05/12: con il ragionamento si riempiva), le sostituzioni e l'aggiunta `GymDesigner.MAX_REPAIR_TOKENS = 1000` (600 fino al 23/12, e 350 fino al 04/12, sotto i 400 che accendono il ragionamento) |
| Schede di corsa e trail scritte dal modello (12/12) | «Crea nuova scheda» della corsa e del trail, «Me la scrive Myono» | `run-plan` | domande, come la chat; una chiamata per scheda e al più una piccola correzione (`RunDesigner.REPAIRS = 1`) quando i controlli di Java rifiutano; ragionamento basso (`app.ai.reasoning.run-cards`); gira sul server come la palestra, una per atleta, sullo stesso esecutore, e resta da prendere al più 15 minuti (`ProposalJobs.KEPT`); **dal 21/12 con il nucleo e il modulo della corsa nel prompt** (`TrainingGuide.runCard`): circa **8.000 token in più a chiamata**, cioè circa 0,08 centesimi di dollaro, un decimo quando il fornitore li serve dalla cache | 10 | `RunDesigner.MAX_REPLY_TOKENS = 3000` |
| Schede di un altro sport scritte dal modello (12/12) | «Crea nuova scheda» → «Altro», «Me la scrive Myono» | `sport-card` | domande, come la chat; una chiamata per scheda e al più una correzione (`SportCardDesigner.REPAIRS = 1`) quando i controlli di Java, le regole o il secondo controllo rifiutano; ragionamento basso (`app.ai.reasoning.sport-cards`); gira sul server come la corsa, una per atleta, e resta da prendere al più 15 minuti (`ProposalJobs.KEPT`) | 10 | `SportCardDesigner.MAX_REPLY_TOKENS = 4000` |
| Lettura di «Ripianifica la settimana» (30/10) | Attività programmate | `week-request` | domande, come la chat; una per «Mostra l'anteprima», nessuna per l'anteprima e «Conferma» | 10 | `WeekRequestReader.MAX_REPLY_TOKENS = 390` (300 fino al 29/11: ora scrive anche il perché; sotto i 400 che accendono il ragionamento) |
| Lettura di «Cambia qualcosa: scrivilo o dillo», sotto la proposta di un piano (05/11 nel riquadro di «Nuovo piano», qui dal 28/12), e di «Come la vuoi?», prima della proposta (29/12) | «Nuovo piano» e la sua proposta | `plan-note` | domande, come la chat; una per ogni «Cambia», nessuna per creare un piano; senza modello o budget il piano resta com'è, e la pagina lo dice; **dal 20/12, per un piano con corsa o trail, il prompt porta la guida dell'allenamento** (`TrainingGuide`, `CORE.md` e `MODULO-CORSA.md`): circa **8.050 token in ingresso in più per chiamata** (8.584 contro 530, contati con il tokenizzatore `o200k_base`), cioè circa **0,08 centesimi di dollaro in più per ogni «Cambia»**, un decimo quando il fornitore la serve dalla cache (è lo stesso testo per tutti, in testa al prompt); un piano senza corsa e senza trail non la riceve | 10 | `PlanNoteReader.MAX_REPLY_TOKENS = 390` (300 fino al 28/12; con le chiavi di quello che cambia nel piano, sotto i 400 che accendono il ragionamento) |
| Rilettura del piano nuovo: il coach legge settimane, schede e atleta prima che la proposta si veda, e la corregge (28/12, `PlanReviewer`) | «Nuovo piano», prima della proposta | `plan-review` | domande, come la chat; **una per proposta**: a «Scrivi il mio piano», e di nuovo a ogni «Cambia» che cambia la richiesta, oltre alla lettura delle parole (`plan-note`) («Mettile lo stesso» e «Saltale» no: i giorni del coach restano); non per un piano verso una gara con i suoi blocchi, **tranne mezza e maratona con un dislivello o dei dettagli scritti** (29/12): lì una chiamata sola, che sceglie il giro delle corse dure, con la guida della corsa e senza settimane né schede (stima sotto 0,2 centesimi); ragionamento medio (`app.ai.reasoning.plan-review`), spento con `app.ai.plan-review=false`; non conta fra le 10 al minuto, perché chiude una proposta che ne ha appena fatte altre; senza modello o budget, o con una risposta che non si legge, il piano resta come lo scrive Java. In ingresso, per un piano con corsa e palestra scritte da Myono: **23.100 token** di guida, esercizi permessi e istruzioni (`TrainingGuide.review` 16.100, contati con il tokenizzatore `o200k_base`), più circa 5.000 fra atleta, settimane e schede; con la risposta e il ragionamento è una stima di **0,3-0,4 centesimi di dollaro per piano**, circa 0,2 quando il fornitore serve la guida dalla cache. Solo corsa: 8.800 più l'atleta e le settimane, circa 0,2 centesimi | non conta | `PlanReviewer.MAX_REPLY_TOKENS = 6000` (il ragionamento sta qui dentro: la risposta da sola è di poche decine di token) |
| Coach in palestra: il riepilogo a fine seduta (dal 02/11 non più un esercizio o un blocco, «Chiedi al coach» sotto la carta; dal 02/12 è anche quello che mostra «Valuta questo allenamento» in Home per una palestra fatta nell'app, senza una seconda chiamata) | Tracker, Home | `gym-summary` | domande, come la chat | 10 | `OneShotCoach.ROOM_TO_EXPLAIN = 1500` |
| Nota corretta a mano, o riscritta dalla chat con il sì dell'atleta (04/11, `proposeNoteRewrite`) | Note, chat | `embed:edit` (fino al 25/12 `note`) | `AiBudgetGuard.EDITED_NOTES_PER_DAY = 30`: 12 di fila, poi una ogni 48 minuti. Dal 25/12 fuori dalle domande, dalla spesa del piano e dalle chiamate di tutta l'applicazione: si corregge anche con il coach a riposo | 10 | — (un embedding) |
| Commenti dei riquadri della home | Home | `advice:box-…`; dal 01/12 quelli chiesti dall'atleta `advice:asked-box-…` («Valuta questo allenamento», il consiglio in testa dopo un turno di chat), nella sua spesa e non nella parte automatica | commenti: **16** al giorno da Pro in su; **il commento in testa** (`advice:box-load`) **prima del check-up di oggi, prima delle 13 e senza un allenamento non si scrive** - al suo posto l'invito di Java - e **prima delle 13 e del primo allenamento del giorno al più `DashboardCommentService.MORNING_HEADLINE_WRITES = 2` volte**; poi nei suoi momenti (`loadDue`: le 13 e le 20 se un fatto si è mosso, un allenamento, un check-up rifatto, la chat; DECISIONI 2026-12-01 (14) e (23)); il riquadro dell'ultimo allenamento solo dal suo bottone, al più 6 scritture (`DashboardBox.ASKABLE_WRITES_PER_DAY`); **il riquadro del cibo mai da solo dal 01/12** (sotto, `nutrition-asked`); **il Gratuito nessuno** (dal 22/11, `PlanFeatures`: la Home non li chiede e il servizio non chiama il modello, la carta «Oggi» ha la nota di Java); e dal 27/11 la parte automatica, il 25% della spesa del giorno (sotto) | nessuno | `OneShotCoach.ROOM_TO_EXPLAIN = 1500` |
| Il parere sul cibo chiesto con «Come sto andando oggi?» (dal 01/12 la sola strada che lo scrive: fino ad allora si scriveva anche da solo al primo giro dopo le 04:00, `advice:box-nutrition`) | Home, Alimentazione | `nutrition-asked` | domande, come la chat: la spesa del piano dell'atleta, **non la parte automatica** (Davide: *«va conteggiato sul suo budget, non su quello automatico»*); al più 6 tocchi al giorno (`DashboardBox.ASKABLE_WRITES_PER_DAY`, sotto); il Gratuito no | 10 | come i commenti |
| Perché del controllo del mattino (29/10, fase C della settimana adattiva) | Home, carta «Controllo del mattino» | `advice:week-adaptation` | commenti: nei 16; al più una al giorno per atleta, solo con una proposta (`MorningCheck.card`); nel Gratuito la carta non c'è (dal 22/11) | nessuno | come sopra |
| Rilettura di quello che scrivi per ricavarne note | Chat, check-up (le frasi di «Come stai oggi?», dal 03/11; solo le parole nuove), note di allenamento | `notes:self-report` | letture: **30**; al tetto salta la nota, mai la risposta | nessuno | — |
| Unione delle note di giorno | Note | `notes:note-merge` | letture: nelle 30 | nessuno | — |
| Divisione di una nota che parla di più cose, una per argomento (09/11): due parti del corpo, o una parte del corpo e un testo lungo; e dal 27/11 una nota aperta che nomina un dolore appena detto passato insieme ad altre zone | Note | `notes:note-split` | letture: nelle 30 | nessuno | — |
| Note dai moduli (data segnata, seduta saltata) | Calendario, sedute | `embed:form` | `AiBudgetGuard.FORM_NOTES_PER_DAY = 30` | nessuno | — (un embedding) |
| Lettura del nome di uno sport «Altro» (14/11, `SportNameReader`): cosa carica il motocross, in un vocabolario chiuso | Nessuna: in sottofondo, quando si salva una seduta «Altro» con un nome mai letto, quando lo si sceglie in «Nuovo piano» (01/01) o un conto lo cerca | `service:sport-name` | servizio: nei 12, e al più `SportNameReader.READS_PER_DAY = 3` al giorno per atleta, contate dal registro; **una volta per atleta e per nome** (anche quando la risposta non serve: il nome resta «non letto»), e dopo un errore del fornitore si riprova al più ogni trenta minuti | nessuno | `SportNameReader.MAX_REPLY_TOKENS = 400` (la soglia da cui la chiamata ragiona) |
| Lettura di ogni quanti giorni chiedere «com'è adesso?» un infortunio (16/11, `InjuryCadenceReader`): dal nome e dalla nota, un intero da 2 a 30; dal 30/11 anche che cos'è, e dal 23/12 dove sta sul corpo, per la sagoma (elenchi chiusi) | Nessuna: in sottofondo, quando il giro dei messaggi del coach, il salvataggio di un infortunio o la sagoma della Home di Vetro (23/12) trovano un infortunio aperto senza una lettura sul nome e sulla nota di adesso | `service:injury-cadence` | servizio: nei 12, e al più `InjuryCadenceReader.READS_PER_DAY = 3` al giorno per atleta, contate dal registro; **una volta per infortunio** (anche quando la risposta non serve: resta «letto, senza numero», e si chiede ogni sette giorni), di nuovo solo se cambiano il nome o la nota (e una volta ancora per quelli letti prima del 23/12, che non hanno il posto); dopo un errore del fornitore si riprova al più ogni trenta minuti | nessuno | `InjuryCadenceReader.MAX_REPLY_TOKENS = 400` (la soglia da cui la chiamata ragiona) |
| Domanda su una nota da ricontrollare (09/11, `NoteFollowUp`): una riga scritta dal modello, una al giorno al più; dal 01/12 un messaggio suo, subito dopo il buongiorno di Java (fino ad allora dentro al buongiorno del modello) | Chat | `service:note-follow-up` | servizio: nei 12; nella parte automatica | nessuno | come i commenti |
| Chiusura della giornata in chat (09/11, `DayBookends`): com'è andata oggi, come sta l'atleta, cosa arriva domani, due o tre consigli e gli avvisi (regole riscritte il 01/12). **Dal 01/12 è il solo messaggio della giornata scritto dal modello**: il buongiorno lo scrive Java (`CoachNudges.goodMorning`, nessuna chiamata), e la risposta al check-up (`service:day-checkup`) e il sonno arrivato dopo il buongiorno (`service:day-sleep`) non ci sono più; `service:day-open` è la storia fino al 01/12 | Chat, dalle 20, solo per chi è attivo negli ultimi 7 giorni | `service:day-close` | servizio: nei `AiBudgetGuard.SERVICE_CALLS_PER_DAY = 12`; al più una riuscita al giorno (`coach_nudges`), e un tentativo non riuscito si riprova al giro dopo (ogni `app.day-bookends.every`, 5 minuti) - un testo fermato dalle regole delle sedute (un annullamento; alleggerire non si ferma dall'08/12) subito, con il perché (dal 07/12, `DayBookends.refused`) -, al più `DayBookends.ATTEMPTS_PER_DAY = 2` chiamate al giorno, contate dal registro (dal 14/11); nel Gratuito nessuna (dal 22/11, `PlanFeatures`); e dal 27/11 nella parte automatica, con i commenti (sotto) | nessuno | come i commenti, `OneShotCoach.ROOM_TO_EXPLAIN = 1500` |
| Lavori notturni: riassunto della chat, carichi degli esercizi (dal 10/12 solo al salvataggio di una scheda, per i nomi che Java non sa leggere), unione delle note (il riordino delle note già superate, dal 08/11, è tolto l'08/12) | Nessuna, di notte | `service:chat-compaction`, `service:exercise-load`, `service:note-merge`, `service:note-split` (dal 09/11, la divisione delle note miste), `service:notes-to-you` (dal 15/12, una volta per atleta: le note aperte scritte prima al «lui» riscritte al tu, `NotesSpeakToYou`, una chiamata con tutte, ogni mezz'ora venti atleti finché non resta nessuno) | servizio: `AiBudgetGuard.SERVICE_CALLS_PER_DAY = 12`; **l'unione e la divisione delle note, e dal 15/12 la riscrittura al tu** (`AiBudgetGuard.NIGHT_SERVICE`) si fermano prima, lasciando al giorno `AiBudgetGuard.SERVICE_KEPT_FOR_THE_DAY = 6` chiamate (dal 08/12: il riordino, una chiamata per nota, riempiva la corsia e la chiusura delle 20 del giorno dopo era rifiutata; rifiuto `service_night_cap`) | nessuno | `ExerciseReader.MAX_REPLY_TOKENS = 3000` (dal 04/11 la lettura dice anche le zone, V200) |
| Ricerca e scrittura delle note (embedding) | Chat, coach | `embed:recall`, `embed:write` | senza tetto: circa 1/500 di una domanda; la riga c'è, i token no, e nessun tetto in token li conta | nessuno | — |
| Seconda lettura e riscrittura delle risposte | Ogni risposta scritta per l'atleta | `check:…` | senza tetto: segue la risposta che controlla; una risposta fermata si riscrive al più `SafeRewrite.ATTEMPTS = 2` volte, la seconda solo se la prima non passa (dal 01/12, Luca: *«non devono mai venire bloccati e basta ma ragionati e riproposti»*; dal 30/11 era una), quindi fino a tre chiamate grandi per una risposta (la risposta e le riscritture, `check:… rewrite`, ognuna da 3.000 token più il ragionamento), e un secondo controllo dopo ognuna. Dal 15/11 al 01/12 anche una lettura del dolore (`DIAGNOSIS`) costava una riscrittura e un controllo; dal 01/12 sera il controllo non la cerca più, e sui commenti della Home parte solo con parole di cibo, farmaci, creme o medici (`CoachTopicPolicy.needsASecondLook`). Cosa guardare e quando conviene il quinto verdetto: `OPERAZIONI.md` §8 | nessuno | `SecondCheck.ROOM_FOR_A_VERDICT = 32` |

I valori delle corsie, per piano (dal 22/11, lotto 4 di DA-FARE §97; DECISIONI 2026-11-21 (8) e 2026-11-22 (10)). Il
piano è quello in vigore (`AthletePlans`): la **prova di 14 giorni** ha i numeri del Pro e il tetto in dollari del Pro per i
suoi giorni (`PlanCaps.trialDollars`: 2,81 $ × 14 / 30 = 1,31 $). Dal 24/11 i piani sono due, Gratuito e Pro (Luca, 23/11,
«Premium va via»; DA-FARE §107, DECISIONI 2026-11-24 (6));
l'admin **«Senza limiti»** non ha né le corsie né il mese, solo il suo tetto in token.

| Corsia | Fonte | Produzione |
|---|---|---|
| Tetto di spesa al mese, Gratuito (dalla fine della prova, o dall'iscrizione) | `app.ai.month-usd.free = 0.34` | 0,34 $ |
| Tetto di spesa al mese, Pro (dal giorno in cui è assegnato, `plan_since`) | `app.ai.month-usd.pro = 2.81` | 2,81 $ |
| Parte della spesa del giorno che l'app fa da sola, ogni piano (dal 27/11; del giorno dal 01/12, prima della settimana): commenti della Home, messaggi della giornata, domanda su una nota | `AiBudgetGuard.UNPROMPTED_SHARE_PERCENT = 25` | 25% |
| Domande alla settimana, Gratuito: i soli messaggi in chat (spento dal 28/11: zero) | `app.ai.free.weekly-question-cap = 0` | 0 |
| Domande al giorno, Pro (la prova come il Pro; spento dal 28/11) | `app.ai.pro.daily-user-call-cap = 0` | 0 |
| Foto alla settimana, Gratuito (spento dal 28/11) | `app.ai.free.weekly-photo-cap = 0` | 0 |
| Foto al giorno, Pro (spento dal 28/11) | `app.ai.pro.daily-photo-cap = 0` | 0 |
| Commenti della home al giorno, Gratuito e Pro (spenti dal 28/11: li tiene il 25% della parte automatica) | `app.ai.free.daily-box-advice-cap = 0`, `app.ai.pro.daily-box-advice-cap = 0` | 0 / 0 |
| Riletture per le note al giorno, ogni piano | `app.ai.daily-note-read-cap = 30` | 30 |
| Token al giorno, per atleta, tutte le corsie insieme: Gratuito, Pro (spento dal 28/11: zero) | `app.ai.free.daily-athlete-token-cap = 0`, `app.ai.pro.daily-athlete-token-cap = 0` | 0 / 0 |
| Token al giorno di un admin «Senza limiti» (`ADMIN_ACCOUNTS`): la base, per il multiplo sotto | `app.ai.daily-athlete-token-cap = 500000` | 500.000 |
| Token al giorno di un admin, in volte la base | `AiBudgetGuard.UNLIMITED_TOKEN_MULTIPLE = 4` | 4 (2.000.000 al giorno) |
| Tocchi al giorno di «Come sto andando oggi?», il solo che scrive il parere sul cibo dal 01/12 | `DashboardBox.ASKABLE_WRITES_PER_DAY = 6` | 6 |
| Chiamate al minuto, per atleta | `app.ratelimit.ai-per-minute = 10` | 10 |
| Chiamate contemporanee, per atleta | `AiBudgetGuard.SLOTS_PER_ATHLETE = 8` | 8 |
| Giri di strumenti per una risposta della chat | `app.ai.max-tool-rounds = 5` | 5 |

- **Il mese in dollari è il livello più alto** (`MonthlySpend`, `RenewalMonth`): in dollari dai token del registro con i prezzi di
  `AiSpendMeter`, gli stessi della fattura di OpenAI (dal 27/11, Davide: *«mostra le cifre di costo in dollari ovunque, tara
  limite mensile di conseguenza»*: fino ad allora in euro a un cambio fisso, 2,50 € e 0,30 €, che sono questi due tetti), su tutte le chiamate dell'atleta, anche quelle che l'app fa da sola per lui (i commenti, il lavoro della
  notte), e ferma ogni corsia che si prenota prima del tetto in token. **Il mese** va dal giorno di partenza allo stesso
  giorno del mese dopo, sui giorni del calendario, nel fuso di Roma per tutti; un giorno che il mese non ha diventa
  l'ultimo del mese, come Stripe (chi parte il 31 gennaio rinnova il 28 febbraio e torna al 31 a marzo). **Le settimane**:
  le prime tre di 7 giorni, la quarta fino al rinnovo (7-10); la prova è un mese di due settimane. Ognuna ha la sua parte
  uguale del tetto (un quarto; metà nella prova), e **il giorno i di una settimana di L giorni si ferma quando la settimana
  ha speso parte × i / L**: quello che lunedì non usa resta a martedì, e l'ultimo giorno ha la settimana intera; quello che
  la settimana non usa non passa alla dopo. Il Pro, a 2,81 $, ha 0,70 $ a settimana e 10 centesimi il primo giorno.
  Quello che si spende prima che il piano parta non conta (la prova non pesa sui 0,34 $ del Gratuito). **E niente di prima
  della mezzanotte di Roma fra il 01/12 e il 02/12/2026 conta**, per nessuno (`RenewalMonth.LIMITS_COUNT_FROM`; DECISIONI 2026-12-01 (13)): il mese,
  la settimana, oggi e la parte automatica ripartono da lì, senza spostare il giorno del rinnovo; finito il mese in corso di
  ognuno non decide più niente. **Una chiamata in
  volo** pesa la stima della sua corsia (sotto) al prezzo dell'uscita, il più alto - **un commento della Home** dal 28/11
  quello che costa di solito, 4.500 token in uscita e 5.500 in entrata (0,28 centesimi invece di 0,75;
  `AiBudgetGuard.ADVICE_ESTIMATE_OUTPUT`), e un riquadro fermato dal tetto chiede di nuovo una volta, dopo venti secondi; una riga senza modello, o con un modello
  che la tabella non ha, al prezzo del modello della chat. **Il modello della chat ha un prezzo, o l'applicazione non
  parte** (dal 22/11, `AiSpendMeter.requirePrice`): con un modello senza prezzo le sue chiamate valevano zero, e i tetti in
  dollari si spegnevano in silenzio; e il prezzo di un modello vale per il suo nome e per le sue versioni datate
  («gpt-6-luna-2026-10-05»), non per un altro nome che comincia uguale («gpt-6-luna-pro»). **Il mese del Gratuito** parte
  dal più tardi fra il giorno in cui il piano è stato scritto (`plan_since`), la fine della prova e l'iscrizione: passare a
  Gratuito lo fa ripartire, e gli account di prima dei piani lo cominciano il giorno del deploy di V245. Il registro tiene 90 giorni, e il mese ci sta.
- **La parte automatica** (dal 27/11, `AiBudgetGuard.isUnprompted`; DECISIONI 2026-11-27 (9)): tutta la corsia dei commenti
  (`advice:`: i riquadri della Home, il perché del controllo del mattino (l'efficacia di un allenamento fino al 02/12); dal 01/12 non il
  bottone del cibo, che è `nutrition-asked`, una domanda), i messaggi della giornata in chat (`service:day-`, dal 01/12 la
  sola chiusura) e la domanda su una nota (`service:note-follow-up`) si
  fermano anche al **25% della parte di un giorno della settimana** (parte / L, uguale per ogni giorno:
  `MonthlySpend.unpromptedDayMax`; il Pro a 2,81 $ ha 2,5 centesimi al giorno), contato sulla sola spesa automatica di oggi:
  a mezzanotte riparte da zero e niente passa al giorno dopo (dal 01/12, DECISIONI 2026-12-01 (13); fino ad allora era il
  25% della settimana con un giorno di vantaggio, e finita la settimana i commenti restavano fermi per giorni). Oltre, ogni riquadro della Home tiene l'ultimo commento e dice «I commenti della Home tornano domani: in chat il coach risponde», con il collegamento alla chat (dal 28/11; «Il coach torna …» e il riquadro vuoto restano per la chat ferma, e se è ferma anche la spesa del piano vale il giorno più lontano), e i
  messaggi della giornata del modello non si scrivono (il buongiorno è di Java e arriva lo stesso); le domande in chat e le foto dell'atleta
  restano, con la spesa intera. Nel registro il rifiuto è `unprompted_spend_day_reached`.
  I secondi controlli di quelle risposte (`check:`) non contano nella parte. Il resto del
  servizio (riassunto della chat, lettura degli esercizi, note unite o divise, nomi degli sport, tempi degli infortuni) non
  conta. Perché: nella settimana fino al 27/11 i commenti erano metà della spesa dell'AI, 0,77 $ su 1,50 $.
- **La barra di consumo** (dal 28/11, DECISIONI 2026-11-28): nel menu di tutti tranne «Senza limiti», la spesa della
  settimana sulla sua parte del tetto al mese, e sotto quando si ripristina (fra ore e minuti se è finita la parte di oggi, il
  giorno se è finita la settimana o il mese, o se in un giorno si è spesa la parte di più giorni: `MonthlySpend.firstDayWithRoom`);
  si rilegge quando il menu si apre (`GET /ai/usage`). Nella pagina «Utenti» sotto
  ogni atleta una barra per oggi, la settimana e il mese del suo piano, con le date, i dollari sul massimo (oggi con il riporto
  della settimana) e sotto i token su quanti (i dollari al prezzo medio, «≈») e le aperture; in cima la piega «Come funzionano
  i limiti», con i numeri presi dalla configurazione. Prende il posto di «Uso adesso» degli admin. **E dal 30/11 la riga
  «Automatica»**, dal 01/12 di oggi: la spesa di oggi nelle tre corsie automatiche sul massimo del giorno che il guardiano usa
  davvero (`MonthlySpend.unpromptedDayMax`, una regola sola per tutti e due), con la data di oggi; piena, i commenti della Home
  sono fermi fino a domani.
- **Che cosa vede l'atleta** (dal 22/11, lotto 5; DECISIONI 2026-11-21 (8), regole 5 e 8). **Al limite**: in chat un fumetto
  di Myono, non salvato, con che cosa si è fermato e il giorno vero in cui torna («Hai finito le domande di questa
  settimana: tornano lunedì 24.», «…torna il 10 dicembre.»; `PlanLimit`, `ai.plan.limit.*`) e «Vedi i piani», che porta a
  `/abbonamento` (non al Pro, che dal 24/11 non ha un piano sopra); il bottone delle foto spento quando le foto del piano sono
  finite (le 15 del giorno, le 3 della settimana) o l'AI è ferma (la spesa, i token del giorno), con la stessa frase sotto sulle pagine fuori dalla chat; sulla
  Home i riquadri sono il testo di base del Gratuito (sulla carta Oggi la nota di Java, senza «Myono dice») e dicono in grigio
  quando il coach torna, senza «Riprova» e senza il consiglio di prima (dal 28/11 solo con la chat ferma: finiti i soli commenti il consiglio di prima resta, con la riga dei commenti della Home). Le letture di foto e di
  testo fuori dalla chat, se arrivano al server lo stesso, dicono il motivo senza il giorno (`ai.plan.dayReached` e
  sorelle). **Prima del limite**: all'80% della spesa della settimana una riga nella casella della chat, «Quasi finita l'AI
  della settimana: si rinnova lunedì 24.», fino al 28/11 mai una barra o una percentuale; dal 28/11 c'è la barra sopra.
  I limiti li legge `AiLimits`, una lettura per pagina, per la barra, la chat e le pagine con le foto.
- **Il costo in query**: la spesa di oggi si conta dalle chiamate delle ultime ventiquattro ore che i secchi leggono già
  (`AiCallRepository.momentsFor`, con il modello, la cache e l'uscita); quella di prima di oggi da una query sola per
  atleta (`AiCallRepository.spentInTheMonthBefore`), tenuta in memoria fino a mezzanotte (al più `MonthlySpend.REMEMBERED =
  10_000` atleti, sei ore). Una chiamata al modello non costa una query in più; la prima del giorno di un atleta ne costa
  una.
- **(Spento dal 28/11) Il Gratuito conta a settimana, non al giorno**: le 5 domande e le 3 foto sono quelle della settimana del suo mese (le foto
  erano 3 al mese fino al 24/11), contate dal registro come le righe `chat` e le righe `photo:` (una domanda fallita conta,
  come nei secchi). **Una domanda è un messaggio in chat, e solo quello** (Luca, 22/11, alla domanda «cosa contiamo come
  domanda?»: *«Solo i messaggi in chat»*; `AiBudgetGuard.CHAT_FEATURE`): un pasto scritto, una nota, una scheda o un piano
  scritti dal coach, e le altre righe senza corsia della colonna «Corsia» sopra, non tolgono niente alle 5 e si fermano solo
  al tetto in dollari del piano e ai loro contatori (il tetto in token del giorno, il minuto). Un messaggio con una foto è una
  delle 3 foto.
- **(Il conto delle foto è spento dal 28/11) Le foto, dal 24/11** (Luca, 23/11; DA-FARE §107, punti 4, 5 e 6), contate da `MonthlySpend` e non da un secchio: **le 15 del
  Pro sono del giorno** (di Roma, come la spesa) e le 3 del Gratuito della settimana, e si usano anche tutte di fila: il
  secchio del Pro ne dava 2 di fila e poi una ogni 8 ore, e non bastava per i pasti di una giornata. **Ripartono piene al
  cambio di piano**: il giorno e la settimana si contano dal più tardi fra il loro inizio e la partenza del piano
  (`plan_since`), come la spesa, quindi le foto usate da Gratuito non tolgono niente al Pro appena assegnato. **Una foto che il
  modello non ha letto non conta**: la sua riga passa dalla corsia `photo:` alla `unread:` (`AiBudgetGuard.photoUnread`,
  chiamata dalla superficie che ha prenotato la foto quando la lettura non dà niente), e la foto torna disponibile; i suoi
  token restano nella spesa in dollari, nel tetto in token e nel fusibile. Si smette di contarla come foto, non come costo. Vale
  anche per una lettura riuscita di cui non si tiene niente (un referto a «+ Integra referto», una parte senza il consenso
  della sua sezione: `MedicalPaperReader.giveBack`). Fino alla correzione del 22/11 le 5 contavano ogni riga senza corsia: cinque pasti scritti finivano la
  settimana del coach.
- **(I secchi delle domande e dei commenti sono spenti dal 28/11; restano le riletture e le note dai moduli) «Al giorno» è un secchio, non una finestra** (dal 04/11, Luca: *«Applica secchio a tutto»*; `AllowanceBucket`): ogni
  corsia dell'atleta - domande, commenti, riletture, note dai moduli, token; le foto no, dal 24/11 (sopra) - tiene di fila i
  tre ottavi del suo numero al giorno e ne restituisce uno ogni giorno diviso quel numero, contati dal registro delle ultime
  24 ore. Le domande del Pro (25) sono 10 di fila e una ogni 58 minuti; i commenti 6 e uno ogni 90 minuti; riletture e note dai
  moduli 12 e una ogni 48 minuti; i token del Gratuito 112.500 e 208 al minuto, del Pro 937.500 e 1.736. Un numero al giorno a
  zero (le domande e le foto del Gratuito) non è un secchio: la corsia la conta la settimana. In una giornata sveglia fa
  quanto il numero, e chi finisce una corsia aspetta al più un'unità, non l'indomani. Fino al 04/11 era una finestra dalla prima chiamata alla
  mezzanotte, mai meno di 20 ore: resta solo per il lavoro notturno (`AthleteClock.allowanceWindowStart`).
- **I commenti della home aspettano cinque minuti dall'ultimo tocco** (04/11, `AthleteTouches.QUIET`): un consiglio di oggi
  non si riscrive mentre l'atleta cambia cose, e al tetto resta l'ultimo, con la riga grigia del tetto. Il commento
  sull'ultima sessione non si riscrive per le ore dell'atleta. Il check-up non fa aspettare: dopo, il consiglio in testa si
  riscrive subito, una volta per check-up (`AthleteTouches.settled`, 2026-11-04 (11)).
- **«Al minuto»** è un contatore solo per tutte le funzioni che l'atleta chiede in quel momento; i commenti della home
  no, perché la home ne apre cinque insieme.
- **Gli admin «Senza limiti»** (`ADMIN_ACCOUNTS`, dal 22/11 al posto di `AI_UNLIMITED_ACCOUNTS`, `AdminAccounts`; e dal 22/11
  solo finché non scelgono di vivere un piano, `users.admin_lives_plan`: allora hanno i tetti di quel piano) sono esenti dalle corsie per atleta (domande, commenti, foto, letture, note dai moduli,
  servizio) e dal mese del piano, non dal limite al minuto né da quelli dell'applicazione intera, e dal 14/11 nemmeno dal
  tetto in token: il suo è quattro volte la base di 500.000, 2.000.000 al giorno (750.000 di fila). Fino ad allora lo saltava, e un account
  illimitato poteva spendere da solo il fusibile di tutti.
- **Spento per il Gratuito, il Pro e la prova dal 28/11** (DECISIONI 2026-11-28): i soldi li protegge già la settimana in
  dollari, e i tre settimi facevano solo perdere a chi la usava tutta in un giorno quello che aveva messo da parte (un Pro fermo a
  circa 0,30 $ con 0,70 $ della sua settimana). Resta per l'admin «Senza limiti», l'unico limite che ha. Quello che segue è la
  storia del tetto, e la regola del conto (la cache a un decimo) che vale ancora per l'admin.
- **Il tetto in token dell'atleta** (dal 23/10, S-251; per piano dal 22/11, tre settimi della settimana del tetto al mese al
  prezzo medio di 0,119 $ per milione) sta sopra ai contatori: i contatori dicono quante volte, lui quanto. **Dal 27/11 conta il consumo vero**: un token preso dalla cache
  del modello pesa un decimo (`AiBudgetGuard.CACHED_WEIGHT = 10`, il prezzo di gpt-6-luna: 0,01 contro 0,10 dollari al
  milione), gli altri pieni; e in un turno della chat con gli strumenti la cache dei giri dopo il primo si stima (l'entrata
  che ogni giro rimanda uguale in testa, `BoundedToolRounds.Spent.cachedForTheTurn`), perché il fornitore la dice solo per il
  primo. Fino ad allora quattro domande lunghe di un Pro - 150-250 mila token l'una, quasi tutti contesto riletto - vuotavano
  i 937.500 di fila con pochi centesimi spesi (Ivan, tester, 4-5 centesimi in un giorno), e la domanda dopo aspettava più di un'ora.
  Il tetto giornaliero resta (Luca). La stessa stima della cache abbassa la spesa in dollari di quei turni al costo vero: prima
  li contava pieni. Il fusibile dell'applicazione (sotto) conta ancora i token pieni, di proposito: è un freno contro un
  difetto, e più prudente va bene. Somma tutte le righe dell'atleta nella sua finestra, i controlli compresi, e ferma ogni corsia che si
  prenota (domande, foto, commenti, riletture, lavori notturni) con il messaggio del tetto giornaliero; non ferma mai un
  embedding, un controllo o una nota da un modulo. **Gli embedding non ci sono**: la loro riga non scrive i token (fino al
  14/11 questa pagina diceva il contrario). Al tetto «Uso di oggi» (solo agli admin dal 22/11) dice zero domande e zero
  commenti. Una giornata tipica
  è circa 230.000 token, una domanda con gli strumenti 43.000-65.000.
- **I token si prenotano prima della chiamata** (dal 14/11): la riga del registro nasce senza token, e finché non li ha
  vale la stima della sua corsia - il tetto più alto della corsia, più gli 8.000 del ragionamento (acceso dal 16/10 per
  ogni chiamata da almeno 400 token), più un'entrata tipica. Domande `AiBudgetGuard.QUESTION_ESTIMATE = 25_000`, foto
  `AiBudgetGuard.PHOTO_ESTIMATE = 40_000`, commenti `AiBudgetGuard.ADVICE_ESTIMATE = 15_000`, riletture per le note
  `AiBudgetGuard.NOTES_ESTIMATE = 12_000`, servizio `AiBudgetGuard.SERVICE_ESTIMATE = 20_000`, secondi controlli
  `AiBudgetGuard.CHECK_ESTIMATE = 3_000`, riscritture `AiBudgetGuard.REWRITE_ESTIMATE = 15_000`, embedding zero. **Un turno
  della chat pesa il turno intero** (dal 22/11): è una riga sola e fino a sette completamenti (`AiBudgetGuard.TOOL_TURN_COMPLETIONS`:
  `BoundedToolRounds.MOST_ROUNDS = 5` giri, la nota che il budget è finito e la risposta), quindi la riga
  `chat` vale 175.000 e `photo:chat` 280.000; con la stima di uno solo cinque domande insieme di un Gratuito all'ultimo
  giorno della settimana passavano tutte quelle che ci stavano, e ognuna spendeva fino a sette volte tanto. La riga resta
  «in volo» quindici minuti (`AiBudgetGuard.IN_FLIGHT`: sette completamenti alla lettura più lunga, 120 secondi, più un
  minuto; fino al 22/11 cinque), e `app.ai.max-tool-rounds` sopra 5 non fa partire l'applicazione. **Una risposta senza
  il blocco `usage`** scrive il modello e nessun token, e pesa la stima per tutto il tempo che il registro si legge (fino al
  22/11 scriveva zero, una chiamata pagata che non pesava niente); una nota corretta (`embed:edit`) scrive i token del suo
  embedding. I due
  tetti in token, dell'atleta e dell'applicazione, la vedono subito: otto chiamate in volo dello stesso atleta non passano
  più tutte su un tetto che insieme sfondano, e l'ultima che passa sfora al più della sua stima (nei dollari, dal 28/11, un
  commento della corsia `advice:` in volo pesa quello che costa di solito, non il suo tetto: cinque commenti insieme possono
  passare la parte del giorno o il 25% di un paio di centesimi). A chiamata finita i token
  veri prendono il suo posto; una chiamata fallita o scaduta la tiene, perché non si sa quanto il fornitore abbia già fatto
  pagare, finché può essere in volo. Il prezzo: con il fornitore giù, tre domande in chat fallite di fila svuotano il
  secchio dei token di un Pro (375.000 di fila) per un quarto d'ora; al Gratuito ne basta una.
- **Le descrizioni degli strumenti della chat viaggiano in ogni chiamata**, a ogni giro: per questo si tengono corte. Il
  04/11 ne sono arrivati cinque (DA-FARE §54: l'infortunio guarito, il dolore passato, la nota riscritta, il risultato di una
  gara, la pesata), circa 1.500 caratteri in più, poco meno di 500 token per chiamata, quasi sempre nella parte in cache del
  prompt. Nessuno chiama il modello per conto suo: le scritture al «sì» sono del server, e solo la nota riscritta paga un
  embedding, nella corsia `note` qui sopra. Lo stesso giorno il secondo giro (una data, una seduta, un piano, un allenamento
  scritto, gli esercizi di una scheda): circa 1.700 caratteri, con lo schema circa 550 token per chiamata, e nessuna chiamata
  al modello in più.
- **La Home e la chat si leggono a vicenda** (22/11, `HomeAndChat`), senza chiamate in più: la chat porta i riquadri scritti oggi,
  al più `HomeAndChat.HOME_CHARS_FOR_THE_CHAT = 600` caratteri l'uno (fino a circa 800 token per domanda con tutti i riquadri), e ogni
  riquadro l'ultima risposta della chat di oggi, al più `HomeAndChat.CHAT_CHARS_FOR_THE_HOME = 1200` (circa 350 token). La regola della
  lettura (`TheReading`) è circa 300 token nel prompt di sistema di tutte e due, nella parte uguale per tutti.

## 2. I contatori dell'applicazione intera, e le azioni senza modello

| Contatore | Cosa conta | Fonte | Produzione |
|---|---|---|---|
| Chiamate al modello in 24 ore | tutte le corsie di tutti gli atleti, tranne embedding e controlli; 24 ore scorrevoli | `app.ai.daily-platform-call-cap = 2000` | **1000** (dal 23/09; confermato il 23/10) |
| Token in 24 ore | tutti i token delle righe del registro, controlli compresi, e alla stima della sua corsia una chiamata in volo o fallita (dal 14/11); non gli embedding, che non scrivono i token | `app.ai.daily-platform-token-cap = 0` (spento) | **10.000.000** (dal 24/09; confermato il 23/10) |
| Chiamate contemporanee | in tutta l'applicazione | `app.ai.max-concurrent-calls = 20` | 20 |
| Lavori notturni contemporanei | posti per il lavoro in blocco | `AiBudgetGuard.BATCH_SLOTS = 2` | 2 |
| Quota notturna | parte del tetto delle chiamate usabile dalla corsia di servizio | `AiBudgetGuard.SERVICE_SHARE_PERCENT = 30` | 30% |
| Registrazioni all'ora | da tutte le reti insieme | `app.ratelimit.registrations-per-hour = 50` | 50 |
| Registrazioni all'ora per rete | | `app.ratelimit.registration-per-hour-per-ip = 3` | 3 |
| Registrazioni all'ora per /48 | tutte le /64 di un /48 IPv6 insieme (dal 14/11); per IPv4 è la rete, e non morde | `AuthController.REGISTRATIONS_PER_SITE = 10` | 10 |
| Account al giorno che si attivano da soli | nel giorno di Roma, su tutta la piattaforma (dal 31/12): gli altri restano in attesa di «Attiva»; l'email di un admin non si attiva mai da sola | `app.signup.daily-active-limit = 10` | 10 |
| Registrazioni rifiutate all'ora per rete | anche le verifiche di Turnstile, prima del conto della rete; una verifica passata restituisce il posto (dal 21/11) | `app.ratelimit.registration-refusals-per-hour-per-ip = 20` | 20 |
| Registrazioni rifiutate all'ora per /48 | come sopra (dal 14/11) | `AuthController.REFUSALS_PER_SITE = 60` | 60 |
| Accessi al minuto per rete ed email | | `app.ratelimit.login-per-minute-per-ip-email = 5` | 5 |
| Accessi al minuto per rete | dieci dal 14/11 (erano trenta): con il BCrypt a un posto, trenta bastavano a sette reti per occuparlo | `app.ratelimit.login-per-minute-per-ip = 10` | 10 |
| Accessi al minuto per /48 | tutte le /64 di un /48 IPv6 insieme (dal 14/11): un tunnel dà un /48 a chiunque | `LoginThrottleFilter.PER_SITE = 30` | 30 |
| Accessi per rete in 15 minuti senza la verifica | contati quelli passati dai limiti al minuto, e un accesso riuscito restituisce il posto; dall'undicesimo il modulo porta Turnstile, e senza un gettone buono la password non si guarda (dal 21/11) | `SignInCheck.FREE = 10` | 10 |
| Accessi per rete in 15 minuti | oltre, la rete aspetta il quarto d'ora, verifica o no (dal 21/11) | `SignInCheck.MOST = 30` | 30 |
| Accessi per account in 15 minuti | un accesso rifiutato perché il BCrypt era occupato non conta, né qui né nei secchi sopra | `LoginThrottleFilter.PER_ACCOUNT = 20` | 20 |
| Pagine di accesso e registrazione al minuto per rete | `GET` e `HEAD`; dal 14/11 non aprono più una sessione, resta il lavoro di disegnarle | `LoginThrottleFilter.PAGE_VIEWS_PER_MINUTE = 30` | 30 |
| Pagine di accesso e registrazione al minuto per /48 | (dal 14/11) | `LoginThrottleFilter.PAGE_VIEWS_PER_SITE = 90` | 90 |
| Calcoli del BCrypt insieme | in tutta l'applicazione: accessi, registrazioni, cambi di password, cancellazioni; al più due secondi di attesa (`BoundedPasswordEncoder.MAX_WAIT`), poi 503 con `Retry-After: 5`; e una rete ha al più un calcolo in attesa o in corso, il secondo è rifiutato subito (dal 14/11) | `BoundedPasswordEncoder.PERMITS = 1` | 1 |
| Righe di registro del BCrypt occupato al minuto | in tutta l'applicazione | `BoundedPasswordEncoder.LINES_PER_MINUTE = 1` | 1 |
| Pagine di salute al minuto per rete | `/actuator/health` e le sue due sonde, aperte a tutti e contate insieme: dicono solo lo stato, e Railway chiama `/actuator/health/readiness` a ogni deploy (dal 12/11) | `HealthPageThrottle.PER_MINUTE = 30` | 30 |
| Password richiesta di nuovo al minuto, per atleta | cancellazioni e reset | `PasswordAttempts.PER_MINUTE = 5` | 5 |
| Messaggi in chat al giorno, per atleta | anche le risposte al giro del dolore e il numero di un dolore scritto nel check-up | `app.ratelimit.chat-messages-per-day = 300` | 300 |
| Turni a voce al minuto, per atleta (25/11, la chat vocale in prova) | una domanda detta e mandata dalla chat vocale; un turno vero dura più di quindici secondi, quindi il tetto ferma solo il telefono che sente la sua voce o un televisore. Oltre, la chat vocale si chiude con la sua frase, e scrivere resta possibile | `ChatController.VOICE_TURNS_PER_MINUTE = 4` | 4 |
| Check-up all'ora, per atleta | anche ogni frase di «Come stai oggi?» (03/11), che può far leggere le note | `app.ratelimit.check-ins-per-hour = 12` | 12 |
| Caricamenti `.FIT` all'ora, per atleta | | `app.ratelimit.uploads-per-hour = 10` | 10 |
| Foto caricate all'ora, per atleta | ogni foto dell'app, prima del modello | `app.ratelimit.photos-per-hour = 20` | 20 |
| Date segnate e piani creati all'ora, per atleta | date, piani, piani di schede | `app.ratelimit.events-per-hour = 30` | 30 |
| Salvataggi di una seduta dal vivo, per atleta | in 10 minuti / al giorno | `LiveWorkoutController.SAVES_PER_WINDOW = 10`, `LiveWorkoutController.SAVES_PER_DAY = 20` | 10 / 20 |
| Gettoni per una seduta dal vivo in 10 minuti, per atleta | | `LiveWorkoutController.TOKENS_PER_WINDOW = 10` | 10 |
| «Registrazione aperta» e «chiusa» dette dalla pagina dal vivo in 10 minuti, per atleta (15/11, secchio `live-open`) | una per apertura della pagina e una a «Elimina» | `LiveWorkoutController.OPEN_NOTES_PER_WINDOW = 30` | 30 |
| Notifiche dei messaggi del coach, per atleta (27/11, secchio `coach-push`): oltre, il messaggio resta in chat senza notifica | in un'ora | `CoachPush.PER_HOUR = 30` | 30 |
| Registrazioni del telefono per le notifiche, per atleta (27/11, secchio `push-register`) | in un'ora | `PushDeviceController.REGISTRATIONS_PER_HOUR = 10` | 10 |
| Telefoni che ricevono le notifiche, per atleta: il sesto toglie quello visto meno di recente | | `PushDeviceRepository.MOST_DEVICES = 5` | 5 |
| Cambi di fuso orario all'ora, per atleta | | `TimeZoneController.PER_HOUR = 20` | 20 |
| Cancellazioni dei dati del telefono al minuto, per atleta | | `ConnectionsController.ERASURES_PER_MINUTE = 5` | 5 |
| Account eliminati dalla pagina «Utenti» all'ora, per admin (22/11) | con l'email riscritta; una conferma sbagliata non conta, e oltre il limite non si tocca niente | `AdminUsers.DELETIONS_PER_HOUR = 10` | 10 |
| Richieste della Salute al minuto, per atleta | consenso, passi, sonno, e dal 09/12 il battito a riposo e la HRV | `HealthRequestFilter.HEALTH_PER_MINUTE = 12` | 12 |
| Lotti di allenamenti dal telefono al minuto, per atleta | dal 05/12 anche il battito di un allenamento (`/api/health/series`), che pesa come un lotto | `HealthRequestFilter.WORKOUTS_PER_MINUTE = 6` | 6 |
| Byte del sonno e del battito dal telefono, per richiesta (16/12) | sette notti con le fasi e sette giorni con le dodici fasce; una settimana piena pesa circa 66 KiB; oltre, 413 | `HealthRequestFilter.MAX_DAYS_BYTES = 98304` (96 KiB) | 98.304 |
| Richieste della Salute al minuto in memoria, per atleta (14/11) | il secchio davanti a quello del database, che scrive una riga anche quando rifiuta: il doppio, perché il database conta per minuto di calendario | `HealthRequestFilter.HEALTH_IN_MEMORY_PER_MINUTE = 24`, `HealthRequestFilter.WORKOUTS_IN_MEMORY_PER_MINUTE = 12` | 24 / 12 |
| Sincronizzazioni del telefono insieme, per tutto il server (10/12) | ogni richiesta di `/api/health/**`; oltre, 503 con `Retry-After: 5` dopo il secchio in memoria dell'atleta e prima del contatore nel database, e il telefono riprova dopo l'attesa (al più due volte); il predefinito è `HealthRequestFilter.MOST_AT_ONCE` | `app.health.most-at-once = 6` | 6 |
| Letture dei grafici di un allenamento al minuto, per atleta (14/11) | ogni lettura sono fino a nove query sui campioni | `TelemetryRestController.READS_PER_MINUTE = 60` | 60 |
| Sedute avviate in 24 ore, per atleta (14/11) | «Esegui», «Palestra libera» e i salvataggi dal vivo: le sedute, e le righe che copiano (esercizi e serie, blocchi e ripetute), contate dal database | `WorkoutStarts.MOST_PER_DAY = 20`, `WorkoutStarts.MOST_ROWS_PER_DAY = 3_000` | 20 / 3.000 |
| File `.FIT` caricati in 24 ore, per atleta | contati dal database, anche un tentativo fallito ricaricato | `UploadService.FILES_PER_DAY = 60` | 60 |
| File `.FIT` in attesa di lettura, per atleta (14/11) | due richieste piene; conti e inserimento sotto il lucchetto dell'atleta | `ImportController.MAX_FILES_PER_REQUEST = 5` per richiesta (20 fino al 26/11), `UploadService.MOST_PENDING = 40` in attesa | 5 / 40 |
| Allenamenti conservati da un telefono, per atleta | | `HealthWorkoutService.MAX_STORED_PER_PROVIDER = 5000` | 5000 |
| Giri scritti da un telefono in 30 giorni, per atleta (14/11) | contati dal database; oltre, l'allenamento arriva senza i giri | `HealthWorkoutService.MOST_LAPS_PER_MONTH = 30_000` | 30.000 |
| Allenamenti di cui il server chiede il battito, per lotto (05/12) | i più recenti fra quelli senza una serie misurata; il telefono ne legge al più tre per lettura (`SERIES_PER_READ` in `health-sync.js`), gli altri arrivano alle aperture dopo | `HealthSeriesService.MOST_ASKED = 3` | 3 |
| Punti del battito di un allenamento dal telefono (05/12) | medie di cinque secondi o più, fatte dal telefono; lo stesso tetto di ogni serie (`TelemetryIntake.MOST_SAMPLES_KEPT`) | `HealthSeriesUpload.MOST_POINTS = 3_600` | 3.600 |
| Lavori di sfondo in attesa, in tutto e per atleta e tipo (14/11) | ogni `@Async`; oltre si scartano, come oltre la coda di tutti | `ImportExecutorConfig.ASYNC_BACKLOG = 100` di tutti, `ImportExecutorConfig.ASYNC_QUEUED_PER_ATHLETE = 3` per atleta e tipo | 100 / 3 |
| Istruzioni al database per aprire la home | il tetto di una prova, non un blocco | `TheHomeCountsItsQueriesIT` | 50 |
| «Follower»: seguire, smettere, togliere, bloccare | ogni azione su una persona, per atleta, in un'ora (dal 13/12) | `PeopleService.ACTS_AN_HOUR = 120` | 120 |
| «Follower»: ricerche al minuto | ricerche per il nome dell'iscrizione, per atleta (dal 13/12) | `PeopleService.SEARCHES_A_MINUTE = 30` | 30 |
| «Follower»: persone seguite | al più, per atleta; il conto sta nella query che scrive il follow (dal 13/12) | `FollowRepository.MOST_FOLLOWED = 500` | 500 |
| «Follower»: flame | tocchi su un flame (metterlo o toglierlo), per atleta, in un'ora (dal 14/12) | `WorkoutFireService.PER_HOUR = 120` | 120 |
| Notifiche sul telefono di flame e follower | per atleta, in un'ora, tutte insieme (dal 14/12) | `SocialPush.PER_HOUR = 30` | 30 |
| Notifiche sul telefono di flame e follower | per chi riceve, una al giorno dalla stessa persona: un flame tolto e rimesso, o un follow tolto e rifatto, non suona di nuovo (dal 14/12) | `SocialPush.PER_PAIR_A_DAY = 1` | 1 |

- **I due tetti dell'applicazione si annunciano** (dal 14/11): una riga `SECURITY` WARN quando le chiamate o i token
  passano l'`AiBudgetGuard.ALARM_PERCENT = 80` per cento, e una quando arrivano al tetto, una volta per soglia ogni
  ventiquattro ore (dopo un deploy al più una di nuovo). Fino ad allora c'era solo quella del tetto, una per ogni chiamata
  rifiutata. **E il credito del fornitore finito** (`insufficient_quota`, o il limite di spesa del conto) non si ritenta
  più e lascia una riga `SECURITY` WARN, «credito del fornitore finito», una volta ogni ventiquattro ore; l'atleta legge
  «non disponibile», come per ogni altro errore del fornitore.
- **Il fusibile in dollari**: con il fusibile in token di produzione, il modello configurato e la tabella dei prezzi di
  `AiSpendMeter`, il caso peggiore di una giornata è al più **8 $** al giorno: tutti i 10.000.000 di token al prezzo
  dell'uscita di gpt-6-luna (0,50 $ al milione), più le 20 chiamate contemporanee alla stima più grande, una foto in chat
  pesata come un turno intero (40.000 × 7), cioè 15.600.000 token, 7,80 $. Erano 5 € fino al 22/11, quando il turno della
  chat ha cominciato a pesare intero: Luca, *«lascia così il fusibile»*; poi 7 €, e dal 27/11 lo stesso tetto detto in
  dollari. `TheFuseHasAPriceInDollarsTest` rifà il conto e va rossa sopra questo numero, o con un
  modello senza prezzo: alzare il fusibile o cambiare modello vuol dire decidere di nuovo questo tetto.

**Una raccolta di foto del «+» dei grafici prenota tutte le sue foto alla prima** (14/11): dieci screenshot prendono dieci
posti fra le `app.ratelimit.photos-per-hour`, insieme, o la raccolta non parte; una foto dalla seconda in poi senza la sua
raccolta aperta si rifiuta prima di essere letta.

**Le righe `SECURITY` dei rifiuti dell'accesso** (dal 14/11): una per secchio nella sua finestra, al primo rifiuto
(`RateLimiter.Answer.FIRST_REFUSAL`), non una per tentativo rifiutato. Con i quattro secchi dell'accesso sono al più
quattro righe al minuto per chi insiste da una rete.

**Senza un contatore** restano i salvataggi che non chiamano il modello: le serie del tracker, le schede, il peso, il
profilo, gli allenamenti scritti a mano, lo storico, le preferenze. Non costano niente; li
limitano l'accesso, il gettone CSRF, la proprietà nella query e la lunghezza dei campi (`TextLimits`). Dal 14/11 non le
sedute nuove, che hanno il loro tetto al giorno contato dal database (`WorkoutStarts`). **Il disco del database non ha un
blocco nell'app** dal 15/11 (Luca, *«Toglilo»*): fino ad allora sopra l'85% del volume si rifiutavano le scritture che fanno
crescere i dati; ora lo guarda un monitor su Railway (`OPERAZIONI.md` §6.3bis, S-008). Il tetto delle scritture per atleta su tutte le
richieste **si misura dal 15/11 e rifiuta dal 22/11** (§3, `AthleteRequestBudget`).

## 3. Il server: quanto prende uno solo, e quanto lavoro pesante insieme

Dal 14/11: uno solo non riempie lo spool, non tiene le connessioni, non satura la CPU. Le richieste girano su thread
virtuali, quindi nessun numero di thread fa da tetto: lo fanno questi. La prova legge anche ogni `new Semaphore(` del
codice e ogni `server.tomcat.*`, e va rossa quando uno nasce senza la sua riga qui.

| Limite | Cosa | Fonte | Produzione |
|---|---|---|---|
| Byte di caricamenti in arrivo insieme | i multipart di tutti gli atleti, contati dal `Content-Length` prima che Tomcat legga le parti; lo spool su `/dev/shm` ha circa 61 MB; oltre, 503 | `UploadGate.SPOOL_BUDGET_KB = 57_344` (56 MB) | 57.344 KB |
| Caricamenti in corso per atleta | il secondo dello stesso atleta, mentre il primo arriva, prende il 503; le foto in fila partono una per richiesta, una dopo l'altra | uno, `UploadGate` | uno |
| Fra quanto riprovare | `Retry-After` del 503 dei caricamenti | `UploadGate.RETRY_AFTER_SECONDS = 10` | 10 s |
| Passate lette di un JPEG progressivo | ogni foto; oltre, le passate in più non si leggono | `ImageShrink.MOST_PASSES = 12` | 12 |
| Decodifiche di foto insieme | ogni foto per il modello e quella del profilo; una costa 50-60 MB di heap e fino a 2 s di CPU | `ImageShrink.DECODERS = 2` | 2 |
| Attesa di una decodifica | poi la foto non si legge, «Myono sta leggendo altre foto», e si rimanda | `ImageShrink.DECODER_WAIT_MS = 2_000` | 2.000 ms |
| Ricerche intere della settimana insieme | «Ripianifica la settimana», la chat, il mattino; la settimana patologica costa circa mezzo secondo di CPU, e una richiesta ne fa fino a tre | `WeekRearranger.SEARCHES_AT_ONCE = 1` | 1 |
| Attesa del turno di una ricerca | poi la ricerca si fa corta, non si rifiuta | `WeekRearranger.SEARCH_WAIT_MS = 1_000` | 1.000 ms |
| Letture del battito di un anno insieme | «Il tuo 2026» (27/12), da 1 a 3 secondi l'una e tenuta in memoria 15 minuti, o fino al prossimo dato dell'atleta; le altre aspettano il turno senza tenere una connessione, così le altre pagine ne trovano sempre | `YearRecapService.HEART_READS_AT_ONCE = 2` | 2 |
| Nodi di una ricerca, intera e corta | la corta circa 60 ms di CPU contro 500-630 | `WeekRearranger.MOST_NODES = 2_000_000`, `WeekRearranger.SHORT_NODES = 20_000` | 2.000.000 / 20.000 |
| Una richiesta multipart | sopra le quattro foto da 10 MiB di `PhotoLimits` | `spring.servlet.multipart.max-request-size = 48MB` | 48 MB |
| Un file in un multipart | sopra i 10 MiB di una foto | `spring.servlet.multipart.max-file-size = 25MB` | 25 MB |
| File in un invio, prima di aprirne uno | oltre il numero della superficie il server rifiuta in cima all'handler, prima di ogni tetto e senza aprire un file, e il selettore della pagina non lascia sceglierne di più (25/11, `PhotoIntake.Most`, `data-files-most`) | chat `ChatService.MAX_PHOTOS = 5`, grafici `ChatService.MAX_WORKOUT_PHOTOS = 10`, pasto `MealEstimateService.MAX_PHOTOS = 4`, scheda alimentare `DietVisionService.MAX_PAGES = 6`, analisi e referti `MedicalPaperReader.MAX_PAGES = 6`, schede `ScheduleVisionService.MAX_PHOTOS = 10`, `.FIT` `ImportController.MAX_FILES_PER_REQUEST = 5` (20 fino al 26/11) | 5 / 10 / 4 / 6 / 6 / 10 / 5 |
| Parti di un multipart | i moduli con più parti sono le schede fotografate, 10 foto e i campi («Carica .FIT» ne porta 5 dal 26/11) | `server.tomcat.max-part-count = 30` | 30 |
| Un modulo che non è un file | il più grande sta sotto i 50 KB | `server.tomcat.max-http-form-post-size = 256KB` | 256 KB |
| Campi di un modulo | una scheda di palestra ne manda 8 per esercizio e 4 per serie: 30 esercizi da 12 serie sono 1.680 (29/12) | `server.tomcat.max-parameter-count = 2000` | 2.000 |
| Esercizi di una scheda e di una seduta | scritta, letta da una foto, ritoccata dopo la proposta: un numero solo dal 29/12 (la creazione si fermava a 12) | `WorkoutSessionService.MAX_EXERCISES_PER_SESSION = 30` | 30 |
| Connessioni aperte insieme | alto di proposito: dietro al proxy di Railway non si contano per rete, e un tetto basso lo riempie uno solo | `server.tomcat.max-connections = 8192` | 8192 |
| Attesa dei byte di una richiesta | la prima riga, e ogni pezzo del corpo dopo il precedente; il default incorporato è 60 s | `server.tomcat.connection-timeout = 20s` | 20 s |
| Connessione ferma fra due richieste | | `server.tomcat.keep-alive-timeout = 20s` | 20 s |

- **Il cancello dei caricamenti** (`UploadGate`) sta prima del controllo del gettone, che altrimenti legge il corpo intero
  nello spool anche per chi non ha fatto l'accesso. Un multipart passa solo con una sessione viva di un atleta, o con il
  dispositivo ricordato di «Mantieni l'accesso» che il registro dei dispositivi riconosce (altrimenti la risposta di una
  sessione scaduta, mai «file troppo grande»), e solo verso gli indirizzi che prendono file (altrimenti 415; l'elenco lo
  tiene `EveryUploadIsBehindTheGateTest`). Uno senza `Content-Length` conta per la richiesta più grande, 48 MB
  (`UploadGate.UNKNOWN_LENGTH_KB`).
- **Le richieste di un atleta, tutte insieme** (`AthleteRequestBudget`): in misura dal 15/11, **rifiutate oltre un tetto dal
  22/11** con 429 e `Retry-After` (due secondi per le richieste in volo, il resto della finestra per le altre); a una
  richiesta htmx il rifiuto lo mostra `app.js`, e il tracker riprova da solo; una pagina aperta si ricarica da sola finita
  l'attesa. Per atleta, non per rete. L'uscita passa sempre (la risponde Spring prima del conto).
  Una riga nel registro quando un atleta passa un tetto, una per finestra, e un riepilogo ogni ora con i massimi visti
  fra tutti, senza nomi. I tetti sono quelli proposti il 15/11, tenuti dopo una settimana di misura in cui il più attivo ha
  avuto al più 8 in volo, 22 in dieci secondi, 47 al minuto, 107 scritture in un'ora e 181 in un giorno, e nessun rifiuto
  (`docs/lavoro/DA-FARE.md` §96); `APP_REQUEST_BUDGET_REFUSE=false` torna alla sola misura. I tetti:
  `AthleteRequestBudget.IN_FLIGHT = 9` richieste in volo, una meno delle connessioni al database (12 fino al 25/12), senza contare i volti delle persone
  (`AthleteRequestBudget.AHEAD_IN_FLIGHT = 6` per le pagine preparate in sottofondo), `AthleteRequestBudget.PER_TEN_SECONDS = 60`
  in dieci secondi, `AthleteRequestBudget.PER_MINUTE = 240` al minuto, `AthleteRequestBudget.WRITES_PER_HOUR = 900` scritture
  all'ora e `AthleteRequestBudget.WRITES_PER_DAY = 3_000` al giorno. Chi non è entrato e i file statici non contano.
- **Il cookie di «Mantieni l'accesso» non si legge sui file statici**, e uno che non ha la forma dei nostri non arriva al
  database: un cookie inventato su un foglio di stile non costa una query (`AForgedRememberedDeviceCostsNoQueryIT`).
