package app.myono.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.ExerciseKey;
import app.myono.dto.PlanExerciseView;
import app.myono.dto.PlanSetView;
import app.myono.dto.TrainingPlanView;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SessionKind;
import app.myono.model.WorkoutSession;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.WorkoutSessionRepository;

/**
 * Le schede in calendario come le legge il coach: cosa c'è dentro, cosa carica, le note e l'andamento (31/10).
 *
 * <p><b>Il difetto.</b> Luca: <i>«a me spesso dice "non ho informazioni sulla scheda in programma oggi" perché ho schede
 * create o scansionate da me»</i>. Gli esercizi erano letti tutti, anche quelli scritti a mano; al coach però della seduta
 * di oggi arrivavano solo il nome e l'id della scheda, e il contenuto stava in uno strumento che ne dava le dieci più
 * recenti: una scheda più vecchia, la sua, restava fuori. Ora la seduta di oggi e quella di domani entrano nel contesto
 * della chat con tutto quello che hanno, e una scheda qualunque si legge per id ({@link #schedule}).
 *
 * <p>Tutto quello che si conta lo conta Java: i distretti ({@link SessionLoads}), l'andamento di ogni esercizio
 * ({@link ExerciseTrends}). Al modello arrivano righe da leggere, non numeri da ricavare. Le note le ha scritte l'atleta:
 * stanno nei dati dell'atleta, dove il modello le legge come fatti e mai come istruzioni.
 */
@Service
public class ScheduledSessions {

    /** Quante note di fine seduta di una scheda, dalla più recente. */
    static final int SESSION_NOTES = 3;

    private final PlannedSessionRepository planned;
    private final TrainingPlanService plans;
    private final SessionLoads loads;
    private final ExerciseTrends trends;
    private final WorkoutSessionRepository sessions;
    private final app.myono.repository.TrainingPlanRepository planRows;
    private final NamedSports namedSports;

    /**
     * Le istruzioni del blocco, una costante perché i riquadri della Home le mettono nella loro impronta
     * ({@code DashboardCommentService.PROMPT_FINGERPRINT}): riscritte, ritirano i commenti scritti contro quelle di prima.
     */
    public static final String HEADER = "\nTODAY AND TOMORROW, IN DETAIL - every planned session with what is in it and what"
            + " it loads, read by the server from the athlete's own schedules, whoever wrote them (the coach, the athlete by"
            + " hand, or a photo). Use this instead of saying you do not know the schedule. \"heavy\" means above the"
            + " server's thresholds (legs: 6+ hard sets, or 3+ sets of 6 reps or fewer on a multi-joint lift; upper body: 8+"
            + " sets). The trends are computed by the server: quote them, never recompute them:\n";

    /** Come si dice il conflitto fra oggi e domani: anche questa nell'impronta dei riquadri. */
    public static final String CLASH = "CLASH: tomorrow's session wants fresh %s, and today's training loads them heavy."
            + " Say so if the athlete asks about either.\n";

    /**
     * Come si dice una seduta «Altro» con il nome scritto dall'atleta, prima che il nome sia stato letto: il coach lo
     * giudica da sé. Nell'impronta dei riquadri come le altre due, con {@link #OWN_SPORT_READ}.
     */
    public static final String OWN_SPORT = " (a sport the app does not have, named by the athlete: judge it as that sport -"
            + " what it loads, how hard it is - from what is commonly known; if the name is not a sport you recognise,"
            + " ask what it is)";

    /**
     * Lo stesso, quando il nome è stato letto (14/11, {@link NamedSports}): la riga «loads» sotto è di quello sport, e il
     * coach non deve più scegliere fra il suo giudizio e un numero che lo contraddice. Con la sola {@link #OWN_SPORT} il
     * motocross di Luca aveva sotto «legs light», la regola della corsa, e il coach l'ha ripetuto.
     */
    public static final String OWN_SPORT_READ = " (a sport the app does not have, named by the athlete; the loads below"
            + " were read for that sport by name, once: speak of it as that sport, and never call it lighter than they say)";

    /**
     * Come si dice una seduta che carica un posto che fa male oggi (01/12): la zona, e il dolore o l'infortunio. Nell'impronta
     * dei riquadri come le altre.
     */
    public static final String HURTS = "  HURTS: it loads %s, where they have %s.\n";

    /**
     * Cosa farne, una volta sotto le sedute quando una è segnata {@link #HURTS} (01/12). Luca: <i>«La condizione generale è
     * appunto condizione generale ma se io segnalo un dolore forte alle gambe e oggi ho in programma corsa e ripetute, deve
     * capirlo e dire qualcosa tipo "gli 83 punti di condizione indicano che sei riposato ma il dolore alla tibia dx non si
     * concilia con la corsa di oggi, non farla" [...] deve capire che dolori e infortuni ha l'atleta e consigliare di
     * conseguenza»</i>. Il modello dice a parole; le sedute le cambia Java, con le proposte di {@code PainAdaptation}. La
     * palestra resta, e cambiano gli esercizi sulla zona per fascia (Luca, 01/12: <i>«Dolore forte sarebbe meglio togliere
     * esercizi che caricano, dolore medio sostituire dolore leggero alleggerite»</i>).
     */
    public static final String HURTS_TODAY = "A session marked HURTS loads a place that hurts today. The condition score"
            + " reads the body in general - the workouts still owed, sleep, the check-up - and a high score never makes that"
            + " session suitable: say the two apart, in words like \"you are rested, but the right calf at 8 does not go with"
            + " today's run\". Then say what to do with THAT session. A run, a ride, a swim or any session that is not the"
            + " gym: with a strong pain (6 or more) or an injury that still limits, not as planned - leave it out, or swap it"
            + " for something that spares that place; with a moderate pain (3 to 5), easier and shorter, stopping if it gets"
            + " worse; with a mild one (1 or 2), as planned, stopping if it gets worse. A gym session stays, and what"
            + " changes is the exercises of its schedule that load that place - name them, as its own screen proposes: with"
            + " a strong pain, leave them out; with a moderate pain, swap each for one that spares that place; with a mild"
            + " pain or an injury that still limits, lighter loads. If the facts say it was already eased or a change was proposed for that pain, say"
            + " whether that is enough rather than inventing another change. When it is today's session, this is the first"
            + " thing to say about today.\n";

    /**
     * A done session closed by another card of its sport (12/12): what was planned was not done, and the coach speaks of the card
     * that was. In the boxes' fingerprint like the others.
     */
    public static final String DONE_WITH_ANOTHER = "  DONE WITH ANOTHER SCHEDULE: they did %s instead of the planned one."
            + " Speak only of what they did, shown below; what was planned was not done.\n";

    /**
     * The test's session closed by a gym workout that was not the test (12/12, Luca: «in chat mi dice che oggi ho fatto il test
     * e che ho caricato molto le gambe, ma non è assolutamente vero»). In the boxes' fingerprint like the others.
     */
    public static final String TEST_NOT_DONE = "  THE TEST \"%s\" WAS NOT DONE: the session of its day was closed by %s,"
            + " which is not the test. Never say they did the test or any of its lifts; speak only of what they did, shown"
            + " below.\n";

    /** I posti che fanno male oggi; vuoto nelle prove che costruiscono la classe a mano. */
    private org.springframework.beans.factory.ObjectProvider<OpenInjuries> hurts;

    /**
     * Da un {@code ObjectProvider}, letto solo quando serve: {@link OpenInjuries} legge gli infortuni da
     * {@code HistoryAndRecordsService}, e un cerchio fra bean non fa partire niente (src/main/java/CLAUDE.md).
     */
    @org.springframework.beans.factory.annotation.Autowired
    public void setHurts(org.springframework.beans.factory.ObjectProvider<OpenInjuries> hurts) {
        this.hurts = hurts;
    }

    public ScheduledSessions(PlannedSessionRepository planned, TrainingPlanService plans, SessionLoads loads,
            ExerciseTrends trends, WorkoutSessionRepository sessions, app.myono.repository.TrainingPlanRepository planRows,
            NamedSports namedSports) {
        this.namedSports = namedSports;
        this.planned = planned;
        this.plans = plans;
        this.loads = loads;
        this.trends = trends;
        this.sessions = sessions;
        this.planRows = planRows;
    }

    /** Le sedute di oggi e di domani che il blocco legge: tutte tranne le saltate. */
    private List<PlannedSession> rowsOf(UUID userId, LocalDate today) {
        return planned.between(userId, today, today.plusDays(1)).stream()
                .filter(row -> row.getStatus() != PlannedStatus.SKIPPED).toList();
    }

    /**
     * L'impronta del blocco, per la cache dei riquadri della Home (13/11, DA-FARE §58), dalle sedute di oggi e di domani che la
     * Home ha già letto ({@code PlannedSessionService.agenda}): cambia quando cambia una di loro - il giorno, lo sport, il tipo,
     * lo stato, la scheda, la nota - quando la sua scheda è stata modificata ({@code updated_at}, che ogni salvataggio tocca), o
     * quando i suoi esercizi sono stati letti (la lettura di cosa carica arriva dopo il salvataggio e non tocca la scheda: senza,
     * i riquadri scritti prima della lettura restavano senza «heavy» e senza il conflitto). L'andamento e le note scritte
     * allenandosi cambiano con un allenamento nuovo, e quello è già nell'impronta dei riquadri. Una lettura, e solo quando una
     * seduta ha una scheda. Dal 14/11 anche quando il nome di una seduta «Altro» è stato letto ({@link NamedSports}): un'altra
     * lettura, e solo quando una seduta ha un nome.
     *
     * @return vuota quando oggi e domani non c'è niente: l'impronta dei riquadri resta quella di prima
     */
    @Transactional(readOnly = true)
    public String fingerprint(UUID userId, List<PlannedSession> todayAndTomorrow) {
        List<PlannedSession> rows = todayAndTomorrow == null ? List.of() : todayAndTomorrow.stream()
                .filter(row -> row.getStatus() != PlannedStatus.SKIPPED).toList();
        if (rows.isEmpty()) {
            return "";
        }
        Set<UUID> planIds = rows.stream().map(PlannedSession::getPlanId).filter(java.util.Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<UUID, String> edited = new java.util.HashMap<>();
        if (!planIds.isEmpty()) {
            for (Object[] plan : planRows.editionsOf(userId, planIds)) {
                edited.put((UUID) plan[0], plan[1] + "/" + plan[2] + "/" + plan[3]);
            }
        }
        Map<String, SportLoad> named = namedOf(userId, rows);
        StringBuilder out = new StringBuilder();
        for (PlannedSession row : rows) {
            out.append(row.getPlannedOn()).append(':').append(row.getSport()).append(':').append(row.getSessionKind())
                    .append(':').append(row.getStatus()).append(':').append(row.getPlanId())
                    .append('@').append(row.getPlanId() == null ? "" : edited.get(row.getPlanId()))
                    .append(':').append(java.util.Objects.hashCode(row.getNote()))
                    // La lettura del nome di una seduta «Altro» arriva dopo il salvataggio, come quella degli esercizi:
                    // senza, un riquadro scritto prima restava con il carico della corsa.
                    .append(':').append(Optional.ofNullable(NamedSports.readFor(named, row.getSportName()))
                            .map(SportLoad::fingerprint).orElse(""))
                    .append('|');
        }
        return out.toString();
    }

    /**
     * Il blocco della chat e, dal 13/11, dei riquadri della Home (DA-FARE §58): le sedute di oggi e di domani, ognuna con la sua scheda letta per intero, e il conflitto fra le
     * due quando la seduta di domani vuole freschi i distretti che oggi carica pesante. Niente quando non c'è niente.
     *
     * <p>Una seduta che è il test del suo giorno (13/11) si dice come il test, come la Home la mostra, e non come quello che il
     * piano aveva scritto per lei ({@link MarkedDates#THE_TEST}): carica come una seduta dura, e la sua scheda, se ne ha una,
     * è quella del test.
     *
     * @param marked le gare e i test segnati, dalla stessa lettura del resto del prompt ({@code AthleteEventService#forThePrompt})
     */
    @Transactional(readOnly = true)
    public void appendTo(StringBuilder text, UUID userId, LocalDate today, ZoneId zone, List<MarkedDates.Race> marked) {
        List<PlannedSession> rows = rowsOf(userId, today);
        if (rows.isEmpty()) {
            return;
        }
        Map<UUID, List<WorkoutSession>> ranInstead = ranInstead(userId, rows, today, zone, marked);
        Set<UUID> planIds = rows.stream().map(PlannedSession::getPlanId).filter(java.util.Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        ranInstead.values().stream().flatMap(List::stream).map(WorkoutSession::getPlanId)
                .filter(java.util.Objects::nonNull).forEach(planIds::add);
        Map<UUID, SessionLoads.Load> byPlan = loads.ofPlans(userId, planIds);
        Map<String, SportLoad> named = namedOf(userId, rows);
        text.append(HEADER);
        OpenInjuries readHurts = hurts == null ? null : hurts.getIfAvailable();
        List<OpenInjuries.Hurt> hurting = readHurts == null ? List.of() : readHurts.hurting(userId, today);
        boolean hurtsMarked = false;
        Map<LocalDate, List<SessionLoads.Load>> loadedOn = new LinkedHashMap<>();
        Map<LocalDate, Set<SessionLoads.Region>> freshOn = new LinkedHashMap<>();
        for (PlannedSession row : rows) {
            Optional<MarkedDates.Race> test = MarkedDates.testOn(marked, row.getPlannedOn(), row.getSport());
            List<WorkoutSession> ran = ranInstead.getOrDefault(row.getId(), List.of());
            if (!ran.isEmpty()) {
                SessionKind planned = WeekRearranger.kindOf(row.getSessionKind(), row.getSport(), row.getNote(),
                        row.getDistanceKm(), null);
                SessionLoads.Load load = ran.stream().map(WorkoutSession::getPlanId).filter(byPlan::containsKey)
                        .findFirst().map(byPlan::get).orElseGet(() -> SessionLoads.ofSession(row.getSport(), planned, null));
                loadedOn.computeIfAbsent(row.getPlannedOn(), day -> new ArrayList<>()).add(load);
                String names = namesOf(ran);
                text.append("- ").append(row.getPlannedOn()).append(row.getPlannedOn().equals(today) ? " (today) " : " (tomorrow) ")
                        .append(row.getSport() == null ? "" : row.getSport().id()).append(", done\n")
                        .append(test.isPresent() ? app.myono.util.TextTemplate.fill(TEST_NOT_DONE, test.get().title(), names)
                                : app.myono.util.TextTemplate.fill(DONE_WITH_ANOTHER, names))
                        .append("  loads: ").append(SessionLoads.describe(load)).append('\n');
                hurtsMarked |= appendHurts(text, PainAdaptation.loadedBy(load), hurting);
                for (UUID card : ran.stream().map(WorkoutSession::getPlanId).filter(java.util.Objects::nonNull)
                        .distinct().toList()) {
                    plans.find(userId, card).ifPresent(plan -> appendSchedule(text, userId, plan, zone, "  "));
                }
                continue;
            }
            SessionKind kind = test.isPresent() ? SessionKind.QUALITY : WeekRearranger.kindOf(row.getSessionKind(),
                    row.getSport(), row.getNote(), row.getDistanceKm(), null);
            // Una scheda a blocchi non ha esercizi da cui leggere il carico: «nessun carico» sarebbe falso, e la seduta di
            // Hyrox o di CrossFit presa dal catalogo (24/11) perderebbe il suo, con l'avviso del giorno dopo. Carica come
            // la sua disciplina e il suo tipo, come prima di avere una scheda.
            boolean hasACard = row.getPlanId() != null && byPlan.containsKey(row.getPlanId())
                    && (row.getSport() == null || !row.getSport().usesBlocks());
            // Il nome letto di una seduta «Altro» (14/11), o null: senza, «Altro» carica come la corsa. Con una scheda
            // attaccata decide la scheda, come per ogni seduta, e la lettura del nome non si usa.
            SportLoad read = hasACard ? null : NamedSports.readFor(named, row.getSportName());
            SessionLoads.Load load = hasACard
                    ? byPlan.get(row.getPlanId()) : SessionLoads.ofSession(row.getSport(), kind, read);
            loadedOn.computeIfAbsent(row.getPlannedOn(), day -> new ArrayList<>()).add(load);
            freshOn.computeIfAbsent(row.getPlannedOn(), day -> new LinkedHashSet<>())
                    .addAll(SessionLoads.wantsFresh(row.getSport(), kind, load, read));
            text.append("- ").append(row.getPlannedOn()).append(row.getPlannedOn().equals(today) ? " (today) " : " (tomorrow) ")
                    .append(row.getSport() == null ? "" : row.getSport().id())
                    .append(ownSport(row, read != null));
            if (test.isPresent()) {
                text.append(", ").append(row.getStatus().name().toLowerCase(Locale.ROOT)).append(": ")
                        .append(app.myono.util.TextTemplate.fill(MarkedDates.THE_TEST, test.get().title()))
                        .append("  loads: ").append(SessionLoads.describe(load)).append('\n');
                hurtsMarked |= appendHurts(text, zonesOf(row, kind, load, hasACard, read), hurting);
                if (row.getPlanId() != null) {
                    plans.find(userId, row.getPlanId()).ifPresent(plan -> appendSchedule(text, userId, plan, zone, "  "));
                }
                continue;
            }
            text.append(kind == null ? "" : " " + kind.name().toLowerCase(Locale.ROOT).replace('_', ' '))
                    .append(", ").append(row.getStatus().name().toLowerCase(Locale.ROOT)).append('\n')
                    .append("  loads: ").append(SessionLoads.describe(load)).append('\n');
            hurtsMarked |= appendHurts(text, zonesOf(row, kind, load, hasACard, read), hurting);
            if (row.getPlanId() == null) {
                text.append("  no schedule attached").append(row.getNote() == null ? "" : "; what the plan says: "
                        + ExerciseTrends.oneLine(row.getNote())).append('\n');
                continue;
            }
            plans.find(userId, row.getPlanId()).ifPresentOrElse(
                    plan -> appendSchedule(text, userId, plan, zone, "  "),
                    () -> text.append("  its schedule was deleted\n"));
        }
        LocalDate tomorrow = today.plusDays(1);
        for (SessionLoads.Region region : freshOn.getOrDefault(tomorrow, Set.of())) {
            if (loadedOn.getOrDefault(today, List.of()).stream().anyMatch(load -> load.heavy(region))) {
                text.append(app.myono.util.TextTemplate.fill(CLASH, regionName(region)));
            }
        }
        if (hurtsMarked) {
            text.append(HURTS_TODAY);
        }
    }

    /**
     * Today's test sessions closed by a workout that was not the test (12/12): for the Home's lines, which say the test of the
     * day and must not say it done ({@code DashboardCommentService#appendPlannedOrTest}). Two queries, and only when called.
     */
    @Transactional(readOnly = true)
    public Map<UUID, String> testsNotRun(UUID userId, LocalDate today, ZoneId zone, List<MarkedDates.Race> marked) {
        List<PlannedSession> rows = rowsOf(userId, today).stream()
                .filter(row -> MarkedDates.testOn(marked, row.getPlannedOn(), row.getSport()).isPresent()).toList();
        Map<UUID, String> out = new LinkedHashMap<>();
        ranInstead(userId, rows, today, zone, marked).forEach((id, ran) -> out.put(id, namesOf(ran)));
        return out;
    }

    /** What was run, named for the coach: «"Parte alta B"», or a session without a schedule. */
    static String namesOf(List<WorkoutSession> ran) {
        return ran.stream().map(one -> one.getPlanName() == null || one.getPlanName().isBlank()
                ? "a session without a schedule" : "\"" + one.getPlanName() + "\"").distinct()
                .collect(Collectors.joining(" and "));
    }

    /**
     * The app's gym sessions that closed a done session of today in place of its own card (12/12), by the session's id: the
     * finished sessions of its sport that day, when none ran its card. For a strength test's session, when none is the test either
     * ({@link StrengthTestCard#isTheTest}: since 07/11 a test done with another card counts by its lifts). One query, and none
     * without such a session.
     */
    private Map<UUID, List<WorkoutSession>> ranInstead(UUID userId, List<PlannedSession> rows, LocalDate today, ZoneId zone,
            List<MarkedDates.Race> marked) {
        List<PlannedSession> done = rows.stream().filter(row -> row.getStatus() == PlannedStatus.DONE
                && row.getPlanId() != null && row.getSport() != null && !row.getPlannedOn().isAfter(today)).toList();
        if (done.isEmpty()) {
            return Map.of();
        }
        List<WorkoutSession> finished = sessions.findByUserIdAndFinishedAtIsNotNullAndStartedAtBetweenOrderByStartedAtAsc(
                userId, today.atStartOfDay(zone).toInstant(), today.plusDays(1).atStartOfDay(zone).toInstant());
        Map<UUID, List<WorkoutSession>> out = new LinkedHashMap<>();
        for (PlannedSession row : done) {
            List<WorkoutSession> ofSport = finished.stream().filter(one -> one.getSport() == row.getSport()
                    && row.getPlannedOn().equals(one.getStartedAt().atZone(zone).toLocalDate())).toList();
            if (ofSport.isEmpty() || ofSport.stream().anyMatch(one -> row.getPlanId().equals(one.getPlanId()))) {
                continue;
            }
            boolean aTest = MarkedDates.testOn(marked, row.getPlannedOn(), row.getSport()).isPresent();
            if (aTest && (row.getSport() != app.myono.model.SportType.STRENGTH
                    || StrengthTestCard.isTheTest(ofSport, row.getPlanId()))) {
                continue;
            }
            out.put(row.getId(), ofSport);
        }
        return out;
    }

    /**
     * Le zone che una seduta carica: dai distretti della sua scheda, o dalla sua disciplina e dal suo tipo (le stesse di
     * {@link PainAdaptation#loadedBy(PainAdaptation.Planned)}, quelle con cui Java propone di alleggerirla). Una palestra senza
     * scheda non si sa, e non si segna.
     */
    private static Set<app.myono.model.BodyArea> zonesOf(PlannedSession row, SessionKind kind, SessionLoads.Load load,
            boolean hasACard, SportLoad read) {
        if (hasACard) {
            return PainAdaptation.loadedBy(load);
        }
        if (row.getSport() == null) {
            return Set.of();
        }
        return PainAdaptation.loadedBy(new PainAdaptation.Planned(row.getId(), row.getSport(), kind, row.getPlannedOn(),
                null, null, null, null, null, null, read));
    }

    /**
     * Una riga {@link #HURTS} per ogni posto che fa male fra quelli che la seduta carica (01/12), il dolore più forte prima.
     *
     * @return se ne ha scritta almeno una
     */
    static boolean appendHurts(StringBuilder text, Set<app.myono.model.BodyArea> zones, List<OpenInjuries.Hurt> hurting) {
        boolean wrote = false;
        for (OpenInjuries.Hurt hurt : hurting.stream()
                .sorted(java.util.Comparator.comparingInt(OpenInjuries.Hurt::intensity).reversed()).toList()) {
            if (!zones.contains(hurt.area())) {
                continue;
            }
            String where = hurt.area().name().toLowerCase(Locale.ROOT).replace('_', ' ')
                    + (hurt.side() == null || hurt.side() == app.myono.model.BodyArea.Side.NONE ? ""
                            : ", " + hurt.side().name().toLowerCase(Locale.ROOT));
            String what = hurt.injury() ? "an open injury that still limits training"
                    : "an open pain, " + switch (PainAdaptation.Band.of(hurt.intensity())) {
                        case SEVERE -> "strong";
                        case MODERATE -> "moderate";
                        case MILD -> "mild";
                    } + ", " + hurt.intensity() + "/10";
            text.append(app.myono.util.TextTemplate.fill(HURTS, where, what));
            wrote = true;
        }
        return wrote;
    }

    /** Le letture dei nomi delle sedute «Altro» di queste righe, per chiave: una query, e nessuna senza un nome. */
    private Map<String, SportLoad> namedOf(UUID userId, List<PlannedSession> rows) {
        List<String> names = rows.stream().filter(row -> row.getSport() == app.myono.model.SportType.OTHER)
                .map(PlannedSession::getSportName).filter(java.util.Objects::nonNull).toList();
        return names.isEmpty() ? Map.of() : namedSports.of(userId, names);
    }

    /**
     * Lo sport che l'app non ha, col nome scritto dall'atleta (08/11, Luca: «il coach però deve comunque leggere cosa c'è
     * scritto»): «OTHER: "Motocross"», e la consegna di leggerlo come lo sport che e' - quanto carica, che giorno vuole
     * dopo - con quello che si sa del settore ({@link #OWN_SPORT}). Se il nome non dice uno sport, il coach lo chiede.
     * Dal 14/11, quando il nome è già stato letto, la consegna dice che i carichi sotto sono di quello sport
     * ({@link #OWN_SPORT_READ}).
     *
     * @param read se il nome ha una lettura, cioè se la riga «loads» è dello sport e non della regola della corsa
     */
    static String ownSport(PlannedSession row, boolean read) {
        String name = row.getSport() == app.myono.model.SportType.OTHER ? row.getSportName() : null;
        if (name == null || name.isBlank()) {
            return "";
        }
        return ": \"" + name.strip() + "\"" + (read ? OWN_SPORT_READ : OWN_SPORT);
    }

    /** Una scheda per lo strumento del coach: tutto quello che il blocco della chat dice, per qualunque scheda. */
    @Transactional(readOnly = true)
    public Optional<Map<String, Object>> schedule(UUID userId, UUID planId, ZoneId zone) {
        return plans.find(userId, planId).map(plan -> {
            StringBuilder text = new StringBuilder();
            appendSchedule(text, userId, plan, zone, "");
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("planId", plan.id().toString());
            out.put("name", plan.name());
            out.put("sport", plan.sport() == null ? null : plan.sport().id());
            out.put("loads", SessionLoads.describe(loads.ofPlans(userId, List.of(planId))
                    .getOrDefault(planId, SessionLoads.Load.NOTHING)));
            out.put("content", text.toString());
            return out;
        });
    }

    /** Cosa carica ogni scheda, in una riga, per l'elenco delle sedute in calendario dello strumento. */
    @Transactional(readOnly = true)
    public Map<String, String> loadsOf(UUID userId, Collection<UUID> planIds) {
        Map<String, String> out = new LinkedHashMap<>();
        loads.ofPlans(userId, planIds).forEach((id, load) -> out.put(id.toString(), SessionLoads.describe(load)));
        return out;
    }

    /** Il contenuto di una scheda: gli esercizi con le serie, le note, l'andamento di ognuno, le note di fine seduta. */
    private void appendSchedule(StringBuilder text, UUID userId, TrainingPlanView plan, ZoneId zone, String indent) {
        text.append(indent).append("schedule \"").append(plan.name()).append('"');
        if (plan.summary() != null && !plan.summary().isBlank()) {
            text.append(" - ").append(ExerciseTrends.oneLine(plan.summary()));
        }
        text.append('\n');
        if (plan.blocks() != null && !plan.blocks().isEmpty()) {
            text.append(indent).append("  ").append(plan.blocks().size()).append(" blocks: ")
                    .append(plan.blocks().stream().map(block -> block.kind().name().toLowerCase(Locale.ROOT)
                            + " x" + (block.sets() == null ? 0 : block.sets().size()))
                            .collect(Collectors.joining(", ")))
                    .append('\n');
        }
        List<PlanExerciseView> exercises = plan.exercises() == null ? List.of() : plan.exercises();
        Map<ExerciseKey, ExerciseTrends.Trend> trend = trends.of(userId, exercises.stream()
                .map(one -> ExerciseKey.ofLine(one.catalogId(), one.name())).toList(), zone);
        for (PlanExerciseView exercise : exercises) {
            text.append(indent).append("  * ").append(exercise.name()).append(": ").append(sets(exercise.sets()));
            if (exercise.notes() != null && !exercise.notes().isBlank()) {
                text.append("; note in the schedule: ").append(ExerciseTrends.oneLine(exercise.notes()));
            }
            text.append('\n');
            ExerciseTrends.Trend line = trend.get(ExerciseKey.ofLine(exercise.catalogId(), exercise.name()));
            if (line != null) {
                text.append(indent).append("    trend: ").append(line.line()).append('\n');
                if (!line.notes().isEmpty()) {
                    text.append(indent).append("    written under it while training: ")
                            .append(String.join(" | ", line.notes())).append('\n');
                }
            }
        }
        List<String> notes = sessions.notedSessionsOfPlan(userId, plan.id(), PageRequest.of(0, SESSION_NOTES)).stream()
                .map(one -> one.getStartedAt().atZone(zone).toLocalDate() + ": " + ExerciseTrends.oneLine(one.getNotes()))
                .toList();
        if (!notes.isEmpty()) {
            text.append(indent).append("  written at the end of this schedule: ").append(String.join(" | ", notes))
                    .append('\n');
        }
    }

    /** Le serie, raccolte quando sono uguali: «4 x 6 @ 80 kg, rest 120s». */
    static String sets(List<PlanSetView> sets) {
        if (sets == null || sets.isEmpty()) {
            return "no sets";
        }
        List<String> groups = new ArrayList<>();
        int i = 0;
        while (i < sets.size()) {
            PlanSetView first = sets.get(i);
            int same = 1;
            while (i + same < sets.size() && alike(first, sets.get(i + same))) {
                same++;
            }
            String one = (first.reps() == null || first.reps().isBlank() ? "?" : first.reps().strip())
                    + (first.weightKg() == null || first.weightKg().signum() == 0 ? ""
                            : " @ " + first.weightKg().stripTrailingZeros().toPlainString() + " kg")
                    + (first.restSeconds() == null ? "" : ", rest " + first.restSeconds()
                            + (first.restUpToSeconds() == null ? "" : "-" + first.restUpToSeconds()) + "s");
            groups.add(same + " x " + one);
            i += same;
        }
        return String.join("; ", groups);
    }

    private static boolean alike(PlanSetView one, PlanSetView other) {
        return java.util.Objects.equals(one.reps(), other.reps())
                && (one.weightKg() == null ? other.weightKg() == null
                        : other.weightKg() != null && one.weightKg().compareTo(other.weightKg()) == 0)
                && java.util.Objects.equals(one.restSeconds(), other.restSeconds())
                && java.util.Objects.equals(one.restUpToSeconds(), other.restUpToSeconds());
    }

    private static String regionName(SessionLoads.Region region) {
        return switch (region) {
            case LOWER -> "legs";
            case UPPER -> "upper body";
            case CORE -> "core";
        };
    }
}
