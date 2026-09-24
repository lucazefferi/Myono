package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un carico o un recupero fuori scala non arriva al database.
 *
 * <p>Giro 3 dello scan (C-01 dello schema). Il campo del peso di una serie si salva da solo uscendo
 * dal campo, e quel salvataggio parte dall'{@code <input>}: il browser i suoi {@code min} e
 * {@code max} li guarda solo quando invia un modulo. In palestra «102,5» diventa «1025», il server
 * lo passava com'era, il vincolo della colonna lo rifiutava e tutto l'esercizio rispondeva 500 - in
 * silenzio, e finché il numero restava lì nessuna serie di quell'esercizio si salvava più. I limiti
 * sono quelli del costruttore delle schede, scritti una volta sola.
 */
class ANumberOutOfScaleIsNotWrittenTest {

    private static final UUID SET = UUID.randomUUID();

    private static SetFields parsed(String weight, String rest) {
        return SetFields.parse(Map.of("weight-" + SET, weight, "rest-" + SET, rest)).get(SET);
    }

    @Test
    @DisplayName("1025 kg, -5 kg, 5000 secondi e -1 secondo non si scrivono")
    void outOfScaleIsNotWritten() {
        assertThat(parsed("1025", "5000").weightKg()).isNull();
        assertThat(parsed("1025", "5000").restSeconds()).isNull();
        assertThat(parsed("-5", "-1").weightKg()).isNull();
        assertThat(parsed("-5", "-1").restSeconds()).isNull();
    }

    @Test
    @DisplayName("102,5 kg e 90 secondi sì, e il limite stesso anche")
    void inScaleIsWritten() {
        assertThat(parsed("102,5", "90").weightKg()).isEqualByComparingTo(new BigDecimal("102.5"));
        assertThat(parsed("102,5", "90").restSeconds()).isEqualTo((short) 90);
        assertThat(parsed("1000", "3600").weightKg()).isEqualByComparingTo(new BigDecimal("1000"));
        assertThat(parsed("1000", "3600").restSeconds()).isEqualTo((short) 3600);
    }
}
