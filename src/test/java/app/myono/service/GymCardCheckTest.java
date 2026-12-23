package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.util.EnumSet;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.GymBrief;
import app.myono.dto.GymCard;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.model.BodyArea;
import app.myono.model.GymPlace;
import app.myono.model.SupportedLanguage;
import app.myono.service.GymCardCheck.Fault;
import app.myono.service.GymCardCheck.Reading;
import app.myono.service.GymCardCheck.Reason;

/**
 * <b>Il server non crede alla scheda del coach: la controlla sui dati</b> (28/11). Una risposta scritta a mano passa dal
 * controllo vero, con il catalogo vero: quello che conta è cosa fa di una risposta sbagliata.
 */
class GymCardCheckTest {

    private static final GymCatalogue.Allowed ALLOWED = GymCatalogue.allowed(
            new ExerciseCatalog(app.myono.TestJson.mapper()).all(), GymPlace.FULL_GYM, EnumSet.noneOf(BodyArea.class),
            false);
    private static final GymCardCheck CHECK = new GymCardCheck(app.myono.TestJson.mapper());
    private static final GymBrief TWO_CARDS = GymBrief.fromChat(2, 60, GymPlace.FULL_GYM, null);

    private static String exercise(String id, int sets, int reps, int rest) {
        return "{\"id\":\"" + id + "\",\"sets\":" + sets + ",\"reps\":" + reps + ",\"rest\":" + rest + ",\"note\":\"\"}";
    }

    private static String card(String name, String day, String... exercises) {
        return "{\"name\":\"" + name + "\",\"day\":\"" + day + "\",\"why\":\"Perché sì.\",\"exercises\":["
                + String.join(",", exercises) + "]}";
    }

    private static String reply(String unwanted, String... cards) {
        return "{\"cards\":[" + String.join(",", cards) + "],\"unwanted\":[" + unwanted + "]}";
    }

    private static final String PUSH = card("Spinta", "THURSDAY",
            exercise("Barbell_Bench_Press_-_Medium_Grip", 4, 8, 150), exercise("Dumbbell_Shoulder_Press", 3, 10, 120),
            exercise("Crunches", 3, 15, 60));
    private static final String LEGS = card("Gambe", "MONDAY", exercise("Barbell_Squat", 4, 8, 150),
            exercise("Romanian_Deadlift", 3, 10, 120), exercise("Plank", 3, 40, 60));

    @Test
    @DisplayName("una scheda a posto: nomi dal catalogo nella lingua dell'atleta, nessun carico, ordinata per giorno")
    void aGoodReplyBecomesCards() {
        Reading reading = CHECK.read(reply("", PUSH, LEGS), TWO_CARDS);
        assertThat(CHECK.faults(reading, ALLOWED)).isEmpty();

        List<GymCard> cards = CHECK.finish(reading, ALLOWED, TWO_CARDS, SupportedLanguage.ITALIAN);

        assertThat(cards).extracting(GymCard::day).as("il lunedì prima del giovedì")
                .containsExactly(DayOfWeek.MONDAY, DayOfWeek.THURSDAY);
        GymCard legs = cards.get(0);
        assertThat(legs.name()).isEqualTo("Gambe");
        assertThat(legs.exercises()).extracting(ScannedExercise::catalogId)
                .containsExactly("Barbell_Squat", "Romanian_Deadlift", "Plank");
        assertThat(legs.exercises().get(0).name()).isEqualTo("Squat con bilanciere");
        assertThat(legs.exercises().get(0).sets()).hasSize(4).allSatisfy(set -> {
            assertThat(set.weightKg()).as("il peso lo sceglie l'atleta").isNull();
            assertThat(set.reps()).isEqualTo("8");
            assertThat(set.restSeconds()).isEqualTo((short) 150);
        });
        assertThat(legs.exercises().get(2).sets().get(0).reps()).as("il plank si conta in secondi").isEqualTo("40\"");
        assertThat(legs.exercises().get(0).notes()).as("senza una nota del coach, come si esegue dal catalogo")
                .isNotBlank();
    }

    /**
     * Luca, 18/12, on «Braccia e spalle» with curls three times: <i>«Le schede escono troppo focalizzate su un singolo muscolo,
     * tipo questa ha tre bicipiti stesso giorno, assurdo»</i>. The rules said «at most two exercises of the same movement
     * pattern in a card», and nothing checked it.
     */
    @Test
    @DisplayName("il terzo esercizio dello stesso schema di movimento in una scheda è da cambiare; i primi due restano")
    void aThirdOfTheSamePatternIsAFault() {
        String arms = card("Braccia e spalle", "MONDAY", exercise("Side_Lateral_Raise", 3, 12, 60),
                exercise("Dumbbell_Bicep_Curl", 3, 10, 60), exercise("Preacher_Curl", 3, 12, 60),
                exercise("Standing_Biceps_Cable_Curl", 3, 12, 60), exercise("Hammer_Curls", 3, 12, 60));
        Reading reading = CHECK.read(reply("", arms), GymBrief.fromChat(1, 60, GymPlace.FULL_GYM, null));

        assertThat(CHECK.faults(reading, ALLOWED)).extracting(Fault::position, Fault::reason).containsExactly(
                org.assertj.core.groups.Tuple.tuple(3, Reason.THIRD_OF_THE_SAME_MOVEMENT),
                org.assertj.core.groups.Tuple.tuple(4, Reason.THIRD_OF_THE_SAME_MOVEMENT));
    }

    @Test
    @DisplayName("un esercizio inventato, uno ripetuto e uno che l'atleta non vuole sono da cambiare, ognuno con il suo perché")
    void whatIsWrongIsNamed() {
        String wrong = card("Spinta", "MONDAY", exercise("Panca_Inventata", 4, 8, 150),
                exercise("Dumbbell_Shoulder_Press", 3, 10, 120), exercise("Dumbbell_Shoulder_Press", 3, 10, 120),
                exercise("Plank", 3, 40, 60), exercise("Barbell_Squat", 3, 8, 150));
        Reading reading = CHECK.read(reply("\"Barbell_Squat\"", wrong), TWO_CARDS);

        assertThat(CHECK.faults(reading, ALLOWED)).containsExactly(
                new Fault(0, 0, "Panca_Inventata", Reason.NOT_IN_THE_CATALOGUE),
                new Fault(0, 2, "Dumbbell_Shoulder_Press", Reason.TWICE_IN_THE_CARD),
                new Fault(0, 4, "Barbell_Squat", Reason.NOT_WANTED));
    }

    /**
     * Quello che non va ancora dopo le correzioni esce dalla scheda, e il resto resta com'era: Luca, 28/11, «meglio non
     * mostrare quell'esercizio». Fino ad allora Java ci metteva il primo candidato, sotto un perché che diceva altro.
     */
    @Test
    @DisplayName("quello che non va esce dalla scheda in silenzio, e il resto resta")
    void whatIsStillWrongIsDropped() {
        String wrong = card("Spinta", "MONDAY", exercise("Barbell_Bench_Press_-_Medium_Grip", 4, 8, 150),
                exercise("Panca_Inventata", 4, 8, 150), exercise("Dumbbell_Shoulder_Press", 3, 10, 120),
                exercise("Plank", 3, 40, 60));
        Reading reading = CHECK.read(reply("", wrong), TWO_CARDS);

        List<GymCard> cards = CHECK.finish(reading, ALLOWED, TWO_CARDS, SupportedLanguage.ITALIAN);

        assertThat(cards).hasSize(1);
        assertThat(cards.get(0).exercises()).extracting(ScannedExercise::catalogId)
                .containsExactly("Barbell_Bench_Press_-_Medium_Grip", "Dumbbell_Shoulder_Press", "Plank");
    }

    @Test
    @DisplayName("i numeri tornano nei limiti: le serie, il recupero sulla griglia, un carico scritto lo stesso si toglie")
    void theNumbersAreClamped() {
        String wild = "{\"cards\":[{\"name\":\"Spinta\",\"exercises\":["
                + "{\"id\":\"Barbell_Bench_Press_-_Medium_Grip\",\"sets\":12,\"reps\":\"8-10\",\"rest\":100,"
                + "\"weightKg\":80},"
                + exercise("Dumbbell_Shoulder_Press", 0, 0, 0) + "," + exercise("Plank", 3, 900, 60) + "]}]}";

        GymCard card = CHECK.finish(CHECK.read(wild, TWO_CARDS), ALLOWED, TWO_CARDS, SupportedLanguage.ITALIAN).get(0);

        ScannedExercise bench = card.exercises().get(0);
        assertThat(bench.sets()).as("cinque serie al più, sul principale").hasSize(GymCardCheck.MAIN_MOST_SETS)
                .allSatisfy(set -> {
            assertThat(set.weightKg()).isNull();
            assertThat(set.reps()).as("un intervallo resta un intervallo (21/12)").isEqualTo("8-10");
            assertThat(set.restSeconds() % 30).as("sulla griglia dei trenta secondi").isZero();
        });
        assertThat(card.exercises().get(1).sets()).as("senza un numero di serie valgono tre")
                .hasSize(GymCardCheck.DEFAULT_SETS);
        assertThat(card.exercises().get(2).sets().get(0).reps()).as("quindici minuti di plank no").isEqualTo("120\"");
    }

    /** Luca, 21/12, with Davide's rules: «2-4 serie, 5 sul principale», never one set, and the repetitions as a range. */
    @Test
    @DisplayName("le serie: da 2 a 4, 5 solo sul primo esercizio; le ripetizioni a intervallo, al rovescio un numero solo")
    void setsAreTwoToFourAndFiveOnTheMainLift() {
        String card = "{\"cards\":[{\"name\":\"Spinta\",\"exercises\":["
                + "{\"id\":\"Barbell_Bench_Press_-_Medium_Grip\",\"sets\":1,\"reps\":\"6-10\",\"rest\":150},"
                + "{\"id\":\"Dumbbell_Shoulder_Press\",\"sets\":5,\"reps\":\"12-8\",\"rest\":90},"
                + "{\"id\":\"Cable_Crossover\",\"sets\":6,\"reps\":\"10-15\",\"rest\":60}]}]}";
        GymBrief one = GymBrief.fromChat(1, 60, GymPlace.FULL_GYM, null);

        GymCard finished = CHECK.finish(CHECK.read(card, one), ALLOWED, one, SupportedLanguage.ITALIAN).get(0);

        assertThat(finished.exercises().get(0).sets()).as("mai una serie sola").hasSize(GymCardCheck.LEAST_SETS)
                .allSatisfy(set -> assertThat(set.reps()).isEqualTo("6-10"));
        assertThat(finished.exercises().get(1).sets()).as("cinque solo sul principale").hasSize(GymCardCheck.MOST_SETS)
                .allSatisfy(set -> assertThat(set.reps()).as("un intervallo al rovescio è il primo numero").isEqualTo("12"));
        assertThat(finished.exercises().get(2).sets()).hasSize(GymCardCheck.MOST_SETS);
    }

    /** Davide's rules (21/12): at most seven exercises, eight from 75 minutes; what the athlete asked for is never cut. */
    @Test
    @DisplayName("al più sette esercizi, otto da 75 minuti; uno che l'atleta ha chiesto resta anche oltre")
    void aCardKeepsSevenExercisesAndEightFromSeventyFive() {
        List<String> ids = List.of("Barbell_Bench_Press_-_Medium_Grip", "Dumbbell_Shoulder_Press", "Cable_Crossover",
                "Side_Lateral_Raise", "Triceps_Pushdown", "Dumbbell_Bicep_Curl", "Plank", "Crunches", "Hammer_Curls");
        StringBuilder card = new StringBuilder("{\"cards\":[{\"name\":\"Tutto\",\"exercises\":[");
        for (int at = 0; at < ids.size(); at++) {
            card.append(at == 0 ? "" : ",").append(exercise(ids.get(at), 2, 10, 30));
        }
        card.append("]}],\"wanted\":[\"Hammer_Curls\"]}");
        GymBrief hour90 = GymBrief.fromChat(1, 90, GymPlace.FULL_GYM, null);
        GymBrief long75 = GymBrief.fromChat(1, 75, GymPlace.FULL_GYM, null);
        GymBrief hour60 = GymBrief.fromChat(1, 60, GymPlace.FULL_GYM, null);

        List<ScannedExercise> short60 = CHECK.finish(CHECK.read(card.toString(), hour60), ALLOWED, hour60,
                SupportedLanguage.ITALIAN).get(0).exercises();
        List<ScannedExercise> longer = CHECK.finish(CHECK.read(card.toString(), long75), ALLOWED, long75,
                SupportedLanguage.ITALIAN).get(0).exercises();

        assertThat(short60).extracting(ScannedExercise::catalogId).as("sette, più quello chiesto")
                .containsExactly("Barbell_Bench_Press_-_Medium_Grip", "Dumbbell_Shoulder_Press", "Cable_Crossover",
                        "Side_Lateral_Raise", "Triceps_Pushdown", "Dumbbell_Bicep_Curl", "Plank", "Hammer_Curls");
        assertThat(longer).extracting(ScannedExercise::catalogId).as("otto da 75 minuti, più quello chiesto")
                .hasSize(9);
        assertThat(GymCardCheck.mostKept(hour90)).isEqualTo(GymCardCheck.MOST_KEPT_LONG);
    }

    @Test
    @DisplayName("una scheda con meno di tre esercizi validi non si propone")
    void halfACardIsNotProposed() {
        String thin = card("Spinta", "MONDAY", exercise("Barbell_Bench_Press_-_Medium_Grip", 4, 8, 150),
                exercise("Inventato_Uno", 3, 10, 90), exercise("Inventato_Due", 3, 10, 90));

        assertThat(CHECK.finish(CHECK.read(reply("", thin), TWO_CARDS), ALLOWED, TWO_CARDS, SupportedLanguage.ITALIAN))
                .isEmpty();
    }

    @Test
    @DisplayName("i giorni: tutti o nessuno - due schede sullo stesso giorno, o un piano che li decide, e nessuna ne ha uno")
    void theDaysAreAllOrNone() {
        Reading same = CHECK.read(reply("", PUSH, card("Gambe", "THURSDAY", exercise("Barbell_Squat", 4, 8, 150),
                exercise("Romanian_Deadlift", 3, 10, 120), exercise("Plank", 3, 40, 60))), TWO_CARDS);
        assertThat(CHECK.finish(same, ALLOWED, TWO_CARDS, SupportedLanguage.ITALIAN)).extracting(GymCard::day)
                .containsOnlyNulls();

        GymBrief forAPlan = GymBrief.forAPlan(2);
        assertThat(CHECK.finish(CHECK.read(reply("", PUSH, LEGS), forAPlan), ALLOWED, forAPlan,
                SupportedLanguage.ITALIAN)).extracting(GymCard::day).containsOnlyNulls();
    }

    @Test
    @DisplayName("una scheda troppo lunga per i suoi minuti perde gli ultimi esercizi, mai i primi")
    void aCardTooLongLosesItsLastExercises() {
        GymBrief halfAnHour = GymBrief.fromChat(1, 30, GymPlace.FULL_GYM, null);
        String long_ = card("Tutto", "MONDAY", exercise("Barbell_Squat", 5, 5, 180),
                exercise("Barbell_Bench_Press_-_Medium_Grip", 5, 5, 180), exercise("Romanian_Deadlift", 4, 8, 150),
                exercise("Dumbbell_Shoulder_Press", 4, 8, 150), exercise("Plank", 3, 40, 60));

        GymCard card = CHECK.finish(CHECK.read(reply("", long_), halfAnHour), ALLOWED, halfAnHour,
                SupportedLanguage.ITALIAN).get(0);

        assertThat(card.exercises()).hasSizeLessThan(5);
        assertThat(card.exercises().get(0).catalogId()).isEqualTo("Barbell_Squat");
    }

    @Test
    @DisplayName("una risposta che non è JSON, o senza schede, non si legge")
    void anUnreadableReplyIsNoReading() {
        assertThat(CHECK.read("Ecco la tua scheda: panca, squat...", TWO_CARDS)).isNull();
        assertThat(CHECK.read("{\"cards\":[]}", TWO_CARDS)).isNull();
        assertThat(CHECK.read(null, TWO_CARDS)).isNull();
    }

    /** Luca, 04/12: «Quando atleta nomina delle parti del corpo deve creare una scheda solo per quelle». */
    @Test
    @DisplayName("con le parti del corpo nominate, un esercizio che non ne lavora nessuna è da cambiare; uno chiesto per nome resta")
    void aCardForTheNamedPartsOnly() {
        String mixed = card("Petto e braccia", "MONDAY", exercise("Barbell_Bench_Press_-_Medium_Grip", 4, 8, 150),
                exercise("Barbell_Squat", 4, 8, 150), exercise("Barbell_Curl", 3, 10, 90),
                exercise("Romanian_Deadlift", 3, 10, 120));
        String zones = "{\"cards\":[" + mixed + "],\"zones\":[\"CHEST\",\"ARMS\",\"elbows\"],\"wanted\":[\"Romanian_Deadlift\"]}";

        Reading reading = CHECK.read(zones, TWO_CARDS);

        assertThat(reading.zones()).as("le parole che non sono una zona non contano")
                .containsExactlyInAnyOrder(app.myono.dto.CatalogExercise.Zone.CHEST, app.myono.dto.CatalogExercise.Zone.ARMS);
        assertThat(CHECK.faults(reading, ALLOWED)).as("lo squat no; lo stacco rumeno sì, perché l'ha chiesto")
                .containsExactly(new Fault(0, 1, "Barbell_Squat", Reason.OUTSIDE_THE_ZONES));
        assertThat(CHECK.faults(CHECK.read(reply("", mixed), TWO_CARDS), ALLOWED)).as("senza zone, nessuna regola")
                .isEmpty();
    }

    /** Luca, 04/12: «Il coach deve capire anche se utente chiede tot serie per un esercizio o un minimo/massimo di recupero». */
    @Test
    @DisplayName("i numeri chiesti li mette Java: le serie di un esercizio, quelle di tutti, il recupero fra il minimo e il massimo")
    void theAskedNumbersAreApplied() {
        String push = card("Spinta", "MONDAY", exercise("Barbell_Bench_Press_-_Medium_Grip", 3, 8, 150),
                exercise("Dumbbell_Shoulder_Press", 3, 10, 30), exercise("Plank", 3, 40, 60));
        String asked = "{\"cards\":[" + push + "],\"asked\":{\"sets\":[{\"id\":\"Barbell_Bench_Press_-_Medium_Grip\","
                + "\"sets\":5},{\"id\":\"Plank\",\"sets\":40}],\"everySets\":2,\"restMin\":60,\"restMax\":90}}";

        GymCard card = CHECK.finish(CHECK.read(asked, TWO_CARDS), ALLOWED, TWO_CARDS, SupportedLanguage.ITALIAN).get(0);

        assertThat(card.exercises()).extracting(exercise -> exercise.sets().size())
                .as("5 di panca, 2 per gli altri; 40 serie di plank fuori misura non contano").containsExactly(5, 2, 2);
        assertThat(card.exercises()).extracting(exercise -> exercise.sets().get(0).restSeconds())
                .as("150 scende a 90, 30 sale a 60, 60 resta").containsExactly((short) 90, (short) 60, (short) 60);
    }

    @Test
    @DisplayName("un recupero minimo sopra il massimo non dice niente, e uno fuori dalla griglia resta com'è chiesto")
    void aRestRangeIsRead() {
        assertThat(new GymCardCheck.Asked(java.util.Map.of(), null, 120, 60).restMin()).isNull();
        assertThat(new GymCardCheck.Asked(java.util.Map.of(), null, 45, 50).rest(150)).as("la griglia non ha niente fra 45 e 50")
                .isEqualTo(50);
        assertThat(new GymCardCheck.Asked(java.util.Map.of(), null, null, 100).rest(150)).isEqualTo(90);
    }

    /** Luca, 04/12: «Scelta esercizi catalogo ok ora» - gli esercizi scelti ci sono, e con «Solo questi» sono la scheda. */
    @Test
    @DisplayName("gli esercizi scelti ci sono per forza; con «Solo questi esercizi» gli altri escono, anche sotto i tre")
    void thePickedExercisesAreTheCard() {
        String push = card("Spinta", "MONDAY", exercise("Barbell_Bench_Press_-_Medium_Grip", 4, 8, 150),
                exercise("Dumbbell_Shoulder_Press", 3, 10, 120), exercise("Plank", 3, 40, 60));
        GymBrief one = GymBrief.fromChat(1, 60, GymPlace.FULL_GYM, null);
        Reading reading = CHECK.read(reply("", push), one);

        assertThat(CHECK.missing(reading.withPicked(List.of("Barbell_Curl"), false), ALLOWED)).containsExactly("Barbell_Curl");

        Reading only = reading.withPicked(List.of("Barbell_Bench_Press_-_Medium_Grip", "Plank"), true);
        assertThat(CHECK.finish(only, ALLOWED, one, SupportedLanguage.ITALIAN).get(0).exercises())
                .extracting(ScannedExercise::catalogId).containsExactly("Barbell_Bench_Press_-_Medium_Grip", "Plank");
    }

    @Test
    @DisplayName("il «rir» del coach arriva alla scheda, e un cedimento sullo squat col bilanciere diventa RIR 1")
    void theTargetReachesTheCardButNeverFailureOnABarbellSquat() {
        String legs = card("Gambe", "MONDAY",
                "{\"id\":\"Barbell_Squat\",\"sets\":4,\"reps\":6,\"rest\":180,\"rir\":0,\"note\":\"\"}",
                "{\"id\":\"Romanian_Deadlift\",\"sets\":3,\"reps\":10,\"rest\":120,\"rir\":2,\"note\":\"\"}",
                exercise("Plank", 3, 40, 60));
        Reading reading = CHECK.read(reply("", PUSH, legs), TWO_CARDS);
        List<GymCard> cards = CHECK.finish(reading, ALLOWED, TWO_CARDS, SupportedLanguage.ITALIAN);

        List<ScannedExercise> exercises = cards.get(0).exercises();
        assertThat(exercises.get(0).effort()).as("mai a cedimento con il bilanciere sulla schiena").isEqualTo((short) 1);
        assertThat(exercises.get(1).effort()).isEqualTo((short) 2);
        assertThat(exercises.get(2).effort()).as("senza «rir», nessun bersaglio").isNull();
        assertThat(GymDesigner.CONTRACT).as("il contratto lo chiede").contains("\"rir\"");
    }
}
