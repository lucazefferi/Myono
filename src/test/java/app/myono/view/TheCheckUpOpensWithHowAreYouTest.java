package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.ModelAndView;

import app.myono.controller.CheckUpTalkController;
import app.myono.controller.DailyCheckInController;
import app.myono.dto.DailyCheckInForm;
import app.myono.dto.TextLimits;
import app.myono.model.BodyArea;
import app.myono.service.AthleteClock;
import app.myono.service.ChatService;
import app.myono.service.CheckUpTalk;
import app.myono.service.DailyCheckInService;
import app.myono.util.RateLimiter;

/**
 * «Come stai oggi?» in cima al check-up (03/11). Luca: <i>«Checkup giornaliero deve aprirsi con una pillola o box per
 * inserimento testo come prima cosa assoluta [...] con tasto di invio immediatamente lì che non chiude checkup ma invia
 * solo il testo, [...] se utente segnala dolori apre form per inserire livello dolore specifico, sempre senza chiudere
 * il check-up, se segnala cambio di programmi o di non potersi allenare gli mettiamo link diretto a riorganizza
 * settimana, check-up si chiude ma rimane in programma da fare»</i>.
 *
 * <p>I controller veri, con MockMvc e una sessione, e le risposte rese con i template veri: il foglio, il giro che torna
 * a HTMX, la scala dei dolori di sempre, il collegamento a «Riorganizza la settimana», le parole tenute fino al salvataggio.
 */
class TheCheckUpOpensWithHowAreYouTest {

    private static final LocalDate DAY = BodyPages.NOW.today();

    private final DailyCheckInService checkIns = mock(DailyCheckInService.class);
    private final ChatService chat = mock(ChatService.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final app.myono.service.DashboardService dashboard = mock(app.myono.service.DashboardService.class);
    private MockMvc mvc;
    private MockHttpSession session;

    @BeforeEach
    void setUp() {
        when(checkIns.day(BodyPages.ATHLETE)).thenReturn(DAY);
        when(checkIns.today(BodyPages.ATHLETE)).thenReturn(Optional.empty());
        when(clock.now(BodyPages.ATHLETE)).thenReturn(BodyPages.NOW);
        CheckUpTalk talk = new CheckUpTalk(messages(), checkIns, chat);
        mvc = MockMvcBuilders.standaloneSetup(
                new CheckUpTalkController(talk, checkIns, clock, BodyPages.signedIn(), new RateLimiter(), 12, 300, dashboard),
                new DailyCheckInController(checkIns, BodyPages.signedIn(), new RateLimiter(), 12,
                        mock(app.myono.service.DashboardService.class))).build();
        session = new MockHttpSession();
    }

    @Test
    @DisplayName("la casella è la prima cosa del foglio, in un modulo suo fratello di quello dei cinque valori")
    void theBoxComesFirst() {
        String sheet = sheet(Map.of());
        int box = sheet.indexOf("id=\"checkin-say\"");
        assertThat(box).as("c'è").isPositive();
        assertThat(box).as("prima di ogni domanda").isLessThan(sheet.indexOf("class=\"checkin-metric\""));
        assertThat(box).as("subito sotto la testata").isGreaterThan(sheet.indexOf("class=\"checkin-dialog-head\""));
        // Luca, 03/11: «Il campo di testo deve stare in testa alla carta non in fondo!» - la chat cresce sotto.
        String card = TemplatePages.element(sheet, "id=\"checkin-say\"");
        assertThat(card.indexOf("class=\"checkin-say-form\""))
                .as("la casella in testa alla carta, prima della chat").isPositive()
                .isLessThan(card.indexOf("id=\"checkin-say-thread\""));
        String five = TemplatePages.element(sheet, "id=\"checkin-five\"");
        assertThat(five).as("i cinque valori in un modulo che non contiene la casella").doesNotContain("checkin-say");
        assertThat(sheet).as("e il salva manda il suo per attributo").containsPattern(
                "<button[^>]*checkin-submit[^>]*form=\"checkin-five\"");
    }

    @Test
    @DisplayName("il modulo manda solo il testo, e con HTMX la risposta è il giro: il foglio resta aperto")
    void onlyTheWordsTravel() throws Exception {
        String form = TemplatePages.element(sheet(Map.of()), "class=\"checkin-say-form\"");
        Matcher names = Pattern.compile("\\sname=\"([^\"]+)\"").matcher(form);
        List<String> fields = names.results().map(found -> found.group(1)).toList();
        assertThat(fields).containsExactly("testo");
        assertThat(form).contains("hx-post=\"/check-up/scrivi\"").contains("hx-target=\"#checkin-say-thread\"")
                .contains("hx-swap=\"beforeend\"").contains("maxlength=\"" + TextLimits.CHECKIN_FEEDBACK + "\"");

        MvcResult sent = mvc.perform(htmx(say("Ho dormito poco, ma sto bene"))).andReturn();
        assertThat(sent.getResponse().getStatus()).isEqualTo(200);
        assertThat(view(sent)).isEqualTo("fragments/daily-check-in :: sayTurn");
        verify(checkIns, never()).saveToday(any(), any());

        MvcResult plain = mvc.perform(say("Ho dormito poco, ma sto bene")).andReturn();
        assertThat(plain.getResponse().getRedirectedUrl())
                .as("senza script torna il foglio aperto, sulla chat").isEqualTo("/check-up?compila=true#checkin-say");
    }

    @Test
    @DisplayName("un dolore con la zona: la scala dei dolori di sempre, per quella zona e quel lato")
    void aPainOpensTheScale() throws Exception {
        String turn = render(mvc.perform(htmx(say("Mi fa male il ginocchio destro quando scendo le scale"))).andReturn());
        assertThat(turn).contains("bubble bubble-athlete").contains("bubble bubble-coach is-asking")
                .contains("Ginocchio, lato destro").contains("quanto fa male adesso?");
        String scale = TemplatePages.element(turn, "checkin-say-pain");
        assertThat(scale).contains("hx-post=\"/check-up/dolore\"").contains("hx-target=\"closest .checkin-say-turn\"")
                .contains("name=\"area\" value=\"KNEE\"").contains("name=\"side\" value=\"RIGHT\"")
                .contains("class=\"pain-bar\"").contains("pain-step pain-step-10")
                .as("un dolore nuovo non è passato").doesNotContain("pain-gone");
        verifyNoInteractions(chat);
    }

    /**
     * Con una proposta per le sedute la bolla dice una riga sola, e il riepilogo intero sta in chat (Luca, 03/11): nel
     * check-up la proposta per due sedute occupava tutta la carta, con le sedute, le regole e la domanda che lì non ha i
     * bottoni per rispondere.
     */
    @Test
    @DisplayName("un numero con una proposta: una riga sola, «Ho una proposta per 2 sedute», e «Apri in chat»")
    void aLevelRecordsThePain() throws Exception {
        when(chat.newPainFromCheckUp(BodyPages.ATHLETE, BodyArea.KNEE, BodyArea.Side.RIGHT, 6)).thenReturn(Optional.of(new ChatService.PainAnswer(
                        "Dolore 6/10, ginocchio, lato destro. Nei prossimi giorni queste sedute caricano la zona:",
                        true, 2)));
        String turn = render(mvc.perform(htmx(say("Mi fa male il ginocchio destro"))).andReturn());
        String id = idOf(turn);

        MvcResult rated = mvc.perform(htmx(post("/check-up/dolore", "giro", id, "area", "KNEE", "side", "RIGHT",
                "decision", "6"))).andReturn();
        verify(chat).newPainFromCheckUp(BodyPages.ATHLETE, BodyArea.KNEE, BodyArea.Side.RIGHT, 6);
        String answered = render(rated);
        assertThat(TemplatePages.element(answered, "checkin-say-answer"))
                .contains("Ho una proposta per 2 sedute: la trovi in chat.");
        assertThat(answered).contains("Apri in chat").as("il riepilogo resta in chat").doesNotContain("Dolore 6/10")
                .doesNotContain("checkin-say-pain").doesNotContain("is-asking");

        // Il giro resta nella sessione con la risposta: riaprendo il foglio la scala non torna.
        assertThat(sheet(Map.of("checkUpThread", CheckUpTalkController.turnsOf(session, BodyPages.ATHLETE, DAY))))
                .contains("Ho una proposta per 2 sedute").doesNotContain("checkin-say-pain");
    }

    @Test
    @DisplayName("una seduta sola si dice al singolare, e in inglese con la sua frase")
    void oneSessionIsSingular() throws Exception {
        when(chat.newPainFromCheckUp(BodyPages.ATHLETE, BodyArea.KNEE, BodyArea.Side.RIGHT, 7)).thenReturn(Optional.of(
                new ChatService.PainAnswer("Dolore 7/10, ginocchio, lato destro. Domani la corsa carica la zona:", true, 1)));
        String id = idOf(render(mvc.perform(htmx(say("Mi fa male il ginocchio destro"))).andReturn()));
        String answered = render(mvc.perform(htmx(post("/check-up/dolore", "giro", id, "area", "KNEE", "side", "RIGHT",
                "decision", "7"))).andReturn());
        assertThat(answered).contains("Ho una proposta per 1 seduta: la trovi in chat.").contains("Apri in chat");

        assertThat(messages().getMessage("checkin.say.proposal", new Object[] {1}, Locale.ENGLISH))
                .isEqualTo("I have a proposal for 1 session: you'll find it in the chat.");
        assertThat(messages().getMessage("checkin.say.proposal", new Object[] {3}, Locale.ENGLISH))
                .isEqualTo("I have a proposal for 3 sessions: you'll find it in the chat.");
    }

    @Test
    @DisplayName("un numero senza proposta: la risposta corta di sempre, e niente «Apri in chat»")
    void aLevelWithoutAProposalKeepsTheReply() throws Exception {
        when(chat.newPainFromCheckUp(BodyPages.ATHLETE, BodyArea.KNEE, BodyArea.Side.RIGHT, 2)).thenReturn(Optional.of(
                new ChatService.PainAnswer("Segnato: ginocchio, lato destro, 2/10.", false, 0)));
        String id = idOf(render(mvc.perform(htmx(say("Mi fa male il ginocchio destro"))).andReturn()));
        String answered = render(mvc.perform(htmx(post("/check-up/dolore", "giro", id, "area", "KNEE", "side", "RIGHT",
                "decision", "2"))).andReturn());
        assertThat(answered).contains("Segnato: ginocchio, lato destro, 2/10.").doesNotContain("Apri in chat")
                .doesNotContain("Ho una proposta");
    }

    @Test
    @DisplayName("un'altra proposta aperta in chat: la frase che lo dice, intera, e «Apri in chat»")
    void anotherOpenProposalIsSaidWhole() throws Exception {
        when(chat.newPainFromCheckUp(BodyPages.ATHLETE, BodyArea.KNEE, BodyArea.Side.RIGHT, 6)).thenReturn(Optional.of(
                new ChatService.PainAnswer("Prima va chiusa la proposta ancora aperta.", true, 0)));
        String id = idOf(render(mvc.perform(htmx(say("Mi fa male il ginocchio destro"))).andReturn()));
        String answered = render(mvc.perform(htmx(post("/check-up/dolore", "giro", id, "area", "KNEE", "side", "RIGHT",
                "decision", "6"))).andReturn());
        assertThat(answered).contains("Prima va chiusa la proposta ancora aperta.").contains("Apri in chat")
                .doesNotContain("Ho una proposta");
    }

    @Test
    @DisplayName("un cambio di programma: «Riorganizza la settimana» sul giorno detto, e il check-up resta da fare")
    void aChangeOfPlansLinksTheReplan() throws Exception {
        String turn = render(mvc.perform(htmx(say("Domani non riesco ad allenarmi, ho un impegno"))).andReturn());
        assertThat(turn).contains("Ok, domani niente allenamento.")
                .contains("href=\"/planned?ripianifica=&amp;giorno=SUNDAY#settimana\"")
                .contains("resta da fare");
        String nextWeek = render(mvc.perform(htmx(say("Martedì salto la palestra"))).andReturn());
        assertThat(nextWeek).contains("giorno=TUESDAY&amp;settimana=1#settimana");
        verify(checkIns, never()).saveToday(any(), any());
        verifyNoInteractions(chat);
    }

    @Test
    @DisplayName("il resto si tiene con il check-up: subito se c'è, se no al salvataggio, e si dice dove")
    void theRestIsKeptWithTheCheckUp() throws Exception {
        when(checkIns.addWords(BodyPages.ATHLETE, "Settimana pesante al lavoro")).thenReturn(false);
        String turn = render(mvc.perform(htmx(say("Settimana pesante al lavoro"))).andReturn());
        assertThat(turn).contains("Lo tengo con il check-up di oggi");
        assertThat(CheckUpTalkController.heldWords(session, BodyPages.ATHLETE, DAY))
                .isEqualTo("Settimana pesante al lavoro");

        mvc.perform(post("/check-up", "sleepQuality", "3", "fatigueLevel", "2", "sorenessLevel", "1",
                "stressLevel", "4", "motivationLevel", "3", "feedback", "scritto a mano")).andReturn();
        org.mockito.ArgumentCaptor<DailyCheckInForm> saved = org.mockito.ArgumentCaptor.forClass(DailyCheckInForm.class);
        verify(checkIns).saveToday(eq(BodyPages.ATHLETE), saved.capture());
        assertThat(saved.getValue().getFeedback()).as("le parole tenute, non un campo scritto a mano")
                .isEqualTo("Settimana pesante al lavoro");
        assertThat(CheckUpTalkController.heldWords(session, BodyPages.ATHLETE, DAY)).isNull();

        // Senza parole in attesa, un «feedback» scritto a mano nella richiesta non scrive niente.
        mvc.perform(post("/check-up", "sleepQuality", "4", "fatigueLevel", "2", "sorenessLevel", "1",
                "stressLevel", "4", "motivationLevel", "3", "feedback", "scritto a mano")).andReturn();
        verify(checkIns, org.mockito.Mockito.times(2)).saveToday(eq(BodyPages.ATHLETE), saved.capture());
        assertThat(saved.getValue().getFeedback()).isNull();

        when(checkIns.addWords(BodyPages.ATHLETE, "Stasera cena tardi")).thenReturn(true);
        assertThat(render(mvc.perform(htmx(say("Stasera cena tardi"))).andReturn()))
                .contains("Aggiunto al check-up di oggi");
        assertThat(CheckUpTalkController.heldWords(session, BodyPages.ATHLETE, DAY)).isNull();
    }

    @Test
    @DisplayName("i limiti: vuoto si rifiuta nel posto della frase, troppo lungo si taglia al tetto della casella")
    void theLimits() throws Exception {
        MvcResult empty = mvc.perform(htmx(say("   "))).andReturn();
        assertThat(empty.getResponse().getHeader("HX-Retarget")).isEqualTo("#checkin-say-error");
        assertThat(sheet(Map.of())).as("e il posto c'è nel foglio").contains("id=\"checkin-say-error\"");
        verify(checkIns, never()).addWords(any(), anyString());

        String long600 = "a".repeat(600);
        mvc.perform(htmx(say(long600))).andReturn();
        verify(checkIns).addWords(BodyPages.ATHLETE, "a".repeat(TextLimits.CHECKIN_FEEDBACK));
    }

    @Test
    @DisplayName("ogni atleta i suoi giri: la sessione di un altro non si mostra, e un giro che non c'è non segna niente")
    void eachAthleteTheirOwn() throws Exception {
        mvc.perform(htmx(say("Mi fa male il polpaccio sinistro"))).andReturn();
        assertThat(CheckUpTalkController.turnsOf(session, java.util.UUID.randomUUID(), DAY)).isEmpty();
        assertThat(CheckUpTalkController.turnsOf(session, BodyPages.ATHLETE, DAY.plusDays(1))).isEmpty();

        mvc.perform(htmx(post("/check-up/dolore", "giro", "inventato", "area", "CALF", "side", "LEFT",
                "decision", "5"))).andReturn();
        verify(chat, never()).newPainFromCheckUp(any(), any(), any(), anyInt());
    }

    // ---------- the harness ----------

    private MockHttpServletRequestBuilder say(String words) {
        return post("/check-up/scrivi", "testo", words);
    }

    private MockHttpServletRequestBuilder post(String path, String... fields) {
        MockHttpServletRequestBuilder post = MockMvcRequestBuilders.post(path).session(session).locale(Locale.ITALIAN);
        for (int i = 0; i + 1 < fields.length; i += 2) {
            post = post.param(fields[i], fields[i + 1]);
        }
        return post;
    }

    private static MockHttpServletRequestBuilder htmx(MockHttpServletRequestBuilder request) {
        return request.header("HX-Request", "true");
    }

    private static String view(MvcResult result) {
        ModelAndView view = result.getModelAndView();
        return view == null ? null : view.getViewName();
    }

    private static String render(MvcResult result) {
        return TemplatePages.view(view(result), new HashMap<>(result.getModelAndView().getModel()));
    }

    private static String idOf(String turn) {
        Matcher id = Pattern.compile("name=\"giro\" value=\"([^\"]+)\"").matcher(turn);
        assertThat(id.find()).isTrue();
        return id.group(1);
    }

    private static String sheet(Map<String, Object> extra) {
        Map<String, Object> model = new HashMap<>(extra);
        model.put("checkInForm", new DailyCheckInForm());
        model.put("standaloneCheckUp", true);
        return TemplatePages.view("fragments/daily-check-in :: dialog", model);
    }

    private static ReloadableResourceBundleMessageSource messages() {
        ReloadableResourceBundleMessageSource source = new ReloadableResourceBundleMessageSource();
        source.setBasename("file:" + Path.of("src/main/resources/messages").toString().replace('\\', '/'));
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    /** 02/01: «Ho la febbre» scritto senza la freccia si perdeva al salvataggio. */
    @Test
    @DisplayName("le parole rimaste nella casella partono con il salvataggio, e con un valore che manca tornano nella casella")
    void theWordsNotSentGoWithTheSave() throws Exception {
        assertThat(TemplatePages.element(sheet(Map.of()), "id=\"checkin-five\"")).contains("name=\"nonInviate\"");
        mvc.perform(say("Ho dormito poco")).andReturn();
        mvc.perform(post("/check-up", "sleepQuality", "4", "fatigueLevel", "2", "sorenessLevel", "2", "stressLevel", "2",
                "motivationLevel", "4", "nonInviate", " Ho la febbre ")).andReturn();
        org.mockito.ArgumentCaptor<DailyCheckInForm> saved = org.mockito.ArgumentCaptor.forClass(DailyCheckInForm.class);
        verify(checkIns).saveToday(eq(BodyPages.ATHLETE), saved.capture());
        assertThat(saved.getValue().getFeedback()).isEqualTo("Ho dormito poco\nHo la febbre");

        MvcResult refused = mvc.perform(post("/check-up", "nonInviate", "Ho la febbre")).andReturn();
        assertThat(refused.getFlashMap().get("sayDraft")).isEqualTo("Ho la febbre");
    }

    @Test
    @DisplayName("la febbre: la risposta dice che la condizione scende, e con il check-up già salvato l'anello si rifà")
    void aFeverIsAnswered() throws Exception {
        assertThat(render(mvc.perform(htmx(say("Ho la febbre"))).andReturn())).contains("Febbre segnata: salva il check-up");
        verify(dashboard, never()).invalidate(any());
        when(checkIns.addWords(eq(BodyPages.ATHLETE), any())).thenReturn(true);
        assertThat(render(mvc.perform(htmx(say("Ho la febbre"))).andReturn())).contains("Febbre segnata: la condizione scende");
        verify(dashboard).invalidate(BodyPages.ATHLETE);
    }
}
