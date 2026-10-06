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
 * <p>Le zone di un esercizio le dice il catalogo ({@link PainAdaptation#loadedBy(app.hybrx.dto.CatalogExercise.Pattern,
 * app.hybrx.dto.CatalogExercise.Equipment)}); per un nome non collegato, solo la lettura «gambe pesanti» o «core».
 * <b>Uno sconosciuto non è leggero</b>: non fa scattare un avviso, ma non dice nemmeno che la scheda non carica la zona.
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
    /** Gli infortuni con una zona (V145): il consiglio continua finché non sono guariti (Luca, L1). */
    private final app.hybrx.repository.AthleteInjuryRepository injuries;

    public GymPain(TrainingPlanExerciseRepository exercises, ExerciseCatalog catalog,
            ApplicationEventPublisher events, PainReportRepository pains, MessageSource messages,
            app.hybrx.repository.DailyCheckInRepository checkIns,
            app.hybrx.repository.AthleteInjuryRepository injuries) {
        this.exercises = exercises;
        this.catalog = catalog;
        this.events = events;
        this.pains = pains;
        this.messages = messages;
        this.checkIns = checkIns;
        this.injuries = injuries;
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
                    .flatMap(known -> PainAdaptation.loadedBy(known.pattern(), known.equipment()));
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
     */
    public record Advice(String text, List<Button> buttons) {
    }

    /**
     * I DOMS del check-up di meno di 48 ore, da 4 su 5 in su (lotto 3, 06/10): dove, e quanto.
     */
    private record Sore(Set<app.hybrx.model.SorenessArea> areas, int level) {
    }

    /**
     * Quello che decide per un esercizio, e quanto resta del carico: un dolore aperto ({@code pain}), un infortunio con
     * la sua zona ({@code injury}), o i DOMS di una zona del check-up ({@code sore}, con il suo livello). Uno solo dei
     * tre c'è.
     */
    private record Worst(PainReport pain, app.hybrx.model.AthleteInjury injury, app.hybrx.model.SorenessArea sore,
            int soreLevel, BigDecimal keeps, boolean early) {

        /** Chi vince a parità di carico: un dolore detto adesso, poi un infortunio, poi i DOMS. */
        int rank() {
            return pain != null ? 0 : injury != null ? 1 : 2;
        }
    }

    /** Tutto quello che può alleggerire un esercizio, letto una volta: i dolori, gli infortuni con una zona, i DOMS. */
    private record Causes(List<PainReport> pains, List<app.hybrx.model.AthleteInjury> injuries, Optional<Sore> sore) {

        boolean none() {
            return pains.isEmpty() && injuries.isEmpty() && sore.isEmpty();
        }
    }

    /**
     * Per ogni esercizio dell'allenamento che carica una zona che fa male da 3 in su: l'avviso, per l'id della riga.
     * Una lettura dei dolori, e quella degli esercizi della scheda solo per i nomi non collegati al catalogo.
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
                    adviceFor(exercise, worst, locale)));
        }
        return advice;
    }

    /**
     * Quanto resta del carico di questo esercizio adesso, per il tasto «Usa»: ricalcolato al tocco dal dolore aperto,
     * mai preso dal modulo. Vuoto quando il dolore è passato o non c'entra.
     */
    @Transactional(readOnly = true)
    public Optional<BigDecimal> keepsNow(UUID userId, String catalogId, UUID planExerciseId, Instant now) {
        Optional<Set<BodyArea>> zones = catalogId != null ? zonesOfCatalogue(catalogId)
                : planExerciseId == null ? Optional.empty()
                        : exercises.findOwned(userId, List.of(planExerciseId)).stream().findFirst().flatMap(this::zonesOf);
        return worst(causes(userId, now), zones, now).map(Worst::keeps);
    }

    /**
     * Le voci di una scheda che caricano una zona che fa male da 3 in su: all'inizio di un allenamento l'aumento del
     * coach non si applica a loro. Salire di carico su una zona che fa male contraddice l'avviso che la riga mostra.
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
        List<PainReport> open = openPains(userId);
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
        return pains.openFor(userId).stream()
                .filter(pain -> PainAdaptation.Band.of(pain.intensity()) != PainAdaptation.Band.MILD).toList();
    }

    private Causes causes(UUID userId, Instant now) {
        return new Causes(openPains(userId), injuries.findByUserIdAndResolvedOnIsNullAndBodyAreaIsNotNull(userId),
                soreNow(userId, now));
    }

    /** I DOMS del check-up più recente, se ha meno di 48 ore e dice 4 o 5 con almeno una zona. */
    private Optional<Sore> soreNow(UUID userId, Instant now) {
        return checkIns.findLatestByUserId(userId)
                .filter(row -> row.getUpdatedAt() != null
                        && row.getUpdatedAt().isAfter(now.minus(DailyCheckInService.RECENT_WINDOW)))
                .filter(row -> row.getSorenessLevel() >= PainAdaptation.DOMS_FROM)
                .map(row -> new Sore(app.hybrx.model.SorenessArea.fromMask(row.getSorenessAreasMask()),
                        row.getSorenessLevel()))
                .filter(sore -> !sore.areas().isEmpty());
    }

    private Optional<Set<BodyArea>> zonesOfCatalogue(String catalogId) {
        return catalog.find(catalogId).flatMap(known -> PainAdaptation.loadedBy(known.pattern(), known.equipment()));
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
     * Il più prudente fra i dolori e i DOMS che l'esercizio carica: prima chi lascia meno carico, poi un dolore prima
     * dei DOMS (un dolore sulla stessa zona vince), poi il numero più alto.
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
                            .map(keeps -> new Worst(pain, null, null, 0, keeps, early));
                }).flatMap(Optional::stream);
        // Un infortunio segnato da un dolore (V145): il 20% in meno finché non è guarito (Luca, L1).
        java.util.stream.Stream<Worst> fromInjuries = causes.injuries().stream()
                .filter(injury -> zones.get().contains(injury.getBodyArea()))
                .map(injury -> new Worst(null, injury, null, 0, PainAdaptation.MODERATE_KEEPS, false));
        java.util.stream.Stream<Worst> fromSoreness = causes.sore().stream().flatMap(found -> found.areas().stream()
                .filter(area -> area.parts().stream().anyMatch(zones.get()::contains))
                .map(area -> new Worst(null, null, area, found.level(), PainAdaptation.MODERATE_KEEPS, false)));
        return java.util.stream.Stream.of(fromPains, fromInjuries, fromSoreness).flatMap(stream -> stream)
                .min(java.util.Comparator.comparing(Worst::keeps).thenComparingInt(Worst::rank)
                        .thenComparing(worst -> worst.pain() != null ? -worst.pain().intensity() : -worst.soreLevel()));
    }

    /** La frase e i bottoni per lo stato dell'esercizio: da scegliere, tenuto, alleggerito, rimesso. */
    private Advice adviceFor(WorkoutExerciseLogView exercise, Worst worst, Locale locale) {
        // Il perché in due pezzi: cosa carica l'esercizio (un dolore, o i DOMS del check-up) e la regola che ne segue.
        String cause = worst.pain() != null
                ? text("pain.gym.cause.pain", locale,
                        PainAdaptation.label(messages, worst.pain().area(), worst.pain().side(), locale),
                        worst.pain().intensity())
                : worst.injury() != null
                        ? text("pain.gym.cause.injury", locale, PainAdaptation.label(messages,
                                worst.injury().getBodyArea(), worst.injury().getBodySide(), locale))
                        : text("pain.gym.cause.doms", locale,
                                messages.getMessage(worst.sore().messageKey(), null, locale).toLowerCase(locale),
                                worst.soreLevel());
        String why = messages.getMessage(worst.pain() != null
                ? PainAdaptation.gymWhy(worst.pain().intensity(), worst.early())
                : worst.injury() != null ? "pain.why.injury" : "pain.why.doms", null, locale);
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

    private String text(String key, Locale locale, Object... args) {
        return messages.getMessage(key, args, locale);
    }
}

