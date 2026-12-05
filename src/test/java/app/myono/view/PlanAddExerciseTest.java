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
 * carta nuova è una carta come le altre, da scrivere dove sta. Dal 04/12 (DA-FARE §120) la scheda salvata è una bozza fino
 * a «Salva modifiche», e il «+» è quello della creazione: la carta nasce sulla pagina, e non si salva niente prima.
 */
class PlanAddExerciseTest {

    private static final Path CONTROLLER =
            Path.of("src/main/java/app/myono/controller/TrainingPlanController.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String withoutComments(String markup) {
        return markup.replaceAll("(?s)<!--.*?-->", "");
    }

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

    /**
     * Sulla scheda salvata, dal 04/12 (DA-FARE §120): il «+ Aggiungi esercizio» della creazione, dentro alla bozza - apre il
     * catalogo con i filtri e la carta nasce sulla pagina, senza andare al server; si salva con «Salva modifiche». Il comando
     * di prima, che creava la carta sul server, non c'e' piu' sulla pagina (la sua strada resta per una pagina aperta prima).
     */
    @Test
    @DisplayName("sulla scheda salvata e' il bottone pieno della creazione, nella bozza, e non va al server")
    void theSavedPlanAddsLikeTheWizard() {
        String page = GymPages.planPage(new GymPages.Server().open(GymPages.forzaA(), null));
        String draft = TemplatePages.element(page, "id=\"palestra\"");
        int list = draft.indexOf("data-plan-create-exercise-list");
        int add = draft.indexOf("data-plan-create-add-exercise");
        assertThat(add).as("dopo la lista").isGreaterThan(list).isGreaterThan(0);
        String button = draft.substring(draft.lastIndexOf("<button", add), draft.indexOf("</button>", add));
        assertThat(button).contains("type=\"button\"").contains("class=\"plan-new plan-create-add-exercise\"")
                .contains("data-catalog-open=\"/esercizi/scegli?modo=tanti\"");
        assertThat(page).doesNotContain("class=\"plan-add-new\"");
        // Gli stampi che lo script clona stanno nell'editor, non nel passo della creazione: fuori, sulla scheda salvata «+ Aggiungi
        // serie» e «+ Aggiungi esercizio» non trovavano niente da clonare (04/12, visto con il dito).
        assertThat(draft).contains("<template data-plan-create-exercise-template>").contains("<template data-plan-create-set-template>");
    }
}
