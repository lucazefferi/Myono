package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlannedSessionView;
import app.myono.dto.TextLimits;
import app.myono.model.PlannedStatus;
import app.myono.model.SessionKind;
import app.myono.model.SportType;

/**
 * La corsa dal vivo dalla home (lotto 1b dei moduli in esecuzione, Luca 10/10), sulla home resa con il controller vero.
 *
 * <p>«Inizia» nella carta di una corsa (dal 06/11 un modulo della seduta, anche di un altro giorno); e la riga
 * della corsa non salvata sul telefono, che nasce nascosta (la mostra run.js) e porta l'impronta dell'atleta <b>dentro al
 * contenuto della pagina</b>: uno scambio senza ricarica sostituisce il contenuto e non la testata, e un'impronta nella
 * testata sarebbe rimasta quella dell'account di prima (revisione di sicurezza del lotto 1b).
 */
class TheRunStartsFromTheHomeTest {

    private static PlannedSessionView run(LocalDate day, SessionKind kind) {
        return new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, day, null, new BigDecimal("8.0"), null, null,
                null, null, PlannedStatus.PLANNED, null, null, kind);
    }

    private static String home(PlannedSessionView... sessions) throws Exception {
        HomePages pages = new HomePages();
        when(pages.planned.next(any())).thenReturn(List.of(sessions));
        when(pages.planned.plannedBetween(any(), any(), any())).thenReturn(List.of(sessions));
        return pages.render(Map.of());
    }

    /**
     * Dal 06/11 «Inizia l'attività» è un modulo della seduta (l'ultima casella), e dove porta - la corsa dal vivo con la
     * seduta e il ritorno alla home, «Scegli la scheda» della palestra - lo decide il controller
     * ({@code EveryPlannedSessionStartsTest}). Qui la carta: il modulo, il ritorno alla home, e niente domanda oggi.
     */
    @Test
    @DisplayName("la corsa libera di oggi ha «Inizia» nella sua carta, verso la seduta e con il ritorno alla home")
    void todaysFreeRunHasStart() throws Exception {
        PlannedSessionView easy = run(BodyPages.NOW.today(), SessionKind.EASY_RUN);
        String card = TemplatePages.element(home(easy), "class=\"week-today\"");
        String start = TemplatePages.element(card, "class=\"agenda-cell-start\"");
        assertThat(start).contains("action=\"/planned/" + easy.id() + "/inizia\"")
                .contains("name=\"da\" value=\"home\"").contains("Inizia l&#39;attività")
                .as("oggi non chiede niente").doesNotContain("data-confirm");
        assertThat(card).as("un modulo normale: la corsa si apre intera, con il permesso della posizione")
                .doesNotContain("hx-post=\"/planned");
    }

    @Test
    @DisplayName("la palestra di oggi senza scheda ha «Inizia l'attivita'» anche lei")
    void todaysGymWithoutAPlanOpensTheChoice() throws Exception {
        PlannedSessionView gym = new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, BodyPages.NOW.today(),
                null, null, null, null, null, null, PlannedStatus.PLANNED, null, null, null);
        String card = TemplatePages.element(home(gym), "class=\"week-today\"");
        assertThat(card).contains("action=\"/planned/" + gym.id() + "/inizia\"").contains("Inizia l&#39;attività");
    }

    @Test
    @DisplayName("la corsa di domani si inizia chiedendo prima; una gara non si inizia")
    void tomorrowAsksAndARaceDoesNotStart() throws Exception {
        PlannedSessionView tomorrow = run(BodyPages.NOW.today().plusDays(1), SessionKind.EASY_RUN);
        String main = home(tomorrow);
        assertThat(main).contains("action=\"/planned/" + tomorrow.id() + "/inizia\"")
                .containsPattern("data-confirm=\"Questa seduta è di [a-zì]+: iniziandola adesso passa a oggi.\"");
        PlannedSessionView race = run(BodyPages.NOW.today(), SessionKind.RACE);
        assertThat(home(race)).doesNotContain("/planned/" + race.id() + "/inizia");
    }

    @Test
    @DisplayName("niente «Inizia un allenamento» grande fra la carta di oggi e «In programma»")
    void theHomeHasNoBigStart() throws Exception {
        // C'era dall'11/10; Luca, 07/11, cerchiandolo: «Elimina quel bottone». Un allenamento libero parte dalla barra.
        String main = home();

        assertThat(main).doesNotContain("home-start-workout");
    }

    @Test
    @DisplayName("la riga della corsa non salvata nasce nascosta, con l'impronta dell'atleta dentro al contenuto")
    void theUnsavedRunRowIsInTheContent() throws Exception {
        String main = home();

        String row = TemplatePages.element(main, "data-live-draft-home");
        assertThat(row).contains("hidden").containsPattern("data-draft-owner=\"[0-9a-f]{32}\"")
                .contains("href=\"/allenamento/corsa\"");
        assertThat(row).as("ogni sport, anche il motocross: non «Torna alla corsa» (Luca, 15/11)")
                .contains("Torna all&#39;allenamento").doesNotContain("Torna alla corsa");
        assertThat(main).as("run.js sulla home, per la riga").contains("src=\"/js/run.js\"");
    }

    /**
     * Luca, 15/11, con un «Motocross» aperto: «non appare in home come appare con le schede palestra». L'occhiello diceva
     * «in pausa» e basta: il riquadro aveva il nome di cinque sport, e «Altro sport» non c'era. Ogni sport che la copia
     * sul telefono puo' portare (RULES di run.js, l'elenco chiuso di {@code isSport}) ha il suo nome nel riquadro.
     */
    @Test
    @DisplayName("il riquadro della registrazione dal vivo ha il nome di ogni sport che la copia puo' portare")
    void theRowNamesEverySportOfTheCopy() throws Exception {
        String row = TemplatePages.element(home(), "data-live-draft-home");
        String script = Files.readString(Path.of("src/main/resources/static/js/run.js"));
        int from = script.indexOf("var RULES = {");
        String rules = script.substring(from, script.indexOf("};", from));
        List<String> sports = Pattern.compile("(?m)^\\s+([A-Z_]+): \\{").matcher(rules).results()
                .map(found -> found.group(1)).toList();

        assertThat(sports).as("il pattern vede gli sport di RULES").contains("RUNNING", "CYCLING", "OTHER")
                .hasSizeGreaterThanOrEqualTo(6);
        for (String sport : sports) {
            assertThat(row).as(sport).contains("data-k=\"sport." + sport + "\"");
        }
        assertThat(row).as("«Altro sport», non una parola vuota").containsPattern(
                "data-k=\"sport\\.OTHER\">Altro sport<");
    }

    /**
     * Il nome scritto che la copia sul telefono accetta e' lungo quanto quello che il server tiene
     * ({@link TextLimits#OTHER_SPORT_NAME}): due numeri in due file, e se uno cambia da solo la copia di un nome valido
     * diventa una copia rotta, scartata in silenzio (revisione indipendente, 15/11).
     */
    @Test
    @DisplayName("il nome scritto nella copia ha il limite del server")
    void theNameOfTheCopyHasTheServersLimit() throws Exception {
        String script = Files.readString(Path.of("src/main/resources/static/js/run.js"));
        java.util.regex.Matcher max = Pattern.compile("(?m)^\\s*var OWN_NAME_MAX = (\\d+);").matcher(script);

        assertThat(max.find()).as("run.js dichiara il limite del nome").isTrue();
        assertThat(Integer.parseInt(max.group(1))).isEqualTo(TextLimits.OTHER_SPORT_NAME);
    }

    /**
     * Il riquadro e' la carta della palestra in corso ({@code running-workout :: one}): le stesse classi, e la cifra che
     * il contatore di app.js fa scorrere ({@code data-session-clock} dentro a {@code .session-counter}). Lo stato e i km
     * stanno nell'occhiello, dove la palestra ha «Scheda in esecuzione» e il nome della scheda.
     */
    @Test
    @DisplayName("il riquadro della registrazione dal vivo ha la forma della carta della palestra in corso")
    void theRowIsTheGymCard() throws Exception {
        String row = TemplatePages.element(home(), "data-live-draft-home");

        assertThat(row).startsWith("<a ").containsPattern("class=\"[^\"]*\\brunning-workout\\b[^\"]*\\bsession-counter\\b");
        String eyebrow = TemplatePages.element(row, "session-counter-eyebrow");
        assertThat(eyebrow).contains("data-live-draft-state").contains("data-live-draft-extra")
                .containsPattern("class=\"session-counter-plan\"[^>]*data-live-draft-extra");
        assertThat(TemplatePages.element(row, "data-session-clock")).contains("class=\"session-counter-time\"");
        assertThat(row).as("fermo finche' run.js non dice che la registrazione e' in corso")
                .doesNotContain("data-session-running");
    }

    /**
     * La seduta in programma arriva alla copia dalla pagina ({@code data-session-id}), con il nome scritto
     * ({@code data-own-name}): tornando dalla Home l'indirizzo la riporta, e l'allenamento chiude la seduta «Motocross».
     */
    @Test
    @DisplayName("la pagina dal vivo porta l'id della seduta in programma, per la copia sul telefono")
    void theLivePageCarriesTheSession() {
        PlannedSessionView motocross = new PlannedSessionView(UUID.randomUUID(), SportType.OTHER, BodyPages.NOW.today(),
                null, null, null, null, null, null, PlannedStatus.PLANNED, null, null, null, null, null, "Motocross");
        Map<String, Object> model = new HashMap<>();
        model.put("fullScreen", true);
        model.put("draftOwner", "0123456789abcdef0123456789abcdef");
        model.put("runSport", SportType.OTHER);
        model.put("timeOnly", true);
        model.put("gpsOff", true);
        model.put("runSession", motocross);
        String page = TemplatePages.main("training/live-run", model);

        assertThat(page).contains("data-session-id=\"" + motocross.id() + "\"").contains("data-own-name=\"Motocross\"");
        model.put("runSession", null);
        assertThat(TemplatePages.main("training/live-run", model)).doesNotContain("data-session-id");
    }

    /**
     * La pagina dal vivo di uno sport «Altro» misurato in distanza (15/11): le cifre della bici - i km e la velocita' in
     * km/h, perche' un passo al chilometro per un motocross non vuol dire niente -, il GPS acceso, e il segno che run.js
     * tiene nella copia ({@code data-by-distance}). Uno a tempo resta com'era, e se il suo nome non e' ancora letto porta
     * l'indirizzo a cui chiederlo prima di START.
     */
    @Test
    @DisplayName("la pagina di un «Motocross» in distanza ha i km e la velocita'; a tempo no, e sa a chi richiederlo")
    void thePageOfASportByDistance() {
        PlannedSessionView motocross = new PlannedSessionView(UUID.randomUUID(), SportType.OTHER, BodyPages.NOW.today(),
                null, null, null, null, null, null, PlannedStatus.PLANNED, null, null, null, null, null, "Motocross");
        Map<String, Object> model = new HashMap<>();
        model.put("fullScreen", true);
        model.put("draftOwner", "0123456789abcdef0123456789abcdef");
        model.put("runSport", SportType.OTHER);
        model.put("runSession", motocross);
        model.put("byDistance", true);
        model.put("timeOnly", false);
        model.put("gpsOff", false);
        model.put("measurePending", false);
        String gps = TemplatePages.main("training/live-run", model);

        String shell = gps.substring(gps.indexOf("<main"), gps.indexOf('>', gps.indexOf("<main")) + 1);
        assertThat(shell).contains("data-by-distance=\"yes\"").contains("data-bike=\"yes\"")
                .doesNotContain("data-time-only").doesNotContain("data-gps-off").doesNotContain("data-measure-url")
                .as("il salvataggio porta la seduta: il nome e la distanza li decide il server da li'")
                .contains("data-save-url=\"/api/allenamento/corsa?seduta=" + motocross.id() + "\"");
        assertThat(gps).contains(">Velocità<").contains("km/h").doesNotContain("/km<");

        model.put("byDistance", false);
        model.put("timeOnly", true);
        model.put("gpsOff", true);
        model.put("measurePending", true);
        String timed = TemplatePages.main("training/live-run", model);
        String timedShell = timed.substring(timed.indexOf("<main"), timed.indexOf('>', timed.indexOf("<main")) + 1);
        assertThat(timedShell).contains("data-time-only=\"yes\"").contains("data-gps-off=\"yes\"")
                .doesNotContain("data-by-distance")
                .contains("data-measure-url=\"/api/allenamento/misura?seduta=" + motocross.id() + "\"")
                .contains("data-save-url=\"/api/allenamento/corsa?seduta=" + motocross.id() + "\"");
    }

    /**
     * Una registrazione dimenticata «in corso» oltre i tetti del server (dodici ore in movimento, un giorno dall'inizio)
     * non si salva, e fino al 15/11 il telefono lo scopriva dopo l'invio, con «Questi numeri non si possono salvare». La
     * pagina porta i due tetti - quelli di {@code LiveWorkoutService}, passati dal controller, un posto solo - e la frase
     * che li dice in ore. E porta i pezzi per ridisegnarsi in distanza quando la copia lo e' e la pagina no: le due
     * etichette della velocita' e il segno del GPS spento dai consensi.
     */
    @Test
    @DisplayName("la pagina dal vivo porta i tetti del server e la frase della registrazione troppo lunga, e le parole della velocita'")
    void thePageCarriesTheCeilingsAndTheirSentence() {
        Map<String, Object> model = new HashMap<>();
        model.put("fullScreen", true);
        model.put("draftOwner", "0123456789abcdef0123456789abcdef");
        model.put("runSport", SportType.OTHER);
        model.put("timeOnly", true);
        model.put("gpsOff", true);
        model.put("locationOff", false);
        model.put("longestMovingS", 43_200);
        model.put("longestElapsedS", 86_400L);
        String page = TemplatePages.main("training/live-run", model);

        String shell = page.substring(page.indexOf("<main"), page.indexOf('>', page.indexOf("<main")) + 1);
        assertThat(shell).contains("data-longest-moving-s=\"43200\"").contains("data-longest-elapsed-s=\"86400\"")
                .doesNotContain("data-location-off");
        assertThat(page).as("chiusa all'ultima volta che la pagina l'ha vista (Luca, 15/11): la frase, con il posto dell'ora")
                .containsPattern("data-k=\"closedWhole\">[^<]*ultima volta che l&#39;avevi aperta[^<]*\\{0\\}[^<]*Controlla[^<]*<");
        assertThat(page).containsPattern("data-k=\"tooLong\">[^<]*12 ore[^<]*24 ore[^<]*<")
                .contains("data-k=\"speed\">Velocità<").contains("data-k=\"speedAvg\">")
                .contains("data-run-pace-label").contains("data-run-pace-unit").contains("data-run-pace-avg-label");

        model.put("locationOff", true);
        String off = TemplatePages.main("training/live-run", model);
        assertThat(off.substring(off.indexOf("<main"), off.indexOf('>', off.indexOf("<main")) + 1))
                .contains("data-location-off=\"yes\"");
    }
}
