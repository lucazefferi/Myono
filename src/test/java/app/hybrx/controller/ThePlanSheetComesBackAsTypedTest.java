package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.dto.PlanExerciseView;
import app.hybrx.dto.PlanSaveForm;
import app.hybrx.dto.TrainingPlanView;
import app.hybrx.service.TrainingPlanService;
import app.hybrx.view.GymPages;
import app.hybrx.view.TemplatePages;

/**
 * <b>Un salva respinto torna com'era scritto, e la frase si vede.</b>
 *
 * <p>La verifica nel browser del taglio 4a (26/09, D1): con 5000 nel campo kg «Aggiorna la scheda»
 * chiudeva il foglio con «Scheda salvata» e il carico di prima era perso. Adesso il servizio rifiuta
 * ({@code ARefusedSaveWritesNothingTest}) e il controller rimanda il foglio: aperto, con la frase
 * dentro, l'esercizio del campo sbagliato aperto, e i valori del modulo - il «5000», il nome
 * svuotato, la serie aggiunta col «+» che non ha ancora un id. Senza script passa dal flash, con lo
 * script («+ Aggiungi esercizio» porta i campi con sé) dalla risposta HTMX. E il foglio di una scheda
 * salvata scrive i carichi come li vuole il campo: «62.5» e «60», non «62.50» e «60.00».
 */
class ThePlanSheetComesBackAsTypedTest {

    private static String dialogOf(String page) {
        String dialog = TemplatePages.element(page, "data-plan-edit-dialog");
        assertThat(dialog).as("il foglio c'è").isNotEmpty();
        return dialog;
    }

    /** Il {@code value} del campo che si chiama {@code name}, o null se il campo non ce l'ha. */
    private static String valueOf(String html, String name) {
        Matcher field = Pattern.compile("<(?:input|textarea)[^>]*name=\"" + Pattern.quote(name) + "\"[^>]*>")
                .matcher(html);
        assertThat(field.find()).as("il campo " + name).isTrue();
        Matcher value = Pattern.compile("\\svalue=\"([^\"]*)\"").matcher(field.group());
        return value.find() ? value.group(1) : null;
    }

    /** Il foglio come l'atleta l'ha lasciato: nome svuotato, 5000 kg, e una serie nuova col «+». */
    private static PlanSaveForm typed(TrainingPlanView plan) {
        PlanExerciseView squat = plan.exercises().get(0);
        PlanSaveForm form = new PlanSaveForm();
        form.setName("");
        form.setSnapshot(true);
        PlanSaveForm.ExerciseRow row = new PlanSaveForm.ExerciseRow();
        row.setId(squat.id());
        row.setName("Squat bulgaro");
        List<PlanSaveForm.SetRow> sets = new ArrayList<>();
        squat.sets().forEach(set -> {
            PlanSaveForm.SetRow one = new PlanSaveForm.SetRow();
            one.setId(set.id());
            one.setReps("8");
            one.setWeightKg(sets.isEmpty() ? "5000" : "60");
            one.setRestSeconds("90");
            sets.add(one);
        });
        PlanSaveForm.SetRow drafted = new PlanSaveForm.SetRow();
        drafted.setReps("6");
        drafted.setWeightKg("70,5");
        sets.add(drafted);
        row.setSets(sets);
        form.setExercises(new ArrayList<>(List.of(row)));
        return form;
    }

    @Test
    @DisplayName("senza script il salva respinto torna al foglio aperto, con la frase e il modulo in flash")
    void aRefusedSaveComesBackToTheSheet() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        UUID squat = plan.exercises().get(0).id();
        PlanSaveForm form = typed(plan);
        when(server.plans.saveAll(GymPages.ATHLETE, plan.id(), form)).thenReturn(
                Optional.of(new TrainingPlanService.Refusal("plan.refused.weight", squat)));

        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();
        assertThat(server.controller.save(plan.id(), form, null, new ExtendedModelMap(), flash, new org.springframework.mock.web.MockHttpServletResponse()))
                .as("al foglio, dove la frase sta in cima: sull'esercizio restava sopra lo schermo")
                .isEqualTo("redirect:/plans/" + plan.id() + "?modifica=true#plan-edit");
        assertThat(new HashMap<String, Object>(flash.getFlashAttributes()))
                .containsEntry("builderError", "plan.refused.weight")
                .containsEntry("planTyped", form)
                .containsEntry("openExerciseId", squat)
                .as("niente «Scheda salvata» su un salva che non ha scritto niente")
                .doesNotContainKey("savedKey");
    }

    @Test
    @DisplayName("la pagina ridisegna il foglio com'era scritto, e sopra la scheda salvata")
    void theSheetIsDrawnAsTyped() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        UUID squat = plan.exercises().get(0).id();
        Map<String, Object> flash = new HashMap<>();
        flash.put("builderError", "plan.refused.weight");
        flash.put("planTyped", typed(plan));
        flash.put("openExerciseId", squat);
        String page = GymPages.planPage(server.open(plan, "true", flash));

        assertThat(TemplatePages.element(page, "page-title")).as("la pagina dice quello che è salvato")
                .contains(plan.name());
        String sheet = dialogOf(page);
        assertThat(sheet.substring(0, sheet.indexOf('>'))).as("il foglio arriva aperto")
                .containsPattern("\\sopen(?=[\\s>=])");
        assertThat(TemplatePages.element(TemplatePages.element(sheet, "plan-edit-body"), "alert-error"))
                .as("la frase dentro al foglio, con il tetto che il server applica")
                .contains("fino a " + app.hybrx.dto.SetFields.MAX_WEIGHT_KG.toPlainString() + " kg");
        assertThat(valueOf(sheet, "name")).as("il nome svuotato resta vuoto").isEmpty();
        assertThat(valueOf(sheet, "exercises[0].sets[0].weightKg")).as("il 5000 torna").isEqualTo("5000");
        assertThat(valueOf(sheet, "exercises[0].sets[1].weightKg")).isEqualTo("60");
        assertThat(sheet).contains("Squat bulgaro");

        String drafted = "exercises[0].sets[" + plan.exercises().get(0).sets().size() + "]";
        assertThat(valueOf(sheet, drafted + ".weightKg")).as("la serie del «+» torna, com'era scritta")
                .isEqualTo("70,5");
        assertThat(valueOf(sheet, drafted + ".id")).as("senza un id: è ancora una serie nuova").isNullOrEmpty();
        assertThat(sheet).as("e la sua crocetta è una bozza, non un modulo verso /sets/null")
                .doesNotContain("/sets/null/");

        Matcher open = Pattern.compile("<details[^>]*id=\"exercise-" + squat + "\"[^>]*>").matcher(sheet);
        assertThat(open.find()).isTrue();
        assertThat(open.group()).as("l'esercizio del campo sbagliato è aperto").containsPattern("\\sopen");
        assertThat(sheet).as("gli esercizi che il modulo non aveva non si disegnano")
                .doesNotContain("Panca piana");
    }

    @Test
    @DisplayName("con lo script «+ Aggiungi esercizio» respinto non aggiunge niente e rimanda il foglio scritto")
    void aRefusedCommandComesBackInTheHtmxAnswer() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        UUID squat = plan.exercises().get(0).id();
        PlanSaveForm form = typed(plan);
        when(server.plans.find(GymPages.ATHLETE, plan.id())).thenReturn(Optional.of(plan));
        when(server.plans.saveAll(GymPages.ATHLETE, plan.id(), form)).thenReturn(
                Optional.of(new TrainingPlanService.Refusal("plan.refused.name", null)));

        ExtendedModelMap model = new ExtendedModelMap();
        String view = server.controller.addExercise(plan.id(), form, "true", model,
                new RedirectAttributesModelMap(), new org.springframework.mock.web.MockHttpServletResponse());
        assertThat(view).isEqualTo(TrainingPlanController.BUILDER);
        verify(server.plans, never()).addExercise(any(), any());

        String sheet = dialogOf(TemplatePages.view(view, new HashMap<>(model)));
        assertThat(TemplatePages.element(TemplatePages.element(sheet, "plan-edit-body"), "alert-error"))
                .contains("Dai un nome alla scheda");
        assertThat(valueOf(sheet, "exercises[0].sets[0].weightKg")).isEqualTo("5000");
        assertThat(sheet).contains("Squat bulgaro");
    }

    @Test
    @DisplayName("il foglio di una scheda salvata scrive «62.5» e «60» nei campi, non «62.50» e «60.00»")
    void theFieldsOfASavedPlanHaveNoTrailingZeros() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.daLeggere();
        String sheet = dialogOf(GymPages.planPage(server.open(plan, "true")));

        assertThat(valueOf(sheet, "exercises[0].sets[0].weightKg")).isEqualTo("60");
        assertThat(valueOf(sheet, "exercises[0].sets[1].weightKg")).isEqualTo("62.5");
        assertThat(valueOf(sheet, "exercises[1].sets[0].weightKg")).isEqualTo("102.5");
        assertThat(valueOf(sheet, "exercises[0].sets[0].restSeconds")).isEqualTo("90");
        assertThat(valueOf(sheet, "exercises[1].sets[1].restSeconds")).as("senza recupero").isNullOrEmpty();
    }

    @Test
    @DisplayName("senza script il «+» al tetto delle serie lo dice, invece di tornare zitto")
    void thePlusAtTheCeilingSaysSo() {
        GymPages.Server server = new GymPages.Server();
        UUID plan = UUID.randomUUID();
        UUID exercise = UUID.randomUUID();
        when(server.plans.addSet(GymPages.ATHLETE, plan, exercise)).thenReturn(false);
        RedirectAttributesModelMap full = new RedirectAttributesModelMap();
        assertThat(server.controller.addSet(plan, exercise, new PlanSaveForm(), null, new ExtendedModelMap(), full, new org.springframework.mock.web.MockHttpServletResponse()))
                .as("al foglio, dove la frase sta in cima").isEqualTo("redirect:/plans/" + plan + "?modifica=true#plan-edit");
        assertThat(new HashMap<String, Object>(full.getFlashAttributes()))
                .containsEntry("builderError", "plan.set.full");

        when(server.plans.addSet(GymPages.ATHLETE, plan, exercise)).thenReturn(true);
        RedirectAttributesModelMap added = new RedirectAttributesModelMap();
        server.controller.addSet(plan, exercise, new PlanSaveForm(), null, new ExtendedModelMap(), added, new org.springframework.mock.web.MockHttpServletResponse());
        assertThat(added.getFlashAttributes()).doesNotContainKey("builderError");
    }
}
