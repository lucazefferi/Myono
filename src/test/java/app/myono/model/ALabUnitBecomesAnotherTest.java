package app.myono.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le conversioni fra le unità di un esame (25/10, il testosterone di giugno in ng/mL e quello di settembre in nmol/L su
 * due grafici). Ogni fattore si prova con un valore di riferimento noto, dalle tabelle di conversione dei laboratori.
 */
class ALabUnitBecomesAnotherTest {

    private static double to(String key, String value, String from, String target) {
        Optional<BigDecimal> converted = LabUnits.convert(key, new BigDecimal(value), from, target);
        assertThat(converted).as("%s %s %s → %s", key, value, from, target).isPresent();
        return converted.get().doubleValue();
    }

    @Test
    @DisplayName("massa e moli, con la massa molare dell'esame: testosterone, glicemia, colesterolo, vitamina D e gli altri")
    void massAndMolesMeetThroughTheMolarMass() {
        assertThat(to("testosterone", "3.61", "ng/mL", "nmol/L")).as("1 ng/mL = 3,467 nmol/L").isCloseTo(12.52, within(0.01));
        assertThat(to("testosterone", "14.11", "nmol/L", "ng/mL")).isCloseTo(4.07, within(0.01));
        assertThat(to("glucose", "88", "mg/dL", "mmol/L")).isCloseTo(4.88, within(0.01));
        assertThat(to("cholesterol", "200", "mg/dL", "mmol/L")).isCloseTo(5.17, within(0.01));
        assertThat(to("hdl", "50", "mg/dL", "mmol/L")).isCloseTo(1.29, within(0.01));
        assertThat(to("triglycerides", "150", "mg/dL", "mmol/L")).isCloseTo(1.69, within(0.01));
        assertThat(to("creatinine", "1", "mg/dL", "µmol/L")).isCloseTo(88.4, within(0.1));
        assertThat(to("vitamin-d", "20", "ng/mL", "nmol/L")).isCloseTo(49.9, within(0.1));
        assertThat(to("iron", "100", "µg/dL", "µmol/L")).isCloseTo(17.9, within(0.1));
        assertThat(to("cortisol", "10", "µg/dL", "nmol/L")).isCloseTo(275.9, within(0.5));
        assertThat(to("cortisol", "283.3", "ng/mL", "nmol/L")).isCloseTo(781.6, within(0.5));
        assertThat(to("vitamin-b12", "400", "pg/mL", "pmol/L")).isCloseTo(295.1, within(0.5));
        assertThat(to("hemoglobin", "14", "g/dL", "mmol/L")).isCloseTo(8.69, within(0.01));
        assertThat(to("uric-acid", "5", "mg/dL", "µmol/L")).isCloseTo(297.4, within(0.5));
        assertThat(to("ft4", "1.2", "ng/dL", "pmol/L")).isCloseTo(15.4, within(0.1));
    }

    @Test
    @DisplayName("la stessa quantità con altri prefissi: ng/mL e µg/L sono uguali, g/dL è dieci volte g/L")
    void prefixesAreOnlyScale() {
        assertThat(to("ferritin", "28", "ng/mL", "µg/L")).isCloseTo(28, within(1e-9));
        assertThat(to("hemoglobin", "14.2", "g/dL", "g/L")).isCloseTo(142, within(1e-9));
        assertThat(to("x-omocisteina", "11.2", "µmol/L", "nmol/mL")).as("anche fuori catalogo").isCloseTo(11.2, within(1e-9));
        assertThat(to("insulin", "8", "µU/mL", "mU/L")).isCloseTo(8, within(1e-9));
        assertThat(to("hba1c", "6", "%", "mmol/mol")).as("la retta dell'IFCC").isCloseTo(42.1, within(0.1));
        assertThat(to("hba1c", "42", "mmol/mol", "%")).isCloseTo(6.0, within(0.05));
    }

    @Test
    @DisplayName("la stessa unità scritta in un altro modo è la stessa unità")
    void theSameUnitWrittenDifferently() {
        assertThat(LabUnits.same("UI/L", "U/l")).isTrue();
        assertThat(LabUnits.same("mcg/dL", "µg/dl")).isTrue();
        assertThat(LabUnits.same("μmol/L", "umol/l")).isTrue();
        assertThat(LabUnits.same(" ng/mL ", "NG/ML")).isTrue();
        assertThat(LabUnits.same("ng/mL", "nmol/L")).isFalse();
        assertThat(LabUnits.same(null, "")).isTrue();
    }

    @Test
    @DisplayName("i conteggi delle cellule: x10^6/µl e 10^12/L sono la stessa cosa, scritti in tutti i modi dei referti")
    void cellCountsAreScale() {
        assertThat(LabUnits.same("x10^6/ul", "10^6/µL")).as("i globuli rossi di due referti").isTrue();
        assertThat(LabUnits.same("X10^3/ul", "x 10^3/µl")).isTrue();
        assertThat(LabUnits.same("10*3/uL", "10^3/µL")).isTrue();
        assertThat(LabUnits.same("x10^3/mm3", "10^3/µL")).as("il millimetro cubo è il microlitro").isTrue();
        assertThat(to("red-cells", "4.95", "x10^6/ul", "10^12/L")).isCloseTo(4.95, within(1e-9));
        assertThat(to("platelets", "230", "X10^3/ul", "x10^9/L")).isCloseTo(230, within(1e-9));
        assertThat(to("white-cells", "5950", "/µl", "x10^3/ul")).isCloseTo(5.95, within(1e-9));
        assertThat(to("white-cells", "5.95", "10^3/µl", "/mm3")).isCloseTo(5950, within(1e-6));
        assertThat(LabUnits.convert("platelets", BigDecimal.ONE, "10^3/µL", "g/L")).as("un conteggio non è una massa")
                .isEmpty();
    }

    @Test
    @DisplayName("quello che non si sa convertire non si converte")
    void whatCannotBeConvertedIsNot() {
        assertThat(LabUnits.convert("x-omocisteina", BigDecimal.ONE, "mg/L", "µmol/L"))
                .as("fuori catalogo non c'è la massa molare").isEmpty();
        assertThat(LabUnits.convert("ck", BigDecimal.ONE, "U/L", "µg/L")).as("un'attività non è una massa").isEmpty();
        assertThat(LabUnits.convert("hematocrit", BigDecimal.ONE, "%", "L/L")).isEmpty();
        assertThat(LabUnits.convert("ferritin", null, "ng/mL", "µg/L")).isEmpty();
    }
}
