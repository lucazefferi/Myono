package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.function.Consumer;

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

/**
 * I due «+» che restavano: scrivere un allenamento a mano, e segnare una gara.
 *
 * <p>Erano due pieghe che si aprivano dentro alla pagina — la forma giusta finché i fogli non
 * c'erano. Adesso aprono il foglio dal basso come tutto il resto: <i>«sicuramente storico
 * allenamenti e storico gara»</i>. Due comandi vicini che si comportano in modo diverso sono due
 * comandi da imparare invece di uno.
 *
 * <p><b>Resi, non letti.</b> Un frammento che non si rende lo fa in silenzio dentro alla pagina che
 * lo include, e una chiave mancante esce come {@code ??chiave_it??} solo a schermo. Qui si guarda
 * anche la <i>fine</i>: una resa troncata non chiude il tag che ha aperto.
 */
class TheTwoPlusesAreSheetsTest {

    @Test
    @DisplayName("i due riquadri aprono un foglio, e il foglio ha il salva del check-up")
    void bothOpenASheet() {
        record Caso(String template, String fragment, String id) { }

        for (Caso caso : new Caso[] {
                new Caso("fragments/manual-activity", "manualActivity", "manual-sheet"),
                new Caso("fragments/athlete-events", "athleteEvents", "event-sheet") }) {

            String html = render(caso.template(), caso.fragment(), context -> { });

            assertThat(html).as("%s: nessuna chiave mancante", caso.fragment())
                    .doesNotContain("??");
            // La piega si cerca PRIMA del foglio: dentro, dal 25/09, il foglio delle date ha la
            // sua «Altri dettagli», che e' una piega di campi e non il comando che apre.
            String prima = html.substring(0, Math.max(0, html.indexOf("<dialog")));
            assertThat(prima)
                    .as("%s: il comando apre il foglio, e non e' piu' una piega", caso.fragment())
                    .contains("data-sheet-open=\"" + caso.id() + "\"")
                    .as("%s: il segno nella sua casella (la spunta dell'allenamento fatto ha una classe in più, 06/10)",
                            caso.fragment())
                    .containsPattern("class=\"manual-entry-plus\\b")
                    .doesNotContain("<summary");
            assertThat(html)
                    .as("%s: il foglio e' quello del check-up, salva compreso", caso.fragment())
                    .contains("<dialog class=\"checkin-dialog\" id=\"" + caso.id() + "\"")
                    .contains("checkin-save-row")
                    .contains("checkin-submit")
                    .contains("data-sheet-save")
                    .contains("checkin-save-mark")
                    .contains("data-sheet-close")
                    .as("%s: e si e' reso fino in fondo", caso.fragment())
                    .contains("</dialog>");
        }
    }

    /**
     * Il foglio si riapre dove l'errore sta dentro, e non dove non c'è niente da leggere.
     *
     * <p>Un invio rifiutato lascia il messaggio dentro al foglio: se il foglio non si riapre,
     * l'applicazione ha detto «manca qualcosa» a una pagina che non lo mostra. Un salvataggio
     * riuscito no — lì la conferma è quello che compare nell'elenco, e un modulo vuoto che si
     * riapre direbbe che non è successo niente.
     */
    @Test
    @DisplayName("si riapre sull'errore, e non dopo un salvataggio riuscito")
    void itReopensOnlyOnAnError() {
        String rifiutato = render("fragments/manual-activity", "manualActivity",
                context -> context.setVariable("manualError", "manual.error.duration"));
        assertThat(rifiutato)
                .as("riaperto, con dentro il messaggio")
                .contains("data-sheet-autoopen")
                .contains("alert-error");

        String appenaArrivato = render("fragments/athlete-events", "athleteEvents",
                context -> { });
        assertThat(appenaArrivato)
                .as("chiuso: dopo un salvataggio riuscito la conferma e' la riga nuova"
                        + " nell'elenco, non un modulo vuoto che si riapre - e chi apre la pagina"
                        + " senza aver chiesto niente non si trova un foglio addosso")
                .doesNotContain("data-sheet-autoopen");
    }

    /**
     * Quello che si legge DOPO — le cifre della seduta, la domanda «Vuoi collegarla a un piano?» — sta fuori.
     *
     * <p>Dal 03/10 la domanda e' un frammento suo, {@code eventLinkSheet} (era l'offerta {@code eventOffer}),
     * che la pagina delle gare mette nella carta delle gare: {@code /events} rimanda sempre li', e dentro al
     * foglio della data - che dopo il salvataggio e' chiuso - non la leggerebbe nessuno.
     */
    @Test
    @DisplayName("cio' che si legge a foglio chiuso sta fuori dal foglio")
    void whatIsReadAfterwardsLivesOutsideTheSheet() throws java.io.IOException {
        Consumer<WebContext> domanda = context -> {
            context.setVariable("linkEvent", java.util.UUID.randomUUID());
            context.setVariable("linkEventKind", "race");
            context.setVariable("linkEventTitle", "Mezza di Verona");
        };
        assertThat(render("fragments/athlete-events", "eventLinkSheet", domanda))
                .contains("id=\"collega-evento\"")
                .contains("Mezza di Verona");
        assertThat(render("fragments/athlete-events", "eventSheet", domanda))
                .as("la domanda arriva DOPO il salvataggio, cioe' a foglio appena chiuso: dentro non"
                        + " la leggerebbe nessuno")
                .contains("<dialog")
                .doesNotContain("collega-evento");

        String source = Files.readString(
                Path.of("src/main/resources/templates/fragments/athlete-events.html"),
                java.nio.charset.StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
        int sheet = source.indexOf("th:fragment=\"eventSheet\"");
        int offer = source.indexOf("th:fragment=\"eventLinkSheet\"");
        assertThat(sheet).isGreaterThan(0);
        assertThat(offer).isGreaterThan(0);
        String sheetSource = source.substring(sheet, source.indexOf("</dialog>", sheet));
        assertThat(sheetSource)
                .as("e il foglio non la porta con se'")
                .doesNotContain("linkEvent")
                .doesNotContain("eventLinkSheet");
    }

    private static String render(String page, String fragment, Consumer<WebContext> model) {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");

        GenericApplicationContext spring = new GenericApplicationContext();
        spring.refresh();

        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        SpringMessageResolver resolver = new SpringMessageResolver();
        resolver.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(resolver);

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication
                .buildApplication(servletContext)
                .buildExchange(
                        new MockHttpServletRequest(servletContext), new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        model.accept(context);

        String html = ((TemplateEngine) engine).process(page, java.util.Set.of(fragment), context);
        // Scritto anche su disco: una regola di disegno si verifica guardandola, e un frammento
        // senza una pagina che lo contenga non si apre in un browser da nessun'altra parte.
        try {
            Files.createDirectories(Path.of("target/storico"));
            Files.writeString(Path.of("target/storico/" + fragment + ".html"),
                    "<!DOCTYPE html><html lang=\"it\" data-theme=\"dark\" data-accent=\"magenta\">"
                            + "<head><meta charset=\"utf-8\">"
                            + "<link rel=\"stylesheet\" href=\"css/app.css\">"
                            + "<link rel=\"stylesheet\" href=\"css/checkin.css\"></head>"
                            + "<body class=\"app-shell\">" + html
                            + "<script src=\"js/app.js\" defer></script></body></html>");
        } catch (java.io.IOException cannotWrite) {
            // Il file su disco è una comodità per guardarlo, non la prova: se non si scrive, la
            // prova vale lo stesso.
        }
        return html;
    }
}
