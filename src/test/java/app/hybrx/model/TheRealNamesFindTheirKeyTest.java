package app.hybrx.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * I nomi dei referti veri trovano la loro chiave (25/10). Nati da tre difetti visti sul telefono di Luca: l'emoglobina
 * delle urine sulla curva dell'emoglobina del sangue (*«Emoglobina 15700 mg/dl»*), l'emoglobina «glicosilata» presa per
 * l'emoglobina, i monociti in percentuale e in conteggio nella stessa riga. I casi stanno in
 * {@code src/test/resources/lab-names/nomi-dei-laboratori.txt}: un nome nuovo si aggiunge lì prima di cambiare il
 * catalogo, e questa prova li ricontrolla tutti.
 */
class TheRealNamesFindTheirKeyTest {

    private record Case(String name, String unit, boolean urine, String expected) {
    }

    @Test
    @DisplayName("ogni nome dei referti veri ha la chiave che si aspetta")
    void everyRealNameFindsItsKey() throws IOException {
        List<String> wrong = new ArrayList<>();
        List<Case> cases = cases();
        for (Case c : cases) {
            String key = LabAnalyte.keyOf(c.name(), c.unit(), c.urine(), "");
            if (!c.expected().equals(key)) {
                wrong.add(c.name() + " [" + c.unit() + (c.urine() ? ", urine" : "") + "]: " + key + " invece di "
                        + c.expected());
            }
        }
        assertThat(cases).hasSizeGreaterThan(50);
        assertThat(wrong).as("nomi con la chiave sbagliata").isEmpty();
    }

    @Test
    @DisplayName("la chiave scelta dal modello vale per il sangue e per le urine, e la percentuale la decide Java")
    void theModelsKeyKeepsTheSpecimen() {
        assertThat(LabAnalyte.keyOf("Hgb", "g/dl", false, "hemoglobin")).isEqualTo("hemoglobin");
        assertThat(LabAnalyte.keyOf("Hgb", "mg/dl", true, "hemoglobin")).isEqualTo("urine-hemoglobin");
        assertThat(LabAnalyte.keyOf("Hgb", "mg/dl", false, "urine-hemoglobin"))
                .as("il campione nella chiave del modello resta").isEqualTo("urine-hemoglobin");
        assertThat(LabAnalyte.keyOf("NEU", "%", false, "neutrophils")).isEqualTo("neutrophils-pct");
        assertThat(LabAnalyte.keyOf("NEU", "x10^3/ul", false, "neutrophils-pct")).isEqualTo("neutrophils");
        assertThat(LabAnalyte.keyOf("Omocisteina", "µmol/L", false, "made-up")).isEqualTo("x-omocisteina");
        assertThat(LabAnalyte.keyOf("—", "", true, "")).isEmpty();
    }

    @Test
    @DisplayName("una chiave delle urine sta nel gruppo delle urine, e si converte come l'esame del sangue")
    void aUrineKeyHasItsGroup() {
        assertThat(LabAnalyte.categoryOf("urine-hemoglobin")).isEqualTo(LabAnalyte.Category.URINE);
        assertThat(LabAnalyte.categoryOf("urine-x-ph")).isEqualTo(LabAnalyte.Category.URINE);
        assertThat(LabAnalyte.categoryOf("hemoglobin")).isEqualTo(LabAnalyte.Category.BLOOD_COUNT);
        assertThat(LabAnalyte.ofKey("urine-creatinine")).contains(LabAnalyte.CREATININE);
        assertThat(LabAnalyte.ofKey("x-omocisteina")).isEmpty();
    }

    private static List<Case> cases() throws IOException {
        List<Case> cases = new ArrayList<>();
        try (InputStream in = TheRealNamesFindTheirKeyTest.class
                .getResourceAsStream("/lab-names/nomi-dei-laboratori.txt")) {
            assertThat(in).as("il file dei nomi").isNotNull();
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] parts = line.split("\\|", -1);
                assertThat(parts).as("quattro pezzi: %s", line).hasSize(4);
                String specimen = parts[2].strip();
                assertThat(specimen).as("sangue o urine: %s", line).isIn("sangue", "urine");
                cases.add(new Case(parts[0].strip(), parts[1].strip(), specimen.equals("urine"), parts[3].strip()));
            }
        }
        return cases;
    }
}
