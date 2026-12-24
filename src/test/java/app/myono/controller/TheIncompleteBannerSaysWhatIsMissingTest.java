package app.myono.controller;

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

import app.myono.dto.AthleteProfile;
import app.myono.dto.SetupBanner;
import app.myono.view.AccountPages;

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
                giulia.athleteType(), giulia.waistCm(), giulia.neckCm(), giulia.hipCm(), giulia.timeZone(),
                giulia.onboardingPending(), app.myono.model.LookStyle.BENTO, false);

        assertThat(banner(missing, Locale.ITALIAN)).contains("Aggiungi il peso, l'altezza e quanto ti muovi.");
        assertThat(banner(missing, Locale.ENGLISH)).contains("Add your weight, your height and how active you are.");
    }

    /**
     * Ogni avviso del profilo porta dritto al foglio di quello che manca (Luca, 02/11: <i>«con link diretto alla sezione
     * appropriata»</i>): prima tutti a {@code /profile}, e l'atleta cercava la riga. Il foglio è il primo di quelli che la
     * frase nomina, nel suo ordine; senza data di nascita né frequenza massima, quello della data di nascita, che la frase
     * dice per prima e che tutti sanno.
     */
    @Test
    @DisplayName("ogni avviso del profilo apre il foglio di quello che manca")
    void eachBannerOpensItsSheet() {
        AthleteProfile g = AccountPages.Profile.giulia();
        assertThat(only(withoutLifestyle(g)).href()).as("quanto ti muovi").isEqualTo("/profile?attivita=true#attivita");
        assertThat(only(with(g, g.birthDate(), null, g.heightCm(), g.declaredMaxHr(), g.sex(), null)).href())
                .as("il peso e quanto ti muovi: il primo, il peso").isEqualTo("/profile?corpo=true#corpo");
        assertThat(only(with(g, g.birthDate(), g.weightKg(), null, g.declaredMaxHr(), g.sex(), g.lifestyle())).href())
                .as("l'altezza").isEqualTo("/profile?corpo=true#corpo");
        assertThat(only(with(g, g.birthDate(), g.weightKg(), g.heightCm(), g.declaredMaxHr(), null, g.lifestyle())).href())
                .as("il sesso").isEqualTo("/profile?eta=true#eta");
        SetupBanner noMaxHr = only(with(g, null, g.weightKg(), g.heightCm(), null, g.sex(), g.lifestyle()));
        assertThat(noMaxHr.messageKey()).isEqualTo("setup.banner.noMaxHr");
        assertThat(noMaxHr.href()).as("né la data di nascita né la frequenza massima").isEqualTo("/profile?eta=true#eta");
    }

    /** L'unico avviso del profilo per questo atleta, su una pagina qualunque che non sia il profilo. */
    private static SetupBanner only(AthleteProfile profile) {
        CurrentAthlete athlete = mock(CurrentAthlete.class);
        when(athlete.profile()).thenReturn(Optional.of(profile));
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        var banners = new ProfileSetupAdvice(athlete, messages).setupBanners(new MockHttpServletRequest("GET", "/dashboard"));
        assertThat(banners).hasSize(1);
        return banners.get(0);
    }

    private static AthleteProfile with(AthleteProfile p, java.time.LocalDate birthDate, java.math.BigDecimal weightKg,
            java.math.BigDecimal heightCm, Short maxHr, app.myono.model.Sex sex, app.myono.model.Lifestyle lifestyle) {
        return new AthleteProfile(p.displayName(), p.email(), birthDate, weightKg, heightCm, maxHr,
                p.preferredLanguage(), p.preferredTheme(), p.preferredAccent(), sex, lifestyle, p.athleteType(), p.waistCm(),
                p.neckCm(), p.hipCm(), p.timeZone(), p.onboardingPending(), app.myono.model.LookStyle.BENTO, false);
    }

    private static String banner(AthleteProfile profile, Locale locale) {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        CurrentAthlete athlete = mock(CurrentAthlete.class);
        when(athlete.profile()).thenReturn(Optional.of(profile));
        LocaleContextHolder.setLocale(locale);
        var advice = new ProfileSetupAdvice(athlete, messages);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/dashboard");
        SetupBanner incomplete = advice.setupBanners(request).stream()
                .filter(banner -> banner.messageKey().equals("setup.banner.incomplete")).findFirst().orElseThrow();
        return messages.getMessage(incomplete.messageKey(), incomplete.args().toArray(), locale);
    }

    private static AthleteProfile withoutLifestyle(AthleteProfile p) {
        return new AthleteProfile(p.displayName(), p.email(), p.birthDate(), p.weightKg(), p.heightCm(), p.declaredMaxHr(),
                p.preferredLanguage(), p.preferredTheme(), p.preferredAccent(), p.sex(), null, p.athleteType(), p.waistCm(),
                p.neckCm(), p.hipCm(), p.timeZone(), p.onboardingPending(), app.myono.model.LookStyle.BENTO, false);
    }
}
