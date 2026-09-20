package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * «Termina allenamento» ed «elimina» restano a vista mentre ci si allena.
 *
 * <p><b>Chiesto così:</b> <i>"È possibile secondo te bloccare questi due tasti sotto, appena sopra
 * alla barra, in modo che anche scorrendo rimangano sempre a vista?"</i> Stavano in fondo alla
 * carta delle note, cioè in fondo a una pagina che su una scheda da otto esercizi è lunga quattro
 * schermate: per chiudere la seduta bisognava scorrere davanti a tutto quello che si era appena
 * finito di fare.
 */
class TheSessionCommandsStayInViewTest {

    private static final Path TRACKER =
            Path.of("src/main/resources/templates/fragments/workout-tracker.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    private static String senzaCommenti(Path file) throws IOException {
        return read(file).replaceAll("(?s)<!--.*?-->", "");
    }

    /**
     * <b>Dentro al frammento, non accanto.</b> {@code th:fragment} rende quell'elemento e nient'altro:
     * una barra scritta come sorella del tracker semplicemente non sarebbe nella risposta, e — peggio
     * — quando la seduta finisce la risposta rimpiazza {@code #workout-tracker} e la barra deve
     * sparire con lui. Fuori resterebbe lì a offrire di terminare un allenamento già terminato.
     */
    @Test
    @DisplayName("la barra sta dentro al frammento del tracker, e solo a seduta aperta")
    void theBarLivesInsideTheFragment() throws IOException {
        String markup = senzaCommenti(TRACKER);

        int frammento = markup.indexOf("th:fragment=\"tracker\"");
        int barra = markup.indexOf("class=\"session-actions-float\"");
        assertThat(frammento).as("il frammento c'e'").isGreaterThan(0);
        assertThat(barra).as("e la barra viene dopo la sua apertura").isGreaterThan(frammento);

        // Dentro davvero: fra la barra e la fine del file c'e' ancora il </div> che chiude il
        // frammento. Contare i div sarebbe fragile; basta che il frammento non si sia gia' chiuso,
        // e a dirlo e' la riga di chiusura in prima colonna che il file usa per quel livello.
        assertThat(markup.substring(frammento, barra))
                .as("il frammento non si e' ancora chiuso")
                .doesNotContain("\n</div>");

        assertThat(markup.substring(barra, markup.indexOf('>', barra)))
                .as("e c'e' solo mentre la seduta e' aperta")
                .contains("th:unless=\"${workout.isFinished()}\"");
    }

    /**
     * <b>I due comandi sono due moduli affiancati.</b> Un {@code <form>} dentro a un {@code <form>} il
     * browser lo butta via in silenzio e quello che viene dopo resta attaccato a ciò che rimane: qui
     * vorrebbe dire che «elimina» diventa un invio di «termina», cioè il tasto più pericoloso della
     * schermata attaccato a quello che si preme per finire.
     */
    @Test
    @DisplayName("due moduli affiancati, mai uno dentro l'altro")
    void theTwoFormsAreSiblings() throws IOException {
        String markup = senzaCommenti(TRACKER);
        int barra = markup.indexOf("class=\"session-actions-float\"");
        String dentro = markup.substring(barra, markup.indexOf("</div>", barra));

        assertThat(dentro)
                .as("il modulo che termina, e quello che elimina incluso dal frammento")
                .contains("session-actions-finish")
                .contains("deleteWorkout('session-actions-delete'");
        assertThat(dentro.indexOf("</form>"))
                .as("il primo modulo si chiude prima che cominci il secondo")
                .isLessThan(dentro.indexOf("deleteWorkout("));
    }

    /**
     * <b>«Termina» sta in un posto solo.</b> Era in fondo alla carta ed è salito nella barra: se
     * restasse in tutti e due, la stessa seduta si chiuderebbe da due bottoni diversi — e il secondo
     * è quello che nessuno aggiorna.
     */
    @Test
    @DisplayName("termina allenamento non e' rimasto anche in fondo alla carta")
    void finishIsNotAlsoInTheCard() throws IOException {
        String markup = senzaCommenti(TRACKER);

        assertThat(markup.split("session\\.finish\\}", -1).length - 1)
                .as("un solo bottone che termina la seduta, in tutta la schermata")
                .isEqualTo(1);
    }

    /**
     * <b>Eliminare chiede conferma</b>, ed è la stessa domanda nei due posti in cui il comando
     * compare — la barra mentre ci si allena, la carta a seduta finita. La conferma sta sul
     * <i>modulo</i> e non sul bottone, così vale per qualunque cosa lo faccia partire.
     */
    @Test
    @DisplayName("eliminare chiede conferma, e il comando e' scritto una volta sola")
    void deletingAsksFirst() throws IOException {
        String markup = senzaCommenti(TRACKER);

        int frammento = markup.indexOf("th:fragment=\"deleteWorkout(");
        assertThat(frammento).as("il comando e' un frammento solo").isGreaterThan(0);
        assertThat(markup.substring(frammento, markup.indexOf("</form>", frammento)))
                .contains("data-confirm=#{history.deleteConfirm}")
                .contains("name=\"from\" value=\"tracker\"");

        assertThat(markup.split("th:fragment=\"deleteWorkout\\(", -1).length - 1)
                .as("uno solo, e due posti che lo includono")
                .isEqualTo(1);
        assertThat(markup.split("deleteWorkout\\('", -1).length - 1).isEqualTo(2);
    }

    /**
     * <b>Non può sovrapporsi alla barra rapida, e il contenuto le passa sopra.</b>
     *
     * <p>Due cose misurate e non guardate. La prima: la posizione parte da {@code --bar-h}, la stessa
     * misura da cui parte la pillola di «salva modifiche» — due oggetti nello stesso posto calcolati
     * in due modi prima o poi si sovrappongono. La seconda: <i>"la barra continua a bloccare"</i>, e
     * un elemento fisso copre per definizione, quindi l'unica cosa garantibile è che tutto si possa
     * portare sopra di lui scorrendo — cioè che sotto all'ultima carta ci sia la riserva.
     */
    @Test
    @DisplayName("sta sopra la barra rapida e lascia la riserva per scorrerle sopra")
    void itSitsAboveTheBarAndLeavesRoom() throws IOException {
        String css = read(CSS).replaceAll("(?s)/\\*.*?\\*/", "");

        int regola = css.indexOf(".session-actions-float {");
        assertThat(regola).as("la regola c'e'").isGreaterThan(0);
        String blocco = css.substring(regola, css.indexOf('}', regola));

        assertThat(blocco)
                .as("fissa, e alta quanto la barra rapida piu' l'aria")
                .contains("position: fixed")
                .contains("var(--bar-h)")
                .as("e tiene conto della tastiera e dell'inserto di sicurezza, come la sorella")
                .contains("var(--viewport-bottom, 0px)")
                .contains("env(safe-area-inset-bottom, 0px)");

        assertThat(css)
                .as("e sotto all'ultima carta c'e' la riserva, solo dove la barra c'e'")
                .contains("#workout-tracker:has(.session-actions-float)")
                .contains("padding-bottom: 68px");
    }
}
