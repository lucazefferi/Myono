package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.model.Role;
import app.hybrx.model.SportType;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.PlanBookService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.ProgrammeService;
import app.hybrx.util.RateLimiter;

/**
 * «Più discipline insieme» nel modulo «Nuovo piano» (31/10, DA-FARE §55): il server legge le discipline spuntate e le loro
 * volte, passa il mix al servizio con la somma come sedute a settimana, e rifiuta con la frase quello che non torna.
 */
class AMixedPlanIsReadFromTheFormTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final PlanBookService book = mock(PlanBookService.class);
    private final app.hybrx.service.OnboardingService onboarding = mock(app.hybrx.service.OnboardingService.class);
    private final PlanBookController controller;

    AMixedPlanIsReadFromTheFormTest() {
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        controller = new PlanBookController(book, mock(ProgrammeService.class), mock(AthleteEventService.class),
                mock(PlannedSessionService.class), currentUser, mock(CurrentAthlete.class), new RateLimiter(), 30,
                onboarding);
        when(book.create(any(), any())).thenReturn(new PlanBookService.Outcome(UUID.randomUUID(), null, null, 20, 0));
    }

    private RedirectAttributesModelMap send(List<String> mix, Map<String, String> times) {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        sent(mix, times, redirect);
        return redirect;
    }

    private String sent(List<String> mix, Map<String, String> times, RedirectAttributesModelMap redirect) {
        return controller.save("IMPROVE_SPORT", "Tre sport", "MIX", null, "settimane", "4", null, null, null, null, null,
                null, (short) 3, List.of("SATURDAY", "SUNDAY"), null, null, null, null, null, mix, times,
                Locale.ITALIAN, redirect);
    }

    /**
     * Dalla configurazione ancora aperta (31/10, «Il tuo allenamento»), il piano creato riporta alla sua sezione; a
     * configurazione chiusa, alla pagina del piano come sempre.
     */
    @Test
    @DisplayName("un piano creato con la configurazione aperta torna alla sezione del piano")
    void aPlanFromTheSetupGoesBackToIt() {
        when(onboarding.isOpen(ATHLETE)).thenReturn(true);
        assertThat(sent(List.of("RUNNING", "STRENGTH"), Map.of("volte_RUNNING", "2", "volte_STRENGTH", "2"),
                new RedirectAttributesModelMap())).isEqualTo("redirect:/welcome/plan#piano");

        when(onboarding.isOpen(ATHLETE)).thenReturn(false);
        assertThat(sent(List.of("RUNNING", "STRENGTH"), Map.of("volte_RUNNING", "2", "volte_STRENGTH", "2"),
                new RedirectAttributesModelMap())).startsWith("redirect:/piani/");
    }

    @Test
    @DisplayName("corsa 2 e palestra 2: il mix al servizio, quattro sedute a settimana, la prima disciplina come quella del piano")
    void theMixReachesTheService() {
        send(List.of("RUNNING", "STRENGTH"), Map.of("volte_RUNNING", "2", "volte_STRENGTH", "2"));

        ArgumentCaptor<PlanBookService.Request> asked = ArgumentCaptor.forClass(PlanBookService.Request.class);
        verify(book).create(eq(ATHLETE), asked.capture());
        assertThat(asked.getValue().mix().column()).isEqualTo("RUNNING:2,STRENGTH:2");
        assertThat(asked.getValue().daysPerWeek()).isEqualTo((short) 4);
        assertThat(asked.getValue().discipline()).isEqualTo(SportType.RUNNING);
    }

    @Test
    @DisplayName("una disciplina sola, sei volte, o più di sette sedute: la frase, e niente piano")
    void whatDoesNotAddUpIsRefused() {
        for (var wrong : List.of(
                new Object[] {List.of("RUNNING"), Map.of("volte_RUNNING", "2")},
                new Object[] {List.of("RUNNING", "STRENGTH"), Map.of("volte_RUNNING", "6", "volte_STRENGTH", "1")},
                new Object[] {List.of("RUNNING", "STRENGTH"), Map.of("volte_RUNNING", "5", "volte_STRENGTH", "3")},
                new Object[] {List.of("RUNNING", "CYCLING"), Map.of("volte_RUNNING", "2", "volte_CYCLING", "2")})) {
            @SuppressWarnings("unchecked")
            RedirectAttributesModelMap redirect = send((List<String>) wrong[0], (Map<String, String>) wrong[1]);
            assertThat(redirect.getFlashAttributes().get("planError")).as(wrong[1].toString())
                    .isEqualTo("trainingPlan.error.mix");
        }
        verify(book, never()).create(any(), any());
    }
}
