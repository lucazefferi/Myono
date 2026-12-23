package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The dial of the condition on the Vetro home (22/12): the ticks lit up to the score, and the arc that ends with them. */
class ConditionDialTest {

    private static long lit(ConditionDial dial) {
        return dial.ticks().stream().filter(tick -> !tick.look().equals("is-off")).count();
    }

    @Test
    @DisplayName("le tacche si accendono fino al punteggio, e l'arco finisce lì")
    void litUpToTheScore() {
        assertThat(lit(new ConditionDial(50))).isEqualTo(30);
        assertThat(lit(new ConditionDial(100))).isEqualTo(60);
        assertThat(lit(new ConditionDial(0))).isZero();
        assertThat(new ConditionDial(50).end()).isEqualTo(180);
        assertThat(new ConditionDial(50).offset()).isCloseTo(new ConditionDial(50).length() / 2, within(1));
        assertThat(new ConditionDial(100).offset()).isZero();
    }

    @Test
    @DisplayName("il colore va dall'accento al dettaglio lungo tutto il giro, e una tacca su cinque è più lunga")
    void theColoursGoRound() {
        ConditionDial full = new ConditionDial(100);
        assertThat(full.ticks().get(0).look()).isEqualTo("is-0");
        assertThat(full.ticks().get(59).look()).isEqualTo("is-8");
        assertThat(full.ticks().stream().filter(ConditionDial.Tick::major)).hasSize(12);
        assertThat(full.ticks().get(15).angle()).isEqualTo(90);
    }

    @Test
    @DisplayName("senza un numero il quadrante è spento; un numero fuori scala si ferma ai bordi")
    void darkWithoutANumber() {
        assertThat(lit(new ConditionDial(null))).isZero();
        assertThat(new ConditionDial(null).offset()).isEqualTo(new ConditionDial(null).length());
        assertThat(new ConditionDial(140).end()).isEqualTo(360);
        assertThat(new ConditionDial(-5).end()).isZero();
    }
}
