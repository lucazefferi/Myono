package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code /diet} è la pagina 15 del mock, e il monitor del cibo ci arriva dalla home (taglio 6, 26/09).
 *
 * <p>Il PIANO: il monitor resta sulla home «finché il taglio 6 non lo porta in {@code /diet}», e il commit
 * che lo toglie dalla home è quello che lo mette qui - toglierlo prima vorrebbe dire che per qualche
 * giorno non sta da nessuna parte. La testata della carta, le quattro barre, il netto, il confine delle
 * 04:00: <b>identici</b> (quattro richieste scritte sulla testata, Davide sulle barre). Sopra, il comando
 * pieno sotto il titolo (critica della pagina, E10: il gesto principale della pagina nel primo schermo);
 * sotto, gli obiettivi (dal 06/10 subito sotto le barre), il coach, i pasti di oggi, la riga dei sette giorni; poi il piano del
 * nutrizionista con il messaggio di Davide, «Oggi mangi» e la scheda. Un ordine solo (E11), quello del
 * mock per il cibo di oggi, con il piano sotto.
 *
 * <p><b>Il messaggio di Davide non è parola per parola</b> (verifica delle regole, M1, 26/09): lui ha scritto
 * «un piano alimentare è una questione seria, rivolgiti a un nutrizionista per non rischiare conseguenze
 * sulla tua salute», e la pagina dice «una cosa seria» e «o a un dietista» - così dal primo commit della
 * storia. Non si cambia qui, la scelta è sua (DA-FARE §23, S6-D22). La prova confronta la pagina con la
 * frase scritta, non con la chiave: confrontarla con la chiave non vedeva nessuna differenza.
 */
class TheFoodPageHoldsTheMonitorTest {

    @Test
    @DisplayName("la testata, il comando, il monitor, gli obiettivi, il coach, i pasti, i sette giorni; il piano nella sua pagina")
    void theOrder() {
        BodyPages.Diet diet = new BodyPages.Diet();
        when(diet.store.current(BodyPages.ATHLETE)).thenReturn(BodyPages.Diet.plan());

        String page = BodyPages.render("diet/index", diet.get(Map.of()).model());

        assertThat(page).containsPattern("<header class=\"page-top\">\\s*<h1 class=\"page-title\">Alimentazione</h1>");
        TheWeightPageReadsLikeTheMockTest.assertInOrder(page,
                "class=\"page-top\"",
                "<a class=\"btn btn-primary meal-new\" href=\"/diet?pasto=true#pasto\" data-sheet-open=\"pasto\">",
                "<div id=\"nutrition\" class=\"nutrition-page\"",
                "class=\"nutrition-today\"",
                "class=\"macro-rings\"",
                "Imposta i miei obiettivi",
                "id=\"comment-nutrition\"",
                "id=\"pasti\"",
                "Storico alimentazione");
        assertThat(page).as("il piano ha una pagina sua dal 22/11 («Piano alimentare pagina sua»)")
                .doesNotContain("class=\"card diet-professional\"").doesNotContain("class=\"card diet-plan\"");
        String plan = BodyPages.render("diet/plan", diet.plan(Map.of()).model());
        assertThat(plan).containsPattern("<header class=\"page-top\">\\s*<h1 class=\"page-title\">Piano alimentare</h1>");
        TheWeightPageReadsLikeTheMockTest.assertInOrder(plan,
                "class=\"page-top\"",
                "Il piano del nutrizionista",
                "class=\"card diet-professional\"",
                "class=\"card diet-today\"",
                "class=\"card diet-plan\"");
        assertThat(TemplatePages.element(plan, "class=\"card diet-professional\""))
                .as("il messaggio di Davide come la pagina lo dice oggi: si cambia solo con una sua risposta")
                .contains(DAVIDE_TODAY);
    }

    /** Il messaggio sulla pagina, com'è oggi (non com'è nella chiave: una prova sulla chiave non vede niente). */
    static final String DAVIDE_TODAY = "Un piano alimentare è una cosa seria: rivolgiti a un nutrizionista o a un"
            + " dietista, per non rischiare conseguenze sulla tua salute.";

    /**
     * Senza la lettura delle foto la carta diceva due cose opposte una sotto l'altra: «Qui puoi caricare o
     * fotografare il piano…» e «La lettura delle foto non è disponibile» (verifica delle regole, M2). La frase
     * sul caricare non è di Davide: sta nella carta solo quando il caricare c'è, e il suo messaggio resta
     * com'è, sopra, in tutti e due i casi.
     */
    @Test
    @DisplayName("senza la lettura delle foto la carta di Davide non dice che qui si carica un piano")
    void withoutTheScanTheCardDoesNotContradictItself() {
        BodyPages.Diet diet = new BodyPages.Diet();
        when(diet.scanner.isAvailable()).thenReturn(false);
        String without = TemplatePages.element(BodyPages.render("diet/plan", diet.plan(Map.of()).model()),
                "class=\"card diet-professional\"");
        assertThat(without).contains(DAVIDE_TODAY).doesNotContain("Qui puoi caricare")
                .contains("La lettura delle foto non è disponibile");

        String with = TemplatePages.element(BodyPages.render("diet/plan", new BodyPages.Diet().plan(Map.of()).model()),
                "class=\"card diet-professional\"");
        assertThat(with).contains(DAVIDE_TODAY).contains("Qui puoi caricare o fotografare il piano");
    }

    @Test
    @DisplayName("il monitor senza piega e senza «Cosa mangiare oggi?», e la testata di prima")
    void theMonitorIsThePage() {
        String page = BodyPages.render("diet/index", new BodyPages.Diet().get(Map.of()).model());

        String monitor = TemplatePages.element(page, "<div id=\"nutrition\"");
        assertThat(monitor).doesNotContain("nutrition-accordion").doesNotContain("nutrition-plan-shortcut")
                .doesNotContain("data-remember");
        assertThat(TheWeightSheetComesBackAsTypedTest.opening(monitor))
                .as("niente hx-disabled-elt sul contenitore: «find button» non trovava niente, un errore in console a"
                        + " ogni apertura - cercato nel tag d'apertura, in qualunque posto dell'ordine degli attributi")
                .doesNotContainPattern("(?<![\\w-])hx-disabled-elt(?![\\w-])");
        String today = TemplatePages.element(monitor, "class=\"nutrition-today\"");
        assertThat(today).contains("class=\"nutrition-head\"").contains("Calorie assunte")
                .contains("class=\"macro-rings\"").contains("data-when-seen").contains("macro-kcal");
    }

    @Test
    @DisplayName("il flash di un rifiuto arriva: la frase e il testo nel foglio del pasto, che si apre")
    void theFlashIsNotOverwritten() {
        BodyPages.Diet diet = new BodyPages.Diet();

        String page = BodyPages.render("diet/index", diet.get(Map.of("nutritionError", "nutrition.error.tooLong",
                "nutritionSheet", "pasto", "mealTyped", "pasta al pomodoro")).model());

        String sheet = TheWeightSheetComesBackAsTypedTest.sheet(page, "pasto");
        assertThat(TheWeightSheetComesBackAsTypedTest.opening(sheet)).contains("open").contains("data-sheet-autoopen");
        assertThat(sheet).contains("È più lungo di quanto serva");
        assertThat(TheBodyWeightTakesACommaTest.field(sheet, "meal")).contains("value=\"pasta al pomodoro\"");
    }

    @Test
    @DisplayName("senza il modello: la frase al posto del comando, niente foglio del pasto")
    void withoutTheModel() {
        BodyPages.Diet diet = new BodyPages.Diet();
        when(diet.food.nutrition.isEstimateAvailable()).thenReturn(false);

        String page = BodyPages.render("diet/index", diet.get(Map.of()).model());

        assertThat(page).doesNotContain("meal-new").doesNotContain("id=\"pasto\"")
                .contains("La stima dei pasti non è disponibile su questa installazione.");
    }
}
