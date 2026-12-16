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

    /**
     * L'Hyrox dal vivo (03/12, Luca: «esecuzione live come le ripetute coi blocchi e il tempo che cresce negli esercizi»):
     * «Hyrox» al posto di «Ripetute», il passaggio continuo, e ogni passo con il nome del suo blocco - la stazione o «Corsa» -
     * e il segno di quelli che finiscono con un tocco.
     */
    @Test
    @DisplayName("l'Hyrox: il nome di ogni blocco, le stazioni a tocco, e il passaggio senza START")
    void aHyroxNamesItsBlocks() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), UUID.randomUUID(), "Simulazione", SportType.HYROX);
        plan.addBlock(UUID.randomUUID(), app.myono.model.TrainingPlanBlock.Kind.WORK).update(
                app.myono.model.TrainingPlanBlock.Kind.WORK, app.myono.model.TrainingPlanBlock.Measure.DISTANCE, null,
                java.util.List.of(new app.myono.model.TrainingPlanBlock.SetPlan(1000, null, "5:00/km", null)),
                UUID::randomUUID);
        plan.addBlock(UUID.randomUUID(), app.myono.model.TrainingPlanBlock.Kind.WORK).update(
                app.myono.model.TrainingPlanBlock.Kind.WORK, app.myono.model.TrainingPlanBlock.Measure.DISTANCE,
                app.myono.model.HyroxStation.WALL_BALLS, java.util.List.of(new app.myono.model.TrainingPlanBlock.SetPlan(
                        null, null, null, null, null, null, 50, new java.math.BigDecimal("6"))), UUID::randomUUID);
        RunSteps steps = RunSteps.of(plan).orElseThrow();
        Map<String, Object> model = new HashMap<>();
        model.put("intervals", new LiveIntervals(plan.getId(), plan.getName(), SportType.HYROX, steps));
        model.put("draftOwner", "0123456789abcdef0123456789abcdef");
        model.put("fullScreen", true);
        String page = TemplatePages.main("training/live-intervals", model);
        String list = TemplatePages.element(page, "data-iv-steps");
        assertThat(list).contains("data-name=\"Corsa\"").contains("data-name=\"Wall balls\"")
                .containsPattern("data-tap=\"yes\"[^>]*>50 × 6 kg<");
        assertThat(page).contains("data-iv-flow=\"continuous\"").contains("Hyrox · Pronte")
                .contains("data-station-label=\"Da fare\"");
        assertThat(TemplatePages.element(page(), "data-iv-steps")).as("le ripetute di corsa restano com'erano")
                .doesNotContain("data-tap=").doesNotContain("data-name=");
    }

    /**
     * Il CrossFit dal vivo (04/12, Luca: «fai CrossFit e ocr»): «CrossFit» in testa, il passaggio continuo, la corsa del WOD
     * chiamata «Corsa» e la finestra dell'AMRAP senza nome di corsa, a tocco e con il suo tempo.
     */
    @Test
    @DisplayName("il CrossFit: la corsa si chiama «Corsa», la finestra dell'AMRAP no, e tutte e due nel passaggio continuo")
    void aCrossfitNamesItsRunOnly() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), UUID.randomUUID(), "AMRAP con corsa", SportType.CROSSFIT);
        plan.addBlock(UUID.randomUUID(), app.myono.model.TrainingPlanBlock.Kind.WORK).update(
                app.myono.model.TrainingPlanBlock.Kind.WORK, app.myono.model.TrainingPlanBlock.Measure.DISTANCE, null,
                java.util.List.of(new app.myono.model.TrainingPlanBlock.SetPlan(400, null, null, null)), UUID::randomUUID);
        plan.addBlock(UUID.randomUUID(), app.myono.model.TrainingPlanBlock.Kind.WORK).update(
                app.myono.model.TrainingPlanBlock.Kind.WORK, app.myono.model.TrainingPlanBlock.Measure.TIME, null,
                java.util.List.of(new app.myono.model.TrainingPlanBlock.SetPlan(null, 720, "più giri possibile", null)),
                UUID::randomUUID);
        Map<String, Object> model = new HashMap<>();
        model.put("intervals", new LiveIntervals(plan.getId(), plan.getName(), SportType.CROSSFIT,
                RunSteps.of(plan).orElseThrow()));
        model.put("draftOwner", "0123456789abcdef0123456789abcdef");
        model.put("fullScreen", true);
        String page = TemplatePages.main("training/live-intervals", model);
        String list = TemplatePages.element(page, "data-iv-steps");
        assertThat(list).containsOnlyOnce("data-name=\"Corsa\"")
                .containsPattern("data-tap=\"yes\"[^>]*data-duration=\"720\"[^>]*>più giri possibile<");
        assertThat(page).contains("data-iv-flow=\"continuous\"").contains("CrossFit · Pronte");
    }

    /**
     * AMRAP ed EMOM dal vivo (V273, 04/12): la finestra si chiama «Più giri possibile», i blocchi del giro portano il loro
     * ruolo, il minuto il suo, e le frasi di «Giro completato» e di «Fatto» sono nella pagina. Fino a questa prova nessuna resa
     * aveva un passo AMRAP, e un'espressione rotta nel nome del passo fermava la pagina a metà senza che niente andasse rosso.
     */
    @Test
    @DisplayName("AMRAP ed EMOM: la finestra col suo nome, il giro e il minuto col loro ruolo, le frasi dei due tocchi")
    void anAmrapAndAnEmomRender() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), UUID.randomUUID(), "AMRAP ed EMOM", SportType.CROSSFIT);
        app.myono.model.TrainingPlanBlock window = plan.addBlock(UUID.randomUUID(), app.myono.model.TrainingPlanBlock.Kind.WORK);
        window.update(app.myono.model.TrainingPlanBlock.Kind.WORK, app.myono.model.TrainingPlanBlock.Measure.TIME, null,
                java.util.List.of(new app.myono.model.TrainingPlanBlock.SetPlan(null, 720, "più giri possibile", null)),
                UUID::randomUUID);
        window.time(app.myono.model.TrainingPlanBlock.Timing.AMRAP);
        app.myono.model.TrainingPlanBlock round = plan.addBlock(UUID.randomUUID(), app.myono.model.TrainingPlanBlock.Kind.WORK);
        round.update(app.myono.model.TrainingPlanBlock.Kind.WORK, app.myono.model.TrainingPlanBlock.Measure.TIME, null,
                java.util.List.of(new app.myono.model.TrainingPlanBlock.SetPlan(null, null, null, null)), UUID::randomUUID);
        app.myono.model.TrainingPlanBlock minute = plan.addBlock(UUID.randomUUID(),
                app.myono.model.TrainingPlanBlock.Kind.COOLDOWN);
        minute.update(app.myono.model.TrainingPlanBlock.Kind.COOLDOWN, app.myono.model.TrainingPlanBlock.Measure.TIME,
                app.myono.model.HyroxStation.WALL_BALLS,
                java.util.List.of(new app.myono.model.TrainingPlanBlock.SetPlan(null, 60, null, null)), UUID::randomUUID);
        Map<String, Object> model = new HashMap<>();
        model.put("intervals", new LiveIntervals(plan.getId(), plan.getName(), SportType.CROSSFIT,
                RunSteps.of(plan).orElseThrow()));
        model.put("draftOwner", "0123456789abcdef0123456789abcdef");
        model.put("fullScreen", true);
        String page = TemplatePages.main("training/live-intervals", model);
        String list = TemplatePages.element(page, "data-iv-steps");
        assertThat(list).contains("data-name=\"Più giri possibile\"").containsPattern("data-role=\"AMRAP\"[^>]*>più giri possibile<")
                .contains("data-role=\"ROUND\"");
        assertThat(page).as("le frasi dei due tocchi").contains(">Giro completato<").contains(">Fatto<")
                .contains("Tempo scaduto · giri: {0}").contains("</main>");
    }

    /** 16/12: a plan's running test tells the script to end the recording at its distance; any other card does not. */
    @Test
    @DisplayName("il test di corsa di un piano dice allo script di chiudere alla distanza; un'altra scheda no")
    void aRunTestEndsAtItsDistance() {
        TrainingPlan plan = UniformBlocks.fourByThousand(UUID.randomUUID(), SportType.RUNNING);
        RunSteps steps = RunSteps.of(plan).orElseThrow();
        Map<String, Object> model = new HashMap<>();
        model.put("intervals", new LiveIntervals(plan.getId(), "Test", SportType.RUNNING, steps, true));
        model.put("draftOwner", "0123456789abcdef0123456789abcdef");
        model.put("fullScreen", true);

        assertThat(TemplatePages.main("training/live-intervals", model)).contains("data-iv-ends=\"at-distance\"");
        assertThat(page()).doesNotContain("data-iv-ends");
    }
}
