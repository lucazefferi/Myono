package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.hybrx.dto.AthleteNow;
import app.hybrx.model.BodyArea;
import app.hybrx.repository.PainReportRepository;
import app.hybrx.repository.PainReportRepository.PainReport;

/**
 * «Come va?» sulla home (lotto 3, 06/10): la home richiede un dolore due giorni dopo l'ultimo numero, uno alla volta, e
 * al settimo giorno da 3 in su propone di segnarlo fra gli infortuni. Decisioni di Luca del 05/10, mock del 06/10.
 */
class PainFollowUpTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    /** Martedì 06/10/2026, alle 9. */
    private static final AthleteNow NOW = new AthleteNow(ROME, LocalDate.of(2026, 10, 6), LocalTime.of(9, 0));

    private final PainReportRepository pains = mock(PainReportRepository.class);
    private final PainFollowUp followUp = new PainFollowUp(pains, messages());

    private static ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        return messages;
    }

    private static PainReport pain(BodyArea area, BodyArea.Side side, int intensity, LocalDate started,
            LocalDate rated) {
        Instant at = rated.atTime(20, 30).atZone(ROME).toInstant();
        return new PainReport(area, side, intensity, started, at);
    }

    @Test
    @DisplayName("l'ultimo numero di sabato 04/10: martedì la home chiede come va, con il giorno e il numero")
    void twoDaysAfterTheHomeAsks() {
        when(pains.openFor(ATHLETE)).thenReturn(List.of(pain(BodyArea.KNEE, BodyArea.Side.RIGHT, 5,
                LocalDate.of(2026, 10, 3), LocalDate.of(2026, 10, 4))));

        PainFollowUp.Ask ask = followUp.dueFor(ATHLETE, NOW, Locale.ITALIAN).orElseThrow();

        assertThat(ask.where()).isEqualTo("Ginocchio, lato destro");
        assertThat(ask.lastTime()).isEqualTo("Domenica 04/10");
        assertThat(ask.intensity()).isEqualTo(5);
        assertThat(ask.injuryDue()).as("cominciato tre giorni fa").isFalse();
    }

    @Test
    @DisplayName("un numero di ieri non si richiede; fra due dovuti, il più vecchio")
    void notBeforeAndTheOldestFirst() {
        PainReport yesterday = pain(BodyArea.KNEE, BodyArea.Side.RIGHT, 5, LocalDate.of(2026, 10, 1),
                LocalDate.of(2026, 10, 5));
        when(pains.openFor(ATHLETE)).thenReturn(List.of(yesterday));
        assertThat(followUp.dueFor(ATHLETE, NOW, Locale.ITALIAN)).isEmpty();

        PainReport older = pain(BodyArea.SHOULDER, BodyArea.Side.NONE, 4, LocalDate.of(2026, 9, 30),
                LocalDate.of(2026, 10, 2));
        PainReport newer = pain(BodyArea.CALF, BodyArea.Side.LEFT, 3, LocalDate.of(2026, 10, 3),
                LocalDate.of(2026, 10, 4));
        when(pains.openFor(ATHLETE)).thenReturn(List.of(yesterday, newer, older));
        assertThat(followUp.dueFor(ATHLETE, NOW, Locale.ITALIAN)).get().extracting(PainFollowUp.Ask::area)
                .isEqualTo(BodyArea.SHOULDER);
    }

    @Test
    @DisplayName("al settimo giorno da 3 in su si propone l'infortunio, con il giorno in cui è cominciato; da 2 no")
    void theSeventhDay() {
        when(pains.openFor(ATHLETE)).thenReturn(List.of(pain(BodyArea.KNEE, BodyArea.Side.RIGHT, 4,
                LocalDate.of(2026, 9, 29), LocalDate.of(2026, 10, 3))));
        PainFollowUp.Ask ask = followUp.dueFor(ATHLETE, NOW, Locale.ITALIAN).orElseThrow();
        assertThat(ask.injuryDue()).isTrue();
        assertThat(ask.since()).isEqualTo("martedì 29/09");

        when(pains.openFor(ATHLETE)).thenReturn(List.of(pain(BodyArea.KNEE, BodyArea.Side.RIGHT, 2,
                LocalDate.of(2026, 9, 29), LocalDate.of(2026, 10, 3))));
        assertThat(followUp.dueFor(ATHLETE, NOW, Locale.ITALIAN).orElseThrow().injuryDue()).isFalse();
    }
}
