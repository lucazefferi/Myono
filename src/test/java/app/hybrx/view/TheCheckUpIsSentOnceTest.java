package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il check-up parte una volta sola, anche con tre tocchi sul salva (taglio 7, D9 a, 26/09).
 *
 * <p><b>Prima.</b> Tre tocchi sul salva a 150 ms (il POST fermato dal browser prima del server): tre POST.
 * {@code checkin.js} metteva {@code is-saving} e non fermava un secondo invio; ogni salvataggio con le
 * considerazioni pagava una lettura, e consumava uno dei dodici salvataggi dell'ora.
 *
 * <p><b>Ora.</b> Dopo il primo invio valido il modulo si segna e ogni invio dopo si ferma, senza spegnere
 * il bottone prima che il modulo parta (la regola del salva). Il segno si toglie quando la pagina torna
 * dalla cache con «Indietro» ({@code pageshow} con {@code persisted}: critica della pagina, E9), o il salva
 * resterebbe fermo per sempre. Il server regge da solo il resto: le stesse parole non si rileggono
 * ({@code TheSameWordsAreReadOnceIT}).
 *
 * <p><b>È una guardia sul sorgente, detta tale</b>: la garanzia è la prova col dito (tre tocchi, un POST;
 * «Indietro» e di nuovo il salva), registrata nel rapporto del taglio.
 */
class TheCheckUpIsSentOnceTest {

    private static final Path SCRIPT = Path.of("src/main/resources/static/js/checkin.js");

    private static final String THE_OLD_HANDLER = """
            form.addEventListener('submit', function (event) {
              syncCompletion();
              if (!submit || submit.disabled) { event.preventDefault(); return; }
              submit.classList.add('is-saving');
            });
            """;

    @Test
    @DisplayName("il secondo invio si ferma, e «Indietro» toglie il segno")
    void theSecondSubmitStops() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        assertThat(stopsTheSecondSubmit(script)).isTrue();
        assertThat(script).contains("pageshow").contains("persisted");
    }

    @Test
    @DisplayName("la guardia vede il gestore di prima")
    void theGuardSeesTheOldHandler() {
        assertThat(stopsTheSecondSubmit(THE_OLD_HANDLER)).isFalse();
    }

    /** Il gestore dell'invio guarda un segno messo al primo invio e ferma quelli dopo. */
    static boolean stopsTheSecondSubmit(String script) {
        String code = script.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
        int at = code.indexOf("addEventListener('submit'");
        if (at < 0) {
            return false;
        }
        String handler = code.substring(at, Math.min(code.length(), at + 1200));
        return Pattern.compile("dataset\\.sent\\s*===?\\s*'1'[^;]*\\)\\s*\\{[^}]*preventDefault").matcher(handler).find()
                && Pattern.compile("dataset\\.sent\\s*=\\s*'1'").matcher(handler).find();
    }
}
