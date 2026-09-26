package app.hybrx.view;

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
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.dto.MacroTargetForm;
import app.hybrx.model.UserAccount;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.repository.UserDisciplineRepository;
import app.hybrx.repository.UserGoalRepository;
import app.hybrx.service.AthleteClock;
import app.hybrx.service.DashboardService;
import app.hybrx.service.UserService;
import app.hybrx.service.WeightGuardrail;
import app.hybrx.service.WeightLogService;
import app.hybrx.util.IdGenerator;

/**
 * Gli obiettivi del cibo respinti tornano com'erano scritti, nella piega aperta, con la frase dentro
 * (taglio 6, D2, 26/09).
 *
 * <p><b>Prima.</b> Con lo script, 90000 kcal e 150 g di proteine: la carta tornava con 2200 e 120 - i
 * numeri del database -, la piega chiusa, e la frase in cima alla carta, 41 punti sopra lo schermo
 * (misurato sull'app di prova). Senza script la frase non arrivava affatto (D1). Il modulo respinto
 * torna com'era arrivato ({@code macroTyped}), la piega aperta, la frase sopra al bottone.
 *
 * <p><b>E il rifiuto non scrive</b>: guardato sull'account, perché {@code updateMacroTargets} scrive
 * per dirty checking, senza un {@code save} da contare (critica del server, E5).
 */
class ARefusedTargetComesBackAsTypedTest {

    @Test
    @DisplayName("con lo script: la carta torna con 90000 e 150 nei campi, la piega aperta, la frase dentro")
    void aRefusedTargetComesBackAsTyped() {
        BodyPages.Food food = new BodyPages.Food();
        when(food.users.updateMacroTargets(eq(BodyPages.ATHLETE), any())).thenReturn("nutrition.targets.error.range");
        ExtendedModelMap model = new ExtendedModelMap();

        String view = food.controller.saveTargets(new MacroTargetForm(90000, 150, null, null), "true", model,
                new RedirectAttributesModelMap());
        String card = BodyPages.Food.card(view, model);

        String fold = TemplatePages.element(card, "<details class=\"macro-edit\"");
        assertThat(fold).startsWith("<details class=\"macro-edit\" open");
        assertThat(fold).containsPattern("<p class=\"alert alert-error\"[^>]*data-arrive-here[^>]*>Questi obiettivi");
        assertThat(TheBodyWeightTakesACommaTest.field(fold, "kcal")).contains("value=\"90000\"");
        assertThat(TheBodyWeightTakesACommaTest.field(fold, "proteinG")).contains("value=\"150\"");
        assertThat(card.substring(0, card.indexOf("<details class=\"macro-edit\"")))
                .as("e non anche in cima alla carta").doesNotContain("Questi obiettivi");
    }

    @Test
    @DisplayName("senza script: il flash porta il modulo scritto e la piega da aprire")
    void withoutAScriptTheFlashCarriesTheForm() {
        BodyPages.Food food = new BodyPages.Food();
        when(food.users.updateMacroTargets(eq(BodyPages.ATHLETE), any())).thenReturn("nutrition.targets.error.range");
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        MacroTargetForm typed = new MacroTargetForm(90000, 150, null, null);

        food.controller.saveTargets(typed, null, new ExtendedModelMap(), redirect);

        assertThat(new java.util.HashMap<String, Object>(redirect.getFlashAttributes())).containsEntry("nutritionSheet", "obiettivi")
                .containsEntry("macroTyped", typed);
        assertThat(typed).as("il flash sta nella sessione: il modulo si serializza")
                .isInstanceOf(java.io.Serializable.class);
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
                mock(WeightLogService.class), mock(AthleteClock.class));

        String refusal = users.updateMacroTargets(athlete, new MacroTargetForm(90000, 150, null, null));

        assertThat(refusal).isEqualTo("nutrition.targets.error.range");
        assertThat(account.getTargetKcal()).isEqualTo(2000);
        assertThat(account.getTargetProteinG()).isEqualTo((short) 120);
    }
}
