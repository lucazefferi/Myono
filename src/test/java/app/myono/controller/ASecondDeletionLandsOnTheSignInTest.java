package app.myono.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;

import app.myono.exception.NotFoundException;
import app.myono.model.Role;
import app.myono.repository.AccountResetRepository;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.security.PasswordAttempts;
import app.myono.security.SessionTerminator;
import app.myono.service.DashboardService;
import app.myono.service.FitFileStorage;
import app.myono.service.GdprService;
import app.myono.service.TelemetryQueryService;
import app.myono.service.UserService;

/**
 * La seconda richiesta di «Elimina l'account» arriva sulla pagina d'accesso con «eliminato», non su «Non
 * trovato» (taglio 9, D8, 27/09).
 *
 * <p><b>Prima.</b> Senza script il doppio tocco manda due {@code POST /privacy/delete-account}. La prima
 * cancella; la seconda, già dentro, chiedeva il profilo di un account che non c'era più
 * ({@code users.getProfile} → {@code NotFoundException}) e l'atleta che aveva appena cancellato tutto
 * leggeva «Non trovato: questa pagina non esiste», invece di «Il tuo account e tutti i dati sono stati
 * eliminati». Ora «non c'è più» è un esito: la sessione si chiude e si va all'accesso come dopo la prima.
 *
 * <p>Il controller vero con il servizio vero, e i suoi collaboratori finti: il profilo che non si trova è
 * quello che vede la seconda richiesta. Le due richieste davvero insieme sono in
 * {@code app.myono.service.TwoDeletionsOfOneAccountIT}.
 */
class ASecondDeletionLandsOnTheSignInTest {

    @Test
    @DisplayName("l'account già cancellato: la sessione si chiude, e si va a «/login?deleted»")
    void theSecondOneSignsOut() throws Exception {
        UUID athlete = UUID.randomUUID();
        UserService users = mock(UserService.class);
        when(users.getProfile(athlete)).thenThrow(new NotFoundException("No account " + athlete));
        GdprService gdpr = new GdprService(users, mock(AccountResetRepository.class),
                mock(DashboardService.class), mock(TelemetryQueryService.class),
                mock(app.myono.service.SixMonths.class), mock(app.myono.service.YearRecapService.class),
                mock(FitFileStorage.class),
                mock(PasswordEncoder.class), mock(PlatformTransactionManager.class));
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(athlete, "a@b.c", "A", Role.USER));
        PasswordAttempts attempts = mock(PasswordAttempts.class);
        when(attempts.allow(athlete)).thenReturn(true);
        SessionTerminator sessions = mock(SessionTerminator.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(
                new PrivacyController(gdpr, mock(app.myono.service.AthletePlans.class), current, sessions, attempts)).build();

        mvc.perform(post("/privacy/delete-account").param("password", "la-stessa-di-prima"))
                .andExpect(redirectedUrl("/login?deleted"));

        verify(sessions).endSession(any(), any());
    }
}
