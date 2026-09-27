package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.MemoryEntry;
import app.hybrx.dto.TextLimits;
import app.hybrx.model.MemorySource;

/**
 * Una nota rifiutata torna com'era scritta, e il rifiuto si vede (taglio 7, D7, 26/09).
 *
 * <p><b>Prima.</b> Con lo script: «Ricorda questo» con 150 caratteri, «Le note non si possono salvare in
 * questo momento» e <b>la casella vuota</b> - il frammento della lista ridisegnava la casella vuota. Senza
 * script: <b>nessuna frase e la casella vuota</b> - {@code answer} metteva l'errore in flash, e
 * {@code memoryPage} chiamava {@code putListOnModel(model, user, null)}, che scriveva
 * {@code memoryError=null} sopra al flash (la forma della carta del cibo, taglio 6). Con molte note la
 * frase stava in cima all'elenco e il modulo in fondo. Per «Modifica» il {@code <details>} si richiudeva
 * con il testo vecchio.
 *
 * <p><b>Ora.</b> Il riempitore non scrive sopra a un flash, e il testo rifiutato torna nella casella che
 * l'ha mandato ({@code memoryDraft}, un carattere oltre il campo al più), con la frase accanto e
 * {@code data-arrive-here}. <b>Riscritta con il ridisegno</b> (mock 24): la casella sta in un foglio, e un
 * rifiuto - con e senza script, la stessa strada - riapre quel foglio, «Aggiungi una nota» o «Modifica la
 * nota», con le parole e la frase dentro.
 */
class ARefusedNoteKeepsItsWordsTest {

    private static final String NOTE = "Da due settimane il ginocchio destro mi fa male quando scendo le scale, "
            + "soprattutto dopo le ripetute in pista, e il fisioterapista mi ha detto di tenere i lunghi in piano.";

    @Test
    @DisplayName("«Ricorda questo» rifiutato: il foglio di nuovo aperto, con il testo e la frase dentro")
    void aRefusedNoteComesBackToItsSheet() {
        CoachPages.Memory page = withNotes();
        when(page.memory.addNote(any(), any())).thenReturn("memory.error.unavailable");

        for (boolean htmx : new boolean[] {false, true}) {
            BodyPages.Answer refused = page.post("/memory", htmx, "content", NOTE);
            assertThat(htmx ? refused.hxRedirect() : refused.redirect())
                    .as(htmx ? "anche da una pagina vecchia con htmx, con HX-Redirect" : "senza script")
                    .isEqualTo("/memory?aggiungi=true#nota-nuova");
            assertThat(refused.flash()).containsEntry("memoryError", "memory.error.unavailable")
                    .containsEntry("memoryDraft", NOTE);

            String main = CoachPages.render(page.get(refused.flash(), "aggiungi", "true"));
            String sheet = TemplatePages.element(main, "id=\"nota-nuova\"");
            assertThat(sheet.substring(0, sheet.indexOf('>'))).contains("open=\"open\"")
                    .contains("data-sheet-autoopen-drop=\"aggiungi\"");
            assertThat(TemplatePages.element(sheet, "id=\"memory-content\"")).contains("il ginocchio destro");
            assertThat(TemplatePages.element(sheet, "id=\"memory-errore\""))
                    .as("la frase nel foglio, e il flash non è scritto a null dal riempitore")
                    .contains("data-arrive-here")
                    .contains("Le note non si possono salvare in questo momento");
        }
    }

    @Test
    @DisplayName("una correzione rifiutata riapre «Modifica la nota», con quello che era stato scritto e la frase")
    void aRefusedEditReopensItsSheet() {
        CoachPages.Memory page = withNotes();
        UUID second = page.memory.listOldestFirst(CoachPages.ATHLETE).get(1).id();
        when(page.memory.editNote(any(), eq(second), any())).thenReturn("memory.error.tooLong");

        BodyPages.Answer refused = page.post("/memory/" + second, false, "content", "Seconda nota, corretta");
        assertThat(refused.redirect()).isEqualTo("/memory?nota=" + second + "#nota-modifica");

        String main = CoachPages.render(page.get(refused.flash(), "nota", second.toString()));
        String sheet = TemplatePages.element(main, "id=\"nota-modifica\"");
        assertThat(sheet.substring(0, sheet.indexOf('>'))).contains("open=\"open\"");
        assertThat(sheet).contains("action=\"/memory/" + second + "\"")
                .contains("Seconda nota, corretta")
                .contains("È troppo lunga per una nota")
                .contains("data-arrive-here");
        assertThat(TemplatePages.element(main, "id=\"nota-nuova\""))
                .as("e la frase non compare anche nell'altro foglio")
                .doesNotContain("È troppo lunga per una nota");
    }

    /**
     * Una correzione di una nota che non c'è - non sua, o tolta in un'altra scheda - torna all'elenco senza
     * una parola: prima diceva «Salvata» su una nota che non era cambiata, dopo aver pagato (verifica del
     * server, D2, 27/09; il «non paga» è in {@code MemoryNotesTest}).
     */
    @Test
    @DisplayName("una correzione di una nota che non c'è: l'elenco, e nessuna frase")
    void aCorrectionOfNoNoteSaysNothing() {
        CoachPages.Memory page = withNotes();
        UUID stranger = UUID.randomUUID();
        when(page.memory.editNote(any(), eq(stranger), any())).thenReturn(app.hybrx.service.MemoryService.NO_SUCH_NOTE);

        BodyPages.Answer answer = page.post("/memory/" + stranger, false, "content", "mia adesso");

        assertThat(answer.redirect()).isEqualTo("/memory");
        assertThat(answer.flash()).isEmpty();
    }

    @Test
    @DisplayName("il testo che torna è tagliato un carattere oltre il campo (S-201)")
    void theDraftIsCut() {
        CoachPages.Memory page = withNotes();
        when(page.memory.addNote(any(), any())).thenReturn("memory.error.tooLong");

        BodyPages.Answer refused = page.post("/memory", false, "content", "a".repeat(TextLimits.MEMORY_NOTE * 40));

        assertThat((String) refused.flash().get("memoryDraft")).hasSize(TextLimits.MEMORY_NOTE + 1);
    }

    static CoachPages.Memory withNotes() {
        CoachPages.Memory page = new CoachPages.Memory();
        Instant at = Instant.parse("2026-09-20T08:00:00Z");
        List<MemoryEntry> notes = List.of(
                new MemoryEntry(UUID.randomUUID(), "Prima nota", MemorySource.SELF_REPORT, at, at, null),
                new MemoryEntry(UUID.randomUUID(), "Seconda nota", MemorySource.INSIGHT, at, at, null),
                new MemoryEntry(UUID.randomUUID(), "Terza nota", MemorySource.CHAT_NOTE, at, at, null));
        when(page.memory.listOldestFirst(CoachPages.ATHLETE)).thenReturn(notes);
        return page;
    }
}
