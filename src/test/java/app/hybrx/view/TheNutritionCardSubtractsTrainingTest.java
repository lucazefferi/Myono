package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.CalorieBalance;

/**
 * Nei giorni in cui l'allenamento è costato qualcosa, il riquadro nutrizionale lo toglie.
 *
 * <p>Chiesto così: <i>"nelle giornate in cui c'è un consumo di calorie attive in allenamenti, il
 * monitor nutrizionale deve essere composto: calorie effettive (assunte - consumate) in colore
 * accento, calorie assunte più piccole, calorie consumate più piccole. Se non ci sono calorie
 * consumate allora rimane esattamente come è ora."</i>
 *
 * <p>Due metà, e ognuna ha il suo modo di essere verificata. La sottrazione è aritmetica e si
 * interroga chiamandola; quello che la pagina disegna è testo e si controlla ritagliando l'elemento
 * di cui si parla — mai il file intero, che qui nomina la stessa chiave due volte apposta, una per
 * forma.
 */
class TheNutritionCardSubtractsTrainingTest {

    private static final Path CARD =
            Path.of("src/main/resources/templates/fragments/nutrition-card.html");

    @Test
    @DisplayName("net is what was eaten minus what training cost")
    void theSubtractionIsTheSubtraction() {
        assertThat(new CalorieBalance(1900, 391).netKcal()).isEqualTo(1509);
        assertThat(new CalorieBalance(1900, 391).hasBurn()).isTrue();
    }

    /**
     * Un giorno senza allenamento non è un giorno con una spesa di zero: è l'altra forma della
     * carta, quella di prima. Se {@code hasBurn()} rispondesse vero su zero, la pagina mostrerebbe
     * "Calorie consumate 0" e una sottrazione che non è avvenuta.
     */
    @Test
    @DisplayName("nothing burned means the card keeps its old single-number shape")
    void noBurnIsNotAZeroBurn() {
        assertThat(new CalorieBalance(1900, 0).hasBurn()).isFalse();
        assertThat(new CalorieBalance(0, 0).hasBurn()).isFalse();
    }

    /**
     * Il netto negativo resta negativo: un'ora di corsa prima di colazione è meno 600, ed è vero.
     * Azzerarlo sarebbe inventare un pasto.
     */
    @Test
    @DisplayName("a morning run before breakfast is a negative net, and stays one")
    void theNetCanBeNegative() {
        assertThat(new CalorieBalance(0, 600).netKcal()).isEqualTo(-600);
    }

    /**
     * Le due forme sono esclusive, e la condizione è la stessa in tutte e due i versi.
     *
     * <p>Un {@code th:if} senza il suo {@code th:unless} è come si arriva a una carta che, nei
     * giorni senza allenamento, non mostra nessun numero — oppure a una che li mostra tutti e due.
     */
    @Test
    @DisplayName("the two shapes of the counter exclude each other")
    void oneShapeOrTheOther() throws IOException {
        String card = read();

        assertThat(card)
                .as("la forma di prima compare quando non c'e' spesa")
                .contains("th:unless=\"${nutritionBalance.hasBurn()}\"");
        assertThat(card)
                .as("e quella con la sottrazione quando c'e'")
                .contains("th:if=\"${nutritionBalance.hasBurn()}\"");
    }

    /**
     * Il bersaglio sta sulla riga delle assunte, non accanto al netto.
     *
     * <p>È un tetto di quanto mangiare, calcolato dal profilo e non dall'allenamento: messo di
     * fianco a un numero da cui la corsa è già stata tolta diventa "puoi mangiarne altre 491", che
     * non è quello che dice.
     *
     * <p>Ritagliato sul blocco a tre righe: la carta nomina {@code targets().kcal()} anche nella
     * forma senza spesa, venti righe più su, e un {@code contains} sul file sarebbe verde comunque.
     */
    @Test
    @DisplayName("the eating target sits beside what was eaten, not beside the net")
    void theTargetBelongsToTheIntake() throws IOException {
        String split = region("<span class=\"nutrition-kcal nutrition-kcal-split\".*?</span>\\s*</div>");

        int target = split.indexOf("targets().kcal()");
        int intake = split.indexOf("nutritionBalance.intakeKcal()");
        int net = split.indexOf("nutritionBalance.netKcal()");

        assertThat(net).as("il netto e' nel blocco").isGreaterThan(-1);
        assertThat(intake).as("le assunte sono nel blocco").isGreaterThan(-1);
        assertThat(target)
                .as("il bersaglio segue le assunte e non il netto")
                .isGreaterThan(intake);
    }

    /**
     * Le etichette al bordo sinistro, le cifre su una sola riga verticale più a destra: <i>"le
     * scritte allineate al bordo sx del box, i numeri come se ci fosse una linea invisibile"</i>.
     *
     * <p>Sono due colonne condivise da tutte le righe, e questo è ciò che una griglia fa e tre
     * righe indipendenti no. La percentuale è il punto: a colonne dimensionate sul contenuto la
     * riga di mezzo si sposterebbe da un giorno all'altro, perché a deciderla sarebbe la cifra più
     * lunga di quel giorno.
     */
    @Test
    @DisplayName("the figures share one vertical line, set by a percentage and not by their width")
    void theFiguresShareOneLine() throws IOException {
        String rule = cssRule(".nutrition-kcal-split");

        assertThat(rule).as("e' una griglia e non tre righe indipendenti").contains("display: grid");
        assertThat(rule)
                .as("la prima colonna e' una percentuale della carta, non la parola piu' lunga")
                .containsPattern("grid-template-columns:\\s*\\d{2}%");
        assertThat(rule)
                .as("la seconda colonna deve poter scendere sotto al proprio contenuto, o la carta"
                        + " esce dal bordo e body { overflow-x: clip } la taglia senza dirlo")
                .contains("minmax(0, 1fr)");
    }

    private static String read() throws IOException {
        return Files.readString(CARD, StandardCharsets.UTF_8);
    }

    /** Il pezzo di pagina di cui questo test parla, e non la pagina. */
    private static String region(String around) throws IOException {
        Matcher matcher = Pattern.compile(around, Pattern.DOTALL).matcher(read());
        assertThat(matcher.find()).as("il ritaglio %s non trova piu' niente", around).isTrue();
        return matcher.group();
    }

    /**
     * Una regola del foglio di stile, dalla graffa aperta alla prima chiusa dopo di essa.
     *
     * <p><b>Commenti via per primi.</b> Il commento dentro a questa regola cita, per spiegare
     * perche' la seconda colonna deve potersi stringere, una graffa chiusa di un'altra regola: un
     * ritaglio che si ferma alla prima graffa chiusa prende mezzo commento e nessuna dichiarazione.
     * E' successo scrivendo questo test, ed e' la decima volta che succede in questo progetto -
     * CLAUDE.md lo elenca con la stessa forma esatta, un test che taglia una regola CSS al primo
     * "}" trovato dentro al proprio commento.
     */
    private static String cssRule(String selector) throws IOException {
        String sheet = Files.readString(
                Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", " ");
        // Il selettore da SOLO, a inizio riga: ".nutrition-kcal-split {" sta anche dentro a
        // ".nutrition-head-split .nutrition-kcal-split {", che e' un'altra regola e non dice
        // niente di quello che questo test controlla. E' l'inciampo di casa - un nome trovato
        // dentro a un nome piu' lungo - e qui fa passare il test sulla regola sbagliata.
        int start = sheet.indexOf("\n" + selector + " {") + 1;
        assertThat(start).as("la regola %s non c'e' piu'", selector).isGreaterThan(0);
        return sheet.substring(start, sheet.indexOf('}', start));
    }
}
