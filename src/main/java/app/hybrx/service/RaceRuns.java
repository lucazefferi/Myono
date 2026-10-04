package app.hybrx.service;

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

import app.hybrx.dto.ActivitySummary;
import app.hybrx.dto.AthleteEventView;
import app.hybrx.dto.RaceRun;
import app.hybrx.model.AthleteEvent;
import app.hybrx.model.SportType;
import app.hybrx.repository.ActivityQueryRepository;
import app.hybrx.repository.AthleteEventRepository;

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

    public RaceRuns(ActivityQueryRepository activities, AthleteEventRepository events, AthleteClock clock) {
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
                    .max(Comparator.comparing((ActivitySummary run) -> run.durationSeconds() == null ? 0 : run.durationSeconds())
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
     * corsa in montagna può essere un trail e il contrario; un Hyrox e un CrossFit sono quello che un orologio
     * chiama allenamento, forza o «altro», e un OCR una corsa.
     */
    static boolean canBe(SportType race, String recorded) {
        if (race == null) {
            return true;
        }
        SportType done = SportType.normalize(recorded);
        if (race == done) {
            return true;
        }
        return switch (race) {
            case RUNNING, TRAIL -> done == SportType.RUNNING || done == SportType.TRAIL;
            case WALKING, HIKING -> done == SportType.WALKING || done == SportType.HIKING;
            case HYROX, CROSSFIT -> done == SportType.HYROX || done == SportType.CROSSFIT
                    || done == SportType.TRAINING || done == SportType.STRENGTH || done == SportType.OTHER;
            case OCR -> done == SportType.RUNNING || done == SportType.TRAIL || done == SportType.TRAINING
                    || done == SportType.OTHER;
            default -> false;
        };
    }

    /**
     * Le corse delle gare che una pagina disegna con il loro foglio del risultato: per ognuna le attività del
     * suo giorno e quella collegata. Una query sola per tutte.
     */
    @Transactional(readOnly = true)
    public Map<UUID, RaceRun> forRaces(UUID userId, List<AthleteEventView> races) {
        if (races == null || races.isEmpty()) {
            return Map.of();
        }
        ZoneId zone = clock.zoneOf(userId);
        List<ActivitySummary> onTheirDays = activities.findOnDays(userId,
                races.stream().map(AthleteEventView::eventOn).toList(), zone, MOST_ROWS);
        Map<UUID, RaceRun> runs = new LinkedHashMap<>();
        for (AthleteEventView race : races) {
            List<ActivitySummary> sameDay = onTheirDays.stream()
                    .filter(run -> race.eventOn().equals(run.startTime().atZone(zone).toLocalDate()))
                    .toList();
            runs.put(race.id(), new RaceRun(sameDay, linkedFrom(race, sameDay, zone)));
        }
        return runs;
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
