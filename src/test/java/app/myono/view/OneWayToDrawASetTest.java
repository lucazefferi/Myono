package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una serie si disegna in un modo solo, sulle tre schermate che ne mostrano una.
 *
 * <p>Sono tre: l'allenamento in corso, la scheda salvata e la creazione guidata. Hanno disegnato la stessa cosa in tre
 * modi diversi per mesi - testa con il numero e la crocetta in una, crocetta sotto a destra nell'altra, un cerchio con
 * il «+» al posto di un bottone - e la differenza e' stata segnalata piu' volte, una per verso: <i>"quando aggiungo una
 * scheda la visualizzazione degli esercizi deve essere come quando sto visualizzando degli esercizi di una scheda gia'
 * inserita"</i>, e il 05/10 <i>«la visualizzazione deve essere simile a quando esegui la scheda»</i>, con la creazione
 * guidata «allineata alle carte nuove» lo stesso giorno.
 *
 * <p>Quindi la prova non guarda com'e' fatta una riga: guarda che usino <b>le stesse classi</b> - quelle del tracker,
 * la griglia, le intestazioni, il numero della serie, la scatola e «+ AGGIUNGI SERIE». Una prova su come sono fatte
 * sarebbe verde anche con tre disegni identici scritti tre volte, che e' esattamente lo stato da cui si torna ogni
 * volta. Al posto della spunta, che e' dell'allenamento, la scheda e la creazione guidata hanno la X della serie.
 */
class OneWayToDrawASetTest {

    private static final Path CREATE =
            Path.of("src/main/resources/templates/fragments/plan-create.html");
    private static final Path PLAN =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path TRACKER =
            Path.of("src/main/resources/templates/fragments/workout-tracker.html");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
    }

    @Test
    @DisplayName("tracker, scheda e creazione guidata disegnano una serie con le stesse classi")
    void everySetIsTheTrackersRow() throws IOException {
        for (Path screen : List.of(TRACKER, PLAN, CREATE)) {
            assertThat(read(screen)).as(screen.getFileName().toString())
                    .contains("session-grid session-grid-kg")
                    .contains("<span class=\"session-grid-h\" th:text=\"#{plan.field.repsShort}\">")
                    .contains("<span class=\"session-grid-h\" th:text=\"#{plan.field.weight}\">")
                    // nel tracker Sec esce senza il lato singolo (10/12: con il lato singolo ci sono Sx e Dx)
                    .containsPattern("<span class=\"session-grid-h\"( th:unless=\"\\$\\{exercise.singleLimb\\(\\)\\}\")?"
                            + " th:text=\"#\\{plan.field.restShort\\}\">")
                    .contains("class=\"session-row-n\"")
                    .containsPattern("<input class=\"session-box\"")
                    .containsPattern("<button class=\"session-add-set\" type=\"(submit|button)\"");
        }
        assertThat(read(CREATE)).as("le righe di prima non ci sono piu'")
                .doesNotContain("plan-set-head").doesNotContain("set-field").doesNotContain("plan-set-plus");
    }

    /**
     * La riga della creazione guidata esiste in tre posti — quella viva e due stampi dentro a un
     * {@code <template>} — e gli stampi sono quelli che nessuno guarda. Escono tutti dallo stesso
     * frammento: e' il solo modo perche' restino uguali.
     */
    @Test
    @DisplayName("la riga della creazione guidata e i suoi stampi sono lo stesso frammento")
    void theWizardRowAndItsTemplatesAreOneFragment() throws IOException {
        String create = read(CREATE);

        assertThat(create).contains("th:fragment=\"setRow(prefix, set, number, total)\"");
        assertThat(create.split("plan-create :: *\\n? *setRow\\(|plan-create ::\\s*setRow\\(", -1)
                        .length - 1)
                .as("la riga viva e i due stampi")
                .isEqualTo(3);
    }

    /**
     * Ogni riga della creazione guidata e' una griglia sua, con le colonne delle intestazioni: la X della serie unica e'
     * nascosta, e in una griglia sola per tutte le righe la cella che manca farebbe scivolare la riga dopo di una
     * colonna. E la X e' l'ultima cella della riga, nella colonna da 44 dove la scheda ha la sua.
     */
    @Test
    @DisplayName("ogni riga della creazione guidata e' una griglia sua, con la X in fondo")
    void everyWizardRowIsItsOwnGrid() throws IOException {
        String create = read(CREATE);
        assertThat(create.split("<div class=\"session-grid session-grid-kg plan-create-set-row\" data-plan-create-set-row",
                -1).length - 1).as("la riga viva e i due stampi").isEqualTo(3);
        int row = create.indexOf("th:fragment=\"setRow(prefix, set, number, total)\"");
        String fragment = create.substring(row, create.indexOf("</th:block>", row));
        assertThat(fragment.lastIndexOf("<input class=\"session-box\""))
                .as("la X dopo le tre scatole").isLessThan(fragment.indexOf("data-plan-create-remove-set"));
    }
    /**
     * La scatola del tracker ha quindici punti in alto per il numero del piano che le sta sopra. La scheda e la
     * creazione guidata quel numero non ce l'hanno: con l'imbottitura del tracker il numero stava sette punti sotto il
     * centro della scatola (la creazione guidata, nelle catture del 05/10).
     */
    @Test
    @DisplayName("dove sopra la scatola non c'e' il numero del piano, il numero sta in mezzo")
    void theNumberSitsInTheMiddleWithoutThePlanAbove() throws IOException {
        Cascade sheet = Cascade.app();
        List<Cascade.El> tracker = Cascade.chain("html", "body", "main.app-shell", "div#workout-tracker",
                "details.card.session-exercise", "form.session-exercise-form", "div.session-grid.session-grid-kg",
                "span.session-cell", "input.session-box");
        List<Cascade.El> plan = Cascade.chain("html", "body", "main.app-shell", "div#plan-builder",
                "section#plan-read.plan-read", "ol.plan-read-list", "li.card.plan-read-item", "form.plan-line",
                "div.session-grid.session-grid-kg", "input.session-box");
        List<Cascade.El> wizard = Cascade.chain("html", "body", "main.app-shell", "section.card.plan-create",
                "form.plan-create-wizard", "div#plan-create-steps", "fieldset.plan-create-step",
                "div.plan-create-exercise-list", "details.plan-create-exercise-card", "div.plan-create-exercise-body",
                "div.plan-create-set-block", "div.plan-create-set-list",
                "div.session-grid.session-grid-kg.plan-create-set-row", "input.session-box");

        // Since 21/12 the workout's boxes hold the numbers alone (the mock B, Luca: «sotto solo i numeri nei box»): the plan's
        // figure is not drawn above them, so the number sits in the middle there too.
        assertThat(sheet.winner(tracker, "padding-top", Cascade.Context.PHONE).value())
                .as("il tracker non ha piu' il piano sopra la scatola").isIn("0", "0px");
        for (List<Cascade.El> box : List.of(plan, wizard)) {
            Cascade.Winner top = sheet.winner(box, "padding-top", Cascade.Context.PHONE);
            assertThat(top.value()).as("vince «%s»", top.selector()).isIn("0", "0px");
        }
    }
}
