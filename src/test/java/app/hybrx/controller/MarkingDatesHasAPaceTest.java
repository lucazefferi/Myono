package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.AthleteResultService;
import app.hybrx.service.PlanBookService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.ProgrammeService;
import app.hybrx.util.RateLimiter;

/**
 * Segnare date sul calendario ha un ritmo per atleta.
 *
 * <p><b>Scan S-097.</b> Ogni data scrive una riga e manda la sua nota al modello per l'embedding,
 * fuori da ogni domanda già contata: {@code POST /events} non aveva nessun limite, e uno script con la
 * sessione chiamava il fornitore in ciclo e faceva crescere {@code athlete_events} senza tetto. Il
 * limite sta prima del salvataggio, perché è il salvataggio a scrivere e a chiamare.
 */
class MarkingDatesHasAPaceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final long PER_HOUR = 3;

    @Test
    @DisplayName("oltre il limite dell'ora la data non si salva, e l'atleta legge perché")
    void pastTheHourlyPaceNothingIsSaved() {
        AthleteEventService events = mock(AthleteEventService.class);
        when(events.add(any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(Optional.empty());
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        AthleteEventController controller = new AthleteEventController(events, mock(AthleteResultService.class),
                mock(app.hybrx.service.RaceRuns.class), currentUser, mock(CurrentAthlete.class), new RateLimiter(), PER_HOUR);

        RedirectAttributesModelMap last = new RedirectAttributesModelMap();
        for (int i = 0; i <= PER_HOUR; i++) {
            last = new RedirectAttributesModelMap();
            controller.add(LocalDate.of(2026, 10, 4), "RACE", "Gara " + i, null, "RUNNING", null, null, null, null, last);
        }

        verify(events, times((int) PER_HOUR)).add(any(), any(), any(), any(), any(), any(), any(), any());
        assertThat(last.getFlashAttributes().get("eventError")).isEqualTo("event.error.tooFast");
    }

    /**
     * <b>Lo stesso secchio anche da {@code POST /piani}.</b> «Nuovo piano» con lo scopo «Gara» segna la
     * gara sul calendario - la stessa scrittura di {@code /events} - e apre un piano: fino al 03/10 lo
     * faceva {@code POST /programma/apri}, che senza il limite lasciava trentacinque righe in trentacinque
     * invii (la crescita senza tetto di S-097 da una seconda porta). Un secchio solo per tutte le porte:
     * due secchi sarebbero il doppio del limite.
     */
    @Test
    @DisplayName("dal modulo «Nuovo piano» le date contano nello stesso limite di /events")
    void theNewPlanDoorCountsInTheSameBucket() {
        AthleteEventService events = mock(AthleteEventService.class);
        PlanBookService book = mock(PlanBookService.class);
        when(book.create(any(), any())).thenReturn(new PlanBookService.Outcome(UUID.randomUUID(), null, null));
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        RateLimiter limiter = new RateLimiter();
        PlanBookController plans = new PlanBookController(book, mock(ProgrammeService.class), events,
                mock(PlannedSessionService.class), currentUser, mock(CurrentAthlete.class), limiter, PER_HOUR,
                mock(app.hybrx.service.OnboardingService.class), mock(app.hybrx.service.GymBuilder.class), mock(app.hybrx.service.WeekAvailabilityService.class));

        RedirectAttributesModelMap last = new RedirectAttributesModelMap();
        for (int i = 0; i <= PER_HOUR; i++) {
            last = new RedirectAttributesModelMap();
            plans.save("RACE", "Gara " + i, null, null, null, null, null, null, "nuova",
                    "Gara " + i, "04/10/2026", null, null, null, null, null, null, null, null, null, null, null, null, null,
                    java.util.Map.of(),
                    Locale.ITALIAN, last);
        }

        verify(book, times((int) PER_HOUR)).create(any(), any());
        assertThat(last.getFlashAttributes().get("planError")).isEqualTo("event.error.tooFast");

        AthleteEventController marking = new AthleteEventController(events,
                mock(AthleteResultService.class), mock(app.hybrx.service.RaceRuns.class), currentUser, mock(CurrentAthlete.class), limiter,
                PER_HOUR);
        RedirectAttributesModelMap after = new RedirectAttributesModelMap();
        marking.add(LocalDate.of(2026, 10, 5), "RACE", "Gara", null, "RUNNING", null, null, null, null, after);
        assertThat(after.getFlashAttributes().get("eventError"))
                .as("e /events trova il secchio gia' pieno")
                .isEqualTo("event.error.tooFast");
        verify(events, never()).add(any(), any(), any(), any(), any(), any(), any(), any());
    }
}
