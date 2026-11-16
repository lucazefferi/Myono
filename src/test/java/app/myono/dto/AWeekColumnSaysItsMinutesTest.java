package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.SportType;

/**
 * La riga corta sotto la sagoma nelle colonne della settimana («Riorganizza», la carta della proposta in chat): una palestra
 * di 65 minuti si leggeva «1h5», che sembra un'ora e mezza scritta male (16/11, Luca: «Correggi le colonne della
 * settimana»). I minuti dopo l'ora hanno sempre due cifre, come in ogni altra durata dell'app («1h05», il sonno «7h 05m»).
 */
class AWeekColumnSaysItsMinutesTest {

    private static String label(Integer minutes) {
        return new AdaptedWeek.Item(SportType.STRENGTH, null, minutes, null, false, false).label(Locale.ITALIAN);
    }

    @Test
    @DisplayName("65 minuti sono «1h05», 90 «1h30», 60 «1h», 45 «45′»")
    void theMinutesAfterTheHourHaveTwoDigits() {
        assertThat(label(65)).isEqualTo("1h05");
        assertThat(label(125)).isEqualTo("2h05");
        assertThat(label(90)).isEqualTo("1h30");
        assertThat(label(60)).isEqualTo("1h");
        assertThat(label(45)).isEqualTo("45′");
    }

    @Test
    @DisplayName("i km vincono sui minuti, e una seduta senza misura non scrive niente")
    void kilometresComeFirst() {
        assertThat(new AdaptedWeek.Item(SportType.RUNNING, new BigDecimal("9.5"), 50, null, false, false)
                .label(Locale.ITALIAN)).isEqualTo("9,5 km");
        assertThat(label(null)).isEmpty();
    }
}
