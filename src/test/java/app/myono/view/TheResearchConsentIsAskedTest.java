package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.test.util.ReflectionTestUtils;
import app.myono.model.UserAccount;

/**
 * The research consent (25/12, the rule «never other athletes' data» reopened with consent): the athlete's plan outcomes may be
 * studied, without their name, by the Myono team to correct the rules that write the plans; the coach still speaks of this
 * athlete only. Off until switched on, asked once on the home to everyone past the setup; the switch of «I tuoi consensi» is in
 * {@code TheConsentsPageTest}.
 */
class TheResearchConsentIsAskedTest {

    private static final Instant GIVEN = Instant.parse("2026-12-25T09:00:00Z");

    @Test
    @DisplayName("sulla Home un pop-up che non si chiude, con «Sì» e «No» che rispondono lì, e l'informativa")
    void theHomeAsksOnce() throws Exception {
        HomePages home = new HomePages();
        when(home.users.homeAskOf(eq(BodyPages.ATHLETE), anyBoolean())).thenReturn(UserAccount.HomeAsk.RESEARCH);

        String page = home.render(Map.of());

        Matcher sheet = Pattern.compile("(?s)<dialog\\b([^>]*\\bid=\"consenso-ricerca-chiedi\"[^>]*)>(.*?)</dialog>").matcher(page);
        assertThat(sheet.find()).as("il pop-up").isTrue();
        assertThat(sheet.group(1)).contains("data-sheet-autoopen").contains("data-sheet-locked").contains("open");
        assertThat(sheet.group(2)).contains("Ci aiuti a migliorare i piani?")
                .contains("senza il tuo nome").contains("Il coach continua a parlare solo di te")
                .contains("href=\"/privacy-policy\"")
                .containsPattern("action=\"/consensi/ricerca\"")
                .contains("name=\"da\" value=\"home\"")
                .containsPattern("name=\"acceso\"\\s+value=\"false\"[^>]*>No, grazie<")
                .containsPattern("name=\"acceso\"\\s+value=\"true\"[^>]*>Sì, partecipo<")
                .doesNotContain("data-sheet-close").doesNotContain("orb-x");
        assertThat(page).as("un pop-up alla volta").doesNotContain("id=\"novita-letture\"");
    }

    @Test
    @DisplayName("con la novità del telefono c'è lei sola, e senza domande niente")
    void onePopUpAtATime() throws Exception {
        HomePages home = new HomePages();
        when(home.users.homeAskOf(eq(BodyPages.ATHLETE), anyBoolean())).thenReturn(UserAccount.HomeAsk.PHONE_READS);
        String withPhone = home.render(Map.of());
        assertThat(withPhone).contains("id=\"novita-letture\"").doesNotContain("consenso-ricerca-chiedi");

        HomePages quiet = new HomePages();
        when(quiet.users.homeAskOf(eq(BodyPages.ATHLETE), anyBoolean())).thenReturn(UserAccount.HomeAsk.NONE);
        assertThat(quiet.render(Map.of())).doesNotContain("consenso-ricerca-chiedi").doesNotContain("novita-letture");
    }

    @Test
    @DisplayName("l'account: chiesto a chi ha chiuso l'ingresso, una volta; sì accende, no spegne, e il telefono passa prima")
    void theAccountKnowsWhatItAnswered() {
        UserAccount athlete = new UserAccount(UUID.randomUUID(), "a@example.com", "x", "A", Instant.now());
        athlete.choosePhoneReads(Instant.now());
        assertThat(athlete.homeAsk(true, Instant.now())).as("ingresso aperto").isEqualTo(UserAccount.HomeAsk.NONE);
        ReflectionTestUtils.setField(athlete, "onboardingDoneAt", Instant.now());
        assertThat(athlete.homeAsk(true, Instant.now())).isEqualTo(UserAccount.HomeAsk.RESEARCH);
        assertThat(athlete.getResearchConsentAt()).as("spento finché non lo accende").isNull();

        athlete.answerResearch(true, GIVEN);
        assertThat(athlete.homeAsk(true, Instant.now())).isEqualTo(UserAccount.HomeAsk.NONE);
        assertThat(athlete.getResearchConsentAt()).isEqualTo(GIVEN);
        athlete.answerResearch(true, GIVEN.plusSeconds(60));
        assertThat(athlete.getResearchConsentAt()).as("un sì ripetuto non sposta la data").isEqualTo(GIVEN);
        athlete.answerResearch(false, GIVEN.plusSeconds(120));
        assertThat(athlete.getResearchConsentAt()).isNull();
        assertThat(athlete.getResearchAnsweredAt()).isEqualTo(GIVEN.plusSeconds(120));

        UserAccount before = new UserAccount(UUID.randomUUID(), "b@example.com", "x", "B", Instant.now());
        ReflectionTestUtils.setField(before, "onboardingDoneAt", Instant.now());
        assertThat(before.homeAsk(true, Instant.now())).as("la novità del telefono prima").isEqualTo(UserAccount.HomeAsk.PHONE_READS);
        before.seeThePhoneReads();
        assertThat(before.homeAsk(true, Instant.now())).as("poi la domanda").isEqualTo(UserAccount.HomeAsk.RESEARCH);
    }

}
