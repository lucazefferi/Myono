package app.hybrx.service;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.dto.PlanWeekView;
import app.hybrx.dto.PlannedDay;
import app.hybrx.model.CycleStatus;
import app.hybrx.model.MacroCycle;
import app.hybrx.model.PlanPurpose;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.RaceGoal;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;
import app.hybrx.repository.MacroCycleRepository;
import app.hybrx.repository.PlannedSessionRepository;
import app.hybrx.repository.UserDisciplineRepository;

/**
 * Porta nel calendario tutte le settimane di un piano, qualunque sia il suo scopo.
 *
 * <p><b>Chiesto cosi'</b> (Luca, 03/10): <i>«quando approvo un piano non mi deve chiedere di proporre una
 * settimana, di programmare una settimana, ma deve gia' creare tutte le settimane [...] e metterli nel
 * calendario»</i>. Prima un blocco verso una gara aspettava «Metti in calendario», e un piano senza gara si
 * faceva proporre le settimane una alla volta dal modello.
 *
 * <p><b>Due generatori, una scrittura.</b> Un blocco verso maratona, mezza o Hyrox ha le sue settimane da
 * {@link ProgrammeWriter}, che resta la pagina del programma con il suo feedback; ogni altro piano da
 * {@link PlanWriter}. Le righe pero' si scrivono qui, nello stesso modo: una seduta per giorno, con la
 * disciplina, i numeri e la spiegazione nella nota ({@code planWorkout.*}), legata al piano che l'ha
 * scritta cosi' che riscrivere sostituisca invece di aggiungere.
 *
 * <p><b>Un giorno ha le sedute di un piano solo.</b> Un piano nuovo non scrive sui giorni che hanno gia'
 * una seduta di un altro piano: il suo generatore li tratta come giorni in cui l'atleta non c'e', e il
 * blocco di una gara sposta la seduta su un giorno libero della stessa settimana, o la lascia fuori. Quante
 * restano fuori lo dice la pagina. Le sedute scritte a mano non contano: sono una scelta dell'atleta.
 *
 * <p>Niente qui chiama il modello: e' un conto, gratis, e uguale ogni volta.
 */
@Service
public class PlanCalendar {

    /** Quanto puo' essere lunga una nota: la colonna e' {@code VARCHAR(300)}. */
    static final int MOST_NOTE = 300;

    /** Quando l'atleta non ha detto nulla: tre sedute, che e' quanto basta a qualunque scopo. */
    private static final int SESSIONS_IF_UNSAID = 3;

    private final MacroCycleRepository plans;
    private final MacroCycleService cycles;
    private final PlannedSessionRepository sessions;
    private final PlannedSessionService agenda;
    private final UserDisciplineRepository disciplines;
    private final AthleteClock clock;
    private final MessageSource messages;

    public PlanCalendar(MacroCycleRepository plans, MacroCycleService cycles, PlannedSessionRepository sessions,
            PlannedSessionService agenda, UserDisciplineRepository disciplines, AthleteClock clock,
            MessageSource messages) {
        this.plans = plans;
        this.cycles = cycles;
        this.sessions = sessions;
        this.agenda = agenda;
        this.disciplines = disciplines;
        this.clock = clock;
        this.messages = messages;
    }

    /** Quante sedute sono entrate, e quante sono rimaste fuori perche' i giorni erano di un altro piano. */
    public record Written(int written, int dropped) {

        static final Written NOTHING = new Written(0, 0);
    }

    /**
     * Scrive (o riscrive) le settimane di un piano aperto, da oggi in avanti.
     *
     * <p>Le sedute che il piano aveva gia' scritto da oggi in poi se ne vanno e si riscrivono: e' cosi' che
     * un piano fuso con un altro, o spostato verso una gara piu' lontana, si aggiorna. Il passato non si
     * riscrive. A generatore spento non scrive niente: e' la via di ritorno di {@link MacroCycleService}.
     */
    @Transactional
    public Written write(UUID userId, UUID planId, Locale locale) {
        if (!cycles.isAvailable() || userId == null || planId == null) {
            return Written.NOTHING;
        }
        Optional<MacroCycle> found = plans.findByIdAndUserId(planId, userId)
                .filter(plan -> plan.getStatus() == CycleStatus.ACTIVE);
        if (found.isEmpty()) {
            return Written.NOTHING;
        }
        MacroCycle plan = found.get();
        LocalDate today = clock.now(userId).today();
        sessions.deleteAll(sessions.findByUserIdAndMacroCycleIdAndPlannedOnGreaterThanEqual(userId, planId,
                today));
        Set<LocalDate> taken = takenByOthers(userId, planId, today, plan.getRaceOn());

        List<PlannedSession> rows = new ArrayList<>();
        int dropped;
        if (plan.isRaceBlock()) {
            dropped = raceBlock(userId, plan, today, taken, locale, rows);
        } else {
            PlanWriter.Spec spec = specOf(userId, plan, today, taken);
            for (PlanWriter.Week week : PlanWriter.write(spec)) {
                for (PlanWriter.Session one : week.sessions()) {
                    rows.add(row(userId, plan.getId(), one.day(), one.sport(), one.kind(), one.km(),
                            one.minutes(), note(one.workout(), one.args(), locale)));
                }
            }
            dropped = Math.max(0, count(PlanWriter.write(withoutTaken(spec))) - rows.size());
        }
        sessions.saveAll(rows);
        // Oggi e' stato cancellato e riscritto: se la seduta di oggi era gia' fatta, la riga nuova lo deve
        // sapere, o la home la chiamerebbe saltata (S-079).
        agenda.closeIfAlreadyDone(userId, today);
        agenda.agendaChanged(userId);
        return new Written(rows.size(), dropped);
    }

    /**
     * Il blocco aperto, riscritto: «Metti in calendario» sulla pagina del programma, dopo un feedback che
     * ha cambiato i numeri.
     */
    @Transactional
    public Written writeTheBlock(UUID userId, Locale locale) {
        return cycles.current(userId).map(block -> write(userId, block.getId(), locale))
                .orElse(Written.NOTHING);
    }

    /**
     * Toglie dal calendario le sedute che un piano doveva ancora fare, e tiene quelle fatte.
     *
     * <p>Per «Sostituisci il piano»: chi sostituisce un blocco non vuole due programmi sullo stesso mese,
     * che e' il difetto di sempre (<i>«piu' piani di allenamento generano piu' allenamenti che si
     * sovrappongono»</i>). Chiudere un piano invece le lascia: chiudere non e' eliminare (V84).
     */
    @Transactional
    public int forgetTheRest(UUID userId, UUID planId) {
        if (userId == null || planId == null) {
            return 0;
        }
        LocalDate today = clock.now(userId).today();
        List<PlannedSession> ahead = sessions.findByUserIdAndMacroCycleIdAndPlannedOnGreaterThanEqual(userId,
                planId, today).stream().filter(one -> one.getStatus() != PlannedStatus.DONE).toList();
        sessions.deleteAll(ahead);
        agenda.agendaChanged(userId);
        return ahead.size();
    }

    /**
     * Una settimana del piano come la mostra la sua pagina: le sedute che sono davvero nel calendario,
     * spostate o saltate comprese, e non quelle che il generatore direbbe oggi.
     *
     * @param wanted la settimana chiesta, da 1; fuori misura vale la settimana di oggi
     */
    @Transactional(readOnly = true)
    public Optional<PlanWeekView> week(UUID userId, UUID planId, Integer wanted, Locale locale) {
        if (userId == null || planId == null) {
            return Optional.empty();
        }
        return plans.findByIdAndUserId(planId, userId).map(plan -> {
            LocalDate firstMonday = plan.getStartedOn().with(DayOfWeek.MONDAY);
            int total = (int) ChronoUnit.WEEKS.between(firstMonday, plan.getRaceOn().with(DayOfWeek.MONDAY)) + 1;
            LocalDate today = clock.now(userId).today();
            int current = today.isBefore(firstMonday) ? 1
                    : (int) Math.min(total, ChronoUnit.WEEKS.between(firstMonday, today.with(DayOfWeek.MONDAY)) + 1);
            int shown = wanted == null || wanted < 1 || wanted > total ? current : wanted;
            LocalDate monday = firstMonday.plusWeeks(shown - 1);
            List<PlanWeekView.Row> rows = sessions.findByUserIdAndMacroCycleId(userId, planId).stream()
                    .filter(one -> !one.getPlannedOn().isBefore(monday) && !one.getPlannedOn().isAfter(monday.plusDays(6)))
                    .sorted(Comparator.comparing(PlannedSession::getPlannedOn))
                    .map(one -> rowOf(one, locale))
                    .toList();
            DateTimeFormatter format = DateTimeFormatter.ofPattern("d MMM", locale);
            return new PlanWeekView(shown, total, current, format.format(monday), format.format(monday.plusDays(6)),
                    rows);
        });
    }

    // ---------- il blocco di una gara ----------

    /**
     * Le sedute del blocco, da {@link ProgrammeWriter}, con le spiegazioni dello stesso catalogo dei piani.
     * Una seduta su un giorno di un altro piano si sposta su un giorno libero della stessa settimana, o
     * resta fuori.
     *
     * @return quante sono rimaste fuori
     */
    private int raceBlock(UUID userId, MacroCycle plan, LocalDate today, Set<LocalDate> taken, Locale locale,
            List<PlannedSession> rows) {
        var setup = ProgrammeService.setupOf(plan);
        var weeks = ProgrammeWriter.write(plan.getGoal(),
                Periodisation.of(plan.getGoal(), plan.getStartedOn(), plan.getRaceOn()), plan.getRaceOn(), setup);
        Set<LocalDate> used = new HashSet<>();
        int dropped = 0;
        for (var week : weeks) {
            for (PlannedDay day : week.days()) {
                SportType sport = sportOf(day.kind());
                if (day.day().isBefore(today) || sport == null) {
                    continue;
                }
                LocalDate on = day.day();
                if (taken.contains(on)) {
                    on = freeDayNear(on, today, plan.getRaceOn(), taken, used, setup.unavailable(), week.days());
                    if (on == null) {
                        dropped++;
                        continue;
                    }
                }
                used.add(on);
                rows.add(row(userId, plan.getId(), on, sport, day.kind(), day.km(),
                        day.minutes() == null ? null : day.minutes(), noteFor(plan.getGoal(), day, locale)));
            }
        }
        return dropped;
    }

    /** Un giorno libero della stessa settimana: non passato, non di un altro piano, non occupato dal blocco. */
    private static LocalDate freeDayNear(LocalDate wanted, LocalDate today, LocalDate raceOn, Set<LocalDate> taken,
            Set<LocalDate> used, Set<DayOfWeek> unavailable, List<PlannedDay> week) {
        Set<LocalDate> busy = week.stream().filter(one -> !one.isRest()).map(PlannedDay::day)
                .collect(Collectors.toCollection(HashSet::new));
        LocalDate monday = wanted.with(DayOfWeek.MONDAY);
        for (int distance = 1; distance < 7; distance++) {
            for (int sign : new int[] {1, -1}) {
                LocalDate day = wanted.plusDays((long) sign * distance);
                if (day.isBefore(monday) || day.isAfter(monday.plusDays(6)) || day.isBefore(today)
                        || !day.isBefore(raceOn.minusDays(2)) || taken.contains(day) || used.contains(day)
                        || busy.contains(day) || unavailable.contains(day.getDayOfWeek())) {
                    continue;
                }
                return day;
            }
        }
        return null;
    }

    /**
     * Che disciplina diventa una giornata del blocco. Nulla per il riposo e per la gara, che sul calendario
     * c'e' gia' come evento: scriverla anche qui vorrebbe dire due righe per lo stesso giorno.
     */
    private static SportType sportOf(SessionKind kind) {
        return switch (kind) {
            case EASY_RUN, LONG_RUN, QUALITY, COMPROMISED -> SportType.RUNNING;
            case STRENGTH -> SportType.STRENGTH;
            case METCON -> SportType.TRAINING;
            case RACE, REST -> null;
        };
    }

    /** La nota di una giornata del blocco, con le parole del catalogo dei piani. */
    private String noteFor(RaceGoal goal, PlannedDay day, Locale locale) {
        return switch (day.kind()) {
            case EASY_RUN -> note(PlanWriter.Workout.RUN_EASY, List.of(day.km(), day.pace()), locale);
            case LONG_RUN -> note(PlanWriter.Workout.RUN_LONG, List.of(day.km(), day.pace()), locale);
            case QUALITY -> note(PlanWriter.Workout.RUN_INTERVALS, List.of(day.reps(),
                    metres(day.repMetres()), day.pace(), day.recoverySec()), locale);
            case COMPROMISED -> note(PlanWriter.Workout.HYB_COMPROMISED, List.of(day.reps(), day.pace(),
                    day.stations().stream()
                            .map(station -> say("programme.station." + station.messageSuffix(), locale))
                            .collect(Collectors.joining(", "))), locale);
            case STRENGTH -> note(goal == RaceGoal.HYROX ? PlanWriter.Workout.HYB_STRENGTH
                    : PlanWriter.Workout.RUN_STRENGTH, List.of(day.minutes()), locale);
            case METCON -> note(PlanWriter.Workout.HYB_METCON, List.of(day.minutes()), locale);
            case RACE, REST -> null;
        };
    }

    private static String metres(Integer metres) {
        if (metres == null) {
            return "";
        }
        return metres >= 1000 ? (metres / 1000) + "." + String.format("%03d", metres % 1000) : String.valueOf(metres);
    }

    // ---------- un piano qualunque ----------

    /**
     * Il piano come lo legge {@link PlanWriter}, con i ripieghi qui e in nessun altro posto: quello che il
     * modulo ha chiesto, poi la settimana tipo dell'atleta, poi un valore prudente.
     */
    PlanWriter.Spec specOf(UUID userId, MacroCycle plan, LocalDate today, Set<LocalDate> taken) {
        List<AthleteDiscipline> mine = disciplines.findFor(userId);
        SportType discipline = plan.getDiscipline();
        PlanWriter.Family family = null;
        if (discipline == null && plan.getSportName() != null) {
            family = PlanWriter.Family.of(plan.getSportName());
        } else if (discipline == null) {
            discipline = mine.stream()
                    .filter(row -> SportType.declarable().contains(row.sport()))
                    .max(Comparator.comparingInt(row -> row.weeklySessions() == null ? 0 : row.weeklySessions()))
                    .map(AthleteDiscipline::sport)
                    .orElse(SportType.RUNNING);
        }
        AthleteDiscipline row = rowFor(mine, discipline);
        AthleteDiscipline running = rowFor(mine, SportType.RUNNING);

        int perWeek = plan.getDaysPerWeek() != null ? plan.getDaysPerWeek()
                : row != null && row.weeklySessions() != null && row.weeklySessions() > 0 ? row.weeklySessions()
                : SESSIONS_IF_UNSAID;
        BigDecimal weeklyKm = plan.getBaselineKmPerWeek();
        if (weeklyKm == null) {
            AthleteDiscipline kmRow = discipline == SportType.HIKING ? row : running;
            weeklyKm = kmRow != null && kmRow.weeklyKm() != null && kmRow.weeklyKm().signum() > 0 ? kmRow.weeklyKm()
                    : BigDecimal.valueOf(discipline == SportType.HIKING ? 15 : 20);
        }
        Integer pace = plan.getBaselinePaceSecPerKm() != null ? Integer.valueOf(plan.getBaselinePaceSecPerKm())
                : running != null && running.level() != null ? running.level().paceOneKm() : null;
        boolean novice = row != null && row.level() != null && Integer.valueOf(0).equals(row.level().yearsTraining());
        PlanPurpose purpose = leading(plan.getPurposes());
        return new PlanWriter.Spec(purpose, discipline, family, plan.getStartedOn(),
                plan.getStartedOn().isAfter(today) ? plan.getStartedOn() : today, plan.getRaceOn(),
                purpose == PlanPurpose.RACE ? plan.getRaceOn() : null, Math.max(2, Math.min(7, perWeek)),
                ProgrammeService.readDays(plan.getUnavailableDays()), taken, weeklyKm,
                pace == null ? 300 : pace, novice);
    }

    /**
     * Lo scopo che comanda in un piano che ne ha piu' d'uno (un piano fuso da «collegali»): il piu' prudente.
     * Chi rientra da un infortunio rientra, qualunque altra cosa voglia.
     */
    static PlanPurpose leading(Set<PlanPurpose> purposes) {
        for (PlanPurpose one : List.of(PlanPurpose.INJURY_RETURN, PlanPurpose.ACTIVITY_RETURN, PlanPurpose.RACE)) {
            if (purposes.contains(one)) {
                return one;
            }
        }
        return PlanPurpose.IMPROVE_SPORT;
    }

    private static AthleteDiscipline rowFor(List<AthleteDiscipline> mine, SportType sport) {
        return sport == null ? null : mine.stream().filter(one -> one.sport() == sport).findFirst().orElse(null);
    }

    private static PlanWriter.Spec withoutTaken(PlanWriter.Spec spec) {
        return new PlanWriter.Spec(spec.purpose(), spec.discipline(), spec.family(), spec.planStart(),
                spec.writeFrom(), spec.end(), spec.raceDay(), spec.sessionsPerWeek(), spec.unavailable(), Set.of(),
                spec.weeklyKm(), spec.flatPace(), spec.novice());
    }

    private static int count(List<PlanWriter.Week> weeks) {
        return weeks.stream().mapToInt(week -> week.sessions().size()).sum();
    }

    /**
     * I giorni che hanno gia' una seduta da fare di un altro piano, aperto o chiuso: chiudere un piano lascia
     * le sue sedute (V84), e un piano nuovo che ci scrivesse sopra rifarebbe il mese doppio.
     */
    private Set<LocalDate> takenByOthers(UUID userId, UUID planId, LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            return Set.of();
        }
        return sessions.between(userId, from, to).stream()
                .filter(one -> one.getMacroCycleId() != null && !one.getMacroCycleId().equals(planId))
                .filter(one -> one.getStatus() == PlannedStatus.PLANNED)
                .map(PlannedSession::getPlannedOn)
                .collect(Collectors.toSet());
    }

    // ---------- le righe ----------

    private static PlannedSession row(UUID userId, UUID planId, LocalDate day, SportType sport, SessionKind kind,
            BigDecimal km, Integer minutes, String note) {
        PlannedSession session = new PlannedSession(userId);
        session.describe(sport, day, null, km, minutes == null ? null : minutes.shortValue(), null, note);
        session.writtenBy(planId);
        // Il tipo, quando c'e': riorganizzare la settimana ne ha bisogno per sapere cosa si accorcia e cosa
        // non va il giorno dopo un lungo (V106).
        session.classify(kind);
        return session;
    }

    /**
     * La nota di una seduta: il titolo, i numeri e cosa fare, dal catalogo {@code planWorkout.*}. Il
     * segnaposto della stazione e la famiglia di uno sport diventano parole qui, nella lingua dell'atleta.
     */
    String note(PlanWriter.Workout workout, List<Object> args, Locale locale) {
        List<Object> words = new ArrayList<>(args.size());
        for (Object arg : args) {
            if (PlanWriter.STATION_ANY.equals(arg)) {
                words.add(say("planWorkout.station.any", locale));
            } else if (arg instanceof PlanWriter.Family family) {
                words.add(say("planFamily." + family.messageSuffix()
                        + (workout == PlanWriter.Workout.SUPPORT_CONDITIONING ? ".conditioning" : ".power"), locale));
            } else {
                words.add(arg);
            }
        }
        String note = messages.getMessage("planWorkout." + workout.messageSuffix(), words.toArray(),
                workout.messageSuffix(), locale);
        return note.length() > MOST_NOTE ? note.substring(0, MOST_NOTE - 1) + "…" : note;
    }

    private String say(String key, Locale locale) {
        return messages.getMessage(key, null, key, locale);
    }

    private static PlanWeekView.Row rowOf(PlannedSession one, Locale locale) {
        String note = one.getNote() == null ? "" : one.getNote();
        int cut = note.indexOf(" · ");
        String title = cut > 0 ? note.substring(0, cut) : note;
        String how = cut > 0 ? note.substring(cut + 3) : "";
        String day = one.getPlannedOn().getDayOfWeek().getDisplayName(TextStyle.SHORT, locale) + " "
                + one.getPlannedOn().getDayOfMonth();
        String sport = one.getSport() == null ? null : one.getSport().name().toLowerCase(Locale.ROOT);
        return new PlanWeekView.Row(one.getId(), day, sport, SportType.iconFor(sport), title, how,
                one.getStatus() == PlannedStatus.DONE, one.getStatus() == PlannedStatus.SKIPPED);
    }

}
