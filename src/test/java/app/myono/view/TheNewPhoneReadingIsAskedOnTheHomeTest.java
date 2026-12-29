package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import app.myono.controller.ConsentsController;
import app.myono.model.UserAccount;
import app.myono.service.LabService;

/**
 * The news of resting heart rate and HRV (09/12, Luca: «forza obbligatoriamente la scelta dei consensi per chi ha già fatto il
 * primo accesso, chi fa per la prima volta accesso all'app non vede messaggio»): a pop-up on the home that does not close and
 * leads to «I tuoi consensi», whose opening ends it; and only for an athlete past the setup who chose before the reading existed.
 */
class TheNewPhoneReadingIsAskedOnTheHomeTest {

    @Test
    @DisplayName("sulla Home un pop-up che si apre da solo, senza X, con un comando solo verso «I tuoi consensi»")
    void theHomeHoldsTheNews() throws Exception {
        HomePages home = new HomePages();
        when(home.users.homeAskOf(eq(BodyPages.ATHLETE), anyBoolean())).thenReturn(UserAccount.HomeAsk.PHONE_READS);

        String page = home.render(Map.of());

        Matcher sheet = Pattern.compile("(?s)<dialog\\b([^>]*\\bid=\"novita-letture\"[^>]*)>(.*?)</dialog>").matcher(page);
        assertThat(sheet.find()).as("il pop-up").isTrue();
        assertThat(sheet.group(1)).contains("data-sheet-autoopen").contains("data-sheet-locked").contains("open");
        assertThat(sheet.group(2)).contains("Ora leggiamo anche battito a riposo e HRV").contains("per tutti")
                .contains("un orologio, un bracciale o un anello")
                .as("nel browser tutte e due le sorgenti")
                .contains("collegalo a Salute di Apple su iPhone o a Health Connect su Android")
                .contains("href=\"/consensi\"").contains("Scegli i consensi")
                .doesNotContain("data-sheet-close").doesNotContain("orb-x");
    }

    @Test
    @DisplayName("nell'app la sola sorgente del suo telefono: Salute di Apple su iPhone, Health Connect su Android")
    void theAppNamesItsOwnStore() throws Exception {
        assertThat(app.myono.controller.NativeAppAdvice.storeOf(
                "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) MyonoApp/12")).isEqualTo("ios");
        assertThat(app.myono.controller.NativeAppAdvice.storeOf("Mozilla/5.0 (Linux; Android 15) wv MyonoApp/12"))
                .isEqualTo("android");
        assertThat(app.myono.controller.NativeAppAdvice.storeOf("Mozilla/5.0 (Linux; Android 15) Chrome/140"))
                .as("Chrome su Android è la web app").isEqualTo("web");

        HomePages home = new HomePages();
        when(home.users.homeAskOf(eq(BodyPages.ATHLETE), anyBoolean())).thenReturn(UserAccount.HomeAsk.PHONE_READS);
        for (String store : new String[] {"ios", "android"}) {
            var model = home.model(Map.of());
            model.addAttribute("phoneNewsStore", store);
            model.addAttribute("today", BodyPages.NOW.today());
            model.addAttribute("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
            model.addAttribute("nativeApp", true);
            String page = TheHomeRendersWholeTest.renderMain("dashboard/index", model);
            if (store.equals("ios")) {
                assertThat(page).contains("collegalo a Salute di Apple.").doesNotContain("Health Connect");
            } else {
                assertThat(page).contains("collegalo a Health Connect.").doesNotContain("Salute di Apple");
            }
        }
    }

    @Test
    @DisplayName("senza novità da vedere il pop-up non c'è")
    void noNewsNoSheet() throws Exception {
        HomePages home = new HomePages();
        when(home.users.homeAskOf(eq(BodyPages.ATHLETE), anyBoolean())).thenReturn(UserAccount.HomeAsk.NONE);

        assertThat(home.render(Map.of())).doesNotContain("novita-letture");
    }

    @Test
    @DisplayName("aprire «I tuoi consensi» segna la novità vista, e la pagina la dice quella volta, con «Indietro» verso la Home")
    void openingTheConsentsEndsIt() throws Exception {
        HomePages home = new HomePages();
        when(home.users.seeThePhoneReads(BodyPages.ATHLETE)).thenReturn(true);
        ConsentsController controller = new ConsentsController(mock(app.myono.service.HealthConsentService.class),
                home.users, home.currentUser, mock(LabService.class));
        MockMvcBuilders.standaloneSetup(controller).build()
                .perform(get("/consensi"))
                .andExpect(model().attribute("phoneReadsNews", true))
                .andExpect(model().attribute("back", "/dashboard"));
        verify(home.users).seeThePhoneReads(BodyPages.ATHLETE);
    }

    @Test
    @DisplayName("chi ha chiuso l'ingresso prima la vede; chi sceglie entrando o apre i consensi no")
    void whoSeesIt() {
        UserAccount before = new UserAccount(UUID.randomUUID(), "prima@example.com", "x", "Prima", Instant.now());
        assertThat(before.hasNewPhoneReadsToSee()).as("ingresso ancora aperto").isFalse();
        ReflectionTestUtils.setField(before, "onboardingDoneAt", Instant.now());
        assertThat(before.hasNewPhoneReadsToSee()).as("ingresso chiuso prima del battito").isTrue();
        assertThat(before.seeThePhoneReads()).as("la prima apertura dei consensi").isTrue();
        assertThat(before.hasNewPhoneReadsToSee()).as("dopo i consensi").isFalse();
        assertThat(before.seeThePhoneReads()).as("la seconda non è più una novità").isFalse();

        UserAccount newcomer = new UserAccount(UUID.randomUUID(), "nuovo@example.com", "x", "Nuovo", Instant.now());
        newcomer.finishOnboarding(false);
        assertThat(newcomer.homeAsk(true, Instant.now())).as("entrando la scelta è la prima cosa").isEqualTo(UserAccount.HomeAsk.PHONE_CHOICE);
        newcomer.choosePhoneReads(Instant.now());
        assertThat(newcomer.hasNewPhoneReadsToSee()).as("scelto entrando, con il battito").isFalse();
    }
}
