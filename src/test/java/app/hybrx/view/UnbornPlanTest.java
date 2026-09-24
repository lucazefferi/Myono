package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.dto.PlanExerciseView;
import app.hybrx.dto.PlanSetView;
import app.hybrx.dto.TrainingPlanView;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.templateresolver.StringTemplateResolver;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

/**
 * Una scheda che non esiste ancora, e i tre comandi che non le appartengono.
 *
 * <p><i>"Non ha senso avere comandi per eseguire eliminare e modificare una scheda che NON ESISTE
 * ANCORA"</i>. Il "+" della libreria crea la riga e porta dritto nell'editor, quindi la prima cosa
 * che si vedeva di una scheda nuova erano "Esegui" spento, "Elimina" rosso e "Modifica" su zero
 * esercizi.
 *
 * <p>Il test rende davvero il frammento e guarda cosa esce, invece di cercare una riga nel file:
 * l'inclusione e la condizione sullo stesso tag e' l'errore classico di questo progetto, e
 * renderebbe il blocco comunque con il sorgente perfettamente giusto da leggere.
 */
class UnbornPlanTest {

    private static final String CALL =
            "<th:block th:replace=\"~{fragments/plan-builder :: builder}\"></th:block>";

    private static TrainingPlanView empty() {
        return new TrainingPlanView(UUID.randomUUID(), "Scheda", null, List.of(), 0);
    }

    private static TrainingPlanView withSet(PlanSetView set) {
        return new TrainingPlanView(UUID.randomUUID(), "Push Day", null,
                List.of(new PlanExerciseView(UUID.randomUUID(), "Panca piana", null, List.of(set))),
                1);
    }

    private static TrainingPlanView withOneExercise() {
        return new TrainingPlanView(UUID.randomUUID(), "Push Day", null,
                List.of(new PlanExerciseView(UUID.randomUUID(), "Panca piana", null, List.of())),
                0);
    }

    /** Il frammento reso, con addosso solo quello che gli serve per stare in piedi. */
    private static String render(TrainingPlanView plan) {
        return render(plan, Map.of());
    }

    /**
     * Lo stesso, con in piu' quello che il controller mette nel modello - anche attraverso un
     * redirect ({@code TheBuilderSaysWhyAfterARedirectTest}).
     */
    static String render(TrainingPlanView plan, Map<String, ?> model) {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");
        templates.setCheckExistence(true);
        templates.setOrder(1);

        StringTemplateResolver host = new StringTemplateResolver();
        host.setTemplateMode(TemplateMode.HTML);
        host.setOrder(2);

        GenericApplicationContext spring = new GenericApplicationContext();
        spring.refresh();

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.addTemplateResolver(host);

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication
                .buildApplication(servletContext)
                .buildExchange(
                        new MockHttpServletRequest(servletContext), new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        // Fuori da Spring MVC nessuno lo mette nel modello, e senza SpEL non ha dove valutare.
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        context.setVariable("plan", plan);
        // Le due porte del modello sono un'altra storia: chiuse, cosi' resta la scheda e basta.
        context.setVariable("writeAvailable", false);
        model.forEach(context::setVariable);
        return engine.process(CALL, context);
    }

    @Test
    @DisplayName("su una scheda vuota non c'e' niente da eseguire, ma si puo' ancora eliminare dall'editor")
    void anEmptyScheduleHasNoCommands() {
        String markup = render(empty());

        assertThat(markup)
                .as("la fila delle azioni di una scheda pronta non viene disegnata")
                .doesNotContain("plan-actions");
        // Il modulo per cancellarla si riconosce dalla sua azione: la classe che lo segnava non
        // aveva regole ne' lettori, ed e' uscita con la potatura del giro 4 (S-200).
        assertThat(markup)
                .as("restano istruzioni e una via per cancellare una bozza vuota")
                .contains("plan-unborn")
                .containsPattern("action=\"/plans/[0-9a-f-]+/delete\"");
    }

    @Test
    @DisplayName("basta un esercizio perche' i tre comandi tornino")
    void oneExerciseBringsThemBack() {
        String markup = render(withOneExercise());

        assertThat(markup)
                .as("esegui, elimina e modifica su una scheda che ormai esiste")
                .contains("plan-actions");
        assertThat(markup).doesNotContain("plan-unborn");
    }

    /**
     * Su una scheda vuota il comando è uno solo, e non chiede niente.
     *
     * <p>Ha avuto tre forme. Un contatore — «quante serie?» — con le righe vuote da riempire una per
     * una; poi un modulo intero come quello della creazione guidata, nome, note e serie dentro; e
     * adesso nessun modulo affatto: <i>"aggiungi esercizio deve creare direttamente una nuova card
     * con nome Nuovo esercizio con una serie vuota, se la apri puoi modificarla"</i>.
     *
     * <p>La regola che è sopravvissuta a tutte e tre: <b>non si torna sulla scheda una seconda volta
     * per finire l'esercizio</b>. Prima perché l'esercizio si scriveva tutto in una volta, adesso
     * perché non c'è niente da scrivere prima — la carta esiste già e si corregge dove si corregge
     * tutto il resto.
     */
    @Test
    @DisplayName("su una scheda vuota il comando crea e basta, senza campi da compilare")
    void theCommandAsksForNothing() {
        String markup = render(empty());

        assertThat(markup)
                .as("un bottone che manda, non un modulo da riempire")
                .contains("class=\"plan-add-new\"")
                .doesNotContain("name=\"exerciseName\"")
                .doesNotContain("name=\"setReps\"")
                .doesNotContain("name=\"setRestSeconds\"");
    }

    /**
     * Una serie vergine si disegna come i suoi campi, una scritta come una riga da leggere.
     *
     * <p>E' il difetto per cui la prima versione del contatore e' stata ritirata: apriva tre serie e
     * sullo schermo comparivano tre righe che dicevano solo "90s", senza modo di scriverci dentro se
     * non scoprendo l'interruttore "Modifica scheda" in cima alla pagina.
     */
    @Test
    @DisplayName("la riga vergine e' gia' aperta, quella scritta no")
    void aBlankSetComesOpen() {
        String blank = render(withSet(new PlanSetView(UUID.randomUUID(), (short) 1, null, null, null)));
        assertThat(onScreen(blank))
                .as("nessuno ci ha ancora scritto niente: e' una riga da compilare")
                .contains("plan-set-blank");

        String written = render(withSet(
                new PlanSetView(UUID.randomUUID(), (short) 1, "8", null, (short) 90)));
        assertThat(onScreen(written))
                .as("una serie scritta si legge, e si corregge da Modifica scheda")
                .doesNotContain("plan-set-blank");
    }

    /**
     * La pagina senza gli stampi.
     *
     * <p>Il costruttore porta un {@code <template>} con dentro una serie vergine: e' lo stampo che lo
     * script clona quando si preme il "+", e un {@code <template>} <b>non si rende</b> — il browser
     * ne tiene il contenuto da parte, inerte. Per chi legge il sorgente sono caratteri come tutti gli
     * altri, e un controllo che verifica un'assenza li pesca e fallisce su una riga che nessuno vede.
     *
     * <p>E' l'ennesima variante della trappola di casa: <b>i controlli sulle assenze vanno ristretti
     * al testo di cui parlano.</b> Prima erano i commenti, qui e' lo stampo.
     */
    private static String onScreen(String html) {
        return html.replaceAll("(?s)<template\\b.*?</template>", "");
    }

    @Test
    @DisplayName("il + apre la serie dopo, e non porta campi con se'")
    void thePlusCarriesNoFields() {
        String markup = render(withSet(
                new PlanSetView(UUID.randomUUID(), (short) 1, "8", null, (short) 90)));

        assertThat(markup).contains("plan-set-plus");
        assertThat(markup)
                .as("la riga di campi non sta piu' sotto in attesa di essere spedita")
                .doesNotContain("name=\"weightKg\"");
    }
}
