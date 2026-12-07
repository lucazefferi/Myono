package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.CatalogLinkedBy;

/**
 * <b>I nomi della scheda «Ipertrofia» si collegano al catalogo</b> (07/12). Luca, con tre catture della seduta in corso:
 * <i>«Perché così tanti esercizi non hanno immagine?»</i> Otto esercizi su dieci erano nomi che il catalogo non riconosceva
 * - «Flessioni del busto» per il crunch, «Flessioni delle braccia - presa a martello» per il curl a martello - e quindi
 * esercizi a sé, con il manubrio al posto dell'immagine. Scelto il 07/12: sette diventano sinonimi, anche i due ambigui con
 * la scelta di Luca («Pec fly» la pectoral machine, «Flessioni delle gambe» il leg curl sdraiato); la French press al cavo
 * alto il catalogo non ce l'ha, e resta a sé. E una volta, V276 collega le schede e le sedute già salvate con quei nomi.
 */
class TheNamesOfAnImportedSheetLinkTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());
    private static final CatalogLink LINKS = CatalogLinks.on(CATALOG);
    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V276__the_names_of_an_imported_sheet_link_once.sql");

    /** I sette nomi come si leggono nella scheda, e l'esercizio del catalogo che sono. */
    private static final Map<String, String> SHEET = Map.of(
            "Flessioni del busto", "Crunches",
            "Distensioni - panca inclinata", "Barbell_Incline_Bench_Press_-_Medium_Grip",
            "Pec fly", "Butterfly",
            "Split squat bulgaro", "own_bulgarian_split_squat",
            "Rematore a braccio singolo", "One-Arm_Dumbbell_Row",
            "Flessioni delle gambe", "Lying_Leg_Curls",
            "Flessioni delle braccia - presa a martello", "Hammer_Curls");

    @Test
    @DisplayName("i sette nomi della scheda si collegano per sinonimo; la French press al cavo alto resta a sé")
    void theSevenNamesLink() {
        SHEET.forEach((name, id) -> assertThat(LINKS.byName(name)).as(name)
                .isEqualTo(new CatalogLink.Link(id, CatalogLinkedBy.ALIAS)));
        assertThat(LINKS.byName("French press con un braccio - cavo alto"))
                .as("il catalogo non ha un esercizio uguale: un collegamento sbagliato unirebbe due storici")
                .isEqualTo(CatalogLink.Link.NONE);
    }

    @Test
    @DisplayName("V276 collega gli stessi sette, con le chiavi che il catalogo calcola")
    void theMigrationKeepsInStep() throws IOException {
        String sql = Files.readString(MIGRATION, StandardCharsets.UTF_8);
        String values = sql.substring(sql.indexOf("VALUES"), sql.indexOf(")", sql.lastIndexOf("'")) + 1);
        Map<String, String> pairs = new LinkedHashMap<>();
        Matcher pair = Pattern.compile("\\('([^']+)', '([^']+)'\\)").matcher(values);
        while (pair.find()) {
            pairs.put(pair.group(1), pair.group(2));
        }
        Map<String, String> expected = new LinkedHashMap<>();
        SHEET.forEach((name, id) -> expected.put(ExerciseCatalog.normalize(name), id));
        assertThat(sql.split("VALUES", -1)).as("due istruzioni, schede e sedute, con la stessa lista").hasSize(3);
        assertThat(pairs).isEqualTo(expected);
    }
}
