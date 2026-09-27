package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.controller.PhotoIntake;
import app.hybrx.dto.PhotoReading;

/**
 * <b>Una {@code /memory} aperta prima del rilascio non riceve la pagina intera dentro all'elenco</b> (verifica
 * delle prove del taglio 7, «guardia rovesciata», e delle regole, M7, 27/09).
 *
 * <p><b>Prima.</b> Dal ridisegno le tre strade che scrivono - una nota, una correzione, la lettura di una foto -
 * rispondono con un redirect, con e senza script, e nessun template le chiama più con htmx. Ma una scheda aperta
 * prima del rilascio ha ancora il modulo vecchio ({@code hx-post}, {@code hx-target="#memory-list"}): htmx segue
 * il 302, e la pagina intera finiva dentro all'elenco - lo stesso sintomo che la (12) aveva chiuso come D8. La
 * prova che guardava questo ({@code NoRedirectForAPhotoRefusedToHtmxTest}) era stata tolta, e al suo posto due
 * prove <b>chiedevano</b> il 302 anche con {@code HX-Request}: contro la regola di
 * {@code src/main/resources/templates/CLAUDE.md}, «una richiesta HTMX non riceve mai un {@code redirect:}».
 *
 * <p><b>Ora.</b> A htmx la stessa destinazione con {@code HX-Redirect} e un 204, e il flash con lei: htmx
 * naviga, la pagina arriva intera, con il foglio aperto, la frase e le parole scritte. Senza htmx il redirect di
 * sempre.
 */
class AnOldNotesPageGetsNoWholePageTest {

    @Test
    @DisplayName("una nota, con htmx: 204 e HX-Redirect alla nota nuova, e la frase con lei")
    void aNoteSavedFromAnOldPage() {
        CoachPages.Memory page = ARefusedNoteKeepsItsWordsTest.withNotes();

        BodyPages.Answer plain = page.post("/memory", false, "content", "Corre meglio al mattino.");
        BodyPages.Answer htmx = page.post("/memory", true, "content", "Corre meglio al mattino.");

        assertThat(plain.redirect()).isEqualTo("/memory#nota-ultima");
        sameWayThroughHtmx(plain, htmx);
        assertThat(htmx.flash()).containsEntry("successKey", "memory.added");
    }

    @Test
    @DisplayName("una nota rifiutata, con htmx: il foglio di nuovo aperto, con le parole e la frase")
    void aRefusedNoteFromAnOldPage() {
        CoachPages.Memory page = ARefusedNoteKeepsItsWordsTest.withNotes();
        when(page.memory.addNote(any(), any())).thenReturn("memory.error.unavailable");

        BodyPages.Answer htmx = page.post("/memory", true, "content", "Il ginocchio destro.");

        sameWayThroughHtmx(page.post("/memory", false, "content", "Il ginocchio destro."), htmx);
        assertThat(htmx.hxRedirect()).isEqualTo("/memory?aggiungi=true#nota-nuova");
        assertThat(htmx.flash()).containsEntry("memoryError", "memory.error.unavailable")
                .containsEntry("memoryDraft", "Il ginocchio destro.");
        String sheet = TemplatePages.element(CoachPages.render(page.get(htmx.flash(), "aggiungi", "true")),
                "id=\"nota-nuova\"");
        assertThat(sheet).contains("Il ginocchio destro.").contains("Le note non si possono salvare in questo momento");
    }

    @Test
    @DisplayName("una correzione, con htmx: 204 e HX-Redirect alla nota")
    void aCorrectionFromAnOldPage() {
        CoachPages.Memory page = ARefusedNoteKeepsItsWordsTest.withNotes();
        UUID first = page.memory.listOldestFirst(CoachPages.ATHLETE).get(0).id();

        sameWayThroughHtmx(page.post("/memory/" + first, false, "content", "Prima nota, corretta"),
                page.post("/memory/" + first, true, "content", "Prima nota, corretta"));
    }

    @Test
    @DisplayName("la foto, con htmx: rifiutata dal tetto, dal file e dal lettore, e letta - mai un 302")
    void thePhotographFromAnOldPage() {
        CoachPages.Memory cap = new CoachPages.Memory();
        when(cap.photoLimit.blocks(any(), any())).thenReturn(true);
        sameWayThroughHtmx(cap.photo(false, "la scheda"), cap.photo(true, "la scheda"));

        CoachPages.Memory file = new CoachPages.Memory();
        when(file.intake.from(any())).thenReturn(new PhotoIntake.Taken(java.util.List.of(), "photo.error.notAnImage"));
        sameWayThroughHtmx(file.photo(false, "la scheda"), file.photo(true, "la scheda"));

        CoachPages.Memory reader = new CoachPages.Memory();
        BodyPages.Answer refused = reader.photo(true, "la scheda");
        assertThat(refused.flash()).containsEntry("memoryError", "photo.read.error.unreadable")
                .containsEntry("memoryDraft", "la scheda");
        sameWayThroughHtmx(reader.photo(false, "la scheda"), refused);

        CoachPages.Memory read = new CoachPages.Memory();
        when(read.photos.read(any(), any(), any())).thenReturn(PhotoReading.read("Una scheda.", "Fa fisioterapia."));
        BodyPages.Answer answered = read.photo(true, "la scheda");
        sameWayThroughHtmx(read.photo(false, "la scheda"), answered);
        assertThat(answered.flash()).containsKey("photoReading");
    }

    /** Con htmx la stessa destinazione del redirect, detta con HX-Redirect e un 204; mai un Location. */
    private static void sameWayThroughHtmx(BodyPages.Answer plain, BodyPages.Answer htmx) {
        assertThat(plain.status()).isEqualTo(302);
        assertThat(htmx.status()).as("a htmx un 204, che non si segue").isEqualTo(204);
        assertThat(htmx.redirect()).as("e nessun Location, che l'XHR seguirebbe").isNull();
        assertThat(htmx.hxRedirect()).as("la stessa strada di chi non ha htmx").isEqualTo(plain.redirect());
        assertThat(htmx.flash()).as("con quello che la pagina deve dire").isEqualTo(plain.flash());
    }
}
