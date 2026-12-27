package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;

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

import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.dto.PlannedSessionView;
import app.myono.model.SkipReason;

/**
 * Il box che chiede perché una seduta non è stata fatta.
 *
 * <p><b>Chiesto così:</b> <i>"quando si rileva la non esecuzione di un'attività pianificata, il
 * giorno dopo deve apparire un box che chiede perché hai saltato quell'allenamento"</i>, con cinque
 * voci e una domanda diversa dietro ognuna.
 *
 * <p><b>E il motivo per cui serve</b> sta nella frase accanto: <i>"un allenamento saltato va
 * considerato per ciò che è, saltato, ma non necessariamente deve essere recuperato — sennò, se
 * salto tutti gli allenamenti, domenica mi direbbe di fare tre sedute di palestra, sei km di
 * camminata e venti di corsa per chiudere la settimana?"</i> Senza il motivo, l'unica cosa che si
 * può fare di un buco è sottrarlo dal bersaglio.
 */
class WhyDidYouSkipItTest {

    private static final Path FRAGMENT =
            Path.of("src/main/resources/templates/fragments/skip-box.html");
    private static final Path DASHBOARD =
            Path.of("src/main/resources/templates/dashboard/index.html");
    private static final Path SERVICE =
            Path.of("src/main/java/app/myono/service/PlannedSessionService.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** Le cinque voci ci sono tutte, e ognuna arriva al server come la sua categoria. */
    @Test
    @DisplayName("ci sono cinque risposte, una per motivo")
    void allFiveReasonsAreOffered() throws IOException {
        String fragment = read(FRAGMENT);

        // La copia c'e' per tutte e cinque, in tutte e due le lingue. Cercarla nel template
        // funzionerebbe solo per le due scritte a mano: le altre tre costruiscono la chiave
        // dall'enum, ed e' proprio la cosa che le rende aggiungibili senza toccare il template.
        for (String bundle : new String[] {"/messages.properties", "/messages_it.properties"}) {
            java.util.Properties copy = new java.util.Properties();
            try (var in = WhyDidYouSkipItTest.class.getResourceAsStream(bundle)) {
                copy.load(new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
            }
            for (SkipReason why : SkipReason.values()) {
                assertThat(copy.getProperty("skipbox.why." + why.messageSuffix()))
                        .as("%s: il testo della voce %s", bundle, why)
                        .isNotNull().isNotBlank();
                if (why.asksWhy()) {
                    assertThat(copy.getProperty("skipbox.ask." + why.messageSuffix()))
                            .as("%s: e la domanda che segue %s", bundle, why)
                            .isNotNull().isNotBlank();
                }
            }
        }
        assertThat(fragment)
                .as("le due voci senza <details> passano la categoria in un campo nascosto")
                .contains("name=\"why\" value=\"UNEXPECTED\"")
                .contains("name=\"why\" value=\"MOVED\"");
        assertThat(fragment)
                .as("e le tre che chiedono di scrivere la passano dall'enum, così aggiungerne una"
                        + " quarta non richiede di toccare il template")
                .contains("th:each=\"why : ${T(app.myono.model.SkipReason).values()}\"")
                .contains("th:if=\"${why.asksWhy()}\"");
    }

    /**
     * Spostare non è saltare, ed è l'unico ramo che lascia la seduta aperta.
     *
     * <p>Contarla come mancata direbbe che è andata perduta una seduta che l'atleta ha semplicemente
     * rimandato — il contrario di quello che ha appena dichiarato scegliendo quella voce.
     */
    @Test
    @DisplayName("\"la faccio un altro giorno\" sposta la seduta invece di chiuderla")
    void movingIsNotSkipping() throws IOException {
        String service = read(SERVICE);

        int moved = service.indexOf("if (why == SkipReason.MOVED) {");
        assertThat(moved).as("il ramo esiste").isGreaterThan(-1);

        String branch = service.substring(moved, service.indexOf("session.skip(why, note);", moved));
        assertThat(branch)
                .as("sposta, dalla stessa strada dello «Sposta» (giro 4: una seduta fatta non si sposta)")
                // Dal 30/10 la strada comune ha un nome solo, e «l'ho spostata» la prende come l'agenda: a mano (V185); dal 04/11
                // anche su una seduta definitiva (il secondo true, 2026-11-04 (19)).
                .contains("move(userId, sessionId, moveTo, true, true)");
        assertThat(branch)
                .as("e non chiude: una seduta rimandata non è una seduta saltata")
                .doesNotContain("session.skip(");

        // E il vincolo in migrazione dice la stessa cosa, così il database non può contenere una
        // riga che si contraddice: "saltata perché spostata" non è un motivo di salto.
        assertThat(read(Path.of(
                "src/main/resources/db/migration/V76__why_the_session_was_skipped.sql")))
                .contains("CHECK (skip_reason IS NULL")
                .doesNotContain("'MOVED'");
    }

    /**
     * Quello che l'atleta scrive sta sulla seduta, non in una nota (03/10).
     *
     * <p>Fino al 03/10 diventava una nota della memoria con dentro la disciplina e il giorno: la copia
     * di questa riga, che invecchiava fra le note e si faceva «ricontrollare» a 56 giorni su una seduta
     * passata da due mesi. Ora e' {@code skip_note} (V129), e il coach la legge nella riga della
     * settimana accanto a SKIPPED.
     */
    @Test
    @DisplayName("il testo libero sta sulla seduta saltata, e il coach lo legge nella riga della settimana")
    void theFreeTextStaysOnTheSession() throws IOException {
        String service = read(SERVICE);
        int explain = service.indexOf("public boolean explainSkip(");
        String method = service.substring(explain, service.indexOf("public String reopen(", explain));

        assertThat(method)
                .contains("session.skip(why, note);")
                .doesNotContain("rememberAfterCommit")
                .doesNotContain("MemorySource.SELF_REPORT");
        assertThat(Files.readString(Path.of(
                "src/main/resources/db/migration/V129__a_habit_has_a_key.sql")))
                .contains("ALTER TABLE planned_sessions ADD COLUMN skip_note varchar(500);");
        assertThat(read(Path.of("src/main/java/app/myono/service/CoachPrompt.java")))
                .as("e il coach la legge accanto alla seduta saltata")
                .contains("day.skipNotes()")
                .as("su una riga sola: un a capo nelle parole chiuderebbe la riga del server (03/10)")
                .contains("TextLimits.oneLine(why)");
    }

    /**
     * La scheda compare solo quando c'è qualcosa da chiedere, e la condizione sta nel posto giusto.
     *
     * <p>{@code th:replace} ha precedenza 100 e {@code th:if} 300: sulla stessa etichetta
     * l'inclusione avviene comunque e la condizione non decide niente. È la trappola che in questo
     * progetto ha morso cinque volte.
     */
    @Test
    @DisplayName("la condizione sta dentro il frammento, non sul tag che lo include")
    void theConditionIsWhereItCanDecide() throws IOException {
        assertThat(read(FRAGMENT))
                .as("su un th:block dentro il frammento, dove nessun th:replace le passa davanti")
                .contains("<th:block th:fragment=\"skipBox\" th:if=\"${skipAsk != null}\">");
        assertThat(read(Path.of("src/main/resources/templates/fragments/home-notices.html")))
                .as("e gli avvisi della home lo includono e basta")
                .contains("<div th:replace=\"~{fragments/skip-box :: skipBox}\"></div>");
    }

    /** Una domanda alla volta: tre schede aperte insieme sono un modulo, e un modulo si chiude. */
    @Test
    @DisplayName("si chiede di una seduta sola, la più vecchia")
    void oneQuestionAtATime() throws IOException {
        assertThat(read(Path.of("src/main/java/app/myono/controller/DashboardController.java")))
                .contains("planned.missed(user.id()).stream().findFirst().orElse(null)");
    }

    /**
     * La scheda si rende davvero, e non a metà.
     *
     * <p><b>Questo test esiste per un difetto che è arrivato all'atleta.</b> Il nome della disciplina
     * era scritto come un {@code #{...}} annidato dentro gli argomenti di un altro {@code #{...}} —
     * che non è un'espressione valida. Thymeleaf smetteva di rendere a metà pagina: la risposta
     * arrivava <b>troncata con stato 200</b>, la scheda si fermava dopo il titolo, e con la coda
     * della pagina spariva lo script in fondo al layout. Senza HTMX nulla si aggiornava più — il
     * commento sotto l'anello è rimasto fermo per otto ore, e sembrava un difetto del coach.
     *
     * <p>Nessun test rendeva questo frammento: {@code MessageKeyTest} cammina i template e controlla
     * che le chiavi esistano, il che qui passava, perché le chiavi c'erano tutte. Quello che mancava
     * era eseguire il rendering — che è la differenza, ancora una volta, fra leggere il sorgente e
     * farlo girare.
     */
    @Test
    @DisplayName("la scheda si rende intera, non si ferma dopo il titolo")
    void theCardRendersWholeAndDoesNotBreakThePage() {
        String html = render();

        assertThat(html).contains("skip-box");
        assertThat(html)
                .as("la seduta di cui si parla, che e' la riga subito dopo il titolo ed e' quella"
                        + " su cui il rendering si interrompeva")
                .contains("Corsa")
                .contains("12/09");
        assertThat(html)
                .as("e tutte e cinque le risposte, cioe' la scheda fino in fondo")
                .contains("UNEXPECTED")
                .contains("MOVED")
                .contains("INJURED")
                .contains("CHOSE_NOT_TO")
                .contains("OTHER");
        assertThat(html)
                .as("nessuna chiave rimasta senza testo: Thymeleaf stampa ??chiave_it?? e"
                        + " l'atleta lo legge")
                .doesNotContain("??");
    }

    /** Senza niente da chiedere la scheda non c'e', e non lascia un riquadro vuoto. */
    @Test
    @DisplayName("senza sedute mancate non si disegna niente")
    void nothingToAskNothingToDraw() {
        assertThat(render(null).strip()).isEmpty();
    }

    /**
     * Rispondere non porta da un'altra parte.
     *
     * <p><b>Riferito:</b> <i>"dopo aver scelto perché ho saltato un allenamento mi porta al
     * calendario, NO! Deve chiudersi il box e rimanere in home."</i>
     *
     * <p>Ogni altra azione di quel controller parte dall'agenda e ci torna, e il suo helper
     * {@code answer()} ci rimanda per tutte. Questa no: il box vive sulla home, e rispondere a una
     * domanda non è chiedere di andare altrove. Con {@code hx-swap} sul body la risposta alla POST
     * <em>diventa</em> la pagina, quindi la destinazione sbagliata non è una svista di navigazione —
     * è la pagina che l'atleta si ritrova davanti.
     *
     * <p>E il box si chiude da sé: la seduta non è più mancante, quindi la home torna senza. Non
     * perché qualcuno lo nasconda — perché non c'è più niente da chiedere.
     */
    @Test
    @DisplayName("dopo la risposta si resta sulla home")
    void answeringKeepsYouOnTheDashboard() throws IOException {
        String controller = read(Path.of(
                "src/main/java/app/myono/controller/PlannedSessionController.java"));

        int explain = controller.indexOf("public String explainSkip(");
        assertThat(explain).as("l'endpoint esiste").isGreaterThan(-1);

        // Senza commenti: quello sopra il return cita answer() per spiegare perche' NON si usa qui,
        // ed e' la trappola scritta in CLAUDE.md - un'analisi testuale ingenua trova il commento che
        // spiega perche' una cosa non deve esserci. Quinta occorrenza in questo progetto.
        String body = controller.substring(explain, controller.indexOf("\n    }", explain))
                .replaceAll("(?s)/\\*.*?\\*/", " ");
        assertThat(body)
                .as("alla home, che e' dove sta il box")
                .contains("return \"redirect:/dashboard\";");
        assertThat(body)
                .as("e non all'agenda, dove answer() manda tutte le altre azioni di questo"
                        + " controller: e' proprio quello l'aiutante che non va usato qui")
                .doesNotContain("answer(");
    }

    private static String render() {
        return render(new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING,
                LocalDate.of(2026, 9, 12), null, null, null, null, null, null,
                PlannedStatus.PLANNED, null, null));
    }

    /**
     * «L'ho fatta un altro giorno» propone oggi, non il giorno saltato, e un giorno rifiutato si dice.
     *
     * <p>Il campo era già scritto con il giorno della seduta, cioè un giorno passato che lo
     * spostamento rifiuta: premendo Salva così com'era, la scatola tornava uguale e nessuno diceva
     * perché (scan, giro 5).
     */
    @Test
    @DisplayName("il giorno proposto è oggi, e un giorno rifiutato ha il suo perché")
    void movingProposesTodayAndSaysNo() {
        String html = render(new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING,
                LocalDate.of(2026, 9, 12), null, null, null, null, null, null,
                PlannedStatus.PLANNED, null, null),
                java.util.Map.of("skipMoveFrom", LocalDate.of(2026, 9, 13),
                        "skipMoveTo", LocalDate.of(2027, 9, 12),
                        "skipError", "skipbox.error.moveTo"));

        assertThat(html).contains("value=\"2026-09-13\"").contains("min=\"2026-09-13\"")
                .contains("max=\"2027-09-12\"").doesNotContain("value=\"2026-09-12\"");
        assertThat(html).contains("da oggi in avanti").doesNotContain("??");
        // Il perché si vede: la voce torna aperta, e il messaggio ha la classe che ha uno stile
        // (giro 6: dentro una voce chiusa, con una classe che nessuna regola disegna).
        assertThat(movedOption(html)).as("la voce dello spostamento è aperta").containsPattern("\\sopen\\b");
        assertThat(html).containsPattern("<p class=\"field-error\">[^<]*da oggi in avanti");
        assertThat(movedOption(render(new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING,
                LocalDate.of(2026, 9, 12), null, null, null, null, null, null,
                PlannedStatus.PLANNED, null, null))))
                .as("senza errore resta chiusa").doesNotContainPattern("\\sopen\\b");
    }

    /** L'apertura della voce che contiene il campo del giorno: il suo tag {@code <details>}. */
    private static String movedOption(String html) {
        int field = html.indexOf("id=\"skip-move\"");
        int details = html.lastIndexOf("<details", field);
        return html.substring(details, html.indexOf('>', details) + 1);
    }

    /** Il frammento reso, con addosso solo quello che gli serve per stare in piedi. */
    private static String render(PlannedSessionView missed) {
        return render(missed, java.util.Map.of("skipMoveFrom", LocalDate.of(2026, 9, 13)));
    }

    private static String render(PlannedSessionView missed, java.util.Map<String, Object> extra) {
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
        context.setVariable("skipAsk", missed);
        extra.forEach(context::setVariable);
        return ((TemplateEngine) engine).process("fragments/skip-box",
                java.util.Set.of("skipBox"), context);
    }
}
