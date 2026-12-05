package app.myono.controller;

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
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.PlanExerciseView;
import app.myono.dto.PlanSaveForm;
import app.myono.dto.TrainingPlanView;
import app.myono.service.TrainingPlanService;
import app.myono.view.GymPages;
import app.myono.view.TemplatePages;

/**
 * <b>Una carta respinta torna com'era scritta, e la frase si legge nella carta.</b>
 *
 * <p>La verifica nel browser del taglio 4a (26/09, D1): con 5000 nel campo kg il salva diceva «Scheda salvata» e il
 * carico di prima era perso. Il servizio rifiuta ({@code ARefusedSaveWritesNothingTest}); qui il controller e la
 * pagina. Dal 05/10 la scheda si modifica dove si legge, una carta per modulo: con lo script la risposta e' la frase
 * sola, 422, nel suo posto dentro alla carta, e i campi restano come sono; senza, la pagina torna sulla carta,
 * disegnata con i valori del modulo, e le altre carte come sono salvate - con una carta sola nel modulo, la pagina
 * di prima ne disegnava una sola (critica dell'architetto, 05/10). E una scheda salvata scrive i carichi come si
 * leggono: «62,5» e «60», non «62.50» e «60.00».
 */
class ThePlanSheetComesBackAsTypedTest {

    /** Il {@code value} del campo che si chiama {@code name} in questo pezzo di pagina, o null. */
    static String valueOf(String html, String name) {
        Matcher field = Pattern.compile("<input[^>]*name=\"" + Pattern.quote(name) + "\"[^>]*>").matcher(html);
        assertThat(field.find()).as("il campo " + name).isTrue();
        Matcher value = Pattern.compile("\\svalue=\"([^\"]*)\"").matcher(field.group());
        return value.find() ? value.group(1) : null;
    }

    /** Il testo di un {@code <textarea>} che si chiama {@code name}. */
    static String textOf(String html, String name) {
        Matcher field = Pattern.compile("<textarea[^>]*name=\"" + Pattern.quote(name) + "\"[^>]*>([^<]*)</textarea>")
                .matcher(html);
        assertThat(field.find()).as("il campo " + name).isTrue();
        return field.group(1);
    }

    /** La carta dello squat come l'atleta l'ha lasciata: il nome cambiato, 5000 kg nella prima serie. */
    private static PlanSaveForm typed(TrainingPlanView plan) {
        PlanExerciseView squat = plan.exercises().get(0);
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
        row.setSets(sets);
        PlanSaveForm form = new PlanSaveForm();
        form.setExercises(new ArrayList<>(List.of(row)));
        return form;
    }

    @Test
    @DisplayName("senza script la carta respinta torna sulla carta, con la frase e il modulo in flash")
    void aRefusedCardComesBackToTheCard() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        UUID squat = plan.exercises().get(0).id();
        PlanSaveForm form = typed(plan);
        when(server.plans.saveAll(GymPages.ATHLETE, plan.id(), form)).thenReturn(
                Optional.of(new TrainingPlanService.Refusal("plan.refused.weight", squat)));

        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();
        assertThat(server.controller.save(plan.id(), form, null, null, new ExtendedModelMap(), flash,
                new MockHttpServletResponse()))
                .isEqualTo("redirect:/plans/" + plan.id() + "#exercise-" + squat);
        assertThat(new HashMap<String, Object>(flash.getFlashAttributes()))
                .containsEntry("builderError", "plan.refused.weight")
                .containsEntry("planTyped", form)
                .containsEntry("refusedExerciseId", squat)
                .as("niente «Scheda salvata» su un salva che non ha scritto niente")
                .doesNotContainKey("savedKey");
    }

    /**
     * La bozza della scheda salvata (04/12, DA-FARE §120): «Applica a questa» respinto torna alla scheda con la frase in cima,
     * la bozza com'era scritta - il 5000 compreso - e la carta respinta aperta; le altre carte come il modulo le portava.
     */
    @Test
    @DisplayName("«Applica a questa» respinto: la bozza torna com'era scritta, la frase in cima e la carta respinta aperta")
    void aRefusedDraftComesBackAsTyped() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        UUID squat = plan.exercises().get(0).id();
        PlanSaveForm form = typed(plan);
        PlanSaveForm.ExerciseRow bench = new PlanSaveForm.ExerciseRow();
        bench.setId(plan.exercises().get(1).id());
        bench.setName("Panca piana");
        form.getExercises().add(0, bench);
        when(server.plans.rewriteGym(GymPages.ATHLETE, plan.id(), form)).thenReturn(
                Optional.of(new TrainingPlanService.Refusal("plan.refused.weight", squat)));

        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();
        assertThat(server.controller.saveGymDraft(plan.id(), form, "this", flash))
                .isEqualTo("redirect:/plans/" + plan.id() + "#plan-read");
        Map<String, Object> after = new HashMap<>(flash.getFlashAttributes());
        assertThat(after).containsEntry("builderError", "plan.refused.weight").containsEntry("draftOpen", 1)
                .as("niente «Scheda salvata» su un salva che non ha scritto niente").doesNotContainKey("savedKey");

        String page = GymPages.planPage(server.open(plan, null, after));
        assertThat(TemplatePages.element(page, "data-arrive-here")).contains("fino a 1000 kg");
        String draft = TemplatePages.element(page, "id=\"palestra\"").replaceAll("(?s)<template.*?</template>", "");
        assertThat(valueOf(draft, "exercises[1].name")).isEqualTo("Squat bulgaro");
        assertThat(valueOf(draft, "exercises[1].sets[0].weightKg")).as("il 5000 torna").isEqualTo("5000");
        assertThat(valueOf(draft, "exercises[1].sets[1].weightKg")).isEqualTo("60");
        assertThat(valueOf(draft, "exercises[1].id")).isEqualTo(squat.toString());
        assertThat(valueOf(draft, "exercises[0].name")).as("l'ordine del modulo").isEqualTo("Panca piana");
        assertThat(draft.split("<details class=\"plan-create-exercise-card\"", -1)[2]).as("la carta respinta, aperta")
                .startsWith(" data-plan-create-exercise-row open");
        assertThat(draft.split("<details class=\"plan-create-exercise-card\"", -1)[1]).as("l'altra chiusa")
                .doesNotStartWith(" data-plan-create-exercise-row open");
        assertThat(TemplatePages.element(page, "page-title")).as("il titolo e' quello salvato").contains(plan.name());
    }

    @Test
    @DisplayName("con lo script il rifiuto e' la frase sola, 422, nel suo posto dentro alla carta")
    void withAScriptTheRefusalIsTheSentenceInTheCard() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        UUID squat = plan.exercises().get(0).id();
        PlanSaveForm form = typed(plan);
        when(server.plans.saveAll(GymPages.ATHLETE, plan.id(), form)).thenReturn(
                Optional.of(new TrainingPlanService.Refusal("plan.refused.weight", squat)));

        ExtendedModelMap model = new ExtendedModelMap();
        MockHttpServletResponse response = new MockHttpServletResponse();
        String view = server.controller.save(plan.id(), form, "addSet", "true", model,
                new RedirectAttributesModelMap(), response);

        assertThat(view).isEqualTo(TrainingPlanController.REFUSAL);
        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getHeader("HX-Retarget")).isEqualTo("#exercise-" + squat + "-error");
        assertThat(response.getHeader("HX-Reswap")).isEqualTo("innerHTML");
        verify(server.plans, never()).addSet(any(), any(), any());
        assertThat(TemplatePages.view(view, new HashMap<>(model))).as("la frase sola, nessun markup intorno")
                .contains("fino a 1000 kg").doesNotContain("<");

        // Il rifiuto del titolo va sotto il titolo.
        PlanSaveForm title = new PlanSaveForm();
        title.setName("");
        when(server.plans.saveAll(GymPages.ATHLETE, plan.id(), title)).thenReturn(
                Optional.of(new TrainingPlanService.Refusal("plan.refused.name", null)));
        MockHttpServletResponse titled = new MockHttpServletResponse();
        server.controller.save(plan.id(), title, null, "true", new ExtendedModelMap(),
                new RedirectAttributesModelMap(), titled);
        assertThat(titled.getHeader("HX-Retarget")).isEqualTo("#plan-title-error");
        // Dal 04/12 la pagina nuova non ha più questi posti: la bozza si salva intera (aRefusedDraftComesBackAsTyped). La
        // strada resta per una pagina aperta prima del rilascio, che li ha.
    }

    @Test
    @DisplayName("le scatole di una scheda salvata scrivono «62,5» e «60», non «62.50» e «60.00»")
    void theBoxesOfASavedPlanHaveNoTrailingZeros() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.daLeggere();
        String page = GymPages.planPage(server.open(plan, null));
        String draft = TemplatePages.element(page, "id=\"palestra\"");

        assertThat(valueOf(draft, "exercises[0].sets[0].weightKg")).isEqualTo("60");
        assertThat(valueOf(draft, "exercises[0].sets[1].weightKg")).isEqualTo("62,5");
        assertThat(valueOf(draft, "exercises[1].sets[0].weightKg")).isEqualTo("102,5");
        assertThat(valueOf(draft, "exercises[0].sets[0].restSeconds")).isEqualTo("90");
        assertThat(valueOf(draft, "exercises[1].sets[1].restSeconds")).as("senza recupero").isNullOrEmpty();
    }
}
