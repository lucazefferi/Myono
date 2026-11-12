package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.SchedulePlanService;

/**
 * <b>Solo «Salva il piano» scrive</b> (DA-FARE §37 L2): gli altri comandi della pagina di un piano di schede rimandano la
 * pagina com'era. Il primo bottone del modulo e' un «resta» nascosto, quello che preme Invio nel titolo, e senza script «+
 * Aggiungi una scheda a un giorno» e' un bottone del modulo («apri»): la prima stesura li prendeva tutti e due per «crea», e
 * Invio nel nome metteva il piano in calendario. <b>E dal 02/11 la pagina che componeva un piano nuovo non crea niente</b>
 * (DA-FARE §65, una strada sola): un suo comando, da una pagina aperta prima del rilascio, porta a «Nuovo piano».
 */
class OnlyPutOnTheCalendarWritesTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final String MONDAY = "MONDAY:" + UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();

    private final SchedulePlanService plans = mock(SchedulePlanService.class);
    private final SchedulePlanController controller;

    OnlyPutOnTheCalendarWritesTest() {
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(ATHLETE, "a@example.com", "Atleta", Role.USER));
        controller = new SchedulePlanController(plans, users, new app.myono.util.RateLimiter(), 30);
    }

    @Test
    @DisplayName("Invio nel titolo e «Aggiungi» senza script non creano niente, e la pagina torna com'era")
    void otherCommandsKeepThePage() {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        assertThat(controller.editCommand(PLAN, "resta", "Base", List.of(MONDAY), "8", null, null, null, null,
                new MockHttpSession(), redirect))
                .isEqualTo("redirect:/piani/" + PLAN + "/modifica");
        RedirectAttributesModelMap open = new RedirectAttributesModelMap();
        assertThat(controller.editCommand(PLAN, "apri", "Base", List.of(MONDAY), "8", null, null, null, null,
                new MockHttpSession(), open))
                .endsWith("#aggiungi");
        assertThat(open.getFlashAttributes().get("addOpen")).isEqualTo(true);
        verify(plans, never()).edit(any(), any(), any());
        assertThat(((SchedulePlanController.Draft) redirect.getFlashAttributes().get("draft")).entries())
                .containsExactly(MONDAY);
    }

    @Test
    @DisplayName("«Aggiungi» mette la scheda nel giorno; «Salva il piano» lo riscrive e porta al piano")
    void addThenSave() {
        UUID schedule = UUID.randomUUID();
        RedirectAttributesModelMap added = new RedirectAttributesModelMap();
        controller.editCommand(PLAN, "aggiungi", null, List.of(MONDAY), "8", null, null, "TUESDAY", schedule.toString(),
                new MockHttpSession(), added);
        assertThat(((SchedulePlanController.Draft) added.getFlashAttributes().get("draft")).entries())
                .containsExactly(MONDAY, "TUESDAY:" + schedule);

        when(plans.edit(eq(ATHLETE), eq(PLAN), any())).thenReturn(new SchedulePlanService.Outcome(PLAN, null, 8, 0, 0));
        assertThat(controller.editCommand(PLAN, "salva", null, List.of(MONDAY), "8", null, null, null, null,
                new MockHttpSession(), new RedirectAttributesModelMap())).isEqualTo("redirect:/piani/" + PLAN);
    }

    /** Una strada sola (02/11): la pagina che componeva un piano di schede nuovo porta a «Nuovo piano», e non crea niente. */
    @Test
    @DisplayName("la pagina di un piano di schede nuovo, aperta o comandata, porta a «Nuovo piano» e non crea niente")
    void theOldComposerLeadsToTheOneWay() {
        assertThat(controller.compose()).isEqualTo("redirect:/piani/nuovo");
        assertThat(controller.command()).isEqualTo("redirect:/piani/nuovo");
        verify(plans, never()).create(any(), any());
    }
}
