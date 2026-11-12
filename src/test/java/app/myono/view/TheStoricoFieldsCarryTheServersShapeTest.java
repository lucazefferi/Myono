package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.RaceResultForm;
import app.myono.dto.RecordForm;
import app.myono.model.AthleteEvent;
import app.myono.model.RecordArea;

/**
 * I campi dello storico portano la forma del server, e ogni valore che la pagina rimette in un campo la
 * rispetta (taglio 8, D4 e D7, e la critica al piano R3).
 *
 * <p>I due lati del legame: il {@code pattern} reso è la costante che il server usa ({@link RecordForm},
 * {@link RaceResultForm}); e un valore già salvato che torna nel campo - un dislivello «1200.5», un carico
 * «62.5», una distanza «1500.5» - passa la sua forma, se no bloccherebbe ogni salvataggio successivo di quel
 * modulo senza che l'atleta abbia toccato quel campo.
 */
class TheStoricoFieldsCarryTheServersShapeTest {

    private static final Pattern INPUT_WITH_PATTERN = Pattern.compile("<input\\b[^>]*\\spattern=\"([^\"]*)\"[^>]*>");

    private static final Pattern INPUT = Pattern.compile("<input\\b[^>]*>");

    /**
     * Ogni campo con quel nome porta quella forma, e quanti sono: uno solo con la forma giusta non basta, un
     * {@code contains} sulla pagina intera restava verde con il foglio d'aggiunta senza (mutazione M6, 27/09).
     */
    private static int everyFieldNamed(String page, String name, String pattern) {
        Matcher input = INPUT.matcher(page);
        int seen = 0;
        while (input.find()) {
            if (name.equals(HistoryPages.Form.attribute(input.group(), "name"))) {
                assertThat(HistoryPages.Form.attribute(input.group(), "pattern")).as("%s", input.group())
                        .isEqualTo(pattern);
                seen++;
            }
        }
        return seen;
    }

    /** Ogni campo con un pattern e un valore: il valore lo passa. */
    private static int everyPrefilledValueFits(String page) {
        Matcher input = INPUT_WITH_PATTERN.matcher(page);
        int seen = 0;
        while (input.find()) {
            String value = HistoryPages.Form.attribute(input.group(), "value");
            String pattern = HistoryPages.Form.attribute(input.group(), "pattern");
            if (value != null && !value.isEmpty()) {
                assertThat(value).as("%s", input.group()).matches(pattern);
                seen++;
            }
        }
        return seen;
    }

    @Test
    @DisplayName("i record: carico e distanza con la forma del server, e i valori salvati la passano")
    void theRecords() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        storico.written(RecordArea.GYM, "Panca piana", "62.5");
        storico.written(RecordArea.SWIM, "1500 in vasca", "1500.5");
        storico.written(RecordArea.HYROX, "Hyrox Milano", "4360");
        String page = storico.render(storico.get("/storico/record"));

        assertThat(page).contains("name=\"load\"").contains("name=\"metres\"")
                .contains("pattern=\"" + RecordForm.LOAD_PATTERN + "\"")
                .contains("pattern=\"" + RecordForm.METRES_PATTERN + "\"")
                .doesNotContain("name=\"value\"");
        assertThat(everyPrefilledValueFits(page)).as("carico, distanza, ore, minuti, secondi").isGreaterThanOrEqualTo(5);
        assertThat(everyFieldNamed(page, "load", RecordForm.LOAD_PATTERN))
                .as("il carico della panca e quello del «+»").isEqualTo(2);
        assertThat(everyFieldNamed(page, "metres", RecordForm.METRES_PATTERN))
                .as("la distanza del nuoto e quella del «+»").isEqualTo(2);
    }

    @Test
    @DisplayName("il risultato: km, frequenza e dislivello con la forma del server, e i valori salvati la passano")
    void theResult() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent verona = storico.race("Mezza di Verona", 35);
        storico.resultOf(verona, 6420, new BigDecimal("21097.5"), (short) 150, new BigDecimal("1200.5"));
        String page = storico.render(storico.get("/storico/gare"));

        assertThat(page).contains("pattern=\"" + RaceResultForm.DISTANCE_PATTERN + "\"")
                .contains("pattern=\"" + RaceResultForm.HEART_RATE_PATTERN + "\"")
                .contains("pattern=\"" + RaceResultForm.ELEVATION_PATTERN + "\"");
        assertThat(everyPrefilledValueFits(page)).as("ore, minuti, secondi, km, frequenza, dislivello")
                .isGreaterThanOrEqualTo(6);
        assertThat(everyFieldNamed(page, "distanceKm", RaceResultForm.DISTANCE_PATTERN)).isPositive();
        assertThat(everyFieldNamed(page, "heartRate", RaceResultForm.HEART_RATE_PATTERN)).isPositive();
        assertThat(everyFieldNamed(page, "elevation", RaceResultForm.ELEVATION_PATTERN)).isPositive();
    }

    /**
     * Un valore scritto, dai due lati: la pagina lo lascia partire (entra nella casella, {@code maxlength}, e
     * passa il {@code pattern}) e il server lo legge ({@code readable()}), o tutti e due lo fermano.
     *
     * <p>Guardava solo il {@code pattern}, e diceva vero il falso (verifica del codice del taglio 8, 27/09): il
     * dislivello «29999,5» passava la forma, ma la casella da 6 caratteri smetteva di prendere l'ultima cifra, e il
     * server rifiutava tutto il risultato con una frase che diceva «fino a 30000 m».
     */
    private static void bothSides(String typed, String pattern, int maxlength,
            java.util.function.Predicate<String> server, boolean reads) {
        assertThat(typed.length() <= maxlength && typed.matches(pattern)).as("la pagina, «%s»", typed)
                .isEqualTo(reads);
        assertThat(server.test(typed)).as("il server, «%s»", typed).isEqualTo(reads);
    }

    private static boolean km(String typed) {
        return new RaceResultForm(null, null, null, typed, null, null, null).readable();
    }

    private static boolean heartRate(String typed) {
        return new RaceResultForm(null, null, null, null, typed, null, null).readable();
    }

    private static boolean climb(String typed) {
        return new RaceResultForm(null, null, null, null, null, typed, null).readable();
    }

    private static boolean metres(String typed) {
        return new RecordForm(null, null, null, null, typed, null, null, null, null).readable();
    }

    private static boolean load(String typed) {
        return new RecordForm(null, null, null, typed, null, null, null, null, null).readable();
    }

    @Test
    @DisplayName("le forme e le caselle dicono di si' a quello che il server legge e di no a quello che rifiuta")
    void theShapesAreTheServersLimits() {
        int kmBox = app.myono.dto.TextLimits.RESULT_DISTANCE_KM;
        bothSides("1000", RaceResultForm.DISTANCE_PATTERN, kmBox, TheStoricoFieldsCarryTheServersShapeTest::km, true);
        bothSides("21,097", RaceResultForm.DISTANCE_PATTERN, kmBox, TheStoricoFieldsCarryTheServersShapeTest::km, true);
        bothSides("1000,5", RaceResultForm.DISTANCE_PATTERN, kmBox, TheStoricoFieldsCarryTheServersShapeTest::km, false);
        int hrBox = app.myono.dto.TextLimits.RESULT_HEART_RATE;
        for (String reads : new String[] {"30", "250"}) {
            bothSides(reads, RaceResultForm.HEART_RATE_PATTERN, hrBox,
                    TheStoricoFieldsCarryTheServersShapeTest::heartRate, true);
        }
        for (String refused : new String[] {"29", "251"}) {
            bothSides(refused, RaceResultForm.HEART_RATE_PATTERN, hrBox,
                    TheStoricoFieldsCarryTheServersShapeTest::heartRate, false);
        }
        int climbBox = app.myono.dto.TextLimits.RESULT_ELEVATION;
        for (String reads : new String[] {"30000", "29999,5", "29999.9", "12000,5", "120,5"}) {
            bothSides(reads, RaceResultForm.ELEVATION_PATTERN, climbBox,
                    TheStoricoFieldsCarryTheServersShapeTest::climb, true);
        }
        for (String refused : new String[] {"30001", "30000,5", "1200,55"}) {
            bothSides(refused, RaceResultForm.ELEVATION_PATTERN, climbBox,
                    TheStoricoFieldsCarryTheServersShapeTest::climb, false);
        }
        int valueBox = app.myono.dto.TextLimits.RECORD_VALUE;
        bothSides("1000000", RecordForm.METRES_PATTERN, valueBox, TheStoricoFieldsCarryTheServersShapeTest::metres, true);
        bothSides("1.500", RecordForm.METRES_PATTERN, valueBox, TheStoricoFieldsCarryTheServersShapeTest::metres, false);
        bothSides("1000001", RecordForm.METRES_PATTERN, valueBox, TheStoricoFieldsCarryTheServersShapeTest::metres, false);
        assertThat(RecordForm.LOAD_PATTERN).as("il carico di un record si legge come quello di una serie")
                .isEqualTo(app.myono.dto.SetFields.WEIGHT_PATTERN);
        bothSides("62,5", RecordForm.LOAD_PATTERN, valueBox, TheStoricoFieldsCarryTheServersShapeTest::load, true);
        assertThat("   ").doesNotMatch(RecordForm.NAME_PATTERN);
        assertThat(" Panca ").matches(RecordForm.NAME_PATTERN);
    }
}
