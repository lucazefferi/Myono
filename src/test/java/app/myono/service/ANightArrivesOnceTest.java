package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import app.myono.dto.HealthReadWindow;
import app.myono.dto.HealthSleepUpload;
import app.myono.dto.HealthSleepView;
import app.myono.repository.HealthConsentRepository;
import app.myono.repository.HealthSleepRepository;

/**
 * Una notte arrivata per la prima volta lo dice, una volta (23/11): il buongiorno scritto senza la notte appena passata la
 * aspetta, e il coach riprende i suoi consigli quando arriva ({@code DayBookends.onNightArrived}). Una notte già scritta,
 * riletta a ogni apertura dell'app, non lo dice più, o il coach riscriverebbe a ogni sincronizzazione.
 */
class ANightArrivesOnceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 23);
    private static final Instant NOW = Instant.parse("2026-11-23T07:24:00Z");

    private static List<HealthReadWindow> windows() {
        return List.of(new HealthReadWindow(TODAY.minusDays(1), NOW.minusSeconds(200_000), NOW.minusSeconds(100_000)),
                new HealthReadWindow(TODAY, NOW.minusSeconds(60_000), NOW));
    }

    @Test
    @DisplayName("solo le notti nuove, con del sonno, e niente quando non ce n'è una nuova")
    void onlyTheNewNights() {
        HealthSleepRepository repository = mock(HealthSleepRepository.class);
        HealthConsentRepository consents = mock(HealthConsentRepository.class);
        when(consents.readUnderConsent(eq(ATHLETE), eq(HealthConsentRepository.SLEEP), any())).thenReturn(true);
        when(repository.nightsBetween(ATHLETE, TODAY.minusDays(1), TODAY)).thenReturn(List.of(
                new HealthSleepView("HEALTHKIT", TODAY.minusDays(1), "Europe/Rome", 289)));
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        HealthSleepService service = new HealthSleepService(repository, consents, true);
        service.setEvents(events);

        service.save(ATHLETE, new HealthSleepUpload("ticket", true, "HEALTHKIT", List.of(
                new HealthSleepUpload.Night(TODAY.minusDays(1), 289), new HealthSleepUpload.Night(TODAY, 202))),
                "Europe/Rome", NOW, windows());

        ArgumentCaptor<HealthSleepService.NightsArrived> arrived =
                ArgumentCaptor.forClass(HealthSleepService.NightsArrived.class);
        verify(events).publishEvent(arrived.capture());
        assertThat(arrived.getValue().dates()).as("la notte di ieri c'era già").containsExactly(TODAY);

        ApplicationEventPublisher again = mock(ApplicationEventPublisher.class);
        service.setEvents(again);
        when(repository.nightsBetween(ATHLETE, TODAY, TODAY)).thenReturn(List.of(
                new HealthSleepView("HEALTHKIT", TODAY, "Europe/Rome", 202)));
        service.save(ATHLETE, new HealthSleepUpload("ticket", true, "HEALTHKIT", List.of(
                new HealthSleepUpload.Night(TODAY, 202))), "Europe/Rome", NOW, windows());
        verify(again, never()).publishEvent(any(Object.class));
    }
}
