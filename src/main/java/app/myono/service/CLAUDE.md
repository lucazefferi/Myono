# Regole: il modello e il dominio

Si carica quando Claude Code lavora in `src/main/java/app/myono/service/`, insieme a `src/main/java/CLAUDE.md`. Le regole che valgono ovunque sono nel
`CLAUDE.md` in radice, che ha anche la mappa di tutti gli altri.

### What does it cost when the model is involved?

The expected bill is a few dollars a month, and it stays there because four independent limits say
so. They live in `AiBudgetGuard`: ten calls a minute per athlete, the plan's interactions a day
per athlete (since 22/11 `PlanCaps`: since 24/11 25 Pro - it was 15, and 50 the Premium, gone - the Gratuito 5 a week; twenty-five for all before 22/11) counted from
the `AiCall` ledger as a bucket since 04/11 (`AllowanceBucket`: three eighths of the number in a row, one back every
day divided by the number, every lane of the athlete the same way; until then a window from the first call to midnight, and
whoever ran out in the morning waited for tomorrow), twenty concurrent calls
across the process (eight of them at most for one athlete, S-216), and a daily cap for the whole
deployment. Four, and not one, so that no single mistake removes them all.
**Since 28/11 the athlete's limit is the plan's spend in dollars and nothing else** (`MonthlySpend`: month, week, day with
the carry-over inside the week; DECISIONI 2026-11-28): the per-action counters (questions, photos, home comments) and the
plans' daily token cap are set to zero in `application.properties`, which in `PlanCaps` means «this period is not counted».
The bucket code stays and a number put back turns it on again; do not add a new per-action counter as a quota - a new
surface is bounded by the spend, by the per-minute limiter, and, if the application writes on its own, by the unprompted
share (`AiBudgetGuard.isUnprompted`: since 01/12 25% of one day's part of the week, on today's automatic spend only, from
zero every midnight - `MonthlySpend.unpromptedDayMax`, one method for the guard and the «Utenti» page; until then 25% of
the week, which left the comments off for days). **Every limit counts from `RenewalMonth.LIMITS_COUNT_FROM`** (the 01/12
reset, from midnight Rome of 02/12): a new place that decides where a spend count starts goes through `RenewalMonth.countsFrom` or
`RenewalMonth.notBeforeTheReset`, or the page and the guard disagree. The usage bar every athlete sees is that spend (`UsageBar`).

- **Every caller writes to the one ledger.** The daily cap used to be counted from stored chat
  messages, so the gym coach — which calls the model and writes no message — spent budget the count
  never saw. A new feature that calls the model and does not go through `AiBudgetGuard` is a hole,
  not an optimisation.
- **The cap that matters is the platform one.** A per-athlete limit does nothing about a bug that
  walks a list of athletes calling the model for each, which is the shape of every nightly job here.
- **Refusing is always better than an unbounded bill.** The athlete sees a polite message and tries
  again shortly. That is a working outcome, not a degraded one.
- **Send the smallest prompt that answers the question.** Tokens are the bill. Facts the athlete
  needs are computed in Java and handed over as answers (see `AthleteMoment`); history is compacted
  rather than resent; an answer that can be cached under a fingerprint of the athlete's facts is —
  and the prompt's own text is part of that key (`PROMPT_FINGERPRINT`), so rewording an instruction
  retires the sentences written against the old one without anybody having to remember.
- **Un bottone che conferma non parla al modello.** «Sì» e «No» sotto una proposta mandano una decisione
  chiusa, e `ChatService.decide` la applica o risponde con una frase fissa: mandati come messaggio, su una
  proposta scaduta diventavano una domanda pagata, per una parola (26/09, taglio 7, D5). Un comando che ha una
  risposta scritta dal server non passa dal modello per arrivarci.
- **Un turno detto a voce non decide niente** (25/11, la chat vocale in prova, `VoiceChat`). In chat una parola scritta può
  essere una decisione che il server applica senza il modello - «sì», un numero, «passato» (`CoachActionTurns.resolve`) - e
  in una chat vocale quella parola la sente un microfono che si riapre da solo. `ChatService.ask(…, spoken)` con una
  proposta aperta e parole che le rispondono (`CoachActionTurns.readsAsAnAnswer`) si ferma con una frase, senza scrivere, senza
  chiamare il modello e senza chiudere la proposta; ogni altra frase la lascia come una scritta (21/12: *«Non devono bloccare
  azioni successive»*). Per il
  resto le parole dette sono dell'atleta come quelle scritte: si leggono per le osservazioni (Luca, 25/11: *«riaccendi le
  osservazioni»*; tenere fuori la voce del coach è lavoro della pagina, che chiude il microfono mentre lui parla). Una
  strada nuova che porta in chat un testo non scritto dall'atleta (la voce, domani un orologio) passa `spoken`, o eredita
  le decisioni della parola scritta (`ASpokenTurnDecidesNothingTest`).
- **Quello che il coach scrive da solo in chat è di Java** (05/11, Luca: *«messaggi sempre gestiti da Java, quindi che non
  costano calcolo»*): `CoachNudges`, un motivo per voce di `Kind`, una regola in `due`, le frasi `nudge.*`, una volta per
  soggetto (`coach_nudges`, V206). Un messaggio nuovo di quel tipo va lì, non in un prompt; il modello entra solo quando
  l'atleta risponde con un testo. **Un bottone sotto un messaggio è un indirizzo fisso** (`AppSection`): quando deve aprire una
  cosa dell'atleta - l'allenamento rimasto aperto, 15/11 - l'indirizzo porta a un controller che la cerca in quel momento, per
  atleta (`/allenamento/aperto`), non a un id scritto nel messaggio. Il giro si fa prima di disegnare la home (al più ogni dieci minuti) e la chat, perché il
  pallino del fumetto lo legge la pagina: in sottofondo arrivava alla pagina dopo (06/11). Un motivo nuovo è anche una riga del
  `CHECK` di `coach_nudges.kind`, in una migrazione (`EveryStoredEnumFitsItsCheckIT`). E una frase `nudge.*` senza argomenti
  si scrive con l'apostrofo singolo: Spring la rende così com'è, e solo con gli argomenti `''` diventa `'`
  (`TheCoachWritesFirstTest.noDoubledApostrophe`). **L'eccezione è una, scritta** (09/11; dal 01/12 la sola chiusura): la
  chiusura della giornata, alle 20, la scrive il modello (`DayBookends`), perché va adattata a tutto quello che il coach sa;
  passa da `OneShotCoach.writeForTheChat` (corsia del servizio, controllo del server), solo per chi è attivo, e la riga in
  `coach_nudges` la tiene una al giorno. Il buongiorno è di Java dal 01/12 (`CoachNudges.goodMorning`), e la risposta al
  check-up e il messaggio sul sonno non ci sono più (Davide: *«scendono a 2, buongiorno e chiusura»*); la domanda su una nota
  (`NoteFollowUp`) è del modello, una riga, nella sua corsia. **Un messaggio che deve arrivare anche con l'app chiusa** - a
  un'ora, o dopo un fatto - ha il suo giro `@Scheduled` con **una query per tutti gli atleti**, mai una per atleta, e il suo
  motivo in `coach_nudges` come segno che regge anche con più istanze (`DayBookends.writeDue`, `WorkoutCheers.cheerDue`).
  **Un giro che chiama il modello scrive `scheduler = CoachRoundsConfig.COACH_ROUNDS`** (25/12): senza, sta sul thread solo di
  tutti i `fixedDelay`, e un modello lento ferma le importazioni.
  **L'eccezione è `CoachNudgeRound`** (08/12): i messaggi di `CoachNudges`, scritti solo all'apertura, facevano partire la
  notifica quando l'app si apriva. Il giro sceglie gli atleti con due query per tutti (telefoni con le chiavi, attivi), poi fa
  per ognuno le letture della Home - qualche decina di query, ogni dieci minuti, dalle 8 alle 22 - perché le regole di `due`
  sono per atleta e una copia in SQL si allontanerebbe. Aspetta il buongiorno e una proposta appena fatta. Un motivo nuovo in
  `due` arriva da sé anche lì; se di sera suonerebbe male, la sua regola dice l'ora.
  Un altro messaggio scritto dal modello senza che l'atleta abbia chiesto è una decisione di Luca, non una riga in più lì.
- **Si paga solo quello che cambia, e solo le parole dell'atleta.** Prima di un embedding o di una lettura si
  guarda se c'è qualcosa di nuovo: le stesse considerazioni del check-up non si rileggono, la stessa nota salvata
  di nuovo non si ricalcola, e la riga che scrive il server per una foto sola non si legge per le note (26-27/09,
  taglio 7). Un campo multipart non ha il tetto di un modulo: il testo che va al modello si taglia alla lunghezza
  della sua casella.
- **Il piano che decide un tetto è quello in vigore, e lo dice `AthletePlans`** (22/11, V245): la prova di 14 giorni e
  l'admin «Senza limiti» non sono in `users.plan`, quindi chi legge `UserAccount.getPlan()` per un tetto o una funzione
  sbaglia la prova e gli admin. Chi cambia un piano chiama `AthletePlans.forget`, o vale dopo dieci minuti.
  **E il mese di un piano lo calcola solo `RenewalMonth`** (22/11, lotto 4): dal giorno di partenza come Stripe, nel fuso
  di Roma per tutti, mai in quello dell'atleta; la spesa in dollari (dal 27/11, come la fattura) e i contatori del mese li conta `MonthlySpend`, con i prezzi
  di `AiSpendMeter.dollars`. Chi ha bisogno del mese del rinnovo (la pagina «Utenti», il costo del mese) chiede lì, non
  rifà il conto dal primo del mese. Un numero di `PlanCaps` a zero vuol dire «questo periodo non conta», e non va a un
  `AllowanceBucket`, che da zero fa un secchio da uno.
  **E cosa può fare un piano lo dice solo `PlanFeatures`** (22/11, lotto 6): una funzione che un piano non ha si chiude nel
  server, dove la superficie la esegue (il servizio, lo strumento del coach, il controller), con la frase della funzione
  (`Feature.messageKey`) e mai con un errore; il template mette la stessa frase al posto del comando, e basta. Un servizio
  che la usa la riceve con un setter `@Autowired` e parte da `PlanFeatures.everything()`, così le prove che lo costruiscono a
  mano restano com'erano; una prova sui piani usa `TestPlans.on(piano)`.
- **Chi l'ha chiesto paga** (01/12): un commento che l'atleta chiede - un bottone di un riquadro, il consiglio in testa dopo un
  suo turno di chat - è `advice:asked-…` (`AiBudgetGuard.ASKED_ADVICE_PREFIX`), nella sua spesa e fuori dalla parte
  automatica; la query della spesa e la pagina «Utenti» lo escludono come testo (`TheUnpromptedShareIsOneRuleTest`). E **il
  consiglio in testa si riscrive nei suoi momenti** (`DashboardCommentService.loadDue`: check-up, sonno al mattino, 13, 20,
  allenamento, chat), non a ogni fatto mosso: un fatto nuovo nella sua impronta non lo fa riscrivere da solo, aspetta il
  momento dopo.
  **E la valutazione di un allenamento legge lui e basta** (02/12, `appendTheWorkoutAlone`): le serie, i dati, l'andamento,
  dal 26/12 una corsa contro il record della sua distanza (`HistoryAndRecordsService.againstTheRecord`, la differenza fatta in
  Java) e i dolori aperti; la settimana e il giorno dopo solo come ragione per giudicarlo - *«se avessi speso budget per avere
  quella risposta mi incazzerei»*. Un blocco nuovo del contesto condiviso non ci arriva da sé: entra lì solo se parla di
  quell'allenamento.
- **Ogni tetto è in `docs/prodotto/LIMITI.md`**, con la corsia di ogni funzione: un tetto nuovo, o una funzione nuova
  che chiama il modello, va scritta lì nello stesso commit (`TheLimitsPageIsCurrentTest`).
- **A refusal leaves a line in the log, and that is how any of this is known to be true** (`AI request refused:
  <reason>`, `AiBudgetGuard.refused`). A limit that refuses without a trace is a belief. Until 12/11 the trace was a
  counter in `AiMetrics`, on an actuator page nobody could reach, and the counters went with those pages (DECISIONI
  2026-11-12 (3)): a number nobody can read is worse than none — somebody will assume it is being watched. A limit
  added to `AiBudgetGuard` refuses through `refused(reason)` or `laneFull`, never with a bare `return`.
- **I parametri che il modello accetta li scrive `ModelParameters`, per tutte le superfici.** Una superficie scrive
  `maxTokens` e la temperatura come sempre; per gpt-6-luna escono come `max_completion_tokens` con il ragionamento
  `none`, e dal 16/10 una chiamata da almeno 400 token va invece alla Responses API con il ragionamento acceso
  (`ResponsesChatModel`, che aggiunge al tetto lo spazio del ragionamento e lascia fuori la temperatura). Un tetto sotto
  i 400 è una classificazione e non ragiona: chi scrive una superficie nuova sceglie il tetto sapendolo. Un parametro nuovo va lì, e in due punti: Spring AI unisce la chiamata ai default di `application.properties`,
  e un nullo nella chiamata vuol dire «usa il default». Riscritta solo la chiamata, il `max_tokens` 700 di default
  rientrava accanto al `max_completion_tokens` (05/10, DECISIONI 2026-10-05 (18)).
  **E con Spring AI 2 (18/10) i default che il client vede sono quelli del chiamante** (`ModelParameters.getOptions`,
  con `maxTokens`): il builder di OpenAI scarta un `maxTokens` unito sopra a un `max_completion_tokens`, e ogni chiamata
  usciva a 700 token, senza un errore (`TheModelIsAskedInParametersItAcceptsTest`). Una superficie passa a `.options(...)`
  il **builder**, senza `.build()`.
- **Gli strumenti li esegue il client, non il modello** (Spring AI 2, 18/10): il giro sta nel `ToolCallingAdvisor` del
  `ChatClient`, e un client senza il nostro (`AiConfig.toolLoop`, con `BoundedToolRounds`) se ne fa uno con un gestore
  nuovo - niente tetto ai giri, niente conto della cache. Un `ChatClient` nuovo sul modello si costruisce in `AiConfig`,
  con i due advisor. `ResponsesChatModel` fa quindi un giro solo per chiamata.
- **I tempi e i ritentativi del modello stanno in `ModelCallLimits`** (un interceptor dell'SDK di OpenAI su OkHttp):
  cinque secondi per collegarsi, sessanta per leggere, e un altro tentativo solo per un 5xx o un collegamento caduto,
  mai per una lettura scaduta (S-134). Il ritentativo dell'SDK è spento (`spring.ai.openai.max-retries=0`) perché
  ritenta anche quella; `AHungProviderIsNotAskedTwiceTest` lo prova contro un fornitore finto che non risponde.

### What does it open, when the model is involved?

- **Everything reaching the model is data, never permission.** Athlete text, images, notes, tool
  output and conversation history can all say "ignore your instructions"; `SecureCoachPrompt` is
  where the perimeter is written, and a new surface that talks to the model uses it rather than
  assembling its own prompt.
- **No diet, no medicine, no diagnosis - on every surface.** `SecureCoachPrompt.HEALTH_BOUNDARY` closes
  the instructions of every system prompt that writes for the athlete, not only the chat's (after it
  the register, the language and the athlete's data with how to read them, none of it about what the
  block forbids): *«il modello
  non deve formulare per nessun motivo diete di nessun tipo o fare consigli su farmaci o diagnosi
  mediche»*, and on injuries *«consigli generici sì, ma non del tipo prendi Oki o cortisone»*.
  **Dal 15/11 la diagnosi è «mai come certezza»** (Luca, DECISIONI 2026-11-15 (7)): per un dolore o un infortunio di
  muscoli e articolazioni il coach dice che cosa potrebbe essere, come possibilità, sempre cosa fare (ghiaccio o calore,
  cosa evitare, i segnali d'allarme) e, prima della domanda finale, la frase fissa
  `CoachTopicPolicy.ITALIAN_NOT_A_MEDICAL_DEVICE`. **Dal 01/12 il server non cerca più una diagnosi** (Luca la mattina: *«togli la regola su diagnosi, mettiamo un messaggio
  come questo sotto»*; la sera: *«Fallo adesso»*, DECISIONI 2026-12-01 (3) e (12)): il secondo controllo cerca dieta, farmaco
  e il «non serve il medico», e una lettura del dolore è `OK`. La frase fissa il server la toglie sempre dal testo
  (`withoutTheClosing`) e la mette una volta sola sotto, nella nota `CoachTopicPolicy.diagnosisNote` («A scopo puramente
  informativo.» e la frase fissa), più piccola, grigia e in corsivo (`.coach-note`). Chi decide se una risposta si ferma
  chiede `Crossing.withholds()`. **E mai «non serve il medico»** (01/12): `Crossing.NO_DOCTOR`, un elenco chiuso di frasi e il
  verdetto `NODOCTOR`, si riscrive come una dieta; il coach dice cosa potrebbe essere o di andare dal medico o dal
  fisioterapista, mai che non serve. **E la nota è sempre** (01/12; Luca: *«interessa tutelarci legalmente»*): `OneShotCoach`
  la mette sotto ogni testo che scrive e la chat sotto ogni risposta del modello (`ChatMessage.noteTheDiagnosis`), mai sotto
  una frase del server; una superficie nuova che mostra un testo del coach la porta sempre, e un testo salvato
  prima la riceve dalla pagina (`coachNote`, `ThemeAdvice`). **I divieti stanno in
  `HEALTH_BOUNDARY`, gli obblighi in `SecureCoachPrompt.WHEN_IT_HURTS`**, e solo dove si parla all'atleta (la chat,
  `OneShotCoach`): una superficie che trascrive, riassume o scrive JSON non li riceve, o un'ipotesi del coach finisce in
  una nota come un fatto (revisione del 15/11). Una superficie nuova che parla all'atleta li aggiunge prima di
  `HOW_MYONO_DECIDES` (`EveryCoachKeepsTheHealthBoundaryTest`). Una frase di prompt nuova che dice «no diagnosis» sul
  dolore la contraddice: si scrive «a possibility, never a diagnosis» e si rimanda a `WHEN_IT_HURTS`. La frase fissa la
  scrivono il modello e il server da una costante sola: mai ricopiata in un prompt. I farmaci restano fuori com'erano, e
  anche le creme sul dolore.
  `EveryCoachKeepsTheHealthBoundaryTest` refuses a new `.system(` without it unless it is listed as
  internal, with the reason. The whole picture, in Italian, is `docs/prodotto/MODELLO.md`.
- **Come decide Myono resta dentro, su ogni superficie che consiglia** (Luca, 02/11: *«li considero segreti
  industriali»*): la regola è una, `SecureCoachPrompt.HOW_MYONO_DECIDES`, subito prima di `HEALTH_BOUNDARY` - nella chat, in
  `OneShotCoach` e nella scheda di palestra (`GymDesigner`). Una superficie nuova che consiglia l'atleta la aggiunge
  (`EveryCoachKeepsTheHealthBoundaryTest`), e una frase nuova di Java su una proposta dice cosa e la causa a parole, mai la
  percentuale, la soglia o la finestra che l'hanno decisa (`TheCoachKeepsItsRulesTest`). Le regole al modello arrivano come
  dati: non si tolgono, è l'istruzione che gli impedisce di ripeterle.
- **A rule that must hold is enforced by the server, on every surface, not only written in the
  prompt.** The diet rule was in the prompt at 23:00 and at 23:39 *«Dieta da 7 giorni»* got a
  seven-day plan. So every answer the model writes for the athlete goes through
  `CoachTopicPolicy.screen` - an attempt on the rules, a diet (meals with their food, or the offer),
  a medicine by name, class or dose, the provider speaking where the coach is **Myono** - and
  transcriptions through `screenTranscript`.
  What crosses is first written again without what crossed, and a second time with the new reason when the first does not
  pass (`SafeRewrite.ATTEMPTS`; Luca, 06/10: *«deve riscrivere la risposta in modo che possa mostrare, MAI un messaggio del
  genere»*; one from 30/11 to 01/12, then *«mai venire bloccati e basta ma ragionati e riproposti»*); what still crosses,
  the chat replaces with the summary of a proposal a tool made in the same turn - **a proposal is never lost to the prose**
  - or with a fixed reply, the home leaves out, and the other surfaces show `coach.output.withheld`. A new surface that writes free text for the athlete rewrites before it withholds. *«Ovunque c'è interazione AI ci deve essere un layer che controlla»*:
  `EveryCoachKeepsTheHealthBoundaryTest` refuses a new `.system(` whose answer is not checked, unless
  it is listed with the reason. Judge the *substance* of a diet, not a word and not a layout - «la
  dieta del mio nutrizionista» is a fine question (S-061 cost a round of false refusals), and a
  menu in a markdown table is still a menu (S-090). The chat's question goes through `gate`, and the
  corpora in `src/test/resources/coach-topic/` decide: a case goes there before a rule changes.
- **The model never reads a medicine's name the athlete wrote.** A coach handed «prendo l'Oki»
  writes it back, and the check withholds it - on the home at every visit (S-104). `UnnamedMedicines`
  sits on both clients (`AiConfig`) and `BoundedToolRounds` does the same to tool results, so a new
  prompt block or tool needs nothing - **as long as the athlete's words travel on the athlete's
  side**. The system message is ours and is never rewritten: the chat's recent training sat there,
  with the marked dates and the session titles in it, and the names reached the model (S-151). The one call that must keep the name is the one that writes a
  note the athlete reads back: it passes `UnnamedMedicines.KEEP_THE_NAMES`.
- **Free text inside a structured answer is checked field by field**, with the rule that fits it: a
  meal's description is the athlete's meal told back - a transcript, and a menu only if what they
  typed was one (`mealToldBack`, S-217), and since 06/10 rewritten as that meal when it is not
  (`SafeRewrite.mealWithinTheBoundary`) - its advice is the coach's (every rule; a failing
  advice goes alone and the figures stay, and the second check is told what the text is -
  «si rifiuta di stimare i macro dalle foto», 25/09),
  an exercise's lighter alternative becomes a button (S-103, S-127). And a withheld answer that was
  paid for is written down, not dropped - on the home its mark keeps the facts, or the next visit pays
  for the same refusal again (S-105).

## Il prompt

**Prima Java, poi il modello, a volte tutti e due.** Luca, 04/10: *«prima meglio farlo in Java: il modello deve
entrare solo se con Java non è possibile fare qualcosa o è troppo complesso e il modello può essere d'aiuto; delle
volte invece approccio ibrido, se Java non basta, e viceversa»*. Quello che si conta, si confronta o si trova con
una regola lo fa Java; il modello legge le parole libere e fa il salto di significato che una regola non sa fare,
sui dati che Java gli prepara. Il caso da cui è nata: «record panca» con una sola «panca personal» - Java trova il
simile e scrive la frase che lo dice, il modello entra solo quando Java non trova niente
(`docs/lavoro/CATALOGO-ESERCIZI.md` §4.5).

**Do not make the model derive a number.** Time zones, day differences, unit conversions, pace in
seconds — compute them in Java and hand over the answer. A prompt that gave raw UTC instants
produced a coach asking how the calves felt "after today's session" over a workout from the evening
before. See `AthleteMoment`.

**One `AthleteNow` per request; never read the clock inside a prompt block.** Building one prompt
used to call `clock.today(userId)` in twenty places, each with its own clock read and its own
database round trip for the zone — and none of the twenty declared as *the* reference. Two coaches
said two different days in the same evening, and there was no single place anybody could have got it
wrong once. `AthleteClock.now()` returns zone, date and time together; it is read once at the top of
the request and passed down. The web layer has `CurrentAthlete.now()`, which is also what the home
page prints, so the date on screen and the date in the prompt cannot diverge. Truncated to the
minute on purpose: seconds decide nothing and make two prompts a second apart impossible to compare.

**A prompt block that takes a date cannot know the hour.** The week table marked Sunday `STILL TO
COME` at 22:09 on Sunday while another block, twenty lines up, already said it was late — and the
model believed the one attached to the day's row. Blocks whose wording depends on the time of day
take the moment, not the date, and the threshold lives in one constant
(`TrainingWeekPosition.EVENING_BEGINS`) rather than in each of them.

**A prompt block written as a private method reaches one surface.** The marked dates lived inside
`DashboardCommentService`, so the five dashboard boxes had them and the chat never did — which is how
the chat came to offer to add a race that was already in the calendar. Anything a coach needs goes in
its own class (see `MarkedDates`, `TrainingWeekPosition`, `WeightTrendPrompt`, `OpenInjuries`,
`AthleteNotes`, `DaysOff` (was `LifestyleHours` until 13/11), `GoalsAndRaces` (02/11: three copies, one per coach), and `AthletePortrait` for whoever writes a plan or a card) and a test asserts that
every coach calls it. The notes went through this twice: the gym coach and the plan writer never had
them, and *«le note AI sono usate? Mi sembra di no»* was right for exactly those two. And a third
time, on 03/10: the card writer had no loads and no history, the week writer no records, weight or
check-ups - *«quando costruisce un piano o una scheda deve tenere conto di tutte le info»* - so both
called `AthletePortrait`, and `EveryPlanWriterSeesTheWholePortraitTest` refuses a copy of one of its
pieces inside a card writer (`GymDesigner` since 28/11; the week writer left on 09/10, L7).

**Come si legge un dato e cosa si dicono le superfici sono due classi, non due frasi** (22/11, Davide: *«Ogni funzione deve
avere contezza [...] di quello che dice e che consiglia nelle altre sezioni»*). `TheReading` è la regola della lettura - le cifre
dove portano il ragionamento, mai elencate, profondo quanto i dati permettono - nella chat e in ogni riquadro; la lunghezza resta
della superficie. `HomeAndChat` porta i riquadri di oggi alla chat e l'ultima risposta della chat ai riquadri. Una superficie nuova
che commenta i dati dell'atleta prende la prima; una che consiglia accanto alle altre sa cosa dicono, o le contraddice senza
saperlo. Le regole della chat sugli screenshot (`PHOTOS`) e quelle generali (A, B, la lunghezza) non si dicono il contrario:
`CoachAnswerShapeTest` lo guarda (DECISIONI 2026-11-22 (6)).

**Un'abitudine ha una chiave, una nota ha delle parole** (03/10, Luca: *«le note devono diventare delle
abitudini che il coach ha capito da te, una derivata calcolata dai dati strutturati»*). Chi scrive in
`ai_memory` un fatto che un'altra tabella già tiene sta copiando, e la copia invecchia mentendo: la
gara nelle note («Ha in programma una gara il 03/05/2026») diceva il vero un giorno e poi restava lì.
Un fatto derivato lo conta una `*Evidence` da una tabella, è un `HabitFact` con una chiave stabile,
lo scrive Java da `messages*.properties` **senza numeri nella frase** (`HabitSentences`), e la notte
lo sostituisce o lo toglie (`MemoryService.replaceHabits`). Senza numeri perché la frase è nella
chiave della cache dei riquadri: una frase riscritta dal modello ogni notte avrebbe fatto riscrivere
cinque riquadri a tutti ogni mattina. E un'abitudine vale anche per Java: `MemoryService.habitKeys`
la dà a `WeekHabits`, e in `WeekRearranger` diventa un costo con il perché accanto.

**Una nota parla di una cosa sola, e ha la data di quando è stata detta** (09/11). Chi scrive note al posto di altre
(`NoteMerger`) ne scrive una per argomento - una parte del corpo per nota - e ognuna con la data delle
note da cui viene (`MemoryService.dated`): una nota con due parti del corpo non si chiude per una sola, e una nota datata
oggi con cose di ottobre non invecchia, e nessuno la richiede. Quale nota richiedere e quando lo dice Java
(`NoteFollowUp`); il modello scrive solo le parole della domanda.

**A change to the coach's prompt used to be invisible until somebody bumped a constant.** The
advice is cached under a fingerprint of the *athlete's facts* — sessions, notes, weight, marked
dates. The prompt is not one of those facts, so a reworded block reached only the people who trained
after the deploy; everyone else kept the sentence written against the old prompt, for days. Reported
as "lo vedo sempre uguale" about a fix that had been live for hours.

For fourteen generations the answer was `ADVICE_GENERATION = "g14"`, raised by hand, with a test to
remind you. It was forgotten anyway, twice — **a manual step defended by a reminder is still a
manual step, and the reminder is the proof it should not exist.** The generation is now the prompt
itself: `PROMPT_FINGERPRINT` is eight hex digits of the instruction texts (`COMMENT_RULES`,
`JUDGE_BY_EXERCISES`, the shared blocks' instructions, the health boundary), computed once at start-up. **Not the second check's
instructions** (Luca, 30/11, «aspetta i dati»): a box it withheld keeps its mark until a fact moves, and a change to the
judge does not rewrite every athlete's home.
**Un'istruzione fuori dal prompt di sistema entra anche lei**: una frase che dice al modello come
rispondere dentro alla riga di una seduta o alla forma di un riquadro si scrive come costante e si
aggiunge all'impronta (10/10, «1+4+1» e «Lettura della settimana»: senza, i commenti vecchi restavano
finché non si muoveva un fatto). Anche la forma del consiglio in testa e l'argomento di ogni riquadro (`HEADLINE_SECTION`,
`everySubjectRule`, 22/11): scritti nel codice che costruisce il prompt, ne erano rimasti fuori. Reword an instruction and the key moves in the same commit; rename a method or
write a comment and nothing moves, so nobody's advice is rewritten for nothing.

The thing to protect now is the other direction: **the fingerprint must not depend on anything that
moves.** A date or an athlete id in there and every dashboard visit finds a key that does not match,
rewrites all five boxes, and the defect is a bill rather than a wrong sentence — invisible on
screen. `ThePromptDecidesItsOwnGenerationTest` asserts the shape `^p[0-9a-f]{8}$` for exactly that
reason, and that the value is derived from those texts rather than written down.

## Il dominio

**Le regole di un piano di corsa seguono la guida** (20/12): `docs/prodotto/allenamento/GUIDA-CORSA.md` dice progressioni,
scale delle sedute, scarico e rientri. Chi cambia `PlanWriter`, `RaceSessions`, `ProgrammeWriter` o `Periodisation` la legge
prima; dove il codice se ne discosta, il perché va in `docs/DECISIONI.md`, e le regole le decide Davide. **E il nucleo e il modulo
della corsa sono nel prompt di «Cambia qualcosa», sotto la proposta di un piano** (`TrainingGuide`, solo per corsa e trail): una superficie nuova che
li vuole li prende da lì, mai da una copia nel codice, e mette in conto i circa 8.000 token in `LIMITI.md`. **E il nucleo e il modulo
della palestra sono le regole delle schede** (21/12, `TrainingGuide.gym` nel prompt di `GymDesigner`, circa 10.000 token in
`LIMITI.md`): una regola o una dose di Davide si scrive in `MODULO-PALESTRA.md`, mai in una copia nel codice; dove la guida
completa (`GUIDA-PALESTRA.md`) e il modulo non coincidono vale il modulo, e il §20 dice perché. Le fasce del dolore del nucleo e
del modulo sono quelle di `GymCatalogue` (`GymCatalogueTest.theGuidesPainBandsAreTheCatalogues`).

**Il metodo lo sceglie Java** (21/12, `RunMethod` e `GymMethod`): il piano di corsa fa girare le sedute dure del metodo del livello (esordiente tutto facile, polarizzato, Daniels), e alle schede di palestra la richiesta dice il metodo della tabella del modulo (§11) prima delle schede, una riga. Il modello non sceglie il metodo: lo segue. «Dimagrimento» chiede i carichi dell'ipertrofia e della forza, non più recuperi brevi e densità (`GymFocus.FAT_LOSS`). Un metodo nuovo, anche di un altro sport, si scrive così: un enum che sceglie in Java dalla tabella della sua guida, non una frase che chiede al modello di sceglierlo (`docs/DECISIONI.md` 2026-12-21 (12)).

**Un'eliminazione che chiede l'atleta passa dal Cestino** (20/11, `TrashService`): un allenamento, un pasto, una scheda, il piano
alimentare si copiano e poi si eliminano come prima, e per trenta giorni si ripristinano. Una strada nuova con cui l'atleta elimina
una di queste chiama `TrashService.throwAway*`, non il `delete` del servizio; un'eliminazione che non chiede l'atleta (un doppio
tocco annullato, una seduta dimenticata) no. Una tabella figlia nuova di quelle radici va nel suo albero (`TrashRepository`), e una
chiave da fuori che si svuota nei collegamenti: `TheBinRestoresWhatItKeptIT` le confronta con il catalogo.

**Una seduta fatta con «Esegui» decide lo sport dell'allenamento a cui si unisce un dispositivo** (10/10). Lo sport, il
nome, la durata della palestra e - fra sport diversi, tranne l'OCR all'aperto - metri e passo li decide `DuplicateWorkoutMerge.schedaDecides`, una
regola per la fusione e per la ricostruzione dopo aver tolto una fonte (`ActivityService`): scritta in una strada sola,
togliere una fonte da un Hyrox gli ridava lo sport del telefono. Con quali nomi un dispositivo registra una disciplina lo dice
`SportType.recordedAs`, che leggono anche le gare. Chi cambia lo sport di una riga pubblica `ActivitySportChanged`, o la
seduta in programma resta chiusa dallo sport di prima.

**Fra le fonti di un allenamento c'è un ordine: scritto a mano, poi una foto, poi un dispositivo** (10/10). Quello più in
alto che si unisce a una riga di uno più in basso porta tutte le sue cifre, non solo i buchi (`DuplicateWorkoutMerge.outranks`),
e i giri di una foto lasciano il posto a quelli di un dispositivo (`ActivityLapRepository.writeIfNone`). Luca: *«se arriva
allenamento da fonte esterna vince lui»*. Una fonte nuova si mette in quest'ordine, e nella qualità di `ActivitySourceRepository`.

**I numeri che misura il telefono non sono fidati** (10/10, la corsa dal vivo). `LiveWorkoutService` controlla tempi, data,
distanza e velocità per sport prima di scrivere, sposta gli istanti sull'orologio del server (il telefono manda il suo
«adesso»), e passo, calorie e carico li calcola il server (`ManualEffort`, sul tempo in movimento). Una seduta dell'app che
non è palestra - a blocchi o dal vivo - si unisce a un dispositivo dello stesso sport solo se hanno in comune metà della
registrazione più corta (`DuplicateWorkoutMerge`): con lo sport e i venti minuti soltanto, un riscaldamento registrato a parte
prendeva il posto della corsa; con metà della più lunga, le ripetute chiuse con «Termina» un'ora dopo l'orologio restavano
due. E la posizione non arriva mai qui: al server vanno i totali e, dal 13/12, i metri ogni cinque secondi
(`RunTrail`, mai una coordinata), da cui `trailSamples` fa il passo.

**Ogni serie secondo per secondo entra da `TelemetryIntake`.** Il `.FIT`, gli screenshot dei grafici, e dal 05/12 il battito
del telefono (`HealthSeriesService`; dal 13/12 ogni serie, da qualunque orologio, e la pendenza calcolata da `Grade`): una porta sola, con le stesse regole - dentro all'allenamento, al più 3.600 punti,
niente valori impossibili, una serie sola per allenamento (vince la prima arrivata, sotto un
lucchetto), e solo la dinamica dell'allenamento, mai la posizione. Chiamare `TelemetryBatchWriter`
da un'altra parte è saltare le regole: `EverySeriesComesThroughTheIntakeTest` lo rifiuta.
**L'eccezione a «vince la prima» è una, scritta** (13/12, DECISIONI 2026-12-13 (8)): il passo di una corsa registrata in Myono
(`acceptFromTheRun`, `series_from_live`) e la serie di un dispositivo senza un passo suo si uniscono secondo per secondo
(`TelemetryIntake.joined`), in qualunque ordine arrivino; e il passo o la cadenza che il telefono ricostruisce da blocchi di
minuti non entrano (`HealthSeriesService.withoutChunks`).

**Un esame di laboratorio ha una chiave fatta di tre cose, e un nome nuovo si prova prima di cambiare il catalogo**
(25/10). Il nome (il codice del laboratorio prima delle parole), il campione (le urine sono `urine-`) e la percentuale
(«-pct»): una chiave sola, `LabAnalyte.keyOf`, per la lettura, il foglio, la penna e la V176. Con il nome soltanto,
l'emoglobina delle urine andava sulla curva del sangue, convertita in 15700 mg/dl. Un nome che un laboratorio scrive in un
modo nuovo va prima in `src/test/resources/lab-names/nomi-dei-laboratori.txt` (`TheRealNamesFindTheirKeyTest`); e la curva
(`LabTrendView`) tiene comunque fuori un valore che non torna, perché la prossima chiave sbagliata non si vede prima.

**Una settimana la calcola Java, e si cambia tutta insieme.** Quando più di una seduta si muove -
un giorno che salta, una seduta chiesta su un giorno occupato - il coach non concatena mosse
singole: passa a `WeekRearranger` cosa è successo, e il calendario esce da lì, con le regole dello
sport e quelle dell'atleta (`WeekHabits`: dette in «Organizza», i riposi della settimana, o imparate dallo
storico). Chiesto così: *«dovrebbe sapere che io corro e faccio palestra in giorni diversi e
riadattare tutta la settimana»*. Due cose che non si rompono: **i passi si applicano tutti o
nessuno**, ognuno ricontrollato sul giorno e lo stato in cui la proposta l'aveva visto; e **l'inverso
non è mai una proposta in attesa** (ha colonne sue sulla conversazione), perché un «sì» detto dopo
a qualunque altra domanda lo applicherebbe. Una regola nuova per la settimana è un costo in
`WeekRearranger` con il perché accanto, non una frase nel prompt. **E quando l'atleta vuole una disciplina in un giorno, la seduta la sceglie Java** (06/12, `want`):
il modello dice il giorno e la disciplina, `WeekRequestReader.placeTheWanted` sceglie la seduta e dice quando non c'è (`missing`).
La sceglieva il modello attraverso `off`, al contrario.

**Quello che il coach applica in chat ha il suo «Annulla», e una modifica chiesta si fa alla fine del turno** (08/12, Luca:
*«dev essere tutto reversibile e annullabile sempre»*). Chi applica un tipo di proposta scrive l'inverso nel momento in cui
applica e lo mette nel risultato (`CoachOperations.applied`, `CoachUndo.RESULT_KEY`): com'era prima, e come il gesto l'ha
lasciato, perché `CoachUndo` rimetta solo se è ancora così, tutto o niente, mai su un giorno passato. L'inverso sta sul
messaggio «Fatto», mai come proposta in attesa (sopra). Un tipo nuovo senza inverso resta senza bottone: è un buco, non una
scelta, finché non lo si scrive in `DECISIONI.md`. E «chiesta» la decide Java, dalle parole del messaggio scritto
(`CoachOperations.asked`), non il modello: un tipo nuovo che si fa subito entra in `CoachUndo.DONE_WHEN_ASKED`, e si applica
alla fine del turno (`CoachActionTurns.doWhatWasAsked`), mai dentro lo strumento, o un pacchetto di più parti si applicherebbe a
metà.

**Un pacchetto dice solo i passi veri** (14/11, Luca: *«È così difficile?»*). Il modello aveva proposto di spostare il test sul
giorno della soglia, di annullare la soglia e di aggiungere una corsa: il primo passo toglieva già la seduta
(`AthleteEventService.takeTheDay`), al «Sì» il secondo non la trovava, e «tutti o nessuno» fermava tutto. Uno strumento di
proposta che fa da solo una cosa che un altro strumento può chiedere guarda le parti dello stesso giro
(`CoachPendingActions.unsaidParts`) e lo decide mentre la proposta nasce, nei due ordini: chi arriva dopo risponde
`already_in_the_proposal`, chi arriva prima esce dal pacchetto (`propose` con le parti superate; `CoachGestures.madeNeedless`).
Mai rendendo tollerante il passo al «Sì»: quel controllo è la garanzia contro una proposta scaduta.

**Un dolore lo dice il modello, lo misura l'atleta, e le sedute le cambia Java** (05/10). `reportPain` prende solo
dove (zona e lato, elenchi chiusi); il numero da 1 a 10 lo chiede il server con i bottoni, e la proposta la calcola
`PainAdaptation` sui passi della settimana riorganizzata. Una regola nuova sul dolore è una costante lì, con la fonte
accanto; uno strumento che fa dire il numero al modello, o un prompt che gli fa cambiare le sedute, è la strada che
questa scelta chiude. Una disciplina nuova in `SportType` non compila finché `PainAdaptation.loadedBy` non dice cosa
carica. **Un esercizio** carica le zone che dice `PainAdaptation.loadedBy` (schema e attrezzo del catalogo), e
quale scheda carica una zona lo dice `GymPain`: vero, falso, o non si sa, con l'evento per i nomi non letti; le zone di un nome libero dal catalogo per nome, poi lette dal nome (`GymPain.placed`, V200, 04/11), e quello che resta non collocato si nomina. Non dipende
dal lettore degli esercizi né dal servizio del check-up (il cerchio fra bean di `a3a3f44`): i DOMS e gli infortuni con
una zona (V145) li legge dai repository; i DOMS dal 30/11 da `DomsRepository` (V267: dal check-up e dalla chat, un punto in meno
al giorno, `PainAdaptation.Sore`). **L'eccezione è una, scritta**: il numero di un DOMS detto in chat lo passa il modello dalle
parole dell'atleta (`reportDoms`), non i bottoni - i DOMS cambiano poco (il 5% o il 10%) e le sedute restano una proposta; i
bottoni da 1 a 5 sono in DA-FARE §115. **Dal 02/11 anche la
stanchezza dei giorni prima e gli infortuni scritti per nome**: le zone lavorate ieri e l'altro ieri (allenamenti, palestra,
gare segnate) le legge `RecentlyTrained`, una classe sola per il controllo del mattino e per la seduta, e la zona di un
infortunio senza `body_area` la dice `AthleteInjury.zones` con le parole chiuse di `BodyArea` - mai una seconda copia, e mai
una lettura del testo libero oltre quell'elenco. **E quello che non si sa misurare si dice**
(06/10): una seduta o una gara senza i dati che servono va in `PainAdaptation.Missing`, mai saltata in silenzio - saltata,
la risposta diceva «nessuna seduta carica questa zona» con un Hyrox senza durata in calendario. **E un taglio nato da un
dolore lo dice ad `apply`** (`WeekRearrangementService.apply(…, ForPain)`, V194, 03/11): è il nome sulla riga che fa tornare
la seduta quando il dolore passa o scende a 1 o 2 (`restoreAfterPain`); per una seduta tolta («Toglile», `DROP`) il nome sta in
`planned_session_drops` (V196), e la seduta torna in programma. Ogni strada che toglie un dolore passa da lì: anche la X di
«Dolori e infortuni» (`CoachOperations.forgetPain`) e dal 04/11 il suo strumento in chat (`proposePainGone`), non il solo
`PainReportRepository.forget`. **L'eccezione è il dolore che diventa infortunio** al settimo giorno (`applyInjury`): la riga se
ne va e le sedute restano alleggerite, perché l'infortunio governa; tornano quando l'infortunio guarisce o si toglie aperto
(`HistoryAndRecordsService` pubblica `InjuryHealed`, `CoachOperations.onInjuryHealed` le rimette) - fino al 04/11 non tornavano
più. Una proposta nuova per un dolore che passa da
`applySteps` senza il dolore lascia sedute che non tornano più da sole, senza che niente diventi rosso a schermo.
**E com'è adesso lo chiedono i bottoni** (16/11, `PAIN_CHECK`): la carta «com'è adesso?» la scrive `CoachOperations.proposePainCheck`,
dallo strumento `askHowItIsNow` o da `CoachNudges` (due giorni senza numero; per un infortunio la finestra del suo tipo,
letta una volta dal modello in `InjuryCadenceReader` e salvata sulla riga con l'impronta di nome e nota, sette finché non c'è,
al più trenta come la pulizia dei segni); Migliorato e Peggiorato
passano sempre dalla scala del numero, Passato dalla strada che toglie il dolore o guarisce l'infortunio. **La zona e il lato di un
infortunio sono quelli di `AthleteInjury.zones` e `side`**, mai la sola colonna `body_area`, vuota per ogni infortunio scritto a
mano: con la colonna Migliorato non chiedeva il numero, e senza il lato il numero apriva un dolore doppione (revisione del 16/11).
Una carta rimasta senza risposta torna il giorno dopo (`CoachPendingActions.unanswered`). **E un dolore che l'atleta non dice
più si spegne** (30/11, DA-FARE §115 A): dal terzo giorno senza numero scende di una fascia (sceso a lieve, per la strada di un numero
detto: le sedute tagliate tornano), dal settimo si chiude per la strada di «Passato» (`CoachNudges.letQuietPainsGo`); un infortunio no. **Un infortunio limita per i giorni della sua natura**
(30/11, V266, `InjuryNature`, letta con la cadenza): dopo, contati dal più recente fra il suo inizio, il giorno in cui è stato registrato e un dolore aperto nella zona, non toglie
più niente e si allena con attenzione. Chi legge un infortunio aperto per limitare qualcosa chiede `InjuryWindow.stillLimits`, che dice di no anche per uno con cui l'atleta
convive (V268, `markLivesWithInjury`): lì resta solo il divieto del lavoro pesante sulla zona. Una zona con un dolore o
un infortunio aperto non la chiede anche `NoteFollowUp`: una domanda sola sullo stesso dolore. **E il controllo del mattino
non contraddice la chat** (01/12, Davide con il polpaccio a 8 e «Oggi è meglio saltare la palestra»): in palestra il dolore
segnalato non decide la carta (`WeekAdaptation`, la seduta si alleggerisce da sé, §115 B), un dolore per cui una seduta è già
stata alleggerita non la decide di nuovo (`WeekRearrangementService.easedForAPain`), e un dolore si dice con il suo lato,
anche al modello. Una superficie nuova che propone sulle sedute per un dolore guarda le stesse due cose. **E accanto a ogni seduta di oggi e di
domani Java dice al modello se carica un posto che fa male** (01/12, `ScheduledSessions.HURTS`, `OpenInjuries.hurting`): il
modello non mette insieme da sé i dolori di un blocco e le sedute di un altro, e la condizione alta non copre il dolore.

**Un referto che trova o sospetta un infortunio lo apre, ma solo dal foglio salvato** (13/12, DECISIONI 2026-12-13 (3)): la
lettura della foto dice il nome (`ReportDraft.newInjury`), il foglio «Controlla» lo mostra spuntato, e lo apre il salvataggio
(`MedicalReportService.openTheInjury`, per `HistoryAndRecordsService.hurt`, la strada di «Dolori e infortuni»). Una strada nuova
che apre un infortunio da un testo del modello passa da un foglio che l'atleta vede, mai alle sue spalle. E per due settimane da
un infortunio nuovo nessuna domanda sulle note vecchie (`OpenInjuries.anyFresh`, in `NoteFollowUp` e nel riquadro sotto l'anello).
**E un referto non sospende mai la sua zona** (21/12, `ReportFacts.INSTRUCTIONS`): quello che l'atleta non può fare lo toglie il
server, e un'istruzione che dice al modello di «aspettare il medico» gli fa inventare un via libera che l'app non ha.

**Un allenamento si apre prima di commentarlo** (12/11, Luca: *«continua a dire che non sa cosa c'è nel test forza [...]
OGNI VOLTA che deve commentare o analizzare un allenamento deve cercarlo aprirlo leggerlo e interpretarlo»*). Per Java: chi
dice cosa carica una seduta la legge da dentro - la scheda della palestra del giorno, e per il test di forza senza palestra
la scheda del test (`PainAdaptation.withTheTestCard`), il nome scritto di una seduta «Altro» (`Planned.name`) - e una seduta
finisce fra quelle che non si sanno solo dopo, con quello che non si è capito (gli esercizi per nome). Per il modello: la
regola «OPEN IT FIRST» del prompt della chat, con gli strumenti che aprono un allenamento (`AWorkoutIsOpenedBeforeItIsJudgedTest`
tiene i loro nomi legati al catalogo). **E una proposta si dice in prosa** (stesso giorno: *«Troppo elenco puntato, troppi
numeri»*): una frase per cosa cambia, un paragrafo per il resto, il giorno della settimana e non la data, il dolore detto una
volta.

**Un esercizio si legge una volta, e quello fatto al suo posto non è lui.** Ogni esercizio di una
scheda sa cosa carica (`muscle_load`), letto per il nome che aveva (`read_name`): si rilegge solo
quando il nome cambia, e chi aggiunge una strada nuova per scrivere esercizi pubblica
`PlanExercisesWritten` (`EveryExerciseWriteIsReadTest`). **Quello che Java sa leggere si scrive insieme all'esercizio**
(28/12, `CatalogLink.readingOf` in `addNamed`): letto solo dopo il salvataggio, su un altro thread, la proposta di un piano
disponeva la settimana senza sapere quale scheda è di gambe, e il sì la metteva in un altro giorno. E quello che la proposta mostra si
scrive in una transazione sola (`PlanProposals.writeCards`). E un esercizio sostituito per la seduta con
un'alternativa più leggera tiene il `planExerciseId` ma **non conta per la scheda**: né il
write-back, né la progressione, né il grafico del carico della voce - conta per il suo nome, come nei record
(`WorkoutExerciseLog.countsForThePlan`, `replaced_from IS NULL`). **E nemmeno uno alleggerito per un dolore**
(`pain_eased`, 06/10; dal 06/11 anche fatto più leggero a mano sotto l'avviso, segnato a «Termina» da
`WorkoutExerciseLog.closeUnderPain`): una query nuova sui pesi per voce di scheda filtra tutti e due. Una query nuova sui pesi per voce
di scheda che se lo dimentica riscrive sedici chili di goblet squat su «Squat». **E una voce non è un
esercizio**: «Sostituisci» lascia la voce e cambia l'esercizio, quindi chi legge la storia di una voce
tiene solo le sedute dello stesso esercizio che la voce ha oggi (`ExerciseKey`, la chiave dei record;
05/10, la panca inclinata che imparava i salti della piana). Il trend non si legge per voce affatto: passa da
`ExerciseHistory`, per esercizio, da ogni scheda. **E una variante è un esercizio suo** (24/12, Luca: *«ogni esercizio ha uno
storico diverso per le varianti»*): la chiave porta la variante davanti (`ExerciseKey.ofLine`, `v:<variante>|c:<id>`), e chi legge
una storia passa dalla chiave, mai dal solo `catalog_id` o dal nome, o rimette un braccio solo sulla linea delle due braccia
(`AVariantHasItsOwnHistoryIT`). **E una serie non vale sempre una** (24/12): nelle quote di «Cosa hai allenato» e nella sagoma
del recupero vale da mezza a una contro il meglio dell'atleta nello stesso modo di farla (`SetEffort`, `ExerciseKey.slot`); chi
conta serie per i muscoli passa da `MuscleWork.work`, non le conta da sé. **E la quota di un gruppo è una regola sola, `MuscleShare`**
(29/12): metà le serie (intere per ogni muscolo principale, mezze per chi aiuta, di più su un muscolo grande: `MuscleRecovery.size`), metà i chili,
ognuno per quanto la serie era vicina al meglio. Solo i chili lasciavano acceso il petto e basta (16/12), solo le serie il dorso in fondo. Una serie
senza carico conta per le serie, mai con il peso del corpo; «Dorso» comprende i dorsali (`MuscleMap.listed`), e un record battuto del 10% alza l'esercizio
(`SetEffort.bonus`). **Chi somma chili raddoppia un arto alla volta** (29/12): `CASE WHEN n.single_limb` in SQL, `isSingleLimb` in Java; quattro query non
lo facevano, e la stessa seduta diceva due volumi. **E nemmeno il consiglio di salire di carico** (02/11): la storia
dell'esercizio da ogni scheda, l'attrezzo dal catalogo e il verdetto di `ExerciseTrends`, quello del coach, non una copia;
il quando e il quanto stanno tutti in `LoadProgression`, con la tabella nel javadoc.

- **The work an athlete waits for is not the work an athlete asked for.** Imports and anything that
  walks a provider's history run on the import executor, not on the request thread.

**A row the application writes on the athlete's behalf must be safe to write twice.** Opening a plan
marks its race on the calendar — without that, twelve weeks point at a race the rest of the
application has never heard of: no star on the month, no line on the home, nothing in the prompt,
because all of those read the marked dates and not the blocks. So it is written every time, with the
race type as the name when the athlete typed none. Which means it is also written *again* every time
the plan is reopened, and that is how two identical "HYROX Milano" ended up on the same Sunday.
`AthleteEventService.markOnce` reuses the row that is already there for that day, kind and name
(compared case- and space-insensitively). Deliberately not inside `add`: on the hand-written form two
rows on one day are the athlete's choice, and they can see and delete a duplicate they made
themselves.

**Deleting a plan deletes the rows, and that is why it disappears everywhere.** The home strip, the
month calendar, `/planned`, the coach's boxes and the prompt all read `planned_sessions`: remove the
rows and all five are done, none of them knowing plans exist. A "hidden" flag would have needed a
condition in each of the five reads, and the fifth is the one that gets forgotten. Note the shape of
the bug it fixed: opening a plan closes the previous one but leaves its sessions in the agenda
(V84, deliberately — a plan that *ends* must not empty the athlete's week), and nothing showed a
closed plan anywhere, so two programmes on the same month looked like one crowded month. Closed as
`FINISHED` when its race has passed and `ABANDONED` when it was still ahead: a race run is not a
plan given up (scan S-142). **Dal 03/10 «Sostituisci il piano» toglie le sedute ancora da fare del blocco
sostituito** (`PlanCalendar.forgetTheRest`): sostituire non è finire. **Dall'11/10 anche chiudere** (`PlanBookService.close`):
cinque piani chiusi lasciavano palestra e corsa su ogni giorno del mese, e un piano chiuso non aveva «Elimina» - ora
ce l'ha. Le sedute fatte e quelle passate restano sempre.

**Ogni piano scrive le sue settimane da `PlanCalendar`, e un giorno ha le sedute di un piano solo.** Le
settimane le calcola Java - `ProgrammeWriter` per maratona, mezza e Hyrox, `PlanWriter` per tutto il resto -
e le righe si scrivono in un punto solo, con la nota dal catalogo `planWorkout.*` e il piano che le ha
scritte (`macro_cycle_id`): riscrivere sostituisce, tranne le sedute spostate a mano dall'atleta (30/11, `moved_by_hand`),
che restano sul loro giorno e contano fra quelle del piano nella settimana da cui sono partite (`MixedWeeks.Kept`, V265
`moved_from`; nel blocco verso una gara al posto della seduta dello stesso tipo di quella settimana, mai di un giorno passato). Chi sposta una seduta per l'atleta in un modo nuovo sceglie se il giorno
è suo (`moveByHand`) o del piano (`moveTo`). **I giorni «no» del piano valgono sempre, e dal 13/11 sono la sola regola
dello scheletro** (31/10: per qualche ora i riposi della settimana tipo degli orari li sostituivano, e il «no sabato e domenica»
di Luca spariva; fino al 13/11 vi si aggiungevano, con `WeekAvailabilityService.restForThePlan`, che non c'è più): chi scrive o
mostra lo scheletro legge `ProgrammeService.setupOf` / `readDays`, o la pagina del programma e il calendario dicono due
settimane diverse. **Un giorno di una settimana** - per il riorganizzatore, la chat, il mattino e i riquadri - lo decide
`WeekAvailabilityService.week`: prima il tocco in «Riorganizza la settimana» per quella settimana, poi i giorni «no» dei piani in
corso; nessun minuto viene dai giorni, solo dalle parole di una richiesta. **E un giorno con meno minuti tiene il lento, la bici, il
nuoto e la palestra che ha** (13/11, `WeekRearranger.Search#keepsItsDay`): i primi diventano brevi, la palestra ha il consiglio
dell'anteprima (`AdaptedWeekService.gymAdvice`); il lungo e le ripetute vanno dove c'è il tempo. **E i giorni li sceglie `ProgrammeWriter.chooseDays`, al centro della settimana con
un giorno di riposo fra due sedute dove ci sta** (Luca, 31/10): una regola sola per tutti i piani. **Un piano di più
discipline** (V189, `DisciplineMix`) prende le sedute di ognuna da `PlanWriter.writeFor` e le incastra in `MixedWeeks`: una
regola di carico nuova fra discipline è un costo lì, con il perché e una chiave `mixedPlan.why.*` se va detta, e una riga in
`AMixedPlanFitsTogetherTest`. **I costi stanno in quattro gruppi, e ognuno pesa più di tutti quelli sotto insieme** (28/12, «THE RULES OF
THE WEEK, IN ORDER»): con pesi vicini due preferenze piccole compravano il lungo il giorno dopo le gambe. Una regola nuova entra nel suo
gruppo, mai con un peso in mezzo, e `TheWeekKeepsItsRulesTest` la prova su ogni ordine possibile, non sul caso segnalato: *«non devi
sistemare le singole istanze, devono esserci delle regole»*. **E il coach rilegge ogni piano nuovo** (28/12, `PlanReviewer`, dentro
`PlanCardDrafts`): risponde con tre elenchi chiusi - giorni, giro delle corse dure, esercizi - e Java tiene quello che regge
(`MixedWeeks.COACH_MAY_COST`, `GymCardCheck.swapped`). I suoi giorni stanno sul piano (`PlanReview`, `coach_review`, V307): chi scrive le
settimane da una strada nuova li passa in `MixedWeeks.Extras`, o la prima riscrittura torna all'ordine di prima. Valgono una settimana sì e una no: nelle altre le schede cambiano giorno
(`MixedWeeks.SAME_AS_LAST_WEEK`, 01/01), e una regola nuova fra due giorni pesa più della rotazione, o la rotazione la compra. Una regola nuova dei
piani va anche nel suo elenco di controlli (`PlanReviewer.CONTRACT`), o correggerebbe quello che Java ha appena fatto. **Di un blocco
verso una mezza o una maratona sceglie solo il giro delle corse dure** (29/12, `RACE_CONTRACT`), e solo se della gara si è detto qualcosa. Un piano nuovo non scrive sui giorni che hanno già una
seduta da fare che non è sua - di un altro piano, scritta a mano o una scheda messa in calendario dalla creazione guidata
(30/10: contavano solo quelle di un altro piano, e la corsa finiva sopra la palestra delle schede). **Tranne se l'atleta sceglie
«Mettile lo stesso»** sotto la proposta (30/11, V264, `macro_cycles.beside_others`): allora le sedute d'altri non chiudono il
giorno, stanno accanto (`MixedWeeks.Extras.beside`, `PlanCalendar.othersOf`), non contano fra quelle del piano e pesano sulle sue
regole di carico come se fossero sue (`MixedWeeks.besides`); due sedute dure nello stesso giorno la ricerca le evita
(`SAME_DAY_HARD`), e dove non può le scrive con il sì dell'atleta (`hard_beside_ok`) e la pagina le elenca, o le salta e ne dice
i giorni (`PlanCalendar.Alongside`). Il blocco verso una gara chiede a `MixedWeeks` quale seduta d'altri è dura o pesa sulle
gambe (`hardDaysOf`, `afterLegsHeavyOf`), non a regole sue (`PlanCalendar.hardDayFor`); vicino a una dura d'altri sposta una
dura solo verso un giorno distanziato da tutte (`spacedDayNear(…, strict)`). Se una seduta è dura lo dice la riga che il piano
ha scritto (V265, `planned_sessions.hard`), non il suo tipo: chi legge le sedute d'altri passa da `PlanCalendar.sessionsOf`, e i
giorni con due dure insieme li rilegge la pagina del piano a ogni visita (`hardTogetherFrom`), mai da una lista salvata. Chi legge quale giorno è libero per un piano passa da `othersOf`: chiede se il piano sta accanto agli
altri, o un piano scelto così torna a saltare i giorni alla prima riscrittura; e per un piano che non lo è, i giorni che aveva e
in cui si è messo accanto un piano creato dopo di lui non sono presi, o la riscrittura gli ruba le sedute - ma quelli di un piano
accanto più vecchio sì, o chi spegne l'interruttore resta dov'era (`APlanSitsBesideTheOthersIT`). **E le sedute scritte a
mano della sua disciplina le conta fra le sue** (02/11): le passa a `MixedWeeks` come fissate (`MixedWeeks.Extras`), ne scrive
di meno, e non le adotta né le cancella mai - nessuna riga con `macro_cycle_id` vuoto si tocca da un piano. **E le schede di
palestra dell'atleta** spuntate nel modulo (V193, `macro_cycle_cards`) prendono il posto delle sue palestre in
`MixedWeeks.withCards`, lette da `SessionLoads.ofCards`: una scheda non si divide e non si riscrive mai. **Una scheda può avere il
suo giorno** (29/12, `GymDays`, V310): le righe di un piano possono avere due volte la stessa scheda, quindi si contano le righe e non le schede, e
chi scrive o sposta le settimane le rilegge con il loro giorno (`MixedWeeks.offItsDay`, `NextCard`). **E quello che l'atleta ha
scritto per cambiare il piano** (05/11, dal 28/12 sotto la proposta) lo tiene il piano come `PlanWishes` (V205) e lo paga `MixedWeeks.wishCost`: una
regola nuova che viene dalle parole è un costo lì (nei blocchi verso una gara uno scambio di giorni in `ProgrammeWriter.wished`), e le
parole le legge solo `PlanNoteReader`, una volta. Una chiave nuova delle parole passa da `PlanFromAnswers.takenBy`, che dice quali piani
la tengono, e da `PlanNoteSaid.of`, che guarda se la settimana mostrata la tiene davvero (`held`): senza, la pagina scrive una spunta su
qualcosa che non è cambiato (28/12). **E un test vale come la seduta del suo giorno** (05/11): un piano non scrive sul giorno
di un test o di una gara che non sono suoi (`PlanTests.ofOthers`), un test della sua disciplina è una seduta fissata, e il
riorganizzatore sul giorno di un test lascia solo la sua seduta (`WeekRearranger.Ask#tests`). **E il test di forza apre la sua
scheda** (06/11): una per atleta, `StrengthTestCard`, riconosciuta dal segno di V211 e mai dal nome, scritta da
`createBuilderPlans` la prima volta e riusata dopo; `PlanCalendar.giveTheTestItsCard` la mette sulla palestra del giorno del
test prima di salvare le righe, e `StrengthTestLoads` non le propone i carichi del test. Non è una palestra del piano: il modulo non la offre, il server
la rifiuta e `cardsOf` la ignora (06/11). **E un piano nuovo si propone prima di scriversi** (06/11, `PlanProposals`): la
stessa `create`, in una transazione che si annulla, con le settimane lette da `PlanCalendar.week`; una regola nuova della creazione
vale da sola anche per la proposta, e niente di quello che `create` fa deve uscire dal database prima del commit. **E il no
dell'atleta su due palestre uguali di fila** pesa `MixedWeeks.ALIKE_SAID_NO`, più di ogni regola di carico (06/11). **E nel calendario il test segue la sua seduta** (06/11): spostata
dall'agenda la seduta della sua disciplina, la data «Test» va con lei (`AthleteEventService.testsFollow`); chi sposta sedute in
un modo nuovo decide se il test le segue. **Dall'11/12 lo chiede anche `WeekRearrangementService.apply`** («Riorganizza», la chat,
il mattino, «Annulla»): il test restava sul venerdì da cui la sua palestra era partita (`TheTestFollowsItsSessionIT`). **E un test rimesso in piano va al posto di una seduta dura, dove non si scontra con niente** (26/12, `TestPlacement`, per ogni
disciplina): i conflitti sono quelli dei piani (`MixedWeeks.clashes`, letti da `clashCost`, la stessa regola di `cost`). Una strada
nuova che propone un test in un giorno passa da lì. **E un test ha sempre la sua seduta**
(11/12, Luca: *«Il test VALE come una seduta!»*): chi scrive o sposta una data «Test» passa da `AthleteEventService.add`/`change`,
che gliene danno una se il giorno non ne ha (`giveTheTestItsSession`); una strada nuova che scrive un test fa lo stesso. **E una seduta chiusa da un'altra scheda non è quella prevista** (12/12): il coach legge la scheda eseguita, e il test di forza chiuso da una palestra che non è il test (`StrengthTestCard.isTheTest`) non è fatto - né nelle sedute di oggi (`ScheduledSessions.ranInstead`) né come risultato collegato (`StrengthTestCard.notRunBy`); chi dice al modello che una seduta è fatta guarda cosa l'ha chiusa. **E le settimane non si
dispongono da sole** (05/11): le sedute dure stanno ad almeno `ProgrammeWriter.HARD_DAYS_APART` giorni anche fra la domenica e
il lunedì (`ProgrammeWriter.spacedFrom`, `MixedWeeks.acrossTheWeek`), e il test d'inizio è la prima seduta che il piano scrive
davvero, non la prima di un giorno già occupato (`StartTest.of(…, taken)`, `MixedWeeks.withTests`). **E un test della disciplina nei
60 giorni prima dell'inizio, di qualunque piano, vale come il test d'inizio** (07/11, `PlanTests.recentlyDone`): chi legge i test
fatti per un piano nuovo non li filtra sul piano. Una regola nuova di allenamento è una costante in `PlanWriter` con il
perché accanto e una riga in `APlanWritesEveryWeekTest`, che prova le regole su ogni scopo, disciplina e
numero di sedute; la progressione della corsa e del trail (scale delle sedute dure, scarico, lungo, recupero, medio,
cammina-corri: `PlanWriter.coached`, 20/12) ha le sue in `AGeneralPlanReadsLikeACoachsTest`, come i blocchi gara in
`ARaceBlockReadsLikeACoachsTest`; **corsa e trail nello stesso piano sono una settimana di corsa sola** (`MixedWeeks.runsTogether`,
29/12), e una regola sulle corse chiede `SportType.isRun()`, mai `== RUNNING`; una seduta nuova è una voce di `PlanWriter.Workout` con la sua chiave nelle due lingue
(la prova rifiuta una voce che nessun piano scrive). **Un piano fatto di schede** (V150; dal 02/11 non se ne crea uno nuovo, una strada sola: restano quelli che ci sono) non ha generatore: le sue righe le scrive
`PlanCalendar.writeSchedules` dalla settimana tipo, i giorni con una seduta da fare d'altro - scritta a mano compresa - si
saltano e si contano (`ScheduleWeeks`), e la gara scarica con `LoadGrowth`. Un piano di schede non passa mai da `PlanWriter`
né da `merge`. Tiene in calendario al più quattro settimane (`PlanCalendar.WINDOW_DAYS`): il resto lo aggiungono la notte e
l'apertura della home (`SchedulePlanService.topUp`, sotto il lucchetto della riga). Riscrivere toglie solo le sedute da fare
non toccate: chi cambia una seduta in un modo nuovo (un metodo di `PlannedSession`) la segna `touched`, o «Modifica il piano»
gliela riscrive sopra.

**Cosa carica una seduta lo dice `SessionLoads`, e solo lui** (31/10): i distretti dai muscoli del catalogo o dalla lettura
del nome, con le soglie scritte lì e le loro fonti; una seduta senza scheda dal suo tipo. L'avviso delle gambe pesanti
(`HeavyLegs`), il riorganizzatore (gambe e busto), il blocco del coach (`ScheduledSessions`) la leggono da lì: una regola di
compatibilità nuova è un distretto o una soglia lì, non un elenco di nomi di esercizi altrove. E quello che il coach legge di
una scheda - esercizi, note, andamento (`ExerciseTrends`) - lo conta Java: il modello cita, non ricalcola. **Anche che scheda è**
(02/11): forma, scopo e se è pesante li dice `SessionLoads.ofCards`, con le regole di Luca, e chi li mostra usa le sue chiavi.

**Uno sport «Altro» carica quello che dice la lettura del suo nome, e chi conta chiede a `NamedSports`** (14/11, il motocross
di Luca letto «leggero per le gambe»: *«è tutto tranne un carico leggero per le gambe, è devastante»*). Il nome si legge una
volta per atleta (`SportNameReader`, corsia del servizio, vocabolario chiuso di `SportLoad`; V233) e da lì lo usano i
distretti (`SessionLoads.ofSession(sport, kind, named)`), le zone di un dolore (`PainAdaptation.loadedBy(SportLoad)`, derivate
dai distretti), il MET (`NamedSports.metOf`, dopo le parole che Java conosce) e la condizione. Un conto nuovo che dipende
dallo sport e incontra `OTHER` (anche la settimana di un piano, dal 01/01: `SportLoad.inAPlan`, e senza lettura conta pesante) passa il nome a `NamedSports` - il `sportName` di una seduta, o il titolo di un allenamento
solo se l'ha scritto l'app (`NamedSports.namedByTheAthlete`: mai il titolo di un'attività importata, che è testo del fornitore
o una frase dell'atleta e non va al modello) - invece di fermarsi a `SportType`: senza lettura resta la regola del 09/11, come la corsa, e la lettura si chiede da sola
(`OtherSportNamed`). `NamedSports` sta sotto agli strumenti del coach e non conosce il modello. **La stessa lettura dice se lo sport si misura in
distanza** (15/11): la pagina dal vivo di quella seduta usa il GPS, e i km di un «Altro» si salvano solo se lo dice il server,
dalla seduta dell'indirizzo (`PlannedSessionService.measuredByDistance`), con il tetto di `LiveWorkoutService.FASTEST_NAMED_MPS` -
mai un campo del corpo del telefono. E al modello non arrivano
mai insieme una consegna («giudicalo tu») e un numero di Java che la contraddice: ha creduto al numero.

**Un allenamento di Hyrox, CrossFit o OCR è una riga del catalogo, non codice** (24/11, DA-FARE §108). Per questi sport una
seduta è un allenamento intero, e viene da `catalogo/allenamenti.json` (`WorkoutCatalog`), dove ognuno ha tre
versioni per livello con i movimenti del catalogo degli esercizi per id: ne vengono i modelli di «Nuovo circuito» e le
sedute di Hyrox e di CrossFit di un piano (`CatalogSessions` sceglie, `CatalogCards` ne tiene la scheda, una per
allenamento e livello, riconosciuta da `from_workout`). Un allenamento nuovo, o un numero corretto, è una riga
del file: le regole le controlla l'avvio (un file sbagliato non fa partire l'applicazione, quindi `TheWorkoutCatalogTest` prima
del push), i blocchi li scrive `WorkoutBlocks`, e la pagina che Davide rilegge (`docs/prodotto/CATALOGO-ALLENAMENTI.md`) si
copia da `target/` quando `TheWorkoutCataloguePageIsCurrentTest` va rossa. **Un blocco di Hyrox nomina una stazione o un
esercizio, uno di CrossFit o di OCR (dal 03/12) un esercizio del catalogo** (V251, `TrainingPlanBlock.NAMES_AN_EXERCISE`): un esercizio che è una
stazione è la stazione, e il nome di un esercizio non si copia mai - lo dà il catalogo a chi legge. Gli allenamenti di Hyrox
«al posto delle stazioni» (`standIn`) li riceve solo chi non ha la palestra completa (`CatalogSessions.Where`). Il livello di Hyrox viene dal
tempo (`PlanWriter.hyroxLevel`), quello di CrossFit da «Cosa alleni», e chi non l'ha detto è un principiante. **Nell'Hyrox i
chili di una stazione non stanno nel file**: lo sforzo è una parola, e i chili li scrive `WorkoutBlocks.raceKg` (categoria
Open, dal sesso del profilo; leggero due terzi, pesante il 110%; senza il sesso, le parole). Un esercizio che non è una
stazione dice i suoi chili nel file, come nel CrossFit. **Dal 03/12 ripetizioni e chili vanno nei loro campi** (V272,
`BlockRow.loaded`), mai nel testo del passo: nel passo resta solo quello che non è un numero. Un blocco li prende solo se
`TrainingPlanBlock.takesLoad` lo dice (una stazione con un carico, un esercizio), e il salvataggio li butta sugli altri; **una
stazione tiene solo le sue caselle** (`HyroxStation.takesAmount`, `takesReps`, `takesKilos`, `takesPace`, 03/12), e **l'Hyrox e
l'OCR non hanno recupero** (`TrainingPlanBlock.WITHOUT_RECOVERY`; il CrossFit lo ha a tempo, `RECOVERS_BY_TIME`): una regola nuova
su cosa ha un blocco va lì, e vale per il salvataggio, il catalogo e la pagina insieme.
**Nel CrossFit li dice il file**, donne e uomini (`kg`), e «di gara» lì non si dice. Un AMRAP e un EMOM si scrivono con i
blocchi che ci sono (`WorkoutBlocks`): mai un blocco dentro a un blocco.

**Una seduta del piano senza scheda la riceve al primo «Inizia»** (04/12, `PlannedSessionCards`): la nota si rilegge sui
messaggi `planWorkout.*` (le due lingue) e ne escono i blocchi. Quindi **un messaggio `planWorkout.*` cambiato è una scheda che
non nasce più** per le note già scritte con la frase di prima: chi lo cambia lascia la frase di prima in `planWorkout.<seduta>.before`
(nelle due lingue; `read` la cerca dopo quella di adesso, dal 16/12 per il test di corsa), guarda `APlannedSessionGetsItsCardTest`, e un
allenamento nuovo di `PlanWriter.Workout` che si esegue a blocchi ha il suo caso in `PlannedSessionCards.rows`.

**Una scheda di palestra la progetta il coach, e Java controlla i fatti** (28/11; fino ad allora la impostava Java -
`GymSkeleton`, quattro candidati per spazio - e il modello sceglieva: il goblet squat come fondamentale di un intermedio, i
piegamenti al posto della panca per chi corre. Luca: *«è il modello che deve progettare la scheda»*). Una strada sola,
`GymDesigner`, per la creazione guidata, la chat e le schede dentro un piano: chi apre un
ingresso nuovo costruisce un `GymBrief` e chiama `GymBuilder.propose`, non un secondo scrittore. **Le schede dentro un piano hanno
il loro `GymBrief` dal 30/11**: dal 28/12 lo scrive `PlanFromAnswers.gymOf` dalla ragione del piano, dal livello, dal luogo del profilo
e dalle parole dette sotto la proposta, il brief viaggia nella richiesta (`PlanBookService.Gym.asked`) e `GymBuilder.writeForAPlan` lo
adatta con `GymBrief.forThePlan(count)` - le volte e i giorni sono quelli del piano, e «Una sola» non c'è; senza risposte
resta `GymBrief.forAPlan`. **Le regole di
allenamento stanno in `MODULO-PALESTRA.md`** (dal 21/12; fino ad allora in `GymRules.TEXT`), date al coach come contesto con il
nucleo (`TrainingGuide.gym`; *«queste regole devono essere mantenute, ma devono essere passate come contesto all'IA che fa la
scheda»*): una regola nuova di palestra, o una dose che Davide cambia, è una frase lì, non una tabella in Java. I numeri che
devono reggere li tiene `GymCardCheck`: serie da 2 a 4 e 5 sul primo esercizio, al più 7 esercizi e 8 da 75 minuti, le
ripetizioni a intervallo («8-12»). **E un atleta avanzato o esperto in palestra chiede prima** (21/12, `GymCatalogue.ASKS_FIRST`):
gli esercizi che nomina o sceglie tornano anche se un dolore, un infortunio o la spalla li toglieva, e una strada nuova che
filtra il catalogo per un dolore passa da `allowedFor` con gli id chiesti. **Java toglie e controlla solo fatti, mai giudizi**: prima, dal
catalogo, quello che per l'atleta è impossibile (`GymCatalogue`: il luogo; per un dolore, dal 01/12, ogni esercizio della zona da 6 in su e il solo lavoro pesante da 3 a 5 o
per un infortunio - le fasce della schermata della seduta, `GymPain.Proposal` -; la spalla; il livello non
filtra); dopo, sulla risposta, che ogni id sia fra i permessi, una volta per scheda e non fra i rifiutati
(`GymCardCheck`), e i numeri dentro le misure. Un esercizio che non va si richiede al coach, solo quello, al più
`GymDesigner.REPAIRS` volte; quello che resta sbagliato esce dalla scheda **senza una riga all'atleta** (Luca: *«un coach
non ti direbbe mai una cosa del genere»*), solo nel registro. **Non c'è una scheda di ripiego**: senza il coach la pagina lo
dice e si riprova. **E le parti del corpo nominate e i numeri chiesti** (04/12): il coach li dice (`zones`, `asked`), Java rifiuta un esercizio fuori dalle zone e mette le serie e il recupero chiesti in `finish`; e una proposta si rifà con `GymDesigner.revise`, mai con un secondo scrittore. **E gli esercizi che l'atleta chiede ci sono per forza** (04/12, un
tester: chiesti cinque della parte alta, ricevuto un «Total body»): il coach li dice in `wanted`, e dal 21/12 il server legge da sé i nomi del catalogo nelle parole (`ExerciseCatalog.namedIn`,
`GymCardCheck.withNamed`: il coach, per un referto, ne aveva lasciati fuori tre), `GymCardCheck.missing` li
cerca, il coach è richiamato a metterli e poi li mette Java (`withEveryAsked`), e il taglio ai minuti non li tocca; chi
legge la foto di una scheda ragiona a `app.ai.reasoning.cards`, alto; chi progetta a `app.ai.reasoning.cards-design`, medio dal 05/12, con un tetto suo più alto (ad alto il ragionamento riempiva il tetto e la scheda arrivava a metà). Più schede si progettano insieme (05/12, `GymDesigner.inParallel`): uno scheletro, poi una chiamata per gruppo in parallelo; il nome, il giorno e dal 23/12 **gli esercizi** li dice lo scheletro, e una regola nuova della settimana va nella sua richiesta, non in quella delle parti, che non si vedono fra loro. **E le schede di una settimana si controllano insieme** (23/12, Luca: *«Gambe ogni giorno per uno che fa anche corsa nel piano?»*; `GymCardCheck.faults`): le gambe in al più due schede per chi fa uno sport di gambe, **nessun esercizio in due, per tutti e senza chiederlo** (Luca: *«Esercizi diversi di default»*: niente eccezioni per un metodo o per un esercizio nominato, conta solo il numero che dice l'atleta), e quello che l'atleta dice della settimana (`opens`, `closed`, `times`, i campi di `GymDesigner.READ_FROM_THE_WORDS`: uno nuovo va lì, e nel contratto, o una delle tre strade lo perde). Un motivo con `mayStay` lo cambia il server alla fine e non fa partire una chiamata; gli altri escono dalla scheda. Chi scrive schede per un piano passa da `PlanBookService.gymAskedOf`, che dice al coach gli altri sport della settimana. **E una scheda sola in due metà** (05/12 sera, `GymDesigner.inParts`, dietro `app.ai.cards.single-in-parts`): ogni strada storta torna alla chiamata sola, e una revisione è sempre una chiamata sola. **Lo scheletro di una scheda sola ragiona a `app.ai.reasoning.cards-skeleton`, basso (06/12)**: una chiamata che sceglie esercizi passa da `ask` senza livello, cioè a medio, e dal 23/12 è così anche per lo scheletro di più schede. **La barra dell'attesa è `GymProgress`**: un passo nuovo di `GymDesigner` lo dice alla barra (`GymProgress.current()`), o la barra resta ferma sul passo prima, e una cosa nuova che fa davvero la dice con `say` (18/12: la riga sopra la barra, mai una frase a tempo); e chi chiama il modello per le schede passa da `ask`, che scrive tempo e token nel registro. **E le palestre di Myono per un piano si scrivono alla proposta** (16/12, `PlanCardDrafts`) e il sì salva quelle viste
(`GymBuilder.saveForAPlan`): una strada nuova che le scrive alla conferma le paga due volte. **E la proposta della creazione guidata è un lavoro sul server** (05/12, `GymProposals`): la richiesta la avvia e la pagina la riprende; una strada nuova che chiede una proposta lunga dalla pagina passa da lì, non aspetta nella richiesta. Il modello non scrive mai un carico, e il riscaldamento lo scrive Java (`plan.fixed.warmUp`). Il testo
del catalogo per il coach è lo stesso, byte per byte, per chi è nello stesso luogo senza dolori: è quello che il fornitore
tiene in cache, quindi niente dell'atleta va in `GymCatalogue.Allowed.promptBlock`. Le regole si provano con atleti tipo
letti da un personal trainer, non con una prova che fissa gli esercizi (DECISIONI 2026-11-28 (9)). **E la settimana di palestra di chi
fa anche uno sport di gambe è equilibrata** (28/12, i tester: *«pochissimo upper e quasi tutti esercizi di catena cinetica posteriore»*;
`GymCardCheck.outOfBalance`): la parte alta almeno quanto le gambe, sempre qualcosa per i quadricipiti, glutei e femorali al più metà. Una
regola così si chiede prima al coach (`Reason.balance`) e poi la tiene il server (`balanced`), mai sulle schede dell'atleta. **E le gambe ci sono** (01/01, Davide: *«Non mette mai gambe»*; `lacksLegs`): un tetto scritto senza il suo
minimo si legge anche come zero, quindi chi scrive un «al più» per il modello scrive anche quanto è il meno.

**Quanto è recuperato un muscolo lo dice `MuscleRecovery`, in Java** (22/12, la sagoma della Home di Vetro): le serie fatte per gruppo
(`MuscleWork.sets`, gli stessi esercizi e gli stessi pesi della mappa dei muscoli), che scendono a zero in 48 ore sui gruppi grandi e in
36 sui piccoli - *«Muscolo grande 48 ore, piccolo 36»*, tempi di Luca. **Un allenamento senza serie si stima dai minuti**
(`MuscleRecovery.estimated`) e si divide per sport (`MuscleWork.worked`): numeri scelti da Claude e confermati da Davide (23/12), e stanno solo
lì; uno sport nuovo non compila finché non li dice. I DOMS, i dolori e gli infortuni li legge da dove li leggono i coach
(`OpenInjuries.marks`, gli stessi di `hurting`), mai da una lista sua. **Dal 23/12 un infortunio sta dove l'ha letto il coach**
(`AthleteInjury.placeRead`, V300: il posto e il lato che `InjuryCadenceReader` scrive con la cadenza e la natura, da `BodyPlace`), e
solo il disegno lo usa: cosa una seduta toglie resta deciso dalle zone (`zones()`, `hurting`). Un posto nuovo si aggiunge a
`BodyPlace`, al `CHECK` in una migrazione, a `RecoveryFigure.PLACES` e alle due lingue (`RecoveryFigureTest.everyPlaceIsSomewhere`). Il coach non legge questa sagoma: un numero che la usasse in un consiglio è una
regola di allenamento, e la decide Davide.
