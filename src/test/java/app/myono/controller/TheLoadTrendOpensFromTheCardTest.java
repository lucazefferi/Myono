package app.myono.controller;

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

import app.myono.dto.LoadTrendView;
import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionView;
import app.myono.dto.WorkoutSetLogView;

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
        List<LoadTrendView.Moment> sedute = List.of(
                new LoadTrendView.Moment(LocalDate.of(2026, 8, 4).atTime(18, 0),
                        new BigDecimal("60"), conRipetizioni ? "8" : null),
                new LoadTrendView.Moment(LocalDate.of(2026, 9, 1).atTime(18, 0),
                        new BigDecimal("65"), conRipetizioni ? "6" : null),
                new LoadTrendView.Moment(LocalDate.of(2026, 9, 20).atTime(18, 0),
                        new BigDecimal("70"), conRipetizioni ? "8" : null));
        return LoadTrendView.fromMoments("Panca piana", sedute);
    }

    /**
     * <b>La voce sta fuori dal modulo delle serie</b> (dal 10/12 prima, fra i comandi), ed è la parte che non si vede leggendo: un
     * bottone dentro a un {@code <form>} è un invio, e su questa carta la stessa forma è già
     * costata una sessione — «rimuovi esercizio» finiva per salvare l'esercizio.
     */
    @Test
    @DisplayName("la voce apre il foglio, e sta fuori dal modulo delle serie")
    void theEntrySitsOutsideTheSetsForm() {
        String html = card(true);

        int voce = html.indexOf("session-trend-entry");
        assertThat(voce).as("la voce c'e'").isGreaterThan(0);
        // Dal 10/12 sta fra i comandi sotto il nome, prima del modulo delle serie: fuori da ogni modulo, aperto o chiuso.
        String prima = html.substring(0, voce);
        assertThat(prima.split("<form", -1).length)
                .as("nessun modulo aperto attorno alla voce")
                .isEqualTo(prima.split("</form>", -1).length);
        String bottone = html.substring(voce, html.indexOf("</button>", voce));
        assertThat(bottone)
                .as("non e' un invio, e chiede il foglio dove il foglio sta")
                .contains("type=\"button\"")
                .contains("/trend\"")
                .contains("hx-target=\"#trend-slot\"");
    }

    /**
     * <b>Sulla riga del nome non c'è niente del trend.</b> C'è stata una miniatura della curva, poi
     * il solo scarto in cifre, e tutti e due mandavano a capo i titoli lunghi — <i>"togli il numero
     * di fianco ai titoli e lascia solo trend, apribile e chiudibile, ovunque ci sia un riferimento
     * all'esercizio: storico, modifica, esegui scheda"</i>. Riportato con «+138,5 KG» accanto a
     * «Distensioni sopra la testa con manubri», su due righe lo stesso.
     *
     * <p>Una riga di titolo dice il nome dell'esercizio e nient'altro; l'andamento sta dietro alla
     * voce in fondo alla carta, che si apre quando lo si vuole vedere.
     */
    @Test
    @DisplayName("nel titolo non c'e' niente del trend: ne' curva ne' numero")
    void theNameRowCarriesNothingOfTheTrend() {
        String html = card(true);
        // La testa della CARTA dell'esercizio: la pagina ne ha altre - la piega "quando si e'
        // svolto" e' un <summary> pure lei, e viene prima.
        int carta = html.indexOf("class=\"card session-exercise\"");
        String testa = html.substring(html.indexOf("<summary", carta),
                html.indexOf("</summary>", carta));
        // La miniatura (26/10) e' il segno a sinistra, dove c'era il disco con il numero: il manubrio di un esercizio
        // senza foto e' un <svg>, ma non un disegno del trend.
        testa = testa.replace(app.myono.view.TemplatePages.element(testa, "class=\"exercise-thumb"), "");

        assertThat(testa)
                .as("niente cifra accanto al nome")
                .doesNotContain("trend-delta")
                .doesNotContain("+10 kg")
                .as("e nessun disegno che rubi spazio al nome")
                .doesNotContain("<svg")
                .doesNotContain("trend-line");

        assertThat(html)
                .as("ma la voce che apre il foglio c'e', fra i comandi sotto il nome")
                .contains("session-trend-entry");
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
                .as("e il titolo non porta numeri in nessun caso")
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
     * Una seduta sola: i suoi carichi si vedono subito, e il grafico comincia dalla seconda (Luca, 21/10: dal riepilogo
     * il trend <i>«deve già registrare i carichi appena completati e mostrarli nell'andamento»</i> - con la prima
     * seduta il foglio diceva solo che ne servivano due).
     */
    @Test
    @DisplayName("con una seduta sola il foglio mostra quella, e dice che il grafico comincia dalla prossima")
    void oneSessionIsShown() {
        String html = render("fragments/load-trend", "sheet",
                ctx -> ctx.setVariable("trend", new LoadTrendView("Panca piana", java.util.List.of(
                        new LoadTrendView.Session(java.time.LocalDateTime.of(2026, 10, 21, 18, 0),
                                new java.math.BigDecimal("62.5"), "8", false)))));

        assertThat(html).contains("trend-row").contains("62,5 kg").contains("× 8")
                .contains("il grafico comincia dalla prossima")
                .doesNotContain("Servono almeno due sedute")
                .doesNotContain("trend-line");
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
        assertThat(html).as("il dito (22/11): il contenitore, il fumetto, il grafico che prende il fuoco, la riga e il punto acceso, i punti")
                .contains("data-chart-touch").contains("class=\"chart-bubble\"").contains("tabindex=\"0\"")
                .contains("class=\"chart-guide\"").contains("class=\"chart-hit\"").contains("<ol class=\"chart-points\" hidden>")
                .contains("<span data-value>65 kg</span>").contains("<span data-sub>× 6</span>");
    }

    /**
     * Due sedute nello stesso giorno portano l'ora, e il foglio la stampa.
     *
     * <p><i>"Sì, metti anche l'ora quando è lo stesso giorno."</i> Senza, l'elenco mostrava due
     * righe con la stessa data e si leggeva come una ripetizione invece che come due sedute.
     *
     * <p>Reso e non letto dal DTO: la regola sta nella vista, ma è il template a chiamare
     * {@code dayLabel}, e una vista che calcola l'etichetta giusta per un template che non la
     * stampa è una correzione che non arriva a nessuno.
     */
    @Test
    @DisplayName("due sedute nello stesso giorno: il foglio scrive anche l'ora")
    void twoSessionsInOneDayCarryTheHour() {
        LoadTrendView stessoGiorno = LoadTrendView.fromMoments("Panca piana", List.of(
                new LoadTrendView.Moment(LocalDate.of(2026, 9, 21).atTime(10, 0),
                        new BigDecimal("72.5"), "4"),
                new LoadTrendView.Moment(LocalDate.of(2026, 9, 21).atTime(18, 0),
                        new BigDecimal("80"), "4")));

        String html = render("fragments/load-trend", "sheet",
                ctx -> ctx.setVariable("trend", stessoGiorno));

        // Ristretto all'elenco e non a tutta la pagina: le due date compaiono anche sotto al
        // grafico, quindi una ricerca larga passerebbe con le righe ancora senza ora - provato,
        // e passava. E' la regola di casa sui controlli di testo, vista di nuovo all'opera.
        String righe = html.substring(html.indexOf("trend-rows"));
        assertThat(righe)
                .as("l'ora distingue le due righe che porterebbero la stessa data")
                .contains("21 set, 10:00")
                .contains("21 set, 18:00");
    }

    /**
     * Il segno dell'andamento accanto alla voce: verde su, rosso giù, blu fermo.
     *
     * <p><i>"Metti delle piccole icone se il trend è positivo o negativo o stabile. Icona verde,
     * rossa o blu."</i> E poi: <i>"anzi per quelle stabili non metterei nessuna icona"</i>. Quindi
     * due segni, e la riga parla solo quando ha qualcosa da dire.
     *
     * <p>Reso e non letto, e per una ragione precisa: il nome dell'icona è un'espressione dentro a
     * un {@code th:replace} proprio per <b>non</b> avere due {@code th:if} sullo stesso tag —
     * sullo stesso tag l'inclusione pesa 100 e la condizione 300, quindi uscirebbero tutte e due
     * le icone una dopo l'altra e niente andrebbe in rosso. Solo rendendo si vede.
     *
     * <p>Il colore non è asserito qui perché non sta nel markup: sta nella classe, ed è il foglio
     * di stile a decidere. Qui si asserisce la classe, che è la cosa che il markup promette.
     */
    @Test
    @DisplayName("l'andamento ha il suo segno: salita e discesa")
    void theEntryCarriesTheDirection() {
        record Caso(String verso, String classe, String tratto, String etichetta) { }
        List<Caso> casi = List.of(
                new Caso("60", "is-up", "M6 11l6-6 6 6", "carichi in salita"),
                new Caso("80", "is-down", "M18 13l-6 6-6-6", "carichi in discesa"));

        for (Caso caso : casi) {
            // Prima seduta variabile, seconda sempre a 70: sale, scende o resta.
            LoadTrendView andamento = LoadTrendView.fromMoments("Panca piana", List.of(
                    new LoadTrendView.Moment(LocalDate.of(2026, 9, 1).atTime(18, 0),
                            new BigDecimal(caso.verso()), "8"),
                    new LoadTrendView.Moment(LocalDate.of(2026, 9, 8).atTime(18, 0),
                            new BigDecimal("70"), "8")));

            String voce = dentroLaVoce(cardCon(andamento));
            assertThat(voce)
                    .as("%s: la classe che porta il colore", caso.classe())
                    .contains("trend-badge")
                    .contains(caso.classe())
                    .as("%s: e il segno giusto, uno solo", caso.classe())
                    .contains(caso.tratto())
                    .as("%s: con il suo nome per chi non lo vede", caso.classe())
                    .contains(caso.etichetta());
            // Dal 10/12 la voce è il comando «Trend» con la sua icona (le barre): si contano le icone del segno, non
            // quelle del bottone.
            String segno = voce.substring(voce.indexOf("trend-badge"));
            assertThat(segno.split("<svg", -1).length - 1)
                    .as("%s: un'icona sola - con due th:if sullo stesso tag ne uscirebbero due",
                            caso.classe())
                    .isEqualTo(1);
        }
    }

    /**
     * Nessun segno dove non c'è niente da segnalare, e sono due casi.
     *
     * <p>Il carico fermo — <i>"anzi per quelle stabili non metterei nessuna icona"</i> — e
     * l'esercizio che non ha ancora due sedute. <b>La conseguenza è voluta e va detta:</b> i due
     * casi diventano la stessa assenza, e a distinguerli è il foglio che si apre. La riga risponde
     * a una domanda sola, «c'è un cambiamento da guardare?», e a quella l'assenza risponde bene.
     */
    @Test
    @DisplayName("nessun segno con il carico fermo, e nessuno senza andamento")
    void noSignWhenThereIsNothingToSignal() {
        LoadTrendView fermo = LoadTrendView.fromMoments("Panca piana", List.of(
                new LoadTrendView.Moment(LocalDate.of(2026, 9, 1).atTime(18, 0),
                        new BigDecimal("70"), "8"),
                new LoadTrendView.Moment(LocalDate.of(2026, 9, 8).atTime(18, 0),
                        new BigDecimal("70"), "8")));

        assertThat(dentroLaVoce(cardCon(fermo)))
                .as("il carico non e' cambiato: la riga resta pulita")
                .doesNotContain("trend-badge");
        assertThat(dentroLaVoce(card(false)))
                .as("e senza due sedute non c'e' niente da riassumere")
                .doesNotContain("trend-badge");
    }

    /** La voce e nient'altro: fuori di qui ci sono altre icone, e la ricerca le troverebbe. */
    private static String dentroLaVoce(String html) {
        int voce = html.indexOf("session-trend-entry");
        assertThat(voce).as("la voce c'e'").isGreaterThan(0);
        return html.substring(voce, html.indexOf("</button>", voce));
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
     * <b>La voce c'è sotto ogni esercizio della scheda</b>, che dal 05/10 si legge e si modifica nello stesso posto (dal 04/12
     * nella carta della bozza):
     * <i>"ovunque ci sia un riferimento all'esercizio, storico, modifica, in esegui scheda"</i>. Fuori dal modulo della
     * carta, con {@code type="button"}: dentro, un bottone senza tipo sarebbe un invio, cioè premere «trend» salverebbe
     * la carta. E accanto al nome non c'è nessuna cifra.
     */
    @Test
    @DisplayName("la carta della scheda ha la voce, che non manda il modulo, e il nome non ha numeri")
    void thePlanCardHasTheEntry() {
        String html = scheda();

        int voce = html.indexOf("plan-read-trend");
        assertThat(voce).as("la voce c'e'").isGreaterThan(0);
        String bottone = html.substring(voce, html.indexOf("</button>", voce));
        assertThat(bottone)
                .as("non e' un invio, e chiede il foglio dove il foglio sta")
                .contains("type=\"button\"")
                .contains("/trend\"")
                .contains("hx-target=\"#trend-slot\"");

        // Dal 04/12 (DA-FARE §120) la voce sta nella carta della bozza, dentro al suo modulo: per questo è type="button",
        // che non manda niente. Accanto al nome, nella riga, nessuna cifra.
        int nome = html.indexOf("data-plan-create-summary-name");
        assertThat(nome).isGreaterThan(0);
        assertThat(html.substring(nome, html.indexOf("</summary>", nome)))
                .as("niente cifra accanto al nome")
                .doesNotContain("trend-delta")
                .doesNotContain("+10 kg");

        assertThat(leggi("src/main/resources/templates/plan/index.html"))
                .as("e la pagina ha il posto dove il foglio arriva, una volta sola")
                .contains("id=\"trend-slot\"");
    }

    private static String scheda() {
        return render("fragments/plan-builder", "builder", ctx -> {
            app.myono.dto.PlanSetView serie = new app.myono.dto.PlanSetView(UUID.randomUUID(),
                    (short) 1, "8", new BigDecimal("70"), (short) 90);
            app.myono.dto.PlanExerciseView esercizio = new app.myono.dto.PlanExerciseView(
                    ESERCIZIO, "Panca piana", null, List.of(serie), null);
            ctx.setVariable("plan", new app.myono.dto.TrainingPlanView(UUID.randomUUID(),
                    "Spinta 2", null, List.of(esercizio), 1));
            ctx.setVariable("trends", Map.of(ESERCIZIO, trend(false)));
        });
    }

    /**
     * <b>Il riquadro che consiglia di caricare dice anche di chi è la decisione.</b> <i>"Cosa
     * importante: ci deve essere un disclaimer che non ci prendiamo la responsabilità se ti fai
     * male aumentando di peso."</i>
     *
     * <p>Sotto i due bottoni e dentro al riquadro, non in fondo alla pagina né in una pagina di
     * condizioni: è il momento in cui si sceglie se caricare, ed è l'unico posto in cui la frase
     * cambia qualcosa. La prova è qui e non solo sul testo, perché un avviso che esiste nel fascicolo
     * dei testi e non sullo schermo è esattamente il tipo di avviso che non c'è.
     */
    @Test
    @DisplayName("il consiglio di salire porta l'avviso, dentro al riquadro")
    void theRaiseCarriesItsDisclaimer() {
        String tracker = leggi("src/main/resources/templates/fragments/workout-tracker.html")
                .replaceAll("(?s)<!--.*?-->", "");

        int riquadro = tracker.indexOf("class=\"coach-raise-ask\"");
        assertThat(riquadro).as("il riquadro c'e'").isGreaterThan(0);
        String box = tracker.substring(riquadro,
                tracker.indexOf("</div>", tracker.indexOf("coach-raise-ask-buttons", riquadro)));

        assertThat(tracker.substring(riquadro, riquadro + 2200))
                .as("l'avviso sta dentro al riquadro, dopo i due bottoni")
                .contains("coach-raise-disclaimer")
                .contains("#{session.raise.disclaimer}");
        assertThat(box)
                .as("e i due bottoni restano quello che sono")
                .contains("session.raise.confirm")
                .contains("session.raise.decline");

        assertThat(leggi("src/main/resources/messages_it.properties"))
                .as("e dice che la responsabilita' non e' dell'applicazione")
                .contains("session.raise.disclaimer=")
                .contains("Myono non risponde di infortuni");
    }

    private static String leggi(String percorso) {
        try {
            return java.nio.file.Files.readString(java.nio.file.Path.of(percorso),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** La stessa carta con un andamento deciso dal chiamante, per i tre versi. */
    private static String cardCon(LoadTrendView andamento) {
        return card(andamento, true);
    }

    private static String card(boolean conAndamento) {
        return card(trend(false), conAndamento);
    }

    private static String card(LoadTrendView andamento, boolean conAndamento) {
        return render("fragments/workout-tracker", "tracker", ctx -> {
            WorkoutSetLogView serie = new WorkoutSetLogView(UUID.randomUUID(), "8", new BigDecimal("70"), (short) 90,
                    "8", new BigDecimal("70"), (short) 90, true);
            WorkoutExerciseLogView esercizio = new WorkoutExerciseLogView(ESERCIZIO,
                    "Panca piana", null, false, null, false, List.of(serie));
            ctx.setVariable("workout", new WorkoutSessionView(UUID.randomUUID(), "Push Day",
                    Instant.parse("2026-09-20T17:00:00Z"), null, null, null,
                    List.of(esercizio), null));
            ctx.setVariable("trends", conAndamento ? Map.of(ESERCIZIO, andamento) : Map.of());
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
