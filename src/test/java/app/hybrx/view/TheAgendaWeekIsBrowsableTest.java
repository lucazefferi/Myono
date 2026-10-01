package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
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

import app.hybrx.service.PlannedSessionService.AgendaDay;
import app.hybrx.service.PlannedSessionService.RecordedActivity;

/**
 * La settimana dell'agenda: si sfoglia, si richiude, e mostra anche quello che nessuno aveva
 * programmato.
 *
 * <p>Tre richieste in una schermata, e la prima è un difetto: <i>«se in homepage inserisco
 * un'attività manualmente, nella schermata del calendario non risulta e non posso eliminarla. Deve
 * risultare anche lì»</i>. Poi <i>«sposta "la tua settimana" sopra al calendario mensile e rendila
 * richiudibile»</i>, e <i>«deve permettere di scorrere tra la settimana passata e le settimane
 * seguenti, tutte quelle del piano»</i>.
 *
 * <p><b>Questo test RENDE la carta invece di leggerla</b>, ed è la ragione per cui esiste in questa
 * forma. Un'espressione Thymeleaf non valida non è un errore: la pagina si ferma a metà, la
 * risposta arriva troncata <b>con stato 200</b> e lo script in fondo al layout non arriva mai —
 * quindi HTMX non parte e sembrano quattro difetti scollegati. Leggere il sorgente non lo trova;
 * solo renderlo lo trova.
 */
class TheAgendaWeekIsBrowsableTest {

    private static final Path PAGE =
            Path.of("src/main/resources/templates/training/planned.html");

    private static final LocalDate LUNEDI = LocalDate.of(2026, 10, 5);
    private static final LocalDate OGGI = LocalDate.of(2026, 10, 7);

    /**
     * Sette colonne, con un allenamento scritto a mano nel mezzo.
     *
     * @param manualeIl giorno su cui cade l'attività che nessuna seduta rivendica
     */
    private static List<AgendaDay> settimana(LocalDate manualeIl) {
        return java.util.stream.IntStream.range(0, 7)
                .mapToObj(LUNEDI::plusDays)
                .map(day -> new AgendaDay(day, List.of(), List.of(), List.of(),
                        day.equals(manualeIl)
                                ? List.of(new RecordedActivity(
                                        UUID.randomUUID(), "running", 8200, 44, true))
                                : List.of()))
                .toList();
    }

    @Test
    @DisplayName("un allenamento scritto a mano si vede nella settimana, e si può eliminare da lì")
    void aHandWrittenWorkoutIsThereAndCanGo() {
        String page = render(0, settimana(OGGI));

        assertThat(page)
                .as("la disciplina dell'allenamento registrato e' scritta nella pagina")
                .contains("Corsa");
        // La colonna del giorno, non solo la lista qui sotto: e' il pezzo che mancava del tutto.
        // La griglia disegnava il consuntivo solo all'indietro, quindi un'attivita' inserita OGGI
        // non compariva da nessuna parte di questa pagina - ed e' esattamente il caso riportato.
        // La spunta la mette solo la colonna, quindi e' lei che questa riga sorveglia.
        assertThat(page)
                .as("e la sua sagoma sta nella colonna del giorno, anche se il giorno non e'"
                        + " passato: un'attivita' inserita oggi deve vedersi oggi")
                .contains("agenda-disc-tick");
        assertThat(page)
                .as("con i suoi numeri, presi dall'attivita' e non da una seduta programmata")
                .contains("8,2 km")
                .contains("44 min");
        assertThat(page)
                .as("e dice che l'ha scritto l'atleta, perche' un dato inventato da noi e uno"
                        + " dichiarato da loro non si leggono allo stesso modo")
                .contains("scritto a mano");
        assertThat(page)
                .as("il comando che lo elimina porta all'endpoint delle attivita', non a quello"
                        + " delle sedute programmate: non e' una seduta, e' un allenamento fatto")
                .contains("/activities/")
                .contains("/delete");
        assertThat(page)
                .as("e torna sull'ancora della settimana - \"quando elimino qualcosa non deve"
                        + " riportarmi in cima alla schermata\"")
                .contains("value=\"/planned\"");
    }

    /**
     * Niente lista quando non c'è niente da elencare.
     *
     * <p>Un'intestazione che compare sempre, vuota sotto, è una riga che si smette di leggere
     * proprio nella settimana in cui avrebbe qualcosa da dire.
     */
    @Test
    @DisplayName("senza allenamenti registrati la lista non c'e'")
    void nothingRecordedIsNoList() {
        String page = render(0, settimana(null));

        assertThat(page).doesNotContain("Allenamenti registrati");
    }

    /**
     * Le due frecce, e il nome della settimana che si sta guardando.
     *
     * <p>Il nome è quello che si legge senza pensarci finché la settimana è vicina; da lì in poi
     * parlano le date, perché <i>«fra tre settimane»</i> è un conto da rifare ogni volta.
     */
    @Test
    @DisplayName("la settimana si sfoglia, e dice quale settimana è")
    void theWeekSaysWhichWeekItIs() {
        assertThat(render(0, settimana(null)))
                .as("questa settimana ha il suo nome")
                .contains("Questa settimana")
                .as("e le sue date sotto, perche' il nome da solo si puo' scambiare")
                .contains("5 – 11 ottobre");

        assertThat(render(-1, settimana(null)))
                .contains("Settimana scorsa");

        assertThat(render(4, settimana(null)))
                .as("da lontano parlano solo le date")
                .contains("5 – 11 ottobre")
                .doesNotContain("Questa settimana");
    }

    /**
     * Una settimana in pagina, servita dal server, e le frecce sono collegamenti.
     *
     * <p><b>C'è stato un carosello a tre pannelli e non c'è più</b>, e la storia merita di restare
     * scritta qui perché è il motivo per cui questo test dice il contrario di quello che diceva.
     *
     * <p>Era nato per far scorrere le settimane col dito. È durato due commit e ha rotto tre cose
     * insieme: il trascinamento degli allenamenti (lo script guardava <i>una</i> griglia e di
     * griglie ce n'erano tre), il bottone «Sposta» (che tornava a ricaricare la pagina), e il
     * pannello a fuoco — settimana <i>e</i> mese si aprivano su quello di prima, perché con tre
     * pannelli in una pista che scorre il posto giusto non è dove la pagina nasce ma dove uno
     * script la mette, e quello script dipende da larghezze che al caricamento non ci sono ancora.
     *
     * <p>Poi lo scorrimento col dito è stato tolto da questa pagina — qui il dito sposta gli
     * allenamenti — e a quel punto il carosello non serviva più a niente: tre pannelli per un
     * movimento che parte solo da due frecce sono tre volte il lavoro e tre volte i modi di
     * sbagliare.
     *
     * <p>Quindi quello che questo test tiene adesso è l'assenza: <b>una griglia sola</b>, perché è
     * la condizione da cui dipende il trascinamento.
     */
    @Test
    @DisplayName("una settimana in pagina, e le frecce sono collegamenti veri")
    void oneWeekAtATime() {
        String page = render(0, settimana(null));

        assertThat(count(page, "class=\"agenda-week\""))
                .as("una griglia sola: con piu' di una, lo script del trascinamento ne guarda una"
                        + " e l'atleta ne ha davanti un'altra")
                .isEqualTo(1);
        assertThat(page)
                .as("le frecce portano alla stessa pagina con un'altra settimana, quindi sfogliare"
                        + " funziona anche prima che lo script arrivi")
                .contains("/planned?settimana=");
        assertThat(page)
                .as("e non sono piu' i comandi di un carosello")
                .doesNotContain("data-week-step")
                .doesNotContain("data-week-track");
    }

    /**
     * Ai bordi della finestra la freccia resta dov'è, spenta.
     *
     * <p>Due frecce che compaiono e spariscono sono una riga che cambia forma da sola — lo stesso
     * difetto già corretto una volta sui tre bottoni della pagina del programma.
     */
    @Test
    @DisplayName("al bordo la freccia si spegne invece di sparire")
    void theArrowGoesQuietRatherThanAway() {
        String indietroTutta = render(-1, settimana(null));

        assertThat(indietroTutta)
                .as("la freccia indietro c'e' ancora")
                .contains("week-nav-prev")
                .as("ma e' spenta")
                .contains("is-spent");
    }

    /**
     * Le condizioni senza cui il trascinamento non parte — <b>rimesse com'erano la mattina del
     * 21/09/2026</b>, che è l'ultima forma di cui si sa per certo che funzionava sul telefono.
     *
     * <p><b>Chiesto così:</b> <i>«ripristina la stessa identica logica di trascinamento dell'icona
     * che funzionava stamattina, IDENTICA»</i>. Ne avevo cambiate tre cose credendo di aggiustarlo:
     * l'ancora dello script (dalla griglia alla carta), {@code setPointerCapture} sul pointerdown,
     * e gli ascoltatori spostati da {@code document} alla carta. Nessuna delle tre era il guasto —
     * quello era una pagina che si troncava, vedi {@code TheWholePageRendersTest} — e tenerle
     * sarebbe stato tenere tre modifiche non richieste sopra a un difetto risolto altrove.
     *
     * <p>Quindi questo test non difende più le <i>mie</i> tre condizioni: difende che il modulo sia
     * tornato quello. La forma è un fatto sulla sorgente, che è l'unica cosa per cui leggere il
     * testo è lo strumento giusto.
     */
    @Test
    @DisplayName("il trascinamento e' quello di stamattina: ancora, ascoltatori e soglia")
    void theDragIsTheOneThatWorked() throws IOException {
        String css = Files.readString(
                Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", " ");
        String js = Files.readString(
                Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("(?m)//[^\n]*", " ");

        // 1. Il gesto se lo prende IL CERCHIO, e nient'altro. Allargarlo a .agenda-item non ha
        //    risolto niente e toglie alla pagina lo scorrimento su tutto il blocco.
        assertThat(css)
                .as("senza questo il browser si prende il movimento e il trascinamento non parte")
                .containsPattern("\\.agenda-disc\\s*\\{[^}]*touch-action:\\s*none");
        assertThat(css)
                .as("e non sul blocco intorno: e' la riga che avevo aggiunto io, ed e' tornata via")
                .doesNotContainPattern("\\.agenda-item\\s*\\{[^}]*touch-action");

        // 2. L'ancora e' la griglia, e i moduli che la cercano sono due: questo e quello che
        //    accende il cerchio quando la scheda si apre. Se diventano tre, il ritaglio qui sotto
        //    va rivisto - e' la trappola di casa, una regola scritta per i casi che esistono.
        assertThat(count(js, "document.querySelector('.agenda-week')"))
                .as("due moduli guardano la griglia")
                .isEqualTo(2);

        // 3. Gli ascoltatori del movimento stanno sul DOCUMENTO. Spostarli sulla carta li lega a
        //    un elemento che il trascinamento attraversa, e non era cosi' stamattina.
        int modulo = js.lastIndexOf("document.querySelector('.agenda-week')");
        String blocco = js.substring(modulo, js.indexOf("})();", modulo));
        assertThat(blocco)
                .as("il pointerdown parte dalla griglia, il resto del gesto dal documento")
                .contains("week.addEventListener('pointerdown'")
                // Sul documento attraverso hybrxPagina (01/10), che li toglie quando la pagina cambia
                // senza ricaricare: il documento resta, la griglia no.
                .contains("pagina.ascolta(document, 'pointermove'")
                .contains("pagina.ascolta(document, 'pointerup'")
                .contains("pagina.ascolta(document, 'pointercancel'");
        assertThat(blocco)
                .as("e nessuna cattura del puntatore: stamattina non c'era")
                .doesNotContain("setPointerCapture");
        assertThat(blocco)
                .as("a separare il tocco dal trascinamento e' una soglia in pixel")
                .contains("var TO_DRAG =");
    }

    /**
     * Dalla home si arriva sulla settimana che contiene quella seduta.
     *
     * <p><i>«Quando seleziono un allenamento e faccio "sposta, modifica o cancella" dalla home deve
     * portarmi qua aprendo la settimana che prevede quell'allenamento.»</i> Il collegamento porta
     * l'id e nient'altro; finche' la pagina mostrava sempre la settimana di adesso bastava, da
     * quando si sfoglia no: una seduta fra tre settimane non e' nemmeno in pagina, quindi il radio
     * che la apre non esiste.
     */
    @Test
    @DisplayName("l'id della seduta decide su quale settimana si apre la pagina")
    void arrivingFromTheHomeOpensItsWeek() throws IOException {
        String controller = Files.readString(
                Path.of("src/main/java/app/hybrx/controller/PlannedSessionController.java"),
                StandardCharsets.UTF_8);

        assertThat(controller)
                .as("la settimana si ricava dalla seduta da cui si arriva")
                .contains("planned.weekOffsetOf(user.id(), seduta)");
        assertThat(controller)
                .as("ma solo quando la settimana non e' stata chiesta per nome, o ogni freccia"
                        + " riporterebbe indietro alla seduta aperta")
                .contains("settimana != null ? null");
    }

    /** La carta si richiude, e chiusa resta chiusa. */
    @Test
    @DisplayName("la settimana e' una piega che si ricorda")
    void theCardFolds() throws IOException {
        String source = Files.readString(PAGE, StandardCharsets.UTF_8);

        assertThat(source)
                .as("una piega vera e non uno script: la nostra CSP non ammette il secondo")
                .contains("<details class=\"card-fold agenda-week-fold\"")
                .as("che si ricorda com'e' stata lasciata")
                .contains("data-remember=\"agenda-week\"")
                .as("e che nasce aperta, perche' e' la carta per cui la pagina si apre")
                .contains("data-remember=\"agenda-week\" open");
    }

    /**
     * Rende la carta della settimana con un modello minimo.
     *
     * <p>Solo il frammento della settimana e non la pagina intera: il resto di {@code planned.html}
     * vuole il calendario del mese, i piani, la proposta del coach e mezzo profilo, e un modello di
     * cinquanta righe verifica soprattutto sé stesso. Quello che qui conta è che le espressioni
     * nuove si risolvano davvero.
     */
    private static String render(int offset, List<AgendaDay> week) {
        return render(context -> {
            context.setVariable("agendaWeek", week);
            context.setVariable("agendaWeekOffset", offset);
            context.setVariable("agendaWeekFirst", -1);
            context.setVariable("agendaWeekLast", 12);
            context.setVariable("agendaWeekRange", "5 – 11 ottobre");
            context.setVariable("agendaHasRecorded",
                    week.stream().anyMatch(AgendaDay::hasActivities));
            context.setVariable("today", OGGI);
            context.setVariable("openSession", null);
            // Le frecce della settimana portano con se' il mese che si sta guardando, o cambiare
            // settimana rimetterebbe il calendario su oggi.
            context.setVariable("monthOffset", 0);
        });
    }

    private static int count(String page, String needle) {
        return page.split(java.util.regex.Pattern.quote(needle), -1).length - 1;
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
        return ((TemplateEngine) engine)
                .process("training/planned", java.util.Set.of("#settimana"), context);
    }
}
