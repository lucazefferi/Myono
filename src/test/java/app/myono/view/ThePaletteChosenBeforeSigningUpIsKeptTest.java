package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import app.myono.controller.CurrentAthlete;
import app.myono.controller.ThemeAdvice;
import app.myono.dto.AthleteProfile;
import app.myono.model.Accent;
import app.myono.model.UserAccount;
import app.myono.service.AthleteClock;
import app.myono.util.LookCookie;

/**
 * L'aspetto scelto prima di registrarsi è quello dell'account (verifiche del taglio 10, D-10, 27/09; Luca: <i>«fai
 * passare anche il tema»</i>).
 *
 * <p><b>Prima</b> una registrata con la pagina in chiaro nasceva con {@code preferred_theme = dark}: passava il colore,
 * che il modulo chiede, e non il tema. Dal 29/09 il tema segue la tavolozza ({@link Accent#theme()}, DECISIONI
 * 2026-09-29 (8) e (12)), quindi far passare la tavolozza fa passare il tema. Qui la strada intera, un anello per
 * prova: la tavolozza che il browser porta (il cookie dell'aspetto) è quella che {@link ThemeAdvice} dà alla pagina
 * di chi non ha fatto l'accesso; sulla registrazione è il pallino già scelto, cioè il campo che il modulo manda;
 * e l'account creato con quella tavolozza ha il suo tema. Che il campo arrivi all'account lo prova
 * {@code RegistrationAccentTest}.
 */
class ThePaletteChosenBeforeSigningUpIsKeptTest {

    @Test
    @DisplayName("da anonimi la pagina porta la tavolozza del browser, e la registrazione la ha già scelta")
    void theSignUpStartsFromThePaletteWorn() {
        CurrentAthlete nobody = mock(CurrentAthlete.class);
        when(nobody.profile()).thenReturn(Optional.empty());
        ThemeAdvice advice = new ThemeAdvice(nobody, mock(AthleteClock.class), false);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new jakarta.servlet.http.Cookie(LookCookie.NAME, "dark.chrome"));
        assertThat(advice.currentAccent(request)).isEqualTo("chrome");
        // Un cookie di prima del 29/09 può portare ancora la metà «light» (dura un anno): il tema chiaro non c'è più
        // (03/10), e la tavolozza resta.
        request.setCookies(new jakarta.servlet.http.Cookie(LookCookie.NAME, "light.chrome"));
        assertThat(advice.currentAccent(request)).isEqualTo("chrome");

        String form = LayoutPages.main(new AuthPages().registerWearing("chrome"));
        assertThat(OnboardingPages.field(form, "preferredAccent-chrome")).contains("checked");
        assertThat(OnboardingPages.field(form, "preferredAccent-pink")).doesNotContain("checked");
    }

    /**
     * L'accesso no (Luca, 09/11: <i>«Anche questa pagina deve avere colore vincolato magenta ciano»</i>): come la
     * vetrina, e' sempre nella tavolozza del marchio, qualunque sia quella che il browser ricorda.
     */
    @Test
    @DisplayName("l'accesso e' sempre magenta e ciano, anche per chi porta un'altra tavolozza")
    void theSignInIsAlwaysTheBrandsPalette() {
        for (Accent worn : Accent.values()) {
            assertThat(new AuthPages().loginWearing(worn.id()))
                    .as(worn.id())
                    .contains("data-accent=\"" + Accent.DEFAULT.id() + "\"");
        }
    }

    @Test
    @DisplayName("l'account nato con una tavolozza ha il tema di quella tavolozza, non un tema suo")
    void theThemeIsThePalettes() {
        for (Accent accent : Accent.values()) {
            UserAccount account = new UserAccount(UUID.randomUUID(), "a@example.com", "hash", "Nora", Instant.now());
            account.setPreferredAccent(accent);
            assertThat(AthleteProfile.from(account).preferredTheme()).as(accent.id()).isEqualTo(accent.theme());
        }
    }
}
