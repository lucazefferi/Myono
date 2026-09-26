package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Un carico si scrive in un modo solo: «62,5» in italiano, «62.5» in inglese, mai «62,50».</b>
 *
 * <p>La scheda in lettura stampava {@code 60.00} - il numero com'è nella colonna - mentre sotto lo
 * stesso esercizio il foglio del trend scriveva «62,5 kg» e il coach «sali di 2,5 kg». Decisione del
 * 26/09 (D14 del piano del taglio 4a, critica del server E1): il testo che si legge prende la virgola
 * della lingua, come il trend, il coach e SPECIFICA RF-14; il punto resta solo nel {@code value} di un
 * campo {@code type="number"}, che lo vuole così qualunque sia la lingua ({@link #theFieldValueKeepsThePoint}).
 *
 * <p>La forma è quella di {@code NoteAgeingTest}: la regola vive in più metodi, e questa prova li tiene
 * in riga passando gli stessi valori a tutti - non un grep di {@code stripTrailingZeros}, che non
 * distingue i chili dai chilometri (critica del server, E2). Un metodo nuovo che stampa un carico si
 * aggiunge qui.
 *
 * <p><b>Fuori, di proposito:</b> i record della palestra ({@code GymRecord.loadAsWritten} e
 * {@code RecordMeasure.format}). La riga di un record la scrive il servizio dei record senza una
 * lingua, e la stessa riga va allo strumento del coach: portarli qui vuol dire far passare la lingua
 * per il servizio e per lo strumento, che è il taglio della pagina dei record (DA-FARE §23). E
 * l'etichetta dell'asse del trend, che arrotonda a un decimale per mestiere.
 */
class EveryLoadIsWrittenOneWayTest {

    private static final List<String> LOADS = List.of("60.00", "62.50", "17.5", "102.50", "100.00", "2.25");

    private static final Map<String, BiFunction<BigDecimal, Locale, String>> TEXTS = new LinkedHashMap<>();

    static {
        TEXTS.put("PlanSetView.weightForDisplay", (kg, locale) ->
                new PlanSetView(UUID.randomUUID(), (short) 1, "8", kg, null).weightForDisplay(locale));
        TEXTS.put("WorkoutSetLogView.describeActual", (kg, locale) -> kgOf(log(kg).describeActual(locale)));
        TEXTS.put("WorkoutSetLogView.plannedWeightForDisplay", (kg, locale) ->
                log(kg).plannedWeightForDisplay(locale));
        TEXTS.put("WorkoutSetLogView.weightForDisplay", (kg, locale) -> log(kg).weightForDisplay(locale));
        TEXTS.put("WorkoutExerciseLogView.topWeight", (kg, locale) ->
                exercise(kg, null).topWeight(locale));
        TEXTS.put("WorkoutExerciseLogView.coachRaiseLabel", (kg, locale) ->
                exercise(kg, kg).coachRaiseLabel(locale));
        TEXTS.put("LoadTrendView.Session.kgLabel", (kg, locale) ->
                new LoadTrendView.Session(LocalDateTime.of(2026, 9, 26, 18, 0), kg, "8", false).kgLabel(locale));
    }

    private static WorkoutSetLogView log(BigDecimal kg) {
        return new WorkoutSetLogView(UUID.randomUUID(), (short) 1, "8", kg, null, "8", kg, null, true);
    }

    private static WorkoutExerciseLogView exercise(BigDecimal kg, BigDecimal raise) {
        return new WorkoutExerciseLogView(UUID.randomUUID(), "Panca", null, null, false, raise, false,
                List.of(log(kg)));
    }

    /** Il pezzo del carico in «8 × 62,5 kg». */
    private static String kgOf(String described) {
        return described.substring(described.indexOf("× ") + 2, described.lastIndexOf(" kg"));
    }

    @Test
    @DisplayName("ogni testo di un carico dice lo stesso numero, con il separatore della lingua")
    void everyTextSaysTheSameNumber() {
        Map<Locale, Map<String, String>> expected = Map.of(
                Locale.ITALIAN, Map.of("60.00", "60", "62.50", "62,5", "17.5", "17,5",
                        "102.50", "102,5", "100.00", "100", "2.25", "2,25"),
                Locale.ENGLISH, Map.of("60.00", "60", "62.50", "62.5", "17.5", "17.5",
                        "102.50", "102.5", "100.00", "100", "2.25", "2.25"));
        for (Locale locale : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
            for (String load : LOADS) {
                BigDecimal kg = new BigDecimal(load);
                TEXTS.forEach((name, text) -> assertThat(text.apply(kg, locale))
                        .as(name + " di " + load + " in " + locale)
                        .isEqualTo(expected.get(locale).get(load)));
            }
        }
    }

    /**
     * Il valore di un campo {@code number} vuole il punto in ogni lingua, e niente zeri di coda: il
     * campo del tracker e quello del foglio della scheda (verifiche del taglio 4a, 26/09: il foglio
     * scriveva «60.00», e con la virgola il browser butterebbe il valore - che il salva leggerebbe
     * come un campo svuotato).
     */
    @Test
    @DisplayName("il valore di un campo è «62.5» in ogni lingua, nel tracker e nel foglio della scheda")
    void theFieldValueKeepsThePoint() {
        Map<String, java.util.function.Function<BigDecimal, String>> fields = new LinkedHashMap<>();
        fields.put("WorkoutSetLogView.weightForInput", kg -> log(kg).weightForInput());
        fields.put("PlanSetView.weightForInput", kg ->
                new PlanSetView(UUID.randomUUID(), (short) 1, "8", kg, null).weightForInput());
        fields.forEach((name, field) -> {
            assertThat(field.apply(new BigDecimal("62.50"))).as(name).isEqualTo("62.5");
            assertThat(field.apply(new BigDecimal("100.00"))).as(name).isEqualTo("100");
            assertThat(field.apply(null)).as(name).isNull();
        });
    }

    @Test
    @DisplayName("senza carico non c'è testo, e la serie dice solo le ripetizioni")
    void noLoadNoText() {
        PlanSetView bodyweight = new PlanSetView(UUID.randomUUID(), (short) 1, "12", null, null);
        assertThat(bodyweight.weightForDisplay(Locale.ITALIAN)).isNull();
        assertThat(log(null).describeActual(Locale.ITALIAN)).isEqualTo("8");
        assertThat(log(null).plannedWeightForDisplay(Locale.ITALIAN)).isNull();
    }
}
