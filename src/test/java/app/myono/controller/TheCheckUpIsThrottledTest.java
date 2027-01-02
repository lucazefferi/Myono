package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.DailyCheckInForm;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.DailyCheckInService;
import app.myono.util.RateLimiter;

/**
 * Salvare il check-up ha un limite all'ora, e sta prima del salvataggio.
 *
 * <p>L'audit di sicurezza di settembre 2026 (C-1): questo controller non aveva nessun limitatore,
 * e ogni salvataggio poteva far partire una chiamata al modello — il testo libero viene letto per
 * estrarne una nota. Con la risposta HTTP che torna subito (la lettura è {@code @Async}) un ciclo su
 * {@code /check-in} era un ciclo sul provider, frenato solo dal semaforo dei venti permessi.
 */
class TheCheckUpIsThrottledTest {

    /**
     * Sul controller vero, tredici volte in un'ora. Qui c'era una lettura del sorgente, che guardava
     * dove stava la chiamata al limitatore e non se la sua risposta contasse: con il risultato
     * ignorato restava verde (scan S-128).
     */
    @Test
    @DisplayName("il tredicesimo salvataggio dell'ora non salva, e dice di aspettare")
    void theThirteenthSaveIsRefused() {
        UUID athlete = UUID.randomUUID();
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(athlete, "a@b.c", "A", Role.USER));
        DailyCheckInService checkIns = mock(DailyCheckInService.class);
        DailyCheckInController controller =
                new DailyCheckInController(checkIns, current, new RateLimiter(), 12, org.mockito.Mockito.mock(app.myono.service.DashboardService.class));

        RedirectAttributesModelMap last = null;
        for (int save = 1; save <= 13; save++) {
            DailyCheckInForm form = new DailyCheckInForm();
            last = new RedirectAttributesModelMap();
            controller.saveFromDashboard(form, new BeanPropertyBindingResult(form, "checkInForm"), last, null, null);
        }

        verify(checkIns, times(12)).saveToday(eq(athlete), any());
        assertThat(last.getFlashAttributes().get("checkInErrorKey")).isEqualTo("checkin.error.tooFast");
    }

    @Test
    @DisplayName("il numero sta nelle proprieta' e il rifiuto ha una frase in tutte e due le lingue")
    void theNumberAndTheWordsExist() throws IOException {
        assertThat(Files.readString(Path.of("src/main/resources/application.properties")))
                .contains("app.ratelimit.check-ins-per-hour=");
        for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
            assertThat(Files.readString(Path.of("src/main/resources/" + bundle)))
                    .as(bundle).contains("checkin.error.tooFast=");
        }
    }
}
