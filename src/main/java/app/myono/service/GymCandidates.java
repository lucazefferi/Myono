package app.myono.service;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogExercise.Pattern;
import app.myono.dto.CatalogExercise.Role;
import app.myono.dto.GymNeeds;
import app.myono.model.ExerciseLoad;
import app.myono.model.GymExperience;
import app.myono.model.GymFocus;
import app.myono.model.GymPlace;
import app.myono.model.SportType;

/**
 * I candidati di ogni spazio dello scheletro, e la settimana scritta con il primo di ognuno: i passi D e F del piano
 * (04/10, `docs/lavoro/CATALOGO-ESERCIZI.md` §6). Tutto in memoria, sul catalogo: nessuna query, nessun modello.
 *
 * <p><b>Il filtro</b>: lo schema dello spazio (o, per lo spazio della disciplina, un esercizio che la serve e non è un
 * principale); il luogo dell'atleta; la tecnica non sopra la sua esperienza; niente di escluso dalle sue parole; niente
 * sopra la testa per una spalla da proteggere; niente gambe pesanti dove lo spazio non le vuole.
 *
 * <p><b>L'ordine</b>: le discipline dell'atleta che l'esercizio serve, pesate sulle sedute di ognuna (chi corre
 * quaranta chilometri e nuota una volta ha soprattutto esercizi da corridore); un esercizio chiesto con le sue parole;
 * uno già fatto con un carico (la continuità); il ruolo giusto per lo spazio; la tecnica più semplice per un principiante; e a pari merito il più
 * comune del suo schema, che il catalogo mette prima. Lo stesso esercizio in due giorni della settimana no, finché c'è
 * un altro candidato.
 *
 * <p>Il passo E - il modello che sceglie fra i quattro, con il perché - lo fa {@link GymPlanFromCatalog} su
 * {@link #week}; senza modello (spento, budget finito, risposta illeggibile) la settimana è {@link #pick} senza
 * scelta, cioè il primo candidato di ogni spazio.
 */
@Component
public class GymCandidates {

    /** Quanti candidati per spazio: abbastanza per scegliere, pochi per un prompt corto (§6, passo E). */
    public static final int HOW_MANY = 4;

    /**
     * Gli esercizi che portano il braccio sopra la testa fuori dalle spinte e dalle tirate verticali: si tolgono con
     * quelle a chi ha una spalla da proteggere. Chi aggiunge al catalogo un esercizio sopra la testa con un altro
     * schema lo scrive qui: dal 10/10 gli strappi, lo slancio, l'overhead squat e i movimenti del CrossFit che finiscono
     * a braccia tese sopra la testa, e i toes to bar, appesi alla sbarra come il sollevamento delle gambe. E dal 10/10 (2)
     * le estensioni dei tricipiti sopra la testa e lo slam con la palla medica: la spalla in flessione completa sotto
     * carico, che il protocollo per il dolore subacromiale toglie nella prima fase. Il burpee no: le braccia salgono solo
     * nel salto, senza carico. E dal 24/11 i nuovi di RepDB con le stesse ragioni: gli strappi e la girata e spinta con
     * due kettlebell e il muscle snatch, i trasporti e la tenuta sopra la testa, i due affondi con la spinta, il
     * windmill e le estensioni con il kettlebell; appesi, la sospensione agli anelli e l'L-sit alla sbarra; lo slam con
     * le corde, come quello con la palla medica; e l'halo, che non arriva a braccia tese ma gira attorno alla testa con
     * il gomito sopra la spalla. Che un nome che lo dice non manchi da qui lo guarda
     * {@code AGymWeekIsWrittenLikeATrainerWouldTest}.
     */
    static final Set<String> OVERHEAD = Set.of("Kettlebell_Thruster", "Clean_and_Press", "own_wall_ball",
            "Kettlebell_Turkish_Get-Up_Squat_style", "Hanging_Leg_Raise", "own_dead_hang", "own_skierg",
            "Push_Press", "Clean_and_Jerk", "Snatch", "Power_Snatch", "Hang_Snatch", "Overhead_Squat",
            "Snatch_Balance", "own_thruster", "own_devil_press", "own_dumbbell_snatch",
            "own_dumbbell_clean_to_overhead", "own_american_swing", "own_overhead_walking_lunge",
            "own_toes_to_bar", "Cable_Rope_Overhead_Triceps_Extension", "Standing_Dumbbell_Triceps_Extension",
            "One-Arm_Medicine_Ball_Slam", "double-kettlebell-clean-and-press", "double-kettlebell-swing-snatch",
            "double-kettlebell-dead-split-snatch", "muscle-snatch", "kettlebell-overhead-carry",
            "double-kettlebell-overhead-carry", "double-db-overhead-carry", "kettlebell-overhead-hold",
            "kettlebell-lunge-press", "kettlebell-offset-reverse-lunge-and-press", "kettlebell-windmills",
            "kettlebell-overhead-tricep-extension", "ring-dead-hang", "hanging-l-sit", "battle-rope-double-slam",
            "kettlebell-halo");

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
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public ChosenCard {
            days = days == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(days));
            exercises = exercises == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(exercises));
        }
    }

    /** Uno spazio e i suoi candidati, il più adatto prima: mai vuoto. */
    public record SlotCandidates(GymSkeleton.Slot slot, List<CatalogExercise> candidates) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public SlotCandidates {
            candidates = candidates == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(candidates));
        }
    }

    /** Una scheda dello scheletro con i candidati di ogni spazio: quello fra cui il modello sceglie (passo E). */
    public record CardCandidates(GymSkeleton.Kind kind, List<DayOfWeek> days, List<SlotCandidates> slots) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public CardCandidates {
            days = days == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(days));
            slots = slots == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(slots));
        }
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
        // Gli esercizi chiesti dall'atleta tornano quando sono stati usati tutti: si alternano invece di lasciare il posto
        // a uno che non ha chiesto (14/10, «alzate laterali con e senza cavo», alternate: manubri, cavi, manubri).
        if (pool.stream().noneMatch(exercise -> needs.preferred().contains(exercise.id()))) {
            List<CatalogExercise> withAsked = new ArrayList<>(pool);
            fitting.stream().filter(exercise -> needs.preferred().contains(exercise.id()))
                    .forEach(withAsked::add);
            pool = withAsked;
        }
        // L'ordinamento è stabile e pool è nell'ordine del file: a pari punteggio il più comune, senza una mappa delle
        // posizioni ricostruita a ogni spazio (scan del ramo, 05/10).
        return pool.stream()
                .sorted(Comparator.comparingDouble((CatalogExercise exercise) -> -score(exercise, slot, needs)))
                .limit(HOW_MANY)
                .toList();
    }

    /**
     * La settimana con i candidati di ogni spazio. Gli esercizi già usati - negli spazi prima, nei giorni prima -
     * si contano sul primo candidato, quello del ripiego: il modello che ne sceglie un altro non sposta i candidati
     * degli spazi dopo, e lo stesso esercizio due volte nella stessa scheda lo toglie chi sceglie ({@link #pick}).
     * Uno spazio senza candidati - una tirata verticale a casa senza sbarra - si toglie.
     */
    public List<CardCandidates> week(GymNeeds needs) {
        Set<String> used = new HashSet<>();
        List<CardCandidates> cards = new ArrayList<>();
        for (GymSkeleton.Card card : GymSkeleton.of(needs)) {
            List<SlotCandidates> slots = new ArrayList<>();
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
                today.add(candidates.get(0).id());
                slots.add(new SlotCandidates(slot, candidates));
            }
            used.addAll(today);
            cards.add(new CardCandidates(card.kind(), card.days(), List.copyOf(slots)));
        }
        return List.copyOf(cards);
    }

    /**
     * La scheda con gli id scelti, uno per spazio nell'ordine degli spazi: un id che non è fra i candidati del suo
     * spazio, o che la scheda ha già, prende il primo candidato libero (§6, passo E: il server non crede alla
     * risposta). Uno spazio senza scelta, lo stesso.
     *
     * @param picks gli id della risposta, anche meno degli spazi o nulli
     */
    public static ChosenCard pick(CardCandidates card, List<String> picks) {
        List<Chosen> chosen = new ArrayList<>();
        Set<String> today = new HashSet<>();
        for (int index = 0; index < card.slots().size(); index++) {
            SlotCandidates slot = card.slots().get(index);
            String asked = index < picks.size() ? picks.get(index) : null;
            CatalogExercise exercise = slot.candidates().stream()
                    .filter(candidate -> candidate.id().equals(asked) && !today.contains(candidate.id()))
                    .findFirst()
                    .or(() -> slot.candidates().stream().filter(candidate -> !today.contains(candidate.id())).findFirst())
                    .orElse(null);
            if (exercise == null) {
                // Tutti i candidati sono gia' nella scheda, scelti dal modello negli spazi prima: uno spazio in meno,
                // non un esercizio due volte.
                continue;
            }
            today.add(exercise.id());
            chosen.add(new Chosen(exercise, slot.slot().sets(), slot.slot().dose(exercise), slot.slot().rest(exercise)));
        }
        return new ChosenCard(card.kind(), card.days(), List.copyOf(chosen));
    }

    /**
     * Gli esercizi che possono prendere il posto di questo su una scheda: «Sostituisci» (§8, lotto 4), calcolati qui e
     * senza modello. Lo stesso schema di movimento, contati allo stesso modo (ripetizioni, secondi o metri: la
     * sostituzione tiene le ripetizioni, e un plank sostituito con un dead bug restava «30-45"» - scan del ramo,
     * 05/10), non ritirati; prima quelli che si fanno dove si fa lui (il luogo dell'atleta la scheda non lo sa) e con
     * una tecnica non più difficile, poi quelli dello stesso ruolo, e a pari merito il più comune, che il catalogo
     * mette prima. Al più {@value #HOW_MANY}; niente per un id che il catalogo non conosce, e niente per chi è il
     * solo del suo movimento contato così (il sollevamento del sandbag, il solo trasporto a ripetizioni; il farmer's walk
     * lo era fino al 24/11, quando sono arrivati quello con i kettlebell e i trasporti sopra la testa).
     */
    public List<CatalogExercise> similarTo(String catalogId) {
        CatalogExercise exercise = catalog.find(catalogId).orElse(null);
        if (exercise == null) {
            return List.of();
        }
        return catalog.all().stream()
                .filter(other -> !other.retired() && !other.id().equals(exercise.id())
                        && other.pattern() == exercise.pattern() && other.dose() == exercise.dose())
                .sorted(Comparator.comparingInt((CatalogExercise other) ->
                                PLACES.indexOf(other.minPlace()) <= PLACES.indexOf(exercise.minPlace())
                                        && other.technique() <= exercise.technique() ? 0 : 1)
                        .thenComparingInt(other -> other.role() == exercise.role() ? 0 : 1))
                .limit(HOW_MANY)
                .toList();
    }

    /**
     * Tutti gli esercizi che possono prendere il posto di questo, oltre ai simili (25/11, il catalogo con i filtri in
     * «Sostituisci»: «O cerca fra tutti»): quelli contati allo stesso modo - ripetizioni, secondi o metri, perché la
     * sostituzione tiene le serie e i recuperi della carta - non ritirati, e non lui. Qualunque schema: chi cerca fra tutti
     * sceglie da sé, i filtri del foglio partono dalla sua zona e dal suo tipo. Nell'ordine del catalogo; niente per un id
     * che il catalogo non conosce.
     */
    public List<CatalogExercise> countedAlike(String catalogId) {
        CatalogExercise exercise = catalog.find(catalogId).orElse(null);
        if (exercise == null) {
            return List.of();
        }
        return catalog.all().stream()
                .filter(other -> !other.retired() && !other.id().equals(exercise.id()) && other.dose() == exercise.dose())
                .toList();
    }

    /** Se un esercizio può prendere il posto di un altro: uno dei simili, o uno contato allo stesso modo. */
    public boolean canReplace(String catalogId, String withId) {
        return withId != null && countedAlike(catalogId).stream().anyMatch(other -> other.id().equals(withId));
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
        // Chiesto dall'atleta con le sue parole («mi piace lo stacco»): pesa piu' dello sport, perché e' la sua scheda.
        // Pesava quanto lo sport, e per chi corre un Y-T-W che «serve la corsa» pareggiava con l'alzata laterale ai cavi
        // chiesta per nome, e passava prima (14/10).
        if (needs.preferred().contains(exercise.id())) {
            score += 4;
        }
        if (exercise.role() == slot.role()) {
            score += 1;
        }
        if (needs.experienceDecided() == GymExperience.BEGINNER && exercise.technique() == 1) {
            score += 1;
        }
        // Un lato alla volta (05/10): fuori dallo spazio a una gamba, a pari merito viene prima il gemello a due lati.
        // Il tempo contato dallo scheletro resta vero, e il lavoro a un lato sta nel suo spazio. Mezzo punto: non batte
        // il ruolo né lo sport. Lo spazio della disciplina no: lì un ponte a una gamba per chi corre è quello che serve.
        if (exercise.unilateral() && slot.discipline() == null && slot.pattern() != Pattern.SINGLE_LEG) {
            score -= 0.5;
        }
        return score;
    }
}
