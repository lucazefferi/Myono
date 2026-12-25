package app.myono.service;



import app.myono.dto.NewActivity;
import app.myono.dto.RunningForm;
import app.myono.exception.NotFoundException;
import app.myono.event.ActivityChangedEvent;
import app.myono.event.ActivityRemovedEvent;
import app.myono.event.ActivitySportChanged;
import app.myono.model.Activity;
import app.myono.model.SportType;
import app.myono.repository.ActivityLapRepository;
import app.myono.repository.ActivityRepository;
import app.myono.repository.ActivitySourceRepository;
import app.myono.repository.ActivitySourceRepository.Observed;
import app.myono.repository.ActivitySourceRepository.StoredSource;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Collection;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


/**
 * Owns the {@code activities} table: everything that creates, reads or deletes a workout goes
 * through here (spec §4.3).
 *
 * <p>Other modules — the importer today, the AI coach tomorrow — call these methods instead of
 * reaching for the repository, so the tenant filter and the numeric conversions live in one place.
 */
@Service
public class ActivityService {

    private static final Logger log = LoggerFactory.getLogger(ActivityService.class);

    private final ActivityRepository activities;
    private final ActivitySourceRepository sources;
    private final IdGenerator idGenerator;
    private final DuplicateWorkoutMerge merge;
    private final ApplicationEventPublisher events;
    /**
     * Le sedute di palestra, per un motivo solo: cancellare la riga compagna di una seduta deve
     * cancellare anche la seduta. Il repository e non il servizio, che chiamerebbe di ritorno
     * questo attraverso {@code InAppWorkoutHistory} - un anello fra due servizi che Spring accetta
     * e che nessuno poi riesce piu' a leggere.
     */
    private final WorkoutSessionRepository sessions;
    private final TrainingLoadCalculator trainingLoad;
    /**
     * Per nome e non per riferimento: la FC massima del profilo serve solo a ricalcolare il carico
     * di un tempo effettivo, e il servizio degli utenti arriva, attraverso la home, a chi legge le
     * attività ({@code TheBeansHaveNoCycleTest}).
     */
    private final ObjectProvider<UserService> users;
    /** I lap, per un motivo solo: togliere una fonte toglie anche i lap che ha portato (V121). */
    private final ActivityLapRepository laps;

    public ActivityService(ActivityRepository activities, ActivitySourceRepository sources,
            IdGenerator idGenerator, DuplicateWorkoutMerge merge, ApplicationEventPublisher events,
            WorkoutSessionRepository sessions, TrainingLoadCalculator trainingLoad,
            ObjectProvider<UserService> users, ActivityLapRepository laps) {
        this.activities = activities;
        this.sources = sources;
        this.idGenerator = idGenerator;
        this.merge = merge;
        this.events = events;
        this.sessions = sessions;
        this.trainingLoad = trainingLoad;
        this.users = users;
        this.laps = laps;
    }

    /**
     * Persists a workout decoded from an uploaded file.
     *
     * @param userId the owner, always resolved server-side by the caller
     * @return the id of the new activity, which the caller needs to attach telemetry to it
     */
    @Transactional
    public UUID create(UUID userId, NewActivity source) {
        return createWithResult(userId, source, null).activityId();
    }

    /**
     * Stores a provider workout and reports whether it changed the canonical history.
     *
     * <p>The distinction is part of the idempotency boundary: callers must not repeat business
     * events when a lost HTTP response causes the same provider id to be submitted again.
     */
    @Transactional
    public WriteResult createWithResult(UUID userId, NewActivity source, String title) {
        return createWithResult(userId, source, title, true);
    }

    /** Used only after a provider lock and one batch idempotency lookup. */
    @Transactional
    public WriteResult createKnownNewWithResult(UUID userId, NewActivity source, String title) {
        return createWithResult(userId, source, title, false);
    }

    /**
     * Un file per un allenamento scelto (il «+» della sua riga, 13/10): si unisce a lui, non a quello che l'orario
     * sceglierebbe ({@link DuplicateWorkoutMerge#mergeOnto}). Se l'allenamento non c'e' piu', come {@link #createWithResult}.
     */
    @Transactional
    public WriteResult createOntoWithResult(UUID userId, NewActivity source, UUID activityId) {
        return createWithResult(userId, source, null, true, activityId);
    }

    private WriteResult createWithResult(UUID userId, NewActivity source, String title,
            boolean checkExisting) {
        return createWithResult(userId, source, title, checkExisting, null);
    }

    private WriteResult createWithResult(UUID userId, NewActivity source, String title,
            boolean checkExisting, UUID onto) {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(source, "source");
        // The source table is now the durable idempotency key. It also covers a provider folded
        // into a row whose canonical source belongs to somebody else.
        if (checkExisting) {
            var existing = sources.findActivityId(userId, source.source(), source.externalId());
            if (existing.isPresent()) {
                return new WriteResult(existing.get(), WriteDisposition.REPLAYED);
            }
        }
        // The same workout can reach us twice: finished in the application, then synced from a
        // provider that also recorded it. Merging here rather than filtering on every read is what
        // keeps the week's totals honest without touching fourteen queries - see DuplicateWorkoutMerge.
        DuplicateWorkoutMerge.Merged merged = onto != null ? merge.mergeOnto(userId, onto, source, title) : null;
        if (merged == null) {
            merged = merge.merge(userId, source, title);
        }
        if (merged != null && !merged.observed()) {
            // Una seconda app dello stesso telefono: nessuna osservazione sua (una per fonte per
            // allenamento, V89), e rimandata uguale a ogni sincronizzazione non e' una novita' da
            // annunciare - REPLAYED, come un id gia' visto.
            return new WriteResult(merged.activityId(),
                    merged.changed() ? WriteDisposition.MERGED : WriteDisposition.REPLAYED);
        }
        if (merged != null) {
            // DuplicateWorkoutMerge records the metrics as part of choosing the canonical row; this
            // idempotent refresh attaches the title, which generic FIT inputs do not carry.
            sources.record(userId, merged.activityId(), source, title);
            if (merged.sportChanged()) {
                // Una scheda eseguita ha dato il suo sport all'orologio arrivato prima: la seduta in programma che
                // l'allenamento chiude si rifa' con quello.
                events.publishEvent(new ActivitySportChanged(userId, merged.activityId()));
            }
            // The importer attaches telemetry to whatever id comes back, so it lands on the surviving
            // activity and the merged workout keeps its detail.
            return new WriteResult(merged.activityId(), WriteDisposition.MERGED);
        }

        Activity activity = new Activity(
                idGenerator.newId(), userId, source.startTime(), source.sportType());

        activity.setSource(source.source());
        activity.setExternalId(source.externalId());
        activity.setDurationSeconds(source.durationSeconds());
        activity.setMovingTimeSeconds(source.movingTimeSeconds());
        activity.setDistanceMeters(scale(source.distanceMeters(), 1));
        activity.setAvgHr(toShort(source.avgHeartRate()));
        activity.setMaxHr(toShort(source.maxHeartRate()));
        activity.setAvgPaceSecondsPerKm(scale(source.avgPaceSecondsPerKm(), 1));
        activity.setAvgPowerWatts(toShort(source.avgPowerWatts()));
        activity.setMaxPowerWatts(toShort(source.maxPowerWatts()));
        activity.setAvgCadence(toShort(source.avgCadence()));
        activity.setElevationGainMeters(scale(source.elevationGainMeters(), 1));
        activity.setCalories(source.calories());
        activity.setTrainingLoad(scale(source.trainingLoad(), 1));
        activity.setTitle(cleanTitle(title));

        // saveAndFlush, not save: the importer writes this activity's telemetry immediately
        // afterwards with plain JDBC, in the same transaction. JPA would normally defer the
        // INSERT until the transaction commits, so the telemetry rows would hit a foreign key
        // pointing at an activity the database cannot see yet.
        activities.saveAndFlush(activity);
        sources.record(userId, activity.getId(), source, title);
        log.debug("Stored activity {} for user {}", activity.getId(), userId);
        return new WriteResult(activity.getId(), WriteDisposition.CREATED);
    }

    /** Serializes import and erasure for one account/provider across application replicas. */
    @Transactional
    public void lockSource(UUID userId, String source) {
        sources.lockProvider(userId, source);
    }

    /** How many observations this athlete keeps from one provider. See the health import. */
    @Transactional(readOnly = true)
    public long countFromSource(UUID userId, String source) {
        return sources.countFrom(userId, source);
    }

    /**
     * La marca dell'app che ha registrato gli allenamenti di un invio del telefono, sulle loro osservazioni (05/12): la
     * targhetta «Garmin», «Myono+Garmin». Solo le marche riconosciute; vedi {@link ActivitySourceRepository#writeBrands}.
     */
    @Transactional
    public void writeBrands(UUID userId, String source, Map<String, String> brands) {
        sources.writeBrands(userId, source, brands);
    }

    /** What this provider already sent, by its own id; see {@link #fillGaps}. */
    @Transactional(readOnly = true)
    public Map<String, Observed> alreadyObserved(UUID userId, String source,
            Collection<String> externalIds) {
        return sources.findObserved(userId, source, externalIds);
    }

    /**
     * A workout a provider sends again, with values it did not have the first time: they fill the
     * gaps, on its own observation and on the workout, and nothing already known is rewritten.
     *
     * <p>The usual merge, the one {@link DuplicateWorkoutMerge} does when a second recording of the
     * same session arrives, applied to a second sending of the same recording. Asked for on 24/09:
     * <i>«quando ci sono o si ricevono dopo si fa il solito merge dei dati»</i>, <i>«anche da kit e
     * health»</i>. The phone reads its last thirty days every time, and a workout already on file was
     * skipped whole: the power and the cadence it could read only later - a permission granted
     * afterwards, a watch app writing them a few minutes after the session - never arrived.
     *
     * <p>Only the new values reach the workout, so the calories rule of the merge applies to a
     * figure that is new and to nothing else; and a value another source already gave the workout
     * stays, as it does in the merge. A workout sent again unchanged - nearly every sync - writes
     * nothing.
     *
     * @return whether anything was filled in, so the caller can announce the change
     */
    @Transactional
    public boolean fillGaps(UUID userId, Observed known, NewActivity again) {
        NewActivity gaps = known.activity().gapsFilledBy(again);
        if (!gaps.measuresAnything()) {
            return false;
        }
        sources.record(userId, known.activityId(), known.activity().with(gaps));
        activities.findByIdAndUserId(known.activityId(), userId).ifPresent(activity -> {
            DuplicateWorkoutMerge.enrich(activity, gaps);
            activities.save(activity);
        });
        log.debug("Filled the gaps of {} activity {} for user {}", again.source(), known.activityId(),
                userId);
        return true;
    }

    /**
     * What a write did to the history. {@code REPLAYED}: nothing new - an id already on file, or a
     * second app on the same phone sent again with nothing the workout lacks. No business event.
     */
    public enum WriteDisposition { CREATED, MERGED, REPLAYED }

    /** What {@link #setEffectiveTime} did: saved a time, went back to the provider's, or refused it. */
    public enum TimeCorrection { SAVED, CLEARED, OUT_OF_RANGE }

    /**
     * The effective time, for when even the moving time is wrong.
     *
     * <p>Davide, 25/09: <i>«Ho stoppato il timer nei riposi tra ripetute. Garmin legge effettivi 28
     * min ma app prende il tempo totale»</i> - and with the timer left running, or auto-pause off,
     * the moving time is wrong too, and only the athlete knows the right one. His decisions:
     * <ul>
     *   <li>it starts from the moving time, and writing that same time changes nothing - the pace
     *       stays identical, because nothing is stored ({@link TimeCorrection#CLEARED});</li>
     *   <li>it changes the pace and the training load, and nothing else: the calories stay what they
     *       were, measured by the watch or estimated at import;</li>
     *   <li>an empty value goes back to the provider's pace and load, from its own observation.</li>
     * </ul>
     *
     * <p>A column of its own ({@code effective_time_s}, V119), never a rewrite of the provider's
     * {@code moving_time_s}: the import updates the two times of its observation on every resend,
     * and the correction would vanish with the next one. Checked here: more than zero and no more
     * than the elapsed time; and found by id and athlete together, so somebody else's is not there.
     *
     * @param seconds the effective time, or null to go back to the provider's
     * @throws app.myono.exception.NotFoundException when no such activity exists for this athlete
     */
    @Transactional
    public TimeCorrection setEffectiveTime(UUID userId, UUID activityId, Integer seconds) {
        Activity activity = requireOwned(activityId, userId);
        Integer ceiling = activity.getDurationSeconds() != null
                ? activity.getDurationSeconds() : activity.getMovingTimeSeconds();
        if (seconds != null && (seconds <= 0 || ceiling == null || seconds > ceiling)) {
            return TimeCorrection.OUT_OF_RANGE;
        }
        if (seconds == null || seconds.equals(activity.getRecordedWorkSeconds())) {
            if (activity.getEffectiveTimeSeconds() != null) {
                activity.setEffectiveTimeSeconds(null);
                restoreTheProvidersPaceAndLoad(userId, activity);
                changed(userId, activity);
            }
            return TimeCorrection.CLEARED;
        }
        activity.setEffectiveTimeSeconds(seconds);
        applyTheEffectiveTime(userId, activity);
        changed(userId, activity);
        return TimeCorrection.SAVED;
    }

    /**
     * I numeri letti dallo screen di un orologio sopra a un allenamento scritto a mano (10/10), o sopra a quello che una
     * foto di prima aveva già portato.
     *
     * <p>Luca: <i>«inserirò a mano la corsa di oggi, poi carico lo screen dei dati: lui deve capire e associare i dati
     * alla seduta»</i>. La riga resta quella - il suo id, il suo nome, la seduta in programma che ha chiuso - e prende
     * tutti i numeri della foto, l'ora d'inizio compresa quando lo screen la mostra: è l'ora vera, e con quella un
     * orologio sincronizzato dopo la ritrova e la sostituisce ({@link DuplicateWorkoutMerge#outranks}). Quello che c'era
     * resta come osservazione scritta a mano, e torna se la foto si toglie. <b>Una lettura nuova della stessa corsa</b>
     * (10/10, Luca: <i>«non ha caricato tutti i dati che gli ho dato»</i>) prende il posto di quella di prima, numero per
     * numero, nella stessa osservazione: una sola per fonte per allenamento (V89), quindi chi chiama passa l'id di quella
     * ({@link #photoObservationOf}).
     *
     * @return false quando un dispositivo ci si è unito nel frattempo, e vince lui; o la riga non è più sua
     */
    @Transactional
    public boolean takeThePhoto(UUID userId, UUID activityId, NewActivity read) {
        Activity activity = requireOwned(activityId, userId);
        boolean again = Activity.SOURCE_PHOTO.equals(activity.getSource());
        if ((!again && !Activity.SOURCE_MANUAL.equals(activity.getSource())) || measuredBySomething(userId, activityId)) {
            return false;
        }
        sources.ensurePrimary(activity);
        if (again) {
            DuplicateWorkoutMerge.rereadFrom(activity, read);
        } else {
            DuplicateWorkoutMerge.enrich(activity, read);
        }
        if (read.startTime() != null) {
            activity.setStartTime(read.startTime());
        }
        activity.setSource(Activity.SOURCE_PHOTO);
        sources.record(userId, activityId, read);
        changed(userId, activity);
        return true;
    }

    /**
     * I numeri di una foto su una seduta fatta nell'app - dal vivo, a blocchi, con «Esegui» - che nessun dispositivo ha
     * misurato (04/12, Luca, con le ripetute registrate dal vivo e gli screen di Garmin della stessa corsa: <i>«se io carico
     * gli screen su un allenamento vuol dire che sono di quello, devono andare su quello»</i>). Come un orologio che si
     * unisce ({@link DuplicateWorkoutMerge#enrich}): distanza, tempo e passo del telefono lasciano il posto a quelli dello
     * screen, il resto riempie quello che manca, e la riga resta della seduta - la fonte, l'inizio, le serie spuntate.
     * Una seconda foto della stessa corsa prende il posto della prima ({@link DuplicateWorkoutMerge#rereadFrom}).
     *
     * @return false quando non è una seduta dell'app, o un dispositivo ci si è unito nel frattempo e vince lui
     */
    @Transactional
    public boolean photoOnTheAppSession(UUID userId, UUID activityId, NewActivity read) {
        Activity activity = requireOwned(activityId, userId);
        if (!Activity.SOURCE_IN_APP.equals(activity.getSource()) || measuredBySomething(userId, activityId)) {
            return false;
        }
        sources.ensurePrimary(activity);
        // Una seconda foto della stessa corsa vince sulla prima; sulla palestra no, perché il tempo è della scheda.
        if (photoObservationOf(userId, activityId) != null
                && !SportType.STRENGTH.id().equals(activity.getSportType())) {
            DuplicateWorkoutMerge.rereadFrom(activity, read);
        } else {
            DuplicateWorkoutMerge.enrich(activity, read);
        }
        sources.record(userId, activityId, read);
        changed(userId, activity);
        return true;
    }

    /**
     * I numeri di una foto su un allenamento che un dispositivo ha misurato (01/11, Luca: <i>«ho caricato screen ma non ha
     * voluto integrare i dati mancanti solo perché alcuni lo aveva già»</i>): solo quello che il dispositivo ha lasciato
     * vuoto - il battito, la cadenza, la potenza, il dislivello, la dinamica di corsa - e mai una sua cifra. La foto resta
     * fra le fonti, sotto al dispositivo ({@code DuplicateWorkoutMerge.enrich}: una foto non lo supera).
     *
     * @return false quando nessun dispositivo l'ha misurato: allora vale {@link #takeThePhoto}
     */
    @Transactional
    public boolean fillFromPhoto(UUID userId, UUID activityId, NewActivity read, RunningForm form) {
        Activity activity = requireOwned(activityId, userId);
        if (!measuredBySomething(userId, activityId)) {
            return false;
        }
        DuplicateWorkoutMerge.enrich(activity, read);
        if (form != null) {
            if (activity.getAvgVerticalOscillationMm() == null && form.verticalOscillationMm() != null) {
                activity.setAvgVerticalOscillationMm(form.verticalOscillationMm());
            }
            if (activity.getAvgVerticalRatio() == null && form.verticalRatioPercent() != null) {
                activity.setAvgVerticalRatio(form.verticalRatioPercent());
            }
            if (activity.getAvgGroundContactMs() == null && form.groundContactMs() != null) {
                activity.setAvgGroundContactMs(form.groundContactMs());
            }
        }
        sources.record(userId, activityId, read);
        changed(userId, activity);
        return true;
    }

    /** L'id dell'osservazione che una foto ha già portato a questo allenamento, o null: la lettura nuova la riscrive. */
    public String photoObservationOf(UUID userId, UUID activityId) {
        return sources.findForActivity(userId, activityId).stream()
                .map(StoredSource::activity)
                .filter(observed -> Activity.SOURCE_PHOTO.equals(observed.source()))
                .map(NewActivity::externalId)
                .findFirst()
                .orElse(null);
    }

    /**
     * Le fonti che non sono un dispositivo: scritto a mano, fatto nell'app, letto da una foto. Un elenco solo, che la SQL
     * dell'energia del giorno ripete in {@code ActivityQueryRepository.DEVICE_KCAL} (le query sono costanti):
     * {@code TheMeasuredRuleIsOneTest} tiene le due copie uguali. Fino al 27/11 la SQL contava anche la foto, e una seduta
     * unita a uno screen era «misurata» per la giornata e «stima» nella pagina (revisione indipendente del 27/11).
     */
    public static final List<String> NOT_A_DEVICE =
            List.of(Activity.SOURCE_MANUAL, Activity.SOURCE_IN_APP, Activity.SOURCE_PHOTO);

    /** Se la fonte è un dispositivo: un nullo non lo è ({@code List.of(...).contains(null)} solleva). */
    static boolean aDevice(String source) {
        return source != null && !NOT_A_DEVICE.contains(source);
    }

    /** Se un dispositivo ha già portato i suoi numeri a questo allenamento: un'osservazione che non è nostra. */
    public boolean measuredBySomething(UUID userId, UUID activityId) {
        return sources.findForActivity(userId, activityId).stream()
                .anyMatch(stored -> aDevice(stored.activity().source()));
    }

    /** Se un dispositivo ha portato a questo allenamento le sue calorie: uno senza calorie lascia la nostra stima. */
    public boolean caloriesBroughtBySomething(UUID userId, UUID activityId) {
        return sources.findForActivity(userId, activityId).stream()
                .anyMatch(stored -> aDevice(stored.activity().source()) && stored.activity().calories() != null);
    }

    /**
     * La dinamica di corsa di un allenamento (14/10): l'oscillazione, il rapporto verticale e il tempo di contatto. Ogni
     * misura che arriva prende il posto di quella di prima, e una che manca lascia quella che c'e'. L'ordine delle fonti
     * lo tengono i chiamanti: una foto scrive solo su un allenamento che nessun dispositivo ha misurato
     * ({@link #takeThePhoto}), e un .FIT che si unisce dopo vince sui suoi numeri.
     */
    @Transactional
    public void recordRunningForm(UUID userId, UUID activityId, RunningForm form) {
        if (form == null || form.isEmpty()) {
            return;
        }
        Activity activity = activities.findByIdAndUserId(activityId, userId).orElse(null);
        if (activity == null) {
            return;
        }
        if (form.verticalOscillationMm() != null) {
            activity.setAvgVerticalOscillationMm(form.verticalOscillationMm());
        }
        if (form.verticalRatioPercent() != null) {
            activity.setAvgVerticalRatio(form.verticalRatioPercent());
        }
        if (form.groundContactMs() != null) {
            activity.setAvgGroundContactMs(form.groundContactMs());
        }
        activities.save(activity);
    }

    private void changed(UUID userId, Activity activity) {
        // The grade described the old pace; the same reason the rebuild drops it.
        activity.setEffectiveness(null);
        activities.save(activity);
        events.publishEvent(new ActivityChangedEvent(userId, activity.getId()));
    }

    /**
     * Pace and load from the effective time. The pace is the time over the distance; the load is
     * {@link TrainingLoadCalculator#calculate} with the average heart rate on file and the same
     * maximum the importers use - the profile's, or the session's own peak when it went higher.
     * The calories are not touched: Davide's decision.
     */
    private void applyTheEffectiveTime(UUID userId, Activity activity) {
        int seconds = activity.getEffectiveTimeSeconds();
        if (activity.getDistanceMeters() != null && activity.getDistanceMeters().signum() > 0) {
            activity.setAvgPaceSecondsPerKm(BigDecimal.valueOf(seconds * 1000.0)
                    .divide(activity.getDistanceMeters(), 1, RoundingMode.HALF_UP));
        }
        Integer avgHr = activity.getAvgHr() == null ? null : activity.getAvgHr().intValue();
        Integer maxHr = users.getObject().getProfile(userId).effectiveMaxHr();
        if (maxHr == null || (activity.getMaxHr() != null && activity.getMaxHr() > maxHr)) {
            maxHr = activity.getMaxHr() == null ? null : activity.getMaxHr().intValue();
        }
        Double load = trainingLoad.calculate(seconds, avgHr, maxHr, null);
        if (load != null) {
            activity.setTrainingLoad(scale(load, 1));
        }
    }

    /**
     * Back to the provider's pace and load, from the observations on file - the same first-found rule
     * the rebuild uses. With none (a row older than the sources), computed again from its own time.
     */
    private void restoreTheProvidersPaceAndLoad(UUID userId, Activity activity) {
        List<StoredSource> observed = sources.findForActivity(userId, activity.getId());
        if (!observed.isEmpty()) {
            activity.setAvgPaceSecondsPerKm(scale(first(observed, NewActivity::avgPaceSecondsPerKm), 1));
            activity.setTrainingLoad(scale(first(observed, NewActivity::trainingLoad), 1));
            return;
        }
        Integer seconds = activity.getRecordedWorkSeconds();
        if (seconds != null && activity.getDistanceMeters() != null
                && activity.getDistanceMeters().signum() > 0) {
            activity.setAvgPaceSecondsPerKm(BigDecimal.valueOf(seconds * 1000.0)
                    .divide(activity.getDistanceMeters(), 1, RoundingMode.HALF_UP));
        }
    }

    public record WriteResult(UUID activityId, WriteDisposition disposition) {}

    /**
     * @throws NotFoundException when no such activity exists <em>or</em> it belongs to someone else
     *     — the caller cannot tell the two apart, which is the point (spec §7.6)
     */
    @Transactional(readOnly = true)
    public Activity requireOwned(UUID activityId, UUID userId) {
        return activities.findByIdAndUserId(activityId, userId)
                .orElseThrow(() -> new NotFoundException("No activity " + activityId + " for this user"));
    }

    /**
     * Lo sport di un allenamento dell'atleta, per chi deve solo nominarlo (il «+» di una riga, 13/10): un controller non
     * tocca l'entità.
     *
     * @throws NotFoundException come {@link #requireOwned}
     */
    @Transactional(readOnly = true)
    public String sportOf(UUID activityId, UUID userId) {
        return requireOwned(activityId, userId).getSportType();
    }

    /**
     * L'ultimo allenamento dell'atleta, per inizio: dove porta «Guarda com'è andata» sotto il messaggio dopo un allenamento
     * (01/12, {@code ActivityController.lastWorkout}).
     */
    @Transactional(readOnly = true)
    public java.util.Optional<UUID> lastWorkoutOf(UUID userId) {
        return activities.findFirstByUserIdOrderByStartTimeDescIdDesc(userId).map(Activity::getId);
    }

    /**
     * La seduta di palestra dietro a una riga di {@code activities}, se c'e' (24/10): il .FIT caricato dalla pagina della
     * seduta torna li', e non sulla pagina della riga compagna, che ha la durata e nient'altro.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<UUID> sessionBehind(UUID userId, UUID activityId) {
        return sources.sessionBehind(userId, activityId);
    }

    /**
     * Le calorie di un allenamento dell'atleta, per una pagina che le dice (15/11, la pagina «Cosa hai fatto» di una
     * registrazione dal vivo): il numero e se l'ha misurato un dispositivo - un orologio che si è unito - o è la stima
     * dell'app ({@link #caloriesMeasured}). Vuoto senza calorie, o con zero: «0 kcal» non si scrive.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<Spent> caloriesOf(UUID userId, UUID activityId) {
        return activities.findByIdAndUserId(activityId, userId)
                .filter(activity -> activity.getCalories() != null && activity.getCalories() > 0)
                .map(activity -> new Spent(activity.getCalories(), caloriesMeasured(userId, activity)));
    }

    /**
     * Se le calorie di un allenamento le ha misurate un dispositivo: la fonte della riga non è nostra, o un dispositivo
     * le ha portate ({@link #caloriesBroughtBySomething}; dal 27/11: un orologio unito senza calorie lascia la nostra stima, e
     * la pagina diceva «misurata»). La stessa regola della giornata ({@code ActivityQueryRepository.TrainedEnergy#isMeasured}). Solo la fonte non basta (revisione del 15/11): un orologio che si
     * unisce a una registrazione dal vivo lascia la riga {@code IN_APP}, con le calorie sue, e la pagina diceva «stima».
     * Una regola per «Cosa hai fatto» e per la pagina dell'allenamento ({@code ActivityQueryService.detail}).
     */
    public boolean caloriesMeasured(UUID userId, Activity activity) {
        if (activity.getCalories() == null) {
            return false;
        }
        boolean ours = Activity.SOURCE_MANUAL.equals(activity.getSource())
                || Activity.SOURCE_IN_APP.equals(activity.getSource());
        return !ours || caloriesBroughtBySomething(userId, activity.getId());
    }

    /**
     * Le calorie di un allenamento come le dice una pagina.
     *
     * @param measured se le ha misurate un dispositivo; altrimenti sono la stima dell'app, e la pagina dice «stima»
     */
    public record Spent(int kcal, boolean measured) implements java.io.Serializable {
    }

    /**
     * La riga di {@code activities} di una seduta di palestra fatta qui (24/10): la pagina della seduta carica su di lei
     * un file .FIT o gli screenshot dell'orologio. Vuota per una seduta non finita, o di un altro atleta.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<UUID> activityOfSession(UUID userId, UUID sessionId) {
        return sources.activityOf(userId, sessionId);
    }

    /**
     * Deletes a workout and, through the schema's cascade, its telemetry.
     *
     * <p>And announces it, so everything built on this history hears: the cached dashboard figures, and
     * any planned session this workout had ticked off. The controller used to clear the cache itself
     * afterwards, which worked here and worked nowhere else - the gym-session delete had no such line
     * and shipped a week that went on counting a workout the athlete had removed. Announcing it from
     * the one place that does the deleting is what makes that impossible rather than remembered.
     *
     * <p><b>E la seduta di palestra dietro, se c'è.</b> Un'ora di bilanciere eseguita qui dentro vive
     * in {@code workout_sessions}, ma il volume, il carico e il calendario leggono {@code activities}:
     * per questo la seduta ha una riga compagna, lo stesso allenamento in due tabelle di proposito.
     * Le due porte per cancellarlo non erano simmetriche - dallo storico si toglie la seduta e poi la
     * compagna, dalla home si toglieva solo la compagna, e la seduta restava nello storico: <i>«gli
     * allenamenti cancellati dalla home continuano a rimanere in storico»</i>. La seduta si trova con
     * {@link ActivitySourceRepository#sessionBehind}, prima di cancellare, perché la cascata porta via
     * anche l'osservazione che la nomina; e la si trova anche dentro l'allenamento dell'orologio in
     * cui è stata fusa (giro 3, C-1).
     *
     * @throws NotFoundException when the activity is missing or not the caller's
     */
    @Transactional
    public void delete(UUID activityId, UUID userId) {
        requireOwned(activityId, userId);
        // E se dietro c'e' una seduta di palestra, va via anche quella: vedi la nota qui sopra.
        sources.sessionBehind(userId, activityId).flatMap(id -> sessions.findByIdAndUserId(id, userId))
                .ifPresent(session -> {
                    sessions.delete(session);
                    log.info("Deleted the gym session {} behind activity {} for user {}",
                            session.getId(), activityId, userId);
                });
        activities.deleteByIdAndUserId(activityId, userId);
        events.publishEvent(new ActivityRemovedEvent(userId, activityId));
        log.info("Deleted activity {} for user {}", activityId, userId);
    }

    /** Every workout imported from a phone or a file, whatever brought it ({@link #deleteAllFromSource}, one source at a time). */
    @Transactional
    public void deleteAllImported(UUID userId) {
        sources.importedProviders(userId).forEach(source -> deleteAllFromSource(userId, source));
    }

    /** How many workouts one statement of {@link #deleteAllFromSource} deletes. */
    private static final int SWEEP_SLICE = 1_000;

    /**
     * Deletes every workout this athlete imported from one source, and their telemetry with them.
     *
     * <p>This exists for severing a provider connection. It is deliberately blunt and deliberately
     * loud in the log: it is the one operation in the application that destroys an athlete's
     * history without them naming a single workout, so whoever calls it must have asked first.
     *
     * <p>In one sweep. The workouts only this source saw - nearly all of them - are deleted and
     * announced a thousand at a time, one statement and one event each (for nearly every athlete, one
     * of each); only the few another provider also saw are rebuilt one by one. Rebuilding every one of them was five statements a workout: 5,004 and six seconds for a
     * thousand, in one transaction holding the provider's lock, on the gesture that has to be as easy
     * as giving consent (scan, giro 4, S-196; {@code WithdrawingConsentIsOneSweepIT}).
     *
     * @return how many workouts were removed
     */
    @Transactional
    public long deleteAllFromSource(UUID userId, String source) {
        sources.lockProvider(userId, source);
        // I lap che questa fonte ha portato, anche sugli allenamenti che restano perché un'altra
        // fonte li ha visti (V121). Una istruzione, qualunque sia la storia.
        laps.deleteFrom(userId, source);
        List<UUID> affected = sources.deleteProvider(userId, source);
        List<UUID> alone = sources.unobserved(userId, affected);
        // A slice at a time: each id is a bind parameter, a statement carries at most 65,535, and a
        // source's history has no ceiling (giro 6). A thousand is one slice for nearly everyone.
        for (int from = 0; from < alone.size(); from += SWEEP_SLICE) {
            List<UUID> slice = alone.subList(from, Math.min(from + SWEEP_SLICE, alone.size()));
            // Announced before the delete, in the same transaction: the session a workout closed is
            // found by planned_sessions.done_activity_id, which the delete sets to NULL.
            events.publishEvent(new ActivityRemovedEvent(userId, slice));
            activities.deleteOwned(userId, slice);
        }
        Set<UUID> deleted = Set.copyOf(alone);
        affected.stream().filter(activityId -> !deleted.contains(activityId))
                .forEach(activityId -> reconcileAfterSourceRemoval(userId, activityId));
        // Compatibility for a row created by an old/direct writer before V88 and never observed by
        // another provider. Normal operation records every new provider-backed row above. Announced
        // like the others (13/11): a session such a row closed stayed DONE with no workout behind it.
        List<UUID> legacyIds = activities.idsByUserIdAndSource(userId, source);
        if (!legacyIds.isEmpty()) {
            events.publishEvent(new ActivityRemovedEvent(userId, legacyIds));
        }
        long legacy = activities.deleteByUserIdAndSource(userId, source);
        long removed = affected.size() + legacy;
        log.info("Removed {} {} source observations for user {}", removed, source, userId);
        return removed;
    }

    /**
     * Deletes one imported workout, named the way its source names it.
     *
     * <p>For provider deletions: the notification carries the provider's id, not ours.
     *
     * @return whether anything was removed; false simply means we never had it
     */
    @Transactional
    public boolean deleteFromSource(UUID userId, String source, String externalId) {
        var affected = sources.deleteOne(userId, source, externalId);
        if (affected.isPresent()) {
            laps.deleteFrom(userId, affected.get(), source);
            reconcileAfterSourceRemoval(userId, affected.get());
            log.info("Removed {} observation {} for user {}", source, externalId, userId);
            return true;
        }
        // A row from before V88 has no observation in activity_sources: it can still be removed
        // by its own explicit source and id.
        var legacyActivity = activities.findByUserIdAndSourceAndExternalId(userId, source, externalId);
        if (legacyActivity.isEmpty()) {
            return false;
        }
        boolean legacy = activities.deleteByUserIdAndSourceAndExternalId(
                userId, source, externalId) > 0;
        if (legacy) {
            events.publishEvent(new ActivityRemovedEvent(userId, legacyActivity.get().getId()));
            log.info("Deleted legacy {} activity {} for user {}", source, externalId, userId);
        }
        return legacy;
    }

    /**
     * Moves one provider observation and the canonical projection only when that observation owns
     * its displayed identity. This prevents an in-app correction from overwriting the timestamp a
     * remaining watch provider supplied, while still making a later source removal deterministic.
     */
    @Transactional
    public boolean moveFromSource(UUID userId, String source, String externalId, Instant startTime) {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(startTime, "startTime");
        var activityId = sources.findActivityId(userId, source, externalId);
        if (activityId.isPresent()) {
            if (!sources.updateStartTime(userId, source, externalId, startTime)) {
                return false;
            }
            Activity activity = activities.findByIdAndUserId(activityId.get(), userId).orElse(null);
            if (activity != null && activity.getSource().equalsIgnoreCase(source)
                    && Objects.equals(activity.getExternalId(), externalId)) {
                activity.setStartTime(startTime);
                activities.save(activity);
                events.publishEvent(new ActivityChangedEvent(userId, activity.getId()));
            }
            return true;
        }

        // A direct writer may create a row between the V88 backfill and its migration to the common
        // contract. Bring it under the source lifecycle after applying the requested correction.
        var legacy = activities.findByUserIdAndSourceAndExternalId(userId, source, externalId);
        if (legacy.isEmpty()) {
            return false;
        }
        Activity activity = legacy.get();
        activity.setStartTime(startTime);
        activities.save(activity);
        sources.ensurePrimary(activity);
        events.publishEvent(new ActivityChangedEvent(userId, activity.getId()));
        return true;
    }

    /** Deletes an empty canonical row, or rebuilds it deterministically from remaining providers. */
    private void reconcileAfterSourceRemoval(UUID userId, UUID activityId) {
        Activity activity = activities.findByIdAndUserId(activityId, userId).orElse(null);
        if (activity == null) {
            return;
        }
        List<StoredSource> remaining = sources.findForActivity(userId, activityId);
        if (remaining.isEmpty()) {
            activities.deleteByIdAndUserId(activityId, userId);
            events.publishEvent(new ActivityRemovedEvent(userId, activityId));
            return;
        }

        String sportBefore = activity.getSportType();
        // Preserve the identity already exposed in links/UI while its observation remains. If it
        // was the one removed, the repository's quality/age ordering provides a stable successor.
        StoredSource identity = remaining.stream()
                .filter(row -> sameIdentity(activity, row.activity()))
                .findFirst().orElse(remaining.get(0));
        NewActivity named = identity.activity();
        activity.setSource(named.source());
        activity.setExternalId(named.externalId());
        activity.setStartTime(named.startTime());
        activity.setSportType(named.sportType());
        // Per cleanTitle, come ogni titolo di un'attivita': la sorgente lo tiene com'era scritto, e un
        // nome vuoto o di soli spazi (una fonte lo può mandare) diventava il titolo vuoto della pagina, che
        // ripiega sulla disciplina solo per un null (verifica del server del taglio 5, B2).
        activity.setTitle(cleanTitle(identity.title()));

        activity.setDurationSeconds(first(remaining, NewActivity::durationSeconds));
        activity.setMovingTimeSeconds(first(remaining, NewActivity::movingTimeSeconds));
        activity.setDistanceMeters(scale(first(remaining, NewActivity::distanceMeters), 1));
        activity.setAvgHr(toShort(first(remaining, NewActivity::avgHeartRate)));
        activity.setMaxHr(toShort(first(remaining, NewActivity::maxHeartRate)));
        activity.setAvgPaceSecondsPerKm(scale(first(remaining, NewActivity::avgPaceSecondsPerKm), 1));
        activity.setAvgPowerWatts(toShort(first(remaining, NewActivity::avgPowerWatts)));
        activity.setMaxPowerWatts(toShort(first(remaining, NewActivity::maxPowerWatts)));
        activity.setAvgCadence(toShort(first(remaining, NewActivity::avgCadence)));
        activity.setElevationGainMeters(scale(first(remaining, NewActivity::elevationGainMeters), 1));
        activity.setCalories(first(remaining, NewActivity::calories));
        activity.setTrainingLoad(scale(first(remaining, NewActivity::trainingLoad), 1));
        // La più lunga conta, come nella fusione (DuplicateWorkoutMerge.theLongestCounts): il riscaldamento e la corsa uniti
        // dall'ora restano la corsa anche quando la fonte tolta era un'altra.
        DuplicateWorkoutMerge.theLongestCounts(remaining.stream().map(StoredSource::activity).toList())
                .ifPresent(longest -> DuplicateWorkoutMerge.rereadFrom(activity, longest));
        // Una scheda eseguita che resta decide lo sport, il nome e i numeri che decide quando si unisce: la stessa regola,
        // o togliere una fonte da un Hyrox gli ridava lo sport del telefono.
        remaining.stream().filter(row -> DuplicateWorkoutMerge.fromTheApp(row.activity().source())).findFirst()
                .ifPresent(scheda -> {
                    SportType discipline = SportType.normalize(scheda.activity().sportType());
                    boolean measured = remaining.stream().filter(row -> row != scheda).anyMatch(row ->
                            discipline.takesTheDistanceOf(SportType.normalize(row.activity().sportType())));
                    DuplicateWorkoutMerge.schedaDecides(activity, scheda.activity(), measured);
                    String name = cleanTitle(scheda.title());
                    if (name != null) {
                        activity.setTitle(name);
                    }
                });
        // The athlete's effective time is theirs, not a source's: the pace and load it gave win
        // over the ones just rebuilt from the observations.
        if (activity.getEffectiveTimeSeconds() != null) {
            applyTheEffectiveTime(userId, activity);
        }
        // The grade described the old metric set. Keeping it after those inputs changed would make
        // the coach display a historical judgement as if it had evaluated the rebuilt workout.
        activity.setEffectiveness(null);
        activities.save(activity);
        events.publishEvent(new ActivityChangedEvent(userId, activityId));
        if (!Objects.equals(sportBefore, activity.getSportType())) {
            events.publishEvent(new ActivitySportChanged(userId, activityId));
        }
    }

    private static boolean sameIdentity(Activity activity, NewActivity source) {
        return activity.getSource().equalsIgnoreCase(source.source())
                && Objects.equals(activity.getExternalId(), source.externalId());
    }

    private static <T> T first(List<StoredSource> rows, Function<NewActivity, T> value) {
        return rows.stream().map(StoredSource::activity).map(value)
                .filter(Objects::nonNull).findFirst().orElse(null);
    }

    /**
     * Loose provider numbers into the columns' own types.
     *
     * <p>Package-private and static because there are two writers now: this one, and
     * {@link DuplicateWorkoutMerge} when a second recording of the same workout is folded into a row
     * already on file. A second copy of the rounding would be two definitions of what a stored
     * distance is, and they would agree until the day one of them was tuned.
     */
    static BigDecimal scale(Double value, int decimals) {
        return value == null ? null : BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP);
    }

    /** Guards against a value too large for the column, which would fail the insert. */
    static Short toShort(Integer value) {
        if (value == null) {
            return null;
        }
        // Devices occasionally emit implausible spikes; clamping keeps a glitch from failing the
        // whole import over a single bad reading.
        int clamped = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, value));
        return (short) clamped;
    }

    /**
     * Il titolo di un'attivita', da qualunque strada arrivi - un import, la sorgente che resta dopo
     * averne tolta una, la scheda che si unisce all'orologio ({@link DuplicateWorkoutMerge}): senza
     * caratteri di controllo, al massimo 120, e null se non dice niente.
     */
    static String cleanTitle(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String clean = value.replaceAll("\\p{Cntrl}", " ").strip();
        return clean.length() <= 120 ? clean : clean.substring(0, 120);
    }
}
