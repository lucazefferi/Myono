package app.myono.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.DashboardSummary;
import app.myono.dto.WorkoutCost;
import app.myono.model.AthleteEvent;
import app.myono.model.AthleteResult;
import app.myono.model.EventKind;
import app.myono.model.SportType;
import app.myono.repository.AthleteEventRepository;
import app.myono.repository.AthleteResultRepository;
import app.myono.repository.EffortRepository;
import app.myono.repository.EffortRepository.DoneSet;
import app.myono.repository.EffortRepository.Recent;

/**
 * Quanto è costato alla condizione ogni allenamento degli ultimi giorni (07/11, la condizione nuova; {@link WorkoutCost}).
 *
 * <p>Luca: <i>«Utenti usano app anche senza orologio o monitor di FC»</i>, <i>«Le legge tutte, evidenzia carichi,
 * ripetizioni, riposi e stima [...] la pesantezza»</i>, <i>«I coefficienti si basano sui risultati dei test a inizio piano e
 * periodici, sono lì apposta»</i>, e <i>«può basarsi anche sui record dell'utente»</i>. Quindi, per ogni allenamento, dal
 * più fidato:
 * <ol>
 *   <li><b>lo sforzo detto</b> («Quanto hai spinto?», V213) sulla durata;</li>
 *   <li><b>il carico del cardiofrequenzimetro</b> (TRIMP), che contiene già la durata;</li>
 *   <li><b>il contenuto</b>: in palestra le serie spuntate - il carico e le ripetizioni contro il massimale stimato del test
 *   di forza (Brzycki, {@link StrengthTestLoads#oneRepMax}) per squat, panca e stacco, il ritmo delle serie per gli altri,
 *   e i riposi -; nella corsa il passo contro il passo migliore dei test e delle gare degli ultimi sei mesi;</li>
 *   <li><b>la durata</b>, con l'intensità tipica dello sport - per uno sport «Altro» col suo nome, quella letta dal nome
 *   ({@link NamedSports}, 14/11).</li>
 * </ol>
 * Tre letture per atleta (gli allenamenti, le serie, i test), sulla home in cache: niente per riga.
 *
 * <p>I numeri sono una proposta, da far rivedere a Davide: stanno qui e in {@link WorkoutCost}, uno per riga.
 */
@Service
public class WorkoutCosts {

    /** Il passo di riferimento si cerca in sei mesi di test e gare, come il coach legge i test ({@link LongMemory#DAYS}). */
    static final int REFERENCE_DAYS = LongMemory.DAYS;

    /** Una corsa più corta di così non dà un passo di riferimento: tre chilometri. */
    static final double SHORTEST_REFERENCE_M = 3000;

    /**
     * Il passo e l'intensità: al passo di riferimento un'ora è dura (1), e l'intensità scende col cubo del rapporto, come la
     * fatica sale molto più in fretta della velocità. Un lento al 78% del passo di gara pesa la metà.
     */
    static final double PACE_EXPONENT = 3;

    /**
     * Il carico e l'intensità, in palestra: una serie all'85% del massimale stimato è dura (1), al 65% moderata (0,6), al
     * 50% leggera (0,3).
     */
    static final double SHARE_EASY = 0.5;
    static final double INTENSITY_AT_EASY = 0.3;
    static final double INTENSITY_PER_SHARE = 2.0;

    /**
     * Sets per hour without a max: thirty in an hour is a hard session (1), and the rhythm alone never reads harder than
     * that. Until 21/12 it was 24 with no cap, and a dense gym hour took up to 65 points (Luca: «la palestra la abbassa
     * troppo»).
     */
    static final double HARD_SETS_PER_HOUR = 30;
    static final double MOST_RHYTHM_INTENSITY = 1.0;

    /** I riposi: sotto il minuto la seduta pesa di più, oltre i tre minuti un po' meno. */
    static final int SHORT_REST_S = 60;
    static final int LONG_REST_S = 180;
    static final double SHORT_REST_FACTOR = 1.15;
    static final double LONG_REST_FACTOR = 0.9;

    /** Il contenuto non va oltre questi limiti: una lettura sbagliata non fa più danni di una seduta qualunque. */
    static final double LEAST_INTENSITY = 0.3;
    /** A run read from its pace never weighs less than this: an easy run is still more than a walk (21/12). */
    static final double LEAST_RUN_INTENSITY = 0.5;
    /** Work laps of an interval session: the ones within 15% of the fastest lap, at least a kilometre of them. */
    public static final double WORK_LAP_SHARE = 1.15;
    static final double LEAST_WORK_M = 1000;
    static final double MOST_INTENSITY = 1.4;

    /** Le serie con un massimale che servono per leggere il carico: due. */
    static final int SETS_ENOUGH = 2;

    /**
     * A test is done flat out, and weighs at least a hard hour whatever the heart or the minutes say (26/12: «Un test di
     * corsa, che fai al massimo, deve pesare molto non 2/3»): a 5 km test at 139 average read as a fair run.
     */
    static final double TEST_POINTS = WorkoutCost.HARD_HOUR;

    private final EffortRepository efforts;
    private final AthleteResultRepository results;
    private final AthleteClock clock;
    private final NamedSports namedSports;
    private final AthleteEventRepository events;

    public WorkoutCosts(EffortRepository efforts, AthleteResultRepository results, AthleteClock clock,
            NamedSports namedSports, AthleteEventRepository events) {
        this.namedSports = namedSports;
        this.efforts = efforts;
        this.results = results;
        this.clock = clock;
        this.events = events;
    }

    /** I costi degli allenamenti che la condizione conta adesso ({@link DashboardSummary#COUNTED}). */
    @Transactional(readOnly = true)
    public List<WorkoutCost> recent(UUID userId, Instant now) {
        return since(userId, now.minus(DashboardSummary.COUNTED), now, 50);
    }

    /** The costs of the workouts from {@code since} to now, weighed the same way: at most {@code most}. */
    @Transactional(readOnly = true)
    public List<WorkoutCost> since(UUID userId, Instant since, Instant now, int most) {
        List<Recent> workouts = efforts.recentSince(userId, since, most);
        if (workouts.isEmpty()) {
            return List.of();
        }
        ZoneId zone = clock.zoneOf(userId);
        LocalDate today = now.atZone(zone).toLocalDate();
        List<AthleteEvent> tests = events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(userId,
                since.atZone(zone).toLocalDate().minusDays(1), today).stream()
                .filter(event -> event.getKind() == EventKind.TEST).toList();
        return withTheTests(costsOf(userId, workouts), workouts, tests, zone);
    }

    private List<WorkoutCost> costsOf(UUID userId, List<Recent> workouts) {
        boolean needsContent = workouts.stream().anyMatch(one -> one.effort() == null && one.trimp() == null);
        if (!needsContent) {
            return workouts.stream().map(one -> costOf(one, List.of(), Map.of(), null)
                    .named(one.title(), one.sportType())).toList();
        }
        // Uno sport «Altro» senza sforzo detto né battito: l'intensità letta dal suo nome, il titolo (14/11).
        List<String> names = workouts.stream().filter(one -> one.effort() == null && one.trimp() == null)
                .filter(one -> NamedSports.namedByTheAthlete(one.sportType(), one.source())).map(Recent::title)
                .filter(java.util.Objects::nonNull).toList();
        Map<String, SportLoad> named = names.isEmpty() ? Map.of() : namedSports.of(userId, names);
        LocalDate today = clock.today(userId);
        Set<UUID> sessions = workouts.stream().filter(one -> one.effort() == null && one.trimp() == null)
                .map(Recent::session).filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, List<DoneSet>> sets = efforts.doneSets(userId, sessions).stream()
                .collect(Collectors.groupingBy(DoneSet::session));
        Map<StrengthTestLoads.Lift, BigDecimal> maxes = maxesOf(results.testsSince(userId,
                today.minusDays(REFERENCE_DAYS)));
        Double referencePace = referencePace(results.timedRunsSince(userId, today.minusDays(REFERENCE_DAYS)));
        List<WorkoutCost> costs = new ArrayList<>();
        for (Recent one : workouts) {
            SportLoad read = NamedSports.namedByTheAthlete(one.sportType(), one.source())
                    ? NamedSports.readFor(named, one.title()) : null;
            costs.add(costOf(one, one.session() == null ? List.of() : sets.getOrDefault(one.session(), List.of()),
                    maxes, referencePace, read == null ? null : read.effort().hourCost()).named(one.title(),
                    one.sportType()));
        }
        return costs;
    }

    /**
     * The tests among the costs: on the day of a test, the heaviest workout of its sport (any sport, for a test without one)
     * weighs at least {@link #TEST_POINTS}. A warm-up recorded apart stays what it was.
     *
     * @param costs the costs, in the order of {@code workouts}
     */
    static List<WorkoutCost> withTheTests(List<WorkoutCost> costs, List<Recent> workouts,
            List<AthleteEvent> tests, ZoneId zone) {
        if (tests.isEmpty()) {
            return costs;
        }
        List<WorkoutCost> out = new ArrayList<>(costs);
        for (AthleteEvent test : tests) {
            int heaviest = -1;
            for (int i = 0; i < workouts.size(); i++) {
                Recent one = workouts.get(i);
                boolean sameDay = one.start().atZone(zone).toLocalDate().equals(test.getEventOn());
                boolean sameSport = test.getSport() == null || SportType.normalize(one.sportType()) == test.getSport();
                if (sameDay && sameSport && (heaviest < 0 || out.get(i).points() > out.get(heaviest).points())) {
                    heaviest = i;
                }
            }
            if (heaviest >= 0 && out.get(heaviest).points() < TEST_POINTS) {
                out.set(heaviest, out.get(heaviest).atLeast(TEST_POINTS));
            }
        }
        return out;
    }

    /** Il costo di un allenamento, dal dato più fidato che ha. */
    static WorkoutCost costOf(Recent one, List<DoneSet> sets, Map<StrengthTestLoads.Lift, BigDecimal> maxes,
            Double referencePace) {
        return costOf(one, sets, maxes, referencePace, null);
    }

    /**
     * Lo stesso, con l'intensità di uno sport «Altro» letta dal suo nome: vale solo come ultima strada, al posto
     * dell'intensità tipica dello sport, e solo per «Altro».
     *
     * @param namedHourCost quanto è dura un'ora di quello sport ({@code SportLoad.Effort#hourCost}), o null
     */
    static WorkoutCost costOf(Recent one, List<DoneSet> sets, Map<StrengthTestLoads.Lift, BigDecimal> maxes,
            Double referencePace, Double namedHourCost) {
        if (one.effort() != null) {
            return WorkoutCost.ofEffort(one.activityId(), one.end(), one.seconds(), one.effort());
        }
        if (one.trimp() != null) {
            return WorkoutCost.ofHeartRate(one.activityId(), one.end(), one.trimp());
        }
        Optional<Double> content = sets.isEmpty() ? runIntensity(one, referencePace) : gymIntensity(sets, maxes,
                one.seconds());
        return content.map(intensity -> WorkoutCost.ofContent(one.activityId(), one.end(), one.seconds(), intensity))
                .orElseGet(() -> namedHourCost != null
                        ? WorkoutCost.ofDuration(one.activityId(), one.end(), one.seconds(), namedHourCost.doubleValue())
                        : WorkoutCost.ofDuration(one.activityId(), one.end(), one.seconds(), one.sportType()));
    }

    /**
     * Quanto è stata dura una seduta di palestra dalle sue serie: con almeno {@link #SETS_ENOUGH} serie delle tre alzate del
     * test, la quota media del massimale stimato; altrimenti il ritmo delle serie. E i riposi, in tutti e due i casi.
     */
    static Optional<Double> gymIntensity(List<DoneSet> sets, Map<StrengthTestLoads.Lift, BigDecimal> maxes,
            int seconds) {
        double shares = 0;
        int measured = 0;
        for (DoneSet set : sets) {
            StrengthTestLoads.Lift lift = StrengthTestLoads.liftOf(set.exercise());
            Integer reps = StrengthTestLoads.repsOf(set.reps());
            BigDecimal max = lift == null ? null : maxes.get(lift);
            if (max == null || reps == null || reps < 1 || reps > 12 || set.kg() == null || set.kg().signum() <= 0) {
                continue;
            }
            shares += StrengthTestLoads.oneRepMax(set.kg(), reps.shortValue()).doubleValue() / max.doubleValue();
            measured++;
        }
        double intensity;
        if (measured >= SETS_ENOUGH) {
            intensity = INTENSITY_AT_EASY + (shares / measured - SHARE_EASY) * INTENSITY_PER_SHARE;
        } else if (seconds > 0) {
            intensity = Math.min(MOST_RHYTHM_INTENSITY, sets.size() / (seconds / 3600.0) / HARD_SETS_PER_HOUR);
        } else {
            return Optional.empty();
        }
        double rest = sets.stream().map(DoneSet::restSeconds).filter(java.util.Objects::nonNull)
                .mapToInt(Integer::intValue).average().orElse(Double.NaN);
        if (!Double.isNaN(rest)) {
            intensity *= rest < SHORT_REST_S ? SHORT_REST_FACTOR : rest > LONG_REST_S ? LONG_REST_FACTOR : 1;
        }
        return Optional.of(bounded(intensity));
    }

    /**
     * How hard a run was from its pace against the reference pace; empty without either. An interval session is read at
     * the pace of its work laps, not the average with the recoveries in it (21/12, Luca: «ho fatto ripetute [...] deve
     * scendere di più»).
     */
    static Optional<Double> runIntensity(Recent one, Double referencePace) {
        String sport = one.sportType() == null ? "" : one.sportType().toUpperCase(Locale.ROOT);
        boolean run = sport.equals(SportType.RUNNING.name()) || sport.equals(SportType.TRAIL.name());
        if (!run || referencePace == null || one.distanceMeters() == null || one.distanceMeters() < 500
                || one.seconds() <= 0) {
            return Optional.empty();
        }
        double pace = one.seconds() / (one.distanceMeters() / 1000.0);
        if (one.workMeters() != null && one.workSeconds() != null && one.workMeters() >= LEAST_WORK_M
                && one.workSeconds() > 0) {
            pace = Math.min(pace, one.workSeconds() / (one.workMeters() / 1000.0));
        }
        return Optional.of(Math.max(LEAST_RUN_INTENSITY, bounded(Math.pow(referencePace / pace, PACE_EXPONENT))));
    }

    /** Il passo migliore, in secondi al chilometro, fra i test e le gare di corsa da almeno tre chilometri; o null. */
    static Double referencePace(List<AthleteResult> runs) {
        return runs.stream()
                .filter(run -> run.getDistanceMetres().doubleValue() >= SHORTEST_REFERENCE_M && run.getDurationSeconds() > 0)
                .mapToDouble(run -> run.getDurationSeconds() / (run.getDistanceMetres().doubleValue() / 1000.0))
                .min().stream().boxed().findFirst().orElse(null);
    }

    /** Il massimale stimato più recente di ogni alzata, dai test di forza (il più recente per primo). */
    static Map<StrengthTestLoads.Lift, BigDecimal> maxesOf(List<AthleteResult> newestFirst) {
        Map<StrengthTestLoads.Lift, BigDecimal> maxes = new EnumMap<>(StrengthTestLoads.Lift.class);
        for (AthleteResult test : newestFirst) {
            for (StrengthTestLoads.Lift lift : StrengthTestLoads.Lift.values()) {
                BigDecimal max = StrengthTestLoads.maxOf(test, lift);
                if (max != null && max.signum() > 0) {
                    maxes.putIfAbsent(lift, max);
                }
            }
        }
        return maxes;
    }

    private static double bounded(double intensity) {
        return Math.max(LEAST_INTENSITY, Math.min(MOST_INTENSITY, intensity));
    }
}
