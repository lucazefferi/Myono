package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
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
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.security.PasswordAttempts;
import app.hybrx.security.SessionTerminator;
import app.hybrx.service.GdprService;
import app.hybrx.util.RateLimiter;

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
        PrivacyController controller = new PrivacyController(gdpr, users,
                mock(SessionTerminator.class), new PasswordAttempts(new RateLimiter()));

        RedirectAttributesModelMap last = null;
        for (int attempt = 1; attempt <= 6; attempt++) {
            last = new RedirectAttributesModelMap();
            controller.deleteAccount("sbagliata" + attempt, new MockHttpServletRequest(), last);
        }

        verify(gdpr, times(5)).deleteAccount(eq(athlete), anyString());
        assertThat(last.getFlashAttributes().get("errorKey")).isEqualTo("password.tooManyAttempts");
    }

    /**
     * Gli altri due, dove la prova a runtime chiederebbe di costruire mezza pagina del profilo: che
     * il metodo chieda il permesso prima della verifica è un fatto del sorgente, e si legge nel
     * corpo di ciascun metodo, non nel file intero.
     */
    @Test
    @DisplayName("cambio password e azzeramento dei dati chiedono il permesso prima di verificare")
    void theProfileAsksFirst() throws IOException {
        String source = Files.readString(Path.of(
                "src/main/java/app/hybrx/controller/ProfileController.java"));
        String change = body(source, "public String changePassword(");
        String reset = body(source, "public String resetData(");

        assertThat(change.indexOf("passwordAttempts.allow(")).isNotNegative()
                .isLessThan(change.indexOf("userService.changePassword("));
        assertThat(reset.indexOf("passwordAttempts.allow(")).isNotNegative()
                .isLessThan(reset.indexOf("gdpr.resetRecordedData("));
    }

    private static String body(String source, String signature) {
        int start = source.indexOf(signature);
        assertThat(start).as(signature).isNotNegative();
        int end = source.indexOf("\n    }\n", start);
        return source.substring(start, end);
    }
}
