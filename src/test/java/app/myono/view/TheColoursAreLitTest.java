package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>I colori accesi, come nel mock</b> (Luca, 30/09: <i>«rendi i colori accesi come nel mock in tutta la palette dell'app, ora sono
 * troppo spenti e desaturi»</i>, cerchiando l'onda della carta del saluto). L'accento era gia' pieno - il rosa del numero misurato sul
 * telefono e' lo stesso delle caselle del mock - ma i colori che ne derivano no: l'onda era un grigio-blu (#3981b2) e un magenta scuro
 * (#7b1066), le calorie mescolate al fondo della carta. Qui: le
 * calorie sono i due colori pieni. L'anello rinforzato si guarda (il colore relativo di oklch lo calcola il browser).
 */
class TheColoursAreLitTest {

    @Test
    @DisplayName("le calorie sono i due colori pieni, non mescolati al fondo")
    void theCaloriesArePure() throws Exception {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css")).replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css).contains("--kcal-active: var(--accent);").contains("--kcal-basal: var(--accent-2);")
                .doesNotContain("--kcal-active: color-mix");
    }
}
