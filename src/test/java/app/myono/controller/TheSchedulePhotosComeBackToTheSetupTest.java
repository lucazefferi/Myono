package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.GymBriefForm;
import app.myono.dto.PlanSaveForm;
import app.myono.dto.ScannedSchedule;
import app.myono.view.GymPages;
import app.myono.view.TemplatePages;

/**
 * Le foto di un giorno della scheda, dall'ingresso (31/10): passano dalla strada di «Nuova scheda» - la stessa lettura,
 * lo stesso editor (Luca: «utilizzando lo stesso identico editor») - e tornano al passo della scheda, sia rifiutate sia
 * dopo «Crea scheda». Il ritorno è un numero di giorni, e l'indirizzo lo scrive il server.
 */
class TheSchedulePhotosComeBackToTheSetupTest {

    private static final List<MultipartFile> PHOTOS = List.of(
            new MockMultipartFile("photo", "a.jpg", "image/jpeg", new byte[] {1}));

    @Test
    @DisplayName("una foto respinta dall'ingresso torna al passo della scheda, con la frase")
    void aRefusalGoesBackToTheStep() {
        GymPages.Server server = new GymPages.Server();
        when(server.photoLimit.blocks(GymPages.ATHLETE, PHOTOS)).thenReturn(true);
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        assertThat(server.controller.importPlan(PHOTOS, "welcome", 3, redirect, new MockHttpServletRequest(),
                new MockHttpServletResponse())).isEqualTo("redirect:/welcome/plan?giorni=3#giorni-scheda");
        assertThat(redirect.getFlashAttributes().get("scanError")).isEqualTo("photo.error.tooMany");

        RedirectAttributesModelMap outOfRange = new RedirectAttributesModelMap();
        assertThat(server.controller.importPlan(PHOTOS, "welcome", 40, outOfRange, new MockHttpServletRequest(),
                new MockHttpServletResponse())).as("un numero che il passo non chiede: nessun ritorno")
                .isEqualTo("redirect:/plans/new?strada=foto#foto");
    }

    @Test
    @DisplayName("una foto letta dall'ingresso apre l'editor di sempre, che porta il ritorno fino a «Crea scheda»")
    void theEditorCarriesTheWayBack() {
        GymPages.Server server = new GymPages.Server();
        when(server.intake.from(org.mockito.ArgumentMatchers.eq(PHOTOS), org.mockito.ArgumentMatchers.any())).thenReturn(new PhotoIntake.Taken(
                List.of(new app.myono.dto.UploadedImage("image/jpeg", new byte[] {1})), null));
        List<ScannedSchedule.ScannedExercise> read = List.of(new ScannedSchedule.ScannedExercise("Squat", List.of(), null));
        when(server.vision.read(eq(GymPages.ATHLETE), any())).thenReturn(ScannedSchedule.read(read));
        app.myono.dto.PlanDraftView draft = new app.myono.dto.PlanDraftView("", null, read);
        when(server.plans.scannedDraft(GymPages.ATHLETE, read)).thenReturn(Optional.of(draft));

        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        assertThat(server.controller.importPlan(PHOTOS, "welcome", 2, redirect, new MockHttpServletRequest(),
                new MockHttpServletResponse())).isEqualTo("redirect:/plans/new?sport=STRENGTH#plan-create-steps");
        Map<String, ?> flash = redirect.getFlashAttributes();
        assertThat(flash.get(TrainingPlanController.WELCOME_RETURN)).isEqualTo(2);

        String wizard = TemplatePages.element(GymPages.newPage(new GymPages.Server().gymStepWith(flash)),
                "data-plan-create-wizard");
        assertThat(wizard).contains("name=\"ritornoGiorni\" value=\"2\"");
        assertThat(TemplatePages.element(GymPages.newPage(new GymPages.Server().newPlan(null)), "data-plan-create-wizard"))
                .as("dalla pagina delle schede nessun ritorno").doesNotContain("ritornoGiorni");
    }

    @Test
    @DisplayName("«Crea scheda» dall'ingresso torna al passo della scheda; da «Nuova scheda» alla scheda")
    void createGoesBackToTheStep() {
        GymPages.Server server = new GymPages.Server();
        UUID created = UUID.randomUUID();
        when(server.plans.createStarted(eq(GymPages.ATHLETE), any())).thenReturn(Optional.of(created));

        assertThat(server.controller.createStarted(new PlanSaveForm(), new GymBriefForm(), 2,
                new RedirectAttributesModelMap(), new org.springframework.mock.web.MockHttpSession())).isEqualTo("redirect:/welcome/plan?giorni=2#giorni-scheda");
        assertThat(server.controller.createStarted(new PlanSaveForm(), new GymBriefForm(), null,
                new RedirectAttributesModelMap(), new org.springframework.mock.web.MockHttpSession())).isEqualTo("redirect:/plans/" + created);
        assertThat(server.controller.createStarted(new PlanSaveForm(), new GymBriefForm(), 99,
                new RedirectAttributesModelMap(), new org.springframework.mock.web.MockHttpSession())).isEqualTo("redirect:/plans/" + created);
    }
}
