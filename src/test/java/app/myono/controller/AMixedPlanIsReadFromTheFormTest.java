package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.PlanBookService;
import app.myono.service.PlannedSessionService;
import app.myono.service.ProgrammeService;
import app.myono.util.RateLimiter;

/**
 * Più discipline nel modulo «Nuovo piano» (31/10, DA-FARE §55; dal 01/11 la prima è quella di «Quale sport» e le altre
 * arrivano dai menu sotto, «altra»): il server legge le discipline e i loro giorni, passa il mix al servizio con la somma
 * come sedute a settimana, e rifiuta con la frase quello che non torna. Un menu lasciato su «Scegli» non fa un mix.
 */
class AMixedPlanIsReadFromTheFormTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final PlanBookService book = mock(PlanBookService.class);
    private final app.myono.service.OnboardingService onboarding = mock(app.myono.service.OnboardingService.class);
    private final PlanBookController controller;

    AMixedPlanIsReadFromTheFormTest() {
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        controller = new PlanBookController(book, mock(ProgrammeService.class), mock(AthleteEventService.class),
                mock(PlannedSessionService.class), currentUser, mock(CurrentAthlete.class), new RateLimiter(), 30,
                onboarding, mock(app.myono.service.GymBuilder.class), mock(app.myono.service.WeekAvailabilityService.class));
        when(book.create(any(), any())).thenReturn(new PlanBookService.Outcome(UUID.randomUUID(), null, null, 20, 0, 0));
    }

    private RedirectAttributesModelMap send(List<String> sports, Map<String, String> times) {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        sent(sports, times, redirect);
        return redirect;
    }

    /** La prima disciplina va in «disciplina», le altre in «altra», come le manda il modulo. */
    private String sent(List<String> sports, Map<String, String> times, RedirectAttributesModelMap redirect) {
        return sent(sports, times, null, redirect);
    }

    private String sent(List<String> sports, Map<String, String> times, List<String> off, RedirectAttributesModelMap redirect) {
        return controller.save("IMPROVE_SPORT", "Tre sport", sports.get(0), null, "settimane", "4", null, null, null, null,
                null, null, (short) 3, null, null, null, null, null,
                sports.subList(1, sports.size()), null, null, null, off, null, times, Locale.ITALIAN, redirect);
    }

    /**
     * Luca, 03/11: «Creazione rimetti selezione di giorni in cui non puoi allenarti che non vengano messi nel piano». Le caselle
     * spuntate arrivano al piano come giorni «no» (che il generatore somma ai riposi degli orari); una manomessa si ignora.
     */
    @Test
    @DisplayName("i giorni in cui non puoi allenarti arrivano al piano; una casella che non è un giorno si ignora")
    void theDaysOffReachThePlan() {
        sent(List.of("STRENGTH", "RUNNING"), Map.of("volte_STRENGTH", "3", "volte_RUNNING", "3"),
                List.of("SATURDAY", "sunday", "PIZZA"), new RedirectAttributesModelMap());
        org.mockito.ArgumentCaptor<PlanBookService.Request> request =
                org.mockito.ArgumentCaptor.forClass(PlanBookService.Request.class);
        org.mockito.Mockito.verify(book).create(any(), request.capture());
        assertThat(request.getValue().daysOff())
                .containsExactlyInAnyOrder(java.time.DayOfWeek.SATURDAY, java.time.DayOfWeek.SUNDAY);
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
    @DisplayName("palestra 3 e corsa 2: il mix al servizio, cinque sedute a settimana, la prima disciplina come quella del piano")
    void theFirstMenuAndTheOtherMake() {
        send(List.of("STRENGTH", "RUNNING"), Map.of("volte_STRENGTH", "3", "volte_RUNNING", "2"));

        ArgumentCaptor<PlanBookService.Request> asked = ArgumentCaptor.forClass(PlanBookService.Request.class);
        verify(book).create(eq(ATHLETE), asked.capture());
        assertThat(asked.getValue().mix().column()).isEqualTo("STRENGTH:3,RUNNING:2");
        assertThat(asked.getValue().daysPerWeek()).isEqualTo((short) 5);
        assertThat(asked.getValue().discipline()).isEqualTo(SportType.STRENGTH);
    }

    @Test
    @DisplayName("un menu di un'altra disciplina lasciato su «Scegli»: un piano di una disciplina, con i suoi giorni")
    void anEmptyMenuIsNotAMix() {
        send(Arrays.asList("STRENGTH", "", null), Map.of("volte_STRENGTH", "3"));

        ArgumentCaptor<PlanBookService.Request> asked = ArgumentCaptor.forClass(PlanBookService.Request.class);
        verify(book).create(eq(ATHLETE), asked.capture());
        assertThat(asked.getValue().mix().isMixed()).isFalse();
        assertThat(asked.getValue().daysPerWeek()).as("i giorni della domanda di sempre").isEqualTo((short) 3);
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
    @DisplayName("sei volte, più di sette sedute, una disciplina che non si mescola o ripetuta: la frase, e niente piano")
    void whatDoesNotAddUpIsRefused() {
        for (var wrong : List.of(
                new Object[] {List.of("RUNNING", "RUNNING"), Map.of("volte_RUNNING", "2")},
                new Object[] {List.of("ALTRO", "RUNNING"), Map.of("volte_RUNNING", "2")},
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
