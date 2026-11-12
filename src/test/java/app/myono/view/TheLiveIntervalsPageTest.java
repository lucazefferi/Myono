package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.LiveIntervals;
import app.myono.dto.RunSteps;
import app.myono.dto.UniformBlocks;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;

/**
 * La pagina delle ripetute dal vivo (lotto 2, 12/10; mock 2a-2f), resa davvero: i passi per lo script, l'impronta della
 * scheda, le tacche delle ripetute, i testi che lo script scrive, e la strada del tapis roulant.
 */
class TheLiveIntervalsPageTest {

    private static String page() {
        TrainingPlan plan = UniformBlocks.fourByThousand(UUID.randomUUID(), SportType.RUNNING);
        app.myono.dto.UniformBlocks.recoverBy(plan.getBlocks().get(1), app.myono.model.TrainingPlanBlock.Recovery.WALKING);
        RunSteps steps = RunSteps.of(plan).orElseThrow();
        Map<String, Object> model = new HashMap<>();
        model.put("intervals", new LiveIntervals(plan.getId(), plan.getName(), SportType.RUNNING, steps));
        model.put("draftOwner", "0123456789abcdef0123456789abcdef");
        model.put("leaveUrl", "/plans/" + plan.getId());
        model.put("fullScreen", true);
        return TemplatePages.main("training/live-intervals", model).replace("data-plan-print=\"" + steps.print() + "\"",
                "data-plan-print=\"PRINT\"");
    }

    @Test
    @DisplayName("i passi della scheda per lo script, uno per serie, con misura, passo e recupero")
    void theStepsAreOnThePage() {
        String page = page();
        String list = TemplatePages.element(page, "data-iv-steps");
        assertThat(list.split("<li", -1)).hasSize(7);
        assertThat(list).contains("data-kind=\"WARMUP\"").contains("data-kind=\"COOLDOWN\"")
                .containsPattern("data-kind=\"WORK\"[^>]*data-work=\"4\"[^>]*data-distance=\"1000\"")
                .contains("data-recovery=\"90\"").contains(">4:38/km<")
                .as("come si recupera, per lo script (V165)").contains("data-recovery-mode=\"WALKING\"");
        assertThat(page).contains("data-plan-print=\"PRINT\"").contains("data-save-url=\"/api/allenamento/ripetute\"")
                .contains("data-iv-state=\"ready\"").contains("data-sport=\"RUNNING\"");
        assertThat(TemplatePages.element(page, "class=\"live-iv-dots\"").split("data-iv-dot=", -1))
                .as("una tacca per ripetuta").hasSize(5);
    }

    @Test
    @DisplayName("come i mock: le tre parti, STOP rosso in alto, il comando grande, il riepilogo con la tabella")
    void itLooksLikeTheMocks() {
        String page = page();
        assertThat(page).contains(">Riscaldamento<").contains(">Sessione<").contains(">Defaticamento<")
                .contains("data-iv-stop-top").contains("data-iv-main").contains("live-iv-table")
                .contains("data-iv-save").contains("data-iv-discard").contains("<h1 class=\"live-run-title\">4 × 1.000 m</h1>");
        assertThat(TemplatePages.element(page, "data-iv-texts")).contains("data-k=\"startWork\">Start ripetuta {0}<")
                .contains("data-k=\"end.WORK\">Fine ripetuta<").contains("data-k=\"recNext\">Prossima · {0} di {1}<")
                .contains("data-k=\"phase.WORK\">Ripetuta {0} di {1}<");
        assertThat(page).as("la parte in corso, grande, sopra il comando (Luca, 12/10)")
                .containsPattern("class=\"live-iv-phase\" data-iv-phase");
        assertThat(page.indexOf("data-iv-phase")).isLessThan(page.indexOf("data-iv-main"));
        assertThat(page.indexOf("data-iv-phase")).as("i due passi sotto la parte in corso (Luca, 12/10)")
                .isLessThan(page.indexOf("data-iv-target-box"));
        assertThat(page).contains(">Passo obiettivo<").contains("data-iv-phase-how")
                .contains("data-k=\"how.WALKING\">Camminata<");
    }

    @Test
    @DisplayName("senza GPS, sul tapis roulant: «Esegui» col tracker")
    void theTreadmillOpensTheTracker() {
        String form = TemplatePages.element(page(), "class=\"live-iv-treadmill\"");
        assertThat(form).containsPattern("action=\"/plans/[0-9a-f-]{36}/execute\"").contains("method=\"post\"")
                .contains("name=\"tracker\" value=\"1\"");
    }
}
