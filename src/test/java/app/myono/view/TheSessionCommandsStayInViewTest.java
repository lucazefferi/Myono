package app.myono.view;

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
 *
 * <p><b>E poi sono saliti nella carta in cima:</b> <i>"non mi piace molto che si sovrappongono
 * timer e chiudi allenamento / fine: sposta fine allenamento o termina in alto, sotto a quando si
 * è svolto"</i>. Con il recupero che parte da solo erano diventati tre oggetti fissi impilati nello
 * stesso angolo. La garanzia non cambia — <b>si raggiungono senza attraversare l'allenamento</b> —
 * cambia da quale capo della pagina: prima il fondo, adesso l'inizio.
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
     * una riga scritta come sorella del tracker semplicemente non sarebbe nella risposta, e — peggio
     * — quando la seduta finisce la risposta rimpiazza {@code #workout-tracker} e i comandi devono
     * sparire con lui. Fuori resterebbero lì a offrire di terminare un allenamento già terminato.
     */
    @Test
    @DisplayName("i comandi stanno dentro al frammento del tracker, e solo a seduta aperta")
    void theBarLivesInsideTheFragment() throws IOException {
        String markup = senzaCommenti(TRACKER);

        int frammento = markup.indexOf("th:fragment=\"tracker\"");
        int barra = markup.indexOf("class=\"session-actions-head\"");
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
        int barra = markup.indexOf("class=\"session-actions-head\"");
        String dentro = markup.substring(barra, markup.indexOf("</div>", barra));

        // Dal 14/11 anche «Termina» e' un frammento (finishForm), che la carta di un esercizio porta fuori banda: tutti e
        // due inclusi, uno dopo l'altro, e nessuno dei due frammenti ha un modulo dentro al suo.
        assertThat(dentro)
                .as("il modulo che termina, e quello che elimina, inclusi dai loro frammenti")
                .contains("finishForm(false)")
                .contains("deleteWorkout('session-actions-delete'");
        assertThat(dentro.indexOf("finishForm(false)"))
                .as("prima «Termina», poi «Elimina»")
                .isLessThan(dentro.indexOf("deleteWorkout("));
        int termina = markup.indexOf("th:fragment=\"finishForm(oob)\"");
        String finish = markup.substring(termina, markup.indexOf("</form>", termina));
        assertThat(finish).as("il modulo che termina").contains("session-actions-finish").contains("/finish'")
                .doesNotContain("<form ");
    }

    /**
     * <b>«Termina» sta in un posto solo.</b> Era in fondo alla carta delle note, poi nella barra
     * fissa, adesso nella carta in cima: se restasse in due posti, la stessa seduta si chiuderebbe
     * da due bottoni diversi — e il secondo è quello che nessuno aggiorna.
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
     * compare — la carta in cima mentre ci si allena, la carta a seduta finita. La conferma sta sul
     * <i>modulo</i> e non sul bottone, così vale per qualunque cosa lo faccia partire.
     */
    @Test
    @DisplayName("eliminare chiede conferma, e il comando e' scritto una volta sola")
    void deletingAsksFirst() throws IOException {
        String markup = senzaCommenti(TRACKER);

        int frammento = markup.indexOf("th:fragment=\"deleteWorkout(");
        assertThat(frammento).as("il comando e' un frammento solo").isGreaterThan(0);
        assertThat(markup.substring(frammento, markup.indexOf("</form>", frammento)))
                .contains("data-confirm=#{history.deleteConfirm(${keptDays})}")
                .contains("name=\"from\" value=\"tracker\"");

        assertThat(markup.split("th:fragment=\"deleteWorkout\\(", -1).length - 1)
                .as("uno solo, e due posti che lo includono")
                .isEqualTo(1);
        assertThat(markup.split("deleteWorkout\\('", -1).length - 1).isEqualTo(2);
    }

    /**
     * <b>Sotto a «quando si è svolto», e prima del primo esercizio.</b>
     *
     * <p>È quello che rende vera la garanzia: i due comandi si raggiungono senza attraversare
     * l'allenamento. In fondo alla carta in cima ci sono, in mezzo agli esercizi no — e la
     * differenza è invisibile in un diff, perché in tutti e due i casi sono «dentro al tracker».
     */
    @Test
    @DisplayName("i comandi stanno nella carta in cima, sotto la piega della data")
    void theyLiveOnTheHeadCard() throws IOException {
        String markup = senzaCommenti(TRACKER);

        int data = markup.indexOf("class=\"session-when\"");
        int comandi = markup.indexOf("class=\"session-actions-head\"");
        int esercizi = markup.indexOf("th:fragment=\"exerciseCard\"");

        assertThat(data).as("la piega della data c'e'").isGreaterThan(0);
        assertThat(comandi).as("i comandi vengono dopo di lei").isGreaterThan(data);
        assertThat(comandi).as("e prima della carta di un esercizio").isLessThan(esercizi);
    }

    /**
     * <b>E non sono più fissi.</b> <i>"Non mi piace molto che si sovrappongono timer e chiudi
     * allenamento / fine."</i> Tre elementi fissi nello stesso angolo — recupero, comandi, barra
     * rapida — coprivano mezzo schermo, e la carta «come è andata» stava sotto a tutti e tre.
     * Quello che resta fisso sopra la barra è il solo recupero, che dura il tempo di un recupero.
     *
     * <p>La riserva sotto all'ultima carta se n'è andata con loro: serviva perché un elemento fisso
     * copre per definizione, e adesso questi scorrono con la pagina.
     */
    @Test
    @DisplayName("non sono fissi, e sopra la barra resta solo il recupero")
    void theyNoLongerFloat() throws IOException {
        String css = read(CSS).replaceAll("(?s)/\\*.*?\\*/", "");

        int regola = css.indexOf(".session-actions-head {");
        assertThat(regola).as("la regola c'e'").isGreaterThan(0);
        assertThat(css.substring(regola, css.indexOf('}', regola)))
                .as("una riga dentro a una carta, non una pastiglia che galleggia")
                .doesNotContain("position: fixed")
                .doesNotContain("box-shadow");

        assertThat(css)
                .as("la vecchia classe non e' rimasta da nessuna parte")
                .doesNotContain("session-actions-float");
        assertThat(css)
                .as("e nemmeno la riserva che le faceva posto")
                .doesNotContain("padding-bottom: 68px");
    }
}
