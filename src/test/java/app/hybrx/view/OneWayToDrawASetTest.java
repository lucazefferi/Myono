package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una serie si disegna in un modo solo, sulle tre schermate che ne mostrano una.
 *
 * <p>Sono tre: la scheda gia' salvata che si apre per modificarla, il modulo «aggiungi esercizio»
 * in fondo a quella pagina, e la creazione guidata. Hanno disegnato la stessa cosa in tre modi
 * diversi per mesi — testa con il numero e la crocetta in una, crocetta sotto a destra nell'altra,
 * un bottone pieno «+ Aggiungi serie» invece del cerchio — e la differenza e' stata segnalata due
 * volte, una per verso: <i>"quando aggiungo una scheda la visualizzazione degli esercizi deve
 * essere come quando sto visualizzando degli esercizi di una scheda gia' inserita"</i>.
 *
 * <p>Quindi la prova non guarda com'e' fatta una riga: guarda che le tre usino <b>le stesse
 * classi</b>. Una prova su come sono fatte sarebbe verde anche con tre disegni identici scritti
 * tre volte, che e' esattamente lo stato da cui si torna ogni volta.
 */
class OneWayToDrawASetTest {

    private static final Path BUILDER =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path CREATE =
            Path.of("src/main/resources/templates/fragments/plan-create.html");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("le tre schermate danno a una serie la stessa testa")
    void everySetHasTheSameHead() throws IOException {
        String builder = read(BUILDER);
        String create = read(CREATE);

        assertThat(builder)
                .as("la scheda salvata e il modulo che aggiunge un esercizio")
                .contains("class=\"plan-set-head\"")
                .contains("class=\"plan-set-index\"")
                .contains("class=\"plan-set-word\"");
        assertThat(create)
                .as("e la creazione guidata, con le stesse classi e non con copie")
                .contains("class=\"plan-set-head\"")
                .contains("class=\"plan-set-index\"")
                .contains("class=\"plan-set-word\"");
    }

    @Test
    @DisplayName("il comando che aggiunge una serie e' lo stesso cerchio")
    void theAddSetControlIsTheSameCircle() throws IOException {
        String builder = read(BUILDER);
        String create = read(CREATE);

        assertThat(builder)
                .contains("class=\"plan-set-more\"")
                .contains("class=\"plan-set-plus\"");
        assertThat(create)
                .contains("class=\"plan-set-more\"")
                .contains("class=\"plan-set-plus\"");
        assertThat(builder + create)
                .as("il bottone pieno largo quanto la carta non c'e' piu' da nessuna parte")
                .doesNotContain("plan-create-add-set\"");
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
     * I campi della serie sono tre colonne, e la testa sta sopra: il giorno in cui la crocetta
     * torna nella griglia dei campi si porta via una colonna, che e' il difetto misurato la prima
     * volta — su una colonna da 390 i tre campi scendono a settantadue pixel e «42.5» si legge
     * «42.».
     */
    @Test
    @DisplayName("la crocetta sta nella testa, non nella fila dei campi")
    void theRemoveXLivesInTheHead() throws IOException {
        String create = read(CREATE);
        int head = create.indexOf("class=\"plan-set-head\"");
        int fields = create.indexOf("class=\"plan-create-set-fields\"", head);
        int x = create.indexOf("data-plan-create-remove-set", head);

        assertThat(head).isGreaterThan(0);
        assertThat(fields).isGreaterThan(head);
        assertThat(x).as("prima dei campi, cioe' dentro alla testa").isLessThan(fields);
    }
}
