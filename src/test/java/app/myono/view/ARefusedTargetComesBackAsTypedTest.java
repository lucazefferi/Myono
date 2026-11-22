package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import app.myono.dto.MacroTargetForm;
import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.UserDisciplineRepository;
import app.myono.repository.UserGoalRepository;
import app.myono.service.AthleteClock;
import app.myono.service.DashboardService;
import app.myono.service.UserService;
import app.myono.service.WeightGuardrail;
import app.myono.service.WeightLogService;
import app.myono.util.IdGenerator;

/**
 * Gli obiettivi del cibo respinti tornano com'erano scritti, nel loro foglio aperto, con la frase dentro
 * (taglio 6, D2, 26/09).
 *
 * <p><b>Prima.</b> Con lo script, 90000 kcal e 150 g di proteine: la carta tornava con 2200 e 120 - i
 * numeri del database -, la piega chiusa, e la frase in cima alla carta, 41 punti sopra lo schermo
 * (misurato sull'app di prova). Senza script la frase non arrivava affatto (D1).
 *
 * <p><b>Riscritta con il ridisegno</b> (lo stesso giorno): gli obiettivi sono un foglio. Con lo script
 * un rifiuto non scambia il foglio - i numeri scritti restano - e la frase va nel suo posto
 * ({@code #obiettivi-error}); senza, il modulo arrivato viaggia nel flash ({@code macroTyped}) e
 * {@code /diet} riapre il foglio con quei numeri.
 *
 * <p><b>E il rifiuto non scrive</b>: guardato sull'account, perché {@code updateMacroTargets} scrive
 * per dirty checking, senza un {@code save} da contare (critica del server, E5).
 */
class ARefusedTargetComesBackAsTypedTest {

    @Test
    @DisplayName("con lo script: la frase nel foglio, che non si scambia")
    void withAScriptTheSentenceGoesToTheSheet() throws Exception {
        BodyPages.Food food = new BodyPages.Food();
        when(food.users.updateMacroTargets(eq(BodyPages.ATHLETE), any())).thenReturn("nutrition.targets.error.range");

        var answer = food.mvc.perform(MockMvcRequestBuilders.post("/nutrition/targets")
                .param("kcal", "90000").param("proteinG", "150").header("HX-Request", "true")).andReturn();

        assertThat(answer.getResponse().getHeader("HX-Retarget")).isEqualTo("#obiettivi-error");
        assertThat(BodyPages.Food.card(answer.getModelAndView().getViewName(), answer.getModelAndView().getModel()))
                .contains("Questi obiettivi sono fuori");
    }

    @Test
    @DisplayName("senza script: il foglio riaperto su /diet, con 90000 e 150 nei campi e la frase dentro")
    void withoutAScriptTheFormComesBack() {
        BodyPages.Food food = new BodyPages.Food();
        when(food.users.updateMacroTargets(eq(BodyPages.ATHLETE), any())).thenReturn("nutrition.targets.error.range");

        BodyPages.Answer refused = BodyPages.perform(food.mvc, MockMvcRequestBuilders.post("/nutrition/targets")
                .param("kcal", "90000").param("proteinG", "150"));

        assertThat(refused.redirect()).isEqualTo("/diet?obiettivi=true#obiettivi");
        assertThat(refused.flash()).containsEntry("nutritionSheet", "obiettivi").containsKey("macroTyped");
        assertThat(refused.flash().get("macroTyped")).as("il flash sta nella sessione: il modulo si serializza")
                .isInstanceOf(java.io.Serializable.class);
        String sheet = TheWeightSheetComesBackAsTypedTest.sheet(BodyPages.render("diet/index",
                new BodyPages.Diet().get(refused.flash(), "obiettivi", "true").model()), "obiettivi");
        assertThat(TheWeightSheetComesBackAsTypedTest.opening(sheet)).contains("open");
        assertThat(sheet).containsPattern("<p class=\"alert alert-error\" data-arrive-here>Questi obiettivi");
        assertThat(TheBodyWeightTakesACommaTest.field(sheet, "kcal")).contains("value=\"90000\"");
        assertThat(TheBodyWeightTakesACommaTest.field(sheet, "proteinG")).contains("value=\"150\"");
    }

    /**
     * «Pasti e nutrizione» ha il suo foglio degli obiettivi (22/11, Davide: «Insegna terza pagina a cui tornare»): il modulo
     * parte senza htmx, e salvato o rifiutato torna lì, non al monitor.
     */
    @Test
    @DisplayName("da «Pasti e nutrizione»: il foglio sulla pagina, senza htmx; salvato torna allo storico, rifiutato si riapre lì")
    void theMealsPageIsAThirdWayBack() {
        BodyPages.Diet diet = new BodyPages.Diet();
        BodyPages.Answer page = BodyPages.perform(diet.mvc, MockMvcRequestBuilders.get("/diet/pasti").param("obiettivi", "true"));
        assertThat(page.view()).isEqualTo("diet/meals");
        assertThat(page.model()).containsEntry("foodPage", "/diet/pasti").containsEntry("openSheet", "obiettivi");
        String html = BodyPages.render("diet/meals", page.model());
        String sheet = TheWeightSheetComesBackAsTypedTest.sheet(html, "obiettivi");
        assertThat(TheWeightSheetComesBackAsTypedTest.opening(sheet)).contains("open");
        assertThat(sheet).contains("name=\"back\" value=\"/diet/pasti\"").doesNotContain("hx-post")
                .contains("href=\"/diet/pasti\"");
        assertThat(html).as("la pagina: il titolo, la riga degli obiettivi, lo storico intero con il dito, le pastiglie verso se stessa")
                .contains("<h1 class=\"page-title\">Pasti e nutrizione</h1>")
                .contains("href=\"/diet/pasti?obiettivi=true#obiettivi\" data-sheet-open=\"obiettivi\"")
                .contains("id=\"storico\"").contains("class=\"macro-dot").contains("data-chart-touch")
                .contains("hx-get=\"/diet/storico?da=pasti&amp;vista=s&amp;grafico=kcal\"");
        assertThat(BodyPages.perform(diet.mvc, MockMvcRequestBuilders.get("/diet/pasti").param("settimana", "true"))
                .model()).as("le pastiglie dello storico non aprono un foglio").containsEntry("openSheet", null);

        BodyPages.Food food = new BodyPages.Food();
        when(food.users.updateMacroTargets(eq(BodyPages.ATHLETE), any())).thenReturn(null);
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.post("/nutrition/targets")
                .param("kcal", "2600").param("back", "/diet/pasti")).redirect()).isEqualTo("/diet/pasti#andamento");
        when(food.users.updateMacroTargets(eq(BodyPages.ATHLETE), any())).thenReturn("nutrition.targets.error.range");
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.post("/nutrition/targets")
                .param("kcal", "90000").param("back", "/diet/pasti")).redirect()).isEqualTo("/diet/pasti?obiettivi=true#obiettivi");
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.post("/nutrition/targets")
                .param("kcal", "90000").param("back", "https://altro.example")).redirect())
                .as("un indirizzo che non è nell'elenco torna al monitor").isEqualTo("/diet?obiettivi=true#obiettivi");
    }

    @Test
    @DisplayName("il rifiuto non tocca l'account: i bersagli restano quelli di prima")
    void aRefusalWritesNothing() {
        UUID athlete = UUID.randomUUID();
        UserAccountRepository accounts = mock(UserAccountRepository.class);
        UserAccount account = new UserAccount(athlete, "giulia@example.com", "hash", "Giulia", Instant.now());
        account.setTargetKcal(2000);
        account.setTargetProteinG((short) 120);
        when(accounts.findById(athlete)).thenReturn(Optional.of(account));
        UserService users = new UserService(accounts, mock(UserDisciplineRepository.class),
                mock(UserGoalRepository.class), new WeightGuardrail(), mock(PasswordEncoder.class),
                mock(IdGenerator.class), mock(PersistentTokenRepository.class), mock(DashboardService.class),
                mock(WeightLogService.class), mock(AthleteClock.class), mock(org.springframework.transaction.PlatformTransactionManager.class));

        String refusal = users.updateMacroTargets(athlete, new MacroTargetForm(90000, 150, null, null));

        assertThat(refusal).isEqualTo("nutrition.targets.error.range");
        assertThat(account.getTargetKcal()).isEqualTo(2000);
        assertThat(account.getTargetProteinG()).isEqualTo((short) 120);
    }
}
