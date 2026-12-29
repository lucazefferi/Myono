package app.myono.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.ActivitySummary;
import app.myono.dto.AthleteEventView;
import app.myono.dto.RaceRun;
import app.myono.model.AthleteEvent;
import app.myono.model.SportType;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.AthleteEventRepository;

/**
 * Una gara e la sua corsa: quale attività dell'orologio è la gara.
 *
 * <p>Luca, 04/10: <i>«la gara e la corsa dello stesso giorno: bisogna che siano collegate»</i>. Fino ad
 * allora erano due righe sulla carta delle attività recenti - la gara con il risultato, la corsa con i
 * grafici - e il risultato si scriveva a mano anche quando l'orologio l'aveva già.
 *
 * <p><b>Automatico, e modificabile</b> (scelto da Luca lo stesso giorno). La regola ({@link #pick}) sta qui
 * in Java e non si salva: un calcolo si rifà, e sulla home lavora sugli allenamenti già letti, senza una
 * query. Si salva solo quello che l'atleta sceglie nel foglio del risultato ({@link #choose}): una corsa, o
 * «nessuna» (V133).
 */
@Service
public class RaceRuns {

    /** Quante attività si leggono al più per i giorni di una pagina: un tetto, non la finestra. */
    static final int MOST_ROWS = 200;

    private final ActivityQueryRepository activities;
    private final AthleteEventRepository events;
    private final AthleteClock clock;
    /** Le alzate di un test di forza dalla seduta della sua scheda (06/11); nulla nelle prove che non le chiedono. */
    private final StrengthTestCard strengthTestCard;

    public RaceRuns(ActivityQueryRepository activities, AthleteEventRepository events, AthleteClock clock) {
        this(activities, events, clock, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public RaceRuns(ActivityQueryRepository activities, AthleteEventRepository events, AthleteClock clock,
            StrengthTestCard strengthTestCard) {
        this.strengthTestCard = strengthTestCard;
        this.activities = activities;
        this.events = events;
        this.clock = clock;
    }

    /**
     * La corsa di questa gara fra le attività del suo giorno: quella scelta dall'atleta, o quella che la
     * regola trova. Null quando l'atleta ha detto «nessuna», o la regola non ne trova.
     */
    public static ActivitySummary linkedFrom(AthleteEventView race, List<ActivitySummary> sameDay, ZoneId zone) {
        if (race.activityChosen()) {
            return race.activityId() == null ? null : sameDay.stream()
                    .filter(run -> race.activityId().equals(run.id()))
                    .findFirst().orElse(null);
        }
        return pick(race, sameDay, zone);
    }

    /**
     * The automatic rule: among the workouts of the race's day whose sport can be the race, the longest (a warm-up recorded
     * apart is shorter). Until 29/12 the one that began nearest the start time; the start time is no longer asked.
     */
    public static ActivitySummary pick(AthleteEventView race, List<ActivitySummary> sameDay, ZoneId zone) {
        if (race == null || sameDay == null || sameDay.isEmpty()) {
            return null;
        }
        return sameDay.stream()
                .filter(run -> run.startTime() != null
                        && race.eventOn().equals(run.startTime().atZone(zone).toLocalDate()))
                .filter(run -> canBe(race.sport(), run.sportType()))
                .max(Comparator.comparingInt((ActivitySummary run) -> run.durationSeconds() == null ? 0 : run.durationSeconds())
                        .thenComparing(ActivitySummary::startTime, Comparator.reverseOrder()))
                .orElse(null);
    }

    /**
     * Se un'attività di questo sport può essere una gara di quell'altro. Una gara senza sport è di tutti; una
     * corsa in montagna può essere un trail e il contrario, e una camminata un trekking: in gara sono la stessa
     * prova. Un Hyrox, un CrossFit e un OCR sono quello che un dispositivo chiama con i suoi nomi
     * ({@link SportType#recordedAs}), lo stesso elenco con cui una scheda eseguita trova il suo orologio.
     */
    static boolean canBe(SportType race, String recorded) {
        if (race == null) {
            return true;
        }
        SportType done = SportType.normalize(recorded);
        return switch (race) {
            case RUNNING, TRAIL -> done == SportType.RUNNING || done == SportType.TRAIL;
            case WALKING, HIKING -> done == SportType.WALKING || done == SportType.HIKING;
            default -> race.recordedAs(done);
        };
    }

    /**
     * Le corse delle gare che una pagina disegna con il loro foglio del risultato: per ognuna le attività del
     * suo giorno e quella collegata, e per un test di forza le alzate della seduta della sua scheda
     * ({@link StrengthTestCard#liftsFor}). Una query sola per tutte, e tre in più solo con un test di forza.
     *
     * <p>A strength test is not linked to a gym workout of its day that was not the test ({@link StrengthTestCard#notRunBy}),
     * unless the athlete chose it: another card of the plan is not the test (12/12).
     */
    @Transactional(readOnly = true)
    public Map<UUID, RaceRun> forRaces(UUID userId, List<AthleteEventView> races) {
        if (races == null || races.isEmpty()) {
            return Map.of();
        }
        ZoneId zone = clock.zoneOf(userId);
        List<ActivitySummary> onTheirDays = activities.findOnDays(userId,
                races.stream().map(AthleteEventView::eventOn).toList(), zone, MOST_ROWS);
        Map<UUID, app.myono.dto.ResultView.Test> lifts = strengthTestCard == null ? Map.of()
                : strengthTestCard.liftsFor(userId, races);
        java.util.Set<UUID> notRun = strengthTestCard == null ? java.util.Set.of()
                : strengthTestCard.notRunBy(userId, races);
        Map<UUID, RaceRun> runs = new LinkedHashMap<>();
        for (AthleteEventView race : races) {
            List<ActivitySummary> sameDay = onTheirDays.stream()
                    .filter(run -> race.eventOn().equals(run.startTime().atZone(zone).toLocalDate()))
                    .toList();
            ActivitySummary linked = notRun.contains(race.id()) && !race.activityChosen() ? null
                    : linkedFrom(race, sameDay, zone);
            runs.put(race.id(), new RaceRun(sameDay, linked, lifts.get(race.id())));
        }
        return runs;
    }

    /**
     * Today's races and tests whose workout has already arrived (03/11, Luca: «quando entra un allenamento della stessa
     * disciplina deve apparire un form»; for races too since 29/12, when the start time went): they are over before their day
     * is, and ask how it went. One query, and only with one of them today.
     */
    @Transactional(readOnly = true)
    public java.util.Set<UUID> runToday(UUID userId, List<AthleteEventView> events) {
        List<AthleteEventView> open = events == null ? List.of() : events.stream()
                .filter(event -> event.isToday() && event.kind() != null && event.kind().canHaveAResult()).toList();
        if (open.isEmpty()) {
            return java.util.Set.of();
        }
        Map<UUID, RaceRun> runs = forRaces(userId, open);
        return open.stream().filter(race -> isTheRaceItself(race, runs.get(race.id()).linked())).map(AthleteEventView::id)
                .collect(java.util.stream.Collectors.toSet());
    }

    /** If one of these workouts of the race's day is the race already run. */
    static boolean hasBeenRun(AthleteEventView race, List<ActivitySummary> sameDay, ZoneId zone) {
        return isTheRaceItself(race, linkedFrom(race, sameDay, zone));
    }

    /** The workout the athlete linked, or one long enough: a run under half of the race's kilometres is its warm-up. */
    private static boolean isTheRaceItself(AthleteEventView race, ActivitySummary run) {
        if (run == null) {
            return false;
        }
        java.math.BigDecimal km = race.course().km();
        return race.activityChosen() || km == null || run.distanceMeters() == null
                || run.distanceMeters().doubleValue() >= km.doubleValue() * 500;
    }

    /**
     * Quello che l'atleta sceglie nel foglio del risultato: l'id di un'attività del giorno della gara, o
     * {@code none}. Un'attività di un altro giorno o di un altro atleta, o un valore che non si legge, non
     * scrivono niente.
     *
     * @return vero quando la scelta è stata scritta
     */
    @Transactional
    public boolean choose(UUID userId, UUID eventId, String choice) {
        if (choice == null || choice.isBlank()) {
            return false;
        }
        Optional<AthleteEvent> race = events.findByIdAndUserId(eventId, userId)
                .filter(event -> event.getKind() != null && event.getKind().canHaveAResult());
        if (race.isEmpty()) {
            return false;
        }
        if ("none".equals(choice.strip())) {
            return events.chooseRun(userId, eventId, null) == 1;
        }
        UUID wanted;
        try {
            wanted = UUID.fromString(choice.strip());
        } catch (IllegalArgumentException notAnId) {
            return false;
        }
        LocalDate day = race.get().getEventOn();
        boolean ofThatDay = activities.findOnDays(userId, List.of(day), clock.zoneOf(userId), MOST_ROWS).stream()
                .anyMatch(run -> wanted.equals(run.id()));
        return ofThatDay && events.chooseRun(userId, eventId, wanted) == 1;
    }
}
