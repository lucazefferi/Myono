package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import app.hybrx.dto.HealthStepsUpload;
import app.hybrx.repository.HealthConsentRepository;
import app.hybrx.repository.HealthStepsRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HealthStepsServiceTest {
    @Test
    void rejectsRepeatedOrUnrequestedDaysBeforeWritingAnyData() {
        var repository = mock(HealthStepsRepository.class);
        var consents = mock(HealthConsentRepository.class);
        var service = new HealthStepsService(repository, consents, true);
        var now = Instant.parse("2026-09-15T12:00:00Z");
        var plan = HealthReadPlan.windows(ZoneId.of("UTC"), now);
        var day = new HealthStepsUpload.Day(LocalDate.of(2026, 9, 15), 100);
        for (var days : List.of(List.of(day, day),
                List.of(new HealthStepsUpload.Day(LocalDate.of(2020, 1, 1), 100)))) {
            assertThatThrownBy(() -> service.save(UUID.randomUUID(),
                    new HealthStepsUpload("ticket", true, "HEALTHKIT", days), "UTC", now, plan))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        // Nothing written, and nothing recorded either: a refused upload must not leave a
        // consent behind saying the athlete agreed to a read that never happened.
        verifyNoInteractions(repository, consents);
    }
}
