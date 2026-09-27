package app.hybrx.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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

import app.hybrx.exception.NotFoundException;
import app.hybrx.model.Role;
import app.hybrx.repository.AccountResetRepository;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.security.PasswordAttempts;
import app.hybrx.security.SessionTerminator;
import app.hybrx.service.DashboardService;
import app.hybrx.service.FitFileStorage;
import app.hybrx.service.GdprService;
import app.hybrx.service.TelemetryQueryService;
import app.hybrx.service.UserService;
import app.hybrx.service.strava.StravaSyncService;

/**
 * La seconda richiesta di «Elimina l'account» arriva sulla pagina d'accesso con «eliminato», non su «Non
 * trovato» (taglio 9, D8, 27/09).
 *
 * <p><b>Prima.</b> Senza script il doppio tocco manda due {@code POST /privacy/delete-account}. La prima
 * cancella; la seconda, già dentro, chiedeva il profilo di un account che non c'era più
 * ({@code users.getProfile} → {@code NotFoundException}) e l'atleta che aveva appena cancellato tutto
 * leggeva «Non trovato: questa pagina non esiste», invece di «Il tuo account e tutti i dati sono stati
 * eliminati». Ora «non c'è più» è un esito: la sessione si chiude e si va all'accesso come dopo la prima, e
 * Strava non si tocca (non c'è più niente da scollegare, e chiederlo è una chiamata fuori per niente).
 *
 * <p>Il controller vero con il servizio vero, e i suoi collaboratori finti: il profilo che non si trova è
 * quello che vede la seconda richiesta. Le due richieste davvero insieme sono in
 * {@code app.hybrx.service.TwoDeletionsOfOneAccountIT}.
 */
class ASecondDeletionLandsOnTheSignInTest {

    @Test
    @DisplayName("l'account già cancellato: la sessione si chiude, e si va a «/login?deleted»")
    void theSecondOneSignsOut() throws Exception {
        UUID athlete = UUID.randomUUID();
        UserService users = mock(UserService.class);
        when(users.getProfile(athlete)).thenThrow(new NotFoundException("No account " + athlete));
        StravaSyncService strava = mock(StravaSyncService.class);
        GdprService gdpr = new GdprService(users, mock(AccountResetRepository.class),
                mock(DashboardService.class), mock(TelemetryQueryService.class), mock(FitFileStorage.class),
                mock(PasswordEncoder.class), strava, mock(PlatformTransactionManager.class));
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(athlete, "a@b.c", "A", Role.USER));
        PasswordAttempts attempts = mock(PasswordAttempts.class);
        when(attempts.allow(athlete)).thenReturn(true);
        SessionTerminator sessions = mock(SessionTerminator.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(
                new PrivacyController(gdpr, current, sessions, attempts)).build();

        mvc.perform(post("/privacy/delete-account").param("password", "la-stessa-di-prima"))
                .andExpect(redirectedUrl("/login?deleted"));

        verify(sessions).endSession(any(), any());
        verify(strava, never()).disconnect(eq(athlete));
    }
}
