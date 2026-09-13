package app.hybrx.view;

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

import app.hybrx.dto.WeekAtAGlance;
import app.hybrx.dto.WeekAtAGlance.Day;
import app.hybrx.dto.WeekAtAGlance.Sport;
import app.hybrx.dto.WeekAtAGlance.State;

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

    private static Sport sport(String name, boolean missed, String km) {
        return new Sport(name, missed, km == null ? null : new java.math.BigDecimal(km));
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
                day(MONDAY, State.DONE, sport("running", false, "5.0")),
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
                day(MONDAY, State.DONE, sport("strength", false, null)))));

        assertThat(html).contains("week-disc");
        assertThat(html)
                .as("il numero del giorno non compare: il cerchio è già occupato")
                .doesNotContain("week-daynum");
        assertThat(html)
                .as("e il nome per lo screen reader, che un'icona da sola non direbbe")
                .contains("Pesi");
    }

    /**
     * Due discipline nello stesso giorno: una nel cerchio e un puntino, come nel campione.
     *
     * <p>Il campione ha esattamente questo caso — il terzo cerchio è un manubrio con un punto
     * accanto — e in quel giorno l'atleta aveva palestra e camminata.
     */
    @Test
    @DisplayName("un giorno con due discipline porta il puntino, non due icone")
    void asecondDisciplineIsADot() {
        String html = render(new WeekAtAGlance(List.of(
                day(MONDAY, State.DONE,
                        sport("strength", false, null), sport("walking", false, "2.0")))));

        assertThat(html).contains("week-more");
        assertThat(html)
                .as("i chilometri della seconda restano scritti sotto il cerchio: è la cosa che il"
                        + " puntino non può dire")
                .contains("2 km");
    }

    /**
     * E una riga che ripeterebbe solo il cerchio non si stampa.
     *
     * <p>Da quando il cerchio disegna la disciplina, una riga sotto con la stessa icona e niente
     * altro sarebbe la stessa cosa due volte a due misure. Restano le due che il cerchio non può
     * dire: i chilometri previsti, e che quella disciplina non è stata fatta.
     */
    @Test
    @DisplayName("sotto il cerchio resta solo ciò che il cerchio non dice")
    void theLinesBelowAddSomething() {
        String plain = render(new WeekAtAGlance(List.of(
                day(MONDAY, State.DONE, sport("running", false, null)))));
        assertThat(plain)
                .as("una corsa senza distanza e non saltata non ha niente da aggiungere")
                .doesNotContain("week-sport-item");

        String missed = render(new WeekAtAGlance(List.of(
                day(MONDAY, State.MISSED, sport("running", true, null)))));
        assertThat(missed)
                .as("quella saltata invece sì, ed è barrata")
                .contains("week-sport-missed");
    }

    /** Il frammento reso, con addosso solo quello che gli serve per stare in piedi. */
    private static String render(WeekAtAGlance week) {
        return render(context -> {
            context.setVariable("weekGlance", week);
            context.setVariable("today", MONDAY);
        });
    }

    private static String render(Consumer<WebContext> model) {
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
                "fragments/week-strip", java.util.Set.of("strip"), context);
    }
}
