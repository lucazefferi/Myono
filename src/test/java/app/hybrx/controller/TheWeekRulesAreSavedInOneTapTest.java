package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.UserService;
import app.hybrx.service.WeekRearrangementService;

/**
 * «Organizza» (30/10): le due scelte della settimana si salvano a ogni tocco, e solo «mai» vale «mai».
 *
 * <p>Davide: <i>«se utente non ha selezionato di non mettere due attività consecutive una settimana può reggerne 7»</i> -
 * qualunque altra cosa arrivi è «si può». E il foglio di prima, da una pagina aperta prima del rilascio, porta solo corsa e
 * palestra: non tocca l'altra scelta.
 */
class TheWeekRulesAreSavedInOneTapTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final UserService users = mock(UserService.class);
    private final WeekRulesController controller;

    TheWeekRulesAreSavedInOneTapTest() {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        controller = new WeekRulesController(users, mock(WeekRearrangementService.class), current);
    }

    @Test
    @DisplayName("«mai» e «sempre in giorni diversi» si salvano, e si torna sulla pagina")
    void bothChoicesAreSaved() {
        assertThat(controller.save("apart", "mai", new RedirectAttributesModelMap())).isEqualTo("redirect:/organizza");
        verify(users).updateWeekPreferences(ATHLETE, Boolean.TRUE);
        verify(users).updateAlike(ATHLETE, "mai");
    }

    @Test
    @DisplayName("«Quando approvo io» si salva come terza risposta (Luca, 05/11)")
    void theAthleteCanApprove() {
        controller.save("apart", "chiedi", new RedirectAttributesModelMap());
        verify(users).updateAlike(ATHLETE, "chiedi");
    }

    @Test
    @DisplayName("un valore sconosciuto vale «lo dice lo storico» e «si può»")
    void anythingElseIsTheDefault() {
        controller.save("sempre", "MAI", new RedirectAttributesModelMap());
        verify(users).updateWeekPreferences(ATHLETE, null);
        verify(users).updateAlike(ATHLETE, "MAI");
    }

    @Test
    @DisplayName("il foglio di prima porta solo corsa e palestra, e l'altra scelta resta com'era")
    void theOldSheetLeavesTheOtherChoice() {
        controller.saveFromTheOldSheet("together", new RedirectAttributesModelMap());
        verify(users).updateWeekPreferences(ATHLETE, Boolean.FALSE);
        verify(users, never()).updateAlike(eq(ATHLETE), any());
    }
}
