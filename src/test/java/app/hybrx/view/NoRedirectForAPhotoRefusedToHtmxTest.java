package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.controller.PhotoIntake;

/**
 * La foto delle note rifiutata risponde a htmx con il frammento, mai con un redirect; e senza script la
 * lettura porta con sé quello che era scritto (taglio 7, D8 e critica della pagina E11, 26/09).
 *
 * <p><b>Prima.</b> {@code POST /memory/photo} con {@code HX-Request} e un file di testo, rifiutato da
 * {@code PhotoIntake} prima di leggerlo: <b>302 verso {@code /memory}</b>. htmx lo segue e mette la pagina
 * intera dentro a {@code #memory-list} - la trappola già pagata, «Una richiesta HTMX non riceve mai un
 * {@code redirect:}». Stesso per il tetto delle foto. E senza script «Leggi la foto» stava in un modulo suo:
 * la casella con la didascalia era nell'altro, e il browser non la mandava ({@code hx-include} è di htmx).
 *
 * <p><b>Ora.</b> I due rifiuti rispondono come il resto dell'handler: il frammento con la frase e il testo
 * per htmx, il redirect con il flash senza. E la foto è un bottone dello stesso modulo della casella
 * ({@code formaction}, {@code formenctype}, {@code formnovalidate}: la casella è {@code required}, e la
 * lettura da sola non la chiede).
 */
class NoRedirectForAPhotoRefusedToHtmxTest {

    @Test
    @DisplayName("un file che non è una foto, a htmx: 200 con il frammento, la frase e la didascalia, nessun Location")
    void aRefusedFileAnswersTheFragment() {
        CoachPages.Memory page = new CoachPages.Memory();
        when(page.intake.from(any())).thenReturn(new PhotoIntake.Taken(List.of(), "photo.error.notAnImage"));

        BodyPages.Answer refused = page.photo(true, "la scheda del fisioterapista");

        assertThat(refused.status()).isEqualTo(200);
        assertThat(refused.redirect()).isNull();
        assertThat(refused.view()).isEqualTo("fragments/memory-list :: memoryList");
        String list = CoachPages.render(refused);
        assertThat(TemplatePages.element(list, "id=\"memory-content\"")).contains("la scheda del fisioterapista");
        verify(page.photos, never()).read(any(), any(), any());
    }

    @Test
    @DisplayName("il tetto delle foto, a htmx: lo stesso frammento, e il file non si legge")
    void theCapAnswersTheFragmentToo() {
        CoachPages.Memory page = new CoachPages.Memory();
        when(page.photoLimit.blocks(any(), any())).thenReturn(true);

        BodyPages.Answer refused = page.photo(true, null);

        assertThat(refused.redirect()).isNull();
        assertThat(refused.view()).isEqualTo("fragments/memory-list :: memoryList");
        assertThat(refused.model().get("memoryError")).isEqualTo("photo.error.tooMany");
        verify(page.intake, never()).from(any());
    }

    @Test
    @DisplayName("senza script il rifiuto resta un redirect con il flash, e la didascalia torna")
    void withoutAScriptItIsARedirect() {
        CoachPages.Memory page = new CoachPages.Memory();
        when(page.intake.from(any())).thenReturn(new PhotoIntake.Taken(List.of(), "photo.error.notAnImage"));

        BodyPages.Answer refused = page.photo(false, "la scheda del fisioterapista");

        assertThat(refused.redirect()).startsWith("/memory");
        assertThat(refused.flash()).containsEntry("memoryError", "photo.error.notAnImage")
                .containsEntry("memoryDraft", "la scheda del fisioterapista");
    }

    @Test
    @DisplayName("«Leggi la foto» è un bottone del modulo della casella: senza script la didascalia parte con la foto")
    void thePhotoIsAButtonOfTheNoteForm() {
        String main = CoachPages.render(new CoachPages.Memory().get(java.util.Map.of()));
        String form = TemplatePages.element(main, "id=\"memory-content\"");
        form = TemplatePages.whole(main, main.lastIndexOf("<form", main.indexOf("id=\"memory-content\"")));

        assertThat(form).as("la foto nello stesso modulo della casella")
                .contains("name=\"photo\"")
                .contains("formaction=\"/memory/photo\"")
                .contains("formenctype=\"multipart/form-data\"")
                .contains("formnovalidate");
        assertThat(main).as("niente più un secondo modulo per la foto")
                .doesNotContain("hx-include=\"#memory-content\"");
    }
}
