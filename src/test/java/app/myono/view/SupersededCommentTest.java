package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una lettura che sta per essere sostituita non si presenta come quella di adesso.
 *
 * <p><b>Quanto è costato.</b> Tre correzioni sono andate in produzione una dopo l'altra — le 23:03,
 * le 23:17, le 23:41 — e l'atleta continuava a rileggere la stessa frase sbagliata delle <b>23:07</b>,
 * con sopra l'ora esatta in cui era stata scritta e nessuna riga che dicesse che stava per essere
 * sostituita. <i>"Corinna ha parlare di 5:11 a km e dire che mandano due sessioni di camminata questa
 * settimana"</i>: aveva ragione su cosa leggeva, e quello che leggeva non era più quello che
 * l'applicazione pensava.
 *
 * <p>Il rifacimento parte <em>proprio perché</em> i fatti o il prompt sono cambiati. Quindi in quel
 * momento l'applicazione sa già che la frase sotto è superata, e mostrarla a grandezza naturale con
 * sopra un "sta guardando" grigio è l'unica cosa che non doveva fare.
 *
 * <p><b>Segnata, non nascosta.</b> Se la chiamata fallisce, una lettura vecchia e dichiarata tale è
 * meglio di uno spazio vuoto — ed è ancora l'ultima cosa che il coach ha detto.
 */
class SupersededCommentTest {

    private static final Path FRAGMENT =
            Path.of("src/main/resources/templates/fragments/box-comment.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String fragment() throws IOException {
        return Files.readString(FRAGMENT, StandardCharsets.UTF_8);
    }

    /**
     * Due casi, una frase sola (dal 26/10). Senza niente sotto, la riga dice cosa comparirà. Con una lettura sotto, la
     * riga non c'è: «Myono sta rifacendo questa lettura. Qui sotto c'è quella di prima» compariva a ogni apertura in cui
     * il parere si rifaceva, e Luca l'ha cerchiata sulla home: «Sostituisci questo testo». Il segno che resta è la
     * lettura attenuata (la prova sotto).
     */
    @Test
    @DisplayName("l'attesa si scrive solo quando sotto non c'è una lettura")
    void theWaitingLineIsOnlyForAnEmptyBox() throws IOException {
        assertThat(fragment())
                .contains("th:if=\"${boxCommentPending and boxAdvice == null and boxCoachBack == null}\"")
                .contains("#{dashboard.comment.thinking}")
                .doesNotContain("#{dashboard.comment.thinking.again}");
    }

    /** E il testo vecchio si vede che è vecchio, senza sparire. */
    @Test
    @DisplayName("la lettura superata è attenuata e resta leggibile")
    void theOldReadingIsDimmedAndKept() throws IOException {
        assertThat(fragment())
                .as("segnata mentre il rifacimento è in corso, e non mentre aspetta che l'atleta smetta di toccare (04/11):"
                        + " allora il consiglio è ancora quello valido")
                .contains("${boxCommentPending and !settling ? ' is-superseded' : ''}");
        assertThat(fragment())
                .as("e non tolta: se la chiamata fallisce, una lettura vecchia dichiarata tale è"
                        + " meglio del vuoto")
                .contains("<div class=\"ai-feedback\" th:if=\"${boxAdvice != null}\"");
    }

    /**
     * Attenuato il testo, non il riquadro: il fondo resta l'accento, e la riga per chiedere che si unisce al
     * riquadro aperto ha lo stesso verde.
     *
     * <p>Era l'opacità sull'intera lettura: chiuso, il riquadro usciva di un verde più scuro di tutti gli altri;
     * aperto, sotto c'era la riga «Chiedi…», che sta fuori dalla lettura e non si attenuava, e la scatola era di
     * due verdi (21/10, Luca con la cattura: «risolvi questo problema del colore del box»).
     */
    @Test
    @DisplayName("una lettura superata ha lo stesso fondo della riga per chiedere, e il testo attenuato")
    void theOldReadingKeepsTheFill() throws IOException {
        Cascade sheet = Cascade.app();
        String[] open = {"div.box-comment.is-advice-open", "div.ai-feedback.advice-fold.is-superseded"};
        var reading = Cascade.chain(open);
        var box = Cascade.chain(open[0], open[1], "div.ai-feedback-box");
        var ask = Cascade.chain(open[0], "form.box-chat-ask");
        var body = Cascade.chain(open[0], open[1], "div.ai-feedback-box", "div.ai-feedback-body");

        for (var whole : java.util.List.of(reading, box)) {
            var opacity = sheet.winner(whole, "opacity", Cascade.Context.PHONE);
            assertThat(opacity == null ? "1" : opacity.value())
                    .as("il fondo non si attenua: %s", opacity)
                    .isEqualTo("1");
        }
        assertThat(sheet.winner(box, "background", Cascade.Context.PHONE).value())
                .isEqualTo(sheet.winner(ask, "background", Cascade.Context.PHONE).value());
        assertThat(sheet.winner(body, "opacity", Cascade.Context.PHONE))
                .as("il testo vecchio resta segnato")
                .isNotNull()
                .extracting(w -> Double.parseDouble(w.value()))
                .matches(o -> o < 1, "meno di 1");
    }
}
