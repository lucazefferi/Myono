package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.MemoryEntry;
import app.hybrx.model.MemorySource;

/**
 * {@code /memory} è la pagina 24 del mock (taglio 7, 26/09), resa con il controller vero.
 *
 * <p>Una riga per nota: il segno di dove viene, <b>la nota intera</b> (è il contenuto, non un nome, e la
 * pagina è la trasparenza dovuta all'atleta), la riga piccola con chi e quando, «Modifica» in coda; la
 * tessera apre il foglio «Modifica la nota» ({@code ?nota=<id>}), la X accanto chiede prima. I due fogli
 * stanno fuori da {@code #memory-list}, che la X scambia: chi lo rimpiazza non deve chiudere un foglio in
 * cui si sta scrivendo. {@code ?nota=} di una nota che non è dell'atleta, o scritto a mano, non apre
 * niente e non lo dice (la nota si cerca nell'elenco già letto: critica del server, E8).
 */
class TheNotesAreRowsTest {

    private static final UUID MINE = UUID.randomUUID();
    private static final String LONG = "Il giovedì non può allenarsi perché lavora fino a tardi, e il sabato mattina "
            + "preferisce il lungo prima delle nove, quando fa ancora fresco e la pista è vuota.";

    @Test
    @DisplayName("una riga per nota: il segno, la nota intera, chi e quando, «Modifica», e la X che chiede")
    void aRowPerNote() {
        String list = TemplatePages.element(page(Map.of()), "id=\"memory-list\"");

        assertThat(TheCheckUpPageReadsLikeTheMockTest.count(list, "class=\"record-tile memory-row\"")).isEqualTo(3);
        String row = TemplatePages.element(list, "id=\"nota-" + MINE + "\"");
        assertThat(row).contains("class=\"record-ico\"").contains(LONG)
                .contains("Hai scritto").contains("20/09").contains("Modifica")
                .contains("href=\"/memory?nota=" + MINE + "#nota-modifica\"");
        assertThat(row).contains("data-confirm=\"Sei sicuro di voler eliminare questa nota?");
        assertThat(list).as("la più recente è l'ultima, e la pagina ci arriva").contains("id=\"nota-ultima\"")
                .contains("Osservato");
        assertThat(list).as("nessuna nota chiusa, nessuna sezione").doesNotContain("Non più vere");
    }

    @Test
    @DisplayName("i fogli stanno fuori dall'elenco che la X scambia; «Aggiungi» c'è sempre, «Modifica» solo se chiesto")
    void theSheetsAreOutsideTheList() {
        String main = page(Map.of());
        String list = TemplatePages.element(main, "id=\"memory-list\"");

        assertThat(list).doesNotContain("<dialog");
        String add = TemplatePages.element(main, "id=\"nota-nuova\"");
        assertThat(add).startsWith("<dialog");
        assertThat(add.substring(0, add.indexOf('>'))).doesNotContain("open=");
        assertThat(main).doesNotContain("id=\"nota-modifica\"");
        assertThat(TemplatePages.element(main, "class=\"page-top")).contains("href=\"/memory?aggiungi=true#nota-nuova\"")
                .contains("data-sheet-open=\"nota-nuova\"");
    }

    @Test
    @DisplayName("?aggiungi e ?nota mandano il foglio aperto, con la X che chiude anche senza script")
    void theSheetsArriveOpen() {
        String add = TemplatePages.element(page(Map.of(), "aggiungi", "true"), "id=\"nota-nuova\"");
        assertThat(add.substring(0, add.indexOf('>'))).contains("open=\"open\"").contains("data-sheet-autoopen")
                .contains("data-sheet-autoopen-drop=\"aggiungi\"");
        assertThat(TemplatePages.element(add, "class=\"orb-x\"")).startsWith("<a").contains("href=\"/memory\"");

        String edit = TemplatePages.element(page(Map.of(), "nota", MINE.toString()), "id=\"nota-modifica\"");
        assertThat(edit.substring(0, edit.indexOf('>'))).contains("open=\"open\"")
                .contains("data-sheet-autoopen-drop=\"nota\"");
        assertThat(edit).contains("action=\"/memory/" + MINE + "\"").contains(LONG);
    }

    /**
     * «Ricorda questo», «Leggi la foto» e «Salva» partono una volta: senza htmx un secondo tocco mentre la
     * pagina carica è una seconda nota, o una seconda lettura pagata (critica del server, E5). Il segno è
     * sui due moduli; che il secondo tocco si fermi lo prova il dito, sul banco col fornitore finto.
     */
    @Test
    @DisplayName("i due fogli partono una volta sola")
    void theSheetsGoOnce() {
        String add = TemplatePages.element(page(Map.of(), "aggiungi", "true"), "id=\"nota-nuova\"");
        String edit = TemplatePages.element(page(Map.of(), "nota", MINE.toString()), "id=\"nota-modifica\"");
        for (String sheet : new String[] {add, edit}) {
            String form = TemplatePages.element(sheet, "<form");
            assertThat(form.substring(0, form.indexOf('>'))).contains("data-send-once");
        }
    }

    @Test
    @DisplayName("?nota= di un'altra atleta, o scritto a mano: nessun foglio, nessun errore")
    void aStrangersNoteOpensNothing() {
        assertThat(page(Map.of(), "nota", UUID.randomUUID().toString())).doesNotContain("id=\"nota-modifica\"");
        assertThat(page(Map.of(), "nota", "abc")).doesNotContain("id=\"nota-modifica\"");
    }

    static String page(Map<String, Object> flash, String... params) {
        CoachPages.Memory page = new CoachPages.Memory();
        Instant at = Instant.parse("2026-09-20T08:00:00Z");
        when(page.memory.listOldestFirst(CoachPages.ATHLETE)).thenReturn(List.of(
                new MemoryEntry(MINE, LONG, MemorySource.SELF_REPORT, at, at, null),
                new MemoryEntry(UUID.randomUUID(), "Corre al mattino", MemorySource.INSIGHT, at, at, null),
                new MemoryEntry(UUID.randomUUID(), "Prima Hyrox a Milano", MemorySource.CHAT_NOTE, at, at, null)));
        BodyPages.Answer answer = page.get(flash, params);
        assertThat(answer.status()).isEqualTo(200);
        return CoachPages.render(answer);
    }
}
