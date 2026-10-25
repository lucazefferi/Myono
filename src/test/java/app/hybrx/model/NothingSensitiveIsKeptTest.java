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
 * Gli esami che non si tengono (25/10, Luca: <i>«Se le analisi caricate mostrano dati sensibili, o cose sensibili come
 * droghe, malattie sessualmente trasmissibili ecc deve ignorarle e non metterle a storico»</i>): le sostanze, le
 * infezioni a trasmissione sessuale e del sangue, la gravidanza, la genetica, il livello di un farmaco. I nomi stanno in
 * {@code src/test/resources/lab-names/esami-che-non-si-tengono.txt}; e nessun nome dei referti veri comuni
 * ({@code nomi-dei-laboratori.txt}) va perso per sbaglio.
 */
class NothingSensitiveIsKeptTest {

    private static List<String> names(String file) throws IOException {
        List<String> names = new ArrayList<>();
        try (InputStream in = NothingSensitiveIsKeptTest.class.getResourceAsStream("/lab-names/" + file)) {
            assertThat(in).as(file).isNotNull();
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                if (!line.isBlank() && !line.startsWith("#")) {
                    names.add(line.split("\\|")[0].strip());
                }
            }
        }
        return names;
    }

    @Test
    @DisplayName("ogni esame sensibile è lasciato fuori")
    void everySensitiveTestIsLeftOut() throws IOException {
        List<String> kept = names("esami-che-non-si-tengono.txt").stream()
                .filter(name -> !LabAnalyte.isLeftOut(name)).toList();
        assertThat(kept).as("esami sensibili che si terrebbero").isEmpty();
    }

    @Test
    @DisplayName("nessun esame comune è lasciato fuori per sbaglio")
    void noCommonTestIsLeftOut() throws IOException {
        List<String> lost = names("nomi-dei-laboratori.txt").stream().filter(LabAnalyte::isLeftOut).toList();
        assertThat(lost).as("esami comuni che si perderebbero").isEmpty();
        assertThat(LabAnalyte.isLeftOut("Transferrina")).isFalse();
        assertThat(LabAnalyte.isLeftOut("Saturazione della transferrina")).isFalse();
        assertThat(LabAnalyte.isLeftOut("Proteina C reattiva")).isFalse();
        assertThat(LabAnalyte.isLeftOut("Glucosio urine")).isFalse();
        assertThat(LabAnalyte.isLeftOut("")).isFalse();
        assertThat(LabAnalyte.isLeftOut(null)).isFalse();
    }
}
