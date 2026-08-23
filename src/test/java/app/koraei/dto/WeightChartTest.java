package app.koraei.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Punti uniti da una linea, su un asse che non si muove.
 *
 * <p>Erano colonne alte quanto il posto della lettura fra la piu' leggera e la piu' pesante della
 * finestra, e con tre pesate dentro mezzo chilo disegnavano una colonna piena, una piu' alta e un
 * mozzicone: mezzo chilo che sembra un crollo. <i>"Non ha senso così, metti grafico a punti con
 * linea che li unisce e metti in scala da 0 a 100 con scarti di 20 kg"</i> — e poi, visto il
 * disegno: <i>"andamento peso fallo partire da 40 e scatti di 10"</i>. Nought e' un peso che nessuno
 * ha, e quaranta chili di spazio vuoto sotto la linea spingevano i punti nel terzo alto.
 *
 * <p>Quello che questi controlli tengono fermo e' la parte che un ritocco successivo romperebbe in
 * silenzio: che l'asse resti quello dichiarato, che le coordinate siano scrivibili dentro un
 * attributo SVG, e che una pesata sola non venga unita a se stessa.
 */
class WeightChartTest {

    private static final LocalDate DAY = LocalDate.of(2026, 8, 20);

    private static WeightChart of(String... kilos) {
        return WeightChart.of(
                java.util.stream.IntStream.range(0, kilos.length)
                        .mapToObj(DAY::plusDays).toList(),
                java.util.Arrays.stream(kilos).map(BigDecimal::new).toList());
    }

    /** Sette righe, da cento a quaranta, ogni dieci: e' l'asse che e' stato chiesto. */
    @Test
    @DisplayName("l'asse va da 40 a 100 con una riga ogni 10 kg")
    void theAxisIsTheOneThatWasAskedFor() {
        List<WeightChart.Grid> grid = of("82.6").grid();

        assertThat(grid).extracting(WeightChart.Grid::kg)
                .containsExactly(100, 90, 80, 70, 60, 50, 40);
        assertThat(Double.parseDouble(grid.get(0).y()))
                .as("la riga dei cento e' quella piu' in alto, cioe' con la y piu' piccola")
                .isLessThan(Double.parseDouble(grid.get(6).y()));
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
                .as("mezzo chilo su un asse di sessanta vale poco meno dell'uno per cento "
                        + "dell'altezza: visibile, e non un crollo")
                .isBetween(0.4, 2.0);
    }

    /** Una pesata e' una misura, due sono una linea. */
    @Test
    @DisplayName("un solo punto non viene unito a niente")
    void oneReadingIsNotALine() {
        WeightChart uno = of("82.6");

        assertThat(uno.dots()).hasSize(1);
        assertThat(uno.line()).isEmpty();
        assertThat(of("82.6", "82.1").line())
                .as("da due in su la spezzata c'e', ed e' una coppia per punto")
                .contains(" ")
                .contains(",");
    }

    /**
     * Le coordinate finiscono dentro un attributo, e un attributo non sa cosa sia una virgola
     * decimale: con la virgola italiana "82,60" dentro un punto della polilinea sarebbero due punti.
     */
    @Test
    @DisplayName("le coordinate usano il punto, qualunque sia la lingua di chi guarda")
    void coordinatesAreWrittenForTheAttributeAndNotForAReader() {
        WeightChart chart = of("82.6", "81.4", "80.2");

        for (WeightChart.Dot dot : chart.dots()) {
            assertThat(dot.cx()).matches("-?\\d+\\.\\d\\d");
            assertThat(dot.cy()).matches("-?\\d+\\.\\d\\d");
        }
        assertThat(chart.line().split(" ")).hasSize(3);
    }

    /**
     * Sopra i cento chili il punto si ferma sulla riga in cima.
     *
     * <p>Non e' un dato nascosto: la cifra esatta e' stampata sopra al disegno. E' il disegno che
     * non puo' uscire dal proprio riquadro, altrimenti la linea verrebbe tagliata via e sembrerebbe
     * interrotta.
     */
    @Test
    @DisplayName("oltre l'asse il punto si appoggia alla riga dei cento")
    void aReadingAboveTheAxisSitsOnTheTopRule() {
        WeightChart oltre = of("112.0");

        assertThat(oltre.dots().get(0).cy()).isEqualTo(oltre.grid().get(0).y());
    }

    /**
     * E sotto l'asse, alla riga in fondo.
     *
     * <p>Il vincolo del database accetta da venticinque chili in su, quindi qualcuno sotto i quaranta
     * esiste sulla carta. Il suo punto si appoggia alla riga dei quaranta invece di finire fuori dal
     * riquadro: una linea che si interrompe senza motivo e' peggio di una che tocca il fondo, e la
     * cifra vera e' scritta sopra al disegno.
     */
    @Test
    @DisplayName("sotto l'asse il punto si appoggia alla riga dei quaranta")
    void aReadingBelowTheAxisSitsOnTheBottomRule() {
        WeightChart sotto = of("32.0");

        assertThat(sotto.dots().get(0).cy()).isEqualTo(sotto.grid().get(6).y());
    }

    @Test
    @DisplayName("nessuna pesata: nessun punto, ma l'asse c'e' comunque")
    void noReadingsStillHasAnAxis() {
        WeightChart vuoto = WeightChart.of(List.of(), List.of());

        assertThat(vuoto.isEmpty()).isTrue();
        assertThat(vuoto.line()).isEmpty();
        assertThat(vuoto.grid()).hasSize(7);
    }
}
