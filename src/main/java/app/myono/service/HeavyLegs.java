package app.myono.service;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.event.UnreadExercisesSeen;
import app.myono.model.ExerciseLoad;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanExercise;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.TrainingPlanExerciseRepository;
import app.myono.repository.TrainingPlanRepository;

/**
 * Gambe pesanti il giorno prima delle ripetute: quando succede, e che cosa proporre.
 *
 * <p><b>Chiesto così:</b> <i>«la palestra il giorno prima delle ripetute va bene purché sia una
 * scheda che non prevede gambe pesanti; nel caso il coach deve avvisare in home e mostrare un
 * messaggio a inizio scheda quando si esegue una scheda, proporre di eliminare esercizi di gambe
 * pesanti da quella scheda solo per quella seduta e proporre nel caso delle alternative più
 * leggere»</i>.
 *
 * <p>Tre letture di una cosa sola, in un posto solo: la home (c'è da avvisare oggi?), la seduta
 * (quali esercizi, con quale alternativa?) e il pianificatore della settimana (questa scheda il
 * giorno prima di un giorno duro costa o no?). Tre copie della regola sarebbero tre risposte.
 *
 * <p><b>«Duro» è quello del pianificatore</b> ({@link WeekRearranger#weightOf}): ripetute, lungo,
 * corsa compromessa. Anche nello stesso giorno, prima o dopo la palestra: uno squat pesante la mattina
 * delle ripetute della sera è lo stesso problema, un giorno più vicino.
 *
 * <p><b>Uno sconosciuto non è leggero.</b> Un esercizio non ancora letto non fa scattare l'avviso -
 * avvisare su un nome che nessuno ha letto è inventare - ma per il pianificatore la scheda resta
 * «non si sa», che costa come prima di questa lettura. E chi trova qualcosa da leggere lo chiede:
 * è così che le schede scritte prima di V107 si leggono senza un lavoro a parte.
 */
@Service
public class HeavyLegs {

    /** I «Va bene» dati sulla carta della Home: una riga per atleta, scheda e giorno (V240); null nelle prove, e allora non si chiude. */
    private app.myono.repository.CoachNudgeRepository seen;


    private static String noticeSubject(Notice notice, LocalDate today) {
        return "home:" + today + ":" + notice.planId();
    }

    /** Se l'atleta ha già detto «Va bene» sulla carta di oggi per questa scheda (20/11). */
    public boolean noticeIsSeen(UUID userId, Notice notice, LocalDate today) {
        return seen != null && seen.taken(userId, CoachNudges.Kind.CHANGES_SEEN.name(), noticeSubject(notice, today));
    }

    /** «Va bene» sulla carta: non torna per questa scheda e questo giorno. */
    public void noticeSeen(UUID userId, Notice notice, LocalDate today) {
        if (seen != null) {
            seen.claim(userId, CoachNudges.Kind.CHANGES_SEEN.name(), noticeSubject(notice, today));
        }
    }

    /** Quanti nomi nel testo dell'avviso in home: oltre, «e altri». */
    static final int NAMES_IN_THE_BANNER = 3;

    /** Un esercizio che carica le gambe, e la sua alternativa quando ce n'è una. */
    public record Exercise(UUID planExerciseId, String name, String lighter) {
    }

    /**
     * Un avviso: la corsa dura, quando, e cosa c'è di pesante nella scheda.
     *
     * @param sameDay la corsa è lo stesso giorno della palestra, non il giorno dopo
     */
    public record Warning(UUID planId, String planName, SessionKind run, boolean sameDay,
            List<Exercise> heavy) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Warning {
            heavy = heavy == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(heavy));
        }

        /** {@code tomorrow.quality}, {@code today.long_run}: il pezzo variabile della chiave. */
        public String keySuffix() {
            return (sameDay ? "today." : "tomorrow.") + run.messageSuffix();
        }

        /** I nomi per la home, i primi tre: il resto lo mostra la seduta. */
        public String names() {
            return firstNames(heavy.stream().map(Exercise::name).toList());
        }
    }

    /**
     * I primi tre nomi, e «…» quando ce ne sono altri: un avviso della home non elenca una scheda intera. Anche per
     * la riga del dolore ({@link GymPain.PlanUnderPain}).
     */
    static String firstNames(List<String> all) {
        String shown = String.join(", ", all.subList(0, Math.min(NAMES_IN_THE_BANNER, all.size())));
        return all.size() > NAMES_IN_THE_BANNER ? shown + "…" : shown;
    }

    private final TrainingPlanExerciseRepository exercises;
    private final TrainingPlanRepository plans;
    private final PlannedSessionRepository planned;
    /**
     * Per chiedere la lettura di quello che trova non letto: un evento e non {@link ExerciseReader}
     * diretto, perché il lettore dipende dal client del modello e il client, attraverso gli
     * strumenti del coach, dipende da questa classe (vedi {@link UnreadExercisesSeen}).
     */
    private final ApplicationEventPublisher events;
    /** Cosa carica una scheda, con la soglia dei distretti (31/10): una regola sola per l'avviso e per la settimana. */
    private final SessionLoads loads;

    public HeavyLegs(TrainingPlanExerciseRepository exercises, TrainingPlanRepository plans,
            PlannedSessionRepository planned, ApplicationEventPublisher events, SessionLoads loads) {
        this(exercises, plans, planned, events, loads, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public HeavyLegs(TrainingPlanExerciseRepository exercises, TrainingPlanRepository plans,
            PlannedSessionRepository planned, ApplicationEventPublisher events, SessionLoads loads, app.myono.repository.CoachNudgeRepository seen) {
        this.seen = seen;
        this.exercises = exercises;
        this.plans = plans;
        this.planned = planned;
        this.events = events;
        this.loads = loads;
    }

    /**
     * Cosa carica ogni scheda, per il pianificatore della settimana: le gambe e, dal 31/10, il busto, con la soglia dei
     * distretti ({@link SessionLoads}). Fino al 31/10 un solo esercizio da gambe pesanti bastava a dire «gambe pesanti»;
     * ora contano le serie, come le conta la letteratura. Una scheda senza esercizi non carica niente.
     */
    @Transactional(readOnly = true)
    public Map<UUID, SessionLoads.Load> loadsOf(UUID userId, Collection<UUID> planIds) {
        return loads.ofPlans(userId, planIds);
    }

    /** Gli esercizi di questa scheda che caricano le gambe, nell'ordine della scheda. */
    @Transactional(readOnly = true)
    public List<Exercise> heavyIn(UUID userId, UUID planId) {
        List<TrainingPlanExercise> all = exercises.inPlans(userId, List.of(planId));
        if (all.stream().anyMatch(HeavyLegs::unread)) {
            events.publishEvent(new UnreadExercisesSeen(userId));
        }
        return all.stream()
                .filter(exercise -> exercise.getMuscleLoad() == ExerciseLoad.HEAVY_LEGS)
                .map(exercise -> new Exercise(exercise.getId(), exercise.getName(),
                        exercise.getLighterAlternative()))
                .toList();
    }

    /**
     * L'avviso della home: oggi c'è una scheda in calendario con gambe pesanti, e oggi o domani una
     * corsa dura ancora da fare.
     */
    @Transactional(readOnly = true)
    public Optional<Warning> forToday(UUID userId, LocalDate today) {
        List<PlannedSession> days = planned.between(userId, today, today.plusDays(1));
        return days.stream()
                .filter(s -> s.getPlannedOn().equals(today) && s.getSport() == SportType.STRENGTH
                        && s.getPlanId() != null && s.getStatus() == PlannedStatus.PLANNED)
                .map(gym -> warningFor(userId, gym.getPlanId(), today, days))
                .flatMap(Optional::stream)
                .findFirst();
    }

    /**
     * La carta della Home (20/11, Davide: «Attenzione alle gambe: la scheda prevista per oggi carica sulle gambe, quando avvii
     * l'attività ti consiglierò quali modifiche fare (idem per qualsiasi altra parte del corpo che fosse sotto infortunio o
     * dolori)»): la scheda di palestra di oggi, e le zone che carica e che pesano - le gambe prima di una corsa dura, e ogni zona
     * con un dolore, un infortunio, i DOMS o la stanchezza dei giorni prima ({@link GymPain#zonesFor}). Vuoto senza zone.
     */
    @Transactional(readOnly = true)
    public Optional<Notice> noticeForToday(UUID userId, LocalDate today, java.time.Instant now, java.util.Locale locale) {
        List<PlannedSession> days = planned.between(userId, today, today.plusDays(1));
        for (PlannedSession gym : days) {
            if (!gym.getPlannedOn().equals(today) || gym.getSport() != SportType.STRENGTH || gym.getPlanId() == null
                    || gym.getStatus() != PlannedStatus.PLANNED) {
                continue;
            }
            GymPain pain = painReader == null ? null : painReader.getIfAvailable();
            // Il test di forza non si adatta: se oggi qualcosa pesa sulle zone che carica, la carta dice una frase sola, di
            // spostarlo (02/12, DA-FARE §118 B) - mai un test diverso.
            if (isTheTest(userId, gym.getPlanId())) {
                List<String> weighs = pain == null ? List.of() : pain.zonesFor(userId, gym.getPlanId(), now, locale, true);
                if (weighs.isEmpty()) {
                    continue;
                }
                return Optional.of(new Notice(gym.getPlanId(), weighs, false, pain.inWords(weighs, locale), true));
            }
            boolean legs = warningFor(userId, gym.getPlanId(), today, days).isPresent();
            java.util.LinkedHashSet<String> zones = new java.util.LinkedHashSet<>();
            if (legs) {
                zones.add(pain == null ? "legs" : pain.legsWord(locale));
            }
            List<String> others = pain == null ? List.of() : pain.zonesFor(userId, gym.getPlanId(), now, locale);
            zones.addAll(others);
            if (!zones.isEmpty()) {
                // «le gambe, la spalla sinistra e il gomito destro»: l'articolo su tutte, e la «e» prima dell'ultima.
                List<String> all = List.copyOf(zones);
                return Optional.of(new Notice(gym.getPlanId(), all, legs && others.isEmpty(),
                        pain == null ? String.join(", ", all) : pain.inWords(all, locale)));
            }
        }
        return Optional.empty();
    }

    /**
     * La carta della Home: la scheda e le zone che oggi pesano, già a parole nella lingua dell'atleta.
     *
     * @param onlyLegs solo le gambe, senza altre zone: il titolo di sempre, «Attenzione alle gambe»
     */
    public record Notice(UUID planId, List<String> zones, boolean onlyLegs, String zonesText, boolean strengthTest) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Notice {
            zones = zones == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(zones));
        }

        /** Una scheda che non è il test di forza. */
        public Notice(UUID planId, List<String> zones, boolean onlyLegs, String zonesText) {
            this(planId, zones, onlyLegs, zonesText, false);
        }

        /** Con le zone unite da virgole: le prove che non passano da {@link GymPain#inWords}. */
        public Notice(UUID planId, List<String> zones, boolean onlyLegs) {
            this(planId, zones, onlyLegs, zones == null ? "" : String.join(", ", zones));
        }
    }

    /** La scheda del test di forza (V211), riconosciuta dal suo segno e mai dal nome. */
    private boolean isTheTest(UUID userId, UUID planId) {
        return planId != null && plans.findByIdAndUserId(planId, userId).map(app.myono.model.TrainingPlan::isStrengthTest).orElse(false);
    }

    /** Le zone dei dolori e degli infortuni, per la carta della Home; con un provider, perché GymPain sta sotto la seduta. */
    private org.springframework.beans.factory.ObjectProvider<GymPain> painReader;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPainReader(org.springframework.beans.factory.ObjectProvider<GymPain> painReader) {
        this.painReader = painReader;
    }

    /** L'avviso a inizio seduta: la scheda che si sta eseguendo oggi, qualunque cosa dica il calendario. */
    @Transactional(readOnly = true)
    public Optional<Warning> forSession(UUID userId, UUID planId, LocalDate today) {
        if (planId == null) {
            return Optional.empty();
        }
        return warningFor(userId, planId, today, planned.between(userId, today, today.plusDays(1)));
    }

    private Optional<Warning> warningFor(UUID userId, UUID planId, LocalDate today,
            List<PlannedSession> days) {
        // Il test di forza non si adatta (02/12, DA-FARE §118 B): niente gambe pesanti sulla sua scheda.
        if (isTheTest(userId, planId)) {
            return Optional.empty();
        }
        // La più vicina: stesso giorno prima di domani, perché è quella che arriva per prima.
        Optional<PlannedSession> hard = days.stream()
                .filter(s -> s.getSport() != null && s.getSport().isRun() && s.getStatus() == PlannedStatus.PLANNED)
                .filter(s -> hardKind(s) != null)
                .min(Comparator.comparing(PlannedSession::getPlannedOn));
        if (hard.isEmpty()) {
            return Optional.empty();
        }
        // Avvisa solo una scheda che passa la soglia delle gambe (31/10, SessionLoads): un affondo da tre serie non è
        // «gambe pesanti» per le ripetute di domani.
        SessionLoads.Load load = loads.ofPlans(userId, List.of(planId)).get(planId);
        List<Exercise> heavy = load != null && load.heavy(SessionLoads.Region.LOWER) ? heavyIn(userId, planId) : List.of();
        if (heavy.isEmpty()) {
            return Optional.empty();
        }
        String name = plans.findByIdAndUserId(planId, userId).map(p -> p.getName()).orElse("");
        return Optional.of(new Warning(planId, name, hardKind(hard.get()),
                hard.get().getPlannedOn().equals(today), heavy));
    }

    /** Il tipo della corsa, se è dura; null se non lo è. */
    private static SessionKind hardKind(PlannedSession run) {
        SessionKind kind = WeekRearranger.kindOf(run.getSessionKind(), run.getSport(), run.getNote(),
                run.getDistanceKm(), null);
        return kind != null && WeekRearranger.weightOf(kind, run.getSport()) == WeekRearranger.Weight.HARD
                ? kind : null;
    }

    /** Da leggere, e non un segnaposto: una carta appena creata non è ancora un esercizio. */
    static boolean unread(TrainingPlanExercise exercise) {
        return exercise.needsReading()
                && !TrainingPlanService.NEW_EXERCISE_NAME.equals(exercise.getName());
    }
}
