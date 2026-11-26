package app.myono.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.stereotype.Service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.GymBrief;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;
import app.myono.model.AthleteGoal;
import app.myono.model.GymFocus;
import app.myono.model.GymSplit;
import app.myono.model.SportType;

/**
 * Writes the gym schedule for an athlete who has not got one.
 *
 * <p>Reported from the setup: the application asked for a schedule and offered two ways to supply one —
 * photograph the sheet you already train from, or type it in. Somebody who has never had a schedule can
 * do neither, and "gym" in a plan is then a word with no session behind it: the tracker has
 * nothing to tick, the coach has nothing to reason about, and the athlete is stuck at the one question
 * they came to the application to have answered.
 *
 * <p>So the coach writes it. One schedule per training day, named for what it trains, with exercises,
 * sets, reps and rests — the same shape a photographed schedule produces, so everything downstream is
 * the code that already existed: {@link GymExercisesJson} reads it and
 * {@link TrainingPlanService#appendScanned} writes it.
 *
 * <p><b>No weights.</b> The reply is asked to leave every load empty, and the reason is not caution
 * about the model: nobody — human coach included — can name the weight a stranger should press. A number
 * on the card is one the athlete will try, so the schedule gives the movement, the reps and the rest,
 * and the loads are theirs to fill in on the first session. Anything the model sends anyway is stripped
 * here - see {@code withoutWeights}, which exists because a stub that ignored the rule put 30 kg on a
 * shoulder press.
 *
 * <p>How many days: what the athlete asks for, defaulting to the strength sessions a week they declared
 * — which is the figure the plans are also built from, so the schedule and the plan agree about
 * how often they train. Capped at {@link #MOST_DAYS}, because a reply naming twelve days would be twelve
 * schedules to delete by hand.
 *
 * <p>One interaction from the athlete's daily allowance, like every other call to the model. Nothing
 * throws: every failure comes back as a message key the page can show.
 */
@Service
public class GymPlanWriter {

    private static final Logger log = LoggerFactory.getLogger(GymPlanWriter.class);

    /**
     * The most training days one request may produce, and the most it may be asked for: the builder's
     * ceiling ({@link GymBrief#MOST_DAYS}), kept in one place.
     */
    public static final int MOST_DAYS = GymBrief.MOST_DAYS;

    /** What to ask for when the athlete has declared no weekly figure of their own. */
    public static final int DEFAULT_DAYS = 3;

    /**
     * Enough for six days of exercises in compact JSON; a truncated reply is unparseable.
     *
     * <p>Raised from 2500 when the reply started carrying a summary per day and a how-to note per
     * exercise: six days of eight exercises is about fifty notes, and a reply cut halfway through
     * one of them parses as nothing at all. It is the one number here that turns into money —
     * output tokens are what a long reply costs — so it is a ceiling for the worst case, not a
     * target: a single-day request, which is what the creation wizard asks for, still answers in
     * a few hundred.
     */
    private static final int MAX_REPLY_TOKENS = 4200;

    /** Matches {@code training_plans.name}. */
    private static final int MAX_DAY_NAME = 120;

    private final CoachClient coach;
    private final AiBudgetGuard budget;
    private final AthleteLanguage language;
    private final UserService users;
    private final TrainingPlanService plans;
    private final ObjectMapper json;
    private final AthleteClock clock;
    /** Il ritratto completo dell'atleta, lo stesso di chi scrive la settimana (03/10). */
    private final AthletePortrait portrait;

    /** What checks every answer before the athlete reads it (see CoachTopicPolicy#screen). */
    private final CoachTopicPolicy topicPolicy;
    private final SecondCheck secondCheck;

    public GymPlanWriter(CoachClient coach, AiBudgetGuard budget, AthleteLanguage language, UserService users, TrainingPlanService plans,
            ObjectMapper json, AthleteClock clock, CoachTopicPolicy topicPolicy,
            SecondCheck secondCheck, AthletePortrait portrait) {
        this.topicPolicy = topicPolicy;
        this.secondCheck = secondCheck;
        this.portrait = portrait;
        this.clock = clock;
        this.coach = coach;
        this.budget = budget;
        this.language = language;
        this.users = users;
        this.plans = plans;
        this.json = json;
    }

    /** Whether the button is worth drawing: some deployments have no model configured. */
    public boolean isAvailable() {
        return coach.withoutTools().isPresent();
    }

    /**
     * How many days to offer by default: the athlete's own declared strength sessions a week.
     *
     * <p>Their figure rather than a guess, because it is the same one the plans are built from.
     * A schedule of four days for somebody who told us they train twice would have them either training
     * twice as much as they intended or leaving half of it unopened.
     */
    public int suggestedDays(UUID userId) {
        for (AthleteDiscipline discipline : users.getDisciplines(userId)) {
            if (discipline.sport() == SportType.STRENGTH && discipline.weeklySessions() != null) {
                return Math.max(1, Math.min(MOST_DAYS, discipline.weeklySessions()));
            }
        }
        return DEFAULT_DAYS;
    }

    /**
     * Asks the coach for a schedule and stores it.
     *
     * @param userId   whose schedule
     * @param intoPlan an existing schedule to put the first day into, or null to create all of them.
     *     It keeps its name AND anything already in it - the coach's exercises are appended, not a
     *     replacement - so a caller handing over a schedule that is not empty must have asked the
     *     athlete first. This is what lets the button sit on a schedule they have already named.
     * @param days     how many training days, clamped to 1..{@link #MOST_DAYS}
     * @param split    la divisione che l'atleta ha scelto, o {@link GymSplit#COACH_DECIDES}
     * @param focus    il tipo di scheda che vuole ottenere, o {@link GymFocus#COACH_DECIDES}
     */
    public Written write(UUID userId, UUID intoPlan, int days, GymSplit split, GymFocus focus) {
        Draft draft = draft(userId, days, split, focus);
        return draft.failed() ? Written.problem(draft.errorKey())
                : store(userId, intoPlan, draft.days());
    }

    /**
     * Generates and validates gym cards without touching the athlete's schedules.
     *
     * <p>This is the conversational coach's proposal phase. The exact exercises are serialised as a
     * pending action and shown to the athlete; only a later, explicit confirmation calls
     * {@link #applyDraft}. The external provider wait deliberately happens outside a transaction.
     */
    public Draft draft(UUID userId, int days) {
        return draft(userId, days, GymSplit.COACH_DECIDES);
    }

    /** La stessa, con la divisione che l'atleta ha scelto. */
    public Draft draft(UUID userId, int days, GymSplit split) {
        return draft(userId, days, split, GymFocus.COACH_DECIDES);
    }

    /**
     * La stessa, con anche il tipo di scheda. Il builder delle schede non passa più di qui dal 05/10: scrive dal
     * catalogo ({@link GymPlanFromCatalog}), e la sua strada vecchia è stata tolta (Luca: «toglila subito»).
     */
    public Draft draft(UUID userId, int days, GymSplit split, GymFocus focus) {
        int wanted = Math.max(1, Math.min(MOST_DAYS, days));
        // Prima di ogni altra cosa, e non dentro al prompt: una divisione che i giorni non
        // reggono non e' quella divisione, e chiederla al modello vuol dire farsi inventare
        // qualcosa. Spinta/trazione/gambe in due giorni e' full body con un nome sbagliato.
        GymSplit asked = (split == null ? GymSplit.COACH_DECIDES : split).orSomethingThatFits(wanted);

        ChatClient client = coach.withoutTools().orElse(null);
        if (client == null) {
            return Draft.problem("plan.write.error.unavailable");
        }
        AiBudgetGuard.Refusal refusal = budget.checkAllowance(userId);
        if (refusal != null) {
            return Draft.problem(switch (refusal) {
                case TOO_FAST -> "plan.write.error.tooFast";
                case DAILY_CAP_REACHED -> "plan.write.error.dailyCap";
                case SYSTEM_BUSY -> "plan.write.error.busy";
                // Un tetto del piano (lotto 4): una frase sola, che dice quando torna.
                case PLAN_DAY_REACHED, PLAN_WEEK_REACHED, PLAN_MONTH_REACHED, PHOTOS_DAY_REACHED,
                        PHOTOS_WEEK_REACHED -> refusal.planMessageKey();
            });
        }
        if (!budget.tryAcquireCallSlot(userId)) {
            return Draft.problem("plan.write.error.busy");
        }
        // The gate that decides, as one step under the athlete's lock: the pre-check above is
        // for the fast refusal and its message. Security audit of September 2026, M-7.
        AiBudgetGuard.Reservation reservation = budget.reserve(userId, "gym-plan");
        if (reservation.refused()) {
            budget.releaseCallSlot(userId);
            return Draft.problem("plan.write.error.busy");
        }
        UUID callId = reservation.callId();

        String reply;
        try {
            ChatResponse response = client.prompt()
                    .options(ChatOptions.builder().maxTokens(MAX_REPLY_TOKENS))
                    .system(language.instructionFor(userId) + instructions(wanted) + SecureCoachPrompt.HOW_MYONO_DECIDES
                            + SecureCoachPrompt.HEALTH_BOUNDARY)
                    .user(contextFor(userId, wanted, asked, focus))
                    .call()
                    .chatResponse();

            budget.recordSpend(callId, response);
            reply = ModelReply.text(response);

        } catch (RuntimeException e) {
            log.warn("Writing a gym schedule failed for user {}: {}", userId, e.toString());
            return Draft.problem("plan.write.error.providerDown");
        } finally {
            budget.releaseCallSlot(userId);
        }

        if (!topicPolicy.passes(reply, "gym plan writer")
                || !secondCheck.passes(userId, reply, "gym plan writer")) {
            return Draft.problem(CoachTopicPolicy.WITHHELD_KEY);
        }
        List<Day> written = parse(reply, wanted);
        if (written.isEmpty()) {
            return Draft.problem("plan.write.error.notUsable");
        }
        return new Draft(List.copyOf(written), null);
    }

    /**
     * Applies a previously generated draft as new cards, all or nothing.
     *
     * <p>The draft is validated again by {@link TrainingPlanService}; in particular all model
     * weights are removed at the final write boundary too.
     */
    public Written applyDraft(UUID userId, List<Day> days) {
        List<TrainingPlanService.CoachPlanDraft> drafts = days == null ? List.of() : days.stream()
                .map(day -> new TrainingPlanService.CoachPlanDraft(day.name(), day.exercises()))
                .toList();
        return plans.createCoachPlans(userId, drafts)
                .map(result -> new Written(result.plans(), result.exercises(), null))
                .orElseGet(() -> Written.problem("plan.write.error.notUsable"));
    }

    /**
     * Puts the days into the athlete's schedules.
     *
     * <p>The first day goes into the schedule they were looking at, when there is one: they named it,
     * and replacing that name with the coach's would be the application overwriting a decision. Every
     * other day becomes a new schedule with the name the coach gave it.
     *
     * <p>Each day is written through {@link TrainingPlanService}, which is the only thing in the
     * application that writes an exercise — so the rests are filled in from the reps exactly as they are
     * for a photographed schedule, and the ceiling on how many schedules an account may hold is the same
     * ceiling.
     */
    private Written store(UUID userId, UUID intoPlan, List<Day> days) {
        if (intoPlan == null) {
            return applyDraft(userId, days);
        }
        int exercises = 0;
        int stored = 0;
        for (int index = 0; index < days.size(); index++) {
            Day day = days.get(index);
            UUID target = index == 0
                    ? intoPlan
                    : plans.create(userId, day.name(), app.myono.model.SportType.STRENGTH).orElse(null);
            if (target == null) {
                // At the account's schedule ceiling. What has been written stays; the page says how
                // many days arrived, so an athlete who asked for six and got four can see it.
                log.info("Stopped writing schedules for user {} at the plan limit", userId);
                break;
            }
            exercises += plans.appendScanned(userId, target, day.exercises());
            stored++;
        }
        log.info("Myono wrote {} gym schedule(s) with {} exercises for user {}",
                stored, exercises, userId);
        return new Written(stored, exercises, null);
    }

    /** The contract. JSON, because the answer becomes rows in a table the tracker reads. */
    private static String instructions(int days) {
        return app.myono.util.TextTemplate.fill("""
                You are the athlete's coach, writing them a GYM SCHEDULE they do not have yet. It goes
                straight into the application as their training cards, so it has to be usable as it is.

                ANSWER WITH JSON AND NOTHING ELSE. No prose before or after, no code fences.

                {"days":[{"name":"Spinta","summary":"...","exercises":[
                  {"name":"Panca piana","notes":"...",
                   "sets":[{"reps":"8","weightKg":null,"restSeconds":90}]}]}]}

                THE RULES.

                1. EXACTLY %d day(s), in the order they should be trained. Each is one session in the
                   gym, with a short name saying what it trains - "Spinta", "Gambe", "Full body". Not
                   "Giorno 1": the athlete picks the card by its name when they walk in.
                2. NEVER GIVE A WEIGHT. Leave "weightKg" null on every set, always. You do not know
                   what this person can lift, and a number on the card is one they will try. They fill
                   the loads in on the first session.
                3. "4x8" means four sets of eight: write four set objects, not one.
                4. "reps" is text, because a schedule writes "8", "8-10", "max", "30s per side".
                5. "restSeconds" is a whole number of seconds, from 60 to 300 in steps of 30 (60, 90, 120...
                   300). Give one for every set: it is what the
                   tracker's countdown between sets runs on.
                6. Five to eight exercises a day, compound movements first while they are fresh.
                7. Match what they are training for and how often they train, both given below. A
                   split for four days a week is not the same schedule as one for two.
                8. Only equipment an ordinary gym has. No specialist machine unless it is the only way
                   to train the movement.
                9. "summary" is two or three sentences on the session you just wrote: what it
                   trains, why these exercises and this order for THIS athlete, and what to watch
                   for. Not a description of the sport - a reason for the card in front of them.
                   Under 400 characters. Never name a weight here either.
               10. "notes" is HOW TO PERFORM that exercise: the set-up, the movement, the one thing
                   people get wrong. One or two sentences, under 260 characters, addressed to the
                   athlete. This schedule is for somebody who has never had one, so it is also the
                   first time they do these movements: an exercise name with nothing beside it
                   sends them to look it up somewhere this application does not control.
               11. Write everything - names, summary and notes - in the athlete's language.
                """, days);
    }

    /** What the coach needs to know about this athlete to write them a schedule. */
    private String contextFor(UUID userId, int days, GymSplit split, GymFocus focus) {
        StringBuilder text = new StringBuilder();

        // First, because it is the part that rules exercises out. Everything below is what the
        // athlete can do; this is what they cannot.
        IntakePrompt.appendTo(text, users.getIntake(userId));
        // Il ritratto completo (03/10, lotto F): chi e' - eta', sesso, peso, stile di vita, quello che
        // allena -, le abitudini e le note, gli infortuni aperti e guariti da poco, le date segnate (una
        // scheda di dodici settimane deve sapere della gara a sei), le ultime due settimane di sedute,
        // il volume, il peso, il recupero, il check-up, i record, e i carichi per esercizio delle schede
        // in corso. Prima qui c'erano l'eta' e il peso, le note e gli infortuni: la scheda si scriveva
        // senza sapere quanto l'atleta solleva.
        portrait.appendTo(text, userId, clock.today(userId), clock.zoneOf(userId));

        text.append("\nDAYS IN THE GYM PER WEEK: ").append(days).append('\n');

        // La divisione che l'atleta ha chiesto, quando ne ha chiesta una. Sotto ai giorni perche'
        // si legge insieme a loro: quattro giorni full body e quattro giorni di spinta/trazione/
        // gambe sono due schede diverse a parita' di tutto il resto.
        if (split != null && split.instruction() != null) {
            text.append("HOW THEY WANT THE DAYS SPLIT: ").append(split.instruction()).append('\n');
        }
        // A cosa serve la scheda, che e' una domanda diversa da come sono divisi i giorni: quattro
        // giorni sopra/sotto per mettere massa e quattro giorni sopra/sotto per tornare in forma
        // hanno la stessa forma e non le stesse ripetizioni ne' gli stessi recuperi - i due numeri
        // che l'atleta non si corregge da solo dopo.
        if (focus != null && focus.instruction() != null) {
            text.append("WHAT THEY WANT FROM IT: ").append(focus.instruction()).append('\n');
        }

        List<AthleteGoal> goals = users.getGoals(userId);
        text.append("\nWHAT THEY ARE TRAINING FOR: ");
        text.append(goals.isEmpty() ? "not stated - write a balanced full-body schedule"
                : goals.stream().map(goal -> goal.name().toLowerCase(Locale.ROOT))
                        .collect(java.util.stream.Collectors.joining(", ")));
        text.append('\n');

        // The other disciplines matter as much as the gym ones: somebody running 40 km a week should
        // not be given a leg day heavy enough to cost them their long run.
        List<AthleteDiscipline> declared = users.getDisciplines(userId);
        if (!declared.isEmpty()) {
            text.append("\nEVERYTHING ELSE THEY TRAIN IN A WEEK - leave room for it:\n");
            for (AthleteDiscipline discipline : declared) {
                if (discipline.sport() == SportType.STRENGTH) {
                    continue;
                }
                text.append("- ").append(discipline.sport().name().toLowerCase(Locale.ROOT));
                if (discipline.weeklyKm() != null) {
                    text.append(": ").append(discipline.weeklyKm().stripTrailingZeros().toPlainString())
                            .append(" km a week");
                } else if (discipline.weeklySessions() != null) {
                    text.append(": ").append(discipline.weeklySessions()).append(" sessions a week");
                }
                text.append('\n');
            }
        }
        return text.toString();
    }

    /**
     * Quello che l'atleta ha detto al builder, scritto per il modello: i giorni per nome e in ordine, la
     * durata, l'esperienza, il luogo, le sue parole sugli esercizi, e cosa c'è attorno a quei giorni.
     *
     * <p>Per nome, perché «la prima scheda è per martedì» è quello che lascia al modello di tenere leggere
     * le gambe del giovedì quando il venerdì ci sono le ripetute: una scheda numerata non sa di che giorno è.
     */
    static String briefBlock(GymBrief brief, List<String> aroundTheDays) {
        String days = brief.days().stream()
                .map(day -> day.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH))
                .collect(java.util.stream.Collectors.joining(", "));
        StringBuilder text = new StringBuilder("\nTHE CARDS THEY ASKED FOR, in the gym builder:\n");
        text.append(brief.oneCard()
                ? "- ONE card, a complete session, to repeat on each of these days: " + days + ".\n"
                : "- One card per day, in this order: " + days + ". The first card is for "
                        + brief.days().get(0).getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)
                        + ", the second for the next day listed, and so on.\n");
        text.append("- Each session lasts about ").append(brief.minutes())
                .append(" minutes including the warm-up: fit the exercises in that time.\n");
        if (brief.experience().instruction() != null) {
            text.append("- ").append(brief.experience().instruction()).append('\n');
        }
        if (brief.place().instruction() != null) {
            text.append("- ").append(brief.place().instruction()).append('\n');
        }
        if (brief.preferences() != null) {
            text.append("- Exercises they want or do not want, in their own words: \"")
                    .append(brief.preferences().replace('"', '\'')).append("\"\n");
        }
        text.append("\nTHEIR OTHER SESSIONS NEXT WEEK, around those days (from their calendar):\n");
        if (aroundTheDays == null || aroundTheDays.isEmpty()) {
            text.append("- none planned\n");
        } else {
            aroundTheDays.forEach(line -> text.append("- ").append(line).append('\n'));
        }
        return text.toString();
    }

    /**
     * Turns the reply into days, keeping only what is well-formed and within the caps.
     *
     * <p>Package-private so the tests can put a reply through it directly: everything interesting here
     * is what it does with a bad one, and reaching it through a mocked model would test the mock.
     *
     * <p>A day with no readable exercise is dropped rather than stored empty — an empty card in the
     * tracker is worse than one fewer card. More days than were asked for are cut: the athlete chose a
     * number, and a model that answers with six when three were requested has not understood the
     * request.
     */
    List<Day> parse(String reply, int wanted) {
        if (reply == null || reply.isBlank()) {
            return List.of();
        }
        List<Day> days = new ArrayList<>();
        try {
            JsonNode root = json.readTree(AiPhotoRules.stripFences(reply));
            for (JsonNode node : root.path("days")) {
                if (days.size() >= Math.max(1, Math.min(MOST_DAYS, wanted))) {
                    break;
                }
                List<ScannedExercise> exercises = withoutWeights(
                        GymExercisesJson.read(node.path("exercises")));
                if (exercises.isEmpty()) {
                    continue;
                }
                days.add(new Day(name(node.path("name")),
                        summary(node.path("summary")), exercises));
            }
        } catch (Exception notJson) {
            log.info("The written schedule was not usable JSON: {}", notJson.getClass().getSimpleName());
            return List.of();
        }
        return days;
    }

    /**
     * Every load removed, whatever the reply said - and, since 02/11, every rest on the 30-second grid of the cards.
     *
     * <p>The contract tells the model to leave them empty and this is what makes that true. Checked in
     * the browser against a stub that sent one anyway: 30 kg landed on a shoulder press for an athlete
     * nobody has ever seen lift. A number on the card is one they will try, and the load is the single
     * thing in a schedule that can injure somebody the first time they follow it.
     *
     * <p>The reader itself cannot do this - it is shared with the photographed schedule, where a weight
     * on the page is exactly what the athlete asked to have transcribed. The difference is whose number
     * it is: theirs, or a guess.
     */
    private static List<ScannedExercise> withoutWeights(List<ScannedExercise> exercises) {
        List<ScannedExercise> cleaned = new ArrayList<>();
        for (ScannedExercise exercise : exercises) {
            List<ScannedSet> sets = new ArrayList<>();
            for (ScannedSet set : exercise.sets()) {
                // E ogni recupero sulla griglia delle schede (Luca, 02/11: «I rest nelle schede devono sempre andare a
                // intervalli di 30 secondi»): il modello lo sa dal prompt, e lo fa vero il server.
                sets.add(new ScannedSet(set.reps(), null, set.restSeconds() == null ? null
                        : (short) app.myono.dto.SetFields.onTheRestGrid(set.restSeconds())));
            }
            cleaned.add(new ScannedExercise(exercise.name(), sets, exercise.notes()));
        }
        return cleaned;
    }

    /** Quanto può essere lunga la spiegazione di una scheda, in caratteri. */
    private static final int MAX_SUMMARY = 500;

    /** La spiegazione della scheda, ripulita e tagliata; null quando non c'e'. */
    private static String summary(JsonNode node) {
        if (!node.isTextual()) {
            return null;
        }
        String value = AiPhotoRules.sanitize(node.asString(""));
        if (value.isEmpty()) {
            return null;
        }
        return value.length() <= MAX_SUMMARY ? value : value.substring(0, MAX_SUMMARY);
    }

    /** A day's name, sanitised and cut to the column; null lets the service name it. */
    private static String name(JsonNode node) {
        if (!node.isTextual()) {
            return null;
        }
        String value = AiPhotoRules.sanitize(node.asString(""));
        if (value.isEmpty()) {
            return null;
        }
        return value.length() <= MAX_DAY_NAME ? value : value.substring(0, MAX_DAY_NAME);
    }

    /**
     * One training day the coach wrote.
     *
     * @param name      what it trains, or null when the reply did not say
     * @param summary   perché questa scheda, per questo atleta: due o tre frasi. Chiesto così —
     *                  <i>"sarebbe bello avere anche una breve spiegazione della scheda che ti ha
     *                  creato"</i> — e la ragione è che una scheda arrivata senza un perché è una
     *                  scheda che si segue a memoria o non si segue. Null quando la risposta non
     *                  l'ha scritta: la pagina non mostra il blocco invece di mostrarlo vuoto
     * @param exercises in the order they should be done
     */
    public record Day(String name, String summary, List<ScannedExercise> exercises) implements java.io.Serializable {

        /** Le collezioni copiate: vedi il commento dentro. */
        public Day {
            // Copiate: questo record esce dalla richiesta (sessione o cache). Il perché in DECISIONI 2026-11-13 (10).
            exercises = exercises == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(exercises));
        }
    }

    /**
     * A validated but inert proposal.
     *
     * @param noticeKey una riga da dire sopra alla proposta, o null: le schede scritte dal catalogo senza il modello
     *                  ({@code GymPlanFromCatalog}, il ripiego) lo dicono, perché il perché di ogni scheda è
     *                  quello fisso e non quello scritto per l'atleta
     */
    public record Draft(List<Day> days, String errorKey, String noticeKey) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Draft {
            days = days == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(days));
        }

        /** Una proposta senza niente da dire sopra: quella del modello, o un errore. */
        public Draft(List<Day> days, String errorKey) {
            this(days, errorKey, null);
        }

        static Draft problem(String errorKey) {
            return new Draft(List.of(), errorKey);
        }

        public boolean failed() {
            return errorKey != null;
        }
    }

    /**
     * What one request produced.
     *
     * @param days      how many schedules were written
     * @param exercises how many exercises in total
     * @param errorKey  null on success, otherwise why nothing was written
     */
    public record Written(int days, int exercises, String errorKey) {

        static Written problem(String errorKey) {
            return new Written(0, 0, errorKey);
        }

        public boolean failed() {
            return errorKey != null;
        }
    }
}
