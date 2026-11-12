package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un valore di un referto si legge come lo scrive un laboratorio, e «basso» e «alto» li dice il suo riferimento (25/10).
 */
class ALabValueIsReadAsWrittenTest {

    @Test
    @DisplayName("la virgola e il punto valgono tutti e due; con tutti e due il punto è delle migliaia")
    void commaAndDotAreBothDecimals() {
        assertThat(LabLine.parse("14,2")).isEqualByComparingTo("14.2");
        assertThat(LabLine.parse("14.2")).isEqualByComparingTo("14.2");
        assertThat(LabLine.parse(" 1.234,5 ")).isEqualByComparingTo("1234.5");
        assertThat(LabLine.parse("250000")).isEqualByComparingTo("250000");
        assertThat(LabLine.parse("0,0001")).isEqualByComparingTo("0.0001");
    }

    @Test
    @DisplayName("quello che non è un numero di laboratorio è nullo: il segno, le lettere, troppe cifre")
    void whatIsNotAValueIsNull() {
        assertThat(LabLine.parse("-3")).isNull();
        assertThat(LabLine.parse("negativo")).isNull();
        assertThat(LabLine.parse("1e9")).isNull();
        assertThat(LabLine.parse("123456789")).as("nove cifre non stanno in NUMERIC(12, 4)").isNull();
        assertThat(LabLine.parse("1,23456")).as("cinque decimali nemmeno").isNull();
        assertThat(LabLine.parse("1".repeat(40))).isNull();
        assertThat(LabLine.parse("")).isNull();
        assertThat(LabLine.parse(null)).isNull();
    }

    @Test
    @DisplayName("un risultato «< 1,0» si legge con il suo segno, e si giudica sul suo numero")
    void aResultBelowTheScaleKeepsItsSign() {
        // Il cortisolo «< 1.0 ug/dl» di un referto del 29/09 (25/10): la lettura lo lasciava fuori, e spariva.
        assertThat(LabLine.parse("< 1,0")).isEqualByComparingTo("1");
        assertThat(LabLine.qualifierOf("< 1,0")).isEqualTo("<");
        assertThat(LabLine.qualifierOf(">90")).isEqualTo(">");
        assertThat(LabLine.qualifierOf("≤ 0,5")).isEqualTo("<");
        assertThat(LabLine.qualifierOf("14,2")).isNull();
        LabLine cortisol = new LabLine("cortisol", "Cortisolo", new BigDecimal("1.0"), "ug/dl", new BigDecimal("3.7"),
                new BigDecimal("19.4"), "<");
        assertThat(cortisol.valueLabel(Locale.ITALIAN)).isEqualTo("< 1");
        assertThat(cortisol.flag()).isEqualTo(LabLine.Flag.LOW);
    }

    @Test
    @DisplayName("basso, alto, nei limiti e senza riferimento, dal riferimento del referto e da nient'altro")
    void theFlagComesFromTheLabsRange() {
        assertThat(line("28", "30", "400").flag()).isEqualTo(LabLine.Flag.LOW);
        assertThat(line("420", "30", "400").flag()).isEqualTo(LabLine.Flag.HIGH);
        assertThat(line("30", "30", "400").flag()).as("l'estremo è dentro").isEqualTo(LabLine.Flag.IN_RANGE);
        assertThat(line("212", null, "200").flag()).as("< 200").isEqualTo(LabLine.Flag.HIGH);
        assertThat(line("55", "40", null).flag()).as("> 40").isEqualTo(LabLine.Flag.IN_RANGE);
        assertThat(line("88", null, null).flag()).isEqualTo(LabLine.Flag.NO_RANGE);
        assertThat(LabLine.Flag.LOW.out()).isTrue();
        assertThat(LabLine.Flag.NO_RANGE.out()).isFalse();
    }

    @Test
    @DisplayName("si scrive con la virgola della lingua, senza zeri in fondo, e il riferimento come sul referto")
    void itIsWrittenInTheAthletesLanguage() {
        assertThat(line("14.2000", "13.5", "17.5").valueLabel(Locale.ITALIAN)).isEqualTo("14,2");
        assertThat(line("14.2000", "13.5", "17.5").valueLabel(Locale.ENGLISH)).isEqualTo("14.2");
        assertThat(line("14.2", "13.5", "17.5").rangeLabel(Locale.ITALIAN)).isEqualTo("13,5–17,5");
        assertThat(line("212", null, "200").rangeLabel(Locale.ITALIAN)).isEqualTo("< 200");
        assertThat(line("55", "40", null).rangeLabel(Locale.ITALIAN)).isEqualTo("> 40");
        assertThat(line("88", null, null).rangeLabel(Locale.ITALIAN)).isEmpty();
        assertThat(line("100.000", null, null).valueLabel(Locale.ITALIAN)).isEqualTo("100");
    }

    private static LabLine line(String value, String low, String high) {
        return new LabLine("x", "X", new BigDecimal(value), "u", low == null ? null : new BigDecimal(low),
                high == null ? null : new BigDecimal(high));
    }
}
