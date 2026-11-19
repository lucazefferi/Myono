package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.repository.LabRepository;

/**
 * Luca, 20/11: <i>«il coach deve SEMPRE tenerne conto»</i>. I referti medici arrivano al coach da dove arrivano le analisi
 * ({@link LabFacts}, chiamato dalla chat e da chi scrive un piano o una scheda), senza un interruttore, e dal 20/11 anche nei
 * riquadri della home che consigliano ({@code DashboardCommentService.contextFor}).
 */
class TheCoachAlwaysGetsTheReportsTest {

    @Test
    @DisplayName("chi legge i fatti delle analisi riceve anche i referti: stesso blocco, nessun interruttore")
    void theLabBlockCarriesTheReports() {
        ReportFacts reports = mock(ReportFacts.class);
        LabRepository labs = mock(LabRepository.class);
        UUID athlete = UUID.randomUUID();
        LocalDate today = LocalDate.of(2026, 11, 20);

        new LabFacts(labs, reports).appendTo(new StringBuilder(), athlete, today);

        verify(reports).appendTo(any(StringBuilder.class), org.mockito.ArgumentMatchers.eq(athlete),
                org.mockito.ArgumentMatchers.eq(today));
    }

    @Test
    @DisplayName("senza i referti (le prove che costruiscono a mano) il blocco delle analisi è quello di prima")
    void withoutReportsNothingChanges() {
        StringBuilder text = new StringBuilder();
        new LabFacts(mock(LabRepository.class)).appendTo(text, UUID.randomUUID(), LocalDate.of(2026, 11, 20));
        assertThat(text).isEmpty();
    }
}
