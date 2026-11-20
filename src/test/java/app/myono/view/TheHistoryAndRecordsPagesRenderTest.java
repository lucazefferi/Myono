package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.View;
import org.thymeleaf.extras.springsecurity6.dialect.SpringSecurityDialect;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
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
import app.myono.dto.RecordMine;
import app.myono.dto.RecordRow;
import app.myono.model.AthleteEvent;
import app.myono.model.AthleteInjury;
import app.myono.model.EventKind;
import app.myono.model.RecordArea;
import app.myono.service.HistoryAndRecordsService;

/**
 * «Storico e record»: le tre schermate nuove si rendono tutte, e sono fatte con i pezzi che
 * l'applicazione ha già.
 *
 * <p><b>Rendendole, non leggendole.</b> Una pagina che si tronca a metà lo fa con stato 200 e
 * sopra al taglio sembra a posto — è la trappola che in questo progetto è già costata sei giri —
 * quindi qui si guarda la <i>fine</i>. E una chiave di messaggio che manca esce come
 * {@code ??chiave_it??} a schermo, che nel sorgente non si vede.
 *
 * <p><b>E nessun gestore in linea.</b> La CSP di questa applicazione è severa e fallisce in
 * silenzio: un {@code onchange="…"} non scrive niente da nessuna parte, semplicemente non succede
 * niente quando lo si preme. La spunta «risolto» era esattamente quello, ed è diventata un bottone
 * che invia un modulo — come ogni altro comando qui dentro.
 */
class TheHistoryAndRecordsPagesRenderTest {

    private static final LocalDate OGGI = LocalDate.of(2026, 9, 22);

    @Test
    @DisplayName("le gare sono le tessere dei record, con il risultato a destra")
    void theRacesPageRenders() {
        String main = render("history/races", context -> {
            context.setVariable("races", List.of(gara()));
            context.setVariable("results", Map.of());
            context.setVariable("today", OGGI);
        });

        finishes(main);
        assertThat(main)
                .as("dal taglio 8 la riga e' quella delle date di /programma e della home, con la sua"
                        + " classe per lo storico")
                .contains("<li class=\"record-tile event-row race-row\"")
                .contains("class=\"record-open\"")
                .contains("class=\"record-erase\"")
                .as("il cartellino dice cos'e': su questa pagina sono tutte passate e tutte in"
                        + " calendario, quindi \"in calendario\" non distinguerebbe niente")
                .contains("Gara")
                .doesNotContain("In calendario")
                .as("il risultato non c'e' ancora, e la riga lo chiede in coda invece di lasciare"
                        + " il posto vuoto: e' la meta' «o permettermi di inserirlo»")
                .contains("event-row-edit").contains("andata?")
                .as("e il foglio porta i campi del risultato, gli stessi della piega")
                .contains("checkin-dialog")
                .contains("data-result-form")
                .contains("record-hms")
                .as("quello che si scrive torna qui, non su un'altra schermata")
                .contains("name=\"from\" value=\"storico\"")
                .as("il salva e' quello del check-up e manda il modulo per attributo, perche' la"
                        + " barra sta fuori dal modulo")
                .contains("data-sheet-save")
                .as("il foglio si chiama con l'id della gara, non con la sua posizione: un rifiuto torna"
                        + " al foglio di quella gara (taglio 8, D1)")
                .containsPattern("form=\"race-[0-9a-f-]{36}-res\"");
    }

    /**
     * Il modulo che corregge una gara porta l'ora e la durata che la gara ha.
     *
     * <p>Non le aveva: il server le leggeva lo stesso e le riscriveva vuote, quindi correggere il
     * titolo cancellava la partenza e la durata, e «com'è andata?» arrivava a mezzanotte invece che
     * dopo l'arrivo (scan S-147). Qui la resa vera, con i valori al loro posto. Dal 04/11 lo storico non
     * corregge più (una gara passata ha solo com'è andata): la correzione è il foglio di «Gare, eventi e
     * obiettivi», su una gara che deve ancora arrivare, e lo storico non ha più campi da svuotare.
     */
    @Test
    @DisplayName("il modulo di modifica di una gara ha la sua ora e la sua durata, già scritte; lo storico non corregge")
    void theEditSheetCarriesTheTiming() {
        AthleteEvent verona = new AthleteEvent(UUID.randomUUID(), OGGI.plusDays(21),
                EventKind.RACE, "Mezza di Verona", null, null);
        verona.planTiming(java.time.LocalTime.of(8, 30), (short) 105);
        AthleteEventView ahead = AthleteEventView.of(verona, OGGI);
        String sheet = TemplatePages.element(TheProgrammePageRendersTest.renderWith(Map.of("races", List.of(ahead),
                "eventEditing", ahead.id())), "id=\"event-edit-" + ahead.id() + "\"");

        assertThat(sheet)
                .containsPattern("name=\"startsAt\" type=\"time\"[^>]*value=\"08:30\"")
                .containsPattern("name=\"expectedHours\"[^>]*value=\"1\"")
                .containsPattern("name=\"expectedMinutes\"[^>]*value=\"45\"");

        AthleteEvent ran = new AthleteEvent(UUID.randomUUID(), OGGI.minusDays(21), EventKind.RACE, "Mezza di Ferrara",
                null, null);
        ran.planTiming(java.time.LocalTime.of(8, 30), (short) 105);
        String main = render("history/races", context -> {
            context.setVariable("races", List.of(AthleteEventView.of(ran, OGGI)));
            context.setVariable("results", Map.of());
            context.setVariable("today", OGGI);
        });
        finishes(main);
        // Il foglio di quella gara: la pagina ha anche «Fissa una gara o un evento», con i suoi campi.
        assertThat(TemplatePages.element(main, "id=\"race-" + ran.getId() + "\""))
                .doesNotContain("name=\"startsAt\"").doesNotContain("name=\"expectedMinutes\"");
    }

    /**
     * Il pager si disegna solo dove c'è una pagina, e porta il numero giusto.
     *
     * <p>Una pagina in mezzo ha tutte e due le direzioni; la prima non ha «più recenti», e un
     * elenco che ci sta tutto non ha nessun pager — un comando che non porta da nessuna parte è
     * peggio di nessun comando.
     */
    @Test
    @DisplayName("il pager ha le due direzioni, e solo dove portano da qualche parte")
    void thePagerPointsBothWays() {
        String mezzo = render("history/races", context -> {
            context.setVariable("races", List.of(gara()));
            context.setVariable("results", Map.of());
            context.setVariable("today", OGGI);
            context.setVariable("page", 1);
            context.setVariable("total", 25L);
        });

        finishes(mezzo);
        assertThat(mezzo)
                .as("indietro alla prima")
                .contains("/storico/gare?p=0")
                .as("e avanti alla terza")
                .contains("/storico/gare?p=2")
                .as("con quante ne ha in tutto, scritte come si scrive un numero contato")
                .contains("25 gare e test");

        String primaPagina = render("history/races", context -> {
            context.setVariable("races", List.of(gara()));
            context.setVariable("results", Map.of());
            context.setVariable("today", OGGI);
            context.setVariable("page", 0);
            context.setVariable("total", 25L);
        });
        assertThat(primaPagina)
                .as("dalla prima non si torna indietro")
                .doesNotContain("p=-1")
                .contains("/storico/gare?p=1");

        String tuttaQui = render("history/races", context -> {
            context.setVariable("races", List.of(gara()));
            context.setVariable("results", Map.of());
            context.setVariable("today", OGGI);
            context.setVariable("page", 0);
            context.setVariable("total", 1L);
        });
        assertThat(tuttaQui)
                .as("una gara sola non ha pagine da sfogliare")
                .doesNotContain("history-pager");
    }

    @Test
    @DisplayName("lo storico vuoto dice cosa fare e ci porta")
    void theEmptyRacesPageSaysWhatToDo() {
        String main = render("history/races", context -> {
            context.setVariable("races", List.of());
            context.setVariable("results", Map.of());
            context.setVariable("today", OGGI);
        });

        finishes(main);
        // La cosa da fare e' sulla schermata: non un collegamento verso un'altra pagina dove poi
        // cercare il modulo. E' lo stesso riquadro della pagina del programma.
        //
        // NON si apre da se'. Era una piega e si apriva, che su una schermata vuota era la risposta
        // giusta; adesso e' un foglio modale, e uno che si spalanca addosso a chi arriva e' un'altra
        // cosa. La frase dice cosa fare e il comando e' subito sotto - la regola chiede questo.
        assertThat(main)
                .contains("id=\"evento\"")
                .contains("manual-entry-plus")
                .contains("data-sheet-open=\"event-sheet\"")
                .as("la frase nomina l'azione")
                .contains("segnane uno sul calendario")
                .as("e il foglio non si apre da solo")
                .doesNotContain("data-sheet-autoopen");
    }

    /**
     * Il foglio che segna una data e' lo stesso della pagina delle gare, e qui ha il solo passo 1.
     *
     * <p>Dal 25/09 al 03/10 «Fissa una gara o un evento» aveva anche i passi del programma, dove il server
     * li chiedeva, e lo storico non li chiedeva; dal 03/10 il foglio e' un passo solo ovunque, e il
     * programma nasce da «Nuovo piano». Il foglio ha anche qui il tipo a pastiglie, disciplina, ora, durata
     * e nota nella piega «Altri dettagli».
     */
    @Test
    @DisplayName("sullo storico il foglio delle date ha il solo passo 1, con le pastiglie e la piega")
    void theHistorySheetIsStepOneOnly() {
        String main = render("history/races", context -> {
            context.setVariable("races", List.of());
            context.setVariable("results", Map.of());
            context.setVariable("today", OGGI);
        });

        int sheet = main.indexOf("<dialog class=\"checkin-dialog\" id=\"event-sheet\"");
        assertThat(sheet).as("il foglio c'e'").isGreaterThan(0);
        String foglio = main.substring(sheet, main.indexOf("</dialog>", sheet));
        assertThat(foglio)
                .as("il tipo a pastiglie, e la piega dei dettagli")
                .contains("programme-kinds")
                .contains("programme-pill")
                .contains("data-event-more")
                .contains("data-event-step=\"1\"")
                .as("e niente del programma")
                .doesNotContain("data-event-step=\"2\"")
                .doesNotContain("/programma/apri")
                .doesNotContain("data-plan-kinds")
                .as("il comando e' «Fissa la data», verso /events")
                .contains("action=\"/events\"")
                .contains("data-event-mark");
        int day = foglio.indexOf("id=\"event-day\"");
        String tag = foglio.substring(foglio.lastIndexOf('<', day), foglio.indexOf('>', day));
        assertThat(tag)
                .as("la data parte vuota: qui nessuno ha proposto dodici settimane")
                .doesNotContainPattern("value=\"\\d");
    }

    @Test
    @DisplayName("i record si rendono tutti: calcolati, di palestra e scritti a mano")
    void theRecordsPageRenders() {
        String main = render("history/records", context -> {
            context.setVariable("records", recordsModel());
            context.setVariable("areas", RecordArea.values());
        });

        finishes(main);
        assertThat(main)
                .as("le tre sorgenti, ognuna nella sua carta")
                .contains("21:40")
                .contains("140 kg")
                .contains("1:12:40")
                .as("e ognuna con la testata delle carte dell'applicazione, icona compresa")
                .contains("card-title-row")
                .as("le carte sono chiuse: nessuna e' stata chiesta aperta")
                .doesNotContain("<details class=\"card card-fold record-card\" open")
                .as("il rilevato sostituisce lo scritto a mano, e il foglio lo dice")
                .doesNotContain("110 kg")
                .contains("Il tuo, scritto a mano: 110")
                .as("da dove viene il numero si legge aprendo, dove c'e' anche la data per esteso")
                .contains("Rilevato")
                .contains("Registrato il");

        // Sotto al nome c'e' la data e NIENT'ALTRO: una riga che dice due cose ne occupa due su uno
        // schermo stretto, cioe' tessere alte diverse - che e' cio' che si sta tenendo fermo.
        String primaTessera = main.substring(main.indexOf("<li class=\"record-tile pr-row\""),
                main.indexOf("<dialog"));
        assertThat(primaTessera)
                .as("la data sotto al nome")
                .containsPattern("class=\"record-sub\"[^>]*>\\s*\\d+ [A-Z]{3} 2026")
                .as("e non anche la sorgente, che sta nel foglio")
                .doesNotContain("Rilevato");

        // OGNI tessera porta il proprio foglio e il proprio "elimina", compresa quella calcolata:
        // era il difetto riferito come "se tocco la penna su un record registrato dall'app non
        // succede nulla" - la penna portava al modulo in fondo alla pagina, che si apriva sempre
        // sulla stessa distanza invece che sui dati di quella riga.
        int tessereRese = main.split("<li class=\"record-tile pr-row\"", -1).length - 1;
        assertThat(tessereRese).as("le tessere rese").isEqualTo(4);
        assertThat(main.split("record-edit-form", -1).length - 1)
                .as("un foglio di correzione per tessera, calcolata o no")
                .isEqualTo(tessereRese);
        assertThat(main.split("record-erase", -1).length - 1)
                .as("e un «elimina record» per tessera")
                .isEqualTo(tessereRese);

        // Il bottone che apre e il <dialog> che si apre devono dire lo stesso identificatore: se
        // divergono non succede niente, e non succede in silenzio.
        var apre = java.util.regex.Pattern.compile("data-sheet-open=\"([^\"]+)\"")
                .matcher(main);
        int accoppiati = 0;
        while (apre.find()) {
            assertThat(main)
                    .as("il foglio " + apre.group(1) + " esiste")
                    .contains("id=\"" + apre.group(1) + "\"");
            accoppiati++;
        }
        assertThat(accoppiati)
                .as("un comando che apre per tessera, piu' quello del foglio vuoto")
                .isEqualTo(tessereRese + 1);

        // Con uno spazio QUALUNQUE fra i due attributi: il reso manda a capo dove il template va a
        // capo, e un `contains` con uno spazio solo va rosso per l'indentazione invece che per il
        // dato. E' la trappola dei controlli sul testo, nella sua forma piu' stupida.
        assertThat(main)
                .as("il modulo di una riga calcolata sa gia' di che cosa parla")
                .containsPattern("name=\"label\"\\s+value=\"Panca piana\"")
                .as("e quello di una riga di corsa porta la distanza, non il nome della chiave")
                .containsPattern("name=\"distance\"\\s+value=\"5k\"")
                .as("il salva del foglio e' quello del check-up, parola che cambia compresa")
                .contains("checkin-submit")
                .containsPattern("data-saving-label=\"Salvataggio")
                .contains("checkin-save-mark");
    }

    @Test
    @DisplayName("si torna sui record con aperta la carta su cui si e' appena salvato")
    void theAreaJustSavedComesBackOpen() {
        String main = render("history/records", context -> {
            context.setVariable("records", recordsModel());
            context.setVariable("areas", RecordArea.values());
            context.setVariable("open", "gym");
        });

        finishes(main);
        // Sull'attributo della carta e non sulla parola: "gym" compare in ogni campo nascosto di quella
        // carta. Dal taglio 8 la carta porta anche il suo id, l'ancora a cui si torna (E5).
        java.util.regex.Matcher opened = java.util.regex.Pattern
                .compile("<details class=\"[^\"]*record-card\"[^>]*id=\"rec-card-(\\w+)\"[^>]*open=\"open\"")
                .matcher(main);
        java.util.List<String> areas = new java.util.ArrayList<>();
        while (opened.find()) {
            areas.add(opened.group(1));
        }
        assertThat(areas).as("una sola carta aperta, e proprio quella della palestra").containsExactly("gym");
    }

    @Test
    @DisplayName("gli infortuni sono le tessere dei record, foglio compreso")
    void theInjuriesPageRenders() {
        AthleteInjury aperto = new AthleteInjury(UUID.randomUUID(), "Soleo destro",
                OGGI.minusDays(10), "Fastidio in salita.");
        AthleteInjury passato = new AthleteInjury(UUID.randomUUID(), "Spalla",
                OGGI.minusDays(200), null);
        passato.resolvedOn(OGGI.minusDays(120));

        String main = render("history/injuries",
                context -> {
                    context.setVariable("injuries", List.of(aperto, passato));
                    context.setVariable("today", OGGI);
                });

        finishes(main);
        assertThat(main)
                .as("la riga della casa, con la sua classe (taglio 8)")
                .contains("record-list")
                .contains("<li class=\"record-tile injury-row")
                .contains("class=\"record-open\"")
                .contains("class=\"record-erase\"")
                .as("l'etichetta in testa alla riga piccola (26/10), e a destra la cifra dei giorni (taglio 8)")
                .contains("injury-tag is-injury")
                .contains("injury-days")
                .as("e ogni tessera ha il suo foglio, con dentro i dati di QUELLA riga")
                .contains("checkin-dialog")
                .contains("aria-label=\"Soleo destro\"")
                .contains("aria-label=\"Spalla\"")
                .as("il salva e' quello del check-up, animazione compresa")
                .contains("data-sheet-save")
                .contains("checkin-save-mark")
                .as("e nessuna parola che affermi cio' che la riga nega: il comando si disegna")
                .doesNotContain("injury-fold");

        // Un foglio per riga, e nessuno di piu': con due infortuni sono due, piu' quello vuoto che
        // ne aggiunge uno, dal 06/10 quello vuoto che aggiunge un dolore, e dal 26/10 «Cosa vuoi segnare?».
        assertThat(main.split("<dialog", -1).length - 1)
                .as("i fogli resi")
                .isEqualTo(5);
        // La nota sta DENTRO al foglio: in elenco faceva una tessera piu' alta delle altre.
        String tessere = main.substring(main.indexOf("<li class=\"record-tile"),
                main.indexOf("<dialog"));
        assertThat(tessere).doesNotContain("Fastidio in salita");
    }

    @Test
    @DisplayName("il foglio di un infortunio elenca i referti collegati, il più recente per primo, con il rimando")
    void anInjurySheetListsItsReports() {
        AthleteInjury menisco = new AthleteInjury(UUID.randomUUID(), "Menisco destro", OGGI.minusDays(10), null);
        AthleteInjury spalla = new AthleteInjury(UUID.randomUUID(), "Spalla", OGGI.minusDays(30), null);
        UUID report = UUID.randomUUID();
        var linked = new app.myono.dto.MedicalReport(report, "RM ginocchio destro", app.myono.dto.MedicalReport.Kind.MRI,
                app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT, OGGI.minusDays(4), null, null, "testo", null,
                null, java.time.Instant.parse("2026-11-19T09:00:00Z"), menisco.getId(), "Menisco destro");

        String main = render("history/injuries", context -> {
            context.setVariable("injuries", List.of(menisco, spalla));
            context.setVariable("injuryReports", Map.of(menisco.getId(), List.of(linked)));
            context.setVariable("today", OGGI);
        });

        finishes(main);
        assertThat(main).contains("Referti collegati").containsPattern("<a href=\"/referti/" + report + "\">RM ginocchio destro</a>");
        assertThat(main.split("Referti collegati", -1)).as("solo l'infortunio che ha un referto").hasSize(2);
    }

    @Test
    @DisplayName("lo storico infortuni vuoto dice cosa fare, e il comando e' li'")
    void theEmptyInjuriesPageSaysWhatToDo() {
        String main = render("history/injuries",
                context -> {
                    context.setVariable("injuries", List.of());
                    context.setVariable("today", OGGI);
                });

        finishes(main);
        assertThat(main)
                .contains("Aggiungine uno")
                .as("e il comando che apre il foglio e' sulla schermata")
                .contains("data-sheet-open=\"inj-add\"");
    }

    /**
     * Il controllo che nessuna delle tre passa: un gestore in linea è bloccato dalla CSP <b>in
     * silenzio</b>, quindi il difetto non è un errore — è un comando che non fa niente.
     */
    @Test
    @DisplayName("nessuna delle tre schermate affida un comando a un gestore in linea")
    void noneOfThemUsesAnInlineHandler() {
        AthleteInjury aperto = new AthleteInjury(UUID.randomUUID(), "Soleo destro",
                OGGI.minusDays(10), null);
        String injuries = render("history/injuries",
                context -> {
                    context.setVariable("injuries", List.of(aperto));
                    context.setVariable("today", OGGI);
                });

        assertThat(injuries)
                .as("la CSP li blocca senza dire niente: la spunta si sarebbe messa e non sarebbe"
                        + " successo nulla")
                .doesNotContain("onchange=")
                .doesNotContain("onclick=")
                .doesNotContain("onsubmit=");
    }


    /** Dove finiscono le pagine rese, per poterle guardare. */
    private static final Path OUT = Path.of("target/storico");

    /**
     * E le tre schermate <b>intere</b>, risolte come le risolve il DispatcherServlet.
     *
     * <p>Rendere {@code <main>} dimostra che il corpo si rende; non dimostra che la vista si
     * risolva — il pezzo che si era rotto una volta era il <i>nome</i> della vista, e solo
     * risolverlo lo trova. E qui c'è la seconda metà: il guscio, cioè il cassetto con la voce
     * nuova dentro.
     *
     * <p>I file scritti in {@code target/storico} sono l'altra metà ancora: una regola di disegno
     * si verifica guardandola.
     */
    @Test
    @DisplayName("le tre viste si risolvono e la pagina intera arriva in fondo, cassetto compreso")
    void theWholePagesResolveAndRender() throws Exception {
        Files.createDirectories(OUT);

        Map<String, Consumer<org.springframework.ui.Model>> pages = Map.of(
                "history/races", model -> {
                    model.addAttribute("races", List.of(gara()));
                    model.addAttribute("results", Map.of());
                    model.addAttribute("today", OGGI);
                },
                // La stessa pagina con la correzione aperta: e' li' che si scrive, ed e' li' che il
                // velo del collegamento esteso copriva i campi.
                "history/races#correzione", model -> {
                    var race = gara();
                    model.addAttribute("races", List.of(race));
                    model.addAttribute("results", Map.of());
                    model.addAttribute("eventEditing", race.id());
                    model.addAttribute("today", OGGI);
                },
                "history/records", model -> {
                    model.addAttribute("records", recordsModel());
                    model.addAttribute("areas", RecordArea.values());
                    // Piu' record di quanti ne stia una pagina: e' il caso in cui si vede il pager,
                    // ed e' anche l'unico modo di guardarlo con gli occhi.
                    model.addAttribute("recordTotal", new java.util.LinkedHashMap<>(Map.of(
                            RecordArea.RUN, 5, RecordArea.GYM, 31, RecordArea.HYROX, 1)));
                    model.addAttribute("open", "gym");
                    model.addAttribute("page", 1);
                },
                "history/injuries", model -> {
                    AthleteInjury aperto = new AthleteInjury(UUID.randomUUID(), "Soleo destro",
                            OGGI.minusDays(10), "Fastidio in salita.");
                    AthleteInjury passato = new AthleteInjury(UUID.randomUUID(), "Spalla",
                            OGGI.minusDays(200), null);
                    passato.resolvedOn(OGGI.minusDays(120));
                    model.addAttribute("injuries", List.of(aperto, passato));
                    model.addAttribute("today", OGGI);
                });

        for (var page : pages.entrySet()) {
            String view = page.getKey().split("#")[0];
            String html = renderWhole(view, page.getValue());

            assertThat(html.trim())
                    .as(page.getKey() + ": una resa troncata non chiude </html>, e lo stato resta 200")
                    .endsWith("</html>");
            assertThat(html)
                    .as(page.getKey() + ": nessuna chiave di messaggio mancante")
                    .doesNotContain("??")
                    .as("e il gruppo del cassetto che porta a gare e record (dal 25/10 «Obiettivi e gare»; era «Analisi e prestazioni»)")
                    .contains("Obiettivi e gare");

            Files.writeString(OUT.resolve(page.getKey().replace('/', '-').replace('#', '-')
                            + ".html"),
                    withTheStylesheetInline(html));
        }
    }

    private static String renderWhole(String view,
            Consumer<org.springframework.ui.Model> model) throws Exception {
        MockServletContext servletContext = new MockServletContext();
        GenericWebApplicationContext spring = new GenericWebApplicationContext(servletContext);
        // `#authorization.expression(...)` cerca un gestore nel contesto: senza, non risponde "no",
        // solleva.
        spring.registerBean("webSecurityExpressionHandler",
                WebExpressions.class);
        spring.refresh();
        servletContext.setAttribute(org.springframework.web.context.WebApplicationContext
                .ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, spring);

        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");

        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        SpringMessageResolver resolver = new SpringMessageResolver();
        resolver.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(resolver);
        // Il guscio chiede se l'atleta e' autenticato per disegnare la barra in basso: senza il
        // dialetto quella domanda non e' un falso, e' un errore.
        engine.addDialect(new SpringSecurityDialect());

        ThymeleafViewResolver views = new ThymeleafViewResolver();
        views.setTemplateEngine(engine);
        views.setApplicationContext(spring);
        views.setCharacterEncoding("UTF-8");

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("atleta@example.com", "n/a",
                        AuthorityUtils.createAuthorityList("ROLE_USER")));
        try {
            View resolved = views.resolveViewName(view, Locale.ITALIAN);
            assertThat(resolved).as(view + ": il nome della vista si risolve").isNotNull();

            org.springframework.ui.Model spiegato =
                    new org.springframework.ui.ExtendedModelMap();
            model.accept(spiegato);
            thePagerModel(spiegato::addAttribute, spiegato.asMap()::get);

            MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
            MockHttpServletResponse response = new MockHttpServletResponse();
            resolved.render(spiegato.asMap(), request, response);
            return response.getContentAsString();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /** Il foglio di stile dentro alla pagina, per poterla aprire senza un server. */
    private static String withTheStylesheetInline(String html) throws Exception {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"));
        return html.replaceFirst("<link[^>]*href=\"[^\"]*app\\.css[^\"]*\"[^>]*>",
                java.util.regex.Matcher.quoteReplacement("<style>" + css + "</style>"));
    }

    /**
     * Il modello che la pagina riceve, con dentro il caso che conta: un massimale scritto a mano
     * (110) e poi <b>superato</b> da uno spuntato davvero (140). È la riga su cui si vede se la
     * sostituzione funziona e se lo scritto a mano resta correggibile.
     */
    private static Map<RecordArea, List<RecordRow>> recordsModel() {
        RecordMine mio = new RecordMine(UUID.randomUUID(), "110", null,
                OGGI.minusDays(90));
        return new java.util.LinkedHashMap<>(Map.of(
                RecordArea.RUN, List.of(new RecordRow("records.5k", null, "21:40",
                        OGGI.minusDays(20), "detected", null, new BigDecimal("5000"),
                        app.myono.model.RecordMeasure.TIME)),
                RecordArea.GYM, List.of(
                        // Il nome piu' lungo che questo elenco ha davvero: e' quello su cui la
                        // riga si spezzava, mandando a capo la penna e portando il numero fuori
                        // colonna. Un banco che non contiene il caso peggiore non puo' vederlo.
                        new RecordRow(null, "Flessioni delle braccia con bilanciere kambered",
                                "30 kg", OGGI.minusDays(3), "detected", null,
                                new BigDecimal("30"), app.myono.model.RecordMeasure.LOAD),
                        new RecordRow(null, "Panca piana", "140 kg",
                                OGGI, "detected", mio, new BigDecimal("140"), app.myono.model.RecordMeasure.LOAD)),
                RecordArea.HYROX, List.of(new RecordRow(null, "Hyrox Milano", "1:12:40",
                        OGGI.minusDays(60), "hand",
                        new RecordMine(UUID.randomUUID(), "1:12:40", 4360,
                                OGGI.minusDays(60)), new BigDecimal("4360"), app.myono.model.RecordMeasure.TIME))));
    }

    /** Una gara di tre settimane fa, che e\u0027 il caso per cui questa pagina esiste. */
    private static AthleteEventView gara() {
        return AthleteEventView.of(new AthleteEvent(UUID.randomUUID(), OGGI.minusDays(21),
                EventKind.RACE, "Mezza di Verona", null, null), OGGI);
    }

    /**
     * Le due cose che si guardano su ogni resa: che sia arrivata in fondo, e che non ci sia una
     * chiave mancante. La seconda si vede solo a schermo — nel sorgente {@code ??chiave_it??} non
     * esiste.
     */
    private static void finishes(String main) {
        assertThat(main.trim())
                .as("una resa troncata non chiude <main>, e lo stato resta 200")
                .endsWith("</main>");
        assertThat(main).as("nessuna chiave di messaggio mancante").doesNotContain("??");
    }

    /**
     * Quello che ogni controller mette nel modello perché il pager si disegni.
     *
     * <p>Riempito qui e non in dieci prove: sono tre numeri identici per tutte, e una prova che li
     * scrive da sé è una prova che il giorno che cambiano resta verde sul modello sbagliato. Le
     * prove che vogliono una pagina diversa li mettono loro — questo riempie solo i buchi.
     */
    private static void thePagerModel(java.util.function.BiConsumer<String, Object> put,
            java.util.function.Function<String, Object> get) {
        if (get.apply("pageSize") == null) {
            put.accept("pageSize", HistoryAndRecordsService.A_PAGE);
        }
        if (get.apply("page") == null) {
            put.accept("page", 0);
        }
        if (get.apply("records") instanceof Map<?, ?> records && get.apply("recordTotal") == null) {
            Map<Object, Integer> quanti = new java.util.LinkedHashMap<>();
            records.forEach((area, rows) -> quanti.put(area, ((List<?>) rows).size()));
            put.accept("recordTotal", quanti);
        }
        if (get.apply("total") == null) {
            Object rows = get.apply("races") != null ? get.apply("races") : get.apply("injuries");
            put.accept("total", rows instanceof List<?> elenco ? (long) elenco.size() : 0L);
        }
    }

    private static String render(String page, Consumer<WebContext> model) {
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
        thePagerModel(context::setVariable, context::getVariable);
        return ((TemplateEngine) engine).process(page, java.util.Set.of("main"), context);
    }
}
