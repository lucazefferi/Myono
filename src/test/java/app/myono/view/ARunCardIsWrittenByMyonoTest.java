package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import org.springframework.web.servlet.support.SessionFlashMapManager;

import app.myono.controller.RunCardController;
import app.myono.security.CurrentUser;
import app.myono.dto.RunBrief;
import app.myono.dto.RunDraft;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock.Kind;
import app.myono.security.CurrentUserProvider;
import app.myono.service.RunDesigner;
import app.myono.service.RunProposals;

/**
 * «Me la scrive Myono» for running and trail (12/12, Luca: «Le schede devono potersi fare anche di corsa e trail running, da
 * Myono scritte o upload»; «B le crea il modello»): the choice, its panel - the session, the kilometres or the time, the
 * athlete's zone 2 - the waiting screen, and the written card in the «Scheda» step.
 */
class ARunCardIsWrittenByMyonoTest {

    private static RunDesigner designer() {
        RunDesigner designer = mock(RunDesigner.class);
        when(designer.isAvailable()).thenReturn(true);
        when(designer.zonesOf(any())).thenReturn(RunDesigner.Zones.of(300, 190));
        return designer;
    }

    private static String page(String sport, Map<String, Object> flash) {
        GymPages.Server server = new GymPages.Server();
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<RunDesigner> provider =
                mock(org.springframework.beans.factory.ObjectProvider.class);
        RunDesigner designer = designer();
        when(provider.getIfAvailable()).thenReturn(designer);
        server.controller.setRunDesigner(provider);
        Map<String, Object> model = new HashMap<>(flash);
        assertThat(server.newPlan(sport, model)).isEqualTo("plan/new");
        return TemplatePages.main("plan/new", model);
    }

    @Test
    @DisplayName("corsa: la carta si sceglie, e i passi chiedono la seduta, i km o il tempo, e cosa aggiungere, uno per volta")
    void theRunSteps() {
        String run = page("RUNNING", Map.of());
        String form = TemplatePages.element(run, "class=\"plan-create-wizard\"");
        assertThat(form).contains("value=\"write\"").as("la carta non è più «A breve»").doesNotContain("A breve")
                .as("tre passi della strada di Myono, contati solo su quella strada (12/12, «a step»)")
                .containsPattern("(data-plan-create-step=\"w\" data-plan-create-only=\"write\"[^>]*>(?s).*){3}")
                .as("il passo «Scheda» non c'è sulla strada di Myono").contains("data-plan-create-not=\"write\"")
                .contains("Che seduta?").contains("La zona 2 la calcola Myono dal tuo battito.")
                .contains("value=\"ZONE2\" checked").contains("value=\"INTERVALS\"")
                .contains("Quanto?").contains("name=\"runMeasure\" value=\"km\" data-run-measure checked")
                .contains("<select name=\"km\" data-run-length-pick data-run-length-first=\"10\">")
                .contains("<select name=\"minutes\" data-run-length-pick data-run-length-first=\"45\">")
                .containsPattern("value=\"10\"\\s+selected").contains(">45 min<")
                .contains("name=\"wishes\"").contains(">Scrivimela<")
                .as("ogni comando che usa il modello ha le stelline (12/12): «Myono sceglie» e «Scrivimela»")
                .containsPattern("value=\"ANY\">\\s*<span class=\"ai-mark\"")
                .containsPattern("hx-target=\"#run-write-slot\"[^>]*><span class=\"ai-mark\"");
        String wishes = TemplatePages.element(run, "id=\"scrivi\"");
        assertThat(wishes).contains("formaction=\"/plans/new/run\"").contains("hx-post=\"/plans/new/run\"")
                .contains("formnovalidate");
        assertThat(run).as("il posto dell'attesa, fuori dai moduli").contains("<div id=\"run-write-slot\"></div>");

        String trail = TemplatePages.element(page("TRAIL", Map.of()), "class=\"plan-create-wizard\"");
        assertThat(trail).contains("value=\"HILLS\"").as("niente ripetute in pista nel trail").doesNotContain("value=\"INTERVALS\"");

        Map<String, Object> noModel = new HashMap<>();
        new GymPages.Server().newPlan("RUNNING", noModel);
        assertThat(TemplatePages.main("plan/new", noModel)).as("senza il modello resta «A breve»")
                .contains("A breve").doesNotContain("id=\"scrivi\"");
    }

    @Test
    @DisplayName("la scheda scritta riapre il passo «Scheda» con i blocchi; un rifiuto torna sull'ultimo passo, con la frase")
    void theCardComesBack() {
        RunDraft draft = RunDraft.of("Zona 2 · 8 km", List.of(new RunDraft.Block(Kind.WORK, 1, null, 3000,
                "Z2 · 114–133 bpm", null, null)));
        String written = page("RUNNING", Map.of("blocksTyped", draft.toForm(SportType.RUNNING), "runWritten", true));
        assertThat(TemplatePages.element(written, "class=\"plan-create-wizard\"")).contains("data-plan-create-start=\"2\"")
                .contains("Scritta da Myono").contains("value=\"Zona 2 · 8 km\"").contains("Z2 · 114–133 bpm");

        String refused = page("RUNNING", Map.of("runError", "run.write.error.length", "runMinutesSaid", 45));
        assertThat(TemplatePages.element(refused, "class=\"plan-create-wizard\"")).contains("value=\"write\" data-plan-create-how checked")
                .as("il passo della riga libera, il quarto").contains("data-plan-create-start=\"4\"")
                .as("i minuti detti tornano scelti, e il segmento con loro")
                .contains("name=\"runMeasure\" value=\"minutes\" data-run-measure checked").containsPattern("value=\"45\"\\s+selected");
        assertThat(TemplatePages.element(refused, "id=\"scrivi\"")).contains("Scegli i km o il tempo, uno dei due.");
    }

    private static MockHttpServletRequest htmx(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.addHeader("HX-Request", "true");
        request.setAttribute(DispatcherServlet.FLASH_MAP_MANAGER_ATTRIBUTE, new SessionFlashMapManager());
        request.setAttribute(DispatcherServlet.OUTPUT_FLASH_MAP_ATTRIBUTE, new FlashMap());
        return request;
    }

    @Test
    @DisplayName("il controller: un brief sbagliato non chiama il modello; giusto, l'attesa; finito, la pagina con la scheda")
    void theController() {
        RunDesigner designer = designer();
        java.util.List<Runnable> queued = new java.util.ArrayList<>();
        Executor later = queued::add;
        RunProposals proposals = new RunProposals(later);
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(GymPages.ATHLETE, "a@b.c", "A", Role.USER));
        RunCardController controller = new RunCardController(designer, proposals, current);

        MockHttpServletResponse both = new MockHttpServletResponse();
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        assertThat(controller.write("RUNNING", "ZONE2", "45", "10", null, "true", new ExtendedModelMap(), redirect,
                htmx("POST", "/plans/new/run"), both)).isNull();
        assertThat(both.getHeader("HX-Redirect")).isEqualTo("/plans/new?sport=RUNNING&strada=scrivi#scrivi");
        assertThat((Map<String, Object>) redirect.getFlashAttributes()).containsEntry("runError", "run.write.error.length");
        verify(designer, never()).design(any(), any());

        RunDraft draft = RunDraft.of("Zona 2 · 10 km", List.of(new RunDraft.Block(Kind.WORK, 1, null, 3600,
                "Z2 · 114–133 bpm", null, null)));
        when(designer.design(eq(GymPages.ATHLETE), any(RunBrief.class))).thenReturn(draft);
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(controller.write("RUNNING", "ZONE2", null, "10", "", "true", model, new RedirectAttributesModelMap(),
                htmx("POST", "/plans/new/run"), new MockHttpServletResponse())).isEqualTo("fragments/run-write :: pending");
        assertThat(model).containsEntry("runWait", true).containsKey("draftProgress");
        assertThat(TemplatePages.view("fragments/run-write :: pending", model)).contains("class=\"proposal-wait\"")
                .contains("hx-get=\"/plans/new/run/ready?sport=RUNNING\"").contains("Myono sta lavorando");

        ExtendedModelMap waiting = new ExtendedModelMap();
        assertThat(controller.ready("RUNNING", waiting, new RedirectAttributesModelMap(), htmx("GET", "/plans/new/run/ready"),
                new MockHttpServletResponse())).isEqualTo("fragments/run-write :: polled");
        assertThat(TemplatePages.view("fragments/run-write :: polled", waiting)).contains("Leggo il tuo profilo")
                .contains("hx-swap-oob=\"true\"");
        Map<String, Object> writing = new HashMap<>(Map.of("draftProgress",
                new app.myono.service.GymProgress.Shown(app.myono.service.GymProgress.Step.WRITE, 40, 0, 1)));
        assertThat(TemplatePages.view("fragments/proposal-wait :: progress(oob=true)", writing)).contains("Scrivo gli esercizi");
        writing.put("runWait", true);
        assertThat(TemplatePages.view("fragments/proposal-wait :: progress(oob=true)", writing))
                .as("la corsa scrive blocchi, non esercizi").contains("Scrivo i blocchi");

        queued.forEach(Runnable::run);
        RedirectAttributesModelMap done = new RedirectAttributesModelMap();
        MockHttpServletResponse doneResponse = new MockHttpServletResponse();
        assertThat(controller.ready("RUNNING", new ExtendedModelMap(), done, htmx("GET", "/plans/new/run/ready"),
                doneResponse)).isNull();
        assertThat(doneResponse.getHeader("HX-Redirect")).isEqualTo("/plans/new?sport=RUNNING&scritta=1#blocchi");
        assertThat((Map<String, Object>) done.getFlashAttributes()).containsEntry("runWritten", true).containsKey("blocksTyped");

        RedirectAttributesModelMap lost = new RedirectAttributesModelMap();
        controller.ready("RUNNING", new ExtendedModelMap(), lost, htmx("GET", "/plans/new/run/ready"),
                new MockHttpServletResponse());
        assertThat((Map<String, Object>) lost.getFlashAttributes()).as("presa una volta sola").containsEntry("runError", "plan.write.error.lost");
    }
}
