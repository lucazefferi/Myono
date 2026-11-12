package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;

import app.myono.dto.CatalogExercise;
import app.myono.event.UnreadExercisesSeen;
import app.myono.model.BodyArea;
import app.myono.model.CatalogLinkedBy;
import app.myono.model.ExerciseLoad;
import app.myono.model.GymFocus;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.repository.TrainingPlanExerciseRepository;
import app.myono.service.SessionLoads.Shape;

/**
 * Che scheda è una scheda dell'atleta (Luca, 02/11: «la creazione del piano di allenamento riconosce le schede già
 * caricate dall'utente, le identifica i distretti muscolari colpiti e che tipo di schede sono»; `docs/lavoro/DA-FARE.md`
 * §65, passo 1): la forma dalle serie per lato, lo scopo dalle ripetizioni, e l'etichetta che il modulo mostrerà - senza
 * una soglia, nelle due lingue.
 */
class ACardSaysWhatItIsTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());

    private static final ReloadableResourceBundleMessageSource MESSAGES = messages();

    private TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), UUID.randomUUID(), "Scheda");

    private static ReloadableResourceBundleMessageSource messages() {
        ReloadableResourceBundleMessageSource source = new ReloadableResourceBundleMessageSource();
        source.setBasename("file:" + Path.of("src/main/resources/messages").toString().replace('\\', '/'));
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    /** Un esercizio del catalogo, letto come lo legge l'app quando lo si sceglie. */
    private void linked(String catalogId, int sets, String reps) {
        CatalogExercise found = CATALOG.find(catalogId).orElseThrow();
        TrainingPlanExercise exercise = plan.addExercise(UUID.randomUUID(), found.nameIt(), null);
        exercise.linkToCatalog(catalogId, CatalogLinkedBy.CHOICE);
        exercise.read(found.nameIt(), found.load(), null);
        sets(exercise, sets, reps);
    }

    /** Un esercizio scritto a mano: la lettura del nome, o niente se non è ancora letto. */
    private void typed(String name, ExerciseLoad read, int sets, String reps) {
        TrainingPlanExercise exercise = plan.addExercise(UUID.randomUUID(), name, null);
        if (read != null) {
            exercise.read(name, read, null);
        }
        sets(exercise, sets, reps);
    }

    private static void sets(TrainingPlanExercise exercise, int sets, String reps) {
        sets(exercise, sets, reps, 90);
    }

    private static void sets(TrainingPlanExercise exercise, int sets, String reps, int rest) {
        for (int i = 0; i < sets; i++) {
            exercise.addSet(UUID.randomUUID(), reps, new BigDecimal("40"), (short) rest);
        }
    }

    private SessionLoads.Card card() {
        return SessionLoads.cardOf(plan.getExercises(), CATALOG);
    }

    /** L'etichetta come la comporrà il modulo, dalle tre chiavi. */
    private static String label(SessionLoads.Card card, Locale locale) {
        List<String> parts = new ArrayList<>();
        if (card.shapeKey() != null) {
            parts.add(MESSAGES.getMessage(card.shapeKey(), null, locale));
        }
        if (card.focusKey() != null) {
            parts.add(MESSAGES.getMessage(card.focusKey(), null, locale));
        }
        parts.add(MESSAGES.getMessage("plan.exerciseCount", new Object[] {card.exercises()}, locale));
        return String.join(" · ", parts);
    }

    @Test
    @DisplayName("gambe: squat e stacco da cinque, leg extension e polpacci - «Gambe · Forza · 4 esercizi»")
    void legs() {
        linked("Barbell_Squat", 5, "5");
        linked("Romanian_Deadlift", 4, "5");
        linked("Leg_Extensions", 3, "12");
        linked("Standing_Calf_Raises", 3, "15");
        SessionLoads.Card card = card();
        assertThat(card.shape()).isEqualTo(Shape.LEGS);
        assertThat(card.focus()).as("la mediana dei multiarticolari, non delle serie di polpacci")
                .isEqualTo(GymFocus.STRENGTH);
        assertThat(label(card, Locale.ITALIAN)).isEqualTo("Gambe · Forza · 4 esercizi");
        assertThat(label(card, Locale.ENGLISH)).isEqualTo("Legs · Strength · 4 exercises");
        assertThat(card.load().heavy(SessionLoads.Region.LOWER)).as("il carico è quello di sempre").isTrue();
        assertThat(card.heavy()).as("squat e leg extension sui quadricipiti").isTrue();
        assertThat(card.heavyOn()).containsExactly(BodyArea.QUADS);
    }

    @Test
    @DisplayName("spinta: panca, lento, alzate laterali e push down da dieci - «Spinta · Massa»")
    void pushDay() {
        linked("Barbell_Bench_Press_-_Medium_Grip", 4, "10");
        linked("Dumbbell_Shoulder_Press", 3, "10");
        linked("Side_Lateral_Raise", 3, "12");
        linked("Triceps_Pushdown", 3, "12");
        SessionLoads.Card card = card();
        assertThat(card.shape()).isEqualTo(Shape.PUSH);
        assertThat(card.focus()).isEqualTo(GymFocus.HYPERTROPHY);
        assertThat(label(card, Locale.ITALIAN)).isEqualTo("Spinta · Massa · 4 esercizi");
    }

    @Test
    @DisplayName("trazione: trazioni, rematore e curl, con un'alzata per le spalle - «Trazione»")
    void pullDay() {
        linked("Pullups", 4, "6");
        linked("Bent_Over_Barbell_Row", 4, "8");
        linked("Barbell_Curl", 3, "10");
        linked("Side_Lateral_Raise", 2, "15");
        assertThat(card().shape()).as("undici serie su tredici tirano").isEqualTo(Shape.PULL);
    }

    @Test
    @DisplayName("parte alta: spinte e tirate alla pari - «Parte alta»")
    void upper() {
        linked("Barbell_Bench_Press_-_Medium_Grip", 4, "10");
        linked("Bent_Over_Barbell_Row", 4, "10");
        linked("Standing_Military_Press", 3, "12");
        linked("Wide-Grip_Lat_Pulldown", 3, "12");
        SessionLoads.Card card = card();
        assertThat(card.shape()).isEqualTo(Shape.UPPER);
        assertThat(label(card, Locale.ITALIAN)).isEqualTo("Parte alta · Massa · 4 esercizi");
    }

    @Test
    @DisplayName("total body: squat, panca, stacco e trazioni; un esercizio di braccia in una scheda di gambe non lo fa")
    void fullBody() {
        linked("Barbell_Squat", 3, "10");
        linked("Barbell_Bench_Press_-_Medium_Grip", 3, "10");
        linked("Romanian_Deadlift", 3, "10");
        linked("Pullups", 3, "10");
        linked("Plank", 3, "40″");
        SessionLoads.Card card = card();
        assertThat(card.shape()).isEqualTo(Shape.FULL);
        assertThat(card.focus()).as("il plank a tempo è core, non fiato").isEqualTo(GymFocus.HYPERTROPHY);
        assertThat(label(card, Locale.ITALIAN)).isEqualTo("Total body · Massa · 5 esercizi");

        plan = new TrainingPlan(UUID.randomUUID(), UUID.randomUUID(), "Gambe e un curl");
        linked("Barbell_Squat", 4, "8");
        linked("Barbell_Lunge", 4, "10");
        linked("Leg_Extensions", 3, "12");
        linked("Lying_Leg_Curls", 3, "12");
        linked("Barbell_Curl", 3, "10");
        assertThat(card().shape()).as("tre serie di curl su diciassette sono un complemento").isEqualTo(Shape.LEGS);
    }

    @Test
    @DisplayName("scritti a mano: contano per il distretto letto dal nome, e il busto non dice da che parte lavora")
    void handTypedNames() {
        typed("Panca alla mia macchina", ExerciseLoad.UPPER, 4, "8");
        typed("Spinte con i miei manubri", ExerciseLoad.UPPER, 4, "8");
        typed("Croci col mio elastico", ExerciseLoad.UPPER, 3, "12");
        assertThat(card().shape()).as("tre spinte per nome, ma senza catalogo: parte alta, mai spinta")
                .isEqualTo(Shape.UPPER);

        typed("Affondi col mio sacco", ExerciseLoad.HEAVY_LEGS, 4, "8");
        typed("Pressa della mia palestra", ExerciseLoad.HEAVY_LEGS, 4, "8");
        assertThat(card().shape()).as("otto serie di gambe su diciannove").isEqualTo(Shape.FULL);
    }

    @Test
    @DisplayName("tenuta: slitta a metri e vogatore a tempo, o ripetizioni alte - «Tenuta»")
    void conditioning() {
        linked("Sled_Push", 4, "25 m");
        linked("Rowing_Stationary", 4, "60″");
        linked("Goblet_Squat", 3, "10");
        SessionLoads.Card card = card();
        assertThat(card.focus()).as("otto serie su undici sono fiato").isEqualTo(GymFocus.CONDITIONING);
        assertThat(card.shape()).as("le gambe dello squat: il fiato non sposta la forma").isEqualTo(Shape.LEGS);
        assertThat(label(card, Locale.ITALIAN)).isEqualTo("Gambe · Tenuta · 3 esercizi");

        plan = new TrainingPlan(UUID.randomUUID(), UUID.randomUUID(), "Circuito");
        typed("Wall ball", ExerciseLoad.HEAVY_LEGS, 3, "20");
        typed("Burpee al mio box", ExerciseLoad.CONDITIONING, 3, "30 s");
        typed("Thruster col mio bilanciere", ExerciseLoad.HEAVY_LEGS, 3, "15");
        assertThat(card().focus()).as("la mediana dei multiarticolari è oltre le dodici")
                .isEqualTo(GymFocus.CONDITIONING);

        plan = new TrainingPlan(UUID.randomUUID(), UUID.randomUUID(), "Corda e panca");
        typed("Corda della mia palestra", ExerciseLoad.OTHER, 4, "60″");
        typed("Panca alla mia macchina", ExerciseLoad.UPPER, 2, "8");
        assertThat(card().focus()).as("i secondi scritti a mano sono quattro serie su sei")
                .isEqualTo(GymFocus.CONDITIONING);
    }

    @Test
    @DisplayName("non ancora letti: contano fra gli esercizi, si nominano, e non spostano forma né scopo")
    void unreadExercises() {
        linked("Barbell_Bench_Press_-_Medium_Grip", 4, "5");
        typed("Pistol squat al bosu", null, 4, "8");
        typed("Panca Larsen", null, 4, "8");
        SessionLoads.Card card = card();
        assertThat(card.exercises()).isEqualTo(3);
        assertThat(card.load().notYetRead()).containsExactly("Pistol squat al bosu", "Panca Larsen");
        assertThat(card.shape()).as("solo la panca è letta").isEqualTo(Shape.PUSH);
        assertThat(card.focus()).isEqualTo(GymFocus.STRENGTH);

        plan = new TrainingPlan(UUID.randomUUID(), UUID.randomUUID(), "Tutta da leggere");
        typed("Pistol squat al bosu", null, 4, "8");
        SessionLoads.Card unread = card();
        assertThat(unread.shape()).isNull();
        assertThat(unread.focus()).isNull();
        assertThat(label(unread, Locale.ITALIAN)).as("solo quello che si sa").isEqualTo("1 esercizio");

        plan = new TrainingPlan(UUID.randomUUID(), UUID.randomUUID(), "Con una riga appena aggiunta");
        linked("Barbell_Curl", 3, "10");
        typed(TrainingPlanService.NEW_EXERCISE_NAME, null, 3, "20");
        SessionLoads.Card adding = card();
        assertThat(adding.load().notYetRead()).as("la riga nuova non si chiede di leggerla").isEmpty();
        assertThat(adding.focus()).as("ma le sue serie non sono la scheda").isEqualTo(GymFocus.HYPERTROPHY);
        assertThat(adding.exercises()).isEqualTo(2);
    }

    @Test
    @DisplayName("le ripetizioni di Luca: fino a 8 forza, da 9 a 12 massa, oltre tenuta")
    void lucasReps() {
        assertThat(focusWithReps("8")).isEqualTo(GymFocus.STRENGTH);
        assertThat(focusWithReps("9")).isEqualTo(GymFocus.HYPERTROPHY);
        assertThat(focusWithReps("12")).isEqualTo(GymFocus.HYPERTROPHY);
        assertThat(focusWithReps("13")).isEqualTo(GymFocus.CONDITIONING);
    }

    private GymFocus focusWithReps(String reps) {
        plan = new TrainingPlan(UUID.randomUUID(), UUID.randomUUID(), reps);
        linked("Barbell_Squat", 4, reps);
        linked("Barbell_Bench_Press_-_Medium_Grip", 4, reps);
        return card().focus();
    }

    @Test
    @DisplayName("a corpo libero è tenuta: piegamenti, trazioni e dip da otto non sono forza")
    void bodyweightIsConditioning() {
        linked("Pushups", 3, "8");
        linked("Pullups", 3, "8");
        linked("Dips_-_Triceps_Version", 3, "8");
        linked("Barbell_Squat", 3, "8");
        assertThat(card().focus()).as("nove serie su dodici a corpo libero").isEqualTo(GymFocus.CONDITIONING);
    }

    @Test
    @DisplayName("senza ripetizioni decide il recupero: oltre 150 secondi forza, sotto 90 tenuta, in mezzo massa")
    void restWithoutReps() {
        assertThat(focusWithRest(180)).isEqualTo(GymFocus.STRENGTH);
        assertThat(focusWithRest(150)).isEqualTo(GymFocus.HYPERTROPHY);
        assertThat(focusWithRest(90)).isEqualTo(GymFocus.HYPERTROPHY);
        assertThat(focusWithRest(60)).isEqualTo(GymFocus.CONDITIONING);
    }

    private GymFocus focusWithRest(int rest) {
        plan = new TrainingPlan(UUID.randomUUID(), UUID.randomUUID(), "Recupero " + rest);
        CatalogExercise squat = CATALOG.find("Barbell_Squat").orElseThrow();
        TrainingPlanExercise exercise = plan.addExercise(UUID.randomUUID(), squat.nameIt(), null);
        exercise.linkToCatalog(squat.id(), CatalogLinkedBy.CHOICE);
        exercise.read(squat.nameIt(), squat.load(), null);
        sets(exercise, 4, "max", rest);
        return card().focus();
    }

    @Test
    @DisplayName("pesante con due esercizi sullo stesso distretto; uno per distretto no, e due di addominali nemmeno")
    void heavyIsTwoOnOneArea() {
        linked("Barbell_Squat", 4, "8");
        linked("Barbell_Bench_Press_-_Medium_Grip", 4, "8");
        linked("Bent_Over_Barbell_Row", 4, "8");
        linked("Plank", 3, "40″");
        linked("Dead_Bug", 3, "10");
        assertThat(card().heavy()).as("quadricipiti, petto, schiena: uno ciascuno; il core non conta").isFalse();

        linked("Incline_Dumbbell_Press", 3, "10");
        assertThat(card().heavy()).isTrue();
        assertThat(card().heavyOn()).containsExactly(BodyArea.CHEST);

        plan = new TrainingPlan(UUID.randomUUID(), UUID.randomUUID(), "Gambe a mano");
        typed("Affondi col mio sacco", ExerciseLoad.HEAVY_LEGS, 4, "8");
        typed("Pressa della mia palestra", ExerciseLoad.HEAVY_LEGS, 4, "8");
        assertThat(card().heavy()).as("due esercizi letti come gambe").isTrue();
        assertThat(card().heavyOn()).as("il distretto non si sa").isEmpty();
    }

    @Test
    @DisplayName("ogni scheda che scrive Myono si riconosce per quello che è")
    void hybrxCardsReadBack() {
        Map<GymSkeleton.Kind, Shape> expected = Map.ofEntries(Map.entry(GymSkeleton.Kind.FULL_A, Shape.FULL),
                Map.entry(GymSkeleton.Kind.FULL_B, Shape.FULL), Map.entry(GymSkeleton.Kind.FULL_C, Shape.FULL),
                Map.entry(GymSkeleton.Kind.UPPER, Shape.UPPER), Map.entry(GymSkeleton.Kind.LOWER, Shape.LEGS),
                Map.entry(GymSkeleton.Kind.LEGS, Shape.LEGS), Map.entry(GymSkeleton.Kind.PUSH, Shape.PUSH),
                Map.entry(GymSkeleton.Kind.PULL, Shape.PULL), Map.entry(GymSkeleton.Kind.CHEST, Shape.PUSH),
                Map.entry(GymSkeleton.Kind.BACK, Shape.PULL), Map.entry(GymSkeleton.Kind.SHOULDERS, Shape.PUSH),
                Map.entry(GymSkeleton.Kind.ARMS, Shape.UPPER));
        assertThat(expected.keySet()).as("ogni seduta dello scheletro ha la sua forma attesa")
                .containsExactlyInAnyOrder(GymSkeleton.Kind.values());
        for (GymSkeleton.Kind kind : GymSkeleton.Kind.values()) {
            plan = new TrainingPlan(UUID.randomUUID(), UUID.randomUUID(), kind.name());
            for (CatalogExercise.Pattern pattern : kind.patterns()) {
                CatalogExercise first = CATALOG.all().stream()
                        .filter(exercise -> exercise.pattern() == pattern && !exercise.retired())
                        .findFirst().orElseThrow();
                linked(first.id(), 3, "8");
            }
            assertThat(card().shape()).as(kind.name()).isEqualTo(expected.get(kind));
        }
    }

    @Test
    @DisplayName("una lettura sola per tutte le schede, nell'ordine dato, e il carico di prima è lo stesso")
    void oneQueryForAllTheCards() {
        UUID athlete = UUID.randomUUID();
        TrainingPlan legs = new TrainingPlan(UUID.randomUUID(), athlete, "Gambe");
        plan = legs;
        linked("Barbell_Squat", 5, "5");
        TrainingPlan push = new TrainingPlan(UUID.randomUUID(), athlete, "Spinta");
        plan = push;
        linked("Barbell_Bench_Press_-_Medium_Grip", 4, "8");
        typed("Panca Larsen", null, 3, "8");
        UUID empty = UUID.randomUUID();

        TrainingPlanExerciseRepository exercises = mock(TrainingPlanExerciseRepository.class);
        List<TrainingPlanExercise> all = new ArrayList<>(legs.getExercises());
        all.addAll(push.getExercises());
        when(exercises.inPlansWithSets(eq(athlete), anyCollection())).thenReturn(all);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        SessionLoads loads = new SessionLoads(exercises, CATALOG, events);

        Map<UUID, SessionLoads.Card> cards = loads.ofCards(athlete, List.of(push.getId(), empty, legs.getId()));

        verify(exercises, times(1)).inPlansWithSets(eq(athlete), anyCollection());
        assertThat(cards.keySet()).containsExactly(push.getId(), empty, legs.getId());
        assertThat(cards.get(legs.getId()).shape()).isEqualTo(Shape.LEGS);
        assertThat(cards.get(push.getId()).shape()).isEqualTo(Shape.PUSH);
        assertThat(cards.get(empty).exercises()).as("una scheda che non è sua è vuota").isZero();
        verify(events).publishEvent(any(UnreadExercisesSeen.class));
        assertThat(loads.ofPlans(athlete, List.of(legs.getId())).get(legs.getId()))
                .isEqualTo(cards.get(legs.getId()).load());
    }
}
