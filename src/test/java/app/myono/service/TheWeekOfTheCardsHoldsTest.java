package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogExercise.Zone;
import app.myono.dto.GymBrief;
import app.myono.dto.GymCard;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.model.BodyArea;
import app.myono.model.GymPlace;
import app.myono.model.SupportedLanguage;
import app.myono.service.GymCardCheck.Fault;
import app.myono.service.GymCardCheck.Reading;
import app.myono.service.GymCardCheck.Reason;
import app.myono.service.GymCardCheck.WeekRules;

/**
 * What the server holds the cards of one week to, one rule at a time (23/12, Luca: <i>«Gambe ogni giorno per uno che fa anche
 * corsa nel piano?»</i>). The whole request of that day, through the coach, is {@link TheCardsOfAWeekLiveTogetherTest}.
 */
class TheWeekOfTheCardsHoldsTest {

    private static final GymCatalogue.Allowed ALLOWED = GymCatalogue.allowed(
            new ExerciseCatalog(app.myono.TestJson.mapper()).all(), GymPlace.FULL_GYM, EnumSet.noneOf(BodyArea.class), false);
    private static final GymCardCheck CHECK = new GymCardCheck(app.myono.TestJson.mapper());
    private static final GymBrief THREE = GymBrief.fromChat(3, 60, GymPlace.FULL_GYM, null);

    /** Who also runs, without the balance of the week ({@link AWeekOfARunnersGymIsBalancedTest}), and who does not. */
    private static final WeekRules RUNNER = new WeekRules(true, false, false);
    private static final WeekRules ONLY_GYM = WeekRules.NONE;

    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final String INCLINE = "Incline_Dumbbell_Press";
    private static final String PRESS = "Dumbbell_Shoulder_Press";
    private static final String ROW = "Seated_Cable_Rows";
    private static final String PULLDOWN = "Wide-Grip_Lat_Pulldown";
    private static final String BACK = "Hyperextensions_Back_Extensions";

    private static String card(String... ids) {
        return "{\"name\":\"-\",\"exercises\":[" + Arrays.stream(ids).map(id -> "{\"id\":\"" + id
                + "\",\"sets\":4,\"reps\":\"6-8\",\"rest\":120,\"rir\":2,\"note\":\"Nota sua.\"}").collect(Collectors.joining(","))
                + "]}";
    }

    /** The cards of an answer, with what the coach read in the words ({@code said}, the other fields of the answer). */
    private static Reading week(WeekRules rules, String said, String... cards) {
        return CHECK.read("{\"cards\":[" + String.join(",", cards) + "]" + (said.isEmpty() ? "" : "," + said) + "}", THREE)
                .in(rules);
    }

    /** The cards with a fault of this reason, from zero. */
    private static List<Integer> cardsAt(Reading reading, Reason reason) {
        return CHECK.faults(reading, ALLOWED).stream().filter(fault -> fault.reason() == reason).map(Fault::card).distinct().toList();
    }

    private static List<String> ids(Reading reading, int card) {
        return reading.sheets().get(card).lines().stream().map(GymCardCheck.Line::id).toList();
    }

    @Test
    @DisplayName("gambe in due schede al più per chi fa anche uno sport di gambe, quelle con più lavoro; le chieste restano")
    void theLegsAreInTwoCards() {
        String[] cards = {card("Barbell_Squat", "Leg_Press", BENCH), card("Leg_Press", "Romanian_Deadlift", ROW),
                card("Leg_Extensions", PULLDOWN, PRESS)};

        assertThat(cardsAt(week(RUNNER, "", cards), Reason.LEGS_AGAIN)).as("la terza ne ha di meno").containsExactly(2);
        assertThat(cardsAt(week(ONLY_GYM, "", cards), Reason.LEGS_AGAIN)).as("chi fa solo palestra").isEmpty();
        assertThat(cardsAt(week(RUNNER, "\"wanted\":[\"Leg_Extensions\"]", cards), Reason.LEGS_AGAIN))
                .as("quelle chieste ci sono, e una delle altre due lascia le sue").containsExactly(1);
        assertThat(cardsAt(week(RUNNER, "\"zones\":[\"LEGS\"]", cards), Reason.LEGS_AGAIN)).as("schede per le gambe").isEmpty();
    }

    @Test
    @DisplayName("chi dice quante volte vuole le gambe decide lui, che corra o no")
    void theirNumberOfLegCardsWins() {
        String[] cards = {card("Barbell_Squat", BENCH), card("Leg_Press", ROW), card("Leg_Extensions", PULLDOWN)};

        assertThat(cardsAt(week(RUNNER, "\"times\":[{\"id\":\"LEGS\",\"times\":3}]", cards), Reason.LEGS_AGAIN)).isEmpty();
        for (String legs : List.of("LEGS", "legs", "Glutes")) {
            assertThat(cardsAt(week(ONLY_GYM, "\"times\":[{\"id\":\"" + legs + "\",\"times\":1}]", cards), Reason.LEGS_AGAIN)).as(legs)
                    .containsExactly(1, 2);
        }
        assertThat(GymDesigner.CONTRACT).as("il coach sa come dirlo").contains("{\"id\":\"LEGS\",\"times\":1}");
    }

    @Test
    @DisplayName("«per le gambe stacchi e leg curl» chiude le gambe agli altri; senza nessun esercizio chiesto non chiude niente")
    void aPartWithItsExercisesIsClosed() {
        String[] cards = {card("Barbell_Deadlift", "smith-machine-hip-thrust", BENCH), card("Leg_Press", "Seated_Leg_Curl", ROW)};
        String asked = "\"wanted\":[\"Barbell_Deadlift\",\"Seated_Leg_Curl\"],";

        assertThat(CHECK.faults(week(ONLY_GYM, asked + "\"closed\":[\"LEGS\"]", cards), ALLOWED)).as("i glutei sono gambe")
                .extracting(Fault::id, Fault::reason).containsExactly(
                        org.assertj.core.groups.Tuple.tuple("smith-machine-hip-thrust", Reason.NOT_FOR_THAT_PART),
                        org.assertj.core.groups.Tuple.tuple("Leg_Press", Reason.NOT_FOR_THAT_PART));
        assertThat(CHECK.faults(week(ONLY_GYM, "\"closed\":[\"LEGS\"]", cards), ALLOWED)).as("mai una zona senza niente").isEmpty();
        assertThat(CHECK.faults(week(ONLY_GYM, "\"wanted\":[\"" + BENCH + "\"],\"closed\":[\"LEGS\"]", cards), ALLOWED))
                .as("la panca non è per le gambe").isEmpty();
    }

    @Test
    @DisplayName("lo stesso esercizio in due schede si cambia per tutti, anche uno nominato; torna solo quante volte ha detto l'atleta")
    void noExerciseIsInTwoCards() {
        String[] cards = {card("Plank", BENCH, ROW), card("Plank", PRESS, PULLDOWN), card("Plank", INCLINE, "Barbell_Curl")};

        assertThat(cardsAt(week(ONLY_GYM, "", cards), Reason.IN_ANOTHER_CARD)).containsExactly(1, 2);
        assertThat(cardsAt(week(RUNNER, "", cards), Reason.IN_ANOTHER_CARD)).as("chi corre").containsExactly(1, 2);
        assertThat(cardsAt(week(ONLY_GYM, "\"wanted\":[\"Plank\"]", cards), Reason.IN_ANOTHER_CARD)).as("chiesto, senza un numero")
                .containsExactly(1, 2);
        for (int times : new int[] {2, 3}) {
            assertThat(cardsAt(week(ONLY_GYM, "\"wanted\":[\"Plank\"],\"times\":[{\"id\":\"Plank\",\"times\":" + times + "}]", cards),
                    Reason.IN_ANOTHER_CARD)).as("«%d volte a settimana»", times).isEqualTo(times == 2 ? List.of(2) : List.of());
        }
        assertThat(CHECK.finish(week(ONLY_GYM, "", cards), ALLOWED, THREE, SupportedLanguage.ITALIAN)).as("non si perde mai")
                .hasSize(3).allSatisfy(card -> assertThat(card.exercises()).hasSize(3));
    }

    @Test
    @DisplayName("un esercizio chiesto due volte a settimana è in due schede, mai in più di quante sono")
    void anAskedExerciseIsInAsManyCards() {
        String[] cards = {card(BENCH, ROW, "Plank"), card(PRESS, PULLDOWN, "Dead_Bug"), card("Barbell_Squat", INCLINE, "Crunches")};
        Reading twice = week(ONLY_GYM, "\"wanted\":[\"" + BENCH + "\"],\"times\":[{\"id\":\"" + BENCH + "\",\"times\":2}]", cards);

        assertThat(CHECK.missing(twice, ALLOWED)).containsExactly(BENCH);
        Reading filled = CHECK.withEveryAsked(twice, ALLOWED);
        assertThat(filled.cardsWith(BENCH)).isEqualTo(2);
        assertThat(ids(filled, 2)).as("nella scheda che allena già il petto").contains(BENCH);
        assertThat(CHECK.missing(filled, ALLOWED)).isEmpty();

        Reading often = week(ONLY_GYM, "\"wanted\":[\"" + BENCH + "\"],\"times\":[{\"id\":\"" + BENCH + "\",\"times\":5}]", cards);
        assertThat(CHECK.withEveryAsked(often, ALLOWED).cardsWith(BENCH)).isEqualTo(3);
    }

    @Test
    @DisplayName("quello che il coach non cambia lo cambia il server: stesso lavoro, stessi numeri, in nessun'altra scheda")
    void theServerChangesARepeat() {
        Reading reading = week(ONLY_GYM, "\"unwanted\":[\"Dead_Bug\"]", card("Plank", BENCH, ROW), card(PRESS, ROW, "Plank"));
        Reading changed = CHECK.withoutRepeats(reading, ALLOWED);

        CatalogExercise row = ALLOWED.find(ROW).orElseThrow();
        GymCardCheck.Line other = changed.sheets().get(1).lines().get(1);
        assertThat(other.id()).isNotEqualTo(ROW);
        assertThat(ALLOWED.find(other.id()).orElseThrow()).satisfies(one -> {
            assertThat(one.pattern()).isEqualTo(row.pattern());
            assertThat(Set.copyOf(one.primaryMuscles())).isEqualTo(Set.copyOf(row.primaryMuscles()));
        });
        assertThat(other).extracting(GymCardCheck.Line::sets, GymCardCheck.Line::amount, GymCardCheck.Line::upTo,
                GymCardCheck.Line::rest, GymCardCheck.Line::effort, GymCardCheck.Line::note).as("i numeri suoi, non la nota dell'altro")
                .containsExactly(4, 6, 8, 120, (short) 2, null);
        assertThat(ids(changed, 1)).as("né in un'altra scheda, né uno che non vuole").doesNotContain("Plank", "Dead_Bug");
        assertThat(ids(changed, 0)).as("la prima resta com'è").containsExactly("Plank", BENCH, ROW);
        assertThat(CHECK.faults(changed, ALLOWED)).isEmpty();
    }

    @Test
    @DisplayName("dopo 12 settimane gli esercizi di contorno cambiano, i fondamentali e quelli chiesti restano")
    void theCardsAfterTwelveWeeksChange() {
        Reading reading = week(ONLY_GYM, "\"wanted\":[\"Triceps_Pushdown\"]", card(BENCH, "Dumbbell_Bicep_Curl", "Triceps_Pushdown"));
        List<String> last = List.of(BENCH, "Dumbbell_Bicep_Curl", "Triceps_Pushdown");
        Reading changed = CHECK.withoutTheLast(reading, ALLOWED, last);

        assertThat(ids(changed, 0)).startsWith(BENCH).contains("Triceps_Pushdown").doesNotContain("Dumbbell_Bicep_Curl").hasSize(3);
        assertThat(CHECK.withoutTheLast(reading, ALLOWED, List.of())).as("un piano nuovo").isEqualTo(reading);
    }

    @Test
    @DisplayName("un piano ricorda come sono state chieste le schede, e una forma che non riconosce vale come niente")
    void howTheCardsWereAsked() {
        var asked = new app.myono.dto.GymBrief(3, false, app.myono.model.GymSplit.UPPER_LOWER, 45, app.myono.model.GymFocus.STRENGTH,
                app.myono.model.GymPlace.FULL_GYM, "parole", true).focusedOn(List.of(CatalogExercise.Muscle.values()));
        assertThat(asked.column()).hasSizeLessThanOrEqualTo(app.myono.dto.GymBrief.COLUMN).doesNotContain("parole");
        assertThat(app.myono.dto.GymBrief.read(asked.column())).extracting("split", "minutes", "focus", "place", "muscles")
                .containsExactly(asked.split(), 45, asked.focus(), asked.place(), asked.muscles());
        assertThat(app.myono.dto.GymBrief.read("STRENGTH|45")).isNull();
        assertThat(app.myono.dto.GymBrief.read(null)).isNull();
    }

    @Test
    @DisplayName("23/12, tre parti alte uguali: ogni scheda ha i suoi esercizi, vicini a quelli che ripeteva, e un nome suo")
    void threeEqualCardsBecomeThree() {
        String[] same = {"Plank", ROW, "Dumbbell_Bicep_Curl", "Triceps_Pushdown", "Side_Lateral_Raise", "Reverse_Machine_Flyes"};
        Reading reading = CHECK.read("{\"cards\":[" + String.join(",", card(same), card(same), card(same)).replace("\"-\"",
                "\"Parte alta\"") + "]}", THREE).in(RUNNER);
        List<GymCard> cards = CHECK.finish(CHECK.withoutRepeats(reading, ALLOWED), ALLOWED, THREE, SupportedLanguage.ITALIAN);

        assertThat(cards).extracting(GymCard::name).containsExactly("Parte alta A", "Parte alta B", "Parte alta C");
        List<CatalogExercise> all = cards.stream().flatMap(card -> card.exercises().stream())
                .map(one -> ALLOWED.find(one.catalogId()).orElseThrow()).toList();
        assertThat(all).extracting(CatalogExercise::id).hasSize(18).doesNotHaveDuplicates();
        for (int at = 0; at < 18; at++) {
            CatalogExercise first = ALLOWED.find(same[at % 6]).orElseThrow();
            assertThat(all.get(at)).as("%s al posto di %s", all.get(at).id(), first.id()).satisfies(one -> {
                assertThat(one.pattern()).isEqualTo(first.pattern());
                assertThat(one.secondaryMuscles()).as("un push down non diventa un dip").doesNotContain(
                        CatalogExercise.Muscle.CHEST);
            });
        }
        assertThat(all.stream().filter(one -> GymCardCheck.SHOULDER_HEADS.get(1).contains(one.id())))
                .as("un'alzata posteriore resta posteriore").hasSize(3);
        assertThat(cards.get(1).exercises().get(0).sets().get(0).reps()).as("un crunch si conta, non si tiene per secondi")
                .isEqualTo("10-15");
    }

    @Test
    @DisplayName("ogni isolamento della spalla del catalogo ha il suo capo, laterale, posteriore, frontale o rotatore")
    void everyShoulderIsolationHasItsHead() {
        Set<String> heads = GymCardCheck.SHOULDER_HEADS.stream().flatMap(Set::stream).collect(Collectors.toSet());
        assertThat(ALLOWED.exercises().stream().filter(one -> one.pattern() == CatalogExercise.Pattern.SHOULDER_ISOLATION
                && one.primaryMuscles().contains(CatalogExercise.Muscle.SHOULDERS)
                && !one.primaryMuscles().contains(CatalogExercise.Muscle.TRAPS)).map(CatalogExercise::id))
                .as("le tirate al mento e l'halo lavorano su tutta la spalla").filteredOn(id -> !id.equals("kettlebell-halo"))
                .isSubsetOf(heads);
        assertThat(heads).allSatisfy(id -> assertThat(ALLOWED.find(id)).as(id).isPresent());
    }

    @Test
    @DisplayName("il cambio non porta le gambe dove non vanno, e senza niente di vicino l'esercizio resta")
    void aChangeNeverBreaksAnotherRule() {
        GymCatalogue.Allowed hinges = new GymCatalogue.Allowed(ALLOWED.exercises().stream()
                .filter(one -> one.pattern() != ALLOWED.find(BACK).orElseThrow().pattern() || one.id().equals(BACK)
                        || one.zones().contains(Zone.LEGS)).toList());
        Reading reading = week(RUNNER, "", card("Barbell_Squat", BACK, BENCH), card("Leg_Press", "Leg_Extensions", ROW),
                card(BACK, PRESS, PULLDOWN));

        assertThat(cardsAt(reading, Reason.IN_ANOTHER_CARD)).containsExactly(2);
        assertThat(CHECK.withoutRepeats(reading, hinges)).as("le altre dello stesso movimento sono per le gambe").isEqualTo(reading);
        assertThat(ids(CHECK.withoutRepeats(reading, ALLOWED), 2)).as("con un'altra per la schiena, quella").doesNotContain(BACK);
    }

    @Test
    @DisplayName("«all'inizio di ogni scheda un esercizio per l'addome»: sale quello che c'è, e dove manca lo mette il server")
    void everyCardOpensAsTheyAsked() {
        String opens = "\"opens\":[\"ABS\"],\"unwanted\":[\"Plank\"]";
        Reading reading = week(ONLY_GYM, opens, card(BENCH, ROW, "Crunches"), card(PRESS, PULLDOWN, INCLINE),
                card("Barbell_Squat", "Plank", "Barbell_Curl"));
        Reading opened = CHECK.opened(reading, ALLOWED);

        assertThat(ids(opened, 0)).containsExactly("Crunches", BENCH, ROW);
        for (int card : new int[] {1, 2}) {
            String first = ids(opened, card).get(0);
            assertThat(ALLOWED.find(first).orElseThrow().zones()).as("scheda %d", card).contains(Zone.ABS);
            assertThat(first).as("né uno che non vuole, né quello di un'altra scheda").isNotIn("Plank", "Crunches");
        }
        assertThat(ids(opened, 1).get(0)).isNotEqualTo(ids(opened, 2).get(0));
        assertThat(ids(opened, 1).subList(1, 4)).as("il resto non cambia").containsExactly(PRESS, PULLDOWN, INCLINE);
        assertThat(CHECK.opened(week(ONLY_GYM, "", card(BENCH, "Plank", ROW)), ALLOWED).sheets().get(0).lines().get(0).id())
                .as("se non l'hanno chiesto, l'ordine è del coach").isEqualTo(BENCH);
    }

    @Test
    @DisplayName("sotto all'esercizio che apre, il principale tiene le sue cinque serie")
    void theMainLiftKeepsItsSets() {
        String five = "{\"id\":\"" + BENCH + "\",\"sets\":5,\"reps\":5,\"rest\":180}";
        String last = "{\"id\":\"" + ROW + "\",\"sets\":5,\"reps\":8,\"rest\":120}";
        String reply = "{\"cards\":[{\"name\":\"-\",\"exercises\":[{\"id\":\"Plank\",\"sets\":3,\"reps\":40,\"rest\":60}," + five + "," + last
                + "]}]%s}";
        GymBrief one = GymBrief.fromChat(1, 60, GymPlace.FULL_GYM, null);

        for (boolean opens : new boolean[] {true, false}) {
            Reading reading = CHECK.read(reply.formatted(opens ? ",\"opens\":[\"ABS\"]" : ""), one);
            List<ScannedExercise> exercises = CHECK.finish(reading, ALLOWED, one, SupportedLanguage.ITALIAN).get(0).exercises();
            assertThat(exercises.get(1).sets()).as("la panca, con l'apertura chiesta: %s", opens).hasSize(opens ? 5 : 4);
            assertThat(exercises.get(2).sets()).hasSize(4);
        }
    }
}
