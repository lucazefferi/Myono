package app.myono.controller;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import app.myono.model.OnboardingStep;
import app.myono.security.CurrentUserProvider;
import app.myono.service.OnboardingService;
import app.myono.service.TesterAgreements;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Holds a brand-new account inside the guided setup until it has answered the questions the rest of
 * the application is built on.
 *
 * <p>Reported: <i>"se mi iscrivo con un profilo nuovo mi fa fare l'onboarding ma me lo fa skippare,
 * questo non deve succedere: finché non completo non posso accedere ad altre sezioni o pagine"</i>.
 * The walk already refused to jump <em>forward</em> past its required questions (two, three since 29/11); what nothing
 * refused was walking out of it. "Più tardi" wrote the done-date, and the done-date was all that
 * stood between a new account and a dashboard with no weight and no declared discipline behind every
 * figure on it.
 *
 * <p><b>It stops applying the moment the setup is closed</b>, and that is the other half of what was
 * asked: <i>"se dopo aver fatto l'onboarding cancello qualcosa di necessario ovviamente deve apparire
 * l'alert in home come già succede"</i>. Deleting a weight six months in is not a reason to be locked
 * out of the application; it is a reason to be told. The setup banners already do that, in place.
 *
 * <p>An interceptor rather than a check in each controller. There are forty-odd routes and the ones
 * that would be forgotten are exactly the ones nothing links to yet — which is how a gate becomes a
 * suggestion. Here there is one rule and no way to be outside it.
 */
@Component
public class OnboardingGate implements HandlerInterceptor {

    /**
     * What stays reachable while the gate is closed.
     *
     * <p>Three kinds of thing, and each would be a trap if it were not here. The setup itself,
     * obviously. The ways out of the account — signing out, and {@code /privacy}, which is where the
     * "delete my account" button lives, because an athlete who decides against this on the second
     * screen must not have to answer three questions in order to leave. And the documents somebody
     * may want to read before answering anything: the privacy notice above all, since every question
     * behind this gate is about a body - and the terms, which {@code /privacy} links since taglio 9
     * (27/09): a row there that sent back to the setup question would be a row that lies.
     *
     * <p>And the assets, which are the reason this list is longer than it looks like it should be. A
     * stylesheet is served by a handler like anything else, so an interceptor that redirects it
     * redirects the setup screen's own CSS — and the athlete meets the first question as unstyled
     * black text on white. A gate that breaks the page it sends people to is not a gate.
     */
    private static final List<String> ALWAYS_OPEN = List.of(
            "/welcome", "/logout", "/privacy", "/privacy-policy", "/terms", "/legal", "/error",
            "/css", "/js", "/fonts", "/img", "/vendor", "/favicon.ico");

    private static final Logger log = LoggerFactory.getLogger(OnboardingGate.class);

    /** Session key: the setup is over for this athlete, so stop asking the database. */
    private static final String SETUP_FINISHED = "myono.setupFinished";

    /** Forgets that the setup was over, for the session of an athlete who has just started over (25/12). */
    static void askAgain(HttpSession session) {
        session.removeAttribute(SETUP_FINISHED);
    }

    /** Le card del test accettate tutte, ricordato per la sessione come l'onboarding finito (07/11). */
    static final String TESTER_DONE = "myono.testerDone";

    /**
     * Il percorso del test, prima dell'onboarding e di ogni altra pagina (DA-FARE §67b; Luca, 04/11: «Prima dell'onboarding
     * non dopo. Subito dopo primo accesso o al primo riaccesso ogni utente»; 07/11: «L'NDA va per prima»). La sua pagina e i
     * suoi indirizzi sono aperti; tutto il resto porta alla prima card che manca ({@link TesterAgreements}).
     */
    static final String TESTER_PAGE = "/il-test";

    private final OnboardingService onboarding;
    private final CurrentUserProvider currentUser;
    /** Null quando il percorso del test è spento: allora il cancello guarda solo l'onboarding. */
    private final TesterAgreements agreements;

    public OnboardingGate(OnboardingService onboarding, CurrentUserProvider currentUser, TesterAgreements agreements) {
        this(onboarding, currentUser, agreements, true);
    }

    /**
     * @param testerPath {@code app.tester.gate}: acceso in produzione, dove ogni atleta passa dalle card del test. Spento
     *     solo nel profilo delle prove d'integrazione (07/11): i loro atleti nascono a mano, nessuno firma le card, e dal
     *     rilascio delle card ogni pagina rispondeva con il rimando a {@value #TESTER_PAGE} - 32 IT rosse sulla CI di
     *     {@code main}. Il percorso ha le sue prove ({@code OnboardingGateTest}, {@code TheTesterPathIT}).
     */
    @Autowired
    public OnboardingGate(OnboardingService onboarding, CurrentUserProvider currentUser, TesterAgreements agreements,
            @Value("${app.tester.gate:true}") boolean testerPath) {
        this.onboarding = onboarding;
        this.currentUser = currentUser;
        this.agreements = testerPath ? agreements : null;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
            Object handler) throws Exception {

        String path = request.getRequestURI();
        // Le pagine dell'onboarding sono aperte, ma dopo le card del test (07/11): passano dal controllo qui sotto.
        boolean setupPage = path.equals("/welcome") || path.startsWith("/welcome/");
        if (isAlwaysOpen(path) && !setupPage) {
            return true;
        }
        // find(), not get(): the gate runs on every dispatch, including the ones nobody has signed in
        // for, and a provider that throws for an anonymous request would turn the login page into an
        // error page.
        var user = currentUser.find();
        if (user.isEmpty()) {
            return true;
        }

        // Closed once, remembered for the session.
        //
        // Without this the gate reads the account row on every authenticated request, on every page,
        // for a question whose answer stops changing the moment the setup is over — and a load test
        // had just finished counting how much the light pages spend on exactly this kind of read.
        //
        // Only the closed answer is cached, and that asymmetry is the whole correctness argument:
        // "still open" is a state the athlete is actively leaving, so it must be re-read until it
        // changes, while "closed" lasts for the life of a session: only «Ricomincia da zero» opens it again, and it
        // forgets the answer here (askAgain) and ends the other sessions. Somebody who finishes
        // the setup is let through on the very next request; somebody who logs in afterwards pays one
        // read and no more.
        HttpSession session = request.getSession(false);

        try {
            // Prima le card del test, anche prima dell'onboarding (le sue pagine restano chiuse finché mancano), e prima della
            // porta dell'onboarding ricordata in sessione: chi ce l'aveva già aperta da prima del rilascio che porta le card -
            // Luca e Davide compresi (07/11: «Anche utenti già dentro devono vedere e spuntare tutto alla prossima
            // riapertura») - ci passa lo stesso. Finché ne manca una, ogni pagina porta lì; accettate tutte, si ricorda anche
            // questo, e il database non si chiede più per la sessione.
            if (agreements != null && (session == null || session.getAttribute(TESTER_DONE) == null)) {
                if (agreements.firstMissing(user.get().id()).isPresent()) {
                    if (path.equals(TESTER_PAGE) || path.startsWith(TESTER_PAGE + "/")) {
                        return true;
                    }
                    send(response, request, TESTER_PAGE);
                    return false;
                }
                if (session == null) {
                    session = request.getSession();
                }
                session.setAttribute(TESTER_DONE, Boolean.TRUE);
            }
            if (session != null && session.getAttribute(SETUP_FINISHED) != null) {
                return true;
            }
            if (setupPage) {
                return true;
            }
            if (!onboarding.isOpen(user.get().id())) {
                if (session == null) {
                    session = request.getSession();
                }
                session.setAttribute(SETUP_FINISHED, Boolean.TRUE);
                return true;
            }
            java.util.Optional<OnboardingStep> missing = onboarding.firstMissingRequired(user.get().id());
            if (missing.isPresent() && missing.get() == OnboardingStep.PLAN && makesThePlan(path)) {
                return true;
            }
            if (missing.isPresent()) {
                redirect(response, request, missing.get());
                return false;
            }
            return true;
        } catch (RuntimeException e) {
            // An account that is not there any more - a remembered device whose account was deleted -
            // must not turn every page into an error page. Signing out is what fixes that state, and
            // this gate standing in front of it would make it unreachable.
            log.warn("Onboarding gate skipped: could not read the setup state", e);
            return true;
        }
    }

    /**
     * The pages that make the plan and the schedules, open while the plan is the one question left (17/12): the setup sends
     * the athlete there, and a gate that sent them back would be a loop.
     */
    static final List<String> PLAN_PAGES = List.of("/piani", "/plans", "/esercizi");

    static boolean makesThePlan(String path) {
        return PLAN_PAGES.stream().anyMatch(open -> path.equals(open) || path.startsWith(open + "/"));
    }

    private static boolean isAlwaysOpen(String path) {
        return MANIFEST.matcher(path).matches() || ALWAYS_OPEN.stream()
                .anyMatch(open -> path.equals(open) || path.startsWith(open + "/"));
    }

    /**
     * Il manifest, con o senza l'impronta nel nome (09/11, {@code /manifest-<hash>.json}): il browser lo chiede da solo, e
     * rimandato alla configurazione o al test riceverebbe una pagina al posto del JSON - l'app installata resterebbe con il
     * nome e le icone di prima.
     */
    private static final java.util.regex.Pattern MANIFEST = java.util.regex.Pattern.compile("/manifest(?:-[0-9a-f]{1,64})?\\.json");

    /**
     * Back to the question, and it has to answer an HTMX request in HTMX's own terms.
     *
     * <p>A 302 to a swapping request is followed by the browser and the resulting page is pasted into
     * whatever fragment asked — so a card would end up holding a whole document. {@code HX-Redirect}
     * is how HTMX is told to navigate instead, and it is the only reason this method is longer than
     * one line.
     */
    private void redirect(HttpServletResponse response, HttpServletRequest request,
            OnboardingStep step) throws java.io.IOException {
        send(response, request, "/welcome/" + step.id());
    }

    /** To a page of this application: {@code target} is its path, without the application's in front. */
    private static void send(HttpServletResponse response, HttpServletRequest request, String target)
            throws java.io.IOException {
        if (request.getHeader("HX-Request") != null) {
            response.setHeader("HX-Redirect", request.getContextPath() + target);
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return;
        }
        app.myono.security.Redirects.TO_THIS_SITE.sendRedirect(request, response, target);
    }
}
