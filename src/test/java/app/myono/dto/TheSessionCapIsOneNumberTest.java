package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.SportType;

/**
 * Le sedute a settimana arrivano a 18, e lo dicono tutti con lo stesso numero (25/10, Luca: <i>«Valore massimo 18»</i>).
 *
 * <p>Era 21, scritto a mano tre volte: nel modulo di «Obiettivi», nella configurazione guidata e nel coach, piu' il
 * {@code max} del campo e la frase del rifiuto. Ora e' {@link DisciplineChoice#MAX_WEEKLY_SESSIONS}, e qui si prova che
 * il server lo usa e che la frase dice lo stesso numero.
 */
class TheSessionCapIsOneNumberTest {

    private static Integer kept(int sessions) {
        DisciplineChoice choice = new DisciplineChoice(SportType.RUNNING);
        choice.setSelected(true);
        choice.setWeeklySessions(sessions);
        return choice.toDiscipline().weeklySessions();
    }

    @Test
    @DisplayName("18 sedute restano, 19 no")
    void eighteenIsTheMost() {
        assertThat(DisciplineChoice.MAX_WEEKLY_SESSIONS).isEqualTo(18);
        assertThat(kept(18)).isEqualTo(18);
        assertThat(kept(19)).isNull();
    }

    @Test
    @DisplayName("la frase del rifiuto dice lo stesso numero, nelle due lingue")
    void theRefusalSaysIt() throws IOException {
        String max = String.valueOf(DisciplineChoice.MAX_WEEKLY_SESSIONS);
        assertThat(Files.readString(Path.of("src/main/resources/messages_it.properties"), StandardCharsets.UTF_8))
                .contains("onboarding.sports.error.sessions=Scrivi quante sedute a settimana con un numero intero, da 0 a "
                        + max + ".");
        assertThat(Files.readString(Path.of("src/main/resources/messages.properties"), StandardCharsets.UTF_8))
                .contains("onboarding.sports.error.sessions=Write the sessions a week as a whole number, from 0 to "
                        + max + ".");
    }
}
