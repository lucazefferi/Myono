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
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import org.springframework.web.servlet.support.SessionFlashMapManager;

import app.myono.controller.SportCardController;
import app.myono.dto.SportCardBrief;
import app.myono.dto.SportCardDraft;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock.Kind;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.SportCardDesigner;
import app.myono.service.SportCardProposals;

/**
 * «Altro» in «Crea nuova scheda» (12/12, Luca: «deve esserci anche tessera "altro" per permettere a utente di inserire la
 * disciplina a mano, e modello deve capire che disciplina e creare delle schede opportune»): the tile, the step that asks the
 * sport, Myono's questions one per step, the waiting screen, and the card written in words in the «Scheda» step.
 */
class ACardOfAnotherSportTest {

    private static SportCardDesigner designer() {
        SportCardDesigner designer = mock(SportCardDesigner.class);
        when(designer.isAvailable()).thenReturn(true);
        return designer;
    }

    @SuppressWarnings("unchecked")
    private static GymPages.Server server(SportCardDesigner designer) {
        GymPages.Server server = new GymPages.Server();
        ObjectProvider<SportCardDesigner> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(designer);
        server.controller.setSportCardDesigner(provider);
        return server;
    }

    private static String other(String nome, Map<String, Object> flash) {
        ExtendedModelMap model = new ExtendedModelMap();
        model.addAllAttributes(flash);
        String view = server(designer()).controller.newOtherPlan(null, nome, model);
        return "plan/new".equals(view) ? TemplatePages.main(view, new HashMap<>(model)) : view;
    }

    @Test
    @DisplayName("la tessera «Altro» chiude le discipline, e la pagina dopo chiede che disciplina è, con le scelte rapide")
    void theTileAndTheName() {
        ExtendedModelMap tiles = new ExtendedModelMap();
        assertThat(new GymPages.Server().controller.createAnySport(tiles)).isEqualTo("training/plan-create");
        String page = TemplatePages.main("training/plan-create", new HashMap<>(tiles));
        assertThat(page).contains("href=\"/plans/new?sport=OTHER\"").contains(">Altro<");

        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(server(designer()).controller.newOtherPlan(null, null, model)).isEqualTo("plan/other-sport");
        String name = TemplatePages.main("plan/other-sport", new HashMap<>(model));
        assertThat(name).contains("Che disciplina è?").contains("name=\"nome\"").contains("maxlength=\"40\"")
                .contains("href=\"/plans/new?sport=OTHER&amp;nome=MMA\"").contains(">Nuoto<").contains(">Boxe<")
                .contains("Passo 1 di 6");
    }

    @Test
    @DisplayName("un nome che è un nostro sport apre la sua creazione: «corsa a ostacoli» è l'OCR")
    void aNameOfOursOpensItsSport() {
        assertThat(other("Corsa a ostacoli", Map.of())).isEqualTo("redirect:/plans/new?sport=OCR");
        assertThat(other("calisthenics", Map.of())).isEqualTo("redirect:/plans/new?sport=STRENGTH&luogo=calisthenics");
    }

    @Test
    @DisplayName("le domande di Myono una per passo: quanto dura, cosa alleni, il livello, e la riga con «Scrivila»")
    void theQuestions() {
        String page = other("MMA", Map.of());
        String form = TemplatePages.element(page, "class=\"plan-create-wizard\"");
        assertThat(form).contains("name=\"sportName\" value=\"MMA\"").contains("La scrivo io")
                .as("niente foto per «Altro»: la lettura non sa i blocchi in parole").doesNotContain("value=\"photo\"")
                .contains("name=\"sportMinutes\"").contains("min=\"30\"").contains("max=\"120\"").contains("step=\"15\"")
                .contains("name=\"focus\" value=\"ANY\"").contains("name=\"focus\" value=\"TECHNIQUE\"")
                .contains("name=\"level\" value=\"BEGINNER\"").contains("Il tuo livello")
                .containsPattern("(data-plan-create-step=\"w\" data-plan-create-only=\"write\"[^>]*>(?s).*){4}");
        assertThat(TemplatePages.element(page, "id=\"scrivi\"")).contains("hx-post=\"/plans/new/other\"")
                .contains("hx-target=\"#sport-write-slot\"").contains(">Scrivila<").contains("ai-mark");
        assertThat(page).contains("<div id=\"sport-write-slot\"></div>");

        String noModel;
        ExtendedModelMap model = new ExtendedModelMap();
        new GymPages.Server().controller.newOtherPlan(null, "MMA", model);
        noModel = TemplatePages.main("plan/new", new HashMap<>(model));
        assertThat(noModel).as("senza il modello resta la scheda scritta a mano").doesNotContain("id=\"scrivi\"")
                .contains("name=\"sportName\" value=\"MMA\"");
    }

    @Test
    @DisplayName("la scheda scritta riapre il passo «Scheda» con i blocchi in parole, «Rifalla» e «Salva la scheda»")
    void theWrittenCard() {
        SportCardDraft draft = SportCardDraft.of("MMA", "MMA · 60′", "Tecnica e fiato, al tuo livello.", List.of(
                new SportCardDraft.Block(Kind.WARMUP, "Mobilità e corda", "Corda leggera.", 1, null, 600, null),
                new SportCardDraft.Block(Kind.WORK, "Shadow boxing", "Jab, diretto, gancio.", 5, null, 180, 60)));
        String page = other(null, Map.of("blocksTyped", draft.toForm(), "sportCardWritten", true,
                "sportCardWhy", draft.why(), "sportMinutesChosen", 60));
        String form = TemplatePages.element(page, "class=\"plan-create-wizard\"");
        assertThat(page).as("l'occhiello").contains("MMA · proposta di Myono");
        assertThat(form).contains("data-plan-create-start=\"2\"")
                .contains("value=\"MMA · 60′\"").contains("Tecnica e fiato, al tuo livello.")
                .contains("value=\"Shadow boxing\"").contains(">Jab, diretto, gancio.</textarea>")
                .contains(">Rifalla<").contains(">Salva la scheda<");

        String refused = other("MMA", Map.of("sportCardError", "plan.write.error.notUsable", "sportWishes", "Niente salti"));
        assertThat(TemplatePages.element(refused, "class=\"plan-create-wizard\"")).contains("data-plan-create-start=\"5\"")
                .contains("value=\"write\" data-plan-create-how checked");
        assertThat(TemplatePages.element(refused, "id=\"scrivi\"")).contains("alert-error").contains(">Niente salti<");
    }

    @Test
    @DisplayName("la scheda salvata di un altro sport tiene il nome della disciplina e i blocchi in parole, da modificare")
    void theSavedCard() {
        app.myono.dto.PlanBlockView told = app.myono.dto.UniformBlocks.view(java.util.UUID.randomUUID(), Kind.WORK, 5, null,
                180, null, 60, null);
        told = new app.myono.dto.PlanBlockView(told.id(), told.kind(), told.mode(), null, told.sets(), null, null, null,
                null, "Shadow boxing", "Jab, diretto, gancio.");
        app.myono.dto.TrainingPlanView mma = new app.myono.dto.TrainingPlanView(java.util.UUID.randomUUID(), "MMA · 60′",
                null, List.of(), 0, SportType.OTHER, List.of(told), true, false, null, "MMA");
        String page = TemplatePages.main("plan/blocks", new GymPages.Server().openBlocks(mma, Map.of()));
        assertThat(page).contains("data-sport=\"OTHER\"").contains("value=\"Shadow boxing\"")
                .contains(">Jab, diretto, gancio.</textarea>").contains("MMA");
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
        SportCardDesigner designer = designer();
        java.util.List<Runnable> queued = new java.util.ArrayList<>();
        Executor later = queued::add;
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(GymPages.ATHLETE, "a@b.c", "A", Role.USER));
        SportCardController controller = new SportCardController(designer, new SportCardProposals(later), current);

        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        MockHttpServletResponse wrong = new MockHttpServletResponse();
        assertThat(controller.write("MMA", "50", null, null, null, "true", new ExtendedModelMap(), redirect,
                htmx("POST", "/plans/new/other"), wrong)).isNull();
        assertThat(wrong.getHeader("HX-Redirect")).isEqualTo("/plans/new?sport=OTHER&nome=MMA&strada=scrivi#scrivi");
        assertThat((Map<String, Object>) redirect.getFlashAttributes()).containsEntry("sportCardError", "sportCard.error.brief");
        verify(designer, never()).design(any(), any());

        SportCardDraft draft = SportCardDraft.of("MMA", "MMA · 60′", "Perché.", List.of(
                new SportCardDraft.Block(Kind.WORK, "Sacco", "Colpi.", 1, null, 3600, null)));
        when(designer.design(eq(GymPages.ATHLETE), any(SportCardBrief.class))).thenReturn(draft);
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(controller.write("MMA", "60", "ANY", "INTERMEDIATE", "", "true", model,
                new RedirectAttributesModelMap(), htmx("POST", "/plans/new/other"), new MockHttpServletResponse()))
                .isEqualTo("fragments/sport-card-write :: pending");
        assertThat(TemplatePages.view("fragments/sport-card-write :: pending", model)).contains("class=\"proposal-wait\"")
                .contains("hx-get=\"/plans/new/other/ready?nome=MMA\"").contains("Myono sta lavorando");

        ExtendedModelMap waiting = new ExtendedModelMap();
        assertThat(controller.ready("MMA", waiting, new RedirectAttributesModelMap(), htmx("GET", "/plans/new/other/ready"),
                new MockHttpServletResponse())).isEqualTo("fragments/sport-card-write :: polled");

        queued.forEach(Runnable::run);
        RedirectAttributesModelMap done = new RedirectAttributesModelMap();
        MockHttpServletResponse doneResponse = new MockHttpServletResponse();
        assertThat(controller.ready("MMA", new ExtendedModelMap(), done, htmx("GET", "/plans/new/other/ready"),
                doneResponse)).isNull();
        assertThat(doneResponse.getHeader("HX-Redirect")).isEqualTo("/plans/new?sport=OTHER&nome=MMA&scritta=1#blocchi");
        assertThat((Map<String, Object>) done.getFlashAttributes()).containsEntry("sportCardWritten", true)
                .containsEntry("sportCardWhy", "Perché.").containsKey("blocksTyped");

        when(designer.design(eq(GymPages.ATHLETE), any(SportCardBrief.class)))
                .thenReturn(SportCardDraft.oursIs("Skyrunning", SportType.TRAIL));
        MockHttpServletResponse ours = new MockHttpServletResponse();
        controller.write("Skyrunning", "60", null, null, null, null, new ExtendedModelMap(),
                new RedirectAttributesModelMap(), htmx("POST", "/plans/new/other"), ours);
        assertThat(ours.getHeader("HX-Redirect")).as("il modello ha letto un nostro sport").isEqualTo("/plans/new?sport=TRAIL");
    }
}
