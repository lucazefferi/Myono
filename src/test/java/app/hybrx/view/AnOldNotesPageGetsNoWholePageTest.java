package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;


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
    @DisplayName("una correzione, con htmx: 204 e HX-Redirect alla nota")
    void aCorrectionFromAnOldPage() {
        CoachPages.Memory page = ARefusedNoteKeepsItsWordsTest.withNotes();
        UUID first = page.memory.listOldestFirst(CoachPages.ATHLETE).get(0).id();

        sameWayThroughHtmx(page.post("/memory/" + first, false, "content", "Prima nota, corretta"),
                page.post("/memory/" + first, true, "content", "Prima nota, corretta"));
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
