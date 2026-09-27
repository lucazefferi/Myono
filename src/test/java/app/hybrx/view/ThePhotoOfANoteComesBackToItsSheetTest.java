package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.controller.PhotoIntake;
import app.hybrx.dto.PhotoReading;

/**
 * La foto di una nota torna nel suo foglio, con la didascalia (taglio 7, 26/09).
 *
 * <p><b>Prima</b> (DECISIONI 2026-09-26 (12), D8 ed E11): {@code POST /memory/photo} con {@code HX-Request} e
 * un file rifiutato rispondeva 302 verso {@code /memory}, e htmx metteva la pagina intera dentro
 * all'elenco; e «Leggi la foto» stava in un modulo suo, così senza script la didascalia scritta nella
 * casella si perdeva. La correzione dei difetti dava a htmx il frammento con la frase
 * ({@code NoRedirectForAPhotoRefusedToHtmxTest}).
 *
 * <p><b>Ora</b> (il ridisegno, mock 24): la nota si scrive nel foglio «Aggiungi una nota», e la foto è un
 * bottone del suo modulo, che si manda senza htmx - con e senza script la stessa strada, un redirect al
 * foglio aperto: con la frase e la didascalia su un rifiuto, con la proposta nella casella e quello che
 * il coach ha visto dopo una lettura. Nessun template chiama più con htmx le tre strade che scrivono; la
 * prova sulla forma del modulo resta, sulla pagina resa. E una pagina aperta prima del rilascio, che le chiama
 * ancora con htmx, riceve {@code HX-Redirect} e non un 302 ({@link AnOldNotesPageGetsNoWholePageTest}).
 */
class ThePhotoOfANoteComesBackToItsSheetTest {

    @Test
    @DisplayName("un file che non è una foto: il foglio di nuovo aperto, con la frase e la didascalia")
    void aRefusedFileComesBackToTheSheet() {
        CoachPages.Memory page = new CoachPages.Memory();
        when(page.intake.from(any())).thenReturn(new PhotoIntake.Taken(List.of(), "photo.error.notAnImage"));

        BodyPages.Answer refused = page.photo(false, "la scheda del fisioterapista");

        assertThat(refused.redirect()).isEqualTo("/memory?aggiungi=true#nota-nuova");
        assertThat(refused.flash()).containsEntry("memoryError", "photo.error.notAnImage")
                .containsEntry("memoryDraft", "la scheda del fisioterapista");
        verify(page.photos, never()).read(any(), any(), any());

        String main = CoachPages.render(page.get(refused.flash(), "aggiungi", "true"));
        String sheet = TemplatePages.element(main, "id=\"nota-nuova\"");
        assertThat(sheet.substring(0, sheet.indexOf('>'))).contains("open=\"open\"");
        assertThat(TemplatePages.element(sheet, "id=\"memory-content\"")).contains("la scheda del fisioterapista");
        assertThat(TemplatePages.element(sheet, "id=\"memory-errore\""))
                .contains("data-arrive-here").contains("Questo non è un formato");
    }

    @Test
    @DisplayName("il tetto delle foto: il foglio, e il file non si legge")
    void theCapComesBackToTheSheet() {
        CoachPages.Memory page = new CoachPages.Memory();
        when(page.photoLimit.blocks(any(), any())).thenReturn(true);

        BodyPages.Answer refused = page.photo(false, null);

        assertThat(refused.redirect()).isEqualTo("/memory?aggiungi=true#nota-nuova");
        assertThat(refused.flash()).containsEntry("memoryError", "photo.error.tooMany");
        verify(page.intake, never()).from(any());
    }

    @Test
    @DisplayName("una foto letta: il foglio aperto, la proposta nella casella e quello che il coach ha visto")
    void aReadingComesBackToTheSheet() {
        CoachPages.Memory page = new CoachPages.Memory();
        when(page.photos.read(any(), any(), any()))
                .thenReturn(PhotoReading.read("Una scheda di fisioterapia.", "Fa fisioterapia per il ginocchio destro."));

        BodyPages.Answer read = page.photo(false, "la scheda");

        assertThat(read.redirect()).isEqualTo("/memory?aggiungi=true#nota-nuova");
        String main = CoachPages.render(page.get(read.flash(), "aggiungi", "true"));
        String sheet = TemplatePages.element(main, "id=\"nota-nuova\"");
        assertThat(TemplatePages.element(sheet, "id=\"memory-content\"")).contains("Fa fisioterapia per il ginocchio destro.");
        assertThat(sheet).contains("Una scheda di fisioterapia.");
    }

    /**
     * La didascalia arriva al modello lunga quanto la casella, non di più (verifica del server, D5, 27/09): il
     * modulo è multipart, il tetto dei 256 KB di un modulo non vale, e una didascalia da 400 KB mandata a mano
     * andava intera nel prompt. Indietro, nel foglio, torna com'era scritta (tagliata un carattere oltre il
     * campo, S-201).
     */
    @Test
    @DisplayName("la didascalia arriva al modello tagliata alla lunghezza di una nota")
    void theCaptionIsCutBeforeTheModel() {
        CoachPages.Memory page = new CoachPages.Memory();
        String huge = "la scheda del fisioterapista ".repeat(20_000);

        page.photo(false, huge);

        org.mockito.ArgumentCaptor<String> caption = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(page.photos).read(any(), caption.capture(), any());
        assertThat(caption.getValue()).hasSize(app.hybrx.dto.TextLimits.MEMORY_NOTE)
                .isEqualTo(huge.substring(0, app.hybrx.dto.TextLimits.MEMORY_NOTE));
    }

    @Test
    @DisplayName("«Leggi la foto» è un bottone del modulo della nota, senza htmx")
    void thePhotoIsAButtonOfTheNoteForm() {
        String main = CoachPages.render(new CoachPages.Memory().get(Map.of(), "aggiungi", "true"));
        String form = TemplatePages.whole(main, main.lastIndexOf("<form", main.indexOf("id=\"memory-content\"")));

        assertThat(form).as("la foto nello stesso modulo della casella")
                .contains("name=\"photo\"")
                .contains("formaction=\"/memory/photo\"")
                .contains("formenctype=\"multipart/form-data\"")
                .contains("formnovalidate");
    }

    /** Le tre strade che scrivono una nota, chiamate con htmx: una nuova, la correzione, la foto. */
    private static final List<java.util.regex.Pattern> NOTE_WRITES_WITH_HTMX = List.of(
            java.util.regex.Pattern.compile("hx-post=\"@\\{/memory\\}\""),
            java.util.regex.Pattern.compile("hx-post=\"@\\{/memory/photo\\}\""),
            java.util.regex.Pattern.compile("hx-post=\"@\\{'/memory/' \\+ \\$\\{[^}]+\\}\\}\""));

    @Test
    @DisplayName("nessun template scrive una nota con htmx: le tre strade rispondono con un redirect")
    void noTemplatePostsANoteWithHtmx() throws IOException {
        try (Stream<Path> templates = Files.walk(Path.of("src/main/resources/templates"))) {
            for (Path template : templates.filter(path -> path.toString().endsWith(".html")).toList()) {
                String html = Files.readString(template, StandardCharsets.UTF_8);
                for (java.util.regex.Pattern write : NOTE_WRITES_WITH_HTMX) {
                    assertThat(write.matcher(html).find()).as("%s: %s", template, write).isFalse();
                }
            }
        }
    }

    @Test
    @DisplayName("la guardia vede le tre forme di prima, e lascia passare la X")
    void theGuardSeesEverySpelling() {
        List<String> before = List.of("th:hx-post=\"@{/memory}\"", "th:hx-post=\"@{/memory/photo}\"",
                "th:hx-post=\"@{'/memory/' + ${entry.id()}}\"");
        for (int i = 0; i < before.size(); i++) {
            assertThat(NOTE_WRITES_WITH_HTMX.get(i).matcher(before.get(i)).find()).as(before.get(i)).isTrue();
        }
        String theX = "th:hx-post=\"@{'/memory/' + ${entry.id()} + '/delete'}\"";
        assertThat(NOTE_WRITES_WITH_HTMX.stream().anyMatch(write -> write.matcher(theX).find())).isFalse();
    }
}
