package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il "salva modifiche" in sovraimpressione, e la settimana che non si ricarica piu' da sola.
 *
 * <p>Segnalato cosi': <i>"ora spostando una sessione automaticamente ricarica la pagina, non va
 * bene. Metti un bottone in sovraimpressione fisso, piccolo in basso al centro con scritto salva
 * modifiche"</i>.
 *
 * <p>Ogni trascinamento spediva il modulo della seduta spostata, quindi riorganizzare quattro sedute
 * erano quattro caricamenti di pagina, ognuno dei quali riportava in cima chi era a meta' della
 * settimana. Adesso il trascinamento riscrive un campo e basta, e parte tutto insieme quando si
 * preme salva - la stessa forma che la settimana proposta ha sempre avuto.
 *
 * <p>E poi, subito dopo: <i>"ogni sezione che prevede la modifica di qualcosa deve avere bottone
 * salva modifiche in sovraimpressione"</i>. Segnalato con la pagina degli obiettivi e la tastiera
 * aperta: il salva stava in fondo a una pagina lunga, sotto la tastiera, e per premerlo bisognava
 * chiudere la tastiera e scorrere fino in fondo.
 */
class SaveFloatTest {

    private static final Path PAGE = Path.of("src/main/resources/templates/training/planned.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/PlannedSessionController.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * Comments name the mistake being avoided, so a search over the raw file matches the cure.
     *
     * <p>Two strippers and not one. A template's comments are HTML comments and nothing else, and
     * running a {@code /*...*}{@code /} stripper over one is a trap this test fell into: {@code
     * accept="image/*"} opens a block comment that closes at the next {@code *}{@code /} in the
     * file, taking half the page with it - including the form this was looking for.
     */
    private static String withoutMarkupComments(String template) {
        return template.replaceAll("(?s)<!--.*?-->", "");
    }

    private static String withoutCodeComments(String source) {
        return source
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)^\\s*//[^\n]*", "");
    }

    /**
     * Il campo per ogni seduta, agganciato al modulo per id.
     *
     * <p>Agganciato e non annidato: ogni seduta porta gia' il proprio modulo per spostarla a mano, e
     * un modulo dentro un modulo il browser lo scarta - il salvataggio partirebbe senza nessun
     * giorno dentro.
     */
    @Test
    @DisplayName("ogni seduta porta il giorno in cui finira', legato al modulo del salva")
    void everySessionCarriesItsDay() throws IOException {
        String page = withoutMarkupComments(read(PAGE));

        assertThat(page).contains("class=\"agenda-day-field\" form=\"agenda-moves\"");
        assertThat(page).contains("th:name=\"'day-' + ${booked.id()}\"");
        // La settimana proposta sta su /programmazione da quando /planned e' stata spezzata in due,
        // ma il nome del campo e' lo stesso: e' il punto di questa prova - il server ne legge uno.
        assertThat(withoutMarkupComments(read(
                        Path.of("src/main/resources/templates/training/weekly.html"))))
                .as("lo stesso nome di campo della settimana proposta, cosi' il server ne legge uno")
                .contains("th:name=\"'day-' + ${suggested.id()}\"");
    }

    @Test
    @DisplayName("il salva e' un bottone fisso in basso al centro, nascosto finche' non serve")
    void theSaveBarIsFixedAndHidden() throws IOException {
        String page = withoutMarkupComments(read(PAGE));
        String css = read(CSS);

        assertThat(page).contains(
                "<form id=\"agenda-moves\" th:action=\"@{/planned/move}\" method=\"post\"></form>");
        assertThat(page)
                .as("la barra e' il frammento condiviso, non una copia")
                .contains("~{fragments/save-bar :: floating('agenda-moves')}");

        String bar = withoutMarkupComments(read(Path.of(
                "src/main/resources/templates/fragments/save-bar.html")));
        assertThat(bar).contains("class=\"save-float\" hidden");
        assertThat(bar).contains("th:text=\"#{save.changes}\"");
        assertThat(bar)
                .as("e accanto l'avviso, perche' finche' la barra e' li' lo schermo e il salvato"
                        + " non dicono la stessa cosa")
                .contains("class=\"save-float-warn\"")
                .contains("th:text=\"#{save.unsaved}\"");
        assertThat(bar)
                .as("un bottone che punta al modulo per id, cosi' non serve annidare moduli")
                .contains("th:attr=\"form=${formId}\"");

        int rule = css.indexOf(".save-float {");
        assertThat(rule).as("la barra ha una regola sua").isGreaterThan(0);
        String block = css.substring(rule, css.indexOf('}', rule));
        assertThat(css)
                .as("piccolo e discreto: nessun colore addosso al testo, solo il pallino")
                .contains(".save-float-warn {")
                .contains(".save-float-dot {");
        assertThat(block)
                .contains("position: fixed")
                .contains("left: 50%")
                .contains("transform: translateX(-50%)")
                .as("sollevata sopra la barra rapida, come il torna-in-fondo della chat")
                .contains("var(--bar-h)");
    }

    /**
     * La cosa che il bug era: il modulo della seduta spedito al rilascio.
     *
     * <p>Cercata sul file senza commenti perche' il commento sopra al blocco racconta proprio quel
     * comportamento, al passato.
     */
    @Test
    @DisplayName("il trascinamento non spedisce niente: scopre il salva")
    void theDropDoesNotSubmit() throws IOException {
        String js = withoutCodeComments(read(JS));

        // Il modulo del trascinamento e' il SECONDO che si ancora alla griglia: il primo e' quello
        // che accende il cerchio quando la scheda si apre. lastIndexOf, non indexOf - vedi la stessa
        // trappola in PlanProposalTest.
        int module = js.lastIndexOf("document.querySelector('.agenda-week')");
        assertThat(module).as("il modulo della settimana prenotata").isGreaterThan(0);
        // Fino alla fine del modulo, non del file: un modulo scritto dopo (gli orari, 30/09) puo' spedire il suo modulo.
        String block = js.substring(module, js.indexOf("})();", module));

        assertThat(block)
                .as("nessun invio al rilascio: era form.requestSubmit()")
                .doesNotContain("form.requestSubmit");
        assertThat(block)
                .contains("somethingToSave(")
                .as("e il giorno finisce nel campo che il salva spedisce")
                .contains(".agenda-day-field");
    }

    /**
     * Al salvataggio arrivano tutte le sedute della settimana, non solo quelle spostate: la pagina
     * non sa quali sono state toccate e non deve saperlo. Chi era gia' sul suo giorno esce subito,
     * quindi non finisce nel log, non butta la cache e non conta come spostamento.
     */
    @Test
    @DisplayName("una seduta gia' sul suo giorno non e' uno spostamento")
    void movingToTheSameDayCostsNothing() throws IOException {
        String service = withoutCodeComments(read(
                Path.of("src/main/java/app/hybrx/service/PlannedSessionService.java")));

        assertThat(service).contains("if (day.equals(session.getPlannedOn())) {");
        int check = service.indexOf("if (day.equals(session.getPlannedOn())) {");
        assertThat(check)
                .as("prima dello spostamento, del log e dell'invalidazione")
                .isLessThan(service.indexOf("session.moveTo(day);"));
        assertThat(service)
                .as("una richiesta rifiutata non ferma le altre")
                .contains("firstProblem = firstProblem == null ? errorKey : firstProblem;");
    }

    @Test
    @DisplayName("un post solo raccoglie tutti gli spostamenti")
    void oneEndpointTakesTheLot() throws IOException {
        String controller = withoutCodeComments(read(CONTROLLER));

        assertThat(controller).contains("@PostMapping(\"/planned/move\")");
        assertThat(controller)
                .as("legge i campi con lo stesso lettore della settimana proposta")
                .contains("planned.moveAll(currentUserProvider.get().id(), daysIn(fields))");
        assertThat(controller)
                .as("lo spostamento singolo resta, ed e' la strada di chi non ha JavaScript")
                .contains("@PostMapping(\"/planned/{sessionId}/move\")");
    }

    /**
     * E accanto al salva, l'uscita.
     *
     * <p><i>"Salva ma anche annulla modifiche."</i> Senza, l'unica uscita da una riorganizzazione
     * sbagliata era salvarla e disfarla a mano: quattro sedute trascinate sul giorno sbagliato si
     * rimettono a posto solo trascinandole di nuovo, una per una, e fino ad allora la barra resta lì
     * a dire che qualcosa è cambiato. <b>Un cambiamento che si può solo confermare non è una bozza,
     * è un errore già fatto.</b>
     *
     * <p>Ricarica, e per una volta non è pigrizia: finché la barra è visibile <b>niente è stato
     * spedito</b> — è tutto il senso di questa barra — quindi la verità è ancora quella del server.
     * Disfare gli spostamenti a mano vorrebbe dire tenere da parte una copia della settimana di
     * partenza e saperla riapplicare: lo stesso risultato, scritto due volte, con un secondo posto in
     * cui può sbagliarsi.
     */
    @Test
    @DisplayName("la barra porta anche l'annulla, e l'annulla ricarica")
    void theBarAlsoDiscards() throws IOException {
        String bar = withoutMarkupComments(read(Path.of(
                "src/main/resources/templates/fragments/save-bar.html")));

        assertThat(bar)
                .contains("data-discard")
                .contains("th:text=\"#{save.discard}\"");
        assertThat(bar)
                .as("secondario e prima del salva: è l'uscita, non la conclusione")
                .containsSubsequence("btn-secondary btn-small\" type=\"button\" data-discard",
                        "btn-primary btn-small\" type=\"submit\"");

        assertThat(withoutCodeComments(read(JS)))
                .contains("event.target.closest('[data-discard]')")
                .contains("location.reload();");
    }

    /**
     * Sul telefono la barra non deve diventare una seconda bottom-bar larga quasi tutto lo schermo.
     * Stato, annulla e salva restano sulla stessa riga: la copia breve di "Annulla" e le colonne
     * minmax consentono di tenere i 44px di altezza dei bottoni senza farli uscire dalla pillola.
     */
    @Test
    @DisplayName("stretta, la barra resta una sola riga compatta")
    void onANarrowScreenItStaysCompact() throws IOException {
        String css = withoutCodeComments(read(CSS));

        int rule = css.indexOf(".save-float {");
        assertThat(rule).isGreaterThan(0);
        String block = css.substring(rule, css.indexOf("}", rule));

        assertThat(block)
                .contains("display: grid")
                .contains("grid-template-columns:")
                .contains("width: min(292px, calc(100vw - 32px))")
                .contains("transform: translateX(-50%)");
        assertThat(css)
                .as("lo stato separa visivamente le due azioni senza creare una seconda riga")
                .contains(".save-float-warn {")
                .contains("border-right: 1px solid var(--line);")
                .as("anche sotto 340px non torna larga quasi quanto tutto lo schermo")
                .contains("width: min(284px, calc(100vw - 24px));");
    }

    /**
     * Ogni pagina con un modulo da modificare porta la barra, e la porta dal frammento.
     *
     * <p>Le pagine con piu' moduli piccoli - il peso, i pasti - restano fuori di proposito: una barra
     * che salva un modulo solo deve poterne indicare uno solo, e su quelle pagine non c'e' un modulo
     * "principale" da indicare.
     */
    @Test
    @DisplayName("obiettivi e coach hanno la barra, e ognuna dice quale modulo salva; il profilo no")
    void everyEditablePageCarriesIt() throws IOException {
        record Page(String file, String formId) { }
        for (Page page : new Page[] {
                new Page("user/goals.html", "goals-form"),
                new Page("ai/coach.html", "coach-tone-form"),
                new Page("training/planned.html", "agenda-moves") }) {

            String markup = withoutMarkupComments(
                    read(Path.of("src/main/resources/templates/" + page.file())));
            assertThat(markup)
                    .as(page.file() + " porta la barra")
                    .contains("~{fragments/save-bar :: floating('" + page.formId() + "')}");
            assertThat(markup)
                    .as(page.file() + " ha il modulo che la barra indica")
                    .contains("id=\"" + page.formId() + "\"");
        }

        // LA SCHEDA PALESTRA NON CE L'HA PIU', e questa e' la riga che lo dice a voce alta.
        // La barra esiste perche' su una pagina lunga il salva finisce sotto la tastiera; da
        // quando la scheda si modifica in un foglio modale, il suo salva e' la riga fissa in
        // fondo al foglio - sempre sotto il pollice - e una barra dietro allo sfondo inerte non
        // si potrebbe nemmeno premere.
        String planPage = withoutMarkupComments(read(
                Path.of("src/main/resources/templates/plan/index.html")));
        String planBuilder = withoutMarkupComments(read(
                Path.of("src/main/resources/templates/fragments/plan-builder.html")));
        assertThat(planPage)
                .as("il salva della scheda sta nel foglio, non in sovraimpressione")
                .doesNotContain("save-bar :: floating");
        assertThat(planBuilder)
                .as("il modulo salvato vive nel frammento che viene renderizzato nella pagina")
                .contains("id=\"plan-save\"")
                .as("e il bottone che lo manda e' quello del foglio, con la spunta del check-up")
                .contains("data-plan-edit-save")
                .contains("class=\"btn btn-primary checkin-submit\"")
                .as("non restano i vecchi comandi permanenti di modifica e salvataggio")
                .doesNotContain("plan-edit-btn", "plan-save-bar", "#{plan.saveAll}");

        // E IL PROFILO NEMMENO, dal taglio 9 (27/09): era un modulo lungo tre schermate con la barra;
        // ora ogni cosa si cambia nel suo foglio, e ogni foglio ha il suo salva in fondo. Una barra che
        // salvasse «il profilo» non avrebbe un modulo da indicare.
        String profile = withoutMarkupComments(read(
                Path.of("src/main/resources/templates/user/profile.html")));
        assertThat(profile)
                .as("i salva del profilo stanno nei fogli")
                .doesNotContain("save-bar :: floating", "profile-form")
                .contains("class=\"btn btn-primary checkin-submit\"");
    }

    /**
     * Un campo scritto da script non emette niente, quindi il trascinamento lo dice a voce - e la
     * barra lo sente come sente qualunque altra modifica. Una regola sola per tutte le pagine.
     */
    @Test
    @DisplayName("la barra compare quando il modulo che sorveglia cambia")
    void theBarListensToItsOwnForm() throws IOException {
        String js = withoutCodeComments(read(JS));

        assertThat(js).contains("document.querySelectorAll('.save-float[data-watch]')");
        assertThat(js)
                .as("chiede al campo a quale modulo appartiene, cosi' vale anche per i campi"
                        + " agganciati per attributo form")
                .contains("field.form ? field.form.id : null");
        assertThat(js)
                .as("la barra generale resta in ascolto degli eventi del modulo")
                // Attraverso hybrxPagina dal 01/10: lo stesso ascolto sul documento, tolto quando la
                // pagina cambia senza ricaricare (o resterebbe a sorvegliare una barra buttata via).
                .contains("pagina.ascolta(document, 'input', reveal, true)")
                .contains("pagina.ascolta(document, 'change', reveal, true)");
        assertThat(js)
                .as("la scheda mostra la propria barra anche direttamente, senza dipendere da un evento sintetico")
                .contains("document.querySelector('.save-float[data-watch=\"plan-save\"]')")
                .contains("if (bar) bar.hidden = false;");
    }

    @Test
    @DisplayName("anche le modifiche strutturali della scheda scoprono lo stesso salva")
    void everyPlanMutationMakesTheDraftDirty() throws IOException {
        String js = withoutCodeComments(read(JS));
        String builder = withoutMarkupComments(read(
                Path.of("src/main/resources/templates/fragments/plan-builder.html")));

        assertThat(builder)
                .as("nome e note appartengono al modulo sorvegliato")
                .contains("form=\"plan-save\"")
                .contains("data-plan-field=\"exercise-notes\"")
                .contains("data-plan-draft-remove-exercise")
                .contains("data-plan-draft-remove-set")
                .contains("data-plan-draft-add-set")
                .doesNotContain("data-plan-draft-add-exercise")
                .contains("data-plan-add-exercise");

        assertThat(js)
                .as("togli, + serie e riordino restano locali finche' non si conferma")
                .contains("function markDirty()")
                .contains("markDirty();")
                .contains("exercise.remove();")
                .contains("setRow.remove();")
                .contains("addDraftSet(")
                // Il riordino trascinando avviene nel browser e si limita a sporcare la bozza:
                // era `planDrag.changed`, da quando lo scambio avviene al rilascio e' questo.
                .contains("over.parentNode.insertBefore(moving,")
                .doesNotContain("target.appendChild(row)");

        assertThat(builder)
                .as("aggiungere un esercizio e' l'eccezione: salva subito il piano corrente")
                .contains("hx-include=\"#plan-save, [form='plan-save']\"");
    }
}
