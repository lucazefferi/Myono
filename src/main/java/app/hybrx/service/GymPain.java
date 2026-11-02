package app.hybrx.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.SetDescription;
import app.hybrx.dto.WorkoutExerciseLogView;
import app.hybrx.dto.WorkoutSetLogView;
import app.hybrx.event.UnreadExercisesSeen;
import app.hybrx.model.BodyArea;
import app.hybrx.model.TrainingPlanExercise;
import app.hybrx.model.WorkoutSetLog;
import app.hybrx.repository.PainReportRepository;
import app.hybrx.repository.PainReportRepository.PainReport;
import app.hybrx.repository.TrainingPlanExerciseRepository;

/**
 * Quale esercizio di una scheda carica una zona che fa male (lotto 2 del dolore, 06/10).
 *
 * <p>Una classe e non un metodo di {@link HeavyLegs}: quella risponde a «stanca le gambe per la corsa di domani?», e
 * una gamba leggera non è pesante ma carica la gamba. Ne copia la forma: una lettura per tutte le schede, vero, falso
 * o «non si sa», e chi trova un esercizio non ancora letto lo fa leggere con un evento. Mai una dipendenza dal
 * lettore degli esercizi o dal check-up: chi chiama questa classe sta sotto gli strumenti del coach, e il cerchio fra
 * bean sarebbe quello di {@code a3a3f44}.
 *
 * <p>Le zone di un esercizio le dice il catalogo ({@link PainAdaptation#loadedBy(app.hybrx.dto.CatalogExercise)}: lo
 * schema, l'attrezzo e dal 10/10 i muscoli principali); per un nome non collegato, solo la lettura «gambe pesanti» o
 * «core».
 * <b>Uno sconosciuto non è leggero</b>: non fa scattare un avviso, ma non dice nemmeno che la scheda non carica la zona.
 *
 * <p>Cosa alleggerisce un esercizio nella seduta ({@link #forWorkout}): un dolore aperto da 3 in su, un infortunio aperto
 * con una zona - la sua, o dal 02/11 quella che dice il nome ({@link app.hybrx.model.AthleteInjury#zones}) -, i DOMS del
 * check-up, e dal 02/11 <b>la stanchezza dei giorni prima</b>: una zona allenata ieri o l'altro ieri vale come un dolore,
 * con la tabella di {@link WeekAdaptation#equivalent} e la condizione dell'anello. Era il 20% in meno della palestra che
 * la settimana adattiva lasciava «esercizio per esercizio, nella seduta» (29/10) e che nessuno aveva scritto: Luca, il
 * giorno dopo una gara di 10 km, <i>«neanche una volta mi ha consigliato di abbassare o sostituire un carico»</i>.
 */
@Service
public class GymPain {

    private final TrainingPlanExerciseRepository exercises;
    private final ExerciseCatalog catalog;
    private final ApplicationEventPublisher events;
    private final PainReportRepository pains;
    private final MessageSource messages;
    /** Il check-up, per i DOMS: il repository e non il servizio, che sta sopra al client del modello (il cerchio). */
    private final app.hybrx.repository.DailyCheckInRepository checkIns;
    /** Gli infortuni aperti: il consiglio continua finché non sono guariti (Luca, L1). */
    private final app.hybrx.repository.AthleteInjuryRepository injuries;
    /** Le zone lavorate ieri e l'altro ieri, le stesse del controllo del mattino (02/11). */
    private final RecentlyTrained recentlyTrained;
    /**
     * L'anello, per la tabella della stanchezza: il riepilogo della home, in cache per atleta. Non il servizio della
     * condizione, che dipende dal check-up (il cerchio); il riepilogo lo tiene dietro a un {@code ObjectProvider}.
     */
    private final DashboardService dashboard;

    public GymPain(TrainingPlanExerciseRepository exercises, ExerciseCatalog catalog,
            ApplicationEventPublisher events, PainReportRepository pains, MessageSource messages,
            app.hybrx.repository.DailyCheckInRepository checkIns,
            app.hybrx.repository.AthleteInjuryRepository injuries, RecentlyTrained recentlyTrained,
            DashboardService dashboard) {
        this.exercises = exercises;
        this.catalog = catalog;
        this.events = events;
        this.pains = pains;
        this.messages = messages;
        this.checkIns = checkIns;
        this.injuries = injuries;
        this.recentlyTrained = recentlyTrained;
        this.dashboard = dashboard;
    }

    /**
     * Per ogni scheda: TRUE se almeno un esercizio carica la zona, FALSE se si sa di tutti e nessuno la carica, null
     * se non si sa. Una scheda senza esercizi è FALSE: non c'è niente che carichi.
     */
    @Transactional(readOnly = true)
    public Map<UUID, Boolean> plansLoading(UUID userId, Collection<UUID> planIds, BodyArea area) {
        Map<UUID, Boolean> verdict = new HashMap<>();
        if (planIds == null || planIds.isEmpty()) {
            return verdict;
        }
        planIds.forEach(id -> verdict.put(id, Boolean.FALSE));
        boolean anyToRead = false;
        for (TrainingPlanExercise exercise : exercises.inPlans(userId, planIds)) {
            Optional<Set<BodyArea>> zones = zonesOf(exercise);
            UUID plan = exercise.getPlanId();
            if (zones.isPresent() && zones.get().contains(area)) {
                verdict.put(plan, Boolean.TRUE);
            } else if (zones.isEmpty()) {
                anyToRead |= HeavyLegs.unread(exercise);
                verdict.computeIfPresent(plan, (id, was) -> Boolean.TRUE.equals(was) ? was : null);
            }
        }
        if (anyToRead) {
            events.publishEvent(new UnreadExercisesSeen(userId));
        }
        return verdict;
    }

    /** Le zone di un esercizio della scheda, o vuoto quando non si sa. */
    Optional<Set<BodyArea>> zonesOf(TrainingPlanExercise exercise) {
        if (exercise.getCatalogId() != null) {
            return catalog.find(exercise.getCatalogId())
                    .flatMap(PainAdaptation::loadedBy);
        }
        return PainAdaptation.loadedBy(exercise.getMuscleLoad());
    }

    // ---------- l'allenamento (lotto 2, 06/10) ----------

    /** Le tre azioni dei bottoni sotto l'avviso, un elenco chiuso. */
    public enum Choice {
        EASE, KEEP, RESTORE
    }

    /**
     * Un bottone sotto l'avviso: l'azione, la scritta, e se è quello pieno.
     */
    public record Button(Choice action, String label, boolean primary) {
    }

    /**
     * L'avviso sopra un esercizio: la frase, con il perché, e i bottoni per lo stato in cui è. Nessun bottone quando
     * non c'è un carico da cambiare (un esercizio a corpo libero).
     *
     * @param lighter l'alternativa più leggera che la scheda ha per questo esercizio, o null (02/11, Luca: <i>«addirittura
     *                consigliava esercizi più leggeri con cui sostituire»</i>): quella della lettura «gambe pesanti»
     *                ({@code TrainingPlanExercise#getLighterAlternative}), messa al suo posto per oggi dalla strada delle
     *                gambe pesanti. Senza una lettura non se ne inventa una.
     */
    public record Advice(String text, List<Button> buttons, String lighter) {

        public Advice(String text, List<Button> buttons) {
            this(text, buttons, null);
        }

        Advice withLighter(String alternative) {
            return new Advice(text, buttons, alternative);
        }
    }

    /**
     * Quello che decide per un esercizio, e quanto resta del carico: un dolore aperto ({@code pain}), un infortunio con
     * una zona ({@code injury}), i DOMS di una zona del check-up ({@code sore}, con il suo livello in {@code level}), o
     * le zone stanche dei giorni prima ({@code tired}, con il dolore equivalente in {@code level}). Uno solo dei quattro
     * c'è.
     */
    private record Worst(PainReport pain, Hurt injury, app.hybrx.model.SorenessArea sore, Set<BodyArea> tired,
            int level, BigDecimal keeps, boolean early) {

        /** Chi vince a parità di carico: un dolore detto adesso, poi un infortunio, poi i DOMS, poi la stanchezza. */
        int rank() {
            return pain != null ? 0 : injury != null ? 1 : sore != null ? 2 : 3;
        }
    }

    /** Un infortunio aperto su una zona: la sua, o una di quelle che il nome dice. */
    private record Hurt(BodyArea area, BodyArea.Side side) {
    }

    /**
     * La stanchezza dei giorni prima: il dolore equivalente di ogni zona che conta (da 3 in su), e cosa l'ha caricata.
     */
    private record Tired(Map<BodyArea, Integer> zones, RecentlyTrained.Recent recent) {

        static final Tired NONE = new Tired(Map.of(), null);
    }

    /**
     * Tutto quello che può alleggerire un esercizio, letto una volta: i dolori, gli infortuni con una zona, i DOMS, la
     * stanchezza.
     */
    private record Causes(List<PainReport> pains, List<Hurt> injuries, Optional<PainAdaptation.Sore> sore,
            Tired tired) {

        boolean none() {
            return pains.isEmpty() && injuries.isEmpty() && sore.isEmpty() && tired.zones().isEmpty();
        }
    }

    /**
     * Per ogni esercizio dell'allenamento che carica una zona che fa male da 3 in su, o stanca dai giorni prima: l'avviso,
     * per l'id della riga. Una lettura per causa, e quella delle voci della scheda solo per i nomi non collegati al
     * catalogo e per gli esercizi con un avviso, che possono avere un'alternativa più leggera.
     *
     * <p>Fuori un esercizio tolto o sostituito per oggi, uno già finito, uno aggiunto in palestra senza catalogo: non
     * c'è niente da alleggerire, o non si sa cosa carica. Con più zone vince il consiglio più prudente: le riduzioni non
     * si moltiplicano.
     */
    @Transactional(readOnly = true)
    public Map<UUID, Advice> forWorkout(UUID userId, List<WorkoutExerciseLogView> workout, Instant now,
            Locale locale) {
        Causes causes = causes(userId, now);
        Map<UUID, Advice> advice = new HashMap<>();
        if (causes.none()) {
            return advice;
        }
        List<WorkoutExerciseLogView> candidates = workout.stream()
                .filter(e -> !e.leftOut() && e.replacedFrom() == null && !e.allSetsDone()).toList();
        Map<UUID, TrainingPlanExercise> unlinked = planLinesOf(userId, candidates);
        for (WorkoutExerciseLogView exercise : candidates) {
            Optional<Set<BodyArea>> zones = exercise.catalogId() != null
                    ? zonesOfCatalogue(exercise.catalogId())
                    : Optional.ofNullable(unlinked.get(exercise.planExerciseId())).flatMap(this::zonesOf);
            worst(causes, zones, now).ifPresent(worst -> advice.put(exercise.id(),
                    adviceFor(exercise, worst, causes.tired(), locale)));
        }
        withLighter(userId, candidates, unlinked, advice);
        return advice;
    }

    /**
     * L'alternativa più leggera della scheda sotto ogni avviso che ne ha una: una lettura sola delle voci che mancano,
     * e solo quando c'è un avviso.
     */
    private void withLighter(UUID userId, List<WorkoutExerciseLogView> candidates,
            Map<UUID, TrainingPlanExercise> lines, Map<UUID, Advice> advice) {
        List<UUID> missing = candidates.stream()
                .filter(e -> advice.containsKey(e.id()) && e.planExerciseId() != null
                        && !lines.containsKey(e.planExerciseId()))
                .map(WorkoutExerciseLogView::planExerciseId).toList();
        Map<UUID, TrainingPlanExercise> all = new HashMap<>(lines);
        if (!missing.isEmpty()) {
            exercises.findOwned(userId, missing).forEach(line -> all.put(line.getId(), line));
        }
        for (WorkoutExerciseLogView exercise : candidates) {
            TrainingPlanExercise line = exercise.planExerciseId() == null ? null : all.get(exercise.planExerciseId());
            String lighter = line == null ? null : line.getLighterAlternative();
            if (lighter != null && !lighter.isBlank() && advice.containsKey(exercise.id())
                    && !lighter.equalsIgnoreCase(exercise.exerciseName())) {
                advice.computeIfPresent(exercise.id(), (id, found) -> found.withLighter(lighter));
            }
        }
    }

    /**
     * Quanto resta del carico di questo esercizio adesso, per il tasto «Usa»: ricalcolato al tocco dalle stesse cause
     * dell'avviso, mai preso dal modulo. Vuoto quando la causa è passata o non c'entra.
     */
    @Transactional(readOnly = true)
    public Optional<BigDecimal> keepsNow(UUID userId, String catalogId, UUID planExerciseId, Instant now) {
        Optional<Set<BodyArea>> zones = catalogId != null ? zonesOfCatalogue(catalogId)
                : planExerciseId == null ? Optional.empty()
                        : exercises.findOwned(userId, List.of(planExerciseId)).stream().findFirst().flatMap(this::zonesOf);
        return worst(causes(userId, now), zones, now).map(Worst::keeps);
    }

    /**
     * Le voci di una scheda che caricano una zona che fa male da 3 in su, o stanca dai giorni prima (02/11): all'inizio di
     * un allenamento l'aumento del coach non si applica a loro. Salire di carico su una zona che fa male, o che ha corso
     * una gara ieri, contraddice l'avviso che la riga mostra.
     */
    @Transactional(readOnly = true)
    public Set<UUID> linesUnderPain(UUID userId, Collection<TrainingPlanExercise> lines, Instant now) {
        Causes causes = causes(userId, now);
        if (causes.none()) {
            return Set.of();
        }
        Set<UUID> under = new java.util.HashSet<>();
        for (TrainingPlanExercise line : lines) {
            if (worst(causes, zonesOf(line), now).isPresent()) {
                under.add(line.getId());
            }
        }
        return under;
    }

    // ---------- la scheda, sulla home e sulla sua pagina (lotto 2, 06/10) ----------

    /**
     * Dove fa male, per i dolori che la scheda carica («ginocchio, lato destro, 5 su 10»), e gli esercizi che li
     * caricano, nell'ordine della scheda.
     */
    public record PlanUnderPain(String where, List<String> exercises) {

        /** I primi nomi, per la riga della home: il resto lo mostra la scheda. */
        public String fewNames() {
            return HeavyLegs.firstNames(exercises);
        }
    }

    /**
     * Una scheda e i dolori aperti da 3 in su che carica: per la riga della home nel giorno di palestra e per la pagina
     * della scheda. Vuoto quando nessun dolore aperto c'entra, e allora gli esercizi non si leggono nemmeno: senza un
     * dolore è una lettura sola, sull'indice.
     */
    @Transactional(readOnly = true)
    public Optional<PlanUnderPain> forPlan(UUID userId, UUID planId, Locale locale) {
        return forPlan(userId, planId, pains.openFor(userId), locale);
    }

    /**
     * Lo stesso, con i dolori aperti già letti: la home li legge una volta per «Come va?» e per questa riga, invece di
     * due nei giorni di palestra (06/10).
     */
    @Transactional(readOnly = true)
    public Optional<PlanUnderPain> forPlan(UUID userId, UUID planId, List<PainReport> openPains, Locale locale) {
        List<PainReport> open = strong(openPains);
        if (open.isEmpty() || planId == null) {
            return Optional.empty();
        }
        List<String> names = new java.util.ArrayList<>();
        Set<PainReport> loaded = new java.util.HashSet<>();
        for (TrainingPlanExercise exercise : exercises.inPlans(userId, List.of(planId))) {
            Set<BodyArea> zones = zonesOf(exercise).orElse(Set.of());
            List<PainReport> hit = open.stream().filter(pain -> zones.contains(pain.area())).toList();
            if (!hit.isEmpty()) {
                names.add(exercise.getName());
                loaded.addAll(hit);
            }
        }
        if (names.isEmpty()) {
            return Optional.empty();
        }
        String where = open.stream().filter(loaded::contains)
                .map(pain -> text("pain.where", locale,
                        PainAdaptation.label(messages, pain.area(), pain.side(), locale), pain.intensity()))
                .collect(java.util.stream.Collectors.joining("; "));
        return Optional.of(new PlanUnderPain(where, List.copyOf(names)));
    }

    private List<PainReport> openPains(UUID userId) {
        return strong(pains.openFor(userId));
    }

    /** I dolori da 3 in su: uno da 1 o 2 non cambia i carichi. */
    private static List<PainReport> strong(List<PainReport> open) {
        return open.stream().filter(pain -> PainAdaptation.Band.of(pain.intensity()) != PainAdaptation.Band.MILD)
                .toList();
    }

    private Causes causes(UUID userId, Instant now) {
        return new Causes(openPains(userId), openInjuries(userId), soreNow(userId, now), tiredNow(userId, now));
    }

    /**
     * Gli infortuni aperti, una riga per zona: quella nata da un dolore (V145) o quelle che il nome dice
     * ({@link app.hybrx.model.AthleteInjury#zones}). Uno il cui nome non dice una zona resta fuori, come prima: non si
     * indovina. Al più dieci aperti ({@link HistoryAndRecordsService#MOST_OPEN_INJURIES}).
     */
    private List<Hurt> openInjuries(UUID userId) {
        List<Hurt> hurts = new java.util.ArrayList<>();
        for (app.hybrx.model.AthleteInjury injury : injuries.findByUserIdAndResolvedOnIsNullOrderByStartedOnDesc(userId)) {
            BodyArea.Side side = injury.side();
            injury.zones().forEach(area -> hurts.add(new Hurt(area, side)));
        }
        return hurts;
    }

    /**
     * Le zone stanche dei giorni prima che contano (02/11): il dolore equivalente della tabella di
     * {@link WeekAdaptation#equivalent}, da 3 in su - uno da 1 o 2 non cambia niente, come per un dolore. Senza l'anello
     * (nessuna storia di carico) le righe della condizione da 50 in su: ieri il 20% in meno, l'altro ieri niente. La
     * condizione si legge solo quando c'è stato un allenamento.
     */
    private Tired tiredNow(UUID userId, Instant now) {
        RecentlyTrained.Recent recent = recentlyTrained.at(userId, now);
        if (!recent.worked().any()) {
            return Tired.NONE;
        }
        Integer readiness = dashboard.summaryFor(userId).readiness();
        int condition = readiness != null ? readiness : WeekAdaptation.MIDDLE;
        Map<BodyArea, Integer> zones = new java.util.EnumMap<>(BodyArea.class);
        Set<BodyArea> worked = java.util.EnumSet.noneOf(BodyArea.class);
        worked.addAll(recent.worked().yesterday());
        worked.addAll(recent.worked().dayBefore());
        for (BodyArea area : worked) {
            int equivalent = WeekAdaptation.equivalent(area, recent.worked(), condition);
            if (PainAdaptation.Band.of(equivalent) != PainAdaptation.Band.MILD) {
                zones.put(area, equivalent);
            }
        }
        return zones.isEmpty() ? Tired.NONE : new Tired(zones, recent);
    }

    /** I DOMS del check-up più recente, se contano ({@link PainAdaptation.Sore#of}). */
    private Optional<PainAdaptation.Sore> soreNow(UUID userId, Instant now) {
        return PainAdaptation.Sore.of(checkIns.findLatestByUserId(userId), now);
    }

    private Optional<Set<BodyArea>> zonesOfCatalogue(String catalogId) {
        return catalog.find(catalogId).flatMap(PainAdaptation::loadedBy);
    }

    /** Le voci della scheda degli esercizi non collegati, lette una volta per tutto l'allenamento. */
    private Map<UUID, TrainingPlanExercise> planLinesOf(UUID userId, List<WorkoutExerciseLogView> candidates) {
        List<UUID> ids = candidates.stream().filter(e -> e.catalogId() == null && e.planExerciseId() != null)
                .map(WorkoutExerciseLogView::planExerciseId).toList();
        Map<UUID, TrainingPlanExercise> lines = new HashMap<>();
        if (!ids.isEmpty()) {
            exercises.findOwned(userId, ids).forEach(line -> lines.put(line.getId(), line));
        }
        return lines;
    }

    /**
     * Il più prudente fra i dolori, gli infortuni, i DOMS e la stanchezza che l'esercizio carica: prima chi lascia meno
     * carico, poi un dolore prima di un infortunio, dei DOMS e della stanchezza (un dolore sulla stessa zona vince), poi il
     * numero più alto. Le riduzioni non si moltiplicano.
     */
    private static Optional<Worst> worst(Causes causes, Optional<Set<BodyArea>> zones, Instant now) {
        if (zones.isEmpty()) {
            return Optional.empty();
        }
        java.util.stream.Stream<Worst> fromPains = causes.pains().stream()
                .filter(pain -> zones.get().contains(pain.area())).map(pain -> {
                    boolean early = pain.ratedAt() != null && pain.ratedAt().isAfter(now.minus(
                            java.time.Duration.ofDays(PainAdaptation.SEVERE_DAYS)));
                    return PainAdaptation.keeps(pain.intensity(), early)
                            .map(keeps -> new Worst(pain, null, null, null, 0, keeps, early));
                }).flatMap(Optional::stream);
        // Un infortunio con una zona (V145, o dal nome): il 20% in meno finché non è guarito (Luca, L1).
        java.util.stream.Stream<Worst> fromInjuries = causes.injuries().stream()
                .filter(injury -> zones.get().contains(injury.area()))
                .map(injury -> new Worst(null, injury, null, null, 0, PainAdaptation.MODERATE_KEEPS, false));
        java.util.stream.Stream<Worst> fromSoreness = causes.sore().stream().flatMap(found -> found.areas().stream()
                .filter(area -> area.parts().stream().anyMatch(zones.get()::contains))
                .map(area -> new Worst(null, null, area, null, found.level(), PainAdaptation.MODERATE_KEEPS, false)));
        return java.util.stream.Stream.of(fromPains, fromInjuries, fromSoreness, fromTiredness(causes.tired(), zones.get()))
                .flatMap(stream -> stream)
                .min(java.util.Comparator.comparing(Worst::keeps).thenComparingInt(Worst::rank)
                        .thenComparing(worst -> worst.pain() != null ? -worst.pain().intensity() : -worst.level()));
    }

    /**
     * La stanchezza che l'esercizio carica: il numero più alto fra le sue zone stanche, e le zone che l'hanno deciso.
     * Come un dolore detto ieri (02/11): da 3 a 5 il 20% in meno, da 6 - una zona allenata ieri con la condizione sotto
     * 35, che il controllo del mattino fa saltare - metà carico, o saltarlo non spuntando le serie.
     */
    private static java.util.stream.Stream<Worst> fromTiredness(Tired tired, Set<BodyArea> loads) {
        int highest = 0;
        Set<BodyArea> deciding = java.util.EnumSet.noneOf(BodyArea.class);
        for (BodyArea area : loads) {
            int level = tired.zones().getOrDefault(area, 0);
            if (level > highest) {
                highest = level;
                deciding.clear();
            }
            if (level > 0 && level == highest) {
                deciding.add(area);
            }
        }
        int decided = highest;
        return PainAdaptation.keeps(decided, true).stream()
                .map(keeps -> new Worst(null, null, null, Set.copyOf(deciding), decided, keeps, true));
    }

    /** La frase e i bottoni per lo stato dell'esercizio: da scegliere, tenuto, alleggerito, rimesso. */
    private Advice adviceFor(WorkoutExerciseLogView exercise, Worst worst, Tired tired, Locale locale) {
        // Il perché in due pezzi: cosa carica l'esercizio (un dolore, un infortunio, i DOMS del check-up, la stanchezza
        // dei giorni prima) e la regola che ne segue.
        String cause = worst.pain() != null
                ? text("pain.gym.cause.pain", locale,
                        PainAdaptation.label(messages, worst.pain().area(), worst.pain().side(), locale),
                        worst.pain().intensity())
                : worst.injury() != null
                        ? text("pain.gym.cause.injury", locale, PainAdaptation.label(messages,
                                worst.injury().area(), worst.injury().side(), locale))
                        : worst.sore() != null
                                ? text("pain.gym.cause.doms", locale,
                                        messages.getMessage(worst.sore().messageKey(), null, locale).toLowerCase(locale),
                                        worst.level())
                                : tiredCause(worst.tired(), tired.recent(), locale);
        String why = messages.getMessage(worst.pain() != null
                ? PainAdaptation.gymWhy(worst.pain().intensity(), worst.early())
                : worst.injury() != null ? "pain.why.injury"
                        : worst.sore() != null ? "pain.why.doms"
                                : PainAdaptation.Band.of(worst.level()) == PainAdaptation.Band.SEVERE
                                        ? "pain.why.tiredLow" : "pain.why.tired", null, locale);
        String percent = BigDecimal.ONE.subtract(worst.keeps()).movePointRight(2).stripTrailingZeros().toPlainString();
        List<WorkoutSetLogView> toDo = exercise.sets().stream().filter(set -> !set.completed()).toList();
        List<BigDecimal> planned = toDo.stream().map(WorkoutSetLogView::plannedWeightKg)
                .filter(java.util.Objects::nonNull).toList();
        if (planned.isEmpty()) {
            return new Advice(text("pain.gym.noWeight", locale, cause, why), List.of());
        }
        boolean same = planned.stream().allMatch(kg -> kg.compareTo(planned.get(0)) == 0);
        String from = same ? SetDescription.kg(planned.get(0), locale) : null;
        BigDecimal eased = same ? WorkoutSetLog.easedLoad(planned.get(0), worst.keeps()) : null;
        String to = eased == null ? null : SetDescription.kg(eased, locale);
        Button use = to != null ? new Button(Choice.EASE, text("pain.gym.use", locale, to), true)
                : new Button(Choice.EASE, text("pain.gym.useLess", locale, percent), true);
        Boolean state = exercise.painEased();
        if (state == null) {
            return to != null
                    ? new Advice(text("pain.gym.advice", locale, to, from, cause, why), List.of(use,
                            new Button(Choice.KEEP, text("pain.gym.keep", locale, from), false)))
                    : new Advice(text("pain.gym.adviceLess", locale, percent, cause, why), List.of(use,
                            new Button(Choice.KEEP, text("pain.gym.keepAll", locale), false)));
        }
        if (!state) {
            return new Advice(to != null ? text("pain.gym.kept", locale, from) : text("pain.gym.keptAll", locale),
                    List.of(new Button(use.action(), use.label(), false)));
        }
        boolean easedNow = toDo.stream().anyMatch(set -> set.plannedWeightKg() != null && set.weightKg() != null
                && set.weightKg().compareTo(set.plannedWeightKg()) < 0);
        if (easedNow) {
            // «Le serie già spuntate restano come le hai fatte» solo quando ce n'è una: detto prima, non vuol dire niente.
            String ticked = exercise.sets().stream().anyMatch(WorkoutSetLogView::completed)
                    ? " " + text("pain.gym.ticked", locale) : "";
            return to != null
                    ? new Advice(text("pain.gym.eased", locale, to, from, cause) + ticked, List.of(
                            new Button(Choice.RESTORE, text("pain.gym.restore", locale, from), false)))
                    : new Advice(text("pain.gym.easedAll", locale, percent, cause) + ticked, List.of(
                            new Button(Choice.RESTORE, text("pain.gym.restoreAll", locale), false)));
        }
        return new Advice(text("pain.gym.restored", locale), List.of(new Button(use.action(), use.label(), false)));
    }

    /**
     * «una zona allenata ieri (le gambe: gara «Corsa dei Santi»)»: quando, quali zone, e con cosa - la gara per titolo,
     * se no le discipline e gli esercizi di quel giorno, con le parole del controllo del mattino.
     */
    private String tiredCause(Set<BodyArea> zones, RecentlyTrained.Recent recent, Locale locale) {
        boolean yesterday = zones.stream().anyMatch(recent.worked().yesterday()::contains);
        RecentlyTrained.Done day = yesterday ? recent.yesterday() : recent.dayBefore();
        String what = !day.races().isEmpty() ? text("pain.gym.tired.race", locale, day.races().get(0))
                : RecentlyTrained.inWords(day, messages, locale);
        return text(yesterday ? "pain.gym.cause.tiredYesterday" : "pain.gym.cause.tiredDayBefore", locale,
                RecentlyTrained.zonesInWords(zones, messages, locale), what);
    }

    private String text(String key, Locale locale, Object... args) {
        return messages.getMessage(key, args, locale);
    }
}

