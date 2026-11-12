package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.SchedulePlanComposer;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.SchedulePlanService;

/**
 * <b>Una gara segnata dal piano torna al piano, con la bozza e con lei scelta</b> (24/10). Luca, sul «Nuovo piano» senza
 * gare: <i>«se non ci sono gare devi dare la possibilita' di crearla con un collegamento»</i>, e dei mock ha scelto il
 * ritorno «al piano, gara gia' scelta». Il foglio della gara salva su {@code /events}, un altro modulo: senza la bozza
 * messa da parte, il titolo e le schede scritti fin li' si perdevano, e la gara appena segnata andava scelta di nuovo.
 */
class ARaceMarkedFromThePlanKeepsTheDraftTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final String MONDAY = "MONDAY:" + UUID.randomUUID();
    /** Dal 02/11 un piano di schede nuovo non si compone più (DA-FARE §65): la pagina è «Modifica il piano». */
    private static final UUID PLAN = UUID.randomUUID();

    private final SchedulePlanService plans = mock(SchedulePlanService.class);
    private final SchedulePlanController controller;

    ARaceMarkedFromThePlanKeepsTheDraftTest() {
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(ATHLETE, "a@example.com", "Atleta", Role.USER));
        when(plans.composer(any(), any(), any(), anyBoolean(), any(), any(), anyInt(), any()))
                .thenReturn(new SchedulePlanComposer(List.of(), List.of(), List.of(), List.of(), "a", "b", "a"));
        when(plans.edited(ATHLETE, PLAN)).thenReturn(java.util.Optional.of(new SchedulePlanService.Edited("Base",
                List.of(), false, 8, false, null, java.time.LocalDate.of(2026, 11, 2), 0)));
        controller = new SchedulePlanController(plans, users, new app.myono.util.RateLimiter(), 30);
    }

    @Test
    @DisplayName("«+ Segna una gara o un test»: la bozza nella sessione, e la pagina torna con il foglio della gara aperto")
    void theDraftIsSetAside() {
        MockHttpSession session = new MockHttpSession();
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        assertThat(controller.editCommand(PLAN, "gara", "Verso Hyrox", List.of(MONDAY), "8", null, "on", null, null,
                session, redirect)).isEqualTo("redirect:/piani/" + PLAN + "/modifica#event-sheet");

        assertThat(redirect.getFlashAttributes().get("raceOpen")).isEqualTo(true);
        assertThat(session.getAttribute(SchedulePlanController.RACE_DRAFT))
                .isEqualTo(new SchedulePlanController.Draft("Verso Hyrox", List.of(MONDAY), "8", null, true));
    }

    @Test
    @DisplayName("tornando con ?gara= la bozza e' quella di prima, con la gara come obiettivo, ed esce dalla sessione")
    void theRaceComesBackChosen() {
        MockHttpSession session = new MockHttpSession();
        controller.editCommand(PLAN, "gara", "Verso Hyrox", List.of(MONDAY), "8", null, null, null, null, session,
                new RedirectAttributesModelMap());
        UUID race = UUID.randomUUID();
        ExtendedModelMap model = new ExtendedModelMap();

        controller.edit(PLAN, null, race.toString(), null, session, Locale.ITALIAN, model,
                new RedirectAttributesModelMap());

        assertThat(model.get("draft"))
                .isEqualTo(new SchedulePlanController.Draft("Verso Hyrox", List.of(MONDAY), "8", race.toString(), false));
        assertThat(session.getAttribute(SchedulePlanController.RACE_DRAFT)).isNull();
        assertThat(model.get("eventAdding")).as("il foglio della gara resta chiuso: la gara c'e'").isNull();
    }

    @Test
    @DisplayName("un rifiuto del foglio (?bozza) riprende la bozza e la tiene, per il prossimo tentativo")
    void aRefusalKeepsTheDraft() {
        MockHttpSession session = new MockHttpSession();
        controller.editCommand(PLAN, "gara", "Verso Hyrox", List.of(MONDAY), "8", null, null, null, null, session,
                new RedirectAttributesModelMap());
        ExtendedModelMap model = new ExtendedModelMap();

        controller.edit(PLAN, null, null, "1", session, Locale.ITALIAN, model, new RedirectAttributesModelMap());

        assertThat(((SchedulePlanController.Draft) model.get("draft")).entries()).containsExactly(MONDAY);
        assertThat(session.getAttribute(SchedulePlanController.RACE_DRAFT)).isNotNull();
        assertThat(model.get("eventFrom")).isEqualTo("piano:" + PLAN);
        assertThat(model.get("eventSheetClose")).as("la X senza script torna con la bozza")
                .isEqualTo("/piani/" + PLAN + "/modifica?bozza=1");
    }

    @Test
    @DisplayName("il ritorno lo traduce il server da un valore noto, mai un indirizzo")
    void theWayBackIsTranslated() {
        UUID plan = UUID.randomUUID();
        assertThat(SchedulePlanController.returnFrom("piano")).contains("/piani/schede/nuovo");
        assertThat(SchedulePlanController.returnFrom("piano:" + plan)).contains("/piani/" + plan + "/modifica");
        assertThat(SchedulePlanController.returnFrom("piano:https://altrove.example")).isEmpty();
        assertThat(SchedulePlanController.returnFrom("storico")).isEqualTo(Optional.empty());
        assertThat(SchedulePlanController.returnFrom(null)).isEmpty();
    }
}
