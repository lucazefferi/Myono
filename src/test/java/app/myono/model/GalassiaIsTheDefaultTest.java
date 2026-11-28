package app.myono.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Galassia per tutti (Davide, 28/11: «Imposta per tutti tassativamente stile tema di default galassia. E poi il Bento semmai
 * se lo mettono loro»). Lo stile di chi non ha una scelta valida - le pagine prima dell'accesso, quelle d'errore, un valore
 * sconosciuto - è Galassia; Bento resta una scelta del profilo. Le righe di oggi le porta a Galassia la V259.
 */
class GalassiaIsTheDefaultTest {

    @Test
    @DisplayName("senza una scelta valida lo stile è Galassia, e Bento si sceglie")
    void galassiaUnlessChosen() {
        assertThat(LookStyle.DEFAULT).isEqualTo(LookStyle.GALASSIA);
        assertThat(LookStyle.fromIdOrDefault(null)).isEqualTo(LookStyle.GALASSIA);
        assertThat(LookStyle.fromIdOrDefault("qualcosa")).isEqualTo(LookStyle.GALASSIA);
        assertThat(LookStyle.fromIdOrDefault("bento")).isEqualTo(LookStyle.BENTO);
    }
}
