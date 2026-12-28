package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.MessageFormat;
import java.text.ParsePosition;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.Decimals;
import app.myono.dto.PlanBlocksForm;
import app.myono.dto.PlanBlocksForm.BlockRow;
import app.myono.model.HyroxStation;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanBlock;
import app.myono.model.TrainingPlanBlock.Kind;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.TrainingPlanRepository;

/**
 * <b>La scheda eseguibile di una seduta del piano, scritta quando la si inizia</b> (04/12, Luca, con la carta «Oggi · Corsa ·
 * Ripetute» che portava a «Scegli la scheda»: <i>«Le attività di corsa, i test ecc che mette a piano non hanno una controparte
 * pronta da eseguire, ogni tipo di allenamento che mette a piani deve avere una controparte eseguibile live, se non c'è la crea
 * per l'occasione»</i>).
 *
 * <p>Il generatore del piano ({@link PlanWriter}) sa cosa scrive - la soglia, tre per otto minuti a 4:38 - ma la seduta tiene
 * solo il testo ({@link PlanCalendar#note}): il messaggio {@code planWorkout.*} riempito con i numeri, nella lingua
 * dell'atleta. Qui si torna indietro: {@link #read} riconosce il messaggio e ne riprende i numeri ({@link MessageFormat#parse}),
 * in italiano e in inglese, anche per i piani scritti prima di oggi; {@link #rows} ne fa i blocchi - il riscaldamento, il
 * lavoro con il passo e il recupero, il defaticamento -, e {@link #writeFor} li salva come una scheda a blocchi
 * ({@link TrainingPlanService#createFromTheCatalogue}) e la attacca alla seduta. «Inizia l'attività» poi la esegue come
 * «Esegui»: dal vivo la corsa, l'Hyrox, il CrossFit e l'OCR, con il tracker dei blocchi il nuoto e la camminata.
 *
 * <p><b>Una scheda per seduta e numeri, riusata</b>, riconosciuta dal segno {@code from_workout} ({@code plan:<seduta>:<numeri>},
 * come le schede del catalogo, {@link CatalogCards}): la soglia di tre per otto della settimana dopo ritrova quella di oggi. Non
 * consuma il tetto delle schede dell'atleta e non sta in «Le tue schede».
 *
 * <p><b>Cosa non scrive</b>: la corsa facile e il lungo (partono già dal vivo, con i loro chilometri), la camminata e
 * l'escursione libere (lo stesso), la palestra (ha le schede che scrive Myono, {@code GymDesigner}), la mobilità, il
 * condizionamento e il test di un altro sport (non sono a blocchi). Una seduta il cui testo non è più quello del generatore -
 * cambiato a mano - non si riconosce, e «Inizia» fa quello che faceva.
 */
@Service
public class PlannedSessionCards {

    private static final Logger log = LoggerFactory.getLogger(PlannedSessionCards.class);

    /** Le lingue in cui il piano può aver scritto il testo di una seduta. */
    private static final List<Locale> WRITTEN_IN = List.of(Locale.ITALIAN, Locale.ENGLISH);

    /** Il segno di una scheda scritta per una seduta del piano: davanti a quello del catalogo, che è «id:livello». */
    static final String MARK = "plan:";

    /** The running test's shape since 16/12, the test alone: in its mark, so a card born with the warm-up is not reused. */
    static final String RUN_TEST_ALONE = "~alone";

    /** Whether the card is the running test of a plan, the test alone: its recording ends at the distance (16/12). */
    public static boolean isRunTest(String fromWorkout) {
        return fromWorkout != null
                && fromWorkout.startsWith(MARK + PlanWriter.Workout.RUN_TEST.messageSuffix() + RUN_TEST_ALONE + ':');
    }

    private final MessageSource messages;
    private final TrainingPlanService cards;
    private final TrainingPlanRepository plans;
    private final PlannedSessionRepository sessions;
    private final ExerciseCatalog exercises;

    public PlannedSessionCards(MessageSource messages, TrainingPlanService cards, TrainingPlanRepository plans,
            PlannedSessionRepository sessions, ExerciseCatalog exercises) {
        this.messages = messages;
        this.cards = cards;
        this.plans = plans;
        this.sessions = sessions;
        this.exercises = exercises;
    }

    /** Una seduta del generatore riconosciuta dal suo testo: cosa è, e i numeri come il testo li scrive. */
    public record Read(PlanWriter.Workout workout, List<String> args) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Read {
            args = args == null ? null : java.util.Collections.unmodifiableList(new ArrayList<>(args));
        }

        /**
         * Il segno della scheda: la seduta e i suoi numeri, al più 80 caratteri come la colonna. Il test di corsa ha la forma
         * del 16/12 ({@link #RUN_TEST_ALONE}): una scheda nata prima, con riscaldamento e defaticamento, non si riusa.
         */
        String mark() {
            String key = MARK + workout.messageSuffix() + (workout == PlanWriter.Workout.RUN_TEST ? RUN_TEST_ALONE : "")
                    + ':' + String.join("|", args);
            return key.length() > 80 ? key.substring(0, 80) : key;
        }
    }

    /**
     * La scheda della seduta, scritta adesso se non c'è, e attaccata alla seduta; vuoto per una seduta di un altro, chiusa, che
     * ha già la sua scheda, che non viene dal generatore o che non è a blocchi.
     */
    @Transactional
    public Optional<UUID> writeFor(UUID userId, UUID sessionId, Locale locale) {
        Optional<PlannedSession> found = sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> session.getPlanId() == null && session.getStatus() == PlannedStatus.PLANNED);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        PlannedSession session = found.get();
        Optional<Read> read = read(session.getNote());
        if (read.isEmpty()) {
            return Optional.empty();
        }
        List<BlockRow> rows = rows(read.get(), session.getSport(), locale);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        String mark = read.get().mark();
        Optional<UUID> known = plans.findByUserIdAndFromWorkoutIsNotNullOrderByCreatedAtAsc(userId).stream()
                .filter(card -> mark.equals(card.getFromWorkout()) && card.getSport() == session.getSport())
                .map(TrainingPlan::getId).findFirst();
        UUID card = known.orElseGet(() -> born(userId, session, rows, mark));
        if (card == null) {
            return Optional.empty();
        }
        session.openWith(card);
        sessions.save(session);
        return Optional.of(card);
    }

    private UUID born(UUID userId, PlannedSession session, List<BlockRow> rows, String mark) {
        PlanBlocksForm form = new PlanBlocksForm();
        form.setSport(session.getSport().id());
        form.setName(titleOf(session.getNote()));
        form.getBlocks().addAll(rows);
        TrainingPlanService.BlocksCreated created = cards.createFromTheCatalogue(userId, form);
        if (created.planId() == null) {
            log.warn("The card of planned session {} was refused ({}) for user {}", session.getId(), created.refusal(),
                    userId);
            return null;
        }
        return plans.findByIdAndUserId(created.planId(), userId).map(card -> {
            card.writtenFrom(mark);
            return plans.save(card).getId();
        }).orElse(null);
    }

    /** Il titolo della scheda: la prima parte del testo, «Soglia», «Nuoto a ritmo». */
    static String titleOf(String note) {
        String title = note == null ? "" : note.split(" · ", 2)[0].strip();
        return title.length() > app.myono.dto.TextLimits.PLAN_NAME ? title.substring(0, app.myono.dto.TextLimits.PLAN_NAME)
                : title;
    }

    /**
     * La seduta del generatore che ha scritto questo testo, con i suoi numeri, o vuoto. Ogni messaggio {@code planWorkout.*}
     * nelle due lingue, letto fino alla parola dopo l'ultimo numero: il testo intero può essere tagliato a 300 caratteri
     * ({@link PlanCalendar#MOST_NOTE}), e oltre i numeri non serve.
     */
    public Optional<Read> read(String note) {
        return read(messages, note);
    }

    private static Optional<Read> read(MessageSource messages, String note) {
        if (note == null || note.isBlank()) {
            return Optional.empty();
        }
        for (PlanWriter.Workout workout : PlanWriter.Workout.values()) {
            for (Locale locale : WRITTEN_IN) {
                // The words of now, then those of before (".before": the running test until 16/12), for notes already written.
                for (String key : List.of("planWorkout." + workout.messageSuffix(),
                        "planWorkout." + workout.messageSuffix() + ".before")) {
                    String pattern = messages.getMessage(key, null, null, locale);
                    if (pattern == null || isAnother(pattern, note)) {
                        continue;
                    }
                    Optional<List<String>> args = parse(head(pattern), note, locale);
                    if (args.isPresent()) {
                        return Optional.of(new Read(workout, args.get()));
                    }
                }
            }
        }
        return Optional.empty();
    }

    /** Whether the title alone says it is another session's text, read before the costlier parse; a title with an apostrophe
     *  (doubled in the pattern) or a placeholder is left to the parse. */
    private static boolean isAnother(String pattern, String note) {
        int cut = pattern.indexOf(" · ");
        String title = cut < 0 ? "" : pattern.substring(0, cut + 3);
        return !title.isEmpty() && title.indexOf('{') < 0 && title.indexOf('\'') < 0 && !note.startsWith(title);
    }

    /**
     * The one number a coach says of a session in a list of weeks, with the arguments of its text in place (28/12). Davide, on
     * a proposal of seven weeks: <i>«Tutte le settimane sono identiche»</i> - the rows said «Lungo» seven times, and only a tap
     * said that the kilometres grew. Units only, the same in every language.
     */
    private static final Map<PlanWriter.Workout, String> AMOUNTS = Map.ofEntries(
            Map.entry(PlanWriter.Workout.RUN_EASY, "{0} km"), Map.entry(PlanWriter.Workout.RUN_LONG, "{0} km"),
            Map.entry(PlanWriter.Workout.RUN_PROGRESSIVE, "{0} km"), Map.entry(PlanWriter.Workout.RUN_STRIDES, "{0} km"),
            Map.entry(PlanWriter.Workout.RUN_RECOVERY, "{0} km"), Map.entry(PlanWriter.Workout.RUN_MEDIUM, "{0} km"),
            Map.entry(PlanWriter.Workout.RUN_LONG_FINISH, "{0} km"), Map.entry(PlanWriter.Workout.RUN_LONG_BUILD, "{0} km"),
            Map.entry(PlanWriter.Workout.RUN_TEST, "{0} km"), Map.entry(PlanWriter.Workout.RUN_THRESHOLD, "{0} × {1}′"),
            Map.entry(PlanWriter.Workout.RUN_INTERVALS, "{0} × {1} m"), Map.entry(PlanWriter.Workout.RUN_FARTLEK, "{0} × 1′"),
            Map.entry(PlanWriter.Workout.RUN_HILLS, "{0} × 60″"), Map.entry(PlanWriter.Workout.RUN_WALK, "{0} × {1}′"),
            Map.entry(PlanWriter.Workout.SWIM_EASY, "{0} m"), Map.entry(PlanWriter.Workout.SWIM_LONG, "{0} m"),
            Map.entry(PlanWriter.Workout.SWIM_TECHNIQUE, "{0} m"), Map.entry(PlanWriter.Workout.SWIM_PACE, "{0} × 100 m"),
            Map.entry(PlanWriter.Workout.SWIM_SPEED, "{0} × 50 m"));

    /** The number of a session's text ({@link #AMOUNTS}): empty for a gym, which has its card, and for words of the athlete. */
    static Optional<String> amount(MessageSource messages, String note) {
        return read(messages, note).filter(one -> AMOUNTS.containsKey(one.workout())).map(one -> {
            String said = AMOUNTS.get(one.workout());
            for (int i = 0; i < one.args().size(); i++) {
                said = said.replace("{" + i + "}", one.args().get(i));
            }
            return said;
        }).filter(said -> said.indexOf('{') < 0);
    }

    /** Il modello fino alla parola dopo l'ultimo segnaposto: «… recupero di {3}"» e non il resto. */
    static String head(String pattern) {
        int last = pattern.lastIndexOf('}');
        if (last < 0) {
            // Senza numeri il titolo non basta («Test»): fino alla seconda parte, «Test · 3 km di camminata cronometrati».
            int first = pattern.indexOf(" · ");
            int second = first < 0 ? -1 : pattern.indexOf(" · ", first + 3);
            return second < 0 ? pattern : pattern.substring(0, second);
        }
        int space = pattern.indexOf(' ', last + 1);
        return space < 0 ? pattern : pattern.substring(0, space + 1);
    }

    private static Optional<List<String>> parse(String head, String note, Locale locale) {
        try {
            MessageFormat format = new MessageFormat(head, locale);
            ParsePosition at = new ParsePosition(0);
            Object[] found = format.parse(note, at);
            if (found == null || at.getErrorIndex() >= 0 || at.getIndex() == 0) {
                return Optional.empty();
            }
            List<String> args = new ArrayList<>();
            for (Object one : found) {
                // Un numero non attraversa le parti del testo: «Test · {0}′» non si prende il test di un'altra seduta.
                if (one == null || one.toString().contains(" · ")) {
                    return Optional.empty();
                }
                args.add(one.toString().strip());
            }
            return Optional.of(args);
        } catch (IllegalArgumentException unreadable) {
            return Optional.empty();
        }
    }

    /**
     * I blocchi di una seduta del generatore, come il suo testo li dice; vuoto per una seduta che non è a blocchi o di cui un
     * numero non si legge. Le parole del passo sono nella lingua di chi la esegue.
     */
    public List<BlockRow> rows(Read read, SportType sport, Locale locale) {
        try {
            return rowsOf(read.workout(), read.args(), sport, locale);
        } catch (RuntimeException unreadable) {
            log.warn("A planned {} could not become blocks: {}", read.workout(), unreadable.getClass().getSimpleName());
            return List.of();
        }
    }

    private List<BlockRow> rowsOf(PlanWriter.Workout workout, List<String> a, SportType sport, Locale locale) {
        List<BlockRow> rows = new ArrayList<>();
        switch (workout) {
            case RUN_THRESHOLD -> {
                rows.add(warm(15 * 60, say("easy", locale)));
                rows.add(jogging(BlockRow.uniform(Kind.WORK, whole(a.get(0)), null, whole(a.get(1)) * 60,
                        a.get(2) + "/km", whole(a.get(3)), null)));
                rows.add(cool(10 * 60));
            }
            case RUN_INTERVALS -> {
                rows.add(warm(15 * 60, say("strides", locale)));
                rows.add(jogging(BlockRow.uniform(Kind.WORK, whole(a.get(0)), whole(a.get(1)), null, a.get(2) + "/km",
                        whole(a.get(3)), null)));
                rows.add(cool(10 * 60));
            }
            case RUN_PROGRESSIVE -> {
                int metres = kilometres(a.get(0)).multiply(BigDecimal.valueOf(1000)).intValue();
                int last = Math.max(0, metres - 600 * 1000 / Math.max(1, seconds(a.get(2))));
                rows.add(BlockRow.uniform(Kind.WORK, 1, round(last), null, a.get(1) + "/km", null, null));
                rows.add(BlockRow.uniform(Kind.WORK, 1, null, 10 * 60, a.get(2) + "/km", null, null));
            }
            case RUN_FARTLEK -> {
                rows.add(warm(15 * 60, say("easy", locale)));
                rows.add(jogging(BlockRow.uniform(Kind.WORK, whole(a.get(0)), null, 60, a.get(1) + "/km", 60, null)));
                rows.add(cool(10 * 60));
            }
            case RUN_HILLS -> {
                rows.add(warm(15 * 60, say("easy", locale)));
                BlockRow hills = BlockRow.uniform(Kind.WORK, whole(a.get(0)), null, 60, say("uphill", locale), 90, null);
                hills.getSets().forEach(set -> set.setRecoveryMode(TrainingPlanBlock.Recovery.WALKING.name()));
                rows.add(hills);
                rows.add(cool(10 * 60));
            }
            // The long run's two parts (20/12): the first kilometres at the long-run pace, the last ones quicker.
            case RUN_LONG_FINISH, RUN_LONG_BUILD -> {
                int metres = kilometres(a.get(0)).multiply(BigDecimal.valueOf(1000)).intValue();
                int finish = kilometres(a.get(2)).multiply(BigDecimal.valueOf(1000)).intValue();
                rows.add(BlockRow.uniform(Kind.WORK, 1, round(Math.max(0, metres - finish)), null, a.get(1) + "/km", null,
                        null));
                rows.add(BlockRow.uniform(Kind.WORK, 1, finish, null, a.get(3) + "/km", null, null));
            }
            case RUN_STRIDES -> {
                int metres = kilometres(a.get(0)).multiply(BigDecimal.valueOf(1000)).intValue();
                rows.add(BlockRow.uniform(Kind.WORK, 1, round(metres), null, a.get(1) + "/km", null, null));
                BlockRow strides = BlockRow.uniform(Kind.WORK, whole(a.get(2)), null, 20, say("stridesFast", locale), 60, null);
                strides.getSets().forEach(set -> set.setRecoveryMode(TrainingPlanBlock.Recovery.WALKING.name()));
                rows.add(strides);
            }
            case RUN_WALK -> {
                rows.add(warm(5 * 60, say("walk", locale)));
                BlockRow run = BlockRow.uniform(Kind.WORK, whole(a.get(0)), null, whole(a.get(1)) * 60, say("easy", locale),
                        whole(a.get(2)) * 60, null).recovering(whole(a.get(2)) * 60);
                run.getSets().forEach(set -> set.setRecoveryMode(TrainingPlanBlock.Recovery.WALKING.name()));
                rows.add(run);
                rows.add(BlockRow.uniform(Kind.COOLDOWN, 1, null, 5 * 60, say("walk", locale), null, null));
            }
            // The test alone (16/12, Luca: «riscaldamento libero a scelta da utente [...] con avvio attività solo sui 5k senza
            // registrare riscaldamento»): one block, which ends the recording at its distance.
            case RUN_TEST -> rows.add(BlockRow.uniform(Kind.WORK, 1,
                    kilometres(a.get(0)).multiply(BigDecimal.valueOf(1000)).intValue(), null, say("allOut", locale), null, null));
            case PRE_RACE -> {
                if (sport != SportType.RUNNING && sport != SportType.TRAIL) {
                    return List.of();
                }
                rows.add(BlockRow.uniform(Kind.WORK, 1, null, whole(a.get(0)) * 60, say("strides", locale), null, null));
            }
            case SWIM_EASY, SWIM_LONG -> rows.add(BlockRow.uniform(Kind.WORK, 1, whole(a.get(0)), null,
                    a.get(1) + "/100 m", null, null));
            case SWIM_TECHNIQUE -> rows.add(BlockRow.uniform(Kind.WORK, 1, whole(a.get(0)), null, say("technique", locale),
                    null, null));
            case SWIM_PACE -> {
                rows.add(BlockRow.uniform(Kind.WARMUP, 1, 300, null, say("technique", locale), null, null));
                rows.add(BlockRow.uniform(Kind.WORK, whole(a.get(0)), 100, null, a.get(2), whole(a.get(1)), null));
                rows.add(BlockRow.uniform(Kind.COOLDOWN, 1, 200, null, null, null, null));
            }
            case SWIM_SPEED -> {
                rows.add(BlockRow.uniform(Kind.WARMUP, 1, 400, null, null, null, null));
                rows.add(BlockRow.uniform(Kind.WORK, whole(a.get(0)), 50, null, a.get(1), 45, null));
                rows.add(BlockRow.uniform(Kind.COOLDOWN, 1, 200, null, null, null, null));
            }
            case SWIM_TEST -> {
                rows.add(BlockRow.uniform(Kind.WARMUP, 1, 300, null, null, null, null));
                rows.add(BlockRow.uniform(Kind.WORK, 1, whole(a.get(0)), null, say("allOut", locale), 300, null));
                rows.add(BlockRow.uniform(Kind.WORK, 1, 200, null, say("allOut", locale), null, null));
                rows.add(BlockRow.uniform(Kind.COOLDOWN, 1, 200, null, null, null, null));
            }
            case WALK_BRISK -> {
                rows.add(warm(10 * 60, null));
                BlockRow brisk = BlockRow.uniform(Kind.WORK, whole(a.get(0)), null, 5 * 60, say("brisk", locale), 120, null);
                brisk.getSets().forEach(set -> set.setRecoveryMode(TrainingPlanBlock.Recovery.WALKING.name()));
                rows.add(brisk);
                rows.add(BlockRow.uniform(Kind.COOLDOWN, 1, null, 5 * 60, null, null, null));
            }
            case WALK_TEST -> {
                rows.add(warm(10 * 60, null));
                rows.add(BlockRow.uniform(Kind.WORK, 1, 3000, null, say("allOut", locale), null, null));
            }
            case HIKE_HILLS -> {
                rows.add(warm(15 * 60, null));
                rows.add(BlockRow.uniform(Kind.WORK, whole(a.get(0)), null, 3 * 60, say("uphill", locale), null, null));
            }
            case HIKE_TEST -> {
                rows.add(warm(15 * 60, null));
                rows.add(BlockRow.uniform(Kind.WORK, 1, null, null, say("uphill", locale), null, null));
            }
            case HYB_METCON -> {
                if (!isHybrid(sport)) {
                    return List.of();
                }
                rows.add(warm(10 * 60, null));
                rows.add(BlockRow.uniform(Kind.WORK, 1, null, whole(a.get(0)) * 60, say("circuit", locale), null, null)
                        .timed(TrainingPlanBlock.Timing.AMRAP));
                rows.add(cool(10 * 60));
            }
            case HYB_WOD -> {
                if (!isHybrid(sport)) {
                    return List.of();
                }
                rows.add(warm(10 * 60, null));
                rows.add(BlockRow.uniform(Kind.WORK, 1, null, Math.max(10, whole(a.get(0)) - 10) * 60, "WOD", null, null)
                        .timed(TrainingPlanBlock.Timing.AMRAP));
            }
            case HYB_AEROBIC -> {
                if (!isHybrid(sport)) {
                    return List.of();
                }
                rows.add(BlockRow.uniform(Kind.WORK, 1, null, whole(a.get(0)) * 60, say("aerobic", locale), null, null));
            }
            case HYB_COMPROMISED -> {
                if (!isHybrid(sport)) {
                    return List.of();
                }
                rows.add(BlockRow.uniform(Kind.WARMUP, 1, 1000, null, say("easy", locale), null, null));
                for (int n = 0; n < whole(a.get(0)); n++) {
                    rows.add(BlockRow.uniform(Kind.WORK, 1, 1000, null, a.get(1) + "/km", null, null));
                    rows.add(move(sport, HyroxStation.WALL_BALLS, 20, locale));
                }
                rows.add(BlockRow.uniform(Kind.COOLDOWN, 1, 1000, null, say("easy", locale), null, null));
            }
            case HYB_TEST -> {
                if (!isHybrid(sport)) {
                    return List.of();
                }
                rows.add(warm(10 * 60, null));
                rows.add(BlockRow.uniform(Kind.WORK, 1, 1000, null, null, null, null));
                rows.add(move(sport, HyroxStation.WALL_BALLS, 50, locale));
                rows.add(BlockRow.uniform(Kind.WORK, 1, 1000, null, null, null, null));
                rows.add(named("own_burpee", 30, locale));
            }
            default -> {
                return List.of();
            }
        }
        return rows;
    }

    private static boolean isHybrid(SportType sport) {
        return sport == SportType.HYROX || sport == SportType.CROSSFIT || sport == SportType.OCR;
    }

    private static BlockRow warm(Integer seconds, String target) {
        return BlockRow.uniform(Kind.WARMUP, 1, null, seconds, target, null, null);
    }

    private static BlockRow cool(int seconds) {
        return BlockRow.uniform(Kind.COOLDOWN, 1, null, seconds, null, null, null);
    }

    /** Il recupero di corsa lenta, come lo dice il testo della soglia e delle ripetute. */
    private static BlockRow jogging(BlockRow row) {
        row.getSets().forEach(set -> set.setRecoveryMode(TrainingPlanBlock.Recovery.JOGGING.name()));
        return row;
    }

    /** Una stazione con le sue ripetizioni: nell'Hyrox la stazione, altrove l'esercizio del catalogo che è. */
    private BlockRow move(SportType sport, HyroxStation station, int reps, Locale locale) {
        if (sport == SportType.HYROX) {
            return BlockRow.uniform(Kind.WORK, 1, null, null, null, null, station.name()).loaded(reps, null);
        }
        return named(station.exerciseId(), reps, locale);
    }

    private BlockRow named(String catalogId, int reps, Locale locale) {
        String name = exercises.nameOf(catalogId, locale.getLanguage());
        return BlockRow.uniform(Kind.WORK, 1, null, null, null, null, null).naming(name, catalogId).loaded(reps, null);
    }

    private String say(String key, Locale locale) {
        return messages.getMessage("plannedCard." + key, null, null, locale);
    }

    /** Un numero intero del testo: «8», «1.000», «1,000». */
    static int whole(String written) {
        return Integer.parseInt(written.replaceAll("[^0-9]", ""));
    }

    /** I chilometri del testo, con la virgola o il punto: «8,5». */
    static BigDecimal kilometres(String written) {
        return Decimals.parse(written).setScale(1, RoundingMode.HALF_UP);
    }

    /** I secondi di un passo «4:38». */
    static int seconds(String clock) {
        String[] parts = clock.strip().split(":");
        return Integer.parseInt(parts[0]) * 60 + Integer.parseInt(parts[1]);
    }

    /** Ai cento metri. */
    private static int round(int metres) {
        return Math.max(100, Math.round(metres / 100f) * 100);
    }
}
