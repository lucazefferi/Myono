package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.AthleteProfile;
import app.myono.dto.ChangePasswordForm;
import app.myono.model.Accent;
import app.myono.model.Lifestyle;
import app.myono.model.Role;
import app.myono.model.Sex;
import app.myono.model.SupportedLanguage;
import app.myono.model.Theme;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.security.PasswordAttempts;
import app.myono.security.PasswordPolicy;
import app.myono.security.SessionTerminator;
import app.myono.service.BodyComposition;
import app.myono.service.GdprService;
import app.myono.service.ProfilePhotoService;
import app.myono.service.UserService;
import app.myono.util.RateLimiter;

/**
 * La password riscritta a sessione aperta ha un limite.
 *
 * <p><b>Scan S-027.</b> Cambiare la password, azzerare i dati e cancellare l'account chiedono la
 * password attuale, e nessuno dei tre aveva un limite: chi teneva una sessione rubata poteva
 * indovinarla con calma, e venti risposte sbagliate in parallelo tenevano occupati tutti i core con
 * BCrypt. Qui si prova sul serio con la cancellazione dell'account: il sesto tentativo del minuto non
 * arriva nemmeno a BCrypt.
 */
class ThePasswordCannotBeGuessedTest {

    @Test
    @DisplayName("il sesto tentativo del minuto non verifica la password e dice di aspettare")
    void theSixthAttemptIsNotChecked() {
        UUID athlete = UUID.randomUUID();
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(athlete, "a@b.c", "A", Role.USER));
        GdprService gdpr = mock(GdprService.class);
        when(gdpr.deleteAccount(eq(athlete), anyString())).thenReturn(GdprService.Deletion.WRONG_PASSWORD);
        PrivacyController controller = new PrivacyController(gdpr, mock(app.myono.service.AthletePlans.class), users,
                mock(SessionTerminator.class), new PasswordAttempts(new RateLimiter()));

        RedirectAttributesModelMap last = null;
        for (int attempt = 1; attempt <= 6; attempt++) {
            last = new RedirectAttributesModelMap();
            controller.deleteAccount("sbagliata" + attempt, new MockHttpServletRequest(),
                    new org.springframework.mock.web.MockHttpServletResponse(), last);
        }

        verify(gdpr, times(5)).deleteAccount(eq(athlete), anyString());
        assertThat(last.getFlashAttributes().get("errorKey")).isEqualTo("password.tooManyAttempts");
    }

    /**
     * Gli altri due, sul controller vero: che il metodo chieda il permesso, e che ne usi la risposta.
     *
     * <p>Qui c'era una lettura del sorgente, e il registro (S-128) l'ha vista restare verde con la
     * risposta ignorata: la chiamata c'era, prima della verifica, e il suo risultato non decideva
     * niente. Si prova quello che conta, cioè che il sesto tentativo non arrivi a BCrypt.
     */
    @Test
    @DisplayName("cambiare la password: il sesto tentativo del minuto non la verifica")
    void theSixthPasswordChangeIsNotChecked() {
        Profile page = new Profile();
        when(page.users.changePassword(eq(page.athlete), anyString(), anyString())).thenReturn(false);

        // Dal taglio 9 (27/09, D3) il rifiuto torna con un redirect e la frase nel flash, non nel modello
        // di una pagina resa dal POST.
        RedirectAttributesModelMap last = null;
        for (int attempt = 1; attempt <= 6; attempt++) {
            last = new RedirectAttributesModelMap();
            page.controller.changePassword(page.form("sbagliata" + attempt), page.bound(),
                    new MockHttpServletRequest(), last);
        }

        verify(page.users, times(5)).changePassword(eq(page.athlete), anyString(), anyString());
        assertThat(last.getFlashAttributes().get("passwordErrorKey")).isEqualTo("password.tooManyAttempts");
    }

    @Test
    @DisplayName("azzerare i dati: il sesto tentativo del minuto non verifica la password")
    void theSixthResetIsNotChecked() {
        Profile page = new Profile();
        when(page.gdpr.resetRecordedData(eq(page.athlete), anyString())).thenReturn(false);

        RedirectAttributesModelMap last = null;
        for (int attempt = 1; attempt <= 6; attempt++) {
            last = new RedirectAttributesModelMap();
            page.controller.resetData("sbagliata" + attempt, new org.springframework.mock.web.MockHttpServletRequest(), last);
        }

        verify(page.gdpr, times(5)).resetRecordedData(eq(page.athlete), anyString());
        assertThat(last.getFlashAttributes().get("resetErrorKey")).isEqualTo("password.tooManyAttempts");
    }

    @Test
    @DisplayName("«Ricomincia da capo» porta via anche le risposte di un piano e la sua proposta; una password sbagliata no")
    void startingAgainForgetsThePlanInTheMaking() {
        Profile page = new Profile();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute(NewPlanController.ANSWERS, "risposte");
        request.getSession().setAttribute(PendingPlans.PENDING, "proposta");
        page.controller.resetData("sbagliata", request, new RedirectAttributesModelMap());
        assertThat(request.getSession().getAttribute(NewPlanController.ANSWERS)).isNotNull();

        when(page.gdpr.resetRecordedData(eq(page.athlete), anyString())).thenReturn(true);
        assertThat(page.controller.resetData("giusta", request, new RedirectAttributesModelMap())).isEqualTo("redirect:/welcome/body");
        assertThat(request.getSession().getAttribute(NewPlanController.ANSWERS)).isNull();
        assertThat(request.getSession().getAttribute(PendingPlans.PENDING)).isNull();
    }

    /**
     * Scan S-024, sul controller: la prova delle sessioni chiamava il terminatore da sé, e togliere
     * la chiamata da {@code changePassword} non la faceva diventare rossa.
     */
    @Test
    @DisplayName("una password cambiata chiude le altre sessioni, una sbagliata no")
    void aChangedPasswordEndsTheOtherSessions() {
        Profile page = new Profile();
        MockHttpServletRequest request = new MockHttpServletRequest();

        when(page.users.changePassword(eq(page.athlete), anyString(), anyString())).thenReturn(false);
        page.controller.changePassword(page.form("sbagliata"), page.bound(),
                request, new RedirectAttributesModelMap());
        verify(page.terminator, never()).endOtherSessions(any());

        when(page.users.changePassword(eq(page.athlete), anyString(), anyString())).thenReturn(true);
        page.controller.changePassword(page.form("giusta"), page.bound(),
                request, new RedirectAttributesModelMap());
        verify(page.terminator).endOtherSessions(request);
    }

    /** Il controller del profilo con i collaboratori finti e il limitatore vero. */
    private static final class Profile {
        final UUID athlete = UUID.randomUUID();
        final UserService users = mock(UserService.class);
        final GdprService gdpr = mock(GdprService.class);
        final SessionTerminator terminator = mock(SessionTerminator.class);
        final ProfileController controller;

        Profile() {
            CurrentUserProvider current = mock(CurrentUserProvider.class);
            when(current.get()).thenReturn(new CurrentUser(athlete, "a@b.c", "A", Role.USER));
            when(users.getProfile(athlete)).thenReturn(new AthleteProfile("Athlete", "a@b.c",
                    LocalDate.of(1990, 5, 1), new BigDecimal("70"), new BigDecimal("180"), null,
                    SupportedLanguage.ITALIAN, Theme.DARK, Accent.ATOMIC, Sex.MALE, Lifestyle.ACTIVE,
                    null, null, null, null, null, app.myono.model.LookStyle.BENTO, false));
            controller = new ProfileController(users, current, new PasswordPolicy(),
                    mock(LocaleResolver.class), mock(CurrentAthlete.class), mock(BodyComposition.class),
                    mock(ProfilePhotoService.class), gdpr,
                    new PasswordAttempts(new RateLimiter()), terminator,
                    jakarta.validation.Validation.buildDefaultValidatorFactory().getValidator());
        }

        ChangePasswordForm form(String current) {
            ChangePasswordForm form = new ChangePasswordForm();
            form.setCurrentPassword(current);
            form.setNewPassword("Un-cavallo-verde-sul-tetto-2026");
            form.setConfirmPassword("Un-cavallo-verde-sul-tetto-2026");
            return form;
        }

        BeanPropertyBindingResult bound() {
            return new BeanPropertyBindingResult(new ChangePasswordForm(), "passwordForm");
        }
    }
}
