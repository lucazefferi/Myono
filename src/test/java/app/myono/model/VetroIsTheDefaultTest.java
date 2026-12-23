package app.myono.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Vetro per tutti (Luca, 23/12: «imposta vetro come tema predefinito»). Lo stile di chi non ha una scelta valida - le pagine prima
 * dell'accesso, quelle d'errore, un valore sconosciuto - è Vetro, che si scrive {@code galassia}; Bento resta una scelta del menu.
 * Le righe di oggi le porta a Vetro la V299; dal 16/12 era Bento (V294).
 */
class VetroIsTheDefaultTest {

    @Test
    @DisplayName("senza una scelta valida lo stile è Vetro, e Bento si sceglie")
    void vetroUnlessChosen() {
        assertThat(LookStyle.DEFAULT).isEqualTo(LookStyle.GALASSIA);
        assertThat(LookStyle.fromIdOrDefault(null)).isEqualTo(LookStyle.GALASSIA);
        assertThat(LookStyle.fromIdOrDefault("qualcosa")).isEqualTo(LookStyle.GALASSIA);
        assertThat(LookStyle.fromIdOrDefault("bento")).isEqualTo(LookStyle.BENTO);
    }
}
