package app.myono.controller;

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

import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.AthleteResultService;
import app.myono.service.PlanBookService;
import app.myono.service.PlannedSessionService;
import app.myono.service.ProgrammeService;
import app.myono.util.RateLimiter;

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
                mock(app.myono.service.RaceRuns.class), currentUser, mock(CurrentAthlete.class), new RateLimiter(), PER_HOUR);

        RedirectAttributesModelMap last = new RedirectAttributesModelMap();
        for (int i = 0; i <= PER_HOUR; i++) {
            last = new RedirectAttributesModelMap();
            controller.add(LocalDate.of(2026, 10, 4), "RACE", "Gara " + i, null, "RUNNING", null, null, null, null, last);
        }

        verify(events, times((int) PER_HOUR)).add(any(), any(), any(), any(), any(), any(), any(), any());
        assertThat(last.getFlashAttributes().get("eventError")).isEqualTo("event.error.tooFast");
    }

    /**
     * <b>Lo stesso secchio anche da «Nuovo piano».</b> Un piano verso una gara la segna sul calendario - la stessa scrittura di
     * {@code /events}: fino al 03/10 lo faceva {@code POST /programma/apri}, che senza il limite lasciava trentacinque righe in
     * trentacinque invii (la crescita senza tetto di S-097 da una seconda porta). Un secchio solo per tutte le porte: due
     * secchi sarebbero il doppio del limite.
     */
    @Test
    @DisplayName("da «Nuovo piano» le date contano nello stesso limite di /events")
    void theNewPlanDoorCountsInTheSameBucket() {
        NewPlanForTests plan = new NewPlanForTests(PER_HOUR);
        plan.because("RACE");
        plan.questions.towards(null, "HALF", null, "3", null, plan.session, new RedirectAttributesModelMap());
        for (int i = 0; i < PER_HOUR; i++) {
            assertThat(plan.on("TUESDAY", "SUNDAY")).isEqualTo("redirect:/piani/proposta");
        }
        RedirectAttributesModelMap last = new RedirectAttributesModelMap();
        plan.on(java.util.List.of("TUESDAY", "SUNDAY"), null, null, null, last);
        assertThat(NewPlanForTests.flash(last)).containsEntry("planError", "event.error.tooFast");

        AthleteEventController marking = new AthleteEventController(plan.events,
                mock(AthleteResultService.class), mock(app.myono.service.RaceRuns.class), plan.currentUser, plan.athlete, plan.limiter,
                PER_HOUR);
        RedirectAttributesModelMap after = new RedirectAttributesModelMap();
        marking.add(LocalDate.of(2026, 10, 5), "RACE", "Gara", null, "RUNNING", null, null, null, null, after);
        assertThat(after.getFlashAttributes().get("eventError"))
                .as("e /events trova il secchio gia' pieno")
                .isEqualTo("event.error.tooFast");
        verify(plan.events, never()).add(any(), any(), any(), any(), any(), any(), any(), any());
    }
}
