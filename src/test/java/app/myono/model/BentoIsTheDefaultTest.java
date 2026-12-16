package app.myono.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bento per tutti (Luca, 16/12: «imposta bento come stile predefinito per tutti, chi era galassia viene portato
 * automaticamente a bento»). Lo stile di chi non ha una scelta valida - le pagine prima dell'accesso, quelle d'errore, un valore
 * sconosciuto - è Bento; Galassia resta una scelta del profilo. Le righe di oggi le porta a Bento la V294; dal 28/11 era
 * Galassia (V260).
 */
class BentoIsTheDefaultTest {

    @Test
    @DisplayName("senza una scelta valida lo stile è Bento, e Galassia si sceglie")
    void bentoUnlessChosen() {
        assertThat(LookStyle.DEFAULT).isEqualTo(LookStyle.BENTO);
        assertThat(LookStyle.fromIdOrDefault(null)).isEqualTo(LookStyle.BENTO);
        assertThat(LookStyle.fromIdOrDefault("qualcosa")).isEqualTo(LookStyle.BENTO);
        assertThat(LookStyle.fromIdOrDefault("galassia")).isEqualTo(LookStyle.GALASSIA);
    }
}
