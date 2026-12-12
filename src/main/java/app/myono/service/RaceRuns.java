package app.myono.service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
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

    /**
     * Quanto lontano dall'ora della partenza può cominciare la corsa: tre ore. Abbastanza per un
     * riscaldamento registrato a parte o un orologio avviato in ritardo; non abbastanza per scambiare per la
     * gara la corsetta del pomeriggio.
     */
    static final Duration MOST_APART = Duration.ofHours(3);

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
     * La regola automatica: fra le attività del giorno della gara e di uno sport che può essere la gara,
     * quella che comincia più vicino all'ora della partenza, entro {@link #MOST_APART}; senza un'ora, la più
     * lunga. Null quando nessuna lo è.
     */
    public static ActivitySummary pick(AthleteEventView race, List<ActivitySummary> sameDay, ZoneId zone) {
        if (race == null || sameDay == null || sameDay.isEmpty()) {
            return null;
        }
        List<ActivitySummary> candidates = sameDay.stream()
                .filter(run -> run.startTime() != null
                        && race.eventOn().equals(run.startTime().atZone(zone).toLocalDate()))
                .filter(run -> canBe(race.sport(), run.sportType()))
                .toList();
        if (race.startsAt() == null) {
            return candidates.stream()
                    .max(Comparator.comparingInt((ActivitySummary run) -> run.durationSeconds() == null ? 0 : run.durationSeconds())
                            .thenComparing(ActivitySummary::startTime, Comparator.reverseOrder()))
                    .orElse(null);
        }
        LocalTime start = race.startsAt();
        return candidates.stream()
                .filter(run -> apart(run, start, zone).compareTo(MOST_APART) <= 0)
                .min(Comparator.comparing((ActivitySummary run) -> apart(run, start, zone))
                        .thenComparing(ActivitySummary::startTime))
                .orElse(null);
    }

    private static Duration apart(ActivitySummary run, LocalTime start, ZoneId zone) {
        return Duration.between(start, run.startTime().atZone(zone).toLocalTime()).abs();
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
     * I test di oggi non ancora finiti per la loro ora, con l'allenamento della loro disciplina già arrivato (03/11, Luca:
     * «dopo l'orario previsto o quando entra un allenamento della stessa disciplina deve apparire un form»): chiedono il
     * risultato da subito. Una query, e solo quando c'è un test aperto.
     */
    @Transactional(readOnly = true)
    public java.util.Set<UUID> testsAlreadyRun(UUID userId, List<AthleteEventView> events,
            java.time.LocalDateTime moment) {
        List<AthleteEventView> open = events == null ? List.of() : events.stream()
                .filter(event -> event.kind() == app.myono.model.EventKind.TEST && event.isToday()
                        && !event.hasEndedBy(moment))
                .toList();
        if (open.isEmpty()) {
            return java.util.Set.of();
        }
        return forRaces(userId, open).entrySet().stream().filter(run -> run.getValue().linked() != null)
                .map(Map.Entry::getKey).collect(java.util.stream.Collectors.toSet());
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
