package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.dto.ParsedActivity;
import app.hybrx.dto.ParsedSample;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un file {@code .FIT} lascia nel database quello che serve ai grafici, non tutto quello che porta.
 *
 * <p><b>Scan S-088.</b> Un file valido da 2,86 MiB, scritto con l'SDK Garmin, portava mezzo milione di
 * letture, e l'import le scriveva tutte: una richiesta da venti file riempiva il volume del database e
 * l'applicazione si fermava per tutti. Ora un'attività tiene al massimo
 * {@link FitImportService#MOST_SAMPLES_KEPT} letture, diradate in modo uniforme, e solo quelle dentro
 * la sua sessione.
 */
class AFitFileKeepsWhatAChartNeedsTest {

    private static final Instant START = Instant.parse("2026-09-24T07:00:00Z");

    private static ParsedSample at(Instant time) {
        return new ParsedSample(time, 140, null, null, null, null, null, null);
    }

    private static ParsedActivity session(int durationSeconds, List<ParsedSample> samples) {
        return new ParsedActivity(START, "RUNNING", durationSeconds, durationSeconds, null, null,
                null, null, null, null, null, null, samples);
    }

    @Test
    @DisplayName("mezzo milione di letture diventano poche migliaia, con la prima e l'ultima")
    void halfAMillionReadingsAreThinned() {
        List<ParsedSample> samples = new ArrayList<>();
        for (int second = 0; second < 499_999; second++) {
            samples.add(at(START.plusSeconds(second)));
        }

        List<ParsedSample> kept = FitImportService.samplesToKeep(session(499_999, samples));

        assertThat(kept).hasSizeLessThanOrEqualTo(FitImportService.MOST_SAMPLES_KEPT)
                .hasSizeGreaterThan(FitImportService.MOST_SAMPLES_KEPT - 2);
        assertThat(kept.get(0)).isSameAs(samples.get(0));
        assertThat(kept.get(kept.size() - 1)).isSameAs(samples.get(samples.size() - 1));
    }

    @Test
    @DisplayName("una lettura datata fuori dalla sessione non è della sessione")
    void readingsOutsideTheSessionAreDropped() {
        List<ParsedSample> samples = new ArrayList<>();
        for (int second = 0; second < 600; second++) {
            samples.add(at(START.plusSeconds(second)));
        }
        samples.add(at(START.plusSeconds(10L * 365 * 24 * 3600)));
        samples.add(at(START.minusSeconds(3600)));

        List<ParsedSample> kept = FitImportService.samplesToKeep(session(600, samples));

        assertThat(kept).hasSize(600).allSatisfy(sample ->
                assertThat(sample.time()).isBetween(START, START.plusSeconds(600)));
    }

    @Test
    @DisplayName("una sessione normale resta com'è")
    void anOrdinarySessionIsUntouched() {
        List<ParsedSample> samples = new ArrayList<>();
        for (int second = 0; second < 1800; second++) {
            samples.add(at(START.plusSeconds(second)));
        }

        assertThat(FitImportService.samplesToKeep(session(1800, samples))).isEqualTo(samples);
    }
}
