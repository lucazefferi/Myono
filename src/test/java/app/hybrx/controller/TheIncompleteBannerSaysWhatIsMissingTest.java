package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Locale;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;

import app.hybrx.dto.AthleteProfile;
import app.hybrx.dto.SetupBanner;
import app.hybrx.service.strava.StravaProperties;
import app.hybrx.view.AccountPages;

/**
 * Lo striscione «profilo incompleto» dice quello che manca davvero (verifiche del taglio 9, 27/09).
 *
 * <p><b>Prima</b> diceva «Aggiungi peso, altezza e obiettivi» a chiunque avesse il profilo incompleto: a Giulia, che
 * peso e altezza li ha e le manca «quanto ti muovi», su ogni pagina - anche la 404 e il 500. E gli obiettivi non
 * sono nemmeno fra le cose che rendono il profilo incompleto ({@code AthleteProfile.isIncomplete}): hanno il loro
 * avviso sulla home. Ora la frase nomina quello che manca, nella lingua dell'atleta.
 */
class TheIncompleteBannerSaysWhatIsMissingTest {

    @AfterEach
    void forgetTheLocale() {
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    @DisplayName("manca solo quanto ti muovi: la frase dice quello, e non il peso né l'altezza")
    void onlyWhatIsMissing() {
        AthleteProfile giulia = withoutLifestyle(AccountPages.Profile.giulia());

        assertThat(banner(giulia, Locale.ITALIAN)).contains("Aggiungi quanto ti muovi.")
                .doesNotContain("peso").doesNotContain("altezza").doesNotContain("obiettivi");
        assertThat(banner(giulia, Locale.ENGLISH)).contains("Add how active you are.")
                .doesNotContain("weight").doesNotContain("goals");
    }

    @Test
    @DisplayName("ne mancano tre: una lista, con la «e» della lingua")
    void aListOfThree() {
        AthleteProfile giulia = AccountPages.Profile.giulia();
        AthleteProfile missing = new AthleteProfile(giulia.displayName(), giulia.email(), giulia.birthDate(), null,
                null, giulia.declaredMaxHr(), giulia.preferredLanguage(), giulia.preferredTheme(), giulia.preferredAccent(), giulia.sex(), null,
                giulia.athleteTypes(), giulia.waistCm(), giulia.neckCm(), giulia.hipCm(), giulia.timeZone(),
                giulia.onboardingPending());

        assertThat(banner(missing, Locale.ITALIAN)).contains("Aggiungi il peso, l'altezza e quanto ti muovi.");
        assertThat(banner(missing, Locale.ENGLISH)).contains("Add your weight, your height and how active you are.");
    }

    private static String banner(AthleteProfile profile, Locale locale) {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        CurrentAthlete athlete = mock(CurrentAthlete.class);
        when(athlete.profile()).thenReturn(Optional.of(profile));
        LocaleContextHolder.setLocale(locale);
        var advice = new ProfileSetupAdvice(athlete, new StravaProperties(null, null, null, null, null), messages);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/dashboard");
        SetupBanner incomplete = advice.setupBanners(request).stream()
                .filter(banner -> banner.messageKey().equals("setup.banner.incomplete")).findFirst().orElseThrow();
        return messages.getMessage(incomplete.messageKey(), incomplete.args().toArray(), locale);
    }

    private static AthleteProfile withoutLifestyle(AthleteProfile p) {
        return new AthleteProfile(p.displayName(), p.email(), p.birthDate(), p.weightKg(), p.heightCm(), p.declaredMaxHr(),
                p.preferredLanguage(), p.preferredTheme(), p.preferredAccent(), p.sex(), null, p.athleteTypes(), p.waistCm(),
                p.neckCm(), p.hipCm(), p.timeZone(), p.onboardingPending());
    }
}
