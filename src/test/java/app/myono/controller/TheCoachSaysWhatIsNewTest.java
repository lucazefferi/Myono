package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import app.myono.dto.ChatDay;
import app.myono.dto.ChatMessageView;
import app.myono.dto.ChatReply;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.ChatHistoryService;
import app.myono.service.ChatService;
import app.myono.service.CoachActionTurns;
import app.myono.service.CoachNudges;
import app.myono.service.CoachUnread;
import app.myono.service.DashboardCommentService;

/**
 * Quello che il coach ha scritto e l'atleta non ha ancora visto si vede (05/11, Luca: «Quando ci sono nuovi messaggi dal coach
 * deve apparire un pallino color dettaglio sul fumetto, che ogni 10 sec fa qualche rimbalzo per attirare attenzione utente»,
 * «qua deve esserci scritto "NUOVO" non grassettato color dettaglio», e «I pallini per tutti i messaggi anche Java»). Il
 * pallino sul fumetto della barra, con il nome che lo dice; «Nuovo» sui messaggi del coach arrivati dopo l'apertura di prima.
 */
class TheCoachSaysWhatIsNewTest {

    private static final Instant BEFORE = Instant.parse("2026-11-05T10:00:00Z");

    @Test
    @DisplayName("il fumetto della barra ha il pallino e lo dice nel nome solo quando il coach ha scritto")
    void theDotOnTheBubble() {
        String lit = render("layout", Set.of("a[data-bar-chat]"), model -> {
            model.setVariable("coachUnread", true);
            model.setVariable("currentPath", "/dashboard");
        });
        assertThat(lit).contains("class=\"bar-dot\"").contains("aria-label=\"Myono, messaggi nuovi\"");

        String quiet = render("layout", Set.of("a[data-bar-chat]"), model -> {
            model.setVariable("coachUnread", false);
            model.setVariable("currentPath", "/dashboard");
        });
        assertThat(quiet).doesNotContain("bar-dot").contains("aria-label=\"Myono\"");
    }

    @Test
    @DisplayName("«Nuovo» solo sui messaggi del coach arrivati dopo l'apertura di prima, e mai dopo una domanda")
    void newOnTheCoachMessagesAfterTheLastVisit() {
        List<ChatMessageView> shown = List.of(
                new ChatMessageView(true, "Vecchio", BEFORE.minusSeconds(3600), List.of(), null, null),
                new ChatMessageView(false, "Mia domanda", BEFORE.plusSeconds(60), List.of(), null, null),
                new ChatMessageView(true, "Oggi hai in programma Palestra.", BEFORE.plusSeconds(120), List.of(), null, null));
        Consumer<WebContext> thread = model -> {
            model.setVariable("messages", shown);
            model.setVariable("chatDays", ChatDay.group(shown, java.time.ZoneId.of("Europe/Rome")));
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
        };

        String opened = render("fragments/chat-messages", Set.of("thread"), model -> {
            thread.accept(model);
            model.setVariable("newSince", BEFORE);
        });
        assertThat(opened.split("class=\"bubble-new\"", -1)).as("uno solo: il messaggio del coach dopo l'apertura").hasSize(2);
        assertThat(opened.indexOf("bubble-new")).isGreaterThan(opened.indexOf("Mia domanda"));
        // Il messaggio nuovo ha lo sfondo e il bordo nel colore di dettaglio (06/11, Davide: «I nuovi messaggi in chat fagli
        // sfondo con bordino color dettaglio»): la stessa condizione di «Nuovo», sul riquadro intero.
        assertThat(opened.split("bubble bubble-coach is-new", -1)).as("uno solo, quello dopo l'apertura").hasSize(2);
        assertThat(opened.indexOf("is-new")).isGreaterThan(opened.indexOf("Mia domanda"));

        String answered = render("fragments/chat-messages", Set.of("thread"), thread);
        assertThat(answered).as("la risposta a una domanda: l'atleta la sta guardando").doesNotContain("bubble-new")
                .doesNotContain("is-new");
    }

    @Test
    @DisplayName("sotto il messaggio di un test, «Scrivi il risultato» apre il foglio del risultato di quel test")
    void theTestMessageOpensItsResult() {
        UUID test = UUID.fromString("7f0c1a2b-1111-2222-3333-444455556666");
        List<ChatMessageView> shown = List.of(new ChatMessageView(true, "Non vedo un allenamento per «Test di forza»",
                BEFORE, List.of(), null, null, null, test));
        String html = render("fragments/chat-messages", Set.of("thread"), model -> {
            model.setVariable("messages", shown);
            model.setVariable("chatDays", ChatDay.group(shown, java.time.ZoneId.of("Europe/Rome")));
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
        });
        assertThat(html).contains("href=\"/programma?risultato=" + test + "#gare\"").contains(">Scrivi il risultato<");
    }

    @Test
    @DisplayName("la risposta arrivata nella chat aperta è vista: tornando alla Home il pallino non si accende per lei")
    void theAnswerReadInTheChatIsSeen() {
        UUID athlete = UUID.randomUUID();
        UUID thread = UUID.randomUUID();
        ChatService chat = mock(ChatService.class);
        ChatHistoryService history = mock(ChatHistoryService.class);
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class, RETURNS_DEEP_STUBS);
        when(currentUser.get()).thenReturn(new CurrentUser(athlete, "davide@example.com", "Davide", Role.USER));
        when(history.mostRecentConversationId(athlete)).thenReturn(Optional.of(thread));
        when(chat.decide(athlete, thread, "yes")).thenReturn(ChatReply.answered(thread));
        CoachUnread unread = mock(CoachUnread.class);
        ChatController controller = new ChatController(chat, history, currentUser, mock(MessageSource.class),
                mock(CoachActionTurns.class), mock(PhotoUploadLimit.class), mock(PhotoIntake.class),
                mock(DashboardCommentService.class, RETURNS_DEEP_STUBS), new app.myono.util.RateLimiter(), 300,
                mock(app.myono.service.ActivityService.class), new PhotoBatches(), mock(CoachNudges.class), unread, null);

        String view = controller.sendMessage(null, null, null, "yes", null, "true", new ExtendedModelMap(),
                new RedirectAttributesModelMap());

        assertThat(view).isEqualTo("fragments/chat-messages :: threadRefresh");
        verify(unread).seeNow(athlete);
    }

    @Test
    @DisplayName("la chat preparata in sottofondo non segna niente come visto; mostrata, lo script lo dice al server")
    void aChatPreparedAheadSeesNothing() {
        UUID athlete = UUID.randomUUID();
        UUID thread = UUID.randomUUID();
        Instant before = Instant.parse("2026-11-06T05:00:00Z");
        ChatHistoryService history = mock(ChatHistoryService.class);
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class, RETURNS_DEEP_STUBS);
        when(currentUser.get()).thenReturn(new CurrentUser(athlete, "davide@example.com", "Davide", Role.USER));
        when(history.mostRecentConversationId(athlete)).thenReturn(Optional.of(thread));
        CoachUnread unread = mock(CoachUnread.class);
        when(unread.seenUntil(athlete)).thenReturn(Optional.of(before));
        ChatController controller = new ChatController(mock(ChatService.class), history, currentUser,
                mock(MessageSource.class), mock(CoachActionTurns.class), mock(PhotoUploadLimit.class), mock(PhotoIntake.class),
                mock(DashboardCommentService.class, RETURNS_DEEP_STUBS), new app.myono.util.RateLimiter(), 300,
                mock(app.myono.service.ActivityService.class), new PhotoBatches(), mock(CoachNudges.class), unread, null);

        ExtendedModelMap ahead = new ExtendedModelMap();
        assertThat(controller.chatPage(ahead, "1")).isEqualTo("chat/index");
        org.mockito.Mockito.verify(unread, org.mockito.Mockito.never()).seeNow(athlete);
        assertThat(ahead.get("newSince")).as("i «Nuovo» si contano lo stesso").isEqualTo(before);

        controller.chatPage(new ExtendedModelMap(), null);
        verify(unread).seeNow(athlete);

        assertThat(controller.seen().getStatusCode().value()).isEqualTo(204);
        verify(unread, org.mockito.Mockito.times(2)).seeNow(athlete);
    }

    @Test
    @DisplayName("lo script: la preparazione manda il suo segno, e la chat preparata e mostrata avvisa il server e butta le altre")
    void theScriptTellsWhenThePreparedChatIsShown() throws Exception {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js")).replace("\r\n", "\n");
        assertThat(js).contains("if (preparata) testate['X-Myono-Ahead'] = '1';").contains("chiedi(dove.href, true)")
                .contains("fetch('/chat/vista', { method: 'POST'");
        String vai = js.substring(js.indexOf("  function vai(url, conStoria) {"), js.indexOf("  function vai(url, conStoria) {") + 1800);
        assertThat(vai).as("dopo lo scambio, se la chat mostrata era preparata").containsPattern("preparata[^;]*\\/chat");
    }

    @Test
    @DisplayName("il pallino nel colore di dettaglio fa un salto grande e uno piccolo attaccati ogni cinque secondi; fermo con «riduci movimento»")
    void theDotHops() throws Exception {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css")).replace("\r\n", "\n");
        assertThat(css).containsPattern("\\.bar-dot \\{[^}]*background: var\\(--accent-2\\);")
                .containsPattern("\\.bar-dot \\{[^}]*animation: bar-dot-hop 5s ")
                .containsPattern("prefers-reduced-motion: reduce\\)\\s*\\{\\s*\\.bar-dot \\{ animation: none; \\}")
                .containsPattern("\\.bubble-new \\{[^}]*font-weight: 400;[^}]*color: var\\(--accent-2-text\\);");
        // Un salto grande e uno piccolo attaccati (06/11, Davide: «5 sec un salto grande e uno piccolo attaccati»): due fermate
        // in alto, la seconda più bassa, e fra le due il pallino torna giù una volta sola.
        String hops = css.substring(css.indexOf("@keyframes bar-dot-hop {"), css.indexOf("@media", css.indexOf("@keyframes bar-dot-hop {")));
        assertThat(java.util.regex.Pattern.compile("translate: 0 (-\\d+)px").matcher(hops).results().map(m -> m.group(1))
                .toList()).as("prima il grande, poi il piccolo").containsExactly("-7", "-4");
        assertThat(hops).as("attaccati: il piccolo parte appena il grande è tornato giù")
                .contains("4% { translate: 0 -7px; }").contains("8% { translate: 0 0; }").contains("11% { translate: 0 -4px; }");
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"));
        assertThat(js).as("fra Home, Calendario e Chat la barra resta: lo scambio prende il pallino dalla pagina nuova")
                .contains("['[data-bar-chat]', '[data-top-chat]'].forEach(");
    }

    /** The same dot on the chat command of Vetro's header (24/12, Luca: «comando con icona chat e pallino»). */
    @Test
    @DisplayName("in Vetro la chat è un comando della testata: pallino e nome solo quando il coach ha scritto, acceso sulla chat")
    void theDotOnTheHeaderCommand() throws Exception {
        String lit = render("layout", Set.of("a[data-top-chat]"), model -> {
            model.setVariable("coachUnread", true);
            model.setVariable("currentPath", "/dashboard");
        });
        assertThat(lit).contains("class=\"rbtn top-chat only-vetro\"").contains("href=\"/chat\"").contains("class=\"bar-dot\"")
                .contains("aria-label=\"Myono, messaggi nuovi\"").doesNotContain("aria-current");

        String quiet = render("layout", Set.of("a[data-top-chat]"), model -> {
            model.setVariable("coachUnread", false);
            model.setVariable("currentPath", "/chat");
        });
        assertThat(quiet).doesNotContain("bar-dot").contains("aria-label=\"Myono\"").contains("aria-current=\"page\"");

        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"));
        assertThat(css).as("il pallino sul bordo del comando, in alto a destra, e il comando acceso sulla chat")
                .contains(":root[data-style=\"galassia\"] nav.top .top-chat > .bar-dot { top: 0; right: 0;")
                .contains(":root[data-style=\"galassia\"] nav.top .top-chat[aria-current=\"page\"] { border-color: var(--accent-line);");
    }

    private static String render(String template, Set<String> selectors, Consumer<WebContext> model) {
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
        SpringMessageResolver resolver = new SpringMessageResolver();
        resolver.setMessageSource(messages);
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(resolver);
        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext), new MockHttpServletResponse());
        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        model.accept(context);
        return ((TemplateEngine) engine).process(template, selectors, context).strip();
    }
}
