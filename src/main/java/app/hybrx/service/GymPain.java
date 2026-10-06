package app.hybrx.service;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.event.UnreadExercisesSeen;
import app.hybrx.model.BodyArea;
import app.hybrx.model.TrainingPlanExercise;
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

    public GymPain(TrainingPlanExerciseRepository exercises, ExerciseCatalog catalog,
            ApplicationEventPublisher events) {
        this.exercises = exercises;
        this.catalog = catalog;
        this.events = events;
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
}
