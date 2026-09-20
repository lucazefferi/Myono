package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Punti uniti da una linea, su un asse che non si muove.
 *
 * <p>Erano colonne alte quanto il posto della lettura fra la piu' leggera e la piu' pesante della
 * finestra, e con tre pesate dentro mezzo chilo disegnavano una colonna piena, una piu' alta e un
 * mozzicone: mezzo chilo che sembra un crollo. <i>"Non ha senso così, metti grafico a punti con
 * linea che li unisce e metti in scala da 0 a 100 con scarti di 20 kg"</i> — e poi, visto il
 * disegno: <i>"andamento peso fallo partire da 40 e scatti di 10"</i>, e infine
 * <i>"uno scarto da -15 kg a +15 kg del peso attuale"</i>, e infine <i>"anzi
 * ±10 kg con scarti da 2,5 kg"</i>, e infine <i>"limiti a ±5 kg con intervalli da 2 kg"</i>. Ogni volta lo stesso difetto in forma piu' piccola: spazio vuoto
 * sotto la linea che schiaccia i punti in cima. Adesso l'asse segue l'atleta.
 *
 * <p>Quello che questi controlli tengono fermo e' la parte che un ritocco successivo romperebbe in
 * silenzio: che l'asse resti quello dichiarato, che le coordinate siano scrivibili dentro un
 * attributo SVG, e che una pesata sola non venga unita a se stessa.
 */
class WeightChartTest {

    private static final LocalDate DAY = LocalDate.of(2026, 8, 20);

    private static WeightChart of(String... kilos) {
        return withTarget(null, kilos);
    }

    private static WeightChart withTarget(String targetKg, String... kilos) {
        return WeightChart.of(
                java.util.stream.IntStream.range(0, kilos.length)
                        .mapToObj(DAY::plusDays).toList(),
                java.util.Arrays.stream(kilos).map(BigDecimal::new).toList(),
                targetKg == null ? null : new BigDecimal(targetKg));
    }

    /**
     * Cinque chili sopra e sotto la mediana, con una riga ogni due: cinque righe.
     *
     * <p>Le righe stanno a ±4 e non a ±5 perche' partono dalla mediana e vanno in fuori di due alla
     * volta: cosi' quella centrale cade sempre esattamente sulla mediana, e i limiti restano quelli
     * chiesti anche se non sono multipli del passo. Il chilo che avanza sopra e sotto e' aria, ed e'
     * anche cio' che tiene i punti staccati dal bordo del disegno.
     */
    @Test
    @DisplayName("l'asse sta cinque chili sopra e sotto il peso di adesso")
    void theAxisFollowsTheAthlete() {
        List<WeightChart.Grid> grid = of("82.0").grid();

        assertThat(grid).extracting(g -> g.kg().toPlainString())
                .containsExactly("86", "84", "82", "80", "78");
        assertThat(grid.get(2).kg().intValue())
                .as("la mediana cade esattamente sulla riga di mezzo")
                .isEqualTo(82);
        assertThat(Double.parseDouble(grid.get(0).y()))
                .as("la riga piu' alta e' quella con la y piu' piccola")
                .isLessThan(Double.parseDouble(grid.get(4).y()));
    }

    /**
     * L'etichetta si scrive nella lingua di chi guarda.
     *
     * <p>Con righe intere non si vede, ed e' proprio per questo che il numero resta un numero fino
     * all'ultimo: il passo e' gia' cambiato tre volte - 20, 10, 2,5, 2 - e a mezzo chilo di distanza
     * "77,5" e "77.5" sono due cose diverse per due atleti diversi.
     */
    @Test
    @DisplayName("l'etichetta si scrive nella lingua di chi guarda")
    void theRulesAreWrittenForWhoeverIsLooking() {
        List<WeightChart.Grid> grid = of("82.0").grid();

        assertThat(grid.get(2).kgLabel(Locale.ITALY)).isEqualTo("82");
        assertThat(new WeightChart.Grid(new java.math.BigDecimal("77.5"), "0")
                .kgLabel(Locale.ITALY)).isEqualTo("77,5");
        assertThat(new WeightChart.Grid(new java.math.BigDecimal("77.5"), "0")
                .kgLabel(Locale.UK)).isEqualTo("77.5");
    }

    /**
     * La mediana e' arrotondata ai cinque, ed e' questo a tenere fermo l'asse.
     *
     * <p>Su un arrotondamento al chilo l'asse si sposterebbe ogni volta che si spostano i numeri
     * della bilancia: la stessa settimana verrebbe disegnata contro righe diverse da una mattina
     * all'altra, e due schermate a un giorno di distanza non sarebbero confrontabili.
     */
    /**
     * A scatti di due, ed e' dovuto scendere con l'asse.
     *
     * <p>Era ai dieci, giusto per un asse largo trenta o venti chili e sbagliato per uno largo
     * dieci: chi pesa 84,9 avrebbe avuto mediana 80 e si sarebbe trovato sulla riga piu' alta del
     * proprio grafico, e un etto in piu' avrebbe ribaltato tutto il disegno a 85-95 mettendolo su
     * quella piu' bassa. Ai due l'atleta non e' mai a piu' di un chilo dal centro, l'asse si muove
     * comunque a scatti e non di continuo, e la mediana cade sempre su una riga.
     */
    @Test
    @DisplayName("la mediana si muove a scatti di due, non a ogni etto")
    void theMedianHoldsStill() {
        assertThat(of("82.6").grid().get(2).kg().intValue()).isEqualTo(82);
        assertThat(of("82.9").grid().get(2).kg().intValue())
                .as("tre etti in piu' e l'asse non si e' mosso")
                .isEqualTo(82);
        assertThat(of("84.9").grid().get(2).kg().intValue())
                .as("e chi sta a 84,9 e' al centro del proprio grafico, non sul bordo")
                .isEqualTo(84);
    }

    /** Costruito sull'ultima pesata, non sulla prima: e' li' che l'atleta si trova adesso. */
    @Test
    @DisplayName("l'asse e' centrato sulla pesata piu' recente")
    void theAxisIsBuiltOnTheNewestReading() {
        assertThat(of("95.0", "90.0", "72.2").grid().get(2).kg().intValue()).isEqualTo(72);
    }

    /**
     * Mezzo chilo resta mezzo chilo.
     *
     * <p>E' il difetto che ha fatto nascere la modifica: con l'asse mobile, 82,6 e 83,1 stavano uno
     * in cima e uno in fondo al disegno. Su 0-100 distano meno di un pixel per unita' di viewBox.
     */
    @Test
    @DisplayName("mezzo chilo non diventa un crollo")
    void halfAKiloLooksLikeHalfAKilo() {
        List<WeightChart.Dot> dots = of("83.1", "82.9", "82.6").dots();

        double alta = Double.parseDouble(dots.get(0).cy());
        double bassa = Double.parseDouble(dots.get(2).cy());

        assertThat(bassa - alta)
                .as("mezzo chilo su un asse di dieci vale cinque per cento dell'altezza: "
                        + "visibile, e non un crollo")
                .isBetween(3.0, 8.0);
    }

    /** Una pesata e' una misura, due sono una linea. */
    @Test
    @DisplayName("un solo punto non viene unito a niente")
    void oneReadingIsNotALine() {
        WeightChart uno = of("82.6");

        assertThat(uno.dots()).hasSize(1);
        assertThat(uno.line()).isEmpty();
        assertThat(of("82.6", "82.1").line())
                .as("da due in su la linea c'e', ed e' una CURVA: \"tutti i grafici periodizzati"
                        + " in app devono avere andamento tangenziale curvo, non a linee rette\"."
                        + " Monotona, quindi fra due pesate non disegna un peso che non e' mai"
                        + " stato sulla bilancia - quello lo tiene fermo SmoothPathTest")
                .startsWith("M ")
                .contains(" C ");
    }

    /**
     * Le coordinate finiscono dentro un attributo, e un attributo non sa cosa sia una virgola
     * decimale: con la virgola italiana "82,60" dentro un comando del percorso il disegno si
     * spezzerebbe in due numeri dove ce n'era uno.
     */
    @Test
    @DisplayName("le coordinate usano il punto, qualunque sia la lingua di chi guarda")
    void coordinatesAreWrittenForTheAttributeAndNotForAReader() {
        WeightChart chart = of("82.6", "81.4", "80.2");

        for (WeightChart.Dot dot : chart.dots()) {
            assertThat(dot.cx()).matches("-?\\d+\\.\\d\\d");
            assertThat(dot.cy()).matches("-?\\d+\\.\\d\\d");
        }
        assertThat(chart.line())
                .as("nessuna virgola nel percorso, e una cubica per intervallo: tre pesate,"
                        + " due tratti")
                .doesNotContain(",");
        assertThat(chart.line().split("C", -1))
                .as("due tratti")
                .hasSize(3);
    }

    /**
     * Fuori dall'asse il punto si appoggia alla riga piu' vicina.
     *
     * <p>Con un asse largo trenta chili e' un caso che capita davvero: chi ne ha persi venti da
     * quando e' cominciata la finestra ha la prima pesata sopra il limite alto. Non e' un dato
     * nascosto - la cifra esatta e' stampata sopra al disegno - e' il disegno che non puo' uscire
     * dal proprio riquadro, altrimenti la linea verrebbe tagliata via e sembrerebbe interrotta.
     */
    @Test
    @DisplayName("fuori dall'asse il punto si appoggia alla riga piu' vicina")
    void aReadingOutsideTheAxisSitsOnTheNearestRule() {
        WeightChart sceso = of("112.0", "80.0");

        assertThat(Double.parseDouble(sceso.dots().get(0).cy()))
                .as("centododici contro un asse 75-85: sta al bordo alto, sopra la riga piu' alta")
                .isLessThan(Double.parseDouble(sceso.grid().get(0).y()));

        WeightChart salito = of("40.0", "80.0");
        assertThat(Double.parseDouble(salito.dots().get(0).cy()))
                .as("e quaranta sta al bordo basso, sotto la riga piu' bassa")
                .isGreaterThan(Double.parseDouble(salito.grid().get(4).y()));
    }

    /**
     * Ogni punto sa quando accendersi, in ventesimi della corsa della linea.
     *
     * <p>Il ritardo e' una classe e non uno stile in linea, perche' la Content-Security Policy non
     * ammette il secondo. Il primo punto si accende alla partenza e l'ultimo all'arrivo: se non
     * fosse cosi', la linea arriverebbe in fondo a un punto che non c'e' ancora.
     */
    @Test
    @DisplayName("il primo punto si accende alla partenza, l'ultimo all'arrivo")
    void everyDotKnowsWhenTheLineReachesIt() {
        List<WeightChart.Dot> dots = of("83.0", "82.8", "82.7", "82.6", "82.5").dots();

        assertThat(dots).extracting(WeightChart.Dot::lightsAt)
                .containsExactly("lights-0", "lights-25", "lights-50", "lights-75", "lights-100");
        assertThat(of("82.6").dots().get(0).lightsAt())
                .as("una pesata sola non aspetta niente: non c'e' nessuna linea che la raggiunga")
                .isEqualTo("lights-0");
    }

    /**
     * Senza pesate non c'e' nemmeno l'asse.
     *
     * <p>L'asse e' costruito intorno al peso di adesso, e senza una lettura non esiste un "adesso"
     * su cui centrarlo: sette righe attorno a un peso che nessuno ha inserito sarebbero arredamento.
     * La carta ha gia' la sua frase per quel caso.
     */
    /**
     * La riga dell'obiettivo si disegna solo dove l'obiettivo si vede.
     *
     * <p>Fuori dai venti chili dell'asse sarebbe una riga schiacciata contro un bordo, e una riga
     * su un bordo dice "l'obiettivo e' da quella parte", che e' un'affermazione sulla distanza e non
     * un disegno di dov'e'. Chi ne ha trenta da perdere ha la cifra scritta sopra al grafico, in
     * chilogrammi, che e' il modo giusto di dire una distanza che nel disegno non ci sta.
     */
    @Test
    @DisplayName("l'obiettivo si disegna solo se cade dentro all'asse")
    void theTargetIsDrawnOnlyWhenItIsOnTheChart() {
        WeightChart dentro = withTarget("81.0", "83.0", "82.6");

        assertThat(dentro.hasTarget()).isTrue();
        assertThat(Double.parseDouble(dentro.targetY()))
                .as("fra la riga degli 80 e quella degli 82, dove cade 81")
                .isBetween(Double.parseDouble(dentro.grid().get(2).y()),
                        Double.parseDouble(dentro.grid().get(3).y()));

        assertThat(withTarget("70.0", "83.0", "82.6").hasTarget())
                .as("settanta contro un asse 77-87: non si disegna")
                .isFalse();
        assertThat(of("83.0", "82.6").hasTarget())
                .as("e senza obiettivo non c'e' niente da disegnare")
                .isFalse();
    }

    @Test
    @DisplayName("nessuna pesata: nessun punto e nessun asse")
    void noReadingsMeansNoChartAtAll() {
        WeightChart vuoto = WeightChart.of(List.of(), List.of(), null);

        assertThat(vuoto.isEmpty()).isTrue();
        assertThat(vuoto.line()).isEmpty();
        assertThat(vuoto.grid()).isEmpty();
    }
}
