package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il modulo di un piano di più discipline rifiuta quello che non sa leggere, e lo dice con un null (13/11): una
 * disciplina mancante si controllava prendendo il NullPointerException di {@code valueOf}, che avrebbe nascosto anche un
 * errore vero (SpotBugs DCN_NULLPOINTER_EXCEPTION).
 */
class AMixedPlanFormRefusesWhatItCannotReadTest {

    @Test
    @DisplayName("una disciplina mancante o sconosciuta: null, cioè «rifiuta con la frase»")
    void aMissingOrUnknownSportIsRefused() {
        assertThat(DisciplineMix.fromForm(Arrays.asList("RUNNING", null), sport -> "2")).isNull();
        assertThat(DisciplineMix.fromForm(java.util.List.of("NON_ESISTE"), sport -> "2")).isNull();
    }
}
