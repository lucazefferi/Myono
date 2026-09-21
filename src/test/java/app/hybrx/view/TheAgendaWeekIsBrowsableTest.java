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

import app.hybrx.service.PlannedSessionService;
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
     * Tre settimane in pagina: è quello che rende continuo lo scorrimento col dito.
     *
     * <p><i>«Ora scorrendo da una settimana all'altra si ricarica la pagina dall'inizio, non deve
     * essere così: deve scorrere la prossima settimana senza soluzione di continuità, con la
     * settimana che si muove animata come quando la sposti col dito.»</i>
     *
     * <p>Quello che si scorre col dito dev'essere già nel documento: un carosello che va a prendere
     * il pannello mentre lo si trascina mostra un buco, e il buco si vede proprio nel momento in
     * cui l'occhio è sul movimento. Un pannello solo renderebbe la pagina senza renderla
     * scorrevole, quindi questa riga conta i pannelli.
     *
     * <p>Ai bordi ce ne sono due e non tre, ed è giusto: oltre la settimana scorsa non c'è niente
     * da far scorrere, e un pannello vuoto raggiungibile col dito sarebbe peggio di una freccia
     * spenta.
     */
    @Test
    @DisplayName("la pista porta le settimane vicine, non una sola")
    void theTrackCarriesItsNeighbours() {
        // Sul nome della classe e non sull'attributo intero: il pannello al centro ne porta una
        // terza - week-panel-here - e un confronto sull'attributo completo ne perderebbe uno.
        // E' l'inciampo di casa, un attributo confrontato per intero che si rompe il giorno che
        // l'elemento prende una classe in piu'.
        assertThat(count(render(3, settimana(null)), "agenda-week-panel"))
                .as("in mezzo al piano la pista ha la settimana prima, quella mostrata e quella dopo")
                .isEqualTo(3);

        assertThat(count(render(-1, settimana(null)), "agenda-week-panel"))
                .as("al bordo indietro non nasce un pannello prima della prima")
                .isEqualTo(2);

        assertThat(render(0, settimana(null)))
                .as("ed e' la pista condivisa con la home e con il calendario del mese, non una"
                        + " terza scritta apposta")
                .contains("data-week-track")
                .contains("data-week-step=\"-1\"")
                .contains("data-week-step=\"1\"");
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
     * Le tre cose che il carosello ha rotto, e che ora sono fatti sulla sorgente.
     *
     * <p>Tutte e tre riportate insieme: <i>«hai rotto tutto, lo spostamento degli allenamenti
     * ancora non funziona, le icone proprio non si muovono, inoltre se seleziono un allenamento e
     * clicco sposta ricarica la pagina sulla settimana scorsa»</i>.
     *
     * <p>Il trascinamento vero l'ho verificato renderizzando la carta in Chromium e simulando un
     * dito: un test qui non puo' farlo, e dirlo e' meglio che fingerlo. Quello che questo test tiene
     * sono le tre condizioni senza le quali quel gesto non parte proprio — ognuna e' una riga che
     * qualcuno puo' togliere senza accorgersene, e nessuna delle tre fa rumore quando cade.
     */
    @Test
    @DisplayName("le tre condizioni senza cui il trascinamento non parte")
    void whatTheDragNeedsToExist() throws IOException {
        String css = Files.readString(
                Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", " ");
        String js = Files.readString(
                Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("(?m)//[^\n]*", " ");

        // 1. Il BLOCCO della seduta si prende il gesto, non il solo cerchio dentro: quello che vale
        //    per un dito e' l'intersezione con gli antenati, e il pan-y della pista trasformava in
        //    scorrimento ogni pressione che cadeva sul bordo invece che sul cerchio.
        assertThat(css)
                .as("senza questo, un dito che prende il cerchio di sbieco scorre invece di"
                        + " trascinare - ed e' la maggior parte dei tentativi")
                .containsPattern("\\.agenda-item\\s*\\{[^}]*touch-action:\\s*none");

        // 2. Lo script guarda la CARTA e non una griglia: di griglie ce ne sono tre, e quella che
        //    querySelector trova per prima e' la settimana scorsa.
        assertThat(js)
                .as("ancorato a una griglia sola, lo script ascolta la settimana sbagliata")
                .contains("document.querySelector('.agenda-week-card')")
                .doesNotContain("document.querySelector('.agenda-week')");

        // 3. Il puntatore si cattura: senza, il flusso di eventi cambia padrone appena il dito esce
        //    dal blocco - e trascinando esce per definizione.
        // Ritagliato sul modulo dell'agenda e non sul file: setPointerCapture lo usano anche il
        // trascinamento della libreria schede e quello della settimana proposta, quindi un
        // contains sul file intero sarebbe verde anche togliendolo da qui. Provato: lo era.
        // L'ULTIMA e non la prima: l'ancora compare due volte, perche' anche lo script che
        // evidenzia la seduta aperta guarda la carta, ed e' scritto prima. Preso il primo, il
        // ritaglio era il modulo sbagliato - e il test e' andato rosso sul codice giusto, che e'
        // il modo in cui l'ho scoperto.
        assertThat(count(js, "document.querySelector('.agenda-week-card')"))
                .as("due moduli guardano la carta: se diventano tre, questo ritaglio va rivisto")
                .isEqualTo(2);
        int modulo = js.lastIndexOf("document.querySelector('.agenda-week-card')");
        assertThat(js.substring(modulo, js.indexOf("})();", modulo)))
                .as("senza la cattura il trascinamento muore a meta' strada")
                .contains("setPointerCapture");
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
        // La finestra che il controller costruisce: la settimana chiesta piu' le due vicine, dentro
        // ai limiti. Tre pannelli in pagina sono cio' che rende continuo lo scorrimento col dito, e
        // un test che ne desse uno solo direbbe che la pagina rende senza dire che scorre.
        List<PlannedSessionService.AgendaWeek> finestra = new java.util.ArrayList<>();
        for (int n = Math.max(-1, offset - 1); n <= Math.min(12, offset + 1); n++) {
            finestra.add(new PlannedSessionService.AgendaWeek(n, n == offset ? week : vuota()));
        }
        java.util.Map<Integer, String> intervalli = new java.util.HashMap<>();
        finestra.forEach(una -> intervalli.put(una.offset(), "5 – 11 ottobre"));

        return render(context -> {
            context.setVariable("agendaWeeks", finestra);
            context.setVariable("agendaWeek", week);
            context.setVariable("agendaWeekOffset", offset);
            context.setVariable("agendaWeekFirst", -1);
            context.setVariable("agendaWeekLast", 12);
            context.setVariable("agendaWeekRange", "5 – 11 ottobre");
            context.setVariable("agendaWeekRanges", intervalli);
            context.setVariable("agendaHasRecorded",
                    week.stream().anyMatch(AgendaDay::hasActivities));
            context.setVariable("today", OGGI);
            context.setVariable("openSession", null);
        });
    }

    private static int count(String page, String needle) {
        return page.split(java.util.regex.Pattern.quote(needle), -1).length - 1;
    }

    /** Sette colonne senza niente sopra, per i pannelli vicini. */
    private static List<AgendaDay> vuota() {
        return settimana(null);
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
