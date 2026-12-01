package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import app.myono.controller.DashboardCommentController;
import app.myono.dto.BoxAdvice;
import app.myono.dto.GymCoachReply;
import app.myono.model.DashboardBox;
import app.myono.model.PlanInForce;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AiBudgetGuard;
import app.myono.service.AthleteClock;
import app.myono.service.AthleteTouches;
import app.myono.service.DashboardCommentService;
import app.myono.service.MonthlySpend;
import app.myono.service.PainFollowUp;
import app.myono.service.RenewalMonth;

/**
 * Quando è finita solo la parte automatica il riquadro tiene il commento di prima e dice fino a quando, con la chat a un
 * tocco (28/11, Luca sulla Home di Davide: «Il coach torna domani» *«è sbagliato»*, *«è brutto»* - il coach in chat
 * c'era, e il riquadro era vuoto). Quando è finita la spesa intera, la chat è ferma anche lei, e resta «Il coach torna».
 * Il frammento si rende con il modello che scrive il controller vero.
 */
class ThePausedCommentsSayUntilWhenTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 28);
    private static final String BEFORE = "La settimana è carica, il recupero di ieri regge.";

    static String markup(MonthlySpend.Stop spend) {
        return markup(spend, true);
    }

    /** Il riquadro reso dopo il rifiuto: {@code again} se è già la seconda richiesta, quella dopo i venti secondi. */
    static String markup(MonthlySpend.Stop spend, boolean again) {
        return markup(spend, MonthlySpend.Stop.SPEND_DAY_REACHED, again);
    }

    /** Lo stesso, con la parte automatica ferma per oggi ({@code SPEND_DAY_REACHED}: dal 01/12 è solo del giorno) o no. */
    static String markup(MonthlySpend.Stop spend, MonthlySpend.Stop unprompted, boolean again) {
        return markup(spend, unprompted, again, false);
    }

    /** Lo stesso, con l'atleta che ha appena salvato qualcosa ({@code touching}): la Home aspetterebbe cinque minuti. */
    static String markup(MonthlySpend.Stop spend, MonthlySpend.Stop unprompted, boolean again, boolean touching) {
        UUID athlete = UUID.randomUUID();
        AthleteTouches touches = new AthleteTouches();
        if (touching) {
            touches.touched(athlete, Instant.now());
        }
        DashboardCommentService comments = mock(DashboardCommentService.class);
        when(comments.generate(eq(athlete), eq(DashboardBox.LOAD), anyBoolean()))
                .thenReturn(GymCoachReply.unavailable("ai.plan.unprompted"));
        Map<DashboardBox, BoxAdvice> stored = new EnumMap<>(DashboardBox.class);
        stored.put(DashboardBox.LOAD, new BoxAdvice(BEFORE, Instant.parse("2026-11-27T18:00:00Z"),
                TODAY.minusDays(1), false, 1, "facts"));
        when(comments.stored(athlete)).thenReturn(stored);
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(athlete, "d@example.com", "Davide", Role.USER));
        MonthlySpend.Standing standing = new MonthlySpend.Standing(RenewalMonth.containing(TODAY.minusDays(2), TODAY),
                TODAY, spend, null, null, false, 0, 0, 0, unprompted, new BigDecimal("0.17"),
                new BigDecimal("0.70"), null);
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.allowance(athlete)).thenReturn(
                new AiBudgetGuard.Allowance(0, 0, 0, 0, false, standing, PlanInForce.PRO, true));
        ExtendedModelMap model = new ExtendedModelMap();

        new DashboardCommentController(comments, currentUser, mock(PainFollowUp.class), mock(AthleteClock.class),
                touches, budget).comment("load", true, again, model);
        Map<String, Object> page = new HashMap<>(model);
        // Il formato dei giorni ha il costruttore del suo pacchetto: qui basta che risponda.
        page.put("when", mock(app.myono.controller.AthleteTimeFormat.class));
        return AWithheldAnswerLeavesTheBoxEmptyTest.render(page);
    }

    @Test
    @DisplayName("finita la parte automatica: il commento di prima resta, e la riga porta alla chat")
    void theCommentStaysAndTheChatIsATouchAway() {
        String markup = markup(null);

        assertThat(markup).contains(BEFORE);
        assertThat(markup).contains("ai.plan.homeBack.DAY").contains("href=\"/chat\"")
                .contains("ai.plan.homeBack.chat");
        assertThat(markup).doesNotContain("ai.plan.coachBack");
    }

    @Test
    @DisplayName("finita la spesa intera: la chat è ferma anche lei, il riquadro è vuoto e dice quando torna il coach")
    void withTheWholeSpendGoneTheCoachIsAway() {
        String markup = markup(MonthlySpend.Stop.SPEND_WEEK_REACHED);

        assertThat(markup).doesNotContain(BEFORE).doesNotContain("ai.plan.homeBack");
        assertThat(markup).contains("ai.plan.coachBack.WEEK");
    }

    /**
     * Al primo rifiuto il riquadro aspetta venti secondi e chiede ancora, una volta (28/11, l'analisi di Davide: «una volta
     * scattato, il riquadro non riprova fino al giorno dopo», e i riquadri in volo potevano far scattare il tetto per qualche
     * secondo). Intanto tiene il commento di prima; la seconda richiesta porta {@code again}, e il suo rifiuto resta.
     */
    @Test
    @DisplayName("al primo rifiuto il riquadro richiede una volta dopo venti secondi, con il commento di prima")
    void theFirstRefusalAsksOnceMore() {
        String first = markup(null, false);

        assertThat(first).contains(BEFORE).contains("hx-post=\"/dashboard/comment/load?auto=true&amp;again=true\"")
                .contains("delay:20000ms").as("la riga c'è già nei venti secondi").contains("ai.plan.homeBack.DAY");
        // E nei venti secondi il riquadro non promette un commento (01/12): «Myono sta guardando…» sopra a «tornano domani»
        // si contraddicevano a ogni apertura della Home, e il commento di prima non è attenuato come uno che sta per cambiare.
        assertThat(first).doesNotContain("dashboard.comment.thinking").doesNotContain("is-superseded");
        assertThat(markup(null, true)).as("la seconda non richiede più").doesNotContain("again=true")
                .contains("ai.plan.homeBack.DAY");
    }

    /**
     * Con la chat ferma anche lei, per oggi, il riquadro richiede ma senza il commento di prima (revisione del 28/11: per
     * venti secondi era firmato da un coach che non c'è, contro la 2026-11-28 (4)); e un tetto che torna fra giorni non
     * richiede affatto, perché una chiamata finita non lo sblocca.
     */
    @Test
    @DisplayName("con la chat ferma il riquadro richiede senza il commento di prima; un tetto di giorni non richiede")
    void theRetryKeepsTheRules() {
        String chatStopped = markup(MonthlySpend.Stop.SPEND_DAY_REACHED, false);
        assertThat(chatStopped).contains("again=true").doesNotContain(BEFORE).doesNotContain("ai-feedback")
                .as("nemmeno senza il commento di prima").doesNotContain("dashboard.comment.thinking");

        // La parte automatica dal 01/12 torna sempre domani: un tetto di giorni è la spesa della settimana.
        String forTheWeek = markup(MonthlySpend.Stop.SPEND_WEEK_REACHED, MonthlySpend.Stop.SPEND_DAY_REACHED, false);
        assertThat(forTheWeek).doesNotContain("again=true").contains("ai.plan.coachBack.WEEK");
    }

    /**
     * Con i commenti già fermi la Home non aspetta che l'atleta smetta di toccare (28/11, Davide: il commento «è rimasto fermo
     * al 27»): l'attesa finiva nello stesso rifiuto, e intanto il riquadro mostrava il commento di ieri senza la riga. Ogni
     * gesto salvato ripartiva da capo, quindi la riga non arrivava mai.
     */
    @Test
    @DisplayName("con i commenti fermi un gesto appena salvato non fa aspettare: la riga c'è subito")
    void aTouchDoesNotHideTheStop() {
        String markup = markup(null, MonthlySpend.Stop.SPEND_DAY_REACHED, true, true);

        assertThat(markup).contains(BEFORE).contains("ai.plan.homeBack.DAY");
    }
}
