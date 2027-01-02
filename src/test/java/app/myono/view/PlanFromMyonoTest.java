package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import app.myono.dto.PlanDraftView;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;

/**
 * Myono propone una scheda, e la propone <em>dentro</em> il modulo che l'atleta sta compilando.
 *
 * <p><b>Chiesto così:</b> <i>"voglio uno step prima di tutto che mi permetta di scegliere che tipo
 * di scheda creare, personalizzata o fatta da Myono. Se scelgo Myono, mi deve proporre una scheda
 * che io poi posso modificare nello step successivo"</i>. E, sulla scheda già creata: <i>"lì vorrei
 * toglierlo, la voglio solo quando sto creando una nuova scheda"</i>.
 *
 * <p><b>Questa classe RENDE</b>, e non legge il sorgente, perché è l'unico modo di trovare le due
 * cose che qui possono rompersi in silenzio. La prima è un'espressione storta: i nomi dei campi sono
 * concatenazioni — {@code 'exercises[' + ${exRow.index} + '].sets[' + ...} — e una parentesi fuori
 * posto in un diff sembra a posto, mentre a schermo dà un modulo che si invia e non salva niente.
 * La seconda è peggio: un {@code #{...}} malformato ferma Thymeleaf <b>a metà pagina</b>, con stato
 * 200, e la risposta arriva troncata senza lo script in fondo — quattro difetti che sembrano
 * scollegati. È la lezione di {@code WhyDidYouSkipItTest}.
 *
 * <p>Il modulo vuoto e la proposta sono <b>lo stesso markup</b>: un {@link PlanDraftView} con un
 * esercizio e una serie è il ripiego, quindi il frammento non ha nessun ramo fra i due casi. Per
 * questo si rende due volte, con lo stesso frammento e due dati diversi.
 */
class PlanFromMyonoTest {

    private static final Path WIZARD = Path.of("src/main/resources/templates/plan/new.html");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/myono/controller/TrainingPlanController.java");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String withoutComments(String source) {
        return source.replaceAll("(?s)<!--.*?-->", "");
    }

    /**
     * Quello che la pagina disegna davvero, senza gli stampi.
     *
     * <p>Un {@code <template>} non si rende: è la sagoma che lo script clona per una riga in più, e
     * per definizione contiene un esercizio e una serie. Contarli insieme a quelli veri vuol dire
     * contare sempre uno di troppo — ed è la trappola che questo repository ha già pagato, con una
     * verifica che cercava una classe «in tutta la pagina» e la trovava nello stampo.
     */
    private static String whatIsDrawn(String html) {
        return html.replaceAll("(?s)<template\\b.*?</template>", "");
    }

    // ---------- il modulo vuoto ----------

    /**
     * Com'è sempre nato: un esercizio, una serie, nessun nome. Il ripiego vive in
     * {@link PlanDraftView#blank()} e non nel template, così il ciclo è uno solo.
     */
    @Test
    @DisplayName("senza proposta il modulo nasce con un esercizio e una serie")
    void theBlankFormIsOneExerciseWithOneSet() {
        String html = render(PlanDraftView.blank());

        assertThat(html)
                .contains("name=\"exercises[0].name\"")
                .contains("name=\"exercises[0].sets[0].reps\"")
                .contains("name=\"exercises[0].sets[0].weightKg\"")
                .contains("name=\"exercises[0].sets[0].restSeconds\"")
                .as("un esercizio solo, quindi nessun secondo indice")
                .doesNotContain("name=\"exercises[1]");
    }

    // ---------- la proposta ----------

    /**
     * <b>I valori arrivano scritti nei campi</b>, che è tutta la richiesta: la proposta si corregge,
     * non si guarda. Un modulo che mostra la proposta altrove e lascia i campi vuoti sarebbe la
     * stessa schermata di prima con un suggerimento sopra.
     */
    @Test
    @DisplayName("la proposta arriva dentro ai campi, pronta da correggere")
    void theProposalLandsInsideTheFields() {
        String html = render(proposal());

        assertThat(html)
                .as("il nome della scheda, proposto e modificabile")
                .contains("value=\"Spinta\"")
                .contains("name=\"exercises[0].name\"")
                .contains("value=\"Panca piana\"")
                .contains("name=\"exercises[1].name\"")
                .contains("value=\"Military press\"")
                .as("le ripetizioni: la meta' utile di una proposta, visto che i carichi non li da'")
                .contains("name=\"exercises[0].sets[0].reps\"")
                .contains("value=\"8\"")
                .contains("name=\"exercises[0].sets[1].reps\"")
                .contains("value=\"6-8\"")
                .contains("name=\"exercises[0].sets[0].restSeconds\"")
                .contains("value=\"90\"");
    }

    /**
     * <b>I carichi restano vuoti anche quando il modello ne manda uno.</b> Nessuno — allenatore in
     * carne e ossa compreso — può dire quanto deve spingere uno sconosciuto, e un numero scritto
     * sulla scheda è un numero che l'atleta proverà. {@code GymCardCheck} non li scrive a monte; qui si
     * verifica che il modulo non li rimetta comunque per conto suo.
     */
    @Test
    @DisplayName("il campo del carico resta vuoto: quello lo mette l'atleta")
    void theLoadIsLeftForTheAthlete() {
        String html = render(proposal());

        int field = html.indexOf("name=\"exercises[0].sets[0].weightKg\"");
        assertThat(field).isGreaterThan(0);
        // TUTTO il tag, non da name in poi: th:attr scrive i suoi attributi in fondo, quindi il
        // value puo' benissimo stare PRIMA del name - e una fetta che parte dal name non lo vede
        // e dice che il campo non c'e'. Stessa trappola delle verifiche di assenza: la fetta va
        // presa sulla cosa di cui si parla, che qui e' l'<input>.
        String input = html.substring(html.lastIndexOf("<input", field), html.indexOf('>', field));
        assertThat(input)
                .as("il campo c'e' ed e' vuoto: il posto per il carico, non un carico")
                .contains("value=\"\"");
    }

    /**
     * Due frasi per due lavori diversi: su un modulo vuoto si compila, su una proposta si
     * <b>corregge</b>. È l'unica riga che dice che quello che c'è scritto si può cambiare, invece di
     * essere una risposta già data.
     */
    @Test
    @DisplayName("la proposta dice che si puo' cambiare, il modulo vuoto no")
    void theCopyChangesWithTheDraft() {
        assertThat(render(proposal()))
                .contains("Questa è la proposta di Myono");
        assertThat(render(PlanDraftView.blank()))
                .doesNotContain("Questa è la proposta di Myono");
    }

    /**
     * Tutti chiusi, a righe strette (04/12, Luca: «E scheda palestra a righe strette»): la proposta si legge in una schermata, e
     * un tocco apre un esercizio alla volta. Fino al 04/12 il primo nasceva aperto.
     */
    @Test
    @DisplayName("gli esercizi della proposta arrivano chiusi, a righe strette")
    void noExerciseStartsOpen() {
        String drawn = whatIsDrawn(render(proposal()));

        // Le carte e non ogni <details>: dal 04/10 sotto ogni nome c'e' anche il consiglio con il suo «?».
        assertThat(drawn.split("<details class=\"plan-create-exercise-card\"", -1).length - 1)
                .as("i due esercizi proposti, senza lo stampo")
                .isEqualTo(2);
        assertThat(drawn.split(" open", -1).length - 1)
                .as("e nessuno nasce aperto")
                .isZero();
        assertThat(drawn).contains("plan-create-exercise-list is-glance");
    }

    // ---------- come ci si arriva ----------

    /**
     * <b>Non viene creata nessuna scheda finché l'atleta non preme in fondo.</b> È la promessa che
     * questa pagina faceva già — chi si ferma a metà non si ritrova una scheda vuota in libreria — e
     * una proposta che scrivesse sul database per poi farsi correggere l'avrebbe rotta. Per questo
     * l'endpoint chiama {@code draft} e non {@code write}.
     */
    @Test
    @DisplayName("proporre non scrive niente: si chiede una bozza, non una scheda")
    void proposingWritesNothing() throws IOException {
        String controller = read(CONTROLLER).replaceAll("(?s)/\\*.*?\\*/", "");

        int endpoint = controller.indexOf("@PostMapping(\"/plans/new/draft\")");
        assertThat(endpoint).isGreaterThan(0);
        String method = controller.substring(endpoint, controller.indexOf("\n    }", endpoint));

        assertThat(method)
                .contains("builder.propose(userId, brief)")
                .as("niente creazione, niente aggiunta, niente calendario: solo la proposta")
                .doesNotContain("plans.create")
                .doesNotContain("createAll")
                .doesNotContain("putOnTheCalendar")
                .doesNotContain("appendScanned")
                .doesNotContain("applyDraft");
    }

    /**
     * <b>Senza JavaScript funziona lo stesso.</b> Il bottone è un submit con {@code formaction}, non
     * un comando che vive solo di script: il modulo intero parte verso lo stesso indirizzo e torna
     * la pagina ricompilata. Con HTMX la richiesta è identica e torna solo il blocco dei passi —
     * le due risposte le decide il controller, come ovunque qui dentro.
     */
    @Test
    @DisplayName("il comando e' un submit vero, non solo un hx-post")
    void itWorksWithoutScripting() throws IOException {
        String wizard = withoutComments(read(WIZARD));

        assertThat(wizard)
                .contains("formaction=@{/plans/new/draft}")
                .as("e i campi obbligatori sono quelli dei passi dopo, quindi non deve validarli")
                .contains("formnovalidate")
                .contains("th:hx-post=\"@{/plans/new/draft}\"");

        String controller = read(CONTROLLER).replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(controller)
                .as("il frammento per HTMX, la pagina intera per un invio normale")
                .contains("return PLAN_CREATE_STEPS;")
                .contains("return creation(model, \"plan/new\");");
    }

    /**
     * Dopo lo swap il modulo è lo stesso e le righe dentro no, quindi {@code prepare} non rifarebbe
     * niente — il suo marcatore sta sul modulo. Senza il riaggancio le righe proposte resterebbero
     * senza accordione e senza sommario: si disegnano benissimo, e non funzionano.
     */
    @Test
    @DisplayName("dopo la proposta le righe nuove vengono riagganciate")
    void theSwappedRowsAreRewired() throws IOException {
        String script = read(JS).replaceAll("(?s)/\\*.*?\\*/", "");
        // Ristretto al blocco giusto: di htmx:afterSwap ce ne sono diversi in questo file, e il
        // primo e' quello della chat. Si parte dal marcatore che solo questo blocco nomina.
        int marker = script.indexOf("[data-plan-create-exercise-list], .gym-proposal')) return;");
        assertThat(marker).as("il riaggancio della creazione guidata").isGreaterThan(0);
        int at = script.lastIndexOf("htmx:afterSwap", marker);
        String block = script.substring(at, script.indexOf("});", marker));

        assertThat(block)
                .contains("updateControls(form)")
                .as("e si va all'ultimo passo: restare sulla domanda gia' risposta sembra un nulla di fatto")
                .contains("go(form, lastStep(form), true)");
    }

    /**
     * <b>Le carte della scelta non sono micro-etichette.</b> Sono {@code <label>} perché avvolgono un
     * radio, e in questo foglio <em>ogni</em> {@code <label>} è condensata, maiuscola, 11,5px e
     * spaziata 1,2 — il mestiere giusto per la parola sopra un campo, sbagliato per un titolo con
     * sotto una frase: si leggeva <i>"ME LA SCRIVE MYONO / TE NE PROPONE UNA DAI TUOI OBIETTIVI…"</i>,
     * tre righe di insegna al posto di una spiegazione.
     *
     * <p>Non andava rosso niente, perché si disegnava benissimo: l'ha preso il render. È la trappola
     * scritta in {@code CLAUDE.md} — un elemento preso dal vocabolario dei moduli per un lavoro che
     * non è quello di un modulo deve rimettere a posto la regola globale — e questa prova la tiene
     * ferma, perché la prossima riscrittura di quel blocco la perderebbe senza accorgersene.
     */
    @Test
    @DisplayName("le carte della scelta rimettono a posto lo stile globale delle etichette")
    void theChoiceCardsUndoTheGlobalLabelStyling() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"),
                        StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");

        int rule = css.indexOf(".plan-create-choice-card {");
        assertThat(rule).isGreaterThan(0);
        String block = css.substring(rule, css.indexOf('}', rule));

        assertThat(block)
                .as("il maiuscolo delle micro-etichette non vale per un titolo con una frase sotto")
                .contains("text-transform: none")
                .contains("letter-spacing: normal")
                .as("ne' il corpo condensato da 11,5px")
                .contains("font-family: inherit")
                .contains("font-size: inherit");
    }

    // ---------- gli aiutanti ----------

    /**
     * La proposta arriva spiegata: il perché della scheda in cima, e come si esegue ogni esercizio
     * già scritto nel suo campo note.
     *
     * <p><b>Chiesto così:</b> <i>"quando Myono crea la scheda sarebbe bello avere anche una breve
     * spiegazione della scheda che ti ha creato, e ogni esercizio nel campo note deve avere una
     * breve spiegazione di come eseguire l'esercizio"</i>.
     *
     * <p><b>Reso, non letto</b>, e qui serve davvero: le note stanno in un {@code <textarea>}, che
     * tiene il suo contenuto fra i tag e non in un attributo. Un {@code th:value} lì dentro non
     * scrive niente e non dà nessun errore — il campo esce vuoto e il diff sembra a posto.
     *
     * <p>Il campo nascosto non è un doppione del paragrafo: quello si legge adesso, questo porta la
     * spiegazione fino alla colonna e la rende rileggibile fra due mesi, aprendo la scheda.
     */
    @Test
    @DisplayName("il perche' della scheda e le note di esecuzione arrivano nel modulo")
    void theProposalArrivesExplained() {
        String html = render(proposal());

        assertThat(html)
                .as("il perche', in cima al blocco che arriva con la proposta")
                .contains("Spinge il torace e le spalle, con la panca per prima.")
                .as("e portato fino al salvataggio da un campo nascosto")
                .contains("<input type=\"hidden\" name=\"summary\"")
                .as("le note dentro al textarea, che le tiene fra i tag")
                .contains("Scapole strette, il bilanciere scende allo sterno.</textarea>")
                .contains("In piedi, addome contratto, non inarcare la schiena.</textarea>");
    }

    /**
     * <b>Il modulo vuoto non mostra niente di tutto questo.</b> Chi scrive la scheda da sé non ha
     * nessuna spiegazione da leggere, e un riquadro vuoto in cima al passo del nome è peggio del
     * riquadro che non c'è — è anche il caso in cui un campo nascosto vuoto manderebbe al
     * salvataggio una stringa che poi qualcuno dovrebbe ripulire.
     */
    @Test
    @DisplayName("sul modulo vuoto non c'e' ne' il perche' ne' il campo nascosto")
    void theBlankFormCarriesNeither() {
        String html = render(PlanDraftView.blank());

        assertThat(html)
                .doesNotContain("plan-create-why")
                .doesNotContain("name=\"summary\"");
    }

    /** Una giornata come la manda il coach: due esercizi, ripetizioni e recuperi, nessun carico. */
    private static PlanDraftView proposal() {
        return new PlanDraftView("Spinta", "Spinge il torace e le spalle, con la panca per prima.",
                List.of(
                        new ScannedExercise("Panca piana", List.of(
                                new ScannedSet("8", null, (short) 90),
                                new ScannedSet("6-8", null, (short) 120)),
                                "Scapole strette, il bilanciere scende allo sterno."),
                        new ScannedExercise("Military press", List.of(
                                new ScannedSet("10", null, (short) 75)),
                                "In piedi, addome contratto, non inarcare la schiena.")));
    }

    /**
     * Il frammento, reso davvero.
     *
     */
    private static String render(PlanDraftView draft) {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");
        templates.setOrder(1);

        GenericApplicationContext spring = new GenericApplicationContext();
        spring.refresh();

        // I testi veri, perche' meta' di cio' che si verifica qui e' che ci siano.
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");

        SpringMessageResolver copy = new SpringMessageResolver();
        copy.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(copy);

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication
                .buildApplication(servletContext)
                .buildExchange(
                        new MockHttpServletRequest(servletContext), new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        context.setVariable("draft", draft);
        return ((TemplateEngine) engine).process("fragments/plan-create", Set.of("steps"), context);
    }
}
