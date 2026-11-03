package app.hybrx.service;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Period;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.dto.AthleteEventView;
import app.hybrx.dto.AthleteProfile;
import app.hybrx.dto.GymBrief;
import app.hybrx.model.GymPlace;
import app.hybrx.model.GymExperience;
import app.hybrx.model.GymFocus;
import app.hybrx.model.GymSplit;
import app.hybrx.dto.GymBuilderPage;
import app.hybrx.dto.GymNeeds;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.AthleteGoal;
import app.hybrx.model.EventKind;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;

/**
 * Il builder delle schede: quello che la pagina mostra prima della proposta, e il brief trasformato in
 * schede e in sedute in calendario.
 *
 * <p><b>Perché esiste.</b> Luca, 04/10: <i>«Hybrx prima di creare la scheda deve raccogliere più dati, che
 * saranno utili per creare la/le schede; il builder deve permettere di creare o una singola scheda o più
 * schede in base ai giorni selezionati; il builder deve tener conto di stile di vita e orari e ovviamente
 * del profilo dello user»</i>, e sul mock: <i>«calendario sì, regole come oggi»</i>. Fino ad allora «Me la
 * scrive Hybrx» faceva le tre domande e proponeva una scheda sola, mentre {@link GymPlanWriter} sapeva già
 * scriverne fino a sei con la loro divisione e il loro scopo.
 *
 * <p><b>Raccoglie e passa dati</b> - i giorni per nome, la durata, l'esperienza, il luogo, le parole dell'atleta, le
 * sedute attorno - e dal 05/10 anche il bisogno da personal trainer ({@link #needs}, il passo A del catalogo). Le regole
 * stanno altrove: le schede le scrive {@link GymPlanFromCatalog}, con le regole in Java ({@link GymSkeleton},
 * {@link GymCandidates}). La strada di prima, il prompt di {@link GymPlanWriter} dietro un interruttore, è stata
 * tolta il 05/10 (Luca: «toglila subito»).
 */
@Service
public class GymBuilder {

    /** Quante settimane di calendario scrive «Mettile anche in calendario», dalla settimana dopo. */
    public static final int CALENDAR_WEEKS = 4;

    /** Quanto vicina è una gara perché la palestra vada in mantenimento (Rønnestad e Mujika, §5.9). */
    static final int RACE_SOON_DAYS = 14;

    /**
     * I chilometri di una seduta tipo, per contare le sedute di chi ha scritto solo i chilometri a settimana: il peso di
     * ogni disciplina nella scelta degli esercizi (§5.9). Proposta, da rivedere con Davide; una disciplina che non è
     * qui, con i soli chilometri, conta una seduta.
     */
    static final Map<SportType, Integer> KM_PER_SESSION = Map.of(SportType.RUNNING, 8, SportType.TRAIL, 10,
            SportType.CYCLING, 40, SportType.SWIMMING, 2, SportType.WALKING, 6, SportType.HIKING, 12);

    /** Le abitudini dei check-up che dicono un recupero basso: una serie in meno sui principali (§5.7). */
    static final Set<String> LOW_RECOVERY = Set.of("checkin.sleep.poor", "checkin.stress.high", "checkin.fatigue.high");

    private final GymPlanFromCatalog fromCatalog;
    private final TrainingPlanService plans;
    private final PlannedSessionService planned;
    private final LifestyleHours hours;
    private final UserService users;
    private final HistoryAndRecordsService history;
    private final AthleteEventService events;
    private final MemoryService memory;
    private final AthleteClock clock;
    /** Il piano di schede che mette le schede in calendario (31/10): si vede, si chiude e si elimina come ogni piano. */
    private final SchedulePlanService schedulePlans;
    /** Che forma hanno le schede dell'atleta accanto a quelle da scrivere per un piano (03/11). */
    private final SessionLoads loads;

    public GymBuilder(GymPlanFromCatalog fromCatalog, TrainingPlanService plans, PlannedSessionService planned,
            LifestyleHours hours, UserService users, HistoryAndRecordsService history, AthleteEventService events,
            MemoryService memory, AthleteClock clock, SchedulePlanService schedulePlans, SessionLoads loads) {
        this.loads = loads;
        this.clock = clock;
        this.schedulePlans = schedulePlans;
        this.fromCatalog = fromCatalog;
        this.plans = plans;
        this.planned = planned;
        this.hours = hours;
        this.users = users;
        this.history = history;
        this.events = events;
        this.memory = memory;
    }

    /**
     * Le schede create, o perché no.
     *
     * @param cards    quante schede
     * @param sessions quante sedute messe in calendario
     * @param errorKey null quando è andata
     * @param calendarError perché le schede, create, non sono andate in calendario (un piano di schede già aperto), o null
     */
    public record Created(int cards, int sessions, String errorKey, String calendarError) {

        static Created problem(String errorKey) {
            return new Created(0, 0, errorKey, null);
        }

        public boolean failed() {
            return errorKey != null;
        }
    }

    // ---------- la pagina ----------

    /** Quante volte a settimana proporre, e cosa sa già Hybrx, oggi per l'atleta. */
    public GymBuilderPage page(UUID userId, Locale locale) {
        return page(userId, clock.today(userId), locale);
    }

    GymBuilderPage page(UUID userId, LocalDate today, Locale locale) {
        TrainingWeek next = TrainingWeek.containing(today).next();
        List<String> windows = hours.trainingWindows(userId, next.monday());
        long gymDays = openBetween(userId, next.monday(), next.sunday()).stream()
                .filter(session -> session.sport() == SportType.STRENGTH)
                .map(PlannedSessionView::plannedOn).distinct().count();
        int times = gymDays > 0 ? (int) Math.min(GymBrief.MOST_DAYS, gymDays) : DEFAULT_TIMES;
        return new GymBuilderPage(times, facts(userId, today, windows));
    }

    /** Le volte a settimana proposte a chi non ha palestre in calendario: tre, la frequenza più comune. */
    static final int DEFAULT_TIMES = 3;

    // ---------- i giorni, scelti da Hybrx ----------

    /*
     * Quanto costa un giorno di palestra, e una settimana di giorni (14/10, Luca: «togli selezione dei giorni e lascia solo
     * quante volte a settimana»). I giorni li sceglie Hybrx come li sceglieva l'atleta guardando le caselle: liberi dalle
     * altre sedute, mai il giorno prima delle ripetute o del lungo (la regola dell'avviso che c'era sotto i giorni,
     * WeekRearranger.GYM_BEFORE_HARD), dove ha scritto che può allenarsi, uno dei giorni con una palestra già in
     * calendario, e distanziati: due giorni di fila costano. Proposte da confermare con Davide, come le altre.
     */
    static final int COST_OTHER_SESSION = 3;
    static final int COST_BEFORE_HARD = 4;
    static final int COST_NO_WINDOW = 2;
    static final int COST_BACK_TO_BACK = 2;
    static final int GAIN_GYM_ALREADY = 1;

    /**
     * I giorni della settimana dopo per {@code count} palestre, in ordine: la combinazione che costa meno, e fra due che
     * costano uguale quella che comincia prima. Tutti e sette per sette volte.
     */
    public List<DayOfWeek> chooseDays(UUID userId, int count) {
        LocalDate today = clock.today(userId);
        TrainingWeek next = TrainingWeek.containing(today).next();
        List<PlannedSessionView> week = openBetween(userId, next.monday().minusDays(1), next.sunday().plusDays(1));
        return chooseDays(count, week, next.monday(), hours.trainingWindows(userId, next.monday()));
    }

    static List<DayOfWeek> chooseDays(int count, List<PlannedSessionView> week, LocalDate monday, List<String> windows) {
        int wanted = Math.max(1, Math.min(GymBrief.MOST_DAYS, count));
        boolean anyWindow = windows != null && windows.stream().anyMatch(window -> window != null);
        int[] cost = new int[7];
        for (int index = 0; index < 7; index++) {
            LocalDate date = monday.plusDays(index);
            boolean other = week.stream().anyMatch(session -> session.plannedOn().equals(date)
                    && session.sport() != SportType.STRENGTH);
            boolean gym = week.stream().anyMatch(session -> session.plannedOn().equals(date)
                    && session.sport() == SportType.STRENGTH);
            cost[index] = (other ? COST_OTHER_SESSION : 0) + (hardOn(week, date.plusDays(1)) != null ? COST_BEFORE_HARD : 0)
                    + (anyWindow && windows.get(index) == null ? COST_NO_WINDOW : 0) - (gym ? GAIN_GYM_ALREADY : 0);
        }
        // Le combinazioni in ordine (lun-mar-mer, lun-mar-gio, ...): vince la prima che costa meno, cioè fra due che
        // costano uguale quella che comincia prima.
        int[] best = null;
        int bestCost = Integer.MAX_VALUE;
        int[] chosen = new int[wanted];
        for (int i = 0; i < wanted; i++) {
            chosen[i] = i;
        }
        while (true) {
            int total = 0;
            for (int i = 0; i < wanted; i++) {
                total += cost[chosen[i]];
            }
            for (int i = 0; i < wanted; i++) {
                // Il giorno dopo, anche la domenica col lunedì della settimana seguente: la stessa palestra torna.
                int after = (chosen[i] + 1) % 7;
                for (int j = 0; j < wanted; j++) {
                    if (chosen[j] == after && wanted < 7) {
                        total += COST_BACK_TO_BACK;
                    }
                }
            }
            if (total < bestCost) {
                bestCost = total;
                best = chosen.clone();
            }
            int i = wanted - 1;
            while (i >= 0 && chosen[i] == 7 - wanted + i) {
                i--;
            }
            if (i < 0) {
                break;
            }
            chosen[i]++;
            for (int j = i + 1; j < wanted; j++) {
                chosen[j] = chosen[j - 1] + 1;
            }
        }
        List<DayOfWeek> days = new ArrayList<>();
        for (int index : best) {
            days.add(DayOfWeek.of(index + 1));
        }
        return List.copyOf(days);
    }

    /** La seduta dura di quel giorno - ripetute, lungo, gara, corsa compromessa -, o null. */
    private static SessionKind hardOn(List<PlannedSessionView> week, LocalDate date) {
        for (PlannedSessionView session : week) {
            if (!session.plannedOn().equals(date)) {
                continue;
            }
            SessionKind kind = WeekRearranger.kindOf(session.kind(), session.sport(), session.note(),
                    session.distanceKm(), longestOtherRun(week, session));
            WeekRearranger.Weight weight = WeekRearranger.weightOf(kind, session.sport());
            if (weight == WeekRearranger.Weight.HARD || weight == WeekRearranger.Weight.RACE) {
                return kind;
            }
        }
        return null;
    }

    /**
     * La corsa più lunga fra le altre della settimana della seduta, che è quello che {@link WeekRearranger#kindOf}
     * chiede: le gambe leggere leggono due giorni di più della pagina, e con le corse della settimana prima il lungo
     * della domenica diventava una corsa facile - la pagina avvisava, la scheda no (scan del ramo, 05/10).
     */
    private static BigDecimal longestOtherRun(List<PlannedSessionView> week, PlannedSessionView session) {
        TrainingWeek itsWeek = TrainingWeek.containing(session.plannedOn());
        return week.stream()
                .filter(other -> other != session && other.sport() == SportType.RUNNING && other.distanceKm() != null
                        && TrainingWeek.containing(other.plannedOn()).equals(itsWeek))
                .map(PlannedSessionView::distanceKm)
                .max(BigDecimal::compareTo).orElse(null);
    }

    private GymBuilderPage.Facts facts(UUID userId, LocalDate today, List<String> windows) {
        AthleteProfile profile = users.getProfile(userId);
        Integer age = profile == null || profile.birthDate() == null ? null
                : Period.between(profile.birthDate(), today).getYears();
        List<SportType> others = users.getDisciplines(userId).stream()
                .map(AthleteDiscipline::sport)
                .filter(sport -> sport != SportType.STRENGTH)
                .distinct().toList();
        boolean filled = windows.stream().anyMatch(window -> window != null);
        return new GymBuilderPage.Facts(age, profile == null ? null : profile.weightKg(),
                users.getGoals(userId).size(), filled, others, history.openInjuries(userId).size(),
                plans.gym(userId).size());
    }

    // ---------- la proposta ----------

    /** Chiede le schede del brief al catalogo ({@link GymPlanFromCatalog}), senza scriverle. */
    public GymPlanWriter.Draft propose(UUID userId, GymBrief brief) {
        return propose(userId, brief, List.of());
    }

    /** Le stesse, accanto alle schede dell'atleta di queste forme: le completano ({@link GymSkeleton#complementing}). */
    private GymPlanWriter.Draft propose(UUID userId, GymBrief brief, List<SessionLoads.Shape> alongside) {
        LocalDate today = clock.today(userId);
        return fromCatalog.draft(userId, brief, needs(userId, today, brief).alongside(alongside),
                around(userId, today, brief));
    }

    /**
     * Quello che un personal trainer chiederebbe prima di scrivere la scheda, dai dati che Hybrx ha già: il passo A
     * del catalogo (§5.1). Le parole libere - preferenze, limitazioni, infortuni - no: le legge
     * {@link GymWordsReader}, perché Java non le legge in modo sicuro.
     *
     * <p>Una lettura per fonte: le discipline, gli obiettivi, le gare della settimana dopo e quella dopo ancora, le
     * sedute in calendario attorno ai giorni scelti, le abitudini, gli esercizi con un carico.
     */
    GymNeeds needs(UUID userId, LocalDate today, GymBrief brief) {
        Map<SportType, Integer> disciplines = new EnumMap<>(SportType.class);
        for (AthleteDiscipline discipline : users.getDisciplines(userId)) {
            int sessions = sessionsOf(discipline);
            if (discipline.sport() != SportType.STRENGTH && sessions > 0) {
                disciplines.merge(discipline.sport(), sessions, Integer::sum);
            }
        }
        SportType goalSport = users.getGoals(userId).stream()
                .map(AthleteGoal::discipline)
                .filter(sport -> sport != null && sport != SportType.STRENGTH)
                .findFirst().orElse(null);
        Set<String> habits = memory.habitKeys(userId);
        boolean lowAdherence = habits.stream().anyMatch(key -> key.startsWith("adherence.") && key.endsWith(".missed"));
        boolean lowRecovery = habits.stream().anyMatch(LOW_RECOVERY::contains);
        boolean runsHurt = habits.stream().anyMatch(key -> key.startsWith(WeekHabits.RUNS_BACK_TO_BACK_HURT));

        GymNeeds needs = new GymNeeds(brief.days(), brief.oneCard(), brief.split(), brief.minutes(), brief.focus(),
                brief.experience(), brief.place(), disciplines, goalSport, false,
                lightLegsDays(userId, today, brief, runsHurt), lowAdherence, lowRecovery, Set.of(), false,
                plans.catalogIdsWithALoad(userId), Set.of());
        SportType main = needs.mainDiscipline();
        boolean raceSoon = main != null && events.between(userId, today, today.plusDays(RACE_SOON_DAYS)).stream()
                .filter(event -> event.kind() == EventKind.RACE)
                .map(AthleteEventView::sport)
                // Una gara senza disciplina scritta conta: prudenza, il mantenimento costa poco.
                .anyMatch(sport -> sport == null || sport == main);
        return raceSoon ? new GymNeeds(needs.days(), needs.oneCard(), needs.split(), needs.minutes(), needs.focus(),
                needs.experience(), needs.place(), needs.disciplines(), needs.goalSport(), true, needs.lightLegsDays(),
                needs.lowAdherence(), needs.lowRecovery(), needs.excluded(), needs.avoidOverhead(), needs.withALoad(),
                needs.preferred(), needs.wishes()) : needs;
    }

    /**
     * Le sedute a settimana di una disciplina: quelle scritte, o i chilometri contati in sedute tipo, all'intero più
     * vicino. La scala zero nella divisione: i km arrivano dal database con due decimali, e «20.00» diviso tenendo la
     * scala era 2,50, cioè due sedute (scan del ramo, 05/10).
     */
    static int sessionsOf(AthleteDiscipline discipline) {
        if (discipline.weeklySessions() != null) {
            return Math.max(0, discipline.weeklySessions());
        }
        if (discipline.weeklyKm() == null || discipline.weeklyKm().signum() <= 0) {
            return 0;
        }
        Integer perSession = KM_PER_SESSION.get(discipline.sport());
        return perSession == null ? 1
                : Math.max(1, discipline.weeklyKm()
                        .divide(BigDecimal.valueOf(perSession), 0, java.math.RoundingMode.HALF_UP).intValue());
    }

    /**
     * I giorni scelti in cui le gambe pesanti non vanno (§5.7): il giorno prima di una seduta dura - ripetute, lungo,
     * gara -, la regola che l'avviso del builder già dice; e, per chi dopo due corse di fila sente dolore, il giorno
     * accanto a due corse di fila.
     */
    private Set<DayOfWeek> lightLegsDays(UUID userId, LocalDate today, GymBrief brief, boolean runsHurt) {
        TrainingWeek next = TrainingWeek.containing(today).next();
        List<PlannedSessionView> week = openBetween(userId, next.monday().minusDays(2), next.sunday().plusDays(2));
        Set<DayOfWeek> light = EnumSet.noneOf(DayOfWeek.class);
        for (DayOfWeek day : brief.days()) {
            LocalDate date = next.monday().plusDays(day.ordinal());
            boolean hardTomorrow = hardOn(week, date.plusDays(1)) != null;
            boolean besideTwoRuns = runsHurt && (runsOn(week, date.minusDays(1)) && runsOn(week, date.minusDays(2))
                    || runsOn(week, date.plusDays(1)) && runsOn(week, date.plusDays(2)));
            if (hardTomorrow || besideTwoRuns) {
                light.add(day);
            }
        }
        return light;
    }

    private static boolean runsOn(List<PlannedSessionView> week, LocalDate date) {
        return week.stream().anyMatch(session -> session.plannedOn().equals(date)
                && (session.sport() == SportType.RUNNING || session.sport() == SportType.TRAIL));
    }

    /**
     * Le altre sedute della settimana dopo nei giorni scelti e in quelli accanto, una riga per seduta, per
     * il modello: «Friday 2026-10-09: running, quality, 8 km». Il giorno dopo una palestra è quello che conta
     * (le gambe), ma anche il giorno prima.
     */
    List<String> around(UUID userId, LocalDate today, GymBrief brief) {
        TrainingWeek next = TrainingWeek.containing(today).next();
        List<PlannedSessionView> week = openBetween(userId, next.monday().minusDays(1), next.sunday().plusDays(1));
        List<String> lines = new ArrayList<>();
        for (PlannedSessionView session : week) {
            if (session.sport() == SportType.STRENGTH) {
                continue;
            }
            DayOfWeek day = session.plannedOn().getDayOfWeek();
            boolean near = brief.days().stream().anyMatch(chosen -> chosen == day || chosen.plus(1) == day
                    || chosen.minus(1) == day);
            if (!near) {
                continue;
            }
            SessionKind kind = WeekRearranger.kindOf(session.kind(), session.sport(), session.note(),
                    session.distanceKm(), longestOtherRun(week, session));
            StringBuilder line = new StringBuilder(day.getDisplayName(TextStyle.FULL, Locale.ENGLISH))
                    .append(' ').append(session.plannedOn()).append(": ")
                    .append(session.sport().name().toLowerCase(Locale.ROOT));
            if (kind != null) {
                line.append(", ").append(kind.name().toLowerCase(Locale.ROOT).replace('_', ' '));
            }
            if (session.distanceKm() != null) {
                line.append(", ").append(session.distanceKm().stripTrailingZeros().toPlainString()).append(" km");
            }
            lines.add(line.toString());
        }
        return lines;
    }

    // ---------- le schede che mancano a un piano ----------

    /**
     * Le schede di palestra che mancano a un piano scritto da Hybrx (02/11, `docs/lavoro/DA-FARE.md` §65 passo 4: «Nuove,
     * me le scrive Hybrx», o meno schede spuntate che palestre a settimana): una per palestra, dalla stessa strada del
     * builder - lo scheletro e i candidati in Java ({@link GymSkeleton}, {@link GymCandidates}), il modello che sceglie fra
     * loro nella corsia {@code gym-plan} sotto {@link AiBudgetGuard}, e il ripiego di Java senza modello o senza budget -
     * con le scelte che il piano non chiede lasciate a Hybrx (la divisione, lo scopo, l'esperienza, un'ora, la palestra
     * completa). Scritte nella libreria come schede vere, tutte o nessuna: diventano dell'atleta.
     *
     * <p><b>Accanto alle schede dell'atleta le completano</b> (03/11, Luca: <i>«deve guardare che tipo di schede hai già
     * (hai Gambe → scrive una parte alta)»</i>): la forma di quelle spuntate la dice {@link SessionLoads#ofCards}, con una
     * query per tutte e l'atleta dentro, e le sedute che mancano le sceglie lo scheletro
     * ({@link GymSkeleton#complementing}) - anche nel ripiego senza modello, che usa lo stesso scheletro.
     *
     * <p>Fuori da ogni transazione: la chiamata al modello non tiene aperta una connessione al database.
     *
     * @param alongside le schede dell'atleta spuntate per il piano, nell'ordine; vuoto con «Nuove»
     * @return gli id delle schede scritte, nell'ordine dei giorni; vuoto quando non si è potuto
     */
    public List<UUID> writeForAPlan(UUID userId, int count, List<UUID> alongside) {
        if (userId == null || count <= 0) {
            return List.of();
        }
        GymBrief brief = new GymBrief(chooseDays(userId, Math.min(count, GymBrief.MOST_DAYS)), false,
                GymSplit.COACH_DECIDES, GymBrief.DEFAULT_MINUTES, GymFocus.COACH_DECIDES, GymExperience.COACH_DECIDES,
                GymPlace.FULL_GYM, null);
        List<SessionLoads.Shape> shapes = alongside == null || alongside.isEmpty() ? List.of()
                : shapesOf(userId, alongside);
        GymPlanWriter.Draft draft = propose(userId, brief, shapes);
        if (draft.failed() || draft.days().isEmpty()) {
            return List.of();
        }
        List<TrainingPlanService.CoachPlanDraft> drafts = draft.days().stream()
                .map(day -> new TrainingPlanService.CoachPlanDraft(day.name(), day.summary(), day.exercises()))
                .toList();
        return plans.createBuilderPlans(userId, drafts).map(TrainingPlanService.CoachPlansWritten::ids)
                .orElse(List.of());
    }

    /** La forma di ogni scheda dell'atleta, nell'ordine; una scheda che non c'è, o senza forma letta, resta fuori. */
    private List<SessionLoads.Shape> shapesOf(UUID userId, List<UUID> cards) {
        Map<UUID, SessionLoads.Card> read = loads.ofCards(userId, cards);
        return cards.stream().map(read::get).filter(java.util.Objects::nonNull).map(SessionLoads.Card::shape)
                .filter(java.util.Objects::nonNull).toList();
    }

    // ---------- la creazione ----------

    /**
     * Crea tutte le schede proposte, e se l'atleta l'ha chiesto le mette in calendario.
     *
     * <p>Tutte o nessuna, come la conferma della chat ({@link TrainingPlanService#createBuilderPlans}); con
     * il loro «Perché questa scheda» e le note di esecuzione, che la pagina ha appena mostrato.
     */
    public Created createAll(UUID userId, List<GymPlanWriter.Day> days, GymBrief brief, boolean calendar) {
        if (days == null || days.isEmpty()) {
            return Created.problem("plan.write.error.notUsable");
        }
        List<TrainingPlanService.CoachPlanDraft> drafts = days.stream()
                .map(day -> new TrainingPlanService.CoachPlanDraft(day.name(), day.summary(), day.exercises()))
                .toList();
        var written = plans.createBuilderPlans(userId, drafts);
        if (written.isEmpty()) {
            return Created.problem("plan.brief.error.notCreated");
        }
        SchedulePlanService.Outcome put = calendar ? putOnTheCalendar(userId, written.get().ids(), brief) : null;
        return new Created(written.get().plans(), put == null ? 0 : put.written(), null,
                put == null ? null : put.error());
    }

    /**
     * Mette in calendario le schede già create con un piano di schede (V150): una per giorno nell'ordine dei giorni, o la
     * stessa in tutti i giorni quando è una sola, per {@link #CALENDAR_WEEKS} settimane dal lunedì dopo. Niente quando le
     * schede non sono quante chieste ({@link GymBrief#fitsTheDays}): quale giorno manca non si sa.
     *
     * <p>Fino al 31/10 le sedute andavano in calendario da sole, senza un piano: Luca, con le palestre di novembre in
     * calendario e «Piani di allenamento» vuoto, *«Il piano palestra non appare quindi non posso cancellarlo»*. Ora sono
     * del piano, che compare fra i piani e si chiude o si elimina con le sue sedute. Uno solo di schede alla volta: con un
     * altro aperto le schede restano salvate e la risposta lo dice ({@code schedulePlan.error.oneOpen}).
     *
     * @return com'è andata: il piano e quante sedute, o perché no
     */
    public SchedulePlanService.Outcome putOnTheCalendar(UUID userId, List<UUID> cards, GymBrief brief) {
        if (cards == null || !brief.fitsTheDays(cards.size())) {
            return new SchedulePlanService.Outcome(null, "schedulePlan.error.empty", 0, 0, 0);
        }
        List<SchedulePlanService.Entry> entries = new ArrayList<>();
        for (int index = 0; index < brief.days().size(); index++) {
            entries.add(new SchedulePlanService.Entry(brief.days().get(index), cards.get(brief.oneCard() ? 0 : index)));
        }
        return schedulePlans.create(userId, new SchedulePlanService.Request(null, entries, CALENDAR_WEEKS, null, false,
                false));
    }

    private List<PlannedSessionView> openBetween(UUID userId, LocalDate from, LocalDate to) {
        return planned.plannedBetween(userId, from, to).stream()
                .filter(session -> session.status() == PlannedStatus.PLANNED)
                .toList();
    }
}
