package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import app.myono.dto.HealthStepsView;
import static org.mockito.Mockito.*;
import app.myono.dto.HealthStepsUpload;
import app.myono.repository.HealthConsentRepository;
import app.myono.repository.HealthStepsRepository;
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

    /**
     * La casella dei passi della home riparte da zero alle 04:00 (Luca, 21/10, con la home alle 09:47 che diceva ancora
     * «7212 del giorno 20/10»: «alle 04:00 ora locale dobbiamo azzerare il contatore»). È il giorno alimentare, lo stesso
     * del monitor dei pasti: fra mezzanotte e le 04:00 resta quello di ieri.
     */
    @Test
    void theHomeCountsTheStepsOfTheDayThatBeganAtFour() {
        var repository = mock(HealthStepsRepository.class);
        var service = new HealthStepsService(repository, mock(HealthConsentRepository.class), true);
        var athlete = UUID.randomUUID();
        var today = LocalDate.of(2026, 10, 21);
        var yesterday = new HealthStepsView("HEALTHKIT", today.minusDays(1), "Europe/Rome", 7212);

        when(repository.latest(athlete)).thenReturn(java.util.Optional.empty());
        assertThat(service.forTheHome(athlete, today)).as("mai letto niente: la casella non c'è").isEmpty();

        when(repository.latest(athlete)).thenReturn(java.util.Optional.of(yesterday));
        when(repository.ofDay(athlete, today)).thenReturn(java.util.Optional.empty());
        assertThat(service.forTheHome(athlete, today)).as("di oggi ancora niente: zero, di oggi")
                .contains(new HealthStepsView("HEALTHKIT", today, "Europe/Rome", 0));

        var morning = new HealthStepsView("HEALTHKIT", today, "Europe/Rome", 1450);
        when(repository.ofDay(athlete, today)).thenReturn(java.util.Optional.of(morning));
        assertThat(service.forTheHome(athlete, today)).contains(morning);

        assertThat(new HealthStepsService(repository, mock(HealthConsentRepository.class), false)
                .forTheHome(athlete, today)).as("pilota spento").isEmpty();
    }

    /**
     * Davide, 14/12, a riposo: Salute con «Movimento 0 kcal» e il riposo a 947, e la Home «0 kcal, in arrivo dal telefono».
     * Senza campioni attivi la somma di Salute non c'è, e il telefono manda il giorno con il solo riposo: sono zero attive.
     */
    @Test
    void aRestDayIsZeroActiveNotLate() {
        var repository = mock(HealthStepsRepository.class);
        var service = new HealthStepsService(repository, mock(HealthConsentRepository.class), true);
        var athlete = UUID.randomUUID();
        var today = LocalDate.of(2026, 12, 14);
        when(repository.energyOf(athlete, today)).thenReturn(java.util.Optional.empty());
        when(repository.basalOf(athlete, today)).thenReturn(java.util.Optional.of(947));

        when(repository.sendsEnergySince(athlete, today.minusDays(7))).thenReturn(true);
        assertThat(service.energyOf(athlete, today)).contains(new HealthStepsRepository.DayEnergy(0, 947));

        when(repository.sendsEnergySince(athlete, today.minusDays(7))).thenReturn(false);
        assertThat(service.energyOf(athlete, today)).as("un telefono che le attive non le manda mai").isEmpty();
    }
}
