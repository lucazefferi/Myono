package app.hybrx.controller;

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

import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.SchedulePlanService;

/**
 * <b>Solo «Metti in calendario» scrive</b> (DA-FARE §37 L2): gli altri comandi della pagina che compone un piano di schede
 * rimandano la pagina com'era. Il primo bottone del modulo e' un «resta» nascosto, quello che preme Invio nel titolo, e
 * senza script «+ Aggiungi una scheda a un giorno» e' un bottone del modulo («apri»): la prima stesura li prendeva tutti e
 * due per «crea», e Invio nel nome metteva il piano in calendario.
 */
class OnlyPutOnTheCalendarWritesTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final String MONDAY = "MONDAY:" + UUID.randomUUID();

    private final SchedulePlanService plans = mock(SchedulePlanService.class);
    private final SchedulePlanController controller;

    OnlyPutOnTheCalendarWritesTest() {
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(ATHLETE, "a@example.com", "Atleta", Role.USER));
        controller = new SchedulePlanController(plans, users, new app.hybrx.util.RateLimiter(), 30);
    }

    @Test
    @DisplayName("Invio nel titolo e «Aggiungi» senza script non creano niente, e la pagina torna com'era")
    void otherCommandsKeepThePage() {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        assertThat(controller.command("resta", "Base", List.of(MONDAY), "8", null, null, null, null,
                new MockHttpSession(), redirect))
                .isEqualTo("redirect:/piani/schede/nuovo");
        RedirectAttributesModelMap open = new RedirectAttributesModelMap();
        assertThat(controller.command("apri", "Base", List.of(MONDAY), "8", null, null, null, null,
                new MockHttpSession(), open))
                .endsWith("#aggiungi");
        assertThat(open.getFlashAttributes().get("addOpen")).isEqualTo(true);
        verify(plans, never()).create(any(), any());
        assertThat(((SchedulePlanController.Draft) redirect.getFlashAttributes().get("draft")).entries())
                .containsExactly(MONDAY);
    }

    @Test
    @DisplayName("«Aggiungi» mette la scheda nel giorno; «Metti in calendario» crea e porta al piano")
    void addThenCreate() {
        UUID schedule = UUID.randomUUID();
        RedirectAttributesModelMap added = new RedirectAttributesModelMap();
        controller.command("aggiungi", null, List.of(MONDAY), "8", null, null, "TUESDAY", schedule.toString(),
                new MockHttpSession(), added);
        assertThat(((SchedulePlanController.Draft) added.getFlashAttributes().get("draft")).entries())
                .containsExactly(MONDAY, "TUESDAY:" + schedule);

        UUID plan = UUID.randomUUID();
        when(plans.create(eq(ATHLETE), any())).thenReturn(new SchedulePlanService.Outcome(plan, null, 8, 0, 0));
        assertThat(controller.command("crea", null, List.of(MONDAY), "8", null, null, null, null,
                new MockHttpSession(), new RedirectAttributesModelMap())).isEqualTo("redirect:/piani/" + plan);
    }
}
