package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import app.myono.model.OnboardingStep;
import app.myono.model.SignupPhone;
import app.myono.view.OnboardingPages;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * The end of the entrance (31/12): the sports said at the sign-up are not asked again, and who came from the browser reads
 * «Sei dentro.» with how the app for their phone arrives. In the app, and for who never said a phone, it is the Home.
 */
class TheEntranceEndsInsideTest {

    private static final String[] BODY = {"sex", "FEMALE", "weightKg", "62", "heightCm", "168"};

    @Test
    @DisplayName("gli sport già detti non si chiedono un'altra volta; senza, si chiedono")
    void theSportsAreAskedOnce() {
        OnboardingPages pages = new OnboardingPages();
        assertThat(pages.post("/welcome/body", BODY).getResponse().getRedirectedUrl()).isEqualTo("/welcome/sports");
        when(pages.onboarding.isAnswered(any(), org.mockito.ArgumentMatchers.eq(OnboardingStep.SPORTS))).thenReturn(true);
        assertThat(pages.post("/welcome/body", BODY).getResponse().getRedirectedUrl()).isEqualTo("/welcome/dentro");
    }

    @Test
    @DisplayName("«Sei dentro.» dice cosa arriva al telefono detto, nel browser e a configurazione finita")
    void insideSaysWhatArrives() {
        OnboardingPages pages = new OnboardingPages();
        assertThat(pages.get("/welcome/dentro").getResponse().getRedirectedUrl()).as("ancora aperta").isEqualTo("/welcome");
        when(pages.onboarding.isOpen(any())).thenReturn(false);
        assertThat(pages.get("/welcome/dentro").getResponse().getRedirectedUrl()).as("nessun telefono detto").isEqualTo("/dashboard");

        when(pages.users.signupPhoneOf(any())).thenReturn(SignupPhone.ANDROID);
        assertThat(OnboardingPages.render(pages.get("/welcome/dentro"))).contains("Sei dentro.", "Ti arriva l'APK via email".replace("'", "&#39;"),
                "href=\"/guida/android\"", "href=\"/piani/nuovo\"", "href=\"/plans/new?strada=foto#foto\"").doesNotContain("TestFlight");
        assertThat(pages.perform(MockMvcRequestBuilders.get("/welcome/dentro").header("User-Agent", "Mozilla/5.0 (Linux; Android 15) wv MyonoApp/12"))
                .getResponse().getRedirectedUrl()).as("nell'app").isEqualTo("/dashboard");
    }
}
