package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogExercise.Muscle;
import app.myono.dto.CatalogExercise.Pattern;
import app.myono.dto.GymBrief;
import app.myono.dto.GymCard;
import app.myono.model.GymPlace;
import app.myono.model.BodyArea;
import app.myono.model.SportType;
import app.myono.service.GymCardCheck.Fault;
import app.myono.service.GymCardCheck.Reading;
import app.myono.service.GymCardCheck.Reason;
import app.myono.service.GymCardCheck.WeekRules;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The gym week of who also runs is balanced (28/12). Davide, from the testers: <i>«per corsa e palestra gli mette solo in
 * palestra pochissimo upper e quasi tutti esercizi di catena cinetica posteriore»</i>, and one of them had no exercise for the
 * quadriceps at all. The upper body has at least as many exercises as the legs, and at most half of the leg work is for the
 * glutes and the hamstrings: asked to the coach first, held by the server after.
 */
class AWeekOfARunnersGymIsBalancedTest {

    private static final GymCatalogue.Allowed ALLOWED = GymCatalogue.allowed(
            new ExerciseCatalog(app.myono.TestJson.mapper()).all(), GymPlace.FULL_GYM, EnumSet.noneOf(BodyArea.class), false);
    private static final GymCardCheck CHECK = new GymCardCheck(app.myono.TestJson.mapper());
    private static final GymBrief TWO = GymBrief.fromChat(2, 60, GymPlace.FULL_GYM, null);
    private static final WeekRules RUNNER = WeekRules.of(Set.of(SportType.RUNNING), null);

    private static final Set<Pattern> UPPER = EnumSet.of(Pattern.HORIZONTAL_PUSH, Pattern.CHEST_ISOLATION, Pattern.VERTICAL_PUSH,
            Pattern.SHOULDER_ISOLATION, Pattern.HORIZONTAL_PULL, Pattern.VERTICAL_PULL, Pattern.BICEPS, Pattern.TRICEPS);
    private static final Set<Pattern> LEGS = EnumSet.of(Pattern.SQUAT, Pattern.HINGE, Pattern.SINGLE_LEG,
            Pattern.KNEE_ISOLATION, Pattern.CALVES);

    /** The two cards of the tester: one for the back of the legs, and an upper card that trains it again. */
    private static final String[] TESTER = {card("Romanian_Deadlift", "smith-machine-hip-thrust", "Seated_Leg_Curl",
            "Hyperextensions_Back_Extensions", "Standing_Calf_Raises", "Plank"),
            card("Barbell_Bench_Press_-_Medium_Grip", "Seated_Cable_Rows", "glute-bridge", "Pull_Through")};

    private static final String UPPER_CARD = card("Barbell_Bench_Press_-_Medium_Grip", "Seated_Cable_Rows",
            "Dumbbell_Shoulder_Press", "Wide-Grip_Lat_Pulldown", "Barbell_Curl", "Triceps_Pushdown");

    private static String card(String... ids) {
        return "{\"name\":\"-\",\"exercises\":[" + Arrays.stream(ids).map(id -> "{\"id\":\"" + id
                + "\",\"sets\":3,\"reps\":\"8-10\",\"rest\":90,\"note\":\"\"}").collect(Collectors.joining(",")) + "]}";
    }

    private static Reading week(WeekRules rules, String said, String... cards) {
        return CHECK.read("{\"cards\":[" + String.join(",", cards) + "]" + (said.isEmpty() ? "" : "," + said) + "}", TWO).in(rules);
    }

    private static List<CatalogExercise> of(Reading reading) {
        return reading.sheets().stream().flatMap(sheet -> sheet.lines().stream())
                .map(line -> ALLOWED.find(line.id()).orElseThrow(() -> new AssertionError(line.id()))).toList();
    }

    /** The cards the athlete sees: balanced by the server and finished, each with the ids of its exercises. */
    private static List<List<CatalogExercise>> seen(Reading reading, GymBrief brief) {
        return CHECK.finish(CHECK.balanced(reading, ALLOWED), ALLOWED, brief, app.myono.model.SupportedLanguage.ITALIAN).stream()
                .map(card -> card.exercises().stream().map(one -> ALLOWED.find(one.catalogId()).orElseThrow()).toList()).toList();
    }

    private static List<CatalogExercise> legsOf(Reading reading) {
        return of(reading).stream().filter(one -> LEGS.contains(one.pattern())).toList();
    }

    private static long upperOf(Reading reading) {
        return of(reading).stream().filter(one -> UPPER.contains(one.pattern())).count();
    }

    private static boolean quads(CatalogExercise exercise) {
        return exercise.primaryMuscles().contains(Muscle.QUADRICEPS);
    }

    private static List<Reason> balance(Reading reading) {
        return CHECK.faults(reading, ALLOWED).stream().map(Fault::reason).filter(Reason::balance).toList();
    }

    @Test
    @DisplayName("le schede del tester: il coach deve cambiarne, e il server tiene la parte alta e i quadricipiti")
    void theTestersWeek() {
        Reading reading = week(RUNNER, "", TESTER);
        assertThat(legsOf(reading)).hasSize(7).noneMatch(AWeekOfARunnersGymIsBalancedTest::quads);
        assertThat(upperOf(reading)).isEqualTo(2);

        assertThat(balance(reading)).as("si chiede al coach").contains(Reason.BACK_OF_THE_LEGS_AGAIN, Reason.TOO_LITTLE_UPPER);

        assertThat(balance(CHECK.balanced(reading, ALLOWED))).isEmpty();
        List<List<CatalogExercise>> cards = seen(reading, TWO);
        List<CatalogExercise> week = cards.stream().flatMap(List::stream).toList();
        List<CatalogExercise> legs = week.stream().filter(one -> LEGS.contains(one.pattern())).toList();
        assertThat(week.stream().filter(one -> UPPER.contains(one.pattern())).count()).as("la parte alta almeno quanto le gambe")
                .isGreaterThanOrEqualTo(legs.size());
        assertThat(cards.get(0).get(0).id()).as("il primo di ogni scheda resta").isEqualTo("Romanian_Deadlift");
        assertThat(quads(cards.get(0).get(1))).as("i quadricipiti subito dopo, non in fondo").isTrue();
        assertThat(week).extracting(CatalogExercise::id).doesNotHaveDuplicates();
        assertThat(week.stream().filter(one -> of(reading).stream().noneMatch(had -> had.id().equals(one.id()))))
                .as("quello che mette il server si fa in palestra: una pressa, non lo squat sulla sedia")
                .isNotEmpty().allSatisfy(one -> assertThat(one.minPlace()).isIn(GymPlace.FULL_GYM, GymPlace.BASIC_GYM));
    }

    @Test
    @DisplayName("solo per chi fa anche uno sport delle gambe, e mai contro quello che ha chiesto")
    void onlyForWhoAlsoRuns() {
        assertThat(balance(week(WeekRules.NONE, "", TESTER))).as("chi fa solo palestra").isEmpty();
        assertThat(balance(week(WeekRules.of(Set.of(SportType.SWIMMING), null), "", TESTER))).as("il nuoto").isEmpty();
        assertThat(balance(week(RUNNER, "", TESTER[0]))).as("una scheda sola").isEmpty();
        assertThat(balance(week(RUNNER, "\"zones\":[\"LEGS\"]", TESTER))).as("schede per le gambe").isEmpty();
        assertThat(balance(week(RUNNER, "\"wanted\":[\"Romanian_Deadlift\"],\"closed\":[\"LEGS\"]", TESTER)))
                .as("«per le gambe solo lo stacco rumeno»").isEmpty();
        for (String said : List.of("vorrei più glutei", "Rinforzare un po' i femorali", "focus on the hamstrings")) {
            assertThat(WeekRules.of(Set.of(SportType.RUNNING), said).balanced()).as(said).isFalse();
        }
        for (String said : List.of("troppi glutei, voglio i quadricipiti", "niente hip thrust", "")) {
            assertThat(WeekRules.of(Set.of(SportType.RUNNING), said).balanced()).as(said).isTrue();
        }
        String all = "\"wanted\":[" + legsOf(week(RUNNER, "", TESTER)).stream().map(one -> "\"" + one.id() + "\"")
                .collect(Collectors.joining(",")) + "]";
        assertThat(balance(week(RUNNER, all, TESTER))).as("gli esercizi che ha chiesto restano tutti").isEmpty();
    }

    @Test
    @DisplayName("la parte alta c'è, ma niente per i quadricipiti: se ne chiede uno")
    void theQuadricepsAreAsked() {
        Reading reading = week(RUNNER, "", card("Plank", "Romanian_Deadlift", "Standing_Calf_Raises", "Seated_Calf_Raise"), UPPER_CARD);
        assertThat(CHECK.faults(reading, ALLOWED)).extracting(Fault::id, Fault::reason)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Romanian_Deadlift", Reason.BACK_OF_THE_LEGS_AGAIN));
    }

    @Test
    @DisplayName("glutei e femorali più di metà del lavoro di gambe: se ne cambia uno, anche con lo squat in scheda")
    void theBackOfTheLegsIsHalfAtMost() {
        String legs = card("Barbell_Squat", "Romanian_Deadlift", "smith-machine-hip-thrust", "Seated_Leg_Curl",
                "Standing_Calf_Raises");
        assertThat(balance(week(RUNNER, "", legs, UPPER_CARD))).as("tre su cinque").isEmpty();
        assertThat(balance(week(RUNNER, "", legs, UPPER_CARD.replace("]}", ",{\"id\":\"Pull_Through\",\"sets\":3,"
                + "\"reps\":\"8-10\",\"rest\":90,\"note\":\"\"}]}")))).as("quattro su sei")
                .containsExactly(Reason.BACK_OF_THE_LEGS_AGAIN);
    }

    @Test
    @DisplayName("il coach che rilegge il piano non può sbilanciarla: un cambio che la peggiora resta fuori, uno che la aggiusta entra")
    void theCoachCannotUnbalanceIt() {
        List<GymCard> balanced = finished(week(RUNNER, "", card("Barbell_Squat", "Romanian_Deadlift", "Leg_Extensions",
                "Seated_Leg_Curl"), UPPER_CARD));
        assertThat(swapped(balanced, new PlanReviewer.Swap(0, "Leg_Extensions", "smith-machine-hip-thrust")))
                .as("tre su quattro dietro").isNull();
        assertThat(swapped(balanced, new PlanReviewer.Swap(0, "Leg_Extensions", "Leg_Press"))).isNotNull();

        List<GymCard> tester = finished(week(WeekRules.NONE, "", TESTER));
        assertThat(swapped(tester, new PlanReviewer.Swap(0, "Seated_Leg_Curl", "Leg_Extensions")))
                .as("ancora sbilanciata, ma meno di prima").isNotNull();
    }

    private static List<GymCard> finished(Reading reading) {
        return CHECK.finish(reading, ALLOWED, TWO, app.myono.model.SupportedLanguage.ITALIAN);
    }

    private static List<GymCard> swapped(List<GymCard> cards, PlanReviewer.Swap swap) {
        return CHECK.swapped(cards, swap, ALLOWED, RUNNER, app.myono.model.SupportedLanguage.ITALIAN);
    }

    @Test
    @DisplayName("una settimana equilibrata non si tocca")
    void aBalancedWeekStays() {
        Reading reading = week(RUNNER, "", card("Barbell_Squat", "Romanian_Deadlift", "Leg_Press", "Standing_Calf_Raises", "Plank"),
                card("Barbell_Bench_Press_-_Medium_Grip", "Seated_Cable_Rows", "Dumbbell_Shoulder_Press", "Wide-Grip_Lat_Pulldown",
                        "Barbell_Curl"));
        assertThat(CHECK.faults(reading, ALLOWED)).isEmpty();
        assertThat(CHECK.balanced(reading, ALLOWED)).isEqualTo(reading);
    }

    @Test
    @DisplayName("mille settimane a caso di chi corre: dopo il server l'equilibrio c'è sempre")
    void anyWeekIsBalanced() {
        List<String> back = new ArrayList<>();
        List<String> rest = new ArrayList<>();
        ALLOWED.exercises().forEach(one -> (LEGS.contains(one.pattern()) && !quads(one) ? back : rest).add(one.id()));
        Random random = new Random(28);
        int sent = 0;
        for (int run = 0; run < 1_000; run++) {
            List<String> cards = new ArrayList<>();
            List<String> used = new ArrayList<>();
            int most = 2 + random.nextInt(3);
            for (int card = 0; card < most; card++) {
                List<String> ids = new ArrayList<>();
                while (ids.size() < 5 + random.nextInt(3)) {
                    List<String> from = random.nextInt(3) == 0 ? rest : back;
                    String id = from.get(random.nextInt(from.size()));
                    if (!used.contains(id)) {
                        used.add(id);
                        ids.add(id);
                    }
                }
                cards.add(card(ids.toArray(String[]::new)));
            }
            GymBrief brief = GymBrief.fromChat(most, 120, GymPlace.FULL_GYM, null);
            Reading reading = CHECK.read("{\"cards\":[" + String.join(",", cards) + "]}", brief).in(RUNNER);
            Reading balanced = CHECK.balanced(reading, ALLOWED);
            assertThat(balance(balanced)).as(() -> balanced.sheets().stream().map(sheet -> sheet.lines().stream()
                    .map(line -> line.id() + ":" + ALLOWED.find(line.id()).map(CatalogExercise::pattern).orElse(null))
                    .collect(Collectors.joining(", "))).collect(Collectors.joining(" | ")) + " " + CHECK.faults(balanced, ALLOWED))
                    .isEmpty();
            List<CatalogExercise> week = seen(reading, brief).stream().flatMap(List::stream).toList();
            if (!week.isEmpty()) {
                sent++;
                long legs = week.stream().filter(one -> LEGS.contains(one.pattern())).count();
                assertThat(legs - week.stream().filter(one -> UPPER.contains(one.pattern())).count())
                        .as("le gambe non superano la parte alta: %s", week.stream().map(CatalogExercise::id).toList())
                        .isLessThanOrEqualTo(0);
            }
        }
        assertThat(sent).isGreaterThan(300);
    }
}
