package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.UUID;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import app.hybrx.dto.AthleteEventView;
import app.hybrx.model.EventKind;
import app.hybrx.model.SportType;

/**
 * Una data segnata si toglie da dentro il suo riquadro, e chiede prima.
 *
 * <p><b>Chiesto così:</b> <i>"opzione «elimina evento», sempre con richiesta di conferma"</i>, e poi
 * <i>"aggiungi una piccola X in alto a destra per eliminare l'evento fissato, dopo richiesta di
 * conferma, e una voce piccola «modifica»"</i> — con, sul recap delle gare, <i>"togli l'opzione
 * elimina gara da lì, applica stessa X e modifica: il box deve essere identico"</i>.
 *
 * <p>Il comando esisteva già, ma in due forme diverse a seconda della pagina: sul recap un bottone
 * scritto <b>sotto</b> il riquadro, sulla home niente — bisognava aprire la correzione e scorrere
 * fino a <i>Togli</i> in fondo al modulo. Stava fuori perché il riquadro era un {@code <a>} e un
 * {@code <button>} dentro a un collegamento non è markup valido.
 *
 * <p>Poi il riquadro è diventato un {@code <div>} con un collegamento esteso a tutta la superficie,
 * e la X <b>sopra</b>. Dal 26/09 (mock 01) è una riga di elenco come tutte le altre: il collegamento
 * è la riga, e la X le sta accanto, fuori. Quattro cose si possono perdere in silenzio, e sono le
 * quattro che questa classe tiene ferme: che il comando sia <b>nel frammento</b> (cioè identico
 * nelle due pagine), che <b>chieda</b>, che la X e i moduli restino <b>fuori</b> dal collegamento,
 * e che dopo si <b>torni dove si era</b>.
 */
class ARaceComesOffTheCalendarTest {

    private static final Path PAGE =
            Path.of("src/main/resources/templates/training/programme.html");
    private static final Path STRIP =
            Path.of("src/main/resources/templates/fragments/week-strip.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/AthleteEventController.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
    }

    /**
     * <b>Il comando sta dentro al riquadro, cioè dentro al frammento.</b> È così che <i>"il box deve
     * essere identico"</i> smette di essere una cosa da tenere allineata a mano fra la home e il
     * recap: c'è un markup solo, e le due pagine lo includono.
     *
     * <p>Il recap non può più avere un comando suo. Ne aveva uno — <i>Elimina la gara</i>, a piena
     * riga sotto il riquadro — ed è esattamente la seconda forma che la richiesta toglie.
     */
    @Test
    @DisplayName("la X sta nel frammento del riquadro, e il recap non ne ha uno suo")
    void theCommandLivesInTheSharedFragment() throws IOException {
        String strip = read(STRIP);
        int fragment = strip.indexOf("th:fragment=\"eventRow(event, from)\"");
        assertThat(fragment).as("il frammento della riga").isGreaterThan(0);
        String box = strip.substring(fragment, strip.indexOf("</form>", fragment));

        assertThat(box)
                .as("il comando che toglie la data, dentro alla riga")
                .contains("th:action=\"@{'/events/' + ${event.id()} + '/delete'}\"")
                .as("e la voce che nomina il tocco che apre la correzione, scritta")
                .contains("event-row-edit")
                .contains("#{event.edit}");

        String list = read(PAGE);
        int start = list.indexOf("id=\"gare\"");
        String block = list.substring(start, list.indexOf("</section>", start));
        assertThat(block)
                .as("il recap include la riga e dice soltanto da dove si sta premendo")
                .contains("eventRow(${race}, 'programma')")
                .as("e non ha piu' un comando suo sotto la riga")
                .doesNotContain("<form");
    }

    @Test
    @DisplayName("chiede prima, con le parole dell'azione")
    void itAsksBeforeItRemoves() throws IOException {
        String strip = read(STRIP);
        int form = strip.indexOf("th:action=\"@{'/events/' + ${event.id()} + '/delete'}\"");
        String command = strip.substring(form, strip.indexOf("</form>", form));

        assertThat(command)
                .contains("data-confirm=#{event.drop.confirm(${event.title()})}")
                .as("«no, tienila» e «si, eliminala»: le parole arrivano dal bottone premuto")
                .contains("data-confirm-yes=#{event.drop.confirm.yes}")
                .contains("data-confirm-no=#{event.drop.confirm.no}");

        ResourceBundle italian = ResourceBundle.getBundle("messages", Locale.ITALIAN);
        assertThat(new java.text.MessageFormat(
                italian.getString("event.drop.confirm"), Locale.ITALIAN)
                .format(new Object[] {"HYROX Milano"}))
                .as("la domanda nomina la data: due righe identiche si distinguono solo cosi'")
                .contains("HYROX Milano")
                .endsWith("Sei sicuro?");
        assertThat(italian.getString("event.drop.confirm.yes")).isEqualTo("Sì, eliminala");
        assertThat(italian.getString("event.drop.confirm.no")).isEqualTo("No, tienila");
    }

    /**
     * <b>La X sta accanto al collegamento, non sopra.</b>
     *
     * <p>Fino al 26/09 il riquadro era un {@code <div>} con dentro un collegamento esteso a tutta la
     * superficie da un velo ({@code ::after}, {@code inset: 0}), e la X doveva stare <em>sopra</em> il
     * velo con uno {@code z-index} più alto — o premerla avrebbe aperto la correzione invece di
     * togliere la data. Dal mock 01 è una riga di elenco come tutte le altre ({@code .record-tile}):
     * il collegamento è la riga, e la X è sua <b>sorella</b>, in un {@code <form>} fuori dal
     * collegamento. Senza velo non c'è un impilamento da tenere in ordine, e un {@code <form>} dentro
     * a un collegamento — la trappola del «rimuovi esercizio» — non può esserci.
     *
     * <p>Resa, perché è l'albero che il browser costruisce a contare: la X dopo il {@code </a>}.
     */
    @Test
    @DisplayName("la X sta fuori dal collegamento, e non c'e' velo da scavalcare")
    void theCommandSitsAboveTheStretchedLink() throws IOException {
        String row = renderRow(null);

        int link = row.indexOf("<a class=\"record-open\"");
        assertThat(link).as("il collegamento della riga").isGreaterThan(-1);
        int close = row.indexOf("</a>", link);
        assertThat(row.substring(link, close))
                .as("niente modulo dentro al collegamento")
                .doesNotContain("<form");
        assertThat(row.indexOf("<form class=\"record-erase\""))
                .as("la X dopo il collegamento, sua sorella")
                .isGreaterThan(close);

        // Il velo si cerca per quello che fa, non per il nome che aveva: un collegamento esteso
        // (::after con inset: 0) su una riga, sotto qualunque nome. Cercato come
        // ".week-next-event-open::after", un velo nuovo sotto ".event-row > .record-open::after"
        // restava verde (verifiche del 26/09).
        String css = Files.readString(CSS, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        java.util.regex.Matcher rule = java.util.regex.Pattern
                .compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        java.util.List<String> veils = new java.util.ArrayList<>();
        while (rule.find()) {
            String selector = rule.group(1);
            boolean aRow = selector.matches("(?s).*\\.(event-row|record-open|record-tile)(?![-\\w]).*");
            if (aRow && selector.contains("::after") && rule.group(2).matches("(?s).*\\binset:\\s*0\\b.*")) {
                veils.add(selector.strip());
            }
        }
        assertThat(veils).as("e nessun velo steso sopra una riga").isEmpty();
    }

    /**
     * <b>E i due moduli stanno fuori dal collegamento, come la X.</b>
     *
     * <p>Riferito così, con il campo cerchiato in rosso: <i>«se clicco qua non mi fa scrivere, non
     * succede nulla»</i>. Il velo copriva ottocento pixel di modulo aperto, e il dito arrivava sul
     * collegamento. La correzione è stata alzare i moduli sopra il velo; dal 26/09 il velo non c'è,
     * e la cosa da tenere ferma è che i moduli restino <b>fuori</b> dal collegamento: dentro, ogni
     * tocco su un campo sarebbe di nuovo un tocco sul collegamento.
     */
    @Test
    @DisplayName("i moduli della riga stanno fuori dal collegamento")
    void theFormsSitAboveTheVeil() throws IOException {
        String row = renderRow(UUID.fromString("00000000-0000-0000-0000-000000000001"));

        int close = row.indexOf("</a>", row.indexOf("<a class=\"record-open\""));
        int form = row.indexOf("data-event-form");
        assertThat(form).as("la correzione aperta").isGreaterThan(-1);
        assertThat(form).as("sotto la riga, fuori dal collegamento").isGreaterThan(close);
    }

    /** La riga di una gara fra venti giorni, resa; aperta sulla correzione quando {@code editing} e' il suo id. */
    private static String renderRow(UUID editing) {
        LocalDate today = LocalDate.of(2026, 9, 26);
        AthleteEventView race = new AthleteEventView(
                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                today.plusDays(20), EventKind.RACE, "Hyrox Milano", null,
                SportType.RUNNING, 20, null, null, null, false);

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
        SpringMessageResolver copy = new SpringMessageResolver();
        copy.setMessageSource(messages);
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(copy);
        MockServletContext servlet = new MockServletContext();
        WebContext context = new WebContext(
                JakartaServletWebApplication.buildApplication(servlet)
                        .buildExchange(new MockHttpServletRequest(servlet),
                                new MockHttpServletResponse()),
                Locale.ITALIAN);
        context.setVariable(ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        context.setVariable("event", race);
        context.setVariable("from", "programma");
        context.setVariable("eventEditing", editing);
        context.setVariable("today", today);
        return engine.process("fragments/week-strip", java.util.Set.of("eventRow"), context);
    }

    /**
     * <b>Si torna dove si è premuto.</b> Le gare si eliminano da tre posti — la riga sotto la
     * settimana sulla home, il recap di «Gare, eventi e obiettivi» e lo storico — e rimandare sempre alla
     * home vuol dire che chi stava facendo pulizia fra i piani si ritrova altrove dopo ogni riga
     * tolta.
     *
     * <p>E il parametro è un <b>valore noto</b>, non un indirizzo: accettare un indirizzo e
     * rimandarci sopra è un redirect aperto — un collegamento che sembra nostro e fa atterrare
     * l'atleta dove vuole chi l'ha scritto.
     */
    @Test
    @DisplayName("tolta dal recap si torna al recap, e il ritorno non è un indirizzo")
    void itComesBackWhereItWasPressed() throws IOException {
        assertThat(read(PAGE))
                .as("il recap dice da dove si preme passandolo al frammento")
                .contains("eventRow(${race}, 'programma')");
        assertThat(read(STRIP))
                .as("e il frammento lo spedisce com'e' arrivato")
                .contains("<input type=\"hidden\" name=\"from\" th:value=\"${from}\">");

        String controller = Files.readString(CONTROLLER, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        // Il verso si e' invertito, ed e' il seguito di "ora apre il form in homepage e non va bene,
        // deve rimandare alla sezione dedicata": la pagina delle gare e' la regola e la home
        // l'eccezione, perche' la X della home e' l'unico comando rimasto li'.
        // La traduzione sta in un posto solo - backTo(String) - perche' adesso la chiedono in
        // quattro: la X, "Modifica", il salvataggio della correzione e quello del risultato. Due
        // elenchi di pagine conosciute divergono al primo che se ne tocca uno.
        assertThat(controller)
                .as("una pagina conosciuta per valore, non un indirizzo")
                .contains("\"dashboard\".equals(from)")
                .as("dalla home, all'altezza delle date sotto la settimana e non in cima")
                .contains("\"redirect:/dashboard#date-segnate\"")
                .contains("\"storico\".equals(from)")
                .contains("\"redirect:/storico/gare\"")
                .as("e il ripiego e' la pagina che quelle date le possiede")
                .contains("\"redirect:/programma#gare\"");
        assertThat(controller)
                .as("mai un indirizzo preso dalla richiesta")
                .doesNotContain("\"redirect:\" + from");
    }
}
