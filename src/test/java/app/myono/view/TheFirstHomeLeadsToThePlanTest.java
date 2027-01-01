package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.myono.controller.ConsentsController;
import app.myono.model.PhoneRead;
import app.myono.model.UserAccount;
import app.myono.model.UserAccount.HomeAsk;
import app.myono.repository.HealthConsentRepository;
import app.myono.service.HealthConsentService;
import app.myono.service.LabService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * <b>The first day: the phone in one tap, then the guide to the first plan</b> (28/12). The testers were asked for six consents
 * in the middle of the setup, and wanted them «una volta che hai finito tutto l'onboarding e accedi alla home»; Davide: «Dopo
 * l'onboarding l'utente entra in applicazione e deve esserci un'animazione obbligatoria tipo tutorial, tipo guida, che gli fa
 * vedere dove creare un piano di allenamento e glielo fa creare».
 */
class TheFirstHomeLeadsToThePlanTest {

    private static final Instant NOW = Instant.parse("2026-12-28T10:00:00Z");

    @Test
    @DisplayName("«Collega il telefono»: un foglio che non si chiude, un sì per tutte le letture, il testo intero, «Non ora» e «Scegli cosa»")
    void thePhoneIsOneTap() throws Exception {
        String sheet = sheet(home(HomeAsk.PHONE_CHOICE), "collega-telefono");
        assertThat(sheet).contains("data-sheet-locked").contains("data-sheet-autoopen").contains("action=\"/consensi/tutti\"")
                .containsPattern("name=\"risposta\" value=\"si\"[^>]*>Collega<")
                .containsPattern("name=\"risposta\" value=\"no\"[^>]*>Non ora<")
                .contains("href=\"/consensi?da=home\"").contains("href=\"/privacy-policy\"")
                .as("cosa si legge e chi lo riceve, per intero").contains("i passi").contains("quanto hai dormito").contains("OpenAI")
                .doesNotContain("data-sheet-close").doesNotContain("orb-x").doesNotContain("??");
        assertThat(sheet.split("<svg", -1).length - 1).as("un segno per lettura").isEqualTo(PhoneRead.CONSENTED.size());
    }

    @Test
    @DisplayName("la guida: un comando solo, il piano, la prima volta; dalla seconda anche «Più tardi»")
    void theGuideMakesThePlan() throws Exception {
        String first = sheet(home(HomeAsk.PLAN_GUIDE), "guida-piano");
        assertThat(first).contains("data-sheet-locked").contains("data-sheet-autoopen").contains("data-plan-guide")
                .contains("action=\"/dashboard/guida-piano\"").containsPattern("name=\"vai\" value=\"piano\"[^>]*>Crea il mio piano<")
                .contains("data-plan-guide-ring").contains("Poi lo trovi sempre qui")
                .doesNotContain("Più tardi").doesNotContain("data-sheet-close").doesNotContain("??");
        assertThat(sheet(home(HomeAsk.PLAN_GUIDE_AGAIN), "guida-piano")).containsPattern("name=\"vai\" value=\"dopo\"[^>]*>Più tardi<");
    }

    @Test
    @DisplayName("il primo giorno c'è quel foglio e basta: niente «Imposta il tuo piano», niente avvisi aperti sopra la Home")
    void nothingElseAsks() throws Exception {
        for (HomeAsk ask : List.of(HomeAsk.PHONE_CHOICE, HomeAsk.PLAN_GUIDE, HomeAsk.PLAN_GUIDE_AGAIN)) {
            HomePages home = new HomePages();
            when(home.users.homeAskOf(eq(BodyPages.ATHLETE), anyBoolean())).thenReturn(ask);
            when(home.planNudge.asksFor(any(), any())).thenReturn(app.myono.service.PlanNudge.Ask.A_PLAN);
            String page = home.render(Map.of());
            assertThat(page).as(ask.name()).doesNotContain("id=\"imposta-piano\"").doesNotContain("notices-pop is-pop")
                    .doesNotContain("novita-letture").doesNotContain("consenso-ricerca-chiedi");
        }
        String usual = home(HomeAsk.NONE);
        assertThat(usual).doesNotContain("guida-piano").doesNotContain("collega-telefono");
    }

    @Test
    @DisplayName("con un piano già aperto la guida finisce da sola")
    void aPlanEndsTheGuide() throws Exception {
        HomePages home = new HomePages();
        when(home.users.homeAskOf(eq(BodyPages.ATHLETE), anyBoolean())).thenReturn(HomeAsk.PLAN_GUIDE, HomeAsk.NONE);
        when(home.planNudge.hasAPlan(eq(BodyPages.ATHLETE), any())).thenReturn(true);
        assertThat(home.render(Map.of())).doesNotContain("guida-piano");
        verify(home.users).endThePlanGuide(BodyPages.ATHLETE);
    }

    @Test
    @DisplayName("«Collega» concede tutto e fa partire subito la lettura; «Non ora» niente, e spegne quelle di prima; sono una risposta")
    void theAnswersAboutThePhone() throws Exception {
        HomePages home = new HomePages();
        HealthConsentService consents = mock(HealthConsentService.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ConsentsController(consents, home.users, home.currentUser,
                mock(LabService.class))).build();
        mvc.perform(post("/consensi/tutti").param("risposta", "no")).andExpect(redirectedUrl("/dashboard"))
                .andExpect(flash().attributeCount(0));
        verify(consents).switchAllOff(eq(BodyPages.ATHLETE), any());
        verifyNoMoreInteractions(consents);
        verify(home.users).choosePhoneReads(BodyPages.ATHLETE);

        mvc.perform(post("/consensi/tutti").param("risposta", "si")).andExpect(redirectedUrl("/dashboard"))
                .andExpect(flash().attribute("askPhone", true));
        verify(consents).grantAll(eq(BodyPages.ATHLETE), any());
        mvc.perform(post("/consensi/tutti").param("risposta", "forse")).andExpect(status().isBadRequest());

        HomePages chosen = new HomePages();
        MockMvcBuilders.standaloneSetup(new ConsentsController(consents, chosen.users, chosen.currentUser, mock(LabService.class)))
                .build().perform(get("/consensi").param("da", "home")).andExpect(model().attribute("back", "/dashboard"));
        verify(chosen.users).choosePhoneReads(BodyPages.ATHLETE);
    }

    /** The only way out of a sheet that does not close: without it every new athlete was back on the guide, for ever. */
    @Test
    @DisplayName("«Crea il mio piano» porta alle domande e la guida è vista; «Più tardi» la chiude solo dalla seconda volta")
    void theGuideHasAWayOut() throws Exception {
        HomePages home = new HomePages();
        when(home.users.homeAskOf(eq(BodyPages.ATHLETE), anyBoolean())).thenReturn(HomeAsk.PLAN_GUIDE);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(home.controller).build();
        mvc.perform(post("/dashboard/guida-piano")).andExpect(redirectedUrl("/dashboard"));
        mvc.perform(post("/dashboard/guida-piano").param("vai", "dopo")).andExpect(redirectedUrl("/dashboard"));
        verify(home.users, never()).endThePlanGuide(any());
        verify(home.users, never()).followThePlanGuide(any());
        mvc.perform(post("/dashboard/guida-piano").param("vai", "piano")).andExpect(redirectedUrl("/piani/nuovo"));
        verify(home.users).followThePlanGuide(BodyPages.ATHLETE);

        when(home.users.homeAskOf(eq(BodyPages.ATHLETE), anyBoolean())).thenReturn(HomeAsk.PLAN_GUIDE_AGAIN);
        mvc.perform(post("/dashboard/guida-piano")).andExpect(redirectedUrl("/dashboard"));
        verify(home.users, never()).endThePlanGuide(any());
        mvc.perform(post("/dashboard/guida-piano").param("vai", "dopo")).andExpect(redirectedUrl("/dashboard"));
        verify(home.users).endThePlanGuide(BodyPages.ATHLETE);
    }

    @Test
    @DisplayName("«Collega» scrive un consenso per ogni lettura del telefono, e le accende tutte")
    void oneYesIsEveryConsent() throws Exception {
        HomePages home = new HomePages();
        HealthConsentRepository rows = mock(HealthConsentRepository.class);
        MockMvcBuilders.standaloneSetup(new ConsentsController(new HealthConsentService(rows, true), home.users, home.currentUser,
                mock(LabService.class))).build().perform(post("/consensi/tutti").param("risposta", "si")).andExpect(redirectedUrl("/dashboard"));
        for (PhoneRead read : PhoneRead.CONSENTED) {
            verify(rows, atLeastOnce()).grant(eq(BodyPages.ATHLETE), eq(read.consentScope()), any());
            verify(rows, atLeastOnce()).switchTo(eq(BodyPages.ATHLETE), eq(read), eq(true), any());
        }
    }

    @Test
    @DisplayName("l'ordine: il telefono solo dove c'è, la guida, e la domanda sulla ricerca non nella prima settimana")
    void oneThingAtATime() {
        UserAccount newcomer = new UserAccount(UUID.randomUUID(), "a@example.com", "x", "A", NOW);
        assertThat(newcomer.homeAsk(true, NOW)).as("ingresso aperto").isEqualTo(HomeAsk.NONE);
        newcomer.finishOnboarding(false);
        Instant entered = newcomer.getOnboardingDoneAt();
        assertThat(newcomer.homeAsk(true, entered)).isEqualTo(HomeAsk.PHONE_CHOICE);
        assertThat(newcomer.homeAsk(false, entered)).as("nel browser non c'è un telefono da leggere").isEqualTo(HomeAsk.PLAN_GUIDE);
        assertThat(newcomer.seeThePhoneReads()).as("«I tuoi consensi» prima della domanda: per lui non è una novità").isFalse();
        newcomer.choosePhoneReads(entered);
        assertThat(newcomer.homeAsk(true, entered)).isEqualTo(HomeAsk.PLAN_GUIDE);
        newcomer.followThePlanGuide();
        assertThat(newcomer.homeAsk(true, entered)).as("tornato senza un piano").isEqualTo(HomeAsk.PLAN_GUIDE_AGAIN);
        newcomer.endThePlanGuide();
        assertThat(newcomer.homeAsk(true, entered.plus(Duration.ofDays(6)))).isEqualTo(HomeAsk.NONE);
        assertThat(newcomer.homeAsk(true, entered.plus(Duration.ofDays(7)))).isEqualTo(HomeAsk.RESEARCH);

        UserAccount onTheWeb = new UserAccount(UUID.randomUUID(), "b@example.com", "x", "B", NOW);
        onTheWeb.finishOnboarding(true);
        assertThat(onTheWeb.homeAsk(false, onTheWeb.getOnboardingDoneAt())).as("la novità non è per chi non ha scelto")
                .isEqualTo(HomeAsk.NONE);
    }

    @Test
    @DisplayName("il telefono si chiede solo dentro l'app")
    void onlyInsideTheApp() throws Exception {
        HomePages home = new HomePages();
        home.render(Map.of());
        verify(home.users).homeAskOf(BodyPages.ATHLETE, false);
        verify(home.users, never()).homeAskOf(BodyPages.ATHLETE, true);
    }

    private static String home(HomeAsk ask) throws Exception {
        HomePages home = new HomePages();
        when(home.users.homeAskOf(eq(BodyPages.ATHLETE), anyBoolean())).thenReturn(ask);
        return home.render(Map.of());
    }

    private static String sheet(String page, String id) {
        Matcher sheet = Pattern.compile("(?s)<dialog\\b[^>]*\\bid=\"" + id + "\".*?</dialog>").matcher(page);
        assertThat(sheet.find()).as("il foglio " + id).isTrue();
        return sheet.group();
    }
}
