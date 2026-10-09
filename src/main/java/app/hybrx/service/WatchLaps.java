package app.hybrx.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.ActivityLap;
import app.hybrx.dto.WatchCard;
import app.hybrx.dto.WorkoutBlockLogView;
import app.hybrx.dto.WorkoutBlockRepView;
import app.hybrx.dto.WorkoutSessionView;
import app.hybrx.event.ActivityChangedEvent;
import app.hybrx.event.ActivityImportedEvent;
import app.hybrx.event.ActivityLapsWritten;
import app.hybrx.model.Activity;
import app.hybrx.model.WorkoutBlockLog;
import app.hybrx.model.WorkoutSession;
import app.hybrx.repository.ActivityLapRepository;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.ActivitySourceRepository;
import app.hybrx.repository.WorkoutSessionRepository;

/**
 * <b>I giri dell'orologio riempiono le ripetute di una seduta a blocchi</b> (09/10, DA-FARE §37 L5; il mock «corsa finita
 * con i giri», approvato con gli altri: Luca, «Giri dell'orologio»). A fine seduta l'attivita' del {@code .FIT}, di Strava
 * o del telefono si unisce alla seduta ({@link DuplicateWorkoutMerge}, 2026-10-09 (15)), e i suoi giri scrivono i tempi
 * che l'atleta non aveva scritto, spuntando le ripetute; quelli scritti restano.
 *
 * <p><b>Quale giro e' quale ripetuta lo dice la distanza</b> (Luca: «Per distanza»), in ordine: un giro e' la ripetuta
 * quando la sua distanza e' quella del blocco, con il cinque per cento; su un blocco a tempo quando la sua durata e' quella
 * del blocco. Il giro dopo una ripetuta e' il suo recupero. Dove la scheda scrive un passo, il giro deve anche esserci
 * vicino ({@link #PACE_TOLERANCE}): e' quello che tiene i chilometri automatici del riscaldamento, corsi a sei minuti,
 * lontani dalle ripetute da mille a quattro e mezzo. Funziona con il tasto giro premuto a ogni cambio, e con gli
 * allenamenti strutturati dell'orologio, che lo premono da soli; non indovina, e un blocco che non trova i suoi giri
 * resta com'e'.
 *
 * <p><b>Quando</b>: ogni volta che l'allenamento arriva o cambia - l'orologio dopo «Termina», o «Termina» dopo l'orologio,
 * che si unisce alla sua riga - e quando i giri arrivano dopo l'allenamento (Strava, il telefono:
 * {@link ActivityLapsWritten}). Rifatto con gli stessi giri non cambia niente. Solo una seduta che c'e': Luca, «Solo
 * seduta esistente».
 */
@Service
public class WatchLaps {

    private static final Logger log = LoggerFactory.getLogger(WatchLaps.class);

    /** Quanto puo' scostarsi la distanza di un giro da quella del blocco: il cinque per cento. */
    static final double DISTANCE_TOLERANCE = 0.05;
    /** E la durata di un giro, su un blocco a tempo: il cinque per cento, e almeno cinque secondi. */
    static final double DURATION_TOLERANCE = 0.05;
    static final int DURATION_TOLERANCE_LEAST_S = 5;
    /** Quanto puo' scostarsi il passo di un giro dal bersaglio della scheda per essere la ripetuta: il quindici per cento. */
    static final double PACE_TOLERANCE = 0.15;
    /** «Nel passo»: al piu' cinque secondi al chilometro sopra il bersaglio. Provvisorio: la regola e' di Davide. */
    public static final int ON_PACE_SECONDS_PER_KM = 5;

    /** Un giro che riempie una ripetuta: gli indici del blocco e della ripetuta, il numero del giro, cosa scrive. */
    record Fill(int block, int rep, int lap, int timeS, Integer distanceM, Integer recoveryS) {
    }

    private final ActivitySourceRepository sources;
    private final ActivityLapRepository laps;
    private final WorkoutSessionRepository sessions;
    private final ActivityRepository activities;

    public WatchLaps(ActivitySourceRepository sources, ActivityLapRepository laps, WorkoutSessionRepository sessions,
            ActivityRepository activities) {
        this.sources = sources;
        this.laps = laps;
        this.sessions = sessions;
        this.activities = activities;
    }

    @EventListener
    public void onImported(ActivityImportedEvent event) {
        fill(event.userId(), event.activityId());
    }

    @EventListener
    public void onChanged(ActivityChangedEvent event) {
        fill(event.userId(), event.activityId());
    }

    @EventListener
    public void onLaps(ActivityLapsWritten event) {
        fill(event.userId(), event.activityId());
    }

    /**
     * I giri di questo allenamento nella seduta a blocchi che c'e' dietro, se c'e'.
     *
     * @return quante ripetute sono cambiate
     */
    @Transactional
    public int fill(UUID userId, UUID activityId) {
        Optional<UUID> sessionId = sources.sessionBehind(userId, activityId);
        if (sessionId.isEmpty()) {
            return 0;
        }
        WorkoutSession session = sessions.findByIdAndUserId(sessionId.get(), userId).orElse(null);
        if (session == null || !session.usesBlocks()) {
            return 0;
        }
        List<ActivityLap> all = laps.find(activityId, userId);
        if (all.isEmpty()) {
            return 0;
        }
        List<WorkoutBlockLog> blocks = session.getBlocks();
        List<WorkoutBlockLogView> views = blocks.stream()
                .map(block -> WorkoutSessionService.toView(block, session.getSport())).toList();
        int changed = 0;
        for (Fill fill : match(views, all)) {
            if (blocks.get(fill.block()).getReps().get(fill.rep()).fillFromLap(fill.lap(), fill.timeS(),
                    fill.distanceM(), fill.recoveryS())) {
                changed++;
            }
        }
        if (changed > 0) {
            log.info("Watch laps filled {} repeats of workout {} for user {}", changed, session.getId(), userId);
        }
        return changed;
    }

    /** Quali giri sono quali ripetute: in ordine, blocco per blocco (vedi la classe). Senza database, da provare. */
    static List<Fill> match(List<WorkoutBlockLogView> blocks, List<ActivityLap> laps) {
        List<Fill> fills = new ArrayList<>();
        int next = 0;
        for (int b = 0; b < blocks.size(); b++) {
            WorkoutBlockLogView block = blocks.get(b);
            if (block.distanceM() == null && block.durationS() == null) {
                continue;
            }
            List<WorkoutBlockRepView> reps = block.reps();
            for (int r = 0; r < reps.size(); r++) {
                int found = -1;
                for (int j = next; j < laps.size(); j++) {
                    if (fits(block, laps.get(j))) {
                        found = j;
                        break;
                    }
                }
                if (found < 0) {
                    break;
                }
                ActivityLap lap = laps.get(found);
                next = found + 1;
                Integer recovery = null;
                if (block.recoveryS() != null && r < reps.size() - 1 && next < laps.size()
                        && isRecovery(block, laps.get(next))) {
                    recovery = seconds(laps.get(next));
                    next++;
                }
                Integer distance = block.distanceM() == null && lap.distanceMeters() != null
                        ? (int) Math.round(lap.distanceMeters()) : null;
                fills.add(new Fill(b, r, lap.index(), seconds(lap), distance, recovery));
            }
        }
        return fills;
    }

    /** Se il giro e' una ripetuta di questo blocco: la misura, e il passo dove la scheda ne scrive uno. */
    static boolean fits(WorkoutBlockLogView block, ActivityLap lap) {
        if (block.distanceM() != null) {
            if (lap.distanceMeters() == null
                    || Math.abs(lap.distanceMeters() - block.distanceM()) > block.distanceM() * DISTANCE_TOLERANCE) {
                return false;
            }
        } else {
            double tolerance = Math.max(DURATION_TOLERANCE_LEAST_S, block.durationS() * DURATION_TOLERANCE);
            if (Math.abs(lap.elapsedSeconds() - block.durationS()) > tolerance) {
                return false;
            }
        }
        Integer target = block.targetPaceSeconds();
        if (target == null || lap.distanceMeters() == null || lap.distanceMeters() <= 0) {
            return true;
        }
        double pace = lap.elapsedSeconds() * block.paceMetres() / lap.distanceMeters();
        return Math.abs(pace - target) <= target * PACE_TOLERANCE;
    }

    /**
     * Il giro dopo una ripetuta e' il recupero quando non e' un'altra ripetuta, o quando dura quanto il recupero della
     * scheda: nel fartlek tratti e recuperi durano due minuti tutti e due, e li separa il passo.
     */
    private static boolean isRecovery(WorkoutBlockLogView block, ActivityLap lap) {
        double tolerance = Math.max(DURATION_TOLERANCE_LEAST_S, block.recoveryS() * DURATION_TOLERANCE);
        return !fits(block, lap) || Math.abs(lap.elapsedSeconds() - block.recoveryS()) <= tolerance;
    }

    private static int seconds(ActivityLap lap) {
        return (int) Math.round(lap.elapsedSeconds());
    }

    /**
     * La carta «Dall'orologio» di una seduta a blocchi: l'allenamento a cui si e' unita, da dove viene, quante ripetute i
     * giri hanno riempito e quante sono state nel passo. Vuota quando nessun orologio si e' unito alla seduta.
     */
    @Transactional(readOnly = true)
    public Optional<WatchCard> card(UUID userId, WorkoutSessionView workout) {
        if (!workout.usesBlocks() || !workout.isFinished()) {
            return Optional.empty();
        }
        Optional<UUID> activityId = sources.findActivityId(userId, Activity.SOURCE_IN_APP, workout.id().toString());
        if (activityId.isEmpty()) {
            return Optional.empty();
        }
        Optional<ActivitySourceRepository.StoredSource> watch = sources.findForActivity(userId, activityId.get())
                .stream().filter(seen -> measured(seen.activity().source())).findFirst();
        if (watch.isEmpty()) {
            return Optional.empty();
        }
        Activity activity = activities.findByIdAndUserId(activityId.get(), userId).orElse(null);
        if (activity == null) {
            return Optional.empty();
        }
        return Optional.of(WatchCard.of(watch.get().title(), watch.get().activity().source(),
                activity.getDistanceMeters(), workout.blocks(), ON_PACE_SECONDS_PER_KM));
    }

    private static boolean measured(String source) {
        return source != null && !Activity.SOURCE_IN_APP.equalsIgnoreCase(source)
                && !Activity.SOURCE_MANUAL.equalsIgnoreCase(source);
    }
}
