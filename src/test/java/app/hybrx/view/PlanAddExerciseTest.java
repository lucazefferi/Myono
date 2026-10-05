package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * «Aggiungi esercizio» crea la carta e basta.
 *
 * <p><b>Tre forme, e questa prova le ha viste tutte.</b> Prima una procedura a tre passi tutta sua —
 * nome, «quante serie?», note — e qui se ne tenevano fermi i passi e la barra di avanzamento; poi lo
 * stesso modulo della creazione guidata, un esercizio scritto tutto in una volta con le sue serie
 * dentro, e qui si teneva fermo che i due moduli restassero uno solo.
 *
 * <p>Adesso non c'è nessun modulo: <i>"aggiungi esercizio deve creare direttamente una nuova card
 * con nome Nuovo esercizio con una serie vuota, se la apri puoi modificarla"</i>. Un modulo da
 * compilare era un secondo posto in cui si scrive un esercizio, diverso da quello in cui lo si
 * modifica dieci secondi dopo.
 *
 * <p>Quello che resta da tenere fermo è meno e più importante: che il comando sia <b>un invio
 * solo</b>, che <b>non butti via quello che è già scritto nella scheda</b>, e che non torni nessun
 * campo da riempire prima di avere la carta. Dal 05/10 la scheda si modifica dove si legge, e la
 * carta nuova è una carta come le altre, da scrivere dove sta.
 */
class PlanAddExerciseTest {

    private static final Path BUILDER =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/TrainingPlanController.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String withoutComments(String markup) {
        return markup.replaceAll("(?s)<!--.*?-->", "");
    }

    /** Solo il comando, dal suo tag alla sua chiusura. */
    private static String command(String markup) {
        int start = markup.indexOf("<form class=\"plan-add-new\"");
        assertThat(start).as("il comando esiste").isGreaterThan(0);
        return markup.substring(start, markup.indexOf("</form>", start));
    }

    @Test
    @DisplayName("il comando sta in fondo alla lista degli esercizi, dentro la sua carta")
    void itSitsAtTheFootOfTheList() throws IOException {
        String markup = read(BUILDER);
        int list = markup.indexOf("class=\"plan-read-list\"");
        int add = markup.indexOf("class=\"plan-add-new\"");

        assertThat(list).isGreaterThanOrEqualTo(0);
        assertThat(add).as("dopo la lista: e' li' che l'esercizio nuovo comparira'").isGreaterThan(list);
    }

    /**
     * <b>Niente da compilare.</b> Nessun campo del nome, nessuna nota, nessuna riga di serie da
     * comporre: il comando manda una richiesta vuota e la carta torna già fatta.
     */
    @Test
    @DisplayName("nessun campo da riempire prima di avere la carta")
    void thereIsNothingToFillIn() throws IOException {
        String comando = command(withoutComments(read(BUILDER)));

        assertThat(comando)
                .as("un bottone che manda")
                .contains("type=\"submit\"")
                .as("e nient'altro dentro")
                .doesNotContain("<input")
                .doesNotContain("<textarea")
                .doesNotContain("<template");
    }

    /**
     * <b>Non butta via la scheda scritta.</b> La risposta rimpiazza la scheda intera, e un numero
     * appena scritto è ancora solo nel campo. Non serve portarselo dietro: lasciare il campo per
     * premere qui è un {@code change}, che salva la sua carta, e tutte le richieste della pagina sono
     * in fila ({@code hx-sync}), quindi questa parte dopo quel salvataggio e la scheda che torna lo
     * ha già. Fino al 05/10 il comando portava i campi del foglio con sé ({@code hx-include}) e il
     * controller li salvava prima di aggiungere.
     */
    @Test
    @DisplayName("premere qui non butta via quello che e' stato scritto nella scheda")
    void itComesAfterWhatWasTyped() throws IOException {
        String markup = withoutComments(read(BUILDER));
        assertThat(command(markup))
                .as("in fila dopo i salvataggi delle carte")
                .contains("hx-sync=\"closest main:queue all\"")
                .as("e rimpiazza la scheda, che e' quello che torna con la carta nuova dentro")
                .contains("hx-target=\"#plan-builder\"");
        assertThat(markup).as("le carte si salvano lasciando un campo (la fila comune la prova TypingSurvivesThePlusTest)")
                .contains("hx-trigger=\"change, catalog-picked, submit\"");

        String controller = read(CONTROLLER).replaceAll("(?s)/\\*.*?\\*/", "");
        int method = controller.indexOf("public String addExercise(");
        assertThat(method).isGreaterThan(0);
        assertThat(controller.substring(method, controller.indexOf(") {", method)))
                .as("e non legge campi: un secondo posto da cui si scrive la scheda sarebbe un'altra regola")
                .doesNotContain("PlanSaveForm");
    }

    /**
     * «+ Aggiungi serie» un livello più su: dentro la carta aggiunge una serie all'esercizio, in fondo
     * alla scheda un esercizio alla scheda - quindi lo stesso bottone secondario, a tutta larghezza,
     * con il «+» davanti (il mock del 05/10). Era il pieno della libreria, {@code .plan-new}: in fondo a
     * una scheda che si scrive, accanto a «Esegui scheda» in cima, faceva due bottoni pieni.
     */
    @Test
    @DisplayName("ha il disegno di «+ Aggiungi serie», un livello piu' su")
    void itLooksLikeItsSiblingOneLevelDown() throws IOException {
        String markup = withoutComments(read(BUILDER));
        assertThat(command(markup)).contains("class=\"btn btn-secondary plan-add-exercise\"")
                .contains("<span aria-hidden=\"true\">+</span>");
        assertThat(markup).contains("class=\"btn btn-secondary plan-add-set\"");
        assertThat(read(CSS)).contains(".plan-add-new .plan-add-exercise {");
    }

    /**
     * <b>La pagina si porta sulla carta creata.</b>
     *
     * <p><i>"Quando clicco aggiungi nuovo esercizio in modifica deve fare uno scroll verso la card
     * dell'esercizio creato per enfatizzare dove sta"</i>, e <i>"e la card deve essere aperta"</i>.
     * Il comando sta in fondo a una lista più alta dello schermo e la risposta rimpiazza tutto il
     * costruttore: la carta nuova compare appena fuori da dove si stava guardando, e premere senza
     * vedere niente muoversi è indistinguibile da premere e basta.
     *
     * <p>Senza JavaScript la risposta è un redirect con l'ancora su quella carta. Lo scorrimento è
     * per forza dello script, e il suo segno sta sul <b>documento</b>: la risposta butta via il modulo
     * che ha mandato la richiesta insieme a tutto il resto, quindi qualunque cosa appesa a lui
     * sparirebbe prima di poterla leggere. (Fino al 05/10 la carta arrivava anche aperta: era una
     * piega, e adesso non lo è più.)
     */
    @Test
    @DisplayName("la pagina scorre sulla carta nuova")
    void theNewCardArrivesInView() throws IOException {
        String controller = read(CONTROLLER).replaceAll("(?s)/\\*.*?\\*/", "");
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"),
                StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");

        assertThat(controller)
                .as("senza script il redirect ci atterra sopra")
                .contains("answer(planId, added, null, htmx, model, response)");

        assertThat(js)
                .as("il segno sta sul documento - il modulo che manda la richiesta viene buttato"
                        + " via - e porta con se' DOVE guardare, perche' lo stesso scorrimento"
                        + " serve al costruttore e alla seduta in corso: \"aggiungi un esercizio"
                        + " deve funzionare come aggiungi un esercizio quando stai creando la"
                        + " scheda, identico\"")
                .contains("document.body.dataset[SEGNO] = comando.getAttribute('data-add-exercise-cards') || COSTRUTTORE;")
                .contains("var COSTRUTTORE = '#plan-read .plan-read-item';")
                .as("si scorre il foglio quando e' lui ad avere la barra, la finestra altrimenti")
                .contains("scorre.scrollTo({ top: scorre.scrollTop + quanto")
                .as("e la carta si accende un attimo, che e' la parte \"per enfatizzare dove sta\"")
                .contains("nuova.classList.add('is-arrived')");
    }

    /** Senza JavaScript resta un {@code <form>} vero che posta dove dice. */
    @Test
    @DisplayName("funziona anche senza script")
    void itWorksWithoutScripting() throws IOException {
        assertThat(command(withoutComments(read(BUILDER))))
                .contains("method=\"post\"")
                .contains("th:action=\"@{'/plans/' + ${plan.id()} + '/exercises'}\"");
    }
}
