package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.LabLine;
import app.myono.dto.LabReading;
import app.myono.repository.LabRepository;

/**
 * Le analisi arrivano al coach (25/10, «Mandalo al coach»): l'ultimo valore di ogni esame del catalogo, per chiave, con
 * i giorni contati da Java e «sotto il riferimento» detto da Java, e la regola che non sono una diagnosi.
 */
class TheCoachReadsTheLabResultsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 25);

    private static LabReading reading(String key, String name, String value, String low, String high, LocalDate on) {
        return new LabReading(UUID.randomUUID(), on, "Lab", new LabLine(key, name, new BigDecimal(value), "ng/mL",
                low == null ? null : new BigDecimal(low), high == null ? null : new BigDecimal(high)));
    }

    @Test
    @DisplayName("gli esami del catalogo per chiave, con i giorni e il giudizio del riferimento; gli altri contati")
    void theCatalogueGoesByKeyAndTheRestIsCounted() {
        StringBuilder text = new StringBuilder();
        LabFacts.appendTo(text, List.of(
                reading("ferritin", "Ferritina", "28", "30", "400", TODAY.minusDays(4)),
                reading("hemoglobin", "Emoglobina", "14.2", "13.5", "17.5", TODAY.minusDays(4)),
                reading("ck", "CPK", "420", null, "190", TODAY.minusDays(130)),
                reading("x-digossinemia", "Digossinemia", "1.1", null, null, TODAY.minusDays(4))), TODAY);

        assertThat(text.toString())
                .contains("LAB RESULTS")
                .contains("- ferritin: 28 ng/mL, taken 4 days ago; laboratory range 30–400 - BELOW the range")
                .contains("- hemoglobin: 14.2 ng/mL, taken 4 days ago; laboratory range 13.5–17.5 - within the range")
                .contains("- ck: 420 ng/mL, taken 130 days ago; laboratory range < 190 - ABOVE the range")
                .contains("- and 1 other test not listed here")
                .as("il nome scritto dall'atleta non arriva al messaggio di sistema").doesNotContain("Digossinemia")
                .doesNotContain("Ferritina")
                .contains(LabFacts.INSTRUCTIONS);
        assertThat(LabFacts.INSTRUCTIONS).contains("not a diagnosis").contains("never a supplement")
                .contains("their doctor");
    }

    @Test
    @DisplayName("senza analisi, o con il consenso alle analisi spento, il blocco non c'è")
    void nothingToSayIsNothing() {
        StringBuilder text = new StringBuilder();
        LabFacts.appendTo(text, List.of(), TODAY);
        assertThat(text).isEmpty();

        LabRepository labs = mock(LabRepository.class);
        UUID athlete = UUID.randomUUID();
        when(labs.latestForTheCoach(athlete)).thenReturn(List.of());
        new LabFacts(labs).appendTo(text, athlete, TODAY);
        assertThat(text).isEmpty();
        verify(labs).latestForTheCoach(athlete);
    }
}
