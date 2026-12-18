package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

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

import app.myono.dto.AthleteEventView;
import app.myono.dto.WeekAtAGlance;
import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;
import app.myono.service.AthleteEventService;
import app.myono.service.MemoryService;
import app.myono.service.PlannedSessionService;

/**
 * Il riquadro che segna una data: una gara, un test, un rientro, un intervento.
 *
 * <p><b>Chiesto così:</b> <i>"la gara era ieri! Aggiungi un box sotto a 'aggiungi allenamento
 * manualmente' chiamato 'aggiungi una gara o un evento' che apre calendario e permette di
 * memorizzare la data precisa per un evento importante (gara, test, rientro in attività, un
 * intervento chirurgico ecc)"</i>.
 *
 * <p><b>E il difetto che chiude.</b> Il giorno <em>dopo</em> una gara di 5 km il coach aveva scritto
 * <i>"con la gara di 5 km in arrivo, è fondamentale accumulare più chilometri"</i>. Non aveva
 * sbagliato a leggere: leggeva una nota che diceva <i>"oggi ho una gara da 5 km"</i>, scritta due
 * giorni prima. Una frase con dentro "oggi" è vera un giorno solo, e le note non scadono.
 *
 * <p>Quindi la cosa che questo test sorveglia non è il riquadro, è <b>il verso del tempo</b>: che
 * una data passata si legga come passata, su ogni schermo dove compare.
 */
class TheDatesTheyMarkedTest {

    private static final Path FRAGMENT =
            Path.of("src/main/resources/templates/fragments/athlete-events.html");
    private static final Path WEEK_CARD =
            Path.of("src/main/resources/templates/fragments/next-workout.html");

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 13);

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static AthleteEventView event(LocalDate day, EventKind kind, String title) {
        return event(day, kind, title, null);
    }

    /** Con la disciplina, dove il tipo ne ha una: e' quella che disegna l'icona nella striscia. */
    private static AthleteEventView event(LocalDate day, EventKind kind, String title,
            app.myono.model.SportType sport) {
        return AthleteEventView.of(
                new AthleteEvent(UUID.randomUUID(), day, kind, title, null, sport), TODAY);
    }

    /**
     * Il conto dei giorni si fa in Java, e porta il segno con sé.
     *
     * <p>«Fra 23 giorni» e «23 giorni fa» sono la stessa sottrazione col segno opposto, ed è il
     * segno la cosa che era andata persa. Un test che chiedesse solo il numero passerebbe anche
     * scambiando i due versi — che è esattamente il difetto.
     */
    @Test
    @DisplayName("ieri è ieri, domani è domani, e i giorni sono contati qui")
    void theDirectionOfTimeIsCarried() {
        AthleteEventView yesterday = event(TODAY.minusDays(1), EventKind.RACE, "Gara 5 km");
        assertThat(yesterday.isPast()).isTrue();
        assertThat(yesterday.isToday()).isFalse();
        assertThat(yesterday.days()).isEqualTo(1);

        AthleteEventView soon = event(TODAY.plusDays(23), EventKind.RACE, "Mezza di Verona");
        assertThat(soon.isPast()).isFalse();
        assertThat(soon.days()).isEqualTo(23);

        AthleteEventView now = event(TODAY, EventKind.TEST, "Test 5000");
        assertThat(now.isToday()).isTrue();
        assertThat(now.isPast()).as("oggi non è passato").isFalse();
    }

    /**
     * Il riquadro si rende intero, con i testi veri.
     *
     * <p>Renderlo e non leggerlo: la trappola di questo progetto è che un frammento col sorgente
     * perfettamente giusto smetta di rendere a metà — un {@code #{...}} annidato dentro un altro è
     * bastato, una volta, a far arrivare la pagina troncata con stato 200 e a spegnere HTMX per
     * otto ore.
     */
    @Test
    @DisplayName("il riquadro si rende intero, con le voci e i testi al loro posto")
    void theBoxRendersWhole() {
        String html = render(List.of(
                event(TODAY.minusDays(1), EventKind.RACE, "Gara 5 km"),
                event(TODAY.plusDays(23), EventKind.RACE, "Mezza di Verona")));

        assertThat(html)
                .as("il comando, con le parole della home e di /programma: dal taglio 8 (27/09) lo storico"
                        + " non dice piu' «Aggiungi una gara, evento o obiettivo»")
                .contains("Fissa una gara o un evento")
                .doesNotContain("Aggiungi una gara, evento o obiettivo");
        assertThat(html)
                .as("il calendario, che è il modo in cui si sceglie la data")
                .contains("type=\"date\"");
        assertThat(html)
                .as("e i cinque tipi, presi dall'enum e non scritti nel template")
                .contains("Gara").contains("Test").contains("Rientro").contains("Intervento");
        // Il verso del tempo non si controlla piu' qui: questo riquadro non elenca piu' niente -
        // l'elenco lo fa la carta delle gare, con la riga del frammento - e le tre frasi sono
        // passate a theTimeOfADateReadsRight, che rende quella riga. Vedi CLAUDE.md: quando la
        // frase che un controllo sorveglia si sposta, si sposta il controllo, non si cancella.
        assertThat(html)
                .as("nessuna chiave rimasta senza testo: Thymeleaf stampa ??chiave_it?? e l'atleta"
                        + " lo legge")
                .doesNotContain("??");
    }

    /** Senza niente di segnato l'elenco non c'è, e il modulo sì: è il primo uso del riquadro. */
    @Test
    @DisplayName("senza date segnate resta il solo modulo")
    void withNothingMarkedOnlyTheFormIsThere() {
        String html = render(List.of());

        assertThat(html).doesNotContain("event-list");
        assertThat(html).contains("Fissa una gara o un evento");
    }

    /**
     * Sulla home resta <b>un collegamento</b>, e sta dove stava il riquadro: sotto l'inserimento
     * manuale.
     *
     * <p>Tutti e due si sono spostati dentro la carta della settimana — <i>"questi due comandi
     * inglobali dentro al box programma settimanale, in due mini box da una riga"</i> — e l'ordine
     * fra loro è la cosa che non cambia: uno riguarda un allenamento che c'è stato, l'altro una
     * data verso cui l'allenamento punta, e il secondo è stato chiesto <i>"sotto a aggiungi
     * allenamento manualmente"</i>.
     *
     * <p><b>Quello che è cambiato è cosa fa.</b> Apriva il modulo lì — <i>"ora apre il form in
     * homepage e non va bene, deve rimandare alla sezione dedicata"</i> — e adesso porta su «Gare,
     * eventi e obiettivi», con {@code ?aggiungi} perché di là il riquadro sia già aperto: mandare
     * qualcuno su una pagina dove deve ripremere il comando appena premuto è cerimonia al posto di
     * un'azione.
     *
     * <p><b>Dal 06/10 la tessera prima non e' piu' l'inserimento manuale</b>: sotto la settimana «Aggiungi attività»
     * programma una seduta (il foglio «Nuova seduta»), e «Registra un allenamento» sta in «Attività recenti»
     * ({@code TheHomeTellsPlanningFromRecordingTest}). L'ordine resta: prima l'allenamento, poi la data.
     */
    @Test
    @DisplayName("sulla home c'e' un collegamento alla sezione dedicata, dopo «Crea un piano»")
    void theHomeLinksToTheDedicatedSection() throws IOException {
        String page = read(WEEK_CARD);

        // Dal 03/11 la tessera prima è «Crea un piano» (Luca: «Questo bottone diventa crea un piano»); «Aggiungi attività» sta in
        // «Attività recenti» (TheHomeTellsPlanningFromRecordingTest), e il foglio della scelta resta in questa carta.
        int adding = page.indexOf("@{/piani/nuovo}");
        int events = page.indexOf("@{/programma(aggiungi=true)}");

        assertThat(adding).as("«Crea un piano» c'è").isGreaterThan(-1);
        assertThat(events).as("e il collegamento alle date anche").isGreaterThan(-1);
        assertThat(events).as("dopo, non prima").isGreaterThan(adding);
        assertThat(page)
                .as("e il modulo NON si apre piu' qui: e' la richiesta, alla lettera")
                .doesNotContain("~{fragments/athlete-events :: athleteEvents}");
        assertThat(read(Path.of("src/main/resources/templates/training/programme.html")))
                .as("sta sulla pagina che porta il suo nome, dal 25/09 come foglio sotto il comando")
                .contains("~{fragments/athlete-events :: eventSheet}");
    }

    /**
     * Il coach riceve il verso del tempo scritto in lettere, non solo la data.
     *
     * <p>Dare "12/09" e lasciare che sia il modello a stabilire se è passato è esattamente il
     * passaggio in cui la gara di ieri è diventata quella in arrivo.
     */
    @Test
    @DisplayName("al coach il passato arriva dichiarato passato, a parole")
    void theCoachIsToldWhichWayTimeRuns() throws IOException {
        String service = read(Path.of(
                "src/main/java/app/myono/service/AthleteEventService.java"));

        assertThat(service)
                .as("le tre frasi, e il conto già fatto")
                .contains("ALREADY HAPPENED")
                .contains("UPCOMING")
                .contains("ChronoUnit.DAYS.between(today, event.getEventOn())");

        assertThat(read(Path.of("src/main/java/app/myono/service/MarkedDates.java")))
                .as("e il blocco che le mette nel prompt lo dice di nuovo, perché la riga da sola"
                        + " si può ancora leggere di sfuggita")
                .contains("NEVER call something in the past")
                .as("e che il conto dei giorni batte qualunque parola: \"fra 7 giorni\" non è"
                        + " domani, ed è esattamente quello che il coach ha detto")
                .contains("is not tomorrow")
                .as("e che sono già a calendario, perché le ha chiesto di aggiungerle di nuovo")
                .contains("Never ask them to add one that is");

        // ---------- e lo leggono TUTTI e due i coach, che è il motivo per cui è una classe ----------
        //
        // Era un metodo privato del servizio della home, quindi arrivava ai cinque riquadri e a
        // nessun altro. Riferito con due schermate della stessa sera: sotto l'anello "domani la
        // priorità è arrivare fresco per la gara", in chat "prima della gara di domenica", con la
        // gara segnata sette giorni dopo. Due coach, due date, la stessa ora.
        assertThat(read(Path.of(
                "src/main/java/app/myono/service/DashboardCommentService.java")))
                .as("i riquadri della home")
                .contains("MarkedDates.appendTo(");
        assertThat(read(Path.of("src/main/java/app/myono/service/CoachPrompt.java")))
                .as("e la chat, che non le ha mai avute")
                .contains("MarkedDates.appendTo(");
    }

    /**
     * La colonna giusta, e solo quella.
     *
     * <p><b>Chiesto guardando la striscia:</b> <i>"rendi evidente dove ho fissato un evento"</i>.
     * Una gara di domenica cambia il mercoledi', e sette colonne tutte uguali non avevano modo di
     * dirlo.
     *
     * <p>Il test che conta e' che l'evento cada su un giorno solo: accendere tutta la settimana e'
     * l'errore che un {@code filter} sbagliato produce, e sullo schermo somiglia abbastanza a
     * «funziona» da passare inosservato.
     */
    @Test
    @DisplayName("la data segnata si posa sulla sua colonna, non sulle altre sei")
    void theEventLandsOnItsOwnColumn() {
        AthleteEventView race = event(TODAY.plusDays(2), EventKind.RACE, "Mezza di Verona");

        WeekAtAGlance week = new WeekAtAGlance(List.of(
                        TODAY, TODAY.plusDays(1), TODAY.plusDays(2), TODAY.plusDays(3)).stream()
                .map(day -> new WeekAtAGlance.Day(day, List.of(), WeekAtAGlance.State.REST))
                .toList())
                .withEvents(List.of(race));

        assertThat(week.days().stream().filter(WeekAtAGlance.Day::hasEvent).map(Day -> Day.day()))
                .as("una colonna sola, quella della gara")
                .containsExactly(TODAY.plusDays(2));
        assertThat(week.days().get(2).events().get(0).title()).isEqualTo("Mezza di Verona");
    }

    /**
     * E anche sulla griglia della settimana, che era l'unica delle tre a non saperne niente.
     *
     * <p><b>Segnalato così:</b> <i>"su home risulta la gara fissata, in attività programmate no."</i>
     * La striscia della home le aveva da sempre e il calendario del mese anche; questa griglia — che
     * è la stessa settimana disegnata allo stesso modo, una carta più sotto — no.
     *
     * <p>E non era una mancanza silenziosa: la colonna diceva <b>RIPOSO</b> sulla domenica della
     * gara, che è la cosa più sbagliata che si possa dire di quel giorno.
     */
    @Test
    @DisplayName("la colonna della settimana con una gara la mostra, e non dice più riposo")
    void theWeekColumnShowsTheRace() {
        LocalDate sunday = TODAY.plusDays(5);
        AthleteEventView race = event(sunday, EventKind.RACE, "10k Manesseno");

        var free = new PlannedSessionService.AgendaDay(sunday, List.of());
        assertThat(free.isFree()).as("senza niente è riposo").isTrue();

        var withRace = free.withEvents(List.of(race));
        assertThat(withRace.hasEvent()).isTrue();
        // Quello che la pagina legge: una riga sr-only per data, dal titolo (planned.html). Non un
        // metodo che la pagina non chiama più (scan S-139).
        assertThat(withRace.events()).extracting(AthleteEventView::title)
                .containsExactly("10k Manesseno");
        assertThat(withRace.isFree())
                .as("una domenica con una gara sopra non è riposo")
                .isFalse();

        assertThat(new PlannedSessionService.AgendaDay(TODAY, List.of()).withEvents(List.of(race))
                        .hasEvent())
                .as("e la gara sta sulla sua colonna, non su tutte")
                .isFalse();
    }

    /**
     * Il puntino e la colonna hanno <b>due nomi diversi</b>, e la prima stesura gliene dava uno solo.
     *
     * <p>Non è uscito un colore sbagliato: è uscita la colonna della domenica larga sette pixel e in
     * posizione assoluta sopra il titolo della carta, perché le regole del puntino le prendeva anche
     * lei. La striscia della home tiene i due nomi separati da sempre — {@code week-day-event} e
     * {@code week-event} — ed è la ragione per cui lì non è mai successo.
     */
    @Test
    @DisplayName("il puntino e la colonna che lo contiene non condividono il nome")
    void theDotAndItsColumnDoNotShareAName() throws IOException {
        String page = read(Path.of("src/main/resources/templates/training/planned.html"));

        assertThat(page)
                .contains("<span class=\"agenda-day-mark\" th:if=\"${slot.hasEvent()}\">")
                .contains("(${slot.hasEvent()} ? 'agenda-day-event ' : '')");

        String css = read(Path.of("src/main/resources/static/css/app.css"));
        int dot = css.indexOf(".agenda-day-mark {");
        assertThat(dot).isGreaterThan(0);
        assertThat(css.substring(dot, css.indexOf('}', dot)))
                .as("il puntino è quello che si stacca in un angolo")
                .contains("position: absolute")
                .contains("width: 7px");
    }

    /** E lo stesso sul calendario del mese: <i>"anche lì evidenzia dove ho fissato un evento"</i>. */
    @Test
    @DisplayName("la casella del mese si accende solo sul giorno della data segnata")
    void theMonthCellLightsUpOnlyOnItsDay() {
        AthleteEventView race = event(TODAY.plusDays(2), EventKind.RACE, "Mezza di Verona");

        PlannedSessionService.MonthGrid month = new PlannedSessionService.MonthGrid(
                java.time.YearMonth.from(TODAY),
                List.of(TODAY, TODAY.plusDays(1), TODAY.plusDays(2)).stream()
                        .map(day -> new PlannedSessionService.MonthCell(
                                day, true, day.equals(TODAY), false, List.<String>of()))
                        .toList())
                .withEvents(List.of(race));

        assertThat(month.cells().stream()
                        .filter(PlannedSessionService.MonthCell::hasEvent)
                        .map(PlannedSessionService.MonthCell::day))
                .containsExactly(TODAY.plusDays(2));
        assertThat(month.cells().get(2).eventTitles())
                .as("il titolo entra nell'etichetta letta ad alta voce: un puntino, da solo, non"
                        + " dice niente")
                .isEqualTo("Mezza di Verona");
    }

    /**
     * "La prossima" e' una sola, e oggi conta.
     *
     * <p>Il giorno della gara e' il giorno in cui il promemoria serve di piu': farlo sparire la
     * mattina stessa sarebbe la stessa perdita del verso del tempo da cui nasce tutto questo, presa
     * dall'altro lato. Una gara davanti vince sulla data piu' vicina (07/11): qui le date che arrivano sono due test, e la
     * gara passata non conta.
     */
    @Test
    @DisplayName("la prossima data e' la prima non ancora passata, oggi compreso")
    void theNextOneIsTheFirstStillToCome() {
        AthleteEventView past = event(TODAY.minusDays(3), EventKind.RACE, "Gara 5 km");
        AthleteEventView today = event(TODAY, EventKind.TEST, "Test 5000");
        AthleteEventView later = event(TODAY.plusDays(23), EventKind.TEST, "Test di forza");

        assertThat(AthleteEventView.nextOf(List.of(past, today, later)).title())
                .isEqualTo("Test 5000");
        assertThat(AthleteEventView.nextOf(List.of(past, later)).title())
                .isEqualTo("Test di forza");
        assertThat(AthleteEventView.nextOf(List.of(past)))
                .as("niente da ricordare, e il promemoria semplicemente non c'e'")
                .isNull();
        assertThat(AthleteEventView.nextOf(List.of())).isNull();
    }

    /**
     * La striscia della settimana, resa, con la data segnata addosso.
     *
     * <p>Resa e non letta. Il frammento e' quello che ha gia' prodotto in questo progetto un bug da
     * una mattina - un'espressione non valida ferma Thymeleaf a meta' pagina e la risposta arriva
     * troncata con stato 200 - e leggere il sorgente e' esattamente la verifica che non lo trova.
     *
     * <p><b>E il promemoria sta sotto le colonne</b>: <i>«elimina il commento sotto al calendario e
     * sostituiscilo col reminder del prossimo evento salvato»</i>. Nel primo taglio del mock 01
     * (26/09) era salito in «Oggi»; dopo le verifiche è tornato qui, dove quella frase lo voleva, con
     * la riga nuova (la stessa di {@code /programma}).
     */
    @Test
    @DisplayName("la colonna della gara si accende, e sotto la settimana c'e' la riga della prossima data")
    void theStripShowsTheEventAndTheReminder() {
        AthleteEventView race = event(TODAY.plusDays(2), EventKind.RACE, "Mezza di Verona");

        String html = renderStrip(week(race), race);

        assertThat(html)
                .as("la colonna che porta la gara, e il titolo per chi legge con lo screen reader")
                .contains("week-day-event")
                .contains("week-event")
                .contains("Mezza di Verona");
        int dates = html.indexOf("id=\"date-segnate\"");
        assertThat(dates).as("le date sotto la striscia").isGreaterThan(html.indexOf("week-strip"));
        assertThat(html.substring(dates))
                .as("con la riga della gara e quanto manca")
                .contains("event-row")
                .contains("fra 2 giorni");
        assertThat(html)
                .as("nessuna chiave rimasta senza testo")
                .doesNotContain("??");
    }

    /** Senza date segnate nessuna colonna si accende. */
    @Test
    @DisplayName("una settimana senza date segnate resta com'era")
    void aWeekWithNothingMarkedIsUnchanged() {
        String html = renderStrip(week(), null);

        assertThat(html).doesNotContain("week-day-event");
        assertThat(html).doesNotContain("event-row");
        assertThat(html)
                .as("le sette colonne restano")
                .contains("week-strip");
    }

    /** Quattro giorni, tutti di riposo: alla striscia servono le colonne, non il loro contenuto. */
    private static WeekAtAGlance week(AthleteEventView... marked) {
        return new WeekAtAGlance(List.of(
                        TODAY, TODAY.plusDays(1), TODAY.plusDays(2), TODAY.plusDays(3)).stream()
                .map(day -> new WeekAtAGlance.Day(day, List.of(), WeekAtAGlance.State.AHEAD))
                .toList())
                .withEvents(List.of(marked));
    }


    /**
     * <b>«Modifica» porta il suo modulo con sé</b>, e questa prova lo <em>rende</em>.
     *
     * <p><i>«Quando clicco modifica deve aprirmi la schermata "gare e obiettivi".»</i> Il riquadro
     * della gara è un collegamento a {@code /events?edit=<id>}, che adesso atterra sulla pagina
     * delle gare: lì il modulo non sta più dentro a un elenco, ce lo porta la riga stessa.
     *
     * <p>Renderlo e non leggerlo, perché il pezzo nuovo è una <b>chiamata a un frammento con
     * parametri</b> dentro a un {@code th:block} condizionale — e lì ci sono due modi di sbagliare
     * che un {@code contains} non vede: un'espressione non valida tronca la pagina con stato 200, e
     * il {@code th:if} messo sullo stesso tag del {@code th:replace} non decide niente, perché
     * l'inserimento vale 100 e la condizione 300.
     */
    @Test
    @DisplayName("la riga della gara porta il modulo di correzione, e si rende")
    void theRaceRowCarriesItsEditForm() {
        AthleteEventView race = event(TODAY.plusDays(23), EventKind.RACE, "Mezza di Verona");

        String conCorrezione = render("fragments/week-strip", "eventRow", context -> {
            context.setVariable("event", race);
            context.setVariable("from", "programma");
            context.setVariable("eventEditing", race.id());
            context.setVariable("today", TODAY);
        });
        // Il nome DENTRO all'attributo, con un confine che conta il trattino: "event-edit" sta in
        // "week-next-event-edit", che era la voce «Modifica» della riga fino al 26/09 - quindi un
        // contains secco era verde anche senza modulo, e lo sarebbe di nuovo con un nome simile. Preso in pieno scrivendo questo file, ed e' la trappola
        // scritta in CLAUDE.md. L'attributo intero fra virgolette la chiudeva, ma va rosso il
        // giorno che la piega prende una seconda classe - ed e' successo. E `\b` non basta: fra il
        // trattino e la "e" un confine di parola c'e', quindi \bevent-edit\b si accende dentro a
        // week-next-event-edit esattamente come il contains secco. Il confine giusto e' "niente
        // che faccia parte di un nome di classe", trattino compreso.
        // Dal 24/10 il modulo e' il foglio dal basso (eventEditSheet, mock B di Luca), aperto dal server e con i valori
        // della gara: il giorno, il nome, il tipo scelto fra le tessere.
        assertThat(conCorrezione)
                .as("il foglio c'e', ed e' aperto sulla gara che si sta correggendo")
                .containsPattern("class=\"[^\"]*(?<![-\\w])event-edit-sheet(?![-\\w])")
                .contains(" open=\"open\"").contains("data-sheet-autoopen=\"1\"")
                .contains("data-event-form")
                .contains("type=\"date\"").contains("value=\"" + race.eventOn() + "\"")
                .contains("value=\"Mezza di Verona\"")
                .containsPattern("value=\"RACE\"[^>]*checked=\"checked\"");

        String senza = render("fragments/week-strip", "eventRow", context -> {
            context.setVariable("event", race);
            context.setVariable("from", "programma");
            context.setVariable("eventEditing", null);
            context.setVariable("today", TODAY);
        });
        assertThat(senza)
                .as("e senza nessuna riga da correggere non c'e': e' la condizione a decidere,"
                        + " che sullo stesso tag del th:replace non deciderebbe niente")
                // Lo stesso confine di parola del controllo qui sopra, e qui pesa il doppio: un
                // controllo di ASSENZA scritto sull'attributo intero sarebbe verde il giorno che
                // la piega prende una seconda classe - cioe' verde su un difetto.
                .doesNotContainPattern("class=\"[^\"]*(?<![-\\w])event-edit-sheet(?![-\\w])")
                .doesNotContain("data-event-form");
    }


    /**
     * <b>Le tre frasi del tempo, sulla riga che adesso le disegna.</b>
     *
     * <p>Stavano sull'elenco dentro al riquadro delle date; quell'elenco non si rendeva più e se
     * n'è andato, e queste sono <b>venute qui</b> invece di andarsene con lui — è la regola scritta
     * in {@code CLAUDE.md} per le chiavi contate: quando la frase che un controllo sorveglia si
     * sposta, si sposta il controllo.
     *
     * <p>La più importante è il singolare. <i>«1 giorni fa»</i> non è italiano, e quella riga si
     * legge <b>il giorno dopo la gara</b>, cioè quando la si guarda di più: l'accordo sta nel
     * pacchetto con un {@code choice}, e un {@code choice} malformato esplode al momento della resa
     * e in un diff sembra a posto.
     */
    @Test
    @DisplayName("oggi, ieri e fra tre settimane: tre frasi, e il singolare che regge")
    void theTimeOfADateReadsRight() {
        java.util.function.BiFunction<Integer, String, String> riga = (giorni, nome) ->
                render("fragments/week-strip", "eventRow", context -> {
                    context.setVariable("event", event(TODAY.plusDays(giorni), EventKind.RACE, nome));
                    context.setVariable("from", "programma");
                    context.setVariable("eventEditing", null);
                    context.setVariable("today", TODAY);
                });

        assertThat(riga.apply(-1, "Gara di ieri"))
                .as("il giorno dopo la gara, ed e' la riga che si legge di piu'")
                .contains("1 giorno fa")
                .doesNotContain("1 giorni");
        assertThat(riga.apply(0, "Gara di oggi"))
                .as("oggi non e' un conto, e' una parola")
                .contains("oggi");
        assertThat(riga.apply(23, "Mezza di Verona"))
                .contains("fra 23 giorni");
        assertThat(riga.apply(1, "Domani"))
                .as("e anche in avanti il singolare regge")
                .contains("fra 1 giorno")
                .doesNotContain("fra 1 giorni");
        assertThat(riga.apply(-1, "Gara di ieri") + riga.apply(23, "Mezza"))
                .as("nessuna chiave rimasta senza testo: Thymeleaf stampa ??chiave_it?? e si legge")
                .doesNotContain("??");
    }

    /**
     * <b>Una data già passata si vede e si corregge.</b>
     *
     * <p>Ha smesso di essere vero per un'ora: il riquadro che elencava anche il passato è stato
     * tolto dalla home, e la pagina delle gare — dove le date si correggono — mostrava solo quelle
     * ancora davanti. Una gara di ieri non compariva da nessuna parte, e «Modifica» da una casella
     * del calendario del mese atterrava su una pagina che quella riga non ce l'aveva.
     *
     * <p>Due cose insieme, e la seconda è quella che un occhio distratto non vede: la riga <b>c'è</b>,
     * e dice <i>«23 giorni fa»</i> e non <i>«fra -23 giorni»</i>. La sottrazione il segno ce l'ha, la
     * frase no — su questa striscia i due rami bastavano perché le date arrivavano già filtrate a
     * quelle future.
     */
    @Test
    @DisplayName("una gara passata si rende, e il verso del tempo e' scritto giusto")
    void aPastRaceStillRendersAndReadsRight() {
        AthleteEventView passata = event(TODAY.minusDays(23), EventKind.RACE, "Gara di tre settimane fa");

        String html = render("fragments/week-strip", "eventRow", context -> {
            context.setVariable("event", passata);
            context.setVariable("from", "programma");
            context.setVariable("eventEditing", null);
            context.setVariable("today", TODAY);
        });

        assertThat(html)
                .as("la riga c'e', ed e' spenta: una cosa da ricordare, non verso cui puntare")
                .contains("Gara di tre settimane fa")
                .containsPattern("class=\"[^\"]*(?<![-\\w])event-row-gone(?![-\\w])");
        // Ristretto alla frase di cui si parla, non alla pagina: un `doesNotContain("-23")` sulla
        // riga intera trovava "-23" dentro all'id della gara - "85a80c66-23a4-..." - e andava rosso
        // a seconda di che numero casuale era uscito quel giro. E' la trappola scritta in
        // CLAUDE.md sui controlli di assenza: si restringe il testo alla cosa che si sta dicendo.
        assertThat(html)
                .as("e il verso del tempo e' quello giusto")
                .contains("23 giorni fa")
                .doesNotContain("-23 giorni")
                .doesNotContain("fra -");

        // E il modulo si apre anche su di lei: e' il caso per cui la correzione esiste, "una gara
        // di ieri si corregge eccome, e' il caso in cui il nome o la data erano sbagliati".
        String conCorrezione = render("fragments/week-strip", "eventRow", context -> {
            context.setVariable("event", passata);
            context.setVariable("from", "programma");
            context.setVariable("eventEditing", passata.id());
            context.setVariable("today", TODAY);
        });
        assertThat(conCorrezione)
                .containsPattern("class=\"[^\"]*(?<![-\\w])event-edit-sheet(?![-\\w])")
                .contains("data-event-form");
    }

    /**
     * <b>Una gara passata senza tempo lo dice, e il modulo del risultato si apre quando lo si
     * chiede.</b>
     *
     * <p>Fino al 26/09 la piega «Com'e' andata?» era sempre sotto ogni gara passata — «sempre
     * presente sulle passate» — ed era una carta dentro alla riga: con la riga diventata una tessera
     * di elenco (mock 01) quella piega faceva le passate alte il doppio delle altre, e la regola delle
     * righe dice <i>tutte alte uguale</i> e <i>una tessera dentro a una carta non ha una faccia sua</i>.
     * Adesso la riga chiusa dice a destra cosa manca — <i>«senza tempo»</i>, come nello storico, perche'
     * una colonna vuota accanto ai tempi si legge come un difetto — e il modulo arriva quando la riga si
     * apre: da «Com'e' andata?» sulla home ({@code ?risultato=}) gia' aperto, da un tocco sulla riga
     * accanto alla correzione. Chi si ricorda dopo un mese di scrivere il proprio tempo lo trova
     * ancora dov'e' la gara: un tocco sulla riga.
     */
    @Test
    @DisplayName("una gara passata senza tempo lo dice, e il modulo del risultato arriva quando la riga si apre")
    void aPastRaceWithoutATimeSaysSo() {
        AthleteEventView passata = event(TODAY.minusDays(3), EventKind.RACE, "Mezza di Bergamo");
        java.util.function.Function<java.util.function.Consumer<WebContext>, String> riga = extra ->
                render("fragments/week-strip", "eventRow", context -> {
                    context.setVariable("event", passata);
                    context.setVariable("from", "programma");
                    context.setVariable("today", TODAY);
                    extra.accept(context);
                });

        String chiusa = riga.apply(context -> { });
        assertThat(chiusa)
                .as("a destra quello che manca, come nello storico gare")
                .contains("senza tempo")
                .as("e nessun modulo sotto: la riga e' alta come le altre")
                .doesNotContain("data-result-form")
                .doesNotContain("data-event-form");

        String chiesta = riga.apply(context -> context.setVariable("resultOpen", passata.id()));
        int piega = chiesta.indexOf("result-entry");
        assertThat(piega).as("arrivando da «Com'e' andata?» il modulo c'e'").isGreaterThan(-1);
        String classe = chiesta.substring(chiesta.lastIndexOf("class=\"", piega), piega);
        assertThat(classe)
                .as("e non e' una carta dentro alla tessera: e' una piega, come la correzione")
                .doesNotContainPattern("(?<![-\\w])card(?![-\\w])");
        assertThat(chiesta).contains("data-result-form").contains("open=\"open\"");

        String toccata = riga.apply(context -> context.setVariable("eventEditing", passata.id()));
        assertThat(toccata)
                .as("toccando la riga: la correzione aperta, e sotto il risultato da scrivere - dal 26/10 dentro al suo modulo,"
                        + " con un salva solo")
                .contains("data-event-form")
                .contains("data-result-asked");
    }

    /**
     * <b>La sera della gara «Com'e' andata?» trova il modulo, e la riga di una gara finita parla
     * come quella di una passata.</b>
     *
     * <p>La riga «Com'e' andata?» della home chiede il risultato dal momento in cui la gara e' finita,
     * oggi compreso ({@code RacesWaitingForAResult}), e porta a {@code /programma?risultato=}. Ma il
     * modulo si disegnava solo sulle gare <em>passate</em>, e una gara di oggi non lo e' (trovato il
     * 26/09 con un dito vero, la sera di una 5 km). Poi le verifiche hanno trovato il resto: aprendo
     * {@code /programma} da se' la stessa gara diceva «Modifica» e non «senza tempo», il tempo appena
     * scritto non si vedeva da nessuna parte, e {@code ?risultato=} apriva il modulo anche alle nove
     * del mattino, prima della partenza. Adesso decide la fine della gara ({@code endedToday}, dal
     * controller, con lo stesso conto di {@code AthleteEvent.endsAt}): finita, la riga e' quella di
     * una passata - il tempo o «senza tempo», e il modulo al tocco; non ancora finita, e' una data che
     * arriva, e il modulo del risultato non c'e' nemmeno chiedendolo.
     */
    @Test
    @DisplayName("la gara di oggi, finita, chiede il risultato come una passata; prima della fine no")
    void theRaceOfTodayTakesItsResultWhenItIsOver() {
        AthleteEventView oggi = event(TODAY, EventKind.RACE, "5k del parco");
        java.util.function.Function<java.util.function.Consumer<WebContext>, String> riga = extra ->
                render("fragments/week-strip", "eventRow", context -> {
                    context.setVariable("event", oggi);
                    context.setVariable("from", "programma");
                    context.setVariable("today", TODAY);
                    extra.accept(context);
                });

        String finita = riga.apply(context -> context.setVariable("endedToday", java.util.Set.of(oggi.id())));
        assertThat(finita)
                .as("finita e senza tempo: lo dice, come una passata, e non si offre da correggere")
                .contains("senza tempo")
                .doesNotContain("event-row-edit")
                .doesNotContain("data-result-form");

        String chiesta = riga.apply(context -> {
            context.setVariable("endedToday", java.util.Set.of(oggi.id()));
            context.setVariable("resultOpen", oggi.id());
        });
        assertThat(chiesta).contains("data-result-form").contains("senza tempo");

        String toccata = riga.apply(context -> {
            context.setVariable("endedToday", java.util.Set.of(oggi.id()));
            context.setVariable("eventEditing", oggi.id());
        });
        assertThat(toccata)
                .as("toccata su /programma: la correzione e sotto il risultato, come su una passata")
                .contains("data-event-form")
                .contains("data-result-asked");

        String prima = riga.apply(context -> context.setVariable("resultOpen", oggi.id()));
        assertThat(prima)
                .as("non ancora finita: ?risultato= non apre niente, e la riga si corregge")
                .doesNotContain("data-result-form")
                .doesNotContain("senza tempo")
                .contains("Modifica");
    }

    /**
     * <b>Il tempo appena scritto si vede sulla riga</b>, la sera stessa: prima la gara di oggi
     * restava «OGGI · MODIFICA» con il risultato gia' salvato, mentre le passate lo mostravano.
     */
    @Test
    @DisplayName("scritto il tempo, la riga della gara di oggi lo mostra")
    void theTimeJustWrittenShows() {
        AthleteEventView oggi = event(TODAY, EventKind.RACE, "5k del parco");
        app.myono.dto.ResultView tempo = new app.myono.dto.ResultView("21:48", null, null, null, null);

        String html = render("fragments/week-strip", "eventRow", context -> {
            context.setVariable("event", oggi);
            context.setVariable("from", "programma");
            context.setVariable("today", TODAY);
            context.setVariable("endedToday", java.util.Set.of(oggi.id()));
            context.setVariable("results", java.util.Map.of(oggi.id(), tempo));
        });

        assertThat(html).contains("21:48").doesNotContain("senza tempo");
    }

    /**
     * <b>La fine di una data segnata si conta in un posto solo</b>: la vista la chiede al conto
     * dell'entita' ({@code AthleteEvent.endOf}), e non se ne scrive un secondo.
     */
    @Test
    @DisplayName("una gara e' finita dopo l'ora e la durata; senza durata, a mezzanotte; un intervento mai")
    void aDateEndsWhereItsEntitySays() {
        AthleteEvent timed = new AthleteEvent(UUID.randomUUID(), TODAY, EventKind.RACE, "5k", null,
                app.myono.model.SportType.RUNNING);
        timed.planTiming(java.time.LocalTime.of(9, 0), (short) 30);
        AthleteEventView race = AthleteEventView.of(timed, TODAY);
        assertThat(race.hasEndedBy(TODAY.atTime(9, 29))).isFalse();
        assertThat(race.hasEndedBy(TODAY.atTime(9, 30))).isTrue();
        assertThat(race.hasEndedBy(null)).isFalse();

        assertThat(event(TODAY, EventKind.RACE, "Senza ora").hasEndedBy(TODAY.atTime(23, 59)))
                .as("senza ora ne' durata finisce a mezzanotte: l'avviso arriva tardi, non sbagliato")
                .isFalse();
        assertThat(event(TODAY, EventKind.SURGERY, "Intervento").hasEndedBy(TODAY.plusDays(1).atTime(12, 0)))
                .as("un intervento non finisce con un risultato")
                .isFalse();
    }

    /**
     * La carta intera: il carosello con dentro la settimana, e il promemoria sotto.
     *
     * <p>Una settimana sola nella finestra e non tre: qui si guarda cosa succede a una colonna e a
     * un promemoria, e le tre settimane sono affar del carosello.
     */
    private static String renderStrip(WeekAtAGlance week, AthleteEventView next) {
        return render("fragments/week-strip", "strip", context -> {
            context.setVariable("weekGlance", week);
            context.setVariable("weekWindow", List.of(week));
            context.setVariable("weekOffset", 0);
            context.setVariable("today", TODAY);
            context.setVariable("nextEvent", next);
        });
    }

    /**
     * Segnare una gara non lascia piu' una nota (03/10).
     *
     * <p>Lo faceva dal 13/09, perche' l'atleta aveva cercato la gara fra le note e non l'aveva trovata.
     * Ma la nota copiava una riga di {@code athlete_events} - «Ha in programma una gara il 03/05/2026»
     * - e la regola di Luca la vieta: <i>«le note aperte non devono salvare dati che sono presenti
     * nelle tabelle»</i>. Il coach le date le legge da {@code MarkedDates}, la pagina «Gare, eventi e
     * obiettivi» le mostra, e il servizio non conosce piu' la memoria.
     */
    @Test
    @DisplayName("segnare una gara non lascia una nota: la data e' gia' nella sua tabella")
    void markingARaceLeavesNoNote() throws IOException {
        String service = Files.readString(
                Path.of("src/main/java/app/myono/service/AthleteEventService.java"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)//.*$", "");
        assertThat(service)
                .doesNotContain("MemoryService")
                .doesNotContain("rememberAfterCommit")
                .doesNotContain("Ha in programma");
    }

    /**
     * La disciplina sta su tre tipi e non su cinque, e il tipo comanda.
     *
     * <p><b>Chiesto così:</b> <i>"aggiungi un menu solo per gara test e rientro per selezionare la
     * disciplina"</i>. È il <b>solo</b> la parte che conta: una gara, un test e un rientro sono
     * sempre <em>di</em> qualcosa; un intervento chirurgico no, e "altro" per definizione non si sa.
     *
     * <p>E la regola è nell'entità, non nel modulo: cambiare una gara in un intervento deve togliere
     * la disciplina, se no resta una corsa attaccata a un'operazione al menisco — e la striscia la
     * disegna, come se ci fosse da allenarsi.
     */
    @Test
    @DisplayName("solo gara, test e rientro hanno una disciplina, e il tipo comanda")
    void onlyThreeKindsCarryADiscipline() {
        assertThat(EventKind.RACE.hasDiscipline()).isTrue();
        assertThat(EventKind.TEST.hasDiscipline()).isTrue();
        assertThat(EventKind.RETURN.hasDiscipline()).isTrue();
        assertThat(EventKind.SURGERY.hasDiscipline()).isFalse();
        assertThat(EventKind.OTHER.hasDiscipline()).isFalse();

        AthleteEvent operazione = new AthleteEvent(UUID.randomUUID(), TODAY, EventKind.SURGERY,
                "Menisco", null, app.myono.model.SportType.RUNNING);
        assertThat(operazione.getSport())
                .as("una disciplina su un intervento non si salva nemmeno se arriva")
                .isNull();

        AthleteEvent gara = new AthleteEvent(UUID.randomUUID(), TODAY, EventKind.RACE,
                "10k", null, app.myono.model.SportType.RUNNING);
        assertThat(gara.getSport()).isEqualTo(app.myono.model.SportType.RUNNING);

        gara.correct(TODAY, EventKind.SURGERY, "Menisco", null, app.myono.model.SportType.RUNNING);
        assertThat(gara.getSport())
                .as("e cambiando il tipo la disciplina se ne va con lui")
                .isNull();
    }

    /**
     * E nella striscia la disciplina della gara si vede: sotto il cerchio quando il giorno ha una seduta, nel cerchio quando
     * non ne ha (18/12, {@link #theTestTakesTheSessionsPlace}).
     */
    @Test
    @DisplayName("la colonna della gara porta l'icona della sua disciplina, sotto la seduta del giorno")
    void theColumnShowsTheRaceDiscipline() {
        AthleteEventView gara = event(TODAY.plusDays(2), EventKind.RACE, "10k Manesseno",
                app.myono.model.SportType.RUNNING);
        WeekAtAGlance withASession = new WeekAtAGlance(List.of(new WeekAtAGlance.Day(TODAY.plusDays(2),
                List.of(new WeekAtAGlance.Sport("strength", false, false)), WeekAtAGlance.State.AHEAD)))
                .withEvents(List.of(gara));

        String html = renderStrip(withASession, gara);

        assertThat(html)
                .as("l'icona sta nella colonna, in una voce sua che porta il colore della stella")
                .contains("week-event-sport")
                .contains("10k Manesseno");
    }

    /**
     * Il segno di un test nella striscia è nel colore dell'angolo della carta del test (06/11, Davide: «icona del test nella
     * griglia settimanale deve essere dello stesso colore dell'angolo della card»): il puntino e la sagoma, gialli. Una gara
     * resta nel colore di dettaglio.
     */
    @Test
    @DisplayName("il test nella striscia: il puntino e la sagoma nel giallo della carta del test; la gara come prima")
    void aTestWearsTheColourOfItsCard() throws Exception {
        AthleteEventView test = event(TODAY.plusDays(2), EventKind.TEST, "Test dei 5 km", app.myono.model.SportType.RUNNING);
        String withTest = renderStrip(week(test), test);
        // Senza una seduta il test sta nel cerchio, giallo (06/11), e non più sotto.
        assertThat(withTest).containsPattern("class=\"week-event is-test\"")
                .containsPattern("class=\"week-disc-icon is-test\"");
        AthleteEventView race = event(TODAY.plusDays(2), EventKind.RACE, "10k", app.myono.model.SportType.RUNNING);
        assertThat(renderStrip(week(race), race)).doesNotContain("is-test");

        Cascade css = Cascade.app();
        java.util.List<Cascade.El> column = Cascade.chain("html", "body", "main.app-shell", "ul.week-strip",
                "li.week-day.week-day-event");
        java.util.List<Cascade.El> dot = new java.util.ArrayList<>(column);
        dot.addAll(Cascade.chain("span.week-disc", "span.week-event.is-test"));
        assertThat(css.winner(dot, "background", Cascade.Context.PHONE).value()).isEqualTo("var(--corner-test)");
        java.util.List<Cascade.El> sport = new java.util.ArrayList<>(column);
        sport.addAll(Cascade.chain("span.week-event-sport.is-test"));
        assertThat(css.winner(sport, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--corner-test)");
    }

    /**
     * Il giorno del test (06/11, Davide, con la settimana della Home che mostrava palestra e test insieme: <i>«nei giorni di
     * test deve vedersi solo icona del test che sostituisce quella allenamento»</i>; e <i>«icona gara falla dello stesso colore
     * del triangolo della gara»</i>): la seduta della disciplina del test è il test, nel cerchio e nel giallo della sua carta, e
     * sotto non si ripete; la gara ha il rosso del suo triangolo.
     */
    @Test
    @DisplayName("il giorno del test: nel cerchio il test in giallo, e sotto niente; la gara nel rosso del suo triangolo")
    void theTestTakesTheSessionsPlace() throws Exception {
        AthleteEventView test = event(TODAY.plusDays(2), EventKind.TEST, "Test di forza", app.myono.model.SportType.STRENGTH);
        WeekAtAGlance gymDay = new WeekAtAGlance(List.of(new WeekAtAGlance.Day(TODAY.plusDays(2),
                List.of(new WeekAtAGlance.Sport("strength", false, false)), WeekAtAGlance.State.AHEAD)))
                .withEvents(List.of(test));
        String strip = renderStrip(gymDay, test);
        assertThat(strip).containsPattern("class=\"week-disc-icon is-test\"")
                .doesNotContain("week-event-sport");

        // Senza la seduta il test prende il posto del numero del giorno (06/11, Davide: «Anche le icone dei test devono
        // sostituire i numeri dei giorni»).
        String alone = renderStrip(week(test), test);
        assertThat(alone).containsPattern("class=\"week-disc-icon is-test\"").doesNotContain("week-event-sport")
                .doesNotContainPattern("class=\"week-daynum\">\\s*" + TODAY.plusDays(2).getDayOfMonth() + "\\s*<");

        // E la gara come il test (18/12, Luca: «icona della gara deve stare al posto della data nella settimana come le altre, non
        // sotto»): in un giorno senza sedute il cerchio la disegna, nel rosso del suo triangolo, e sotto non si ripete.
        AthleteEventView race = event(TODAY.plusDays(2), EventKind.RACE, "10k", app.myono.model.SportType.RUNNING);
        assertThat(renderStrip(week(race), race)).containsPattern("class=\"week-event is-race\"")
                .containsPattern("class=\"week-disc-icon is-race\"").doesNotContain("week-event-sport")
                .doesNotContainPattern("class=\"week-daynum\">\\s*" + TODAY.plusDays(2).getDayOfMonth() + "\\s*<");

        Cascade css = Cascade.app();
        java.util.List<Cascade.El> column = Cascade.chain("html", "body", "main.app-shell", "ul.week-strip",
                "li.week-day.day-done.week-day-event");
        java.util.List<Cascade.El> circle = new java.util.ArrayList<>(column);
        circle.addAll(Cascade.chain("span.week-disc", "span.week-disc-icon.is-test"));
        assertThat(css.winner(circle, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--corner-test)");
        java.util.List<Cascade.El> raceIcon = new java.util.ArrayList<>(column);
        raceIcon.addAll(Cascade.chain("span.week-event-sport.is-race"));
        assertThat(css.winner(raceIcon, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--corner-race)");
        java.util.List<Cascade.El> raceCircle = new java.util.ArrayList<>(column);
        raceCircle.addAll(Cascade.chain("span.week-disc", "span.week-disc-icon.is-race"));
        assertThat(css.winner(raceCircle, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--corner-race)");
    }

    /** Il riquadro delle date, reso con l'elenco che gli si vuole dare. */
    private static String render(List<AthleteEventView> events) {
        return render("fragments/athlete-events", "athleteEvents",
                context -> context.setVariable("athleteEvents", events));
    }

    /** Un frammento qualunque, reso con addosso solo quello che gli serve per stare in piedi. */
    private static String render(String template, String fragment,
            java.util.function.Consumer<WebContext> model) {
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
        return ((TemplateEngine) engine).process(template, java.util.Set.of(fragment), context);
    }

    /**
     * <b>Segnare una data nuova sta in un foglio suo.</b>
     *
     * <p>Era una piega dentro al riquadro, e la ragione per cui esisteva è ancora valida: i due
     * moduli sono <b>identici</b> — giorno, tipo, disciplina, nome, nota — e uno sotto l'altro si
     * leggevano come un modulo solo lungo il doppio, senza modo di sapere a quale delle due date
     * appartenesse il secondo «come la chiami?».
     *
     * <p>Quello che è cambiato è cosa li separa: non più un filo dentro alla stessa schermata, ma
     * il foglio che si apre dal basso, con in testata il nome di quello che si sta facendo. La
     * separazione è la stessa, ed è più forte.
     */
    @Test
    @DisplayName("il modulo che segna una data nuova sta nel foglio, e il salva e' quello del check-up")
    void addingANewDateLivesInItsOwnSheet() throws IOException {
        String markup = read(FRAGMENT).replaceAll("(?s)<!--.*?-->", "");

        int foglio = markup.indexOf("<dialog class=\"checkin-dialog\" id=\"event-sheet\"");
        assertThat(foglio).as("il foglio che si apre dal basso").isGreaterThan(0);

        int modulo = markup.indexOf("th:action=\"@{/events}\"");
        assertThat(modulo).as("e il modulo sta DENTRO, se no il foglio non separa niente")
                .isGreaterThan(foglio);
        assertThat(markup.indexOf("</dialog>", foglio))
                .as("dentro davvero: prima della chiusura del foglio")
                .isGreaterThan(modulo);

        assertThat(markup.substring(foglio))
                .as("il salva e' quello del check-up, animazione compresa")
                .contains("checkin-save-row")
                .contains("checkin-submit")
                .contains("data-sheet-save")
                .as("e manda il modulo per attributo, perche' la barra sta fuori dal modulo")
                .contains("form=\"event-sheet-form\"");
        assertThat(markup)
                .as("il riquadro che apre e' un bottone, non una piega")
                .contains("data-sheet-open=\"event-sheet\"")
                .as("e la piega che c'era non e' rimasta a meta'")
                .doesNotContain("event-add");
    }

    /**
     * <b>Si apre da solo quando l'aggiunta è stata rifiutata</b> e quando ci si arriva dalla home
     * con {@code ?aggiungi} — cioè nei due casi in cui l'atleta quel modulo l'ha già chiesto. Il terzo,
     * arrivando da una gara con {@code ?evento} («Preparala»), non c'è più dal 03/10: un evento si salva
     * da solo, e il piano si crea da «Nuovo piano».
     *
     * <p>L'errore sta dentro al foglio, e un errore dentro a un foglio chiuso non lo legge nessuno.
     *
     * <p>E <b>non</b> dopo un salvataggio andato bene: lì la conferma è la riga nuova nell'elenco,
     * e riaprire un modulo vuoto direbbe che non è successo niente. Un foglio modale che si spalanca
     * da solo è aggressivo: questi tre casi sono l'eccezione, non la regola.
     */
    @Test
    @DisplayName("il foglio si apre da se' solo dove l'atleta l'ha gia' chiesto")
    void theSheetOpensItselfOnlyWhereItWasAsked() throws IOException {
        String markup = read(FRAGMENT).replaceAll("(?s)<!--.*?-->", "");
        int foglio = markup.indexOf("<dialog class=\"checkin-dialog\" id=\"event-sheet\"");
        String apre = markup.substring(foglio, markup.indexOf(">", markup.indexOf("th:attr", foglio)));

        assertThat(apre)
                .contains("data-sheet-autoopen")
                .contains("eventError != null")
                .as("e arrivando dalla home con ?aggiungi, dove il comando e' gia' stato premuto")
                .contains("eventAdding != null")
                .as("e non piu' arrivando da una gara con ?evento: «Preparala» non c'e' piu'")
                .doesNotContain("fromEvent")
                .as("non dopo un salvataggio riuscito, dove la conferma e' la riga nuova")
                .doesNotContain("eventSaved")
                .as("e aperto gia' dal server, per chi non ha lo script")
                .contains("open=");

        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"),
                StandardCharsets.UTF_8);
        assertThat(js)
                .as("L'open del server e' il pannello per chi non ha lo script: nel flusso della"
                        + " pagina, sotto il comando (checkin.css, scripting: none). Con lo script"
                        + " (scripting: enabled) un foglio aperto e non modale non si disegna, e lo"
                        + " script lo riapre modale - con lo sfondo e la trappola del fuoco")
                .contains("querySelector('[data-sheet-autoopen]')")
                .contains("marcato.removeAttribute('open')")
                .contains("marcato.showModal()");
        String css = Files.readString(Path.of("src/main/resources/static/css/checkin.css"),
                StandardCharsets.UTF_8);
        assertThat(css)
                .contains("@media (scripting: none)")
                .contains("@media (scripting: enabled)")
                .contains(".checkin-dialog[open]:not(:modal)");
    }
}
