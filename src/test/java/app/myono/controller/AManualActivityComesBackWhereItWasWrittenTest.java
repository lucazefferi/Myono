package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.io.ByteArrayOutputStream;
import java.io.ObjectOutputStream;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import app.myono.dto.ManualActivityForm;
import app.myono.exception.GlobalMvcExceptionHandler;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.ManualActivityService;
import app.myono.service.ManualEffort;
import app.myono.view.HistoryPages;
import app.myono.view.TemplatePages;

/**
 * <b>«Inserisci attività manualmente» torna dove è stato scritto, e un rifiuto non perde i valori</b>
 * (taglio 5, D1, 26/09).
 *
 * <p>Riprodotto sull'app di prova prima di correggere: da {@code /sessions}, il «+», Camminata, 5 km,
 * la durata vuota, «Salva»: si arrivava su {@code /dashboard}, il foglio si riapriva con «Indica quanti
 * minuti è durata…» e diceva <b>Corsa, 0 km</b>. Il controller rimandava sempre alla home, e il foglio
 * non aveva nessun valore in flash: chi correggeva solo la durata salvava una corsa da zero chilometri,
 * o riscriveva tutto su un'altra pagina.
 *
 * <p><b>Il controller vero, per HTTP</b> ({@code MockMvc}, con il gestore degli errori della
 * produzione), e il foglio reso con il flash che il controller ha messo, <b>su tutte e due le pagine</b>
 * che lo disegnano: la home e lo storico. Il flash vero conta: le rotelle hanno valori interi
 * ({@code #numbers.sequence}) e il modulo arriva con stringhe, e in SpEL {@code 5 == '5'} è falso
 * (critica del server, E5) - un modulo costruito a mano con i numeri passerebbe sul difetto. E una
 * corsa rifiutata non ha zone ({@code areas} nullo): la resa non deve andare in 500.
 */
class AManualActivityComesBackWhereItWasWrittenTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final ManualActivityService manual = mock(ManualActivityService.class);
    private final MockMvc mvc;

    AManualActivityComesBackWhereItWasWrittenTest() {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        mvc = MockMvcBuilders.standaloneSetup(new ManualActivityController(manual, current, mock(app.myono.controller.CurrentAthlete.class),
                mock(app.myono.service.TrainingPlanService.class), mock(app.myono.service.WorkoutSessionService.class)))
                .setControllerAdvice(new GlobalMvcExceptionHandler(app.myono.controller.LayoutModels.anonymous()))
                .build();
    }

    private void refuses(String key) {
        when(manual.recordFromTheSheet(eq(ATHLETE), any()))
                .thenReturn(new ManualActivityService.Recorded(key, null, null));
    }

    private void saves() {
        when(manual.recordFromTheSheet(eq(ATHLETE), any()))
                .thenReturn(new ManualActivityService.Recorded(null,
                        new ManualEffort.Effort(null, null, null), null));
    }

    /** Una camminata da 5,3 km con la durata sbagliata, com'è partita dal foglio. */
    private static AbstractMockHttpServletRequestBuilder<?> walk(String back) {
        AbstractMockHttpServletRequestBuilder<?> request = post("/activities/manual")
                .param("sport", "WALKING").param("distanceKm", "5").param("distanceM", "300")
                .param("durationH", "1").param("durationMin", "5").param("durationSec", "30").param("description", "");
        return back == null ? request : request.param("back", back);
    }

    private MvcResult send(AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        return mvc.perform(request).andReturn();
    }

    @Test
    @DisplayName("dallo storico, salvato o respinto, si torna sullo storico")
    void fromTheHistoryItGoesBackToTheHistory() throws Exception {
        saves();
        MvcResult saved = send(walk("/sessions"));
        assertThat(saved.getResponse().getRedirectedUrl()).isEqualTo("/sessions");
        assertThat((Map<String, Object>) saved.getFlashMap()).containsKey("manualSaved").doesNotContainKey("manualError");

        refuses("manual.error.duration");
        MvcResult refused = send(walk("/sessions"));
        assertThat(refused.getResponse().getRedirectedUrl()).isEqualTo("/sessions");
        assertThat((Map<String, Object>) refused.getFlashMap()).containsEntry("manualError", "manual.error.duration");
    }

    /**
     * <b>Salvata dallo storico, lo storico dice che cosa e' venuto fuori</b> (verifica delle prove, V22):
     * il riquadro con il passo, la velocita' e le calorie - <i>«il box deve restituire la velocita' media e
     * calcolare il dispendio calorico»</i> - dal taglio sta anche li', e nessuna prova lo rendeva. Il giro
     * intero: il salvataggio per HTTP, il suo flash, lo storico reso con quel flash.
     */
    @Test
    @DisplayName("salvata dallo storico, lo storico mostra il passo, la velocita' e le calorie")
    void aSaveFromTheHistoryShowsWhatItCameTo() throws Exception {
        when(manual.recordFromTheSheet(eq(ATHLETE), any())).thenReturn(new ManualActivityService.Recorded(null,
                new ManualEffort.Effort(new java.math.BigDecimal("351"), 368, 42.0), null));
        Map<String, Object> flash = send(walk("/sessions")).getFlashMap();

        String box = TemplatePages.element(history(flash), "class=\"manual-entry-body\"");
        assertThat(box).contains("Attività registrata").contains("Passo medio 5:51 /km")
                .contains("Velocità media").contains("368 kcal");
        assertThat(TemplatePages.element(history(Map.of()), "class=\"history-commands\""))
                .as("e senza salvataggio niente riquadro").doesNotContain("manual-entry-body");
    }

    @Test
    @DisplayName("senza back, o con un indirizzo che non e' in lista, si torna sulla home, in «Attività recenti»")
    void anythingElseIsTheHome() throws Exception {
        for (String back : new String[] {null, "", "/dashboard", "https://evil.example/sessions",
                "//evil.example", "/sessions/../x", "/sessions?page=2", "/SESSIONS"}) {
            refuses("manual.error.duration");
            assertThat(send(walk(back)).getResponse().getRedirectedUrl())
                    .as("back=%s: mai l'indirizzo cosi' com'e' (un redirect aperto)", back)
                    .isEqualTo("/dashboard#sezione-allenamenti");
            saves();
            assertThat(send(walk(back)).getResponse().getRedirectedUrl()).isEqualTo("/dashboard#sezione-allenamenti");
        }
    }

    @Test
    @DisplayName("un rifiuto mette in flash quello che era stato scritto, e il flash si puo' serializzare")
    void aRefusalKeepsWhatWasTyped() throws Exception {
        refuses("manual.error.duration");
        MvcResult refused = send(walk("/sessions"));

        Object typed = refused.getFlashMap().get("manualTyped");
        assertThat(typed).as("i valori scritti viaggiano nel flash").isInstanceOf(ManualActivityForm.class);
        ManualActivityForm form = (ManualActivityForm) typed;
        assertThat(form.sport()).isEqualTo("WALKING");
        assertThat(form.distanceKm()).isEqualTo("5");
        assertThat(form.distanceM()).isEqualTo("300");
        assertThat(form.durationH()).isEqualTo("1");
        assertThat(form.durationMin()).isEqualTo("5");
        assertThat(form.durationSec()).isEqualTo("30");
        // Il flash sta nella sessione HTTP, e quello che ci sta si serializza: come PlannedSessionForm.
        new ObjectOutputStream(new ByteArrayOutputStream()).writeObject(form);

        saves();
        assertThat((Map<String, Object>) send(walk("/sessions")).getFlashMap())
                .as("un salvataggio riuscito non riapre il foglio con i valori: la conferma e' il riquadro")
                .doesNotContainKey("manualTyped");
    }

    /**
     * <b>Il flash di un rifiuto non porta tutto quello che arriva</b> (verifica del server, B3, e la regola
     * di S-201): la descrizione e le zone andavano nella sessione così com'erano arrivate. Tagliate prima
     * del flash: le parole alla misura del campo, le zone a quelle che il foglio conosce, ogni altra
     * casella a poche cifre - il foglio le mostra, e un valore così resta rifiutato.
     */
    @Test
    @DisplayName("un rifiuto mette nel flash il modulo tagliato alla misura del foglio")
    void aRefusalCarriesABoundedForm() throws Exception {
        refuses("manual.error.duration");
        AbstractMockHttpServletRequestBuilder<?> huge = post("/activities/manual").param("back", "/sessions")
                .param("sport", "S".repeat(50_000)).param("distanceKm", "9".repeat(50_000))
                .param("distanceM", "300").param("durationH", "1".repeat(50_000)).param("durationMin", "5")
                .param("description", "x".repeat(200_000));
        huge = huge.param("planId", "p".repeat(50_000));
        ManualActivityForm typed = (ManualActivityForm) send(huge).getFlashMap().get("manualTyped");

        assertThat(typed.description()).hasSize(app.myono.dto.TextLimits.MANUAL_ACTIVITY_DESCRIPTION);
        assertThat(typed.planId()).as("una scheda che non e' un id non va nel flash").isNull();
        assertThat(typed.areas()).as("i gruppi muscolari il foglio non li manda piu' (08/12)").isNullOrEmpty();
        for (String box : new String[] {typed.sport(), typed.distanceKm(), typed.durationH()}) {
            assertThat(box.length()).as("una casella tagliata").isLessThanOrEqualTo(ManualActivityForm.BOX);
        }
        assertThat(typed.distanceM()).isEqualTo("300");
        assertThat(typed.durationMin()).isEqualTo("5");
    }

    /**
     * Il foglio respinto torna com'era scritto, sulla home e sullo storico: la disciplina, le due
     * rotelle, le ore e i minuti. Una corsa rifiutata non ha zone: la resa arriva in fondo.
     */
    @Test
    @DisplayName("il foglio respinto torna com'era scritto, sulla home e sullo storico, anche senza zone")
    void theSheetComesBackAsTyped() throws Exception {
        refuses("manual.error.duration");
        Map<String, Object> flash = send(walk("/sessions")).getFlashMap();

        for (String page : new String[] {home(flash), history(flash)}) {
            String sheet = TemplatePages.element(page, "id=\"manual-sheet\"");
            assertThat(sheet).as("il foglio si e' reso fino in fondo").endsWith("</dialog>");
            assertThat(tile(sheet, "WALKING")).contains("checked");
            assertThat(tile(sheet, "RUNNING")).isNotEmpty().doesNotContain("checked");
            assertThat(option(sheet, "manual-km", "5")).contains("selected");
            assertThat(option(sheet, "manual-km", "0")).isNotEmpty().doesNotContain("selected");
            assertThat(option(sheet, "manual-m", "300")).contains("selected");
            assertThat(option(sheet, "manual-m", "0")).isNotEmpty().doesNotContain("selected");
            assertThat(input(sheet, "manual-h")).contains("value=\"1\"");
            assertThat(input(sheet, "manual-min")).contains("value=\"5\"");
            assertThat(input(sheet, "manual-sec")).contains("value=\"30\"");
            assertThat(sheet).contains("Indica quanto è durata");
        }
    }

    @Test
    @DisplayName("una palestra respinta torna con la sua scheda, e «Altro» con le sue parole, escapate")
    void theCardAndTheWordsComeBackToo() throws Exception {
        refuses("manual.error.duration");
        java.util.UUID card = java.util.UUID.randomUUID();
        Map<String, Object> gym = send(post("/activities/manual").param("back", "/sessions")
                .param("sport", "STRENGTH").param("durationH", "").param("durationMin", "")
                .param("planId", card.toString())).getFlashMap();
        String sheet = TemplatePages.element(history(gym), "id=\"manual-sheet\"");
        assertThat(tile(sheet, "STRENGTH")).contains("checked");
        assertThat(sheet).as("la scheda scelta torna spuntata, con l'elenco che la chiede")
                .contains("data-manual-cards-url=\"/activities/manual/schede?scelta=" + card + "&amp;back=/sessions\"");

        refuses("manual.error.description");
        Map<String, Object> other = send(post("/activities/manual")
                .param("sport", "OTHER").param("durationMin", "40")
                .param("description", "padel <b>coi</b> \"soci\"")).getFlashMap();
        String home = TemplatePages.element(home(other), "id=\"manual-sheet\"");
        assertThat(tile(home, "OTHER")).contains("checked");
        assertThat(input(home, "manual-what"))
                .as("la descrizione torna, escapata: viene da chi scrive")
                .contains("value=\"padel &lt;b&gt;coi&lt;/b&gt; &quot;soci&quot;\"");
        assertThat(input(home, "manual-min")).contains("value=\"40\"");
    }

    @Test
    @DisplayName("senza rifiuto il foglio e' quello di sempre: corsa, 0 km, niente di scritto")
    void withoutARefusalNothingIsPrefilled() {
        String sheet = TemplatePages.element(home(Map.of()), "id=\"manual-sheet\"");
        assertThat(tile(sheet, "RUNNING")).isNotEmpty().doesNotContain("checked");
        assertThat(tile(sheet, "WALKING")).isNotEmpty().doesNotContain("checked");
        assertThat(option(sheet, "manual-km", "0")).contains("selected");
        assertThat(option(sheet, "manual-m", "0")).contains("selected");
        assertThat(input(sheet, "manual-h")).isNotEmpty().doesNotContainPattern("value=\"[^\"]");
        assertThat(sheet.split("checked=\"checked\"", -1)).as("una cosa sola scelta: «Oggi»").hasSize(2);
        assertThat(pill(sheet, "TODAY")).contains("checked");
        assertThat(input(sheet, "manual-day")).isNotEmpty().doesNotContainPattern("value=\"[^\"]");
    }

    /**
     * <b>«Quando» torna com'era scelto</b> (14/11): «Altro giorno» respinto - una data oltre i sette giorni - riapre il foglio
     * su quella pastiglia, con la data scritta, e la frase che dice quali giorni valgono.
     */
    @Test
    @DisplayName("un «Altro giorno» respinto torna con la sua pastiglia e la sua data")
    void theDayComesBackAsChosen() throws Exception {
        refuses("manual.error.day");
        Map<String, Object> flash = send(walk("/sessions").param("when", "OTHER").param("day", "2026-11-01"))
                .getFlashMap();
        ManualActivityForm typed = (ManualActivityForm) flash.get("manualTyped");
        assertThat(typed.when()).isEqualTo("OTHER");
        assertThat(typed.day()).isEqualTo("2026-11-01");

        for (String page : new String[] {home(flash), history(flash)}) {
            String sheet = TemplatePages.element(page, "id=\"manual-sheet\"");
            assertThat(pill(sheet, "OTHER")).contains("checked");
            assertThat(pill(sheet, "TODAY")).isNotEmpty().doesNotContain("checked");
            assertThat(input(sheet, "manual-day")).contains("value=\"2026-11-01\"").contains("type=\"date\"");
            assertThat(sheet).contains("Scegli il giorno").contains("Fino a sette giorni indietro.");
        }
    }

    /**
     * <b>La seduta in programma segnata fatta si dice nella conferma</b> (14/11), con il giorno e il nome: il mock la
     * diceva nel foglio, prima di salvare, e l'avrebbe indovinata. Il giro intero: il salvataggio per HTTP, il flash, che
     * si serializza, e le due pagine rese con quel flash.
     */
    @Test
    @DisplayName("salvato per ieri, la conferma dice che la seduta di ieri e' segnata fatta")
    void theConfirmationSaysWhichSessionIsDone() throws Exception {
        when(manual.recordFromTheSheet(eq(ATHLETE), any())).thenReturn(new ManualActivityService.Recorded(null,
                new ManualEffort.Effort(null, null, null),
                new ManualActivityService.Ticked("Lento 6 km", 1, java.time.LocalDate.of(2026, 11, 13))));
        Map<String, Object> flash = send(walk("/sessions").param("when", "YESTERDAY")).getFlashMap();
        new ObjectOutputStream(new ByteArrayOutputStream()).writeObject(flash.get("manualTicked"));

        for (String page : new String[] {home(flash), history(flash)}) {
            assertThat(TemplatePages.element(page, "class=\"manual-entry-body\""))
                    .contains("Ieri c&#39;era «Lento 6 km» in programma: è segnata fatta.");
        }

        when(manual.recordFromTheSheet(eq(ATHLETE), any())).thenReturn(new ManualActivityService.Recorded(null,
                new ManualEffort.Effort(null, null, null),
                new ManualActivityService.Ticked("Corsa", 3, java.time.LocalDate.of(2026, 11, 11))));
        assertThat(TemplatePages.element(home(send(walk(null)).getFlashMap()), "class=\"manual-entry-body\""))
                .as("tre giorni fa si dice con il giorno della settimana")
                .contains("Mercoledì c&#39;era «Corsa» in programma: è segnata fatta.");

        when(manual.recordFromTheSheet(eq(ATHLETE), any())).thenReturn(new ManualActivityService.Recorded(null,
                new ManualEffort.Effort(null, null, null),
                new ManualActivityService.Ticked("Corsa", 7, java.time.LocalDate.of(2026, 11, 7)), true));
        assertThat(TemplatePages.element(home(send(walk(null)).getFlashMap()), "class=\"manual-entry-body\""))
                .as("sette giorni fa, con la settimana: «Sabato» il sabato dopo sarebbe oggi")
                .contains("Sabato scorso c&#39;era «Corsa» in programma: è segnata fatta.");

        saves();
        assertThat((Map<String, Object>) send(walk(null)).getFlashMap())
                .as("senza una seduta chiusa, niente frase").doesNotContainKey("manualTicked");
    }

    /**
     * <b>La conferma dice la settimana giusta</b> (Luca, 15/11: <i>«Se la frase è sbagliata, che dice "adesso conta nella
     * tua settimana", facciamo in modo che la frase sia giusta»</i>): la domenica scritta il lunedì va nella settimana
     * prima, e la conferma lo dice. Il giro intero, sulle due pagine.
     */
    @Test
    @DisplayName("salvato su un giorno della settimana scorsa, la conferma lo dice; della settimana in corso, «Adesso conta»")
    void theConfirmationSaysWhichWeek() throws Exception {
        when(manual.recordFromTheSheet(eq(ATHLETE), any())).thenReturn(new ManualActivityService.Recorded(null,
                new ManualEffort.Effort(null, null, null), null, true));
        Map<String, Object> flash = send(walk("/sessions").param("when", "YESTERDAY")).getFlashMap();
        for (String page : new String[] {home(flash), history(flash)}) {
            assertThat(TemplatePages.element(page, "class=\"manual-entry-body\""))
                    .contains("Attività registrata nella settimana scorsa.").doesNotContain("Adesso conta");
        }

        saves();
        flash = send(walk("/sessions")).getFlashMap();
        assertThat(TemplatePages.element(home(flash), "class=\"manual-entry-body\""))
                .contains("Attività registrata. Adesso conta nella tua settimana.");
    }

    /**
     * Il modulo dello storico dice da dove parte, e quello della home no: senza {@code back} il
     * controller torna sulla home, com'era. Tolto il campo dal frammento, D1 tornava con la suite
     * verde (critica del server, E10).
     */
    @Test
    @DisplayName("il modulo dello storico manda back=/sessions, quello della home non manda niente")
    void theHistoryFormSaysWhereItStarts() {
        String form = TemplatePages.element(history(Map.of()), "class=\"manual-entry-form");
        assertThat(form).containsPattern("<input type=\"hidden\" name=\"back\" value=\"/sessions\">");

        String home = TemplatePages.element(home(Map.of()), "class=\"manual-entry-form");
        assertThat(home).as("il modulo della home c'e'").contains("/activities/manual")
                .doesNotContainPattern("name=\"back\"");
    }

    /** La home: il frammento come lo include la carta della settimana, senza niente dello storico. */
    private static String home(Map<String, Object> flash) {
        return TemplatePages.view("fragments/manual-activity :: manualActivity", new HashMap<>(flash));
    }

    /** Lo storico: la pagina intera, con il modello del controller vero e il flash. */
    private static String history(Map<String, Object> flash) {
        HistoryPages.Server server = new HistoryPages.Server();
        return HistoryPages.render(server.list(0, 1,
                List.of(HistoryPages.corsa("Corsa facile", Instant.parse("2026-09-24T07:10:00Z"), 8.0, 50)),
                flash));
    }

    private static String option(String sheet, String select, String value) {
        String list = TemplatePages.element(sheet, "id=\"" + select + "\"");
        Matcher m = Pattern.compile("<option[^>]*value=\"" + Pattern.quote(value) + "\"[^>]*>")
                .matcher(list);
        return m.find() ? m.group() : "";
    }

    private static String input(String sheet, String id) {
        Matcher m = Pattern.compile("<input[^>]*id=\"" + Pattern.quote(id) + "\"[^>]*>").matcher(sheet);
        return m.find() ? m.group() : "";
    }

    private static String pill(String sheet, String value) {
        Matcher m = Pattern.compile("<input[^>]*name=\"when\"[^>]*value=\"" + Pattern.quote(value)
                + "\"[^>]*>").matcher(sheet);
        return m.find() ? m.group() : "";
    }

    private static String tile(String sheet, String sport) {
        Matcher m = Pattern.compile("<input[^>]*name=\"sport\"[^>]*value=\"" + Pattern.quote(sport)
                + "\"[^>]*>").matcher(sheet);
        return m.find() ? m.group() : "";
    }
}
