package app.myono.service;

import app.myono.dto.ActivityLap;
import app.myono.dto.AthleteProfile;
import app.myono.dto.Cadence;
import app.myono.dto.HealthWorkoutUpload;
import app.myono.dto.HealthWorkoutWindow;
import app.myono.dto.NewActivity;
import app.myono.event.ActivityChangedEvent;
import app.myono.repository.ActivityLapRepository;
import app.myono.repository.HealthConsentRepository;
import app.myono.event.ActivityImportedEvent;
import app.myono.service.ActivityService.WriteDisposition;
import app.myono.model.SportType;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Maps Apple/Google summaries onto the same provider-neutral contract used by FIT files. */
@Service
public class HealthWorkoutService {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(HealthWorkoutService.class);

    /**
     * Most summaries one athlete may keep from one phone provider.
     *
     * <p>Five thousand is about seven years of training twice a day: no athlete reaches it and no
     * honest client can, because the read window is thirty days. It exists for the one that is not
     * the app - the request limits bound a burst and say nothing about a history, and rows here are
     * rows on the history page, in the dashboard's queries and in the coach's prompt.
     */
    static final long MAX_STORED_PER_PROVIDER = 5000;

    /**
     * Giri scritti al più, per atleta e telefono, negli ultimi {@link #LAPS_WINDOW} (14/11): contati dal database,
     * oltre arrivano gli allenamenti senza i loro giri. Prima il tetto era solo per allenamento -
     * {@value #MAX_STORED_PER_PROVIDER} allenamenti per {@code ActivityLap.MOST_LAPS} giri, due milioni e mezzo di righe
     * da un telefono solo - e un client che non è l'app riempiva il volume del database (500 MB, S-008) con i giri.
     *
     * <p>Trentamila sull'uso vero: un nuotatore con l'Apple Watch segna circa ottanta vasche a nuotata, cioè 29.000
     * in un anno di quattro nuotate a settimana, e qui ce ne stanno trentamila in un mese; un maratoneta in giri
     * automatici ne fa 43. Nessuno ci arriva, e un client impazzito si ferma a qualche megabyte al mese. Un allenamento
     * oltre il tetto arriva lo stesso, con i totali: i giri sono il dettaglio, e il dettaglio è la parte che si lascia.
     */
    static final int MOST_LAPS_PER_MONTH = 30_000;

    /** La finestra del tetto dei giri. */
    static final Duration LAPS_WINDOW = Duration.ofDays(30);

    /** Refusal an athlete can act on, rather than a validation failure that says "invalid data". */
    public static class TooManyStored extends RuntimeException {
        TooManyStored() {
            super("Stored native workouts per provider exceeded");
        }
    }

    private final ActivityService activities;
    private final TrainingLoadCalculator trainingLoad;
    private final UserService users;
    private final ApplicationEventPublisher events;
    private final HealthConsentRepository consents;
    private final ActivityLapRepository laps;

    public HealthWorkoutService(ActivityService activities, TrainingLoadCalculator trainingLoad,
            UserService users, ApplicationEventPublisher events, HealthConsentRepository consents,
            ActivityLapRepository laps) {
        this.activities = activities;
        this.trainingLoad = trainingLoad;
        this.users = users;
        this.events = events;
        this.consents = consents;
        this.laps = laps;
    }

    @Transactional
    public Saved save(UUID userId, HealthWorkoutUpload upload, HealthWorkoutWindow window) {
        var seen = new HashSet<String>();
        for (var workout : upload.workouts()) {
            validate(workout, window, seen);
        }
        // Spenti dalla pagina «I tuoi consensi» (23/10): niente si scrive, come per i passi.
        if (consents.isOff(userId, app.myono.model.PhoneRead.WORKOUTS)) {
            log.info("Phone workouts for user {} from {}: {} received, none written (the reading is off)", userId,
                    upload.provider(), upload.workouts().size());
            return new Saved(0, Map.of());
        }
        // See HealthStepsService: the consent is the gate, taken before the provider's lock (D6). An
        // erasure takes only the consent, first, and waits there for this upload to finish: it never holds
        // anything this upload needs next, so the two cannot wait on each other.
        if (!consents.readUnderConsent(userId, HealthConsentRepository.WORKOUTS,
                java.time.Instant.now())) {
            throw new NoHealthConsent();
        }
        activities.lockSource(userId, upload.provider());
        if (activities.countFromSource(userId, upload.provider()) + upload.workouts().size()
                > MAX_STORED_PER_PROVIDER) {
            throw new TooManyStored();
        }
        var known = activities.alreadyObserved(userId, upload.provider(), seen);
        AthleteProfile profile = users.getProfile(userId);
        Map<UUID, List<ActivityLap>> lapsByWorkout = new LinkedHashMap<>();
        var outcome = new java.util.EnumMap<WriteDisposition, Integer>(WriteDisposition.class);
        Map<String, Landed> landedOn = new LinkedHashMap<>();
        for (var workout : upload.workouts()) {
            NewActivity normalized = normalize(upload.provider(), workout, profile);
            var before = known.get(workout.externalId());
            if (before != null) {
                outcome.merge(WriteDisposition.REPLAYED, 1, Integer::sum);
                landedOn.put(workout.externalId(), new Landed(before.activityId(), workout.startTime()));
                // Gia' arrivato: il telefono rilegge sempre gli ultimi trenta giorni. Quello che porta
                // di nuovo - la potenza letta con un permesso dato dopo - riempie i buchi, e il resto
                // non si tocca (ActivityService.fillGaps).
                if (activities.fillGaps(userId, before, normalized)) {
                    events.publishEvent(new ActivityChangedEvent(userId, before.activityId()));
                }
                lapsOf(workout).ifPresent(laps -> lapsByWorkout.putIfAbsent(before.activityId(), laps));
                continue;
            }
            var written = activities.createKnownNewWithResult(userId, normalized, workout.title());
            outcome.merge(written.disposition(), 1, Integer::sum);
            landedOn.put(workout.externalId(), new Landed(written.activityId(), workout.startTime()));
            if (written.disposition() == WriteDisposition.CREATED) {
                events.publishEvent(new ActivityImportedEvent(userId, written.activityId()));
            } else if (written.disposition() == WriteDisposition.MERGED) {
                events.publishEvent(new ActivityChangedEvent(userId, written.activityId()));
            }
            // Anche per una seconda app dello stesso telefono, riunita all'allenamento: se lui non ne
            // ha, i suoi lap sono quelli che ci sono (vince la prima fonte, e nel lotto la prima app).
            lapsOf(workout).ifPresent(laps -> lapsByWorkout.putIfAbsent(written.activityId(), laps));
        }
        writeLaps(userId, upload.provider(), lapsByWorkout);
        // La marca di ogni allenamento (05/12), dopo le righe: anche di quelli gia' arrivati, che un'app installata prima
        // aveva mandato senza. Un'osservazione che non c'e' (una seconda app dello stesso telefono) resta senza.
        Map<String, String> brands = new LinkedHashMap<>();
        for (var workout : upload.workouts()) {
            if (workout.brand() != null) {
                brands.put(workout.externalId(), workout.brand());
            }
        }
        activities.writeBrands(userId, upload.provider(), brands);
        log.info("Phone workouts for user {} from {}: {} received, {} new, {} merged, {} already here; the newest ended {}",
                userId, upload.provider(), upload.workouts().size(), outcome.getOrDefault(WriteDisposition.CREATED, 0),
                outcome.getOrDefault(WriteDisposition.MERGED, 0), outcome.getOrDefault(WriteDisposition.REPLAYED, 0),
                newestEnd(upload.workouts(), java.time.Instant.now()));
        return new Saved(upload.workouts().size(), landedOn);
    }

    /**
     * What an upload did: how many workouts came, and the workout each one landed on, by the phone's id (13/12). A second
     * app of the same phone folded into a workout keeps no observation of its own, so only this says where it went: without
     * it the series of a Garmin run merged into a Myono run was never asked for.
     */
    public record Saved(int received, Map<String, Landed> landedOn) {
        public Saved {
            landedOn = landedOn == null ? null : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(landedOn));
        }
    }

    /** The workout a phone workout landed on, and the phone workout's own start: the series' seconds count from it. */
    public record Landed(UUID activityId, java.time.Instant startTime) implements java.io.Serializable {
    }

    /**
     * Quanto fa e' finito l'allenamento piu' recente di un invio, in minuti, per la riga del log (30/11).
     *
     * <p>Davide ha finito una corsa col Garmin, Strava e Salute la vedevano, e la Home no: il telefono aveva mandato gli
     * allenamenti tre volte, il server rispondeva «OK», e niente diceva se la corsa era fra quelli mandati. La riga del log
     * dice quanti ne sono arrivati, quanti erano nuovi, uniti o gia' qui, e quanto e' recente l'ultimo: se l'ultimo e' di
     * giorni fa, il telefono non l'ha consegnato; se e' di minuti fa ed e' «gia' qui» o «unito», l'ha preso il server.
     * Un'eta' e non un orario, e nessuno sport: abbastanza per capire, niente di piu' di quello che serve (src/main/java/CLAUDE.md).
     */
    static String newestEnd(List<HealthWorkoutUpload.Workout> workouts, java.time.Instant now) {
        return workouts.stream()
                .map(HealthWorkoutUpload.Workout::endTime)
                .max(java.util.Comparator.naturalOrder())
                .map(end -> Duration.between(end, now).toMinutes() + " min ago")
                .orElse("never");
    }

    /**
     * I lap che il telefono ha mandato, sugli allenamenti che non ne hanno ancora.
     *
     * <p>Luca, 25/09: <i>«I lap servono assolutamente anche con healthkit e connect»</i>. Vince la
     * prima fonte, come per il {@code .FIT}; e il telefono rilegge trenta giorni a ogni
     * sincronizzazione, quindi chi li ha già si trova con una query sola per tutto il lotto, e non si
     * prende un lucchetto per ognuno. Nessun totale della settimana li conta; l'evento dei giri lo ascolta solo chi riempie
     * una seduta a blocchi unita all'allenamento ({@code WatchLaps}, 09/10).
     */
    private void writeLaps(UUID userId, String provider, Map<UUID, List<ActivityLap>> lapsByWorkout) {
        if (lapsByWorkout.isEmpty()) {
            return;
        }
        Set<UUID> already = laps.withLaps(userId, lapsByWorkout.keySet());
        // Il tetto del mese (14/11), contato dal database sotto il lucchetto del telefono (lockSource, sopra): due lotti
        // dello stesso telefono non leggono lo stesso conto. Un allenamento i cui giri non ci stanno arriva senza.
        long room = MOST_LAPS_PER_MONTH
                - laps.writtenSince(userId, provider, java.time.Instant.now().minus(LAPS_WINDOW));
        for (Map.Entry<UUID, List<ActivityLap>> workout : lapsByWorkout.entrySet()) {
            UUID activityId = workout.getKey();
            if (already.contains(activityId)) {
                continue;
            }
            if (workout.getValue().size() > room) {
                log.info("Laps of workout {} for user {} not written: {} laps a month from {} reached", activityId,
                        userId, MOST_LAPS_PER_MONTH, provider);
                continue;
            }
            int written = laps.writeIfNone(userId, activityId, provider, workout.getValue());
            room -= written;
            if (written > 0) {
                // Una seduta a blocchi unita a questo allenamento aspetta i suoi giri (WatchLaps, 09/10).
                events.publishEvent(new app.myono.event.ActivityLapsWritten(userId, activityId));
            }
        }
    }

    private static Optional<List<ActivityLap>> lapsOf(HealthWorkoutUpload.Workout workout) {
        if (workout.laps() == null || workout.laps().isEmpty()) {
            return Optional.empty();
        }
        List<ActivityLap> laps = new ArrayList<>();
        for (var lap : workout.laps()) {
            // La validazione del corpo li esclude già; il tempo è un double, e un null qui sarebbe un 500.
            if (lap != null && lap.elapsedSeconds() != null) {
                laps.add(new ActivityLap(laps.size() + 1, lap.elapsedSeconds(), lap.distanceMeters()));
            }
        }
        return Optional.of(laps);
    }

    /**
     * Ogni osservazione arrivata da un telefono, di qualunque dei due provider.
     *
     * <p>Per provider non si poteva piu' chiedere: il comando e' uno solo, e il provider lo sa il
     * ponte nativo - cioe' proprio quello che da un browser non c'e'. Chi apriva la pagina dal sito
     * non aveva modo di cancellare niente, che e' il contrario di *"ritirare il consenso dev'essere
     * facile quanto darlo"*. Nominarli tutti e due e' anche la risposta giusta a chi cambia
     * telefono: le importazioni non sono la stessa cosa del telefono da cui sono venute.
     *
     * <p>Il consenso lo ritira {@link PhoneImports#eraseAll}, per primo e per tutti e tre gli ambiti, nella
     * stessa transazione.
     */
    @Transactional
    public void deleteAll(UUID userId) {
        activities.deleteAllFromSource(userId, "HEALTHKIT");
        activities.deleteAllFromSource(userId, "HEALTH_CONNECT");
    }

    private void validate(HealthWorkoutUpload.Workout workout, HealthWorkoutWindow window,
            HashSet<String> seen) {
        // Cominciato e finito dentro la finestra: *"devo prendere tutti gli allenamenti passati,
        // ovviamente finiti. Quelli in corso verranno presi dopo"*.
        //
        // Quindi la fine dev'essere passata, e non e' una restrizione da togliere: un allenamento
        // ancora in corso importato adesso entrerebbe con durata e distanza di meta' lavoro, e
        // quella meta' andrebbe poi corretta. Arriva alla sincronizzazione successiva, intero. Il
        // limite superiore sull'inizio e' esplicito perche' la regola si legga per intero qui,
        // invece di dipendere dal fatto che una fine passata implica un inizio passato.
        if (!seen.add(workout.externalId())
                || workout.startTime().isBefore(window.start())
                || workout.startTime().isAfter(window.end())
                || workout.endTime().isAfter(window.end())
                || !workout.endTime().isAfter(workout.startTime())) {
            throw new IllegalArgumentException("Invalid health workout window");
        }
        long elapsed = Duration.between(workout.startTime(), workout.endTime()).toSeconds();
        if (elapsed < 1 || elapsed > 604800
                || workout.movingTimeSeconds() != null && workout.movingTimeSeconds() > elapsed
                || workout.averageHeartRate() != null && workout.maxHeartRate() != null
                        && workout.averageHeartRate() > workout.maxHeartRate()
                || workout.averagePowerWatts() != null && workout.maxPowerWatts() != null
                        && workout.averagePowerWatts() > workout.maxPowerWatts()
                || lapSeconds(workout) > elapsed + 1) {
            throw new IllegalArgumentException("Contradictory health workout metrics");
        }
    }

    /**
     * Quanto durano i lap, tutti insieme: non più dell'allenamento, con un secondo per gli
     * arrotondamenti. La pagina toglie i lap che non tornano prima di mandarli ({@code health-sync.js}).
     */
    private static double lapSeconds(HealthWorkoutUpload.Workout workout) {
        return workout.laps() == null ? 0 : workout.laps().stream()
                .filter(lap -> lap != null && lap.elapsedSeconds() != null)
                .mapToDouble(HealthWorkoutUpload.Lap::elapsedSeconds).sum();
    }

    private NewActivity normalize(String provider, HealthWorkoutUpload.Workout workout,
            AthleteProfile profile) {
        SportType sport = SportType.normalize(workout.sportType());
        int elapsed = Math.toIntExact(
                Duration.between(workout.startTime(), workout.endTime()).toSeconds());
        int durationForPace = workout.movingTimeSeconds() == null
                ? elapsed : workout.movingTimeSeconds();
        Double pace = workout.distanceMeters() == null ? null
                : durationForPace / (workout.distanceMeters() / 1000d);
        // Il telefono conta i passi di tutti e due i piedi; la colonna, come i file, per gamba.
        Double perLeg = Cadence.asStored(sport, workout.averageCadenceSpm());
        Integer cadence = perLeg == null ? null : (int) Math.round(perLeg);
        Integer maxHr = profile.effectiveMaxHr();
        if (maxHr == null || workout.maxHeartRate() != null && workout.maxHeartRate() > maxHr) {
            maxHr = workout.maxHeartRate();
        }
        int loadDuration = workout.movingTimeSeconds() == null
                ? elapsed : workout.movingTimeSeconds();
        Double load = trainingLoad.calculate(
                loadDuration, workout.averageHeartRate(), maxHr, null);
        // Le calorie sono gia' totali, attive piu' riposo, e si salvano come arrivano (27/11). Fino al 20/10 i telefoni
        // mandavano le attive e qui si aggiungeva il riposo dei minuti (scan S-070); dal 20/10 il plugin manda il totale
        // (su iPhone le statistiche dell'allenamento, attive piu' riposo; su Android TotalCaloriesBurnedRecord), e il
        // riposo si contava due volte. Davide, 27/11, la palestra del Garmin: «415 calorie totali» in Garmin, «539 kcal,
        // di cui 415 attive» in Myono. Dove il telefono ha solo le attive (un'app che il riposo non lo scrive, come Garmin
        // Connect in Salute) la cifra resta quella, un po' bassa come dice il plugin - e per Garmin e' il suo totale.
        return new NewActivity(workout.startTime(), sport.id(), elapsed,
                workout.movingTimeSeconds(), workout.distanceMeters(), workout.averageHeartRate(),
                workout.maxHeartRate(), pace, workout.averagePowerWatts(), workout.maxPowerWatts(),
                cadence, workout.elevationGainMeters(), workout.calories(), load,
                workout.externalId(), provider);
    }
}
