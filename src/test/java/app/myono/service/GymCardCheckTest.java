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
            exercise("Plank", 3, 40, 60));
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
        assertThat(bench.sets()).hasSize(GymCardCheck.MOST_SETS).allSatisfy(set -> {
            assertThat(set.weightKg()).isNull();
            assertThat(set.reps()).as("un intervallo diventa il suo primo numero").isEqualTo("8");
            assertThat(set.restSeconds() % 30).as("sulla griglia dei trenta secondi").isZero();
        });
        assertThat(card.exercises().get(1).sets()).as("senza un numero di serie valgono tre")
                .hasSize(GymCardCheck.DEFAULT_SETS);
        assertThat(card.exercises().get(2).sets().get(0).reps()).as("quindici minuti di plank no").isEqualTo("120\"");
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
}
