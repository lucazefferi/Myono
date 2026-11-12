package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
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

import app.myono.dto.WeekAtAGlance;
import app.myono.dto.WeekAtAGlance.Day;
import app.myono.dto.WeekAtAGlance.Sport;
import app.myono.dto.WeekAtAGlance.State;

/**
 * La colonna come il campione che è stato mandato: la lettera, il cerchio, e dentro al cerchio la
 * disciplina — o il numero del giorno nel mese.
 *
 * <p><b>Chiesto così:</b> <i>"copiamo queste icone e il formato con giorno e numero del giorno nel
 * mese"</i>, con accanto una fila di sette cerchi disegnati: manubrio, scarpa, manubrio con un
 * puntino, scarpa, <b>11</b>, scarpa, <b>13</b> cerchiato.
 *
 * <p>Il cerchio ha preso il posto della spunta e dice due cose invece di una. Prima ce n'erano due —
 * un cerchio con dentro un segno, e sotto le icone delle discipline — e per leggere una colonna
 * bisognava metterli insieme da sé.
 *
 * <p><b>Reso, non letto.</b> Il frammento ha già prodotto in questo progetto un difetto da una
 * mattina: un'espressione non valida ferma Thymeleaf a metà pagina, la risposta arriva troncata con
 * stato 200 e con essa sparisce lo script in fondo al layout. Leggere il sorgente è esattamente la
 * verifica che non lo trova.
 */
class WeekStripFormatTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 7);

    private static Day day(LocalDate on, State state, Sport... sports) {
        return new Day(on, List.of(sports), state);
    }

    /**
     * Una disciplina di un giorno gia' passato: o fatta, o saltata.
     *
     * <p>Il terzo caso - ne' fatta ne' saltata, cioe' ancora da venire - ha il suo costruttore
     * esplicito qui sotto, perche' e' esattamente quello su cui un campo solo mentirebbe.
     */
    private static Sport sport(String name, boolean missed) {
        return new Sport(name, missed, !missed);
    }

    /** Una disciplina ancora da fare: non saltata e non fatta. */
    private static Sport ahead(String name) {
        return new Sport(name, false, false);
    }

    /**
     * Il giorno senza niente in programma porta il numero del giorno del mese.
     *
     * <p>Accanto a un giorno allenato, e non da solo: una settimana di soli riposi non e' una
     * settimana da disegnare e la striscia non si stampa affatto — {@code isEmpty()} lo decide, ed
     * e' la condizione giusta. Qui serve una settimana vera con dentro un buco.
     */
    @Test
    @DisplayName("dove non c'è niente in programma, il cerchio porta il giorno del mese")
    void anEmptyDayShowsItsDateInstead() {
        String html = render(new WeekAtAGlance(List.of(
                day(MONDAY, State.DONE, sport("running", false)),
                day(MONDAY.plusDays(4), State.REST))));

        assertThat(html)
                .as("l'11 settembre, che è la cifra che alle sette lettere in cima mancava")
                .contains("week-daynum")
                .contains(">11<");
        assertThat(html)
                .as("e la lettera del giorno resta a intestare la colonna")
                .contains("week-weekday");
    }

    /**
     * Il giorno con una disciplina porta la sua icona, e non il numero.
     *
     * <p>I due sono esclusivi di proposito: il cerchio è largo trenta pixel e una scarpa sopra un
     * "11" non è né una scarpa né un undici.
     */
    @Test
    @DisplayName("dove c'è un allenamento, il cerchio porta la disciplina e non il numero")
    void aTrainedDayShowsItsDiscipline() {
        String html = render(new WeekAtAGlance(List.of(
                day(MONDAY, State.DONE, sport("strength", false)))));

        assertThat(html).contains("week-disc");
        assertThat(html)
                .as("il numero del giorno non compare: il cerchio è già occupato")
                .doesNotContain("week-daynum");
        assertThat(html)
                .as("e il nome per lo screen reader, che un'icona da sola non direbbe")
                .contains("Pesi");
    }

    /**
     * Due discipline nello stesso giorno: una nel cerchio, l'altra sotto, e nessun puntino.
     *
     * <p><b>C'era un puntino</b>, nell'angolo del cerchio, acceso quando il giorno ne portava più di
     * una — e aveva senso finché sotto il cerchio passavano i chilometri e non le sagome: allora era
     * l'unico modo di sapere che il giorno aveva una seconda disciplina. Da quando le icone sono
     * scese lì sotto, si accendeva esattamente quando la cosa che annunciava era già disegnata un
     * centimetro più in basso. Chiesto: <i>"cosa sono quei pallini rossi sopra le icone palestra?"</i>
     * — e poi tolti.
     *
     * <p>La prova resta e cambia oggetto, invece di sparire con il puntino: quello che conta davvero
     * è che la seconda disciplina si veda, e adesso si vede da sé. L'asserzione sull'assenza è qui
     * perché un puntino rimesso per abitudine non farebbe fallire niente.
     */
    @Test
    @DisplayName("un giorno con due discipline mostra la seconda sotto il cerchio, senza puntino")
    void asecondDisciplineIsShownBelow() {
        String html = render(new WeekAtAGlance(List.of(
                day(MONDAY, State.DONE,
                        sport("strength", false), sport("walking", false)))));

        assertThat(html)
                .as("la seconda disciplina si legge sotto il cerchio")
                .contains("Camminata");
        assertThat(html)
                .as("e non c'è nessun puntino ad annunciare una cosa già disegnata")
                .doesNotContain("class=\"week-more\"");
    }

    /**
     * L'icona del cerchio non si ripete sotto.
     *
     * <p><b>Visto sullo schermo:</b> <i>"non ha senso ripetere due volte le stesse icone"</i>. Sotto
     * il cerchio passava una riga per ogni disciplina del giorno, icona compresa — quindi un martedì
     * di sola corsa disegnava la scarpa nel cerchio e la stessa scarpa cinque pixel più giù, a due
     * misure, per dire una cosa sola. Su sette colonne erano sette ripetizioni.
     *
     * <p>Quello che resta sotto è solo ciò che il cerchio non può dire: i chilometri della prima
     * disciplina — senza la sua icona, che è lì sopra — e le altre discipline per intero, perché
     * quelle il cerchio non le ha disegnate.
     */
    @Test
    @DisplayName("l'icona del cerchio non si ripete nella riga sotto")
    void theCircleIsNotDrawnTwice() {
        String oneSport = render(new WeekAtAGlance(List.of(
                day(MONDAY, State.DONE, sport("running", false)),
                day(MONDAY.plusDays(1), State.REST))));

        assertThat(oneSport)
                .as("e i chilometri non ci sono più: \"togli km e minuti da sotto le attività nella"
                        + " settimana rapida, quelle info le vede dall'ultima attività o dallo"
                        + " storico\"")
                .doesNotContain("km");
        // Contate sull'etichetta per lo screen reader e non sul nome del frammento: le icone
        // arrivano nella pagina come SVG in chiaro, quindi "sport-running" nel markup reso non c'e'.
        // L'etichetta invece accompagna ogni icona disegnata, che e' esattamente cio' che si conta.
        assertThat(oneSport.split("Corsa", -1).length - 1)
                .as("e la scarpa e' disegnata una volta sola, nel cerchio")
                .isEqualTo(1);
    }

    /**
     * E una disciplina che il cerchio non ha disegnato si vede per intero.
     *
     * <p>Con la sua icona, perché è l'unico posto dove si scopre quale sia: il puntino in alto a
     * destra dice che ce n'è un'altra e non dice quale.
     */
    @Test
    @DisplayName("la seconda disciplina porta la sua icona, e barrata se non è stata fatta")
    void theOtherDisciplinesKeepTheirIcon() {
        String html = render(new WeekAtAGlance(List.of(
                day(MONDAY, State.DONE,
                        sport("strength", false), sport("running", true)))));

        assertThat(html)
                .as("la corsa che non c'e' stata, barrata: il giorno smette di prendersi il credito"
                        + " di una seduta che non e' successa")
                .contains("week-sport-missed")
                .contains("Corsa");
        assertThat(html.split("Pesi", -1).length - 1)
                .as("e la palestra, che sta nel cerchio, resta disegnata una volta sola")
                .isEqualTo(1);
    }

    /**
     * I tre stati, dettati guardando la striscia.
     *
     * <p><i>"Attività programmate icona bianca senza sfondo, effettuate icona nera in cerchio
     * colorato con piccola spunta verde in basso a destra, non effettuate in grigio barrate."</i>
     *
     * <p>Prima erano tre gradazioni della stessa cosa — cerchio pieno, cerchio contornato, cerchio
     * rosso — quindi si distinguevano solo confrontandoli fra loro, e una colonna da sola non diceva
     * niente. Adesso ognuno ha un mezzo diverso: il pieno dice fatto, il niente dice da fare, la riga
     * addosso dice saltato.
     *
     * <p>La spunta si controlla qui perché è markup; il resto sta nel foglio di stile e lo controlla
     * il test dopo questo.
     */
    @Test
    @DisplayName("la spunta verde sta solo su ciò che è stato fatto")
    void onlyADoneDayGetsTheTick() {
        assertThat(render(new WeekAtAGlance(List.of(
                day(MONDAY, State.DONE, sport("running", false))))))
                .contains("week-done-tick");

        assertThat(render(new WeekAtAGlance(List.of(
                day(MONDAY, State.AHEAD, ahead("running"))))))
                .as("una seduta ancora da fare non e' saltata E non e' fatta: spuntarla sarebbe"
                        + " l'applicazione che si prende un allenamento che non e' successo")
                .doesNotContain("week-done-tick");

        assertThat(render(new WeekAtAGlance(List.of(
                day(MONDAY, State.MISSED, sport("running", true))))))
                .as("e una saltata non ha niente da spuntare")
                .doesNotContain("week-done-tick");
    }

    /**
     * E i tre stati si distinguono con tre mezzi diversi, non con tre gradazioni di uno.
     *
     * <p>Letto dal foglio di stile perché è lì che vive. Un test che rende non può dire di che colore
     * è uscita una cosa senza un browser, e quello che deve restare vero qui è più semplice del
     * colore esatto: che <em>programmata</em> non abbia sfondo, che <em>saltata</em> non sia più
     * rossa, e che la spunta sia verde.
     */
    @Test
    @DisplayName("programmata senza sfondo, saltata grigia e barrata, spunta verde")
    void theThreeStatesUseThreeDifferentMeans() throws java.io.IOException {
        String css = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/resources/static/css/app.css"),
                java.nio.charset.StandardCharsets.UTF_8);

        String ahead = block(css, ".day-ahead .week-disc {");
        assertThat(ahead)
                .as("programmata: l'icona e basta, niente da riempire perché non ne è stato niente")
                .contains("background: transparent")
                .contains("border-color: transparent");

        String missed = block(css, ".day-missed .week-disc {");
        assertThat(missed)
                .as("saltata: grigia, e non più rossa — una seduta non fatta è una cosa che non c'è"
                        + " stata, non un errore")
                .contains("var(--mut2)")
                .doesNotContain("var(--danger)");
        assertThat(css)
                .as("e barrata, con la riga in diagonale sopra la sagoma")
                .contains(".day-missed .week-disc::after");

        assertThat(block(css, ".week-done-tick {"))
                .as("la spunta non ha più la pastiglia verde — \"togli il pallino verde e mettici la"
                        + " spunta nera/bianca in base alla palette\" — e --ink è proprio quello:"
                        + " nero sul tema chiaro, bianco su quello scuro, senza due regole da tenere"
                        + " in pari")
                .contains("color: var(--ink)")
                .doesNotContain("var(--ok)");
    }

    /** Il corpo di una regola, dalla graffa alla graffa. */
    private static String block(String css, String selector) {
        int open = css.indexOf(selector);
        assertThat(open).as("la regola %s esiste", selector).isGreaterThan(-1);
        return css.substring(open, css.indexOf('}', open));
    }

    /**
     * Le sette colonne, rese da sole.
     *
     * <p>Il frammento {@code days(week)} e non la carta intera: da quando la striscia e' un
     * carosello, la carta vuole anche la finestra delle tre settimane e le frecce, che qui non
     * c'entrano niente. Quello che questo test guarda e' cosa c'e' dentro una colonna.
     */
    private static String render(WeekAtAGlance week) {
        return render("days", context -> {
            context.setVariable("week", week);
            context.setVariable("today", MONDAY);
        });
    }

    private static String render(String fragment, Consumer<WebContext> model) {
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
        model.accept(context);
        return ((TemplateEngine) engine).process(
                "fragments/week-strip", java.util.Set.of(fragment), context);
    }
}
