package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.AthleteResultService;
import app.myono.util.RateLimiter;

/**
 * Una gara toccata sulla home si corregge sulla sua pagina; tolta dalla home, si torna sulla home.
 *
 * <p><b>Il tocco.</b> Luca, 21/09: <i>«ora apre il form in homepage e non va bene, deve rimandare
 * alla sezione dedicata»</i>. Poi «Modifica» ha imparato a tornare dove si era premuto, e dalla
 * home questo voleva dire di nuovo il modulo sulla home, sotto la riga. Dal 26/09 (mock 01) la riga
 * della home si apre su «Gare, eventi e obiettivi», con la riga aperta sul modulo: la home non ha
 * più il modulo di correzione, e non ne riceve uno per un parametro.
 *
 * <p><b>La X.</b> Resta un comando della home: tolta la data si torna sulla home, e all'altezza
 * delle date, non in cima — <i>«quando elimino qualcosa non deve riportarmi in cima alla
 * schermata»</i>. Dal 26/09, dopo le verifiche, le date stanno di nuovo sotto la settimana
 * ({@code #date-segnate}, un elemento che c'è sempre: con l'ultima data tolta un'ancora che sparisce
 * con lei riporterebbe in cima).
 *
 * <p><b>E «Preparala» non si offre per una gara di oggi</b>: dodici settimane di preparazione verso
 * una gara che si corre stasera, o che si è già corsa, sono un'offerta che dice che l'applicazione
 * non ha capito cosa è stato scritto (visto il 26/09, fissando una gara di oggi già finita).
 */
class ARaceTappedOnTheHomeOpensOnItsPageTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID race = UUID.randomUUID();

    private AthleteEventController controller() {
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(athlete, "a@example.com", "Giulia", Role.USER));
        return new AthleteEventController(mock(AthleteEventService.class),
                mock(AthleteResultService.class), mock(app.myono.service.RaceRuns.class), users, mock(CurrentAthlete.class),
                mock(RateLimiter.class), 30);
    }

    @Test
    @DisplayName("toccata sulla home, la gara si apre su «Gare, eventi e obiettivi», con il modulo")
    void fromTheHomeItOpensOnTheProgrammePage() {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String where = controller().open(race, "dashboard", redirect);

        assertThat(where).isEqualTo("redirect:/programma#gare");
        assertThat(redirect.getFlashAttributes().get("eventEditing"))
                .as("con la riga aperta sul modulo: un tocco, non due")
                .isEqualTo(race);
    }

    @Test
    @DisplayName("dallo storico e da /programma resta dov'era: sullo storico all'elenco (taglio 8, E5)")
    void theOtherPagesKeepTheirOwnRow() {
        assertThat(controller().open(race, "storico", new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/storico/gare#elenco");
        assertThat(controller().open(race, "programma", new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/programma#gare");
    }

    @Test
    @DisplayName("tolta dalla home, si torna sulle date sotto la settimana e non in cima")
    void removedFromTheHomeItComesBackToTheDates() {
        assertThat(controller().remove(race, "dashboard", null)).isEqualTo("redirect:/dashboard#date-segnate");
    }

    @Test
    @DisplayName("«Vuoi collegarla a un piano?» si chiede per una data di oggi o dopo, mai per una passata")
    void aPastRaceIsNotAskedForAPlan() {
        java.time.LocalDate today = java.time.LocalDate.of(2026, 9, 26);
        AthleteEventService events = mock(AthleteEventService.class);
        when(events.add(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(java.util.Optional.of(race));
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(athlete, "a@example.com", "Giulia", Role.USER));
        CurrentAthlete now = mock(CurrentAthlete.class);
        when(now.now()).thenReturn(new app.myono.dto.AthleteNow(
                java.time.ZoneId.of("Europe/Rome"), today, java.time.LocalTime.of(21, 30)));
        RateLimiter limiter = mock(RateLimiter.class);
        when(limiter.tryConsumeFor(any(), any(), org.mockito.ArgumentMatchers.anyLong(), any()))
                .thenReturn(true);
        AthleteEventController controller = new AthleteEventController(events,
                mock(AthleteResultService.class), mock(app.myono.service.RaceRuns.class), users, now, limiter, 30);

        // Dal 03/10 la domanda e' «colleghi questa data a un piano?», e un piano di rientro si collega
        // anche a un rientro di oggi: la regola e' «non ancora passata», non «da domani».
        RedirectAttributesModelMap tonight = new RedirectAttributesModelMap();
        controller.add(today, "RACE", "5k del parco", null, "RUNNING", null, null, null, null, null, null, null, tonight);
        assertThat(tonight.getFlashAttributes().get("linkEvent")).isEqualTo(race);
        assertThat(tonight.getFlashAttributes().get("linkEventKind")).isEqualTo("race");

        RedirectAttributesModelMap yesterday = new RedirectAttributesModelMap();
        controller.add(today.minusDays(1), "RACE", "5k del parco", null, "RUNNING", null, null, null, null, null, null, null, yesterday);
        assertThat(yesterday.getFlashAttributes()).as("una data passata serve solo allo storico")
                .doesNotContainKey("linkEvent");
    }
}
