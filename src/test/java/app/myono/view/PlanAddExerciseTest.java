package app.myono.view;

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
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/myono/controller/TrainingPlanController.java");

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
     * Il bottone pieno del tracker, «Aggiungi un esercizio», con le sue classi ({@code .plan-new}, il «+» che è un buco
     * nell'accento): la scheda si disegna come l'allenamento, e Luca, 05/10, ha detto «procedi» anche su questo. La
     * mattina era un bottone secondario (il mock), perché in cima c'era già «Esegui scheda» pieno.
     */
    @Test
    @DisplayName("e' il bottone pieno del tracker, con le stesse classi")
    void itIsTheTrackersButton() throws IOException {
        String markup = withoutComments(read(BUILDER));
        String tracker = withoutComments(Files.readString(Path.of("src/main/resources/templates/fragments/workout-tracker.html"),
                StandardCharsets.UTF_8));
        String button = "<button class=\"plan-new plan-add-open\" type=\"submit\"";
        assertThat(command(markup)).contains(button).contains("class=\"plan-new-plus\"").contains("class=\"plan-add-title\"")
                .as("dal 25/11 apre il catalogo con i filtri").contains("data-catalog-open=@{/esercizi/scegli(modo='tanti')}");
        assertThat(tracker).as("lo stesso del tracker").contains(button)
                .contains("data-catalog-open=@{/esercizi/scegli(modo='tanti')}");
    }

    /**
     * E lo stesso bottone pieno nella creazione guidata (Luca, 05/10: <i>«bottone pieno anche nella creazione
     * guidata»</i>), dove era il secondario con il bordo. Il titolo senza {@code .plan-add-title}: quella classe porta i
     * 20 punti di quando era un {@code <h2>}, e li perde solo dentro al modulo {@code .plan-add-new} - qui uscirebbe piu'
     * grande di «Crea scheda» sotto. Che la classe non ci sia lo dice il markup; che un titolo senza classe prenda la
     * misura del bottone, 15 come «Crea scheda», lo dice la cascata. E al tetto degli esercizi il bottone spento si vede
     * spento.
     */
    @Test
    @DisplayName("nella creazione guidata «+ Aggiungi esercizio» e' lo stesso bottone pieno, con il titolo nella sua misura")
    void theWizardHasTheSameFilledButton() throws IOException {
        String wizard = withoutComments(read(Path.of("src/main/resources/templates/fragments/plan-create.html")));
        int start = wizard.indexOf("data-plan-create-add-exercise data-catalog-cards");
        assertThat(start).as("il comando esiste").isGreaterThan(0);
        String tag = wizard.substring(wizard.lastIndexOf("<button", start), wizard.indexOf("</button>", start));
        assertThat(tag).contains("class=\"plan-new plan-create-add-exercise\"").contains("class=\"plan-new-plus\"")
                .doesNotContain("plan-add-title").doesNotContain("btn-secondary");

        java.util.List<Cascade.El> button = Cascade.chain("html", "body", "main.app-shell", "section.card.plan-create",
                "form.plan-create-wizard", "div#plan-create-steps", "fieldset.plan-create-step",
                "button.plan-new.plan-create-add-exercise");
        Cascade sheet = Cascade.app();
        Cascade.Winner size = sheet.winner(button, "font-size", Cascade.Context.PHONE);
        assertThat(size.value()).as("vince «%s»", size.selector()).isEqualTo("15px");
        java.util.List<Cascade.El> title = new java.util.ArrayList<>(button);
        title.addAll(Cascade.chain("span"));
        Cascade.Winner titleSize = sheet.winner(title, "font-size", Cascade.Context.PHONE);
        assertThat(titleSize == null ? "inherit" : titleSize.value()).as("il titolo prende la misura del bottone")
                .isEqualTo("inherit");
        // La cascata di prova non valuta :disabled (per lei non vale mai): lo stato spento si guarda sulla sua regola.
        String css = read(Path.of("src/main/resources/static/css/app.css")).replaceAll("(?s)/\\*.*?\\*/", "");
        int off = css.indexOf("\n.plan-create-add-exercise:disabled {");
        assertThat(off).as("spento al tetto degli esercizi").isGreaterThan(0);
        assertThat(css.substring(off, css.indexOf('}', off))).containsPattern("opacity:\\s*\\.\\d+");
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
