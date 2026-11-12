package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import app.myono.model.AthleteResult;
import app.myono.model.SportType;

/**
 * <b>Il coach sa gli ultimi test</b> (07/11, Luca: «Correzione 4 ok», cioè i risultati dei test nel prompt). Per disciplina il
 * test più recente, con le alzate e il massimale stimato da Java, o il tempo con il passo; i giorni contati da Java. Un test
 * più vecchio della stessa disciplina non si ripete, e senza test non esce niente.
 */
class TheCoachKnowsTheLatestTestsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 7);

    private static AthleteResult result(SportType sport, LocalDate on) throws Exception {
        var constructor = AthleteResult.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        AthleteResult result = constructor.newInstance();
        ReflectionTestUtils.setField(result, "sport", sport);
        ReflectionTestUtils.setField(result, "happenedOn", on);
        return result;
    }

    @Test
    @DisplayName("le alzate con il massimale stimato, la corsa con il passo, una riga per disciplina, la più recente")
    void theLatestPerDiscipline() throws Exception {
        AthleteResult strength = result(SportType.STRENGTH, TODAY.minusDays(1));
        strength.recordTest(null, new BigDecimal("80"), (short) 5, new BigDecimal("90"), (short) 5, new BigDecimal("100"),
                (short) 5);
        AthleteResult run = result(SportType.RUNNING, TODAY);
        run.record(1500, new BigDecimal("5000"), null, null, null);
        AthleteResult olderRun = result(SportType.RUNNING, TODAY.minusDays(40));
        olderRun.record(1620, new BigDecimal("5000"), null, null, null);

        StringBuilder text = new StringBuilder();
        TestFacts.appendTo(text, List.of(run, strength, olderRun), TODAY);

        assertThat(text.toString()).startsWith(TestFacts.HEADER)
                .contains("- RUNNING, 2026-11-07 (0 days ago): 5 km in 25:00 (5:00/km)")
                .contains("- STRENGTH, 2026-11-06 (1 day ago): squat 80x5 (estimated max 90 kg); bench press 90x5"
                        + " (estimated max 101.3 kg); deadlift 100x5 (estimated max 112.5 kg)")
                .doesNotContain("27:00");
    }

    @Test
    @DisplayName("senza test, niente blocco")
    void nothingWithoutTests() {
        StringBuilder text = new StringBuilder();
        TestFacts.appendTo(text, List.of(), TODAY);
        assertThat(text).isEmpty();
    }
}
