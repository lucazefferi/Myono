package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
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
import app.myono.dto.PlanSetView;
import app.myono.dto.TrainingPlanView;
import app.myono.view.GymPages;
import app.myono.view.TemplatePages;

/**
 * <b>La scheda si modifica dove si legge</b> (Luca, 05/10: <i>«L'anteprima della scheda deve essere direttamente
 * modificabile, non c'e' bisogno di avere un bottone in basso modifica scheda che ti apra dal basso la modifica»</i>).
 *
 * <p>Ogni carta e' un modulo che si salva da solo: la risposta di un salvataggio non ridisegna niente e porta fuori
 * banda solo quello che il server ha cambiato (il nome standard, il recupero riempito); un comando della carta torna
 * con la carta sola; aggiungere, togliere e spostare un esercizio tornano con la scheda. Senza script ogni strada
 * torna alla carta con un redirect. Le viste si rendono con il risolutore vero ({@code TemplatePages.view}): un
 * frammento reso a mano non prova che il controller lo possa restituire.
 *
 * <p>Dal 04/12 (DA-FARE §120) la carta di palestra non si salva più da sola: la pagina è la bozza della creazione fino a
 * «Salva modifiche». Le strade di ogni carta restano per una pagina aperta prima del rilascio, e qui si provano ancora.
 */
class ThePlanIsEditedWhereItIsReadTest {

    private static final MockHttpServletResponse NO_RESPONSE = new MockHttpServletResponse();

    private static PlanSaveForm card(PlanExerciseView exercise, String name, String... rests) {
        PlanSaveForm.ExerciseRow row = new PlanSaveForm.ExerciseRow();
        row.setId(exercise.id());
        row.setName(name);
        List<PlanSaveForm.SetRow> sets = new ArrayList<>();
        for (int i = 0; i < exercise.sets().size(); i++) {
            PlanSaveForm.SetRow set = new PlanSaveForm.SetRow();
            set.setId(exercise.sets().get(i).id());
            set.setReps("8");
            // Il carico come la scatola lo manda: quello salvato, scritto come si legge.
            set.setWeightKg(exercise.sets().get(i).weightForInput(java.util.Locale.ITALIAN));
            set.setRestSeconds(i < rests.length ? rests[i] : "90");
            sets.add(set);
        }
        row.setSets(sets);
        PlanSaveForm form = new PlanSaveForm();
        form.setExercises(new ArrayList<>(List.of(row)));
        return form;
    }

    /** Gli id che la risposta porta fuori banda. */
    private static List<String> oobIds(String answer) {
        List<String> ids = new ArrayList<>();
        Matcher tag = Pattern.compile("<[a-z]+[^>]*hx-swap-oob=\"true\"[^>]*>").matcher(answer);
        while (tag.find()) {
            Matcher id = Pattern.compile("\\sid=\"([^\"]+)\"").matcher(tag.group());
            assertThat(id.find()).as("un passeggero senza id non sa dove andare: " + tag.group()).isTrue();
            ids.add(id.group(1));
        }
        return ids;
    }

    /**
     * Dal 04/12 (DA-FARE §120) la pagina è la bozza: un modulo solo, quello della creazione, che non parte da solo e va a
     * «Salva modifiche»; ogni carta porta l'id della sua voce, il nome e la nota. Il titolo resta un campo che si salva da
     * solo. Il solo foglio che modifica è la scelta «Applica a questa» / «Crea una nuova».
     */
    @Test
    @DisplayName("la pagina: la bozza della creazione, una carta per esercizio con il suo id, il titolo e' un campo")
    void thePageIsTheForm() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        String page = GymPages.planPage(server.open(plan, null));

        // I fogli: le foto di un esercizio (26/10), che non modifica niente, e la scelta di dove vanno le modifiche.
        String choice = TemplatePages.element(page, "id=\"blocks-save-choice\"");
        assertThat(choice).contains("form=\"palestra\"").contains("value=\"this\"").contains("value=\"new\"");
        String sheets = page.replace(TemplatePages.element(page, "id=\"exercise-photo\""), "").replace(choice, "");
        assertThat(sheets).doesNotContain("<dialog").doesNotContain("modifica=").doesNotContain("id=\"plan-edit\"")
                .doesNotContain("data-plan-edit");
        assertThat(TemplatePages.element(page, "data-plan-title")).contains("name=\"name\"")
                .contains("action=\"/plans/" + plan.id() + "/save\"");

        String draft = TemplatePages.element(page, "id=\"palestra\"");
        assertThat(draft).startsWith("<form id=\"palestra\"").contains("action=\"/plans/" + plan.id() + "/gym\"")
                .as("niente parte da solo").doesNotContain("hx-trigger").doesNotContain("hx-post");
        assertThat(draft.substring(1)).as("un modulo dentro a un modulo il browser lo butta").doesNotContain("<form");
        String cards = draft.replaceAll("(?s)<template.*?</template>", "");
        for (int i = 0; i < plan.exercises().size(); i++) {
            PlanExerciseView exercise = plan.exercises().get(i);
            assertThat(cards).contains("name=\"exercises[" + i + "].id\" value=\"" + exercise.id() + "\"")
                    .contains("name=\"exercises[" + i + "].name\"")
                    .as("la nota sempre nel modulo: un salvataggio senza la cancellava")
                    .contains("name=\"exercises[" + i + "].notes\"");
            for (int j = 0; j < exercise.sets().size(); j++) {
                assertThat(cards).containsPattern(Pattern.quote("name=\"exercises[" + i + "].sets[" + j + "].id\"") + "\\s+"
                        + Pattern.quote("value=\"" + exercise.sets().get(j).id() + "\""));
            }
        }
        // Un ?riordina= che non e' «1» (scritto a mano) rende la scheda, non la vista che riordina.
        assertThat(GymPages.planPage(server.open(plan, "true"))).contains("id=\"palestra\"");
    }

    @Test
    @DisplayName("una scheda che non e' dell'atleta torna alla libreria")
    void somebodyElsesScheduleDoesNotOpen() {
        GymPages.Server server = new GymPages.Server();
        UUID theirs = UUID.randomUUID();
        when(server.plans.find(GymPages.ATHLETE, theirs)).thenReturn(Optional.empty());
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(server.controller.open(theirs, null, null, null, model)).isEqualTo("redirect:/allenamento");
        assertThat(model).doesNotContainKeys("plan", "typedSheet");
    }

    @Test
    @DisplayName("un salvataggio con lo script porta indietro solo quello che il server ha cambiato")
    void anAutosaveAnswersOnlyWhatChanged() {
        GymPages.Server server = new GymPages.Server();
        PlanSetView noRest = GymPages.serie(2, "8", null, 90);
        PlanExerciseView bench = new PlanExerciseView(UUID.randomUUID(), "Panca piana con bilanciere", null,
                List.of(GymPages.serie(1, "8", "60.00", 90), noRest), "Barbell_Bench_Press_-_Medium_Grip");
        TrainingPlanView plan = GymPages.scheda("Spinta", bench);
        when(server.plans.find(GymPages.ATHLETE, plan.id())).thenReturn(Optional.of(plan));
        when(server.plans.saveAll(any(), any(), any())).thenReturn(Optional.empty());

        // Scritto «panca piana» e un recupero vuoto: il server ha messo il nome standard e riempito il recupero.
        ExtendedModelMap model = new ExtendedModelMap();
        String view = server.controller.save(plan.id(), card(bench, "panca piana", "90", ""), null, "true", model,
                new RedirectAttributesModelMap(), NO_RESPONSE);
        assertThat(view).isEqualTo(TrainingPlanController.SAVED_ANSWER);
        String answer = TemplatePages.view(view, new HashMap<>(model));
        assertThat(oobIds(answer)).containsExactlyInAnyOrder("exercise-" + bench.id() + "-error",
                "exercise-" + bench.id() + "-name", "exercise-" + bench.id() + "-doors",
                "exercise-" + bench.id() + "-thumb", "set-" + noRest.id() + "-rest");
        // La miniatura segue il nome, come la porta di «Sostituisci» (26/10): quella dell'esercizio di adesso, dal 24/11
        // il suo disegno.
        assertThat(TemplatePages.element(answer, "id=\"exercise-" + bench.id() + "-thumb\""))
                .contains("src=\"/img/esercizi/disegni/mini/Barbell_Bench_Press_-_Medium_Grip-0.webp\"");
        assertThat(answer).as("il collegamento non si vede: lo decide il nome").doesNotContain("collegato");
        assertThat(answer).contains(">Panca piana con bilanciere</textarea>")
                .contains("name=\"exercises[0].sets[1].restSeconds\"");

        // Scritto com'e' salvato: niente nome e niente recuperi, solo la frase svuotata e la porta di «Sostituisci».
        ExtendedModelMap same = new ExtendedModelMap();
        server.controller.save(plan.id(), card(bench, "Panca piana con bilanciere", "90", "90"), null, "true", same,
                new RedirectAttributesModelMap(), NO_RESPONSE);
        assertThat(oobIds(TemplatePages.view(TrainingPlanController.SAVED_ANSWER, new HashMap<>(same))))
                .containsExactlyInAnyOrder("exercise-" + bench.id() + "-error", "exercise-" + bench.id() + "-doors",
                        "exercise-" + bench.id() + "-thumb");

        // Il titolo: la sua frase svuotata, e basta.
        PlanSaveForm title = new PlanSaveForm();
        title.setName("Spinta bis");
        ExtendedModelMap titled = new ExtendedModelMap();
        server.controller.save(plan.id(), title, null, "true", titled, new RedirectAttributesModelMap(), NO_RESPONSE);
        assertThat(oobIds(TemplatePages.view(TrainingPlanController.SAVED_ANSWER, new HashMap<>(titled))))
                .containsExactly("plan-title-error");
        // I posti di questi passeggeri li ha la pagina di prima del 04/12, per cui la strada resta (DA-FARE §120): la pagina
        // nuova è la bozza, che si salva intera (thePageIsTheForm).
    }

    /**
     * «+ Aggiungi esercizio» e poi il nome di un esercizio già fatto: il server mette nelle serie vuote i chili
     * dell'ultima volta (Luca, 05/10), e la risposta li porta fuori banda alle loro scatole. Un carico mandato com'era
     * salvato - «62.5» o «62,5» - non torna indietro.
     */
    @Test
    @DisplayName("i chili dell'ultima volta tornano alle scatole vuote, e solo a quelle")
    void theLastLoadsComeBackToTheEmptyBoxes() {
        GymPages.Server server = new GymPages.Server();
        PlanSetView first = GymPages.serie(1, "8", "60.00", 90);
        PlanSetView second = GymPages.serie(2, "8", "65.00", 90);
        PlanSetView typed = GymPages.serie(3, "8", "62.50", 90);
        PlanExerciseView bench = new PlanExerciseView(UUID.randomUUID(), "Panca piana con bilanciere", null,
                List.of(first, second, typed), "Barbell_Bench_Press_-_Medium_Grip");
        TrainingPlanView plan = GymPages.scheda("Spinta", bench);
        when(server.plans.find(GymPages.ATHLETE, plan.id())).thenReturn(Optional.of(plan));
        when(server.plans.saveAll(any(), any(), any())).thenReturn(Optional.empty());

        PlanSaveForm sent = card(bench, "Panca piana con bilanciere");
        sent.getExercises().get(0).getSets().get(0).setWeightKg("");
        sent.getExercises().get(0).getSets().get(1).setWeightKg(null);
        sent.getExercises().get(0).getSets().get(2).setWeightKg("62.5");
        ExtendedModelMap model = new ExtendedModelMap();
        server.controller.save(plan.id(), sent, null, "true", model, new RedirectAttributesModelMap(), NO_RESPONSE);
        String answer = TemplatePages.view(TrainingPlanController.SAVED_ANSWER, new HashMap<>(model));

        assertThat(oobIds(answer)).contains("set-" + first.id() + "-weight", "set-" + second.id() + "-weight")
                .doesNotContain("set-" + typed.id() + "-weight");
        assertThat(answer).contains("name=\"exercises[0].sets[0].weightKg\"").contains("value=\"60\"");
        // I posti di questi passeggeri li ha la pagina di prima del 04/12, per cui la strada resta (DA-FARE §120): la pagina
        // nuova è la bozza, che si salva intera (thePageIsTheForm).
    }

    @Test
    @DisplayName("un comando della carta torna con la carta sola, al posto suo, e il conto fuori banda")
    void aCommandAnswersWithTheCard() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        PlanExerciseView squat = plan.exercises().get(0);
        when(server.plans.find(GymPages.ATHLETE, plan.id())).thenReturn(Optional.of(plan));
        when(server.plans.saveAll(any(), any(), any())).thenReturn(Optional.empty());
        when(server.plans.addSet(GymPages.ATHLETE, plan.id(), squat.id())).thenReturn(true);

        ExtendedModelMap model = new ExtendedModelMap();
        MockHttpServletResponse response = new MockHttpServletResponse();
        String view = server.controller.save(plan.id(), card(squat, "Squat"), "addSet", "true", model,
                new RedirectAttributesModelMap(), response);

        assertThat(view).isEqualTo(TrainingPlanController.CARD_ANSWER);
        assertThat(response.getHeader("HX-Retarget")).isEqualTo("#exercise-" + squat.id());
        assertThat(response.getHeader("HX-Reswap")).isEqualTo("outerHTML");
        String answer = TemplatePages.view(view, new HashMap<>(model));
        assertThat(answer.strip()).startsWith("<li").contains("id=\"exercise-" + squat.id() + "\"")
                .doesNotContain("id=\"exercise-" + plan.exercises().get(1).id() + "\"");
        assertThat(oobIds(answer)).containsExactly("plan-count");
        assertThat(TemplatePages.element(answer, "class=\"exercise-order\"")).as("il numero della carta resta il suo")
                .contains(">Esercizio 1<");

        // Al tetto la carta lo dice, nel suo posto della frase.
        when(server.plans.addSet(GymPages.ATHLETE, plan.id(), squat.id())).thenReturn(false);
        ExtendedModelMap full = new ExtendedModelMap();
        server.controller.save(plan.id(), card(squat, "Squat"), "addSet", "true", full,
                new RedirectAttributesModelMap(), new MockHttpServletResponse());
        assertThat(TemplatePages.element(TemplatePages.view(TrainingPlanController.CARD_ANSWER, new HashMap<>(full)),
                "plan-line-error")).contains("L&#39;esercizio è pieno");
    }

    @Test
    @DisplayName("senza script ogni strada torna alla carta, o alla lista, con il redirect")
    void withoutAScriptEveryRoadComesBack() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        PlanExerciseView squat = plan.exercises().get(0);
        when(server.plans.saveAll(any(), any(), any())).thenReturn(Optional.empty());

        RedirectAttributesModelMap saved = new RedirectAttributesModelMap();
        assertThat(server.controller.save(plan.id(), card(squat, "Squat"), null, null, new ExtendedModelMap(), saved,
                NO_RESPONSE)).isEqualTo("redirect:/plans/" + plan.id() + "#exercise-" + squat.id());
        assertThat(new HashMap<String, Object>(saved.getFlashAttributes())).containsEntry("savedKey", "saved.plan");

        PlanSaveForm title = new PlanSaveForm();
        title.setName("Forza B");
        assertThat(server.controller.save(plan.id(), title, null, null, new ExtendedModelMap(),
                new RedirectAttributesModelMap(), NO_RESPONSE)).isEqualTo("redirect:/plans/" + plan.id());

        assertThat(server.controller.removeExercise(plan.id(), squat.id(), null, new ExtendedModelMap(), NO_RESPONSE))
                .isEqualTo("redirect:/plans/" + plan.id() + "#plan-read");

        UUID born = UUID.randomUUID();
        when(server.plans.addExercise(GymPages.ATHLETE, plan.id())).thenReturn(Optional.of(born));
        RedirectAttributesModelMap added = new RedirectAttributesModelMap();
        assertThat(server.controller.addExercise(plan.id(), null, null, null, new ExtendedModelMap(), added, NO_RESPONSE))
                .isEqualTo("redirect:/plans/" + plan.id() + "#exercise-" + born);
    }

    @Test
    @DisplayName("«la scheda e' piena» si legge in cima, con lo script e senza")
    void aFullScheduleSaysSo() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        when(server.plans.find(GymPages.ATHLETE, plan.id())).thenReturn(Optional.of(plan));
        when(server.plans.addExercise(GymPages.ATHLETE, plan.id())).thenReturn(Optional.empty());

        ExtendedModelMap model = new ExtendedModelMap();
        String view = server.controller.addExercise(plan.id(), null, null, "true", model, new RedirectAttributesModelMap(),
                NO_RESPONSE);
        assertThat(view).isEqualTo(TrainingPlanController.BUILDER);
        assertThat(TemplatePages.element(TemplatePages.view(view, new HashMap<>(model)), "data-arrive-here"))
                .contains("La scheda è piena");

        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();
        server.controller.addExercise(plan.id(), null, null, null, new ExtendedModelMap(), flash, NO_RESPONSE);
        Map<String, Object> after = new HashMap<>(flash.getFlashAttributes());
        assertThat(after).containsEntry("builderError", "plan.exercise.full");
        assertThat(TemplatePages.element(GymPages.planPage(server.open(plan, null, after)), "data-arrive-here"))
                .contains("La scheda è piena");
    }

    @Test
    @DisplayName("le frecce di «Riordina», senza script, spostano e si torna alla vista sulla riga")
    void theArrowsMoveAndStay() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        UUID second = plan.exercises().get(1).id();
        when(server.plans.find(GymPages.ATHLETE, plan.id())).thenReturn(Optional.of(plan));

        assertThat(server.controller.moveExercise(plan.id(), second, "up"))
                .isEqualTo("redirect:/plans/" + plan.id() + "?riordina=1#order-" + second);
        verify(server.plans).moveExercise(GymPages.ATHLETE, plan.id(), second, true);
        server.controller.moveExercise(plan.id(), second, "down");
        verify(server.plans).moveExercise(GymPages.ATHLETE, plan.id(), second, false);

        String page = GymPages.planPage(server.open(plan, "1"));
        assertThat(page).contains("plan-order-list").contains("id=\"order-" + second + "\"")
                .doesNotContain("data-plan-line")
                .as("e «Fatto» torna alla scheda").contains("href=\"/plans/" + plan.id() + "#plan-read\"");
        int size = plan.exercises().size();
        assertThat(Pattern.compile("name=\"direction\" value=\"up\"").matcher(page).results().count())
                .as("la prima non sale").isEqualTo(size - 1);
        assertThat(Pattern.compile("name=\"direction\" value=\"down\"").matcher(page).results().count())
                .as("l'ultima non scende").isEqualTo(size - 1);
        assertThat(GymPages.planPage(server.open(plan, null))).as("dalla scheda ci si arriva con un collegamento")
                .contains("href=\"/plans/" + plan.id() + "?riordina=1#plan-read\"");
    }

    /**
     * «Il riordina non mi piace deve avere il solito simbolo per trascinare», e poi, sulla libreria: «stessa logica e
     * stile che c'e' qui» (Luca, 05/10). Ogni riga e' una tessera della libreria con la presa a sinistra e il suo id
     * in un campo del modulo dell'ordine; il modulo lo manda la barra «Salva modifiche» della libreria, e si torna
     * alla vista con «Scheda salvata». Un id storto si salta.
     */
    @Test
    @DisplayName("in «Riordina» le righe della libreria, e «Salva modifiche» manda l'ordine intero")
    void theSaveBarSendsTheWholeOrder() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        when(server.plans.find(GymPages.ATHLETE, plan.id())).thenReturn(Optional.of(plan));
        String page = GymPages.planPage(server.open(plan, "1"));

        assertThat(TemplatePages.element(page, "id=\"plan-exercise-order\""))
                .contains("action=\"/plans/" + plan.id() + "/exercises/order\"").doesNotContain("hx-post");
        assertThat(TemplatePages.element(page, "save-float")).as("la barra della libreria, che guarda questo modulo")
                .contains("data-watch=\"plan-exercise-order\"").contains("form=\"plan-exercise-order\"")
                .contains("data-discard");
        for (PlanExerciseView exercise : plan.exercises()) {
            String row = TemplatePages.element(page, "id=\"order-" + exercise.id() + "\"");
            assertThat(row).as("una tessera della libreria").startsWith("<li class=\"record-tile plan-row plan-order-row\"");
            assertThat(row.indexOf("class=\"plan-grip\"")).as("la presa a sinistra, prima del nome")
                    .isLessThan(row.indexOf("record-what")).isPositive();
            assertThat(row).containsPattern("<input type=\"hidden\" name=\"ids\" form=\"plan-exercise-order\" value=\""
                    + exercise.id() + "\">").contains("class=\"plan-move\"");
        }
        assertThat(Pattern.compile("name=\"ids\"").matcher(page).results().count()).isEqualTo(plan.exercises().size());

        UUID first = plan.exercises().get(0).id();
        UUID last = plan.exercises().get(plan.exercises().size() - 1).id();
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        assertThat(server.controller.orderExercises(plan.id(), List.of(last.toString(), "non-un-id", first.toString()),
                redirect)).isEqualTo("redirect:/plans/" + plan.id() + "?riordina=1#plan-read");
        verify(server.plans).orderExercises(GymPages.ATHLETE, plan.id(), List.of(last, first));
        assertThat(redirect.getFlashAttributes().get("savedKey")).isEqualTo("saved.plan");
    }
}
