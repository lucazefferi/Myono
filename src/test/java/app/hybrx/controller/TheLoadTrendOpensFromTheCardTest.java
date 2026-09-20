package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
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

import app.hybrx.dto.LoadTrendView;
import app.hybrx.dto.WorkoutExerciseLogView;
import app.hybrx.dto.WorkoutSessionView;
import app.hybrx.dto.WorkoutSetLogView;

/**
 * Il trend carichi sulla carta dell'esercizio, e il foglio che apre.
 *
 * <p>Reso e non letto: il markup di questa schermata si legge bene anche quando è sbagliato —
 * un frammento che finisce dentro al modulo delle serie, una miniatura che non compare perché la
 * mappa è vuota, una curva tornata a essere una spezzata. Niente di tutto questo va in rosso da
 * solo.
 */
class TheLoadTrendOpensFromTheCardTest {

    private static final UUID ESERCIZIO = UUID.randomUUID();

    private static LoadTrendView trend(boolean conRipetizioni) {
        List<LoadTrendView.Session> sedute = List.of(
                new LoadTrendView.Session(LocalDate.of(2026, 8, 4), new BigDecimal("60"),
                        conRipetizioni ? "8" : null),
                new LoadTrendView.Session(LocalDate.of(2026, 9, 1), new BigDecimal("65"),
                        conRipetizioni ? "6" : null),
                new LoadTrendView.Session(LocalDate.of(2026, 9, 20), new BigDecimal("70"),
                        conRipetizioni ? "8" : null));
        return new LoadTrendView("Panca piana", sedute);
    }

    /**
     * <b>La voce sta fuori dal modulo delle serie</b>, ed è la parte che non si vede leggendo: un
     * bottone dentro a un {@code <form>} è un invio, e su questa carta la stessa forma è già
     * costata una sessione — «rimuovi esercizio» finiva per salvare l'esercizio.
     */
    @Test
    @DisplayName("la voce apre il foglio, e sta fuori dal modulo delle serie")
    void theEntrySitsOutsideTheSetsForm() {
        String html = card(true);

        int voce = html.indexOf("session-trend-entry");
        assertThat(voce).as("la voce c'e'").isGreaterThan(0);
        assertThat(html.substring(0, voce))
                .as("e il modulo delle serie si e' gia' chiuso")
                .contains("</form>");
        String bottone = html.substring(voce, html.indexOf("</button>", voce));
        assertThat(bottone)
                .as("non e' un invio, e chiede il foglio dove il foglio sta")
                .contains("type=\"button\"")
                .contains("/trend\"")
                .contains("hx-target=\"#trend-slot\"");
    }

    /**
     * <b>Sulla riga del nome c'è solo il numero.</b> <i>"Il trend nei titoli deve avere solo il
     * numero tipo 8,5 kg, non la riga gialla, altrimenti i titoli lunghi vanno troppo a capo, e
     * questa regola vale ovunque."</i> La miniatura era larga ottantaquattro pixel e li toglieva al
     * nome; la curva sta nel foglio, dove si guarda davvero.
     */
    @Test
    @DisplayName("nel titolo c'e' lo scarto e basta, niente curva")
    void onlyTheNumberSitsOnTheNameRow() {
        String html = card(true);
        // La testa della CARTA dell'esercizio: la pagina ne ha altre - la piega "quando si e'
        // svolto" e' un <summary> pure lei, e viene prima.
        int carta = html.indexOf("class=\"card session-exercise\"");
        String testa = html.substring(html.indexOf("<summary", carta),
                html.indexOf("</summary>", carta));

        assertThat(testa)
                .as("lo scarto, sulla riga del nome")
                .contains("class=\"session-trend\"")
                .contains("+10 kg")
                .as("e nessun disegno che rubi spazio al nome")
                .doesNotContain("<svg")
                .doesNotContain("trend-line");
    }

    /**
     * <b>Senza andamento la voce c'è lo stesso, la miniatura no.</b>
     *
     * <p><i>"Falla comparire sempre con quel messaggio."</i> Una funzione che non compare è una
     * funzione che non c'è: senza la voce, il trend sembrava non esistere invece che non avere
     * ancora dati da mostrare. La miniatura resta legata ai dati, perché una curva tirata
     * attraverso un punto solo racconterebbe una stabilità che nessuno ha misurato.
     */
    @Test
    @DisplayName("senza andamento resta la voce, e a dire cosa manca e' il foglio")
    void withoutATrendTheEntryIsStillThere() {
        String html = card(false);

        assertThat(html)
                .as("la voce c'e' comunque")
                .contains("session-trend-entry")
                .as("e senza andamento non c'e' nemmeno il numero")
                .doesNotContain("trend-delta");
    }

    /** E il foglio, aperto senza dati, dice cosa serve perché il grafico cominci. */
    @Test
    @DisplayName("il foglio senza dati dice cosa manca, invece di aprirsi vuoto")
    void anEmptySheetSaysWhatIsMissing() {
        String html = render("fragments/load-trend", "sheet",
                ctx -> ctx.setVariable("trend",
                        new LoadTrendView("Panca piana", java.util.List.of())));

        assertThat(html)
                .as("il messaggio, e il nome dell'esercizio in cima")
                .contains("Servono almeno due sedute con un carico segnato")
                .contains("Panca piana")
                .as("e nessun grafico da guardare")
                .doesNotContain("trend-line")
                .doesNotContain("trend-row");
    }

    /**
     * Il foglio: la curva, i carichi veri sull'asse, e ogni seduta con le sue ripetizioni — che
     * sono ciò che impedisce al grafico di raccontare una salita che non c'è stata.
     */
    @Test
    @DisplayName("il foglio disegna la curva e scrive le ripetizioni di ogni seduta")
    void theSheetDrawsTheCurveAndTheReps() {
        String html = render("fragments/load-trend", "sheet",
                ctx -> ctx.setVariable("trend", trend(true)));

        assertThat(html)
                .as("una curva, non una spezzata")
                .contains("<path class=\"trend-line\" fill=\"none\" d=\"M ")
                .doesNotContain("<polyline")
                .as("l'asse porta i carichi fatti")
                .contains(">70<").contains(">65<").contains(">60<")
                .as("e ogni seduta le sue ripetizioni: 65 per 6 dopo 60 per 8 non e' una salita")
                .contains("\u00d7 6")
                .contains("La serie più pesante di ogni seduta");
    }

    /**
     * Il segno «sali di carico» è un'icona disegnata, non un'emoji.
     *
     * <p><i>"Cambia l'icona del braccio muscolo, quando mi consigli di salire."</i> Era 💪 con un
     * «+» accanto: l'unico pezzo della schermata che cambia faccia da un telefono all'altro, e che
     * il colore dell'accento non lo prende perché ce l'ha addosso. Tre segni resi e guardati — la
     * freccia, le barre, il bilanciere con la freccia — e la freccia è l'unica che a diciannove
     * pixel non si confonde con la miniatura del trend due centimetri più in là.
     */
    @Test
    @DisplayName("il segno \"sali di carico\" e' una freccia disegnata, non un'emoji")
    void theRaiseBadgeIsADrawnArrow() {
        String tracker = leggi("src/main/resources/templates/fragments/workout-tracker.html");
        String icone = leggi("src/main/resources/templates/fragments/icons.html");

        int badge = tracker.indexOf("coach-raise-badge");
        String segno = tracker.substring(badge, tracker.indexOf("</span>", badge));
        assertThat(segno)
                .as("l'icona della raccolta, non un carattere")
                .contains("icon('raise')");
        assertThat(tracker)
                .as("e l'emoji non c'e' piu' da nessuna parte in questa schermata")
                .doesNotContain("\uD83D\uDCAA");
        assertThat(icone)
                .as("la freccia e' disegnata con due segmenti, non ricalcata a occhio")
                .contains("th:case=\"'raise'\"")
                .contains("M12 19V5");
    }

    /**
     * <b>Anche da «modifica scheda», e dalla stessa voce.</b> <i>"Devo poter vedere il trend anche
     * in modifica scheda e storico."</i> Lo storico ce l'aveva già — una seduta passata si apre con
     * la stessa schermata dell'allenamento — mentre il costruttore no, ed è il posto dove si decide
     * il carico della prossima volta: è lì che sapere come è andata finora serve davvero.
     *
     * <p>Stessa regola del modulo: un bottone dentro al costruttore è un invio, quindi premere
     * «trend carichi» avrebbe salvato la scheda.
     */
    @Test
    @DisplayName("la voce c'e' anche nel costruttore, fuori da ogni modulo")
    void theBuilderHasTheEntryToo() {
        String html = scheda();

        int voce = html.indexOf("plan-trend-entry");
        assertThat(voce).as("la voce c'e'").isGreaterThan(0);
        String bottone = html.substring(voce, html.indexOf("</button>", voce));
        assertThat(bottone)
                .as("non e' un invio, e chiede il foglio dove il foglio sta")
                .contains("type=\"button\"")
                .contains("/trend\"")
                .contains("hx-target=\"#trend-slot\"");

        String fino = html.substring(0, voce);
        assertThat(fino.lastIndexOf("<form")).as("l'ultimo modulo aperto prima della voce...")
                .isLessThan(fino.lastIndexOf("</form>"));

        assertThat(leggi("src/main/resources/templates/plan/index.html"))
                .as("e la pagina ha il posto dove il foglio arriva, una volta sola")
                .contains("id=\"trend-slot\"");
    }

    /**
     * <b>E nel titolo della scheda in lettura c'è lo scarto, non la curva.</b> <i>"Il trend nei
     * titoli deve avere solo il numero tipo 8,5 kg, non la riga gialla, altrimenti i titoli lunghi
     * vanno troppo a capo, e questa regola vale ovunque"</i> — quindi vale anche qui, dove i nomi
     * degli esercizi sono gli stessi e lo spazio è lo stesso.
     */
    @Test
    @DisplayName("nel titolo della scheda c'e' lo scarto e basta, niente curva")
    void onlyTheNumberSitsOnThePlanNameRow() {
        String html = scheda();

        int riga = html.indexOf("plan-read-name");
        String testa = html.substring(riga, html.indexOf("</span>", html.indexOf("session-trend", riga)));
        assertThat(testa)
                .as("lo scarto, sulla riga del nome")
                .contains("+10 kg")
                .as("e nessun disegno che rubi spazio al nome")
                .doesNotContain("<svg")
                .doesNotContain("trend-line");
    }

    private static String scheda() {
        return render("fragments/plan-builder", "builder", ctx -> {
            app.hybrx.dto.PlanSetView serie = new app.hybrx.dto.PlanSetView(UUID.randomUUID(),
                    (short) 1, "8", new BigDecimal("70"), (short) 90);
            app.hybrx.dto.PlanExerciseView esercizio = new app.hybrx.dto.PlanExerciseView(
                    ESERCIZIO, "Panca piana", null, List.of(serie));
            ctx.setVariable("plan", new app.hybrx.dto.TrainingPlanView(UUID.randomUUID(),
                    "Spinta 2", null, List.of(esercizio), 1,
                    Instant.parse("2026-09-20T17:00:00Z")));
            ctx.setVariable("trends", Map.of(ESERCIZIO, trend(false)));
        });
    }

    private static String leggi(String percorso) {
        try {
            return java.nio.file.Files.readString(java.nio.file.Path.of(percorso),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static String card(boolean conAndamento) {
        return render("fragments/workout-tracker", "tracker", ctx -> {
            WorkoutSetLogView serie = new WorkoutSetLogView(UUID.randomUUID(), (short) 1,
                    "8", new BigDecimal("70"), (short) 90,
                    "8", new BigDecimal("70"), (short) 90, true);
            WorkoutExerciseLogView esercizio = new WorkoutExerciseLogView(ESERCIZIO,
                    "Panca piana", null, null, false, null, false, List.of(serie));
            ctx.setVariable("workout", new WorkoutSessionView(UUID.randomUUID(), UUID.randomUUID(),
                    "Push Day", Instant.parse("2026-09-20T17:00:00Z"), null, null, null, false,
                    List.of(esercizio)));
            ctx.setVariable("trends", conAndamento ? Map.of(ESERCIZIO, trend(false)) : Map.of());
        });
    }

    private static String render(String template, String fragment, Consumer<WebContext> model) {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");
        templates.setOrder(1);

        GenericApplicationContext spring = new GenericApplicationContext();
        spring.refresh();

        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        SpringMessageResolver copy = new SpringMessageResolver();
        copy.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(copy);

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext),
                        new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        context.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome")));
        model.accept(context);
        return ((TemplateEngine) engine).process(template, java.util.Set.of(fragment), context);
    }
}
