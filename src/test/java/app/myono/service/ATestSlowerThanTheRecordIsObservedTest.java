package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;

import app.myono.model.RunDistance;
import app.myono.model.SupportedLanguage;

/**
 * <b>A test or a race slower than the record of its distance is an observation</b> (26/12: «Perché non c'è una nuova
 * osservazione "hai peggiorato il tempo sui 5km"», after a 5 km test in 25:12 against the 23:12 of September; and «Osservazione
 * ora!!»). The latest one per distance counts; a later one that holds the record takes it down.
 */
class ATestSlowerThanTheRecordIsObservedTest {

    private static final Map<RunDistance, HistoryAndRecordsService.Best> SEPTEMBER = Map.of(RunDistance.FIVE_K,
            new HistoryAndRecordsService.Best(23 * 60 + 12, LocalDate.of(2026, 9, 27)));

    private static RecordEvidence.Timed fiveKm(boolean race, int seconds) {
        return new RecordEvidence.Timed(race,
                HistoryAndRecordsService.againstTheRecord(SEPTEMBER, 5000, seconds).orElseThrow());
    }

    @Test
    @DisplayName("il test dei 5 km in 25:12 contro il record di 23:12: l'osservazione, scritta senza numeri, e i tempi a parte")
    void theSlowerTestIsObserved() {
        List<HabitFact> facts = RecordEvidence.of(List.of(fiveKm(false, 25 * 60 + 12)));

        assertThat(facts).hasSize(1);
        HabitFact fact = facts.get(0);
        assertThat(fact.key()).isEqualTo("record.slower.5k");
        assertThat(sentences().of(fact, SupportedLanguage.ITALIAN))
                .isEqualTo("Il tuo ultimo test di 5 km è più lento del tuo record.");
        assertThat(sentences().detailOf(fact, SupportedLanguage.ITALIAN)).isEqualTo("25:12 contro il record di 23:12");
        assertThat(sentences().of(RecordEvidence.of(List.of(fiveKm(true, 25 * 60 + 12))).get(0), SupportedLanguage.ITALIAN))
                .as("una gara").isEqualTo("La tua ultima gara di 5 km è più lenta del tuo record.");
    }

    @Test
    @DisplayName("conta l'ultimo per distanza: un test più recente che vale il record toglie l'osservazione")
    void theLatestPerDistanceCounts() {
        assertThat(RecordEvidence.of(List.of(fiveKm(false, 23 * 60), fiveKm(false, 25 * 60 + 12)))).isEmpty();
        assertThat(RecordEvidence.of(List.of())).isEmpty();
        assertThat(HistoryAndRecordsService.againstTheRecord(SEPTEMBER, 7000, 40 * 60))
                .as("un 7 km non ha un record").isEmpty();
    }

    private static HabitSentences sentences() {
        ReloadableResourceBundleMessageSource source = new ReloadableResourceBundleMessageSource();
        source.setBasename("file:" + Path.of("src/main/resources").resolve("messages").toString().replace('\\', '/'));
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return new HabitSentences(source);
    }
}
