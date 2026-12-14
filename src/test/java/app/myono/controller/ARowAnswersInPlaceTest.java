package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.support.SessionFlashMapManager;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.PeopleMe;
import app.myono.dto.Person;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.PeopleService;
import app.myono.service.PeopleService.Act;
import app.myono.service.PeopleService.Acted;
import app.myono.service.ProfilePhotoService;
import app.myono.service.ProfileRecapService;
import app.myono.service.WorkoutFireService;
import app.myono.view.TemplatePages;

/**
 * Luca, 14/12, with a video of «Tutti»: every «Segui» reloaded the page and sent it back to the top. With the script a row's
 * «Segui», «Segui già» and X answer with the row alone (none for a follower taken away) and the two tabs' counts; without
 * it, and on a refusal, the page as before.
 */
class ARowAnswersInPlaceTest {

    private static final String CODE = "0123456789ab";

    private final PeopleService people = mock(PeopleService.class);
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final PeopleController controller = new PeopleController(people, mock(ProfilePhotoService.class),
            mock(ProfileRecapService.class), mock(WorkoutFireService.class), currentUser);
    private final UUID viewer = UUID.randomUUID();
    private final Person marcoFollowed = new Person(UUID.randomUUID(), CODE, "Marco Rossi", true, false, false, null, null, 4);

    private MockHttpServletRequest request(boolean htmx) {
        when(currentUser.get()).thenReturn(new CurrentUser(viewer, "io@example.com", "Io", Role.USER));
        when(people.person(viewer, CODE)).thenReturn(Optional.of(marcoFollowed));
        when(people.me(viewer)).thenReturn(new PeopleMe("Io", "abcdef012345", 2, 13, 0));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/persone/p/" + CODE + "/segui");
        if (htmx) {
            request.addHeader("HX-Request", "true");
        }
        request.setAttribute(DispatcherServlet.FLASH_MAP_MANAGER_ATTRIBUTE, new SessionFlashMapManager());
        request.setAttribute(DispatcherServlet.OUTPUT_FLASH_MAP_ATTRIBUTE, new org.springframework.web.servlet.FlashMap());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return request;
    }

    @Test
    @DisplayName("«Segui» con lo script: la riga sola, con «Segui già», e i due conti aggiornati")
    void aFollowIsTheRow() {
        when(people.act(viewer, CODE, Act.FOLLOW)).thenReturn(Acted.DONE);
        MockHttpServletRequest request = request(true);
        ExtendedModelMap model = new ExtendedModelMap();

        String view = controller.act(CODE, "segui", "/persone?tutti=1", "false", "false", "true", model,
                new RedirectAttributesModelMap(), request, new MockHttpServletResponse());

        assertThat(view).isEqualTo("people/index :: rowAnswer");
        String row = TemplatePages.view(view, model.asMap());
        assertThat(row.strip()).startsWith("<li class=\"record-tile follow-row\">").contains("Segui già").contains("Marco Rossi")
                .contains("hx-target=\"closest li\"").contains("value=\"/persone?tutti=1\"");
        assertThat(row).contains("id=\"follow-count-following\" hx-swap-oob=\"innerHTML\">Segui · 13</span>")
                .contains("id=\"follow-count-followers\" hx-swap-oob=\"innerHTML\"");
    }

    @Test
    @DisplayName("la X su chi ti segue con lo script: niente riga, solo i conti")
    void aRemovedFollowerGoes() {
        when(people.act(viewer, CODE, Act.REMOVE)).thenReturn(Acted.DONE);
        ExtendedModelMap model = new ExtendedModelMap();

        String view = controller.act(CODE, "togli", "/persone", "true", "false", "true", model,
                new RedirectAttributesModelMap(), request(true), new MockHttpServletResponse());

        assertThat(TemplatePages.view(view, model.asMap())).doesNotContain("<li").contains("follow-count-followers");
    }

    @Test
    @DisplayName("senza script, e con un rifiuto, si torna alla pagina come prima")
    void withoutTheScriptOrRefused() {
        when(people.act(viewer, CODE, Act.FOLLOW)).thenReturn(Acted.DONE, Acted.FULL);
        assertThat(controller.act(CODE, "segui", "/persone?tutti=1", null, null, null, new ExtendedModelMap(),
                new RedirectAttributesModelMap(), request(false), new MockHttpServletResponse()))
                .isEqualTo("redirect:/persone?tutti=1");

        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThat(controller.act(CODE, "segui", "/persone?tutti=1", "false", "false", "true", new ExtendedModelMap(),
                new RedirectAttributesModelMap(), request(true), response)).isNull();
        assertThat(response.getHeader("HX-Redirect")).isEqualTo("/persone?tutti=1");
    }
}
