package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.MemoryEntry;
import app.myono.model.MemorySource;

/**
 * {@code /memory} è la pagina 24 del mock (taglio 7, 26/09), resa con il controller vero.
 *
 * <p>Una riga per nota: il segno di dove viene, <b>la nota senza puntini</b> (è il contenuto, non un nome, e la
 * pagina è la trasparenza dovuta all'atleta; dal 04/10 una lunga si piega e si apre toccandola), la riga piccola
 * con chi e quando; la penna apre il foglio «Modifica la nota» ({@code ?nota=<id>}), la X accanto chiede prima. I due fogli
 * stanno fuori da {@code #memory-list}, che la X scambia: chi lo rimpiazza non deve chiudere un foglio in
 * cui si sta scrivendo. {@code ?nota=} di una nota che non è dell'atleta, o scritto a mano, non apre
 * niente e non lo dice (la nota si cerca nell'elenco già letto: critica del server, E8).
 */
class TheNotesAreRowsTest {

    private static final UUID MINE = UUID.randomUUID();
    private static final UUID HABIT = UUID.randomUUID();
    private static final String LONG = "Il giovedì non può allenarsi perché lavora fino a tardi, e il sabato mattina "
            + "preferisce il lungo prima delle nove, quando fa ancora fresco e la pista è vuota.";

    @Test
    @DisplayName("una riga per nota: il segno, la nota intera, chi e quando, «Modifica», e la X che chiede")
    void aRowPerNote() {
        String list = TemplatePages.element(page(Map.of()), "id=\"memory-list\"");

        // Dal 03/10 la pagina ha le abitudini contate dal server («Abitudini che Myono ha capito di te», con «Non è
        // così» e senza «Modifica»); dal 04/10 ogni altra nota sta sotto «Riassunti chat», e «Cosa gli hai detto»
        // non c'è più (Luca: «sta tutto nei riassunti sopra»).
        assertThat(TheCheckUpPageReadsLikeTheMockTest.count(list, "class=\"record-tile memory-row has-edit\"")).isEqualTo(2);
        assertThat(TheCheckUpPageReadsLikeTheMockTest.count(list, "class=\"record-tile memory-row is-habit\"")).isEqualTo(1);
        assertThat(list).contains("Abitudini che Myono ha capito di te").contains("Corre al mattino").contains("Non è così")
                .doesNotContain("Cosa gli hai detto");
        String row = TemplatePages.element(list, "id=\"nota-" + MINE + "\"");
        assertThat(row).contains("class=\"record-ico\"").contains(LONG)
                .contains("Hai scritto").contains("20/09").contains("Modifica")
                .as("la penna è il collegamento al foglio; la riga non lo è più")
                .contains("<a class=\"memory-row-edit\" href=\"/memory?nota=" + MINE + "#nota-modifica\"")
                .doesNotContain("<a class=\"record-open\"");
        assertThat(row).contains("data-confirm=\"Sei sicuro di voler eliminare questa nota?");
        assertThat(list).as("dall'11/10 la più recente è in alto, e nessuna ancora porta in fondo")
                .doesNotContain("id=\"nota-ultima\"")
                .as("un'abitudine non porta l'etichetta della fonte: la sezione lo dice").doesNotContain("Osservato");
        assertThat(list).as("nessuna nota chiusa, nessuna sezione").doesNotContain("Non più vere");
    }

    /** I numeri che reggono l'abitudine, sotto la frase (Luca, 03/10: «quanto e' forte e quanto e' fresco»). */
    @Test
    @DisplayName("un'abitudine mostra i suoi numeri sotto la frase; senza numeri, solo la frase")
    void aHabitShowsItsNumbers() {
        CoachPages.Memory page = new CoachPages.Memory();
        Instant at = Instant.parse("2026-09-20T08:00:00Z");
        UUID counted = UUID.randomUUID();
        when(page.memory.listAll(CoachPages.ATHLETE)).thenReturn(List.of(
                new MemoryEntry(counted, "Tende a saltare circa una seduta di forza su tre.", MemorySource.INSIGHT,
                        at, at, null, null, "7 sedute di forza saltate su 12 in agenda, ultime 4 settimane"),
                new MemoryEntry(HABIT, "Corre al mattino", MemorySource.INSIGHT, at, at, null)));
        String list = TemplatePages.element(CoachPages.render(page.get(Map.of())), "id=\"memory-list\"");

        assertThat(TemplatePages.element(list, "id=\"nota-" + counted + "\""))
                .contains("7 sedute di forza saltate su 12 in agenda, ultime 4 settimane");
        assertThat(TemplatePages.element(list, "id=\"nota-" + HABIT + "\"")).doesNotContain("record-sub");
    }

    @Test
    @DisplayName("il foglio sta fuori dall'elenco che la X scambia; «Modifica» solo se chiesto, e niente «Aggiungi»")
    void theSheetsAreOutsideTheList() {
        String main = page(Map.of());
        String list = TemplatePages.element(main, "id=\"memory-list\"");

        assertThat(list).doesNotContain("<dialog");
        // Dal 03/10 nessuna nota si scrive a mano: niente «+», niente foglio «Aggiungi una nota», niente foto.
        assertThat(main).doesNotContain("id=\"nota-nuova\"").doesNotContain("aggiungi")
                .doesNotContain("name=\"photo\"");
        assertThat(main).doesNotContain("id=\"nota-modifica\"");
        assertThat(TemplatePages.element(main, "class=\"page-top")).doesNotContain("page-top-signs");
    }

    /**
     * I riassunti notturni della chat e ogni altra nota aperta stanno sotto «Riassunti chat», che dice come nascono
     * (Luca, 03/10: «rinomina la seconda sezione in riassunti chat spiegando come vengono fatti»). Dal 04/10 non c'è
     * più «Cosa gli hai detto»: per quasi tutti era un titolo su un elenco vuoto, e Luca: «La sezione Cosa gli hai
     * detto non serve, sta tutto nei riassunti sopra», «deve finire tutto nei riassunti». Ogni riga dice da dove viene
     * nella sua riga piccola. Senza note né riassunti la sezione non c'è.
     */
    @Test
    @DisplayName("i riassunti e le note dell'atleta stanno in una sezione sola, con la spiegazione")
    void everyNoteIsUnderTheSummaries() {
        CoachPages.Memory page = new CoachPages.Memory();
        Instant at = Instant.parse("2026-09-20T08:00:00Z");
        UUID summary = UUID.randomUUID();
        when(page.memory.listAll(CoachPages.ATHLETE)).thenReturn(List.of(
                new MemoryEntry(MINE, LONG, MemorySource.SELF_REPORT, at, at, null),
                new MemoryEntry(summary, "A settembre ha chiesto tre volte come gestire il ginocchio nelle ripetute.",
                        MemorySource.CHAT_SUMMARY, at, at, null)));
        String main = CoachPages.render(page.get(Map.of()));
        String list = TemplatePages.element(main, "id=\"memory-list\"");

        String summaries = TemplatePages.element(list, "class=\"memory-summaries\"");
        assertThat(summaries).contains("Riassunti chat")
                .as("la spiegazione per chi usa l'app, senza i 100 messaggi né il controllo del server (Luca, 11/10)")
                .contains("Quello che Myono ricorda delle tue chat e dei tuoi check-up").doesNotContain("100 messaggi")
                .contains("id=\"nota-" + summary + "\"").contains("id=\"nota-" + MINE + "\"")
                .contains("Riassunto").contains("Hai scritto");
        assertThat(list).doesNotContain("Cosa gli hai detto");

        when(page.memory.listAll(CoachPages.ATHLETE)).thenReturn(List.of(
                new MemoryEntry(HABIT, "Corre al mattino", MemorySource.INSIGHT, at, at, null)));
        assertThat(CoachPages.render(page.get(Map.of()))).as("solo abitudini: niente sezione, e nessun titolo vuoto")
                .doesNotContain("memory-summaries").doesNotContain("Cosa gli hai detto");
    }

    /**
     * Un testo lungo si piega a quattro righe e si apre toccandolo (Luca, 04/10: «il testo deve essere espandibile»);
     * uno corto è il testo e basta. Il <summary> è il testo con la sua riga piccola, e in coda «Mostra tutto» e
     * «Riduci», che il foglio di stile alterna.
     */
    @Test
    @DisplayName("una nota lunga si piega e si apre toccandola; una corta no")
    void aLongNoteFolds() {
        String list = TemplatePages.element(page(Map.of()), "id=\"memory-list\"");

        assertThat(LONG.length()).isGreaterThan(MemoryEntry.FOLDS_AFTER);
        String long_ = TemplatePages.element(list, "id=\"nota-" + MINE + "\"");
        assertThat(long_).contains("<details class=\"memory-row-fold\">").contains("<summary class=\"memory-row-text\">")
                .contains("Mostra tutto").contains("Riduci");
        String summary = long_.substring(long_.indexOf("<summary"), long_.indexOf("</summary>"));
        assertThat(summary).as("il testo intero e la riga piccola si aprono toccandoli").contains(LONG).contains("Hai scritto");
        assertThat(long_.indexOf("memory-row-edit")).as("la penna fuori dalla piega").isGreaterThan(long_.indexOf("</details>"));

        String short_ = list.substring(list.indexOf("Prima Hyrox a Milano") - 400, list.indexOf("Prima Hyrox a Milano"));
        assertThat(short_).as("una nota corta non si piega").doesNotContain("<details").contains("memory-row-text");
    }

    @Test
    @DisplayName("?nota= di un'altra atleta, o scritto a mano: nessun foglio, nessun errore")
    void aStrangersNoteOpensNothing() {
        assertThat(page(Map.of(), "nota", UUID.randomUUID().toString())).doesNotContain("id=\"nota-modifica\"");
        assertThat(page(Map.of(), "nota", "abc")).doesNotContain("id=\"nota-modifica\"");
    }

    /**
     * Un'abitudine si toglie e non si riscrive (Luca, 03/10): la riga non ha «Modifica», e l'indirizzo
     * scritto a mano non apre il foglio - la notte rimetterebbe comunque la sua frase (analisi del 03/10).
     */
    @Test
    @DisplayName("?nota= di un'abitudine: nessun foglio, perche' un'abitudine si toglie e non si riscrive")
    void aHabitOpensNoEditSheet() {
        assertThat(page(Map.of(), "nota", HABIT.toString())).doesNotContain("id=\"nota-modifica\"");
        assertThat(page(Map.of(), "nota", MINE.toString())).as("una nota si'").contains("id=\"nota-modifica\"");
    }

    static String page(Map<String, Object> flash, String... params) {
        CoachPages.Memory page = new CoachPages.Memory();
        Instant at = Instant.parse("2026-09-20T08:00:00Z");
        when(page.memory.listAll(CoachPages.ATHLETE)).thenReturn(List.of(
                new MemoryEntry(MINE, LONG, MemorySource.SELF_REPORT, at, at, null),
                new MemoryEntry(HABIT, "Corre al mattino", MemorySource.INSIGHT, at, at, null),
                new MemoryEntry(UUID.randomUUID(), "Prima Hyrox a Milano", MemorySource.CHAT_NOTE, at, at, null)));
        BodyPages.Answer answer = page.get(flash, params);
        assertThat(answer.status()).isEqualTo(200);
        return CoachPages.render(answer);
    }
}
