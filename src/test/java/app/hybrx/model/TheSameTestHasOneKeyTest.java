package app.hybrx.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Lo stesso esame scritto da due laboratori in due modi ha la stessa chiave, e quindi un grafico solo (25/10): la
 * ferritina di un referto e la «FERRITINA SIERICA» di un altro. E un nome più lungo non prende la chiave di uno più
 * corto che ci sta dentro: «colesterolo HDL» non è il colesterolo totale, «emoglobina glicata» non è l'emoglobina.
 */
class TheSameTestHasOneKeyTest {

    @Test
    @DisplayName("i nomi dei laboratori, maiuscole, accenti e parentesi compresi, trovano la loro voce")
    void theNamesOfTheLabsFindTheirEntry() {
        assertThat(LabAnalyte.recognise("Ferritina")).contains(LabAnalyte.FERRITIN);
        assertThat(LabAnalyte.recognise("FERRITINA SIERICA")).contains(LabAnalyte.FERRITIN);
        assertThat(LabAnalyte.recognise("S-Ferritina")).contains(LabAnalyte.FERRITIN);
        assertThat(LabAnalyte.recognise("Ferritin")).contains(LabAnalyte.FERRITIN);
        assertThat(LabAnalyte.recognise("Glucosio (glicemia)")).contains(LabAnalyte.GLUCOSE);
        assertThat(LabAnalyte.recognise("CPK")).contains(LabAnalyte.CK);
        assertThat(LabAnalyte.recognise("Velocità di eritrosedimentazione")).contains(LabAnalyte.ESR);
        assertThat(LabAnalyte.recognise("25-OH Vitamina D")).contains(LabAnalyte.VITAMIN_D);
        assertThat(LabAnalyte.recognise("Ferro")).contains(LabAnalyte.IRON);
    }

    @Test
    @DisplayName("vince il nome più lungo, e un nome corto vale solo intero")
    void theLongestNameWins() {
        assertThat(LabAnalyte.recognise("Colesterolo HDL")).contains(LabAnalyte.HDL);
        assertThat(LabAnalyte.recognise("Colesterolo LDL calcolato")).contains(LabAnalyte.LDL);
        assertThat(LabAnalyte.recognise("Colesterolo")).contains(LabAnalyte.CHOLESTEROL);
        assertThat(LabAnalyte.recognise("Emoglobina glicata (HbA1c)")).contains(LabAnalyte.HBA1C);
        assertThat(LabAnalyte.recognise("Emoglobina")).contains(LabAnalyte.HEMOGLOBIN);
        assertThat(LabAnalyte.recognise("Saturazione della transferrina")).contains(LabAnalyte.TRANSFERRIN_SATURATION);
        assertThat(LabAnalyte.recognise("Transferrina")).contains(LabAnalyte.TRANSFERRIN);
        assertThat(LabAnalyte.recognise("Bilirubina diretta")).as("non è la totale").contains(LabAnalyte.BILIRUBIN_DIRECT);
        assertThat(LabAnalyte.recognise("Bilirubina frazionata")).as("nemmeno questa, e il catalogo non ce l'ha").isEmpty();
        assertThat(LabAnalyte.recognise("Vitamina K")).as("k è il potassio solo da solo").isEmpty();
        assertThat(LabAnalyte.recognise("K")).contains(LabAnalyte.POTASSIUM);
        assertThat(LabAnalyte.recognise("Testosterone libero")).as("non è il totale").isEmpty();
        assertThat(LabAnalyte.recognise("")).isEmpty();
        assertThat(LabAnalyte.recognise(null)).isEmpty();
    }

    @Test
    @DisplayName("un esame che il catalogo non ha: la chiave del suo nome, mai quella di una voce")
    void anUnknownTestKeysItsName() {
        assertThat(LabAnalyte.ownKey("Omocisteina")).isEqualTo("x-omocisteina");
        assertThat(LabAnalyte.ownKey("OMOCISTEINA ")).as("lo stesso nome, lo stesso grafico").isEqualTo("x-omocisteina");
        assertThat(LabAnalyte.ownKey("Bilirubina diretta")).isEqualTo("x-bilirubina-diretta");
        assertThat(LabAnalyte.ownKey("—")).isEmpty();
        assertThat(LabAnalyte.ownKey("a".repeat(200))).hasSize(LabAnalyte.KEY_LENGTH);
        assertThat(Arrays.stream(LabAnalyte.values()).map(LabAnalyte::id))
                .noneMatch(id -> id.startsWith(LabAnalyte.OWN_KEY_PREFIX))
                .allMatch(id -> id.matches("[a-z0-9-]+") && id.length() <= LabAnalyte.KEY_LENGTH);
    }

    @Test
    @DisplayName("ogni voce ha un id suo, e si riconosce dal suo id")
    void everyEntryIsWellFormed() {
        Set<String> ids = new HashSet<>();
        for (LabAnalyte analyte : LabAnalyte.values()) {
            assertThat(ids.add(analyte.id())).as("id doppio: %s", analyte.id()).isTrue();
            assertThat(LabAnalyte.ofId(analyte.id())).isEqualTo(Optional.of(analyte));
            assertThat(LabAnalyte.recognise(analyte.id().replace('-', ' ')))
                    .as("%s si riconosce dal suo id", analyte).isPresent();
        }
    }
}
