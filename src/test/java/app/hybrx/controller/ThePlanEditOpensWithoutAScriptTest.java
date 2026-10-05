package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.dto.PlanSaveForm;
import app.hybrx.dto.TrainingPlanView;
import app.hybrx.view.GymPages;
import app.hybrx.view.TemplatePages;

/**
 * <b>«Modifica scheda» apre il foglio anche senza script, e il foglio resta aperto dopo un
 * comando.</b>
 *
 * <p>Prima era un {@code <button type="button">}: senza script un bottone morto, e la scheda non si
 * modificava affatto. Dal taglio 4a (26/09) è un collegamento a {@code /plans/{id}?modifica=true},
 * e il server manda il foglio già aperto - il patto dei fogli aperti dal server
 * ({@code src/main/resources/CLAUDE.md}): {@code open} e {@code data-sheet-autoopen} per chi ha lo
 * script, che lo riapre modale e toglie {@code modifica} dall'indirizzo
 * ({@code data-sheet-autoopen-drop}); una X che è un collegamento per chi non ce l'ha.
 *
 * <p>I comandi del foglio senza script (una serie in più o in meno, un esercizio in più o in meno)
 * tornano con il foglio aperto; il salva no, perché dopo aver salvato il foglio si chiude. La
 * risposta HTMX di un comando torna invece chiusa: con {@code open} il foglio sarebbe aperto e non
 * modale, che {@code checkin.css} con lo script nasconde - e «Modifica scheda» non lo riaprirebbe
 * più ({@code apri()} chiama {@code showModal} solo su un foglio chiuso). Lo riapre {@code riapri()}.
 */
class ThePlanEditOpensWithoutAScriptTest {

    private static final Path JS = Path.of("src/main/resources/static/js/app.js");

    /** Il foglio, che c'è: un'assenza cercata su una stringa vuota passerebbe sempre. */
    private static String dialogOf(String page) {
        String dialog = TemplatePages.element(page, "data-plan-edit-dialog");
        assertThat(dialog).as("il foglio c'è").isNotEmpty();
        return dialog;
    }

    private static String openingTag(String element) {
        return element.substring(0, element.indexOf('>') + 1);
    }

    @Test
    @DisplayName("?modifica=true manda il foglio aperto, con cosa togliere dall'indirizzo")
    void theSheetArrivesOpen() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        Map<String, Object> model = server.open(plan, "true");
        assertThat(model).containsEntry("editOpen", true);

        String tag = openingTag(dialogOf(GymPages.planPage(model)));
        assertThat(tag)
                .contains("id=\"plan-edit\"")
                .containsPattern("\\sopen(?=[\\s>=])")
                .contains("data-sheet-autoopen")
                .contains("data-sheet-autoopen-drop=\"modifica\"");
    }

    @Test
    @DisplayName("senza ?modifica, o con un valore che non è true, il foglio nasce chiuso")
    void otherwiseTheSheetIsClosed() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        for (String modifica : new String[] {null, "false", "", "abc"}) {
            Map<String, Object> model = server.open(plan, modifica);
            String tag = openingTag(dialogOf(GymPages.planPage(model)));
            assertThat(tag).as("modifica=" + modifica)
                    .doesNotContainPattern("\\sopen(?=[\\s>=])")
                    .doesNotContain("data-sheet-autoopen");
        }
    }

    /**
     * <b>?modifica=true su una scheda di un'altra atleta non apre niente</b> (verifica del server,
     * D5): la stessa risposta di una scheda che non c'è, e nel modello né il foglio né la scheda.
     */
    @Test
    @DisplayName("?modifica=true su una scheda altrui torna alla libreria, senza foglio")
    void somebodyElsesScheduleDoesNotOpen() {
        GymPages.Server server = new GymPages.Server();
        UUID theirs = UUID.randomUUID();
        when(server.plans.find(GymPages.ATHLETE, theirs)).thenReturn(Optional.empty());
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(server.controller.open(theirs, "true", null, null, model)).isEqualTo("redirect:/plans");
        assertThat(model).doesNotContainKeys("editOpen", "plan", "typedSheet");
    }

    @Test
    @DisplayName("«Modifica scheda» è un collegamento, e la X del foglio anche")
    void theDoorAndTheXAreLinks() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        String page = GymPages.planPage(server.open(plan, null));

        Matcher door = Pattern.compile("<a[^>]*data-plan-edit-open[^>]*>").matcher(page);
        assertThat(door.find()).as("«Modifica scheda» è un <a>").isTrue();
        assertThat(door.group()).contains("href=\"/plans/" + plan.id() + "?modifica=true#plan-edit\"");
        assertThat(page).as("e non più un bottone che senza script non fa niente")
                .doesNotContainPattern("<button[^>]*data-plan-edit-open");

        String dialog = dialogOf(page);
        Matcher x = Pattern.compile("<a[^>]*data-plan-edit-close[^>]*>").matcher(dialog);
        assertThat(x.find()).as("la X è un <a>").isTrue();
        assertThat(x.group())
                .contains("href=\"/plans/" + plan.id() + "\"")
                .as("un gancio solo: con anche data-sheet-close lo chiuderebbero in due")
                .doesNotContain("data-sheet-close");
        assertThat(dialog).doesNotContainPattern("<button[^>]*data-plan-edit-close");
    }

    /**
     * <b>La risposta HTMX di un comando torna chiusa</b>, reso il nome di vista come lo rende il
     * server (critica del server, E10 e A18).
     */
    @Test
    @DisplayName("la risposta HTMX di un comando è il costruttore con il foglio chiuso")
    void theHtmxAnswerIsClosed() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        when(server.plans.find(GymPages.ATHLETE, plan.id())).thenReturn(Optional.of(plan));
        UUID exercise = plan.exercises().get(0).id();

        ExtendedModelMap model = new ExtendedModelMap();
        String view = server.controller.removeExercise(plan.id(), exercise, new PlanSaveForm(), "true", model,
                new RedirectAttributesModelMap(), new org.springframework.mock.web.MockHttpServletResponse());
        assertThat(view).isEqualTo(TrainingPlanController.BUILDER);
        assertThat(model.get("editOpen")).as("il foglio lo riapre riapri(), non il server")
                .isNotEqualTo(true);

        String answer = TemplatePages.view(view, new HashMap<>(model));
        String tag = openingTag(dialogOf(answer));
        assertThat(tag).doesNotContainPattern("\\sopen(?=[\\s>=])").doesNotContain("data-sheet-autoopen");
    }

    @Test
    @DisplayName("senza script un comando del foglio torna col foglio aperto, sull'esercizio")
    void aCommandWithoutAScriptKeepsTheSheetOpen() {
        GymPages.Server server = new GymPages.Server();
        UUID plan = UUID.randomUUID();
        UUID exercise = UUID.randomUUID();
        UUID set = UUID.randomUUID();

        // Una serie nasce: al tetto si torna al foglio, con la frase (ThePlanSheetComesBackAsTypedTest).
        when(server.plans.addSet(GymPages.ATHLETE, plan, exercise)).thenReturn(true);
        RedirectAttributesModelMap added = new RedirectAttributesModelMap();
        assertThat(server.controller.addSet(plan, exercise, new PlanSaveForm(), null,
                new ExtendedModelMap(), added, new org.springframework.mock.web.MockHttpServletResponse()))
                .isEqualTo("redirect:/plans/" + plan + "?modifica=true#exercise-" + exercise);
        assertThat(flash(added))
                .as("e l'esercizio arriva aperto: la serie nuova sta dentro alla sua piega")
                .containsEntry("openExerciseId", exercise);

        RedirectAttributesModelMap removed = new RedirectAttributesModelMap();
        assertThat(server.controller.removeSet(plan, exercise, set, new PlanSaveForm(), null,
                new ExtendedModelMap(), removed, new org.springframework.mock.web.MockHttpServletResponse()))
                .isEqualTo("redirect:/plans/" + plan + "?modifica=true#exercise-" + exercise);
        assertThat(flash(removed)).containsEntry("openExerciseId", exercise);

        assertThat(server.controller.removeExercise(plan, exercise, new PlanSaveForm(), null,
                new ExtendedModelMap(), new RedirectAttributesModelMap(), new org.springframework.mock.web.MockHttpServletResponse()))
                .as("l'esercizio non c'è più: si torna al foglio")
                .isEqualTo("redirect:/plans/" + plan + "?modifica=true#plan-edit");

        UUID born = UUID.randomUUID();
        when(server.plans.addExercise(GymPages.ATHLETE, plan)).thenReturn(Optional.of(born));
        RedirectAttributesModelMap bornFlash = new RedirectAttributesModelMap();
        assertThat(server.controller.addExercise(plan, new PlanSaveForm(), null,
                new ExtendedModelMap(), bornFlash, new org.springframework.mock.web.MockHttpServletResponse()))
                .isEqualTo("redirect:/plans/" + plan + "?modifica=true#exercise-" + born);
        assertThat(flash(bornFlash)).containsEntry("openExerciseId", born);
    }

    @Test
    @DisplayName("il salva torna alla scheda in lettura, con il foglio chiuso")
    void theSaveClosesTheSheet() {
        GymPages.Server server = new GymPages.Server();
        UUID plan = UUID.randomUUID();
        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();
        assertThat(server.controller.save(plan, new PlanSaveForm(), null, new ExtendedModelMap(), flash, new org.springframework.mock.web.MockHttpServletResponse()))
                .isEqualTo("redirect:/plans/" + plan);
        assertThat(flash(flash)).containsEntry("savedKey", "saved.plan");
    }

    /**
     * <b>La scheda piena si dice dentro al foglio</b> (critiche P 9, S E9). La frase stava solo in
     * cima al costruttore, fuori dal {@code <dialog>}: con il foglio modale riaperto dopo lo scambio
     * stava dietro allo sfondo. Senza script si torna al foglio ({@code #plan-edit}), con la frase in
     * cima al suo corpo; quella in cima alla pagina resta, portata in vista all'arrivo.
     */
    @Test
    @DisplayName("«la scheda è piena» si legge dentro al foglio, e senza script si torna lì")
    void aFullScheduleSaysSoInsideTheSheet() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        when(server.plans.addExercise(GymPages.ATHLETE, plan.id())).thenReturn(Optional.empty());
        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();
        assertThat(server.controller.addExercise(plan.id(), new PlanSaveForm(), null,
                new ExtendedModelMap(), flash, new org.springframework.mock.web.MockHttpServletResponse()))
                .isEqualTo("redirect:/plans/" + plan.id() + "?modifica=true#plan-edit");
        assertThat(flash(flash)).containsEntry("builderError", "plan.exercise.full");

        Map<String, Object> model = server.open(plan, "true");
        model.put("builderError", "plan.exercise.full");
        String page = GymPages.planPage(model);
        String sentence = "La scheda è piena";
        String body = TemplatePages.element(dialogOf(page), "plan-edit-body");
        assertThat(TemplatePages.element(body, "alert-error")).as("la frase dentro al foglio")
                .contains(sentence);
        String top = page.substring(0, page.indexOf("data-plan-edit-dialog"));
        assertThat(top).as("e in cima alla pagina, portata in vista")
                .containsPattern("<div[^>]*data-arrive-here[^>]*>\\s*" + sentence
                        + "|<div[^>]*alert-error[^>]*data-arrive-here");
    }

    /**
     * <b>E dentro al foglio anche nella risposta HTMX</b>, che è la strada per cui la frase è entrata
     * nel foglio: con lo script il foglio modale si riapre sopra la frase in cima (verifica delle
     * prove, V10b - legata a {@code editOpen}, cioè mai nella risposta HTMX, restava verde).
     */
    @Test
    @DisplayName("«la scheda è piena» si legge dentro al foglio anche nella risposta HTMX")
    void aFullScheduleSaysSoInsideTheSheetOfTheHtmxAnswer() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = GymPages.forzaA();
        when(server.plans.find(GymPages.ATHLETE, plan.id())).thenReturn(Optional.of(plan));
        when(server.plans.addExercise(GymPages.ATHLETE, plan.id())).thenReturn(Optional.empty());
        ExtendedModelMap model = new ExtendedModelMap();
        String view = server.controller.addExercise(plan.id(), new PlanSaveForm(), "true", model,
                new RedirectAttributesModelMap(), new org.springframework.mock.web.MockHttpServletResponse());
        assertThat(view).isEqualTo(TrainingPlanController.BUILDER);
        String body = TemplatePages.element(dialogOf(TemplatePages.view(view, new HashMap<>(model))),
                "plan-edit-body");
        assertThat(TemplatePages.element(body, "alert-error")).contains("La scheda è piena");
    }

    /**
     * <b>Un foglio aperto dal server si riapre dopo un comando, come quello aperto a mano</b>
     * (critica della pagina, E6). {@code riapri()} riapre il foglio dopo uno scambio HTMX solo se
     * trova il segno sul documento, e il segno lo metteva solo {@code apri()}: il foglio arrivato
     * aperto da {@code ?modifica} si chiudeva al primo «+ Aggiungi esercizio» - il difetto scritto in
     * testa al modulo, «premere Aggiungi esercizio sbatteva fuori dal foglio». Una lettura del
     * sorgente, perché il gesto è dello script: il resto lo misura il controllo nel browser.
     */
    @Test
    @DisplayName("lo script segna come aperto il foglio che il server manda aperto")
    void theScriptRemembersASheetTheServerOpened() throws IOException {
        assertThat(marksTheServerSheet(sheetModule(Files.readString(JS, StandardCharsets.UTF_8))))
                .isTrue();
    }

    /** La guardia prova anche se stessa: il modulo di prima, senza la riga, non passa. */
    @Test
    @DisplayName("la guardia non passa sul modulo di prima")
    void theGuardSeesTheOldModule() {
        String before = String.join("\n",
                "var RIAPRI = 'planEditWasOpen';",
                "function riapri() { var dialog = foglio(); if (dialog && document.body.dataset[RIAPRI] === '1') apri(dialog); }",
                "document.addEventListener('DOMContentLoaded', riapri);",
                "riapri();");
        assertThat(marksTheServerSheet(before)).isFalse();
        String after = before.replace("riapri();",
                "var marcato = foglio(); if (marcato && marcato.hasAttribute('data-sheet-autoopen')) document.body.dataset[RIAPRI] = '1';\nriapri();");
        assertThat(marksTheServerSheet(after)).isTrue();
    }

    private static boolean marksTheServerSheet(String module) {
        String code = module.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
        return Pattern.compile("hasAttribute\\('data-sheet-autoopen'\\)[^;]*\\)\\s*document\\.body\\.dataset\\[RIAPRI\\]\\s*=\\s*'1'")
                .matcher(code).find();
    }

    /** Il primo modulo di app.js, quello del foglio della scheda. */
    private static String sheetModule(String js) {
        int start = js.indexOf("var RIAPRI = 'planEditWasOpen';");
        int end = js.indexOf("})();", start);
        assertThat(start).as("il modulo del foglio della scheda").isPositive();
        return js.substring(start, end);
    }

    private static java.util.Map<String, Object> flash(RedirectAttributesModelMap redirect) {
        return new java.util.HashMap<>(redirect.getFlashAttributes());
    }
}
