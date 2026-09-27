package app.hybrx.view;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Il codice di uno script della casa, senza commenti, e i pezzi che una guardia sul sorgente guarda: il
 * corpo di una funzione, il gestore di un evento.
 *
 * <p>Nasce dalla verifica delle prove del taglio 7 (27/09): le guardie su {@code app.js} e {@code checkin.js}
 * tenevano la forma e non le condizioni. {@code BottomBarTest} trovava {@code data-question-kept} nel commento
 * che spiega il rifiuto, e il confronto rotto ({@code === "no"}) restava verde; un gestore che rimetteva la
 * domanda solo su un 422, un {@code pageshow} che non toglieva più il segno, un segno messo prima del controllo
 * passavano tutti. Qui il codice è senza commenti - quelli in blocco, quelli su una riga e quelli in coda a
 * un'istruzione - e una guardia chiede <b>la condizione e l'ordine</b> dentro al pezzo che nomina.
 *
 * <p>Resta una guardia sul sorgente: la suite non ha un motore JavaScript. Il comportamento si guarda col dito
 * sul banco (la skill {@code controllo-ui}), e qui si tiene quello che il dito ha visto.
 */
final class ScriptSource {

    static final Path APP = Path.of("src/main/resources/static/js/app.js");
    static final Path CHECKIN = Path.of("src/main/resources/static/js/checkin.js");

    private ScriptSource() {
    }

    /** Lo script senza commenti. */
    static String code(Path script) throws IOException {
        return withoutComments(Files.readString(script, StandardCharsets.UTF_8));
    }

    /**
     * Senza i commenti in blocco, senza le righe di commento, e senza il commento in coda a un'istruzione
     * ({@code x = 1; // perché}). Il {@code //} di un indirizzo ({@code "http://..."}) resta: è attaccato a
     * due punti, e un commento in coda ha uno spazio davanti.
     */
    static String withoutComments(String source) {
        return source.replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)^\\s*//.*$", "")
                .replaceAll("(?m)(?<=[;{}),])\\s+//(?!/).*$", "");
    }

    /** Il corpo fra graffe che comincia alla graffa {@code open}, graffe comprese. */
    static String block(String code, int open) {
        if (open < 0) {
            return "";
        }
        int depth = 0;
        for (int i = open; i < code.length(); i++) {
            if (code.charAt(i) == '{') {
                depth++;
            } else if (code.charAt(i) == '}' && --depth == 0) {
                return code.substring(open, i + 1);
            }
        }
        return code.substring(open);
    }

    /** Il corpo di {@code function name(...)}, o vuoto. */
    static String function(String code, String name) {
        Matcher at = Pattern.compile("function\\s+" + Pattern.quote(name) + "\\s*\\(").matcher(code);
        return at.find() ? block(code, code.indexOf('{', at.end())) : "";
    }

    /**
     * Il corpo del gestore di {@code event} registrato con {@code addEventListener}, il primo il cui corpo
     * contiene {@code mark} (una pagina ne registra più di uno per lo stesso evento), o vuoto.
     */
    static String handler(String code, String event, String mark) {
        Matcher at = Pattern.compile("addEventListener\\(\\s*['\"]" + Pattern.quote(event) + "['\"]").matcher(code);
        while (at.find()) {
            String body = block(code, code.indexOf('{', at.end()));
            if (body.contains(mark)) {
                return body;
            }
        }
        return "";
    }

    /** Dove comincia {@code pattern} nel testo, o -1. */
    static int at(String text, String pattern) {
        Matcher m = Pattern.compile(pattern).matcher(text);
        return m.find() ? m.start() : -1;
    }
}
