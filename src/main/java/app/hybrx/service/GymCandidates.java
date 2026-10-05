package app.hybrx.service;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import app.hybrx.dto.CatalogExercise;
import app.hybrx.dto.CatalogExercise.Pattern;
import app.hybrx.dto.CatalogExercise.Role;
import app.hybrx.dto.GymNeeds;
import app.hybrx.model.ExerciseLoad;
import app.hybrx.model.GymExperience;
import app.hybrx.model.GymFocus;
import app.hybrx.model.GymPlace;
import app.hybrx.model.SportType;

/**
 * I candidati di ogni spazio dello scheletro, e la settimana scritta con il primo di ognuno: i passi D e F del piano
 * (04/10, `docs/lavoro/CATALOGO-ESERCIZI.md` §6). Tutto in memoria, sul catalogo: nessuna query, nessun modello.
 *
 * <p><b>Il filtro</b>: lo schema dello spazio (o, per lo spazio della disciplina, un esercizio che la serve e non è un
 * principale); il luogo dell'atleta; la tecnica non sopra la sua esperienza; niente di escluso dalle sue parole; niente
 * sopra la testa per una spalla da proteggere; niente gambe pesanti dove lo spazio non le vuole.
 *
 * <p><b>L'ordine</b>: le discipline dell'atleta che l'esercizio serve, pesate sulle sedute di ognuna (chi corre
 * quaranta chilometri e nuota una volta ha soprattutto esercizi da corridore); un esercizio già fatto con un carico
 * (la continuità); il ruolo giusto per lo spazio; la tecnica più semplice per un principiante; e a pari merito il più
 * comune del suo schema, che il catalogo mette prima. Lo stesso esercizio in due giorni della settimana no, finché c'è
 * un altro candidato.
 *
 * <p>Il passo E - il modello che sceglie fra i quattro, con il perché - è del lotto 3; senza modello (spento, budget
 * finito, risposta illeggibile) la settimana è quella di {@link #firstChoice}.
 */
@Component
public class GymCandidates {

    /** Quanti candidati per spazio: abbastanza per scegliere, pochi per un prompt corto (§6, passo E). */
    public static final int HOW_MANY = 4;

    /**
     * Gli esercizi che portano il braccio sopra la testa fuori dalle spinte e dalle tirate verticali: si tolgono con
     * quelle a chi ha una spalla da proteggere.
     */
    static final Set<String> OVERHEAD = Set.of("Kettlebell_Thruster", "Clean_and_Press", "hybrx_wall_ball",
            "Kettlebell_Turkish_Get-Up_Squat_style", "Hanging_Leg_Raise", "hybrx_dead_hang", "hybrx_skierg",
            "Push_Press");

    /**
     * Lo schema che prende il posto di uno senza candidati, come farebbe un trainer: a casa senza sbarra la tirata
     * verticale diventa un rematore, e senza nemmeno quello il lavoro delle scapole; la spinta sopra la testa di un
     * principiante a corpo libero diventa un piegamento. Spinta e tirata restano pari.
     */
    static final Map<Pattern, List<Pattern>> INSTEAD = Map.of(
            Pattern.VERTICAL_PULL, List.of(Pattern.HORIZONTAL_PULL, Pattern.SHOULDER_ISOLATION),
            Pattern.HORIZONTAL_PULL, List.of(Pattern.SHOULDER_ISOLATION),
            Pattern.VERTICAL_PUSH, List.of(Pattern.HORIZONTAL_PUSH),
            Pattern.CHEST_ISOLATION, List.of(Pattern.HORIZONTAL_PUSH),
            Pattern.KNEE_ISOLATION, List.of(Pattern.SINGLE_LEG),
            Pattern.BICEPS, List.of(Pattern.HORIZONTAL_PULL),
            Pattern.TRICEPS, List.of(Pattern.HORIZONTAL_PUSH));

    /** Il luogo più povero prima: un esercizio si fa dove c'è il suo luogo o uno più ricco. */
    private static final List<GymPlace> PLACES = List.of(GymPlace.BODYWEIGHT, GymPlace.HOME_DUMBBELLS,
            GymPlace.BASIC_GYM, GymPlace.FULL_GYM);

    private final ExerciseCatalog catalog;

    public GymCandidates(ExerciseCatalog catalog) {
        this.catalog = catalog;
    }

    /**
     * Un esercizio della settimana scritta, con la sua dose.
     *
     * @param reps ripetizioni, secondi o metri, come si scrivono sulla scheda
     */
    public record Chosen(CatalogExercise exercise, int sets, String reps, int restSeconds) {
    }

    /** Una scheda della settimana scritta. */
    public record ChosenCard(GymSkeleton.Kind kind, List<DayOfWeek> days, List<Chosen> exercises) {
    }

    /**
     * I primi {@value #HOW_MANY} candidati di uno spazio, il più adatto prima.
     *
     * @param used gli esercizi già messi in altri spazi della settimana: si evitano finché c'è un'alternativa
     */
    public List<CatalogExercise> forSlot(GymSkeleton.Slot slot, GymNeeds needs, Set<String> used) {
        List<CatalogExercise> fitting = fitting(slot, needs);
        // Lo spazio della disciplina non ha uno schema, e Map.of non accetta una chiave nulla.
        List<Pattern> alternatives = slot.pattern() == null ? List.of() : INSTEAD.getOrDefault(slot.pattern(), List.of());
        for (Pattern instead : alternatives) {
            if (!fitting.isEmpty()) {
                break;
            }
            fitting = fitting(new GymSkeleton.Slot(instead, slot.role(), slot.discipline(), slot.sets(), slot.reps(),
                    slot.restSeconds(), slot.lightLegsOnly()), needs);
        }
        List<CatalogExercise> fresh = fitting.stream().filter(exercise -> !used.contains(exercise.id())).toList();
        List<CatalogExercise> pool = fresh.isEmpty() ? fitting : fresh;
        Map<String, Integer> order = new java.util.HashMap<>();
        for (int i = 0; i < catalog.all().size(); i++) {
            order.put(catalog.all().get(i).id(), i);
        }
        return pool.stream()
                .sorted(Comparator.comparingDouble((CatalogExercise exercise) -> -score(exercise, slot, needs))
                        .thenComparingInt(exercise -> order.get(exercise.id())))
                .limit(HOW_MANY)
                .toList();
    }

    /**
     * La settimana con il primo candidato di ogni spazio: il ripiego senza modello (passo F), e la proposta di
     * partenza. Uno spazio senza candidati - una tirata verticale a casa senza sbarra - si toglie.
     */
    public List<ChosenCard> firstChoice(GymNeeds needs) {
        Set<String> used = new HashSet<>();
        List<ChosenCard> cards = new ArrayList<>();
        for (GymSkeleton.Card card : GymSkeleton.of(needs)) {
            List<Chosen> chosen = new ArrayList<>();
            Set<String> today = new HashSet<>();
            for (GymSkeleton.Slot slot : card.slots()) {
                Set<String> avoid = new HashSet<>(used);
                avoid.addAll(today);
                List<CatalogExercise> candidates = forSlot(slot, needs, avoid).stream()
                        .filter(exercise -> !today.contains(exercise.id()))
                        .toList();
                if (candidates.isEmpty()) {
                    continue;
                }
                CatalogExercise first = candidates.get(0);
                today.add(first.id());
                chosen.add(new Chosen(first, slot.sets(), slot.dose(first), slot.restSeconds()));
            }
            used.addAll(today);
            cards.add(new ChosenCard(card.kind(), card.days(), List.copyOf(chosen)));
        }
        return List.copyOf(cards);
    }

    private List<CatalogExercise> fitting(GymSkeleton.Slot slot, GymNeeds needs) {
        List<CatalogExercise> fitting = new ArrayList<>();
        for (CatalogExercise exercise : catalog.all()) {
            if (fits(exercise, slot, needs)) {
                fitting.add(exercise);
            }
        }
        return fitting;
    }

    /** Se l'esercizio può riempire lo spazio, per questo atleta. */
    static boolean fits(CatalogExercise exercise, GymSkeleton.Slot slot, GymNeeds needs) {
        if (exercise.retired() || needs.excluded().contains(exercise.id())) {
            return false;
        }
        // Lo spazio della disciplina: un esercizio che la serve, non un principale (quelli li hanno gia' gli spazi
        // dello schema) e non il core, che ha il suo spazio.
        if (slot.pattern() != null ? exercise.pattern() != slot.pattern()
                : !exercise.serves().contains(slot.discipline()) || exercise.role() == Role.MAIN
                        || exercise.pattern() == Pattern.CORE) {
            return false;
        }
        if (PLACES.indexOf(exercise.minPlace()) > PLACES.indexOf(needs.place())) {
            return false;
        }
        if (exercise.technique() > techniqueCap(needs)) {
            return false;
        }
        if (needs.avoidOverhead() && (exercise.pattern() == Pattern.VERTICAL_PUSH
                || exercise.pattern() == Pattern.VERTICAL_PULL || OVERHEAD.contains(exercise.id()))) {
            return false;
        }
        return !(slot.lightLegsOnly() && exercise.load() == ExerciseLoad.HEAVY_LEGS);
    }

    /**
     * La tecnica più alta per questa esperienza: un principiante comincia dalle macchine e dai movimenti semplici, chi
     * si allena da meno di due anni non fa ancora i sollevamenti olimpici, e chi rientra da una pausa nemmeno.
     */
    static int techniqueCap(GymNeeds needs) {
        int cap = switch (needs.experienceDecided()) {
            case BEGINNER -> 1;
            case UNDER_TWO_YEARS -> 2;
            case OVER_TWO_YEARS, COACH_DECIDES -> 3;
        };
        return needs.focusDecided() == GymFocus.COMING_BACK ? Math.min(cap, 2) : cap;
    }

    /** Quanto un esercizio è adatto allo spazio e all'atleta: più alto è meglio. */
    static double score(CatalogExercise exercise, GymSkeleton.Slot slot, GymNeeds needs) {
        double score = 0;
        int total = needs.disciplines().values().stream().mapToInt(Integer::intValue).sum();
        if (slot.discipline() != null) {
            // Nello spazio della disciplina conta quanto l'esercizio e' suo: la slitta e' dell'Hyrox, un affondo di
            // tutti. Il peso delle altre discipline qui non entra: con tre corse e due Hyrox vincevano gli affondi.
            score += 3.0 / exercise.serves().size();
        } else if (total > 0) {
            int served = 0;
            for (SportType sport : exercise.serves()) {
                served += needs.disciplines().getOrDefault(sport, 0);
            }
            score += 3.0 * served / total;
        }
        if (needs.goalSport() != null && exercise.serves().contains(needs.goalSport())) {
            score += 1;
        }
        if (needs.withALoad().contains(exercise.id())) {
            score += 2;
        }
        if (exercise.role() == slot.role()) {
            score += 1;
        }
        if (needs.experienceDecided() == GymExperience.BEGINNER && exercise.technique() == 1) {
            score += 1;
        }
        return score;
    }
}
