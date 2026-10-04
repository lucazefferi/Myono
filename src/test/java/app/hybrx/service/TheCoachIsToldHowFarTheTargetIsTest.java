package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.WeightTrend;

/**
 * <b>Il coach riceve la distanza dall'obiettivo già calcolata</b> (04/10). Davide, 80 kg con l'obiettivo a 78, si è
 * letto in chat «sei a soli 0,5 kg dal tuo obiettivo di 78 kg»: il blocco del peso dava il peso e l'obiettivo e
 * lasciava la sottrazione al modello - contro la regola «do not make the model derive a number» - e l'unico «0.5 kg»
 * vicino era la soglia del rumore della regola subito sotto, che il modello ha copiato. Ora la distanza la scrive il
 * server, con il verso, e la soglia è scritta in parole.
 */
class TheCoachIsToldHowFarTheTargetIsTest {

    private static String blockFor(String weight, String target) {
        StringBuilder text = new StringBuilder();
        WeightTrendPrompt.appendTo(text, new WeightTrend(LocalDate.of(2026, 10, 4), new BigDecimal(weight), null,
                new BigDecimal("-1.2"), target == null ? null : new BigDecimal(target), 12));
        return text.toString();
    }

    @Test
    @DisplayName("80 kg con l'obiettivo a 78: «2.0 kg to lose», scritto dal server")
    void theDistanceIsGiven() {
        assertThat(blockFor("80.0", "78.0")).contains("their own target: 78.0 kg, 2.0 kg to lose to reach it");
        assertThat(blockFor("76.5", "78.0")).contains("their own target: 78.0 kg, 1.5 kg to gain to reach it");
        assertThat(blockFor("78.05", "78.0")).contains("their own target: 78.0 kg, already reached");
    }

    @Test
    @DisplayName("e nessun numero che si possa scambiare per una distanza: la soglia del rumore è in parole")
    void noStrayFigure() {
        String block = blockFor("80.0", "78.0");

        assertThat(block).doesNotContain("0.5 kg").contains("less than half a kilo over a week is noise");
        assertThat(block).contains("quote the distance to the target as written here");
    }
}
