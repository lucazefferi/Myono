package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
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
 * <p><b>Ora.</b> Il riempitore non scrive sopra a un flash; il testo rifiutato torna nella casella che
 * l'ha mandato ({@code memoryDraft}, un carattere oltre il campo al più), la frase sta accanto a quel
 * modulo e porta {@code data-arrive-here}; per la modifica, dentro al {@code <details>} riaperto.
 */
class ARefusedNoteKeepsItsWordsTest {

    private static final String NOTE = "Da due settimane il ginocchio destro mi fa male quando scendo le scale, "
            + "soprattutto dopo le ripetute in pista, e il fisioterapista mi ha detto di tenere i lunghi in piano.";

    @Test
    @DisplayName("con lo script: il testo torna nella casella, la frase accanto al modulo che l'ha mandato")
    void withTheScriptTheWordsComeBack() {
        CoachPages.Memory page = withNotes();
        when(page.memory.addNote(any(), any())).thenReturn("memory.error.tooMany");

        BodyPages.Answer refused = page.post("/memory", true, "content", NOTE);
        String list = CoachPages.render(refused);

        assertThat(TemplatePages.element(list, "id=\"memory-content\"")).contains("il ginocchio destro");
        String error = TemplatePages.element(list, "Hai raggiunto il limite di note");
        assertThat(error).contains("data-arrive-here");
        assertThat(list.indexOf("Hai raggiunto il limite di note"))
                .as("la frase sta dopo l'ultima nota, accanto al modulo, non in cima all'elenco")
                .isGreaterThan(list.indexOf("Terza nota"))
                .isLessThan(list.indexOf("id=\"memory-content\""));
    }

    @Test
    @DisplayName("senza script: la frase e il testo arrivano sulla pagina, e nessuno li scrive a null")
    void withoutAScriptTheFlashSurvives() {
        CoachPages.Memory page = withNotes();
        when(page.memory.addNote(any(), any())).thenReturn("memory.error.unavailable");

        BodyPages.Answer refused = page.post("/memory", false, "content", NOTE);
        assertThat(refused.redirect()).startsWith("/memory");
        assertThat(refused.flash()).containsEntry("memoryError", "memory.error.unavailable")
                .containsEntry("memoryDraft", NOTE);

        String main = CoachPages.render(page.get(refused.flash()));
        assertThat(main).contains("Le note non si possono salvare in questo momento");
        assertThat(TemplatePages.element(main, "id=\"memory-content\"")).contains("il ginocchio destro");
    }

    @Test
    @DisplayName("una modifica rifiutata riapre la sua piega, con quello che era stato scritto e la frase dentro")
    void aRefusedEditReopensItsFold() {
        CoachPages.Memory page = withNotes();
        UUID second = page.memory.listOldestFirst(CoachPages.ATHLETE).get(1).id();
        when(page.memory.editNote(any(), eq(second), any())).thenReturn("memory.error.tooLong");

        for (boolean htmx : new boolean[] {true, false}) {
            BodyPages.Answer refused = page.post("/memory/" + second, htmx, "content", "Seconda nota, corretta");
            BodyPages.Answer shown = htmx ? refused : page.get(refused.flash());
            String main = CoachPages.render(shown);
            String fold = TemplatePages.element(main, "action=\"/memory/" + second + "\"");
            String details = main.substring(main.lastIndexOf("<details", main.indexOf("action=\"/memory/" + second + "\"")));
            details = TemplatePages.whole(details, 0);
            assertThat(details).as(htmx ? "con lo script" : "senza script").startsWith("<details")
                    .contains(" open")
                    .contains("Seconda nota, corretta")
                    .contains("È troppo lunga per una nota")
                    .contains("data-arrive-here");
            assertThat(fold).isNotEmpty();
        }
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

    static Map<String, Object> none() {
        return Map.of();
    }
}
