package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import app.myono.model.OnboardingStep;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.OnboardingService;

/**
 * The gate that holds a brand-new account inside the guided setup.
 *
 * <p>Reported: <i>"se mi iscrivo con un profilo nuovo mi fa fare l'onboarding ma me lo fa skippare,
 * questo non deve succedere: finché non completo non posso accedere ad altre sezioni o pagine"</i>.
 *
 * <p>Four things have to hold, and three of them are about not turning a gate into a trap: the way
 * out of the account stays open, an anonymous request is not touched at all, and the gate lifts for
 * good once the setup is closed — after which a missing weight is a banner, which is the other half
 * of what was asked.
 */
class OnboardingGateTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private OnboardingService onboarding;
    private CurrentUserProvider currentUser;
    private OnboardingGate gate;
    private app.myono.service.TesterAgreements agreements;

    @BeforeEach
    void setUp() {
        onboarding = mock(OnboardingService.class);
        currentUser = mock(CurrentUserProvider.class);
        agreements = mock(app.myono.service.TesterAgreements.class);
        // Chi ha già accettato il percorso del test: le prove di prima parlano dell'onboarding.
        when(agreements.firstMissing(ATHLETE)).thenReturn(Optional.empty());
        gate = new OnboardingGate(onboarding, currentUser, agreements);

        signedIn();
        when(onboarding.isOpen(ATHLETE)).thenReturn(true);
        when(onboarding.firstMissingRequired(ATHLETE)).thenReturn(Optional.of(OnboardingStep.BODY));
    }

    private void signedIn() {
        when(currentUser.find())
                .thenReturn(Optional.of(new CurrentUser(ATHLETE, "athlete@example.com", "Davide", Role.USER)));
    }

    private MockHttpServletResponse visit(String path) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setRequestURI(path);
        MockHttpServletResponse response = new MockHttpServletResponse();
        gate.preHandle(request, response, new Object());
        return response;
    }

    private boolean allowed(String path) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setRequestURI(path);
        return gate.preHandle(request, new MockHttpServletResponse(), new Object());
    }

    /**
     * Il piano è obbligatorio dal 17/12, e si fa sulle pagine dei piani e delle schede: mentre manca solo lui sono aperte, o
     * l'ingresso che ci manda sarebbe un giro chiuso. Il resto resta chiuso.
     */
    @Test
    @DisplayName("con il solo piano da fare, le pagine dei piani e delle schede sono aperte, e nient'altro")
    void thePlanPagesOpenForThePlan() throws Exception {
        assertThat(allowed("/piani/nuovo")).as("con un'altra domanda aperta").isFalse();
        when(onboarding.firstMissingRequired(ATHLETE)).thenReturn(Optional.of(OnboardingStep.PLAN));
        assertThat(allowed("/piani/nuovo")).isTrue();
        assertThat(allowed("/piani/proposta")).isTrue();
        assertThat(allowed("/plans/new")).isTrue();
        assertThat(allowed("/esercizi/scegli")).isTrue();
        assertThat(allowed("/dashboard")).isFalse();
        assertThat(allowed("/pianificazione")).as("un nome che comincia uguale").isFalse();
    }

    @Test
    @DisplayName("a new account cannot reach the rest of the application")
    void theRestOfTheApplicationIsClosed() throws Exception {
        assertThat(allowed("/dashboard")).isFalse();
        assertThat(allowed("/plans")).isFalse();
        assertThat(allowed("/chat")).isFalse();
        assertThat(allowed("/nutrition")).isFalse();
    }

    @Test
    @DisplayName("and is sent to the question it still owes")
    void itSendsThemBackToTheQuestion() throws Exception {
        MockHttpServletResponse response = visit("/dashboard");

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getHeader("Location")).isEqualTo("/welcome/body");
    }

    /** A gate in front of the door out is not a gate, it is a lock. */
    @Test
    @DisplayName("signing out, the privacy page and the notice stay open")
    void thewayOutIsNeverClosed() throws Exception {
        assertThat(allowed("/welcome")).isTrue();
        assertThat(allowed("/welcome/body")).isTrue();
        assertThat(allowed("/logout")).isTrue();
        assertThat(allowed("/privacy")).as("where the delete-my-account button is").isTrue();
        assertThat(allowed("/privacy-policy")).isTrue();
        assertThat(allowed("/terms")).as("linked from /privacy since taglio 9").isTrue();
    }

    /**
     * The stylesheet is served by a handler like everything else. An interceptor that redirects it
     * redirects the setup screen's own CSS, and the first question arrives as black text on white.
     */
    @Test
    @DisplayName("the setup screen's own stylesheet, script and fonts still load")
    void theSetupScreenIsNotLeftUnstyled() throws Exception {
        assertThat(allowed("/css/app.css")).isTrue();
        assertThat(allowed("/js/app.js")).isTrue();
        assertThat(allowed("/fonts/jost-400.woff2")).isTrue();
        assertThat(allowed("/img/logo.svg")).isTrue();
        assertThat(allowed("/favicon.ico")).isTrue();
        // Il manifest con l'impronta (09/11): rimandato altrove, l'app installata non legge mai il nome nuovo.
        assertThat(allowed("/manifest.json")).isTrue();
        assertThat(allowed("/manifest-0f3a9c2b7d1e4f5a6b7c8d9e0f1a2b3c.json")).isTrue();
        assertThat(allowed("/manifest-x/../dashboard.json")).as("solo il manifest, non un percorso qualunque").isFalse();
    }

    /**
     * A remembered device whose account was deleted: the gate cannot read a setup state that is not
     * there, and turning every page into an error page would also hide the way to sign out.
     */
    @Test
    @DisplayName("an account that cannot be read is let through, not turned into an error page")
    void anUnreadableAccountDoesNotBreakEveryPage() throws Exception {
        when(onboarding.isOpen(ATHLETE)).thenThrow(new IllegalStateException("gone"));

        assertThat(allowed("/dashboard")).isTrue();
    }

    /**
     * The other half of what was asked: <i>"se dopo aver fatto l'onboarding cancello qualcosa di
     * necessario ovviamente deve apparire l'alert in home come già succede"</i>. Deleting a weight six
     * months in is a reason to be told, not to be locked out.
     */
    @Test
    @DisplayName("once the setup is closed the gate is gone, and a banner says what is missing")
    void afterTheSetupItIsOnlyEverABanner() throws Exception {
        when(onboarding.isOpen(ATHLETE)).thenReturn(false);

        assertThat(allowed("/dashboard"))
                .as("still missing the same answer, and no longer any of the gate's business")
                .isTrue();
    }

    @Test
    @DisplayName("an athlete who has answered everything required walks straight through")
    void answeringOpensIt() throws Exception {
        when(onboarding.firstMissingRequired(ATHLETE)).thenReturn(Optional.empty());

        assertThat(allowed("/dashboard")).isTrue();
    }

    /** The sign-in page is not behind the setup, and asking who is signed in there would throw. */
    @Test
    @DisplayName("a request with nobody signed in is not the gate's business")
    void anonymousRequestsPassThrough() throws Exception {
        when(currentUser.find()).thenReturn(Optional.empty());

        assertThat(allowed("/login")).isTrue();
    }

    /**
     * A 302 to a swapping request is followed by the browser and the whole page ends up pasted inside
     * a card. HTMX has to be told to navigate, in its own header.
     */
    @Test
    @DisplayName("a swapping request is told to navigate, not handed a page to paste in")
    void htmxIsRedirectedProperly() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/nutrition/meals");
        request.setRequestURI("/nutrition/meals");
        request.addHeader("HX-Request", "true");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(gate.preHandle(request, response, new Object())).isFalse();
        assertThat(response.getHeader("HX-Redirect")).isEqualTo("/welcome/body");
        assertThat(response.getStatus()).isEqualTo(204);
    }

    /**
     * Il percorso del test, prima dell'onboarding (DA-FARE §67b; Luca, 04/11: «Prima dell'onboarding non dopo», e 07/11:
     * «L'NDA va per prima»): finché manca una card, ogni pagina porta lì - anche quelle dell'onboarding, e anche a chi
     * l'onboarding l'ha finito da settimane -, e la sua pagina resta aperta.
     */
    @Test
    @DisplayName("finché manca una card del test ogni pagina porta lì, prima dell'onboarding; con tutte si va avanti")
    void theTesterPathComesFirst() throws Exception {
        when(agreements.firstMissing(ATHLETE)).thenReturn(Optional.of(app.myono.service.TesterAgreements.Card.NDA));

        MockHttpServletResponse setup = visit("/welcome/body");
        assertThat(setup.getStatus()).as("anche l'onboarding aspetta").isEqualTo(302);
        assertThat(setup.getHeader("Location")).isEqualTo("/il-test");
        when(onboarding.isOpen(ATHLETE)).thenReturn(false);
        assertThat(visit("/dashboard").getHeader("Location")).as("e chi l'ha finito").isEqualTo("/il-test");
        assertThat(allowed("/il-test")).as("la pagina del percorso").isTrue();
        assertThat(allowed("/il-test/nda")).as("e il suo «Accetta e continua»").isTrue();
        assertThat(allowed("/css/app.css")).as("e il suo foglio di stile").isTrue();

        MockHttpServletRequest swap = new MockHttpServletRequest("GET", "/chat");
        swap.setRequestURI("/chat");
        swap.addHeader("HX-Request", "true");
        MockHttpServletResponse htmx = new MockHttpServletResponse();
        gate.preHandle(swap, htmx, new Object());
        assertThat(htmx.getHeader("HX-Redirect")).as("una richiesta htmx non riceve un redirect").isEqualTo("/il-test");

        when(agreements.firstMissing(ATHLETE)).thenReturn(Optional.empty());
        assertThat(allowed("/dashboard")).as("con tutte le card si apre l'app").isTrue();
    }

    /**
     * Chi è già dentro, con la porta dell'onboarding già ricordata in sessione, passa lo stesso dalle card (07/11: «Anche
     * utenti già dentro devono vedere e spuntare tutto alla prossima riapertura compresi io e Luca»).
     */
    @Test
    @DisplayName("una sessione con l'onboarding già finito passa lo stesso dalle card che mancano")
    void anOldSessionIsNotLetThrough() throws Exception {
        when(onboarding.isOpen(ATHLETE)).thenReturn(false);
        MockHttpServletRequest first = new MockHttpServletRequest("GET", "/dashboard");
        first.setRequestURI("/dashboard");
        assertThat(gate.preHandle(first, new MockHttpServletResponse(), new Object())).as("tutto fatto, si entra").isTrue();
        org.springframework.mock.web.MockHttpSession session = (org.springframework.mock.web.MockHttpSession) first.getSession();
        session.removeAttribute(OnboardingGate.TESTER_DONE);

        when(agreements.firstMissing(ATHLETE)).thenReturn(Optional.of(app.myono.service.TesterAgreements.Card.NDA));
        MockHttpServletRequest again = new MockHttpServletRequest("GET", "/chat");
        again.setRequestURI("/chat");
        again.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThat(gate.preHandle(again, response, new Object())).isFalse();
        assertThat(response.getHeader("Location")).isEqualTo("/il-test");
    }
}
