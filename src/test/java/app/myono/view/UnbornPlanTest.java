package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.PlanExerciseView;
import app.myono.dto.TrainingPlanView;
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

    private static TrainingPlanView withOneExercise() {
        return new TrainingPlanView(UUID.randomUUID(), "Push Day", null,
                List.of(new PlanExerciseView(UUID.randomUUID(), "Panca piana", null, List.of(), null)),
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
     * Dal 04/12 (DA-FARE §120) la scheda vuota si scrive nella bozza, come la creazione: una carta vuota da scrivere, senza id,
     * e «+ Aggiungi esercizio» e «+ Aggiungi serie» sono dello script - nessun comando del server, nessun salvataggio prima di
     * «Salva modifiche».
     */
    @Test
    @DisplayName("la scheda vuota e' una bozza con una carta da scrivere, e i «+» sono dello script")
    void anEmptyScheduleIsADraftToWrite() {
        String markup = render(empty());
        String draft = TemplatePages.element(markup, "id=\"palestra\"").replaceAll("(?s)<template.*?</template>", "");

        assertThat(draft).as("la bozza c'e'").isNotEmpty();
        assertThat(draft.split("<details class=\"plan-create-exercise-card\"", -1)).as("una carta").hasSize(2);
        assertThat(draft).contains("name=\"exercises[0].name\"").contains("name=\"exercises[0].sets[0].reps\"")
                .as("una carta nuova non ha un id da riscrivere").doesNotContainPattern("name=\"exercises\\[0\\]\\.id\"[^>]*value=\"[0-9a-f]");
        assertThat(draft).containsPattern("<button[^>]*class=\"[^\"]*\\bsession-add-set\\b[^\"]*\"[^>]*type=\"button\"[^>]*data-plan-create-add-set")
                .contains("data-plan-create-add-exercise")
                .as("nessun comando del server dentro alla bozza").doesNotContain("name=\"command\"").doesNotContain("value=\"addSet\"");
        assertThat(markup).as("e il vecchio «Aggiungi esercizio» che salvava non c'e' piu'").doesNotContain("class=\"plan-add-new\"");
    }
}
