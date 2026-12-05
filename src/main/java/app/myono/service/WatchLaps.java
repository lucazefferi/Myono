package app.myono.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.ActivityLap;
import app.myono.dto.WatchCard;
import app.myono.dto.WorkoutBlockLogView;
import app.myono.dto.WorkoutBlockRepView;
import app.myono.dto.WorkoutSessionView;
import app.myono.event.ActivityChangedEvent;
import app.myono.event.ActivityImportedEvent;
import app.myono.event.ActivityLapsWritten;
import app.myono.model.Activity;
import app.myono.model.TrainingPlanBlock;
import app.myono.model.WorkoutBlockLog;
import app.myono.model.WorkoutSession;
import app.myono.repository.ActivityLapRepository;
import app.myono.repository.ActivityRepository;
import app.myono.repository.ActivitySourceRepository;
import app.myono.repository.WorkoutSessionRepository;

/**
 * <b>I giri dell'orologio riempiono le ripetute di una seduta a blocchi</b> (09/10, DA-FARE §37 L5; il mock «corsa finita
 * con i giri», approvato con gli altri: Luca, «Giri dell'orologio»). A fine seduta l'attivita' del {@code .FIT}
 * o del telefono si unisce alla seduta ({@link DuplicateWorkoutMerge}, 2026-10-09 (15)), e i suoi giri scrivono i tempi
 * che l'atleta non aveva scritto, spuntando le ripetute; quelli scritti restano.
 *
 * <p><b>Quale giro e' quale ripetuta lo dice la distanza</b> (Luca: «Per distanza»), in ordine: un giro e' la ripetuta
 * quando la sua distanza e' quella della sua serie (V157), con il cinque per cento; su un blocco a tempo quando la sua
 * durata e' quella della serie. Il giro dopo una ripetuta e' il suo recupero. Dove la scheda scrive un passo, il giro deve anche esserci
 * vicino ({@link #PACE_TOLERANCE}): e' quello che tiene i chilometri automatici del riscaldamento, corsi a sei minuti,
 * lontani dalle ripetute da mille a quattro e mezzo. Funziona con il tasto giro premuto a ogni cambio, e con gli
 * allenamenti strutturati dell'orologio, che lo premono da soli; non indovina, e un blocco che non trova i suoi giri
 * resta com'e'.
 *
 * <p><b>Quando</b>: ogni volta che l'allenamento arriva o cambia - l'orologio dopo «Termina», o «Termina» dopo l'orologio,
 * che si unisce alla sua riga - e quando i giri arrivano dopo l'allenamento (il telefono:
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

    /**
     * Quali giri sono quali ripetute: in ordine, blocco per blocco (vedi la classe), ogni ripetuta con il piano della sua
     * serie (V157): una serie da 2000 dopo tre da 1000 prende il giro da due chilometri. Senza database, da provare.
     *
     * <p><b>Una stazione Hyrox non prende un giro</b> (10/10). Da quando una scheda Hyrox si unisce all'orologio, lo SkiErg
     * da 1000 metri cercava un giro da un chilometro e trovava quello della corsa dopo: un tempo sbagliato sulla stazione,
     * la ripetuta spuntata, e la corsa senza il suo giro. Sulla stazione l'orologio non misura i metri dell'attrezzo.
     */
    static List<Fill> match(List<WorkoutBlockLogView> blocks, List<ActivityLap> laps) {
        List<Fill> fills = new ArrayList<>();
        int next = 0;
        for (int b = 0; b < blocks.size(); b++) {
            WorkoutBlockLogView block = blocks.get(b);
            // E così un blocco che nomina un esercizio (V251): i 500 metri al vogatore di un WOD non sono un giro.
            if (block.station() != null || block.catalogId() != null) {
                continue;
            }
            List<WorkoutBlockRepView> reps = block.reps();
            for (int r = 0; r < reps.size(); r++) {
                TrainingPlanBlock.SetPlan plan = block.planOf(reps.get(r));
                if (plan == null || (plan.distanceM() == null && plan.durationS() == null)) {
                    continue;
                }
                int found = -1;
                for (int j = next; j < laps.size(); j++) {
                    if (fits(block, reps.get(r), laps.get(j))) {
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
                if (plan.recovers() && next < laps.size() && isRecovery(block, reps.get(r), laps.get(next))) {
                    recovery = seconds(laps.get(next));
                    next++;
                }
                Integer distance = plan.distanceM() == null && lap.distanceMeters() != null
                        ? (int) Math.round(lap.distanceMeters()) : null;
                fills.add(new Fill(b, r, lap.index(), seconds(lap), distance, recovery));
            }
        }
        return fills;
    }

    /** Se il giro e' questa ripetuta: la misura della sua serie, e il passo dove la serie ne scrive uno. */
    static boolean fits(WorkoutBlockLogView block, WorkoutBlockRepView rep, ActivityLap lap) {
        TrainingPlanBlock.SetPlan plan = block.planOf(rep);
        if (plan == null) {
            return false;
        }
        if (plan.distanceM() != null) {
            if (lap.distanceMeters() == null
                    || Math.abs(lap.distanceMeters() - plan.distanceM()) > plan.distanceM() * DISTANCE_TOLERANCE) {
                return false;
            }
        } else if (plan.durationS() != null) {
            double tolerance = Math.max(DURATION_TOLERANCE_LEAST_S, plan.durationS() * DURATION_TOLERANCE);
            if (Math.abs(lap.elapsedSeconds() - plan.durationS()) > tolerance) {
                return false;
            }
        } else {
            return false;
        }
        Integer target = block.targetPaceSeconds(rep);
        if (target == null || lap.distanceMeters() == null || lap.distanceMeters() <= 0) {
            return true;
        }
        double pace = lap.elapsedSeconds() * block.paceMetres() / lap.distanceMeters();
        return Math.abs(pace - target) <= target * PACE_TOLERANCE;
    }

    /**
     * Il giro dopo una ripetuta e' il recupero quando non e' un'altra ripetuta, o quando dura quanto il recupero della
     * serie: nel fartlek tratti e recuperi durano due minuti tutti e due, e li separa il passo. Un recupero a distanza
     * (V179) si confronta con i metri del giro.
     */
    private static boolean isRecovery(WorkoutBlockLogView block, WorkoutBlockRepView rep, ActivityLap lap) {
        TrainingPlanBlock.SetPlan plan = block.planOf(rep);
        if (!fits(block, rep, lap)) {
            return true;
        }
        if (plan.recoveryS() == null) {
            return lap.distanceMeters() != null
                    && Math.abs(lap.distanceMeters() - plan.recoveryM()) <= plan.recoveryM() * DISTANCE_TOLERANCE;
        }
        int planned = plan.recoveryS();
        double tolerance = Math.max(DURATION_TOLERANCE_LEAST_S, planned * DURATION_TOLERANCE);
        return Math.abs(lap.elapsedSeconds() - planned) <= tolerance;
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
        return Optional.of(WatchCard.of(watch.get().title(), watch.get().activity().source(), watch.get().brand(),
                activity.getDistanceMeters(), workout.blocks(), ON_PACE_SECONDS_PER_KM));
    }

    private static boolean measured(String source) {
        return source != null && !Activity.SOURCE_IN_APP.equalsIgnoreCase(source)
                && !Activity.SOURCE_MANUAL.equalsIgnoreCase(source);
    }
}
