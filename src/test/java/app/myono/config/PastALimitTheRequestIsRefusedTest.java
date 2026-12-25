package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import jakarta.servlet.FilterChain;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import app.myono.model.AccountStatus;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserPrincipal;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/**
 * Il conto delle richieste di un atleta con il rifiuto acceso (22/11, Luca: *«Ok metti quelli»*, DA-FARE §96): oltre un
 * tetto la richiesta non arriva all'applicazione, risponde 429 con fra quanti secondi riprovare, e non resta in volo; sotto i
 * tetti passa tutto; a una pagina aperta la risposta si ricarica da sola. L'uscita non arriva al filtro: lo prova
 * {@code TheRequestBudgetSitsAfterSignInIT} sull'ordine vero della catena.
 */
class PastALimitTheRequestIsRefusedTest {

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final AthleteRequestBudget budget = new AthleteRequestBudget(now::get, true);
    private final ListAppender<ILoggingEvent> lines = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(AthleteRequestBudget.class);
    private final UUID athlete = UUID.randomUUID();

    @BeforeEach
    void signIn() {
        lines.start();
        logger.addAppender(lines);
        CurrentUserPrincipal principal = new CurrentUserPrincipal(
                new CurrentUser(athlete, "atleta@example.test", "Atleta", Role.USER), "x", AccountStatus.ACTIVE);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
    }

    @AfterEach
    void forget() {
        logger.detachAppender(lines);
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("la sessantunesima in dieci secondi: 429, Retry-After con il resto della finestra, e l'app non la vede")
    void theSixtyFirstInTenSecondsIsRefused() throws Exception {
        AtomicInteger served = new AtomicInteger();
        for (int i = 0; i < AthleteRequestBudget.PER_TEN_SECONDS; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            budget.doFilter(new MockHttpServletRequest("GET", "/dashboard"), response, (req, res) -> served.incrementAndGet());
            assertThat(response.getStatus()).isEqualTo(200);
        }
        now.addAndGet(3_000);

        MockHttpServletResponse refused = new MockHttpServletResponse();
        budget.doFilter(new MockHttpServletRequest("GET", "/dashboard"), refused, (req, res) -> served.incrementAndGet());

        assertThat(served.get()).isEqualTo(AthleteRequestBudget.PER_TEN_SECONDS);
        assertThat(refused.getStatus()).isEqualTo(429);
        assertThat(refused.getHeader("Retry-After")).as("i sette secondi che restano alla finestra").isEqualTo("7");
        assertThat(refused.getContentAsString()).isEqualTo(AthleteRequestBudget.REFUSAL);
        assertThat(lines.list).anySatisfy(line -> assertThat(line.getFormattedMessage())
                .contains("refused, past ten seconds: 61 of 60"));

        now.addAndGet(7_000);
        MockHttpServletResponse again = new MockHttpServletResponse();
        budget.doFilter(new MockHttpServletRequest("GET", "/dashboard"), again, (req, res) -> served.incrementAndGet());
        assertThat(again.getStatus()).as("finita la finestra si riparte").isEqualTo(200);
    }

    @Test
    @DisplayName("quella oltre il tetto in volo: 429 fra due secondi, non resta in volo, e le altre passano")
    void theOnePastTheCeilingInFlightIsRefused() throws Exception {
        List<Integer> statuses = new ArrayList<>();
        budget.doFilter(new MockHttpServletRequest("GET", "/dashboard"), new MockHttpServletResponse(),
                nested(AthleteRequestBudget.IN_FLIGHT + 1, statuses));

        assertThat(statuses).as("la più interna").containsExactly(429);
        assertThat(budget.inFlight(athlete)).as("finite, nessuna resta in volo").isZero();
    }

    /** «Seguiti» asks for a face per person, thirty at once: a refused one would stay a broken picture (25/12). */
    @Test
    @DisplayName("i volti delle persone non occupano posti in volo: oltre il tetto si vedono lo stesso")
    void theFacesTakeNoPlace() throws Exception {
        List<Integer> statuses = new ArrayList<>();
        FilterChain faces = (req, res) -> {
            for (int i = 0; i < 2; i++) {
                MockHttpServletResponse face = new MockHttpServletResponse();
                budget.doFilter(new MockHttpServletRequest("GET", "/persone/p/abc123/foto"), face,
                        (inner, answered) -> assertThat(budget.inFlight(athlete)).isEqualTo(AthleteRequestBudget.IN_FLIGHT));
                statuses.add(face.getStatus());
            }
        };
        for (int i = 0; i < AthleteRequestBudget.IN_FLIGHT; i++) {
            FilterChain inside = faces;
            faces = (req, res) -> budget.doFilter(new MockHttpServletRequest("GET", "/dashboard"),
                    new MockHttpServletResponse(), inside);
        }
        faces.doFilter(null, null);

        assertThat(statuses).containsExactly(200, 200);
        assertThat(budget.inFlight(athlete)).as("e uscendo non liberano un posto non loro").isZero();
    }

    @Test
    @DisplayName("la novecentounesima scrittura dell'ora: 429 fino alla fine dell'ora; le letture passano")
    void theWritesOfTheHour() throws Exception {
        MockHttpServletResponse last = null;
        for (int i = 0; i <= AthleteRequestBudget.WRITES_PER_HOUR; i++) {
            now.addAndGet(3_000);
            last = new MockHttpServletResponse();
            budget.doFilter(new MockHttpServletRequest("POST", "/sessions/x/sets"), last, (req, res) -> { });
        }
        assertThat(last.getStatus()).isEqualTo(429);
        assertThat(Long.parseLong(last.getHeader("Retry-After"))).as("il quarto d'ora che resta all'ora")
                .isBetween(890L, 900L);

        MockHttpServletResponse read = new MockHttpServletResponse();
        budget.doFilter(new MockHttpServletRequest("GET", "/dashboard"), read, (req, res) -> { });
        assertThat(read.getStatus()).as("una lettura non è una scrittura").isEqualTo(200);
    }

    @Test
    @DisplayName("una pagina aperta: una pagina che si ricarica da sola; dopo un invio la Home; htmx e script una riga")
    void anOpenedPageReloadsByItself() throws Exception {
        for (int i = 0; i < AthleteRequestBudget.PER_TEN_SECONDS; i++) {
            budget.doFilter(new MockHttpServletRequest("GET", "/dashboard"), new MockHttpServletResponse(), (req, res) -> { });
        }
        MockHttpServletRequest page = new MockHttpServletRequest("GET", "/planned");
        page.setQueryString("seduta=1&x=\"><b>");
        page.addHeader("Accept", "text/html,application/xhtml+xml");
        page.addPreferredLocale(java.util.Locale.ITALIAN);
        MockHttpServletResponse opened = new MockHttpServletResponse();
        budget.doFilter(page, opened, (req, res) -> { });
        assertThat(opened.getStatus()).isEqualTo(429);
        assertThat(opened.getContentType()).startsWith("text/html");
        assertThat(opened.getHeader("Refresh")).as("si ricarica da sola, la stessa pagina, finita l'attesa").isEqualTo("10");
        assertThat(opened.getContentAsString()).isEqualTo(AthleteRequestBudget.PAGE_IT_READ)
                .contains("<link rel=\"stylesheet\" href=\"/css/app.css\">").contains("Un attimo di pausa")
                .as("niente di quello che arriva nell'indirizzo finisce nella pagina").doesNotContain("seduta");

        MockHttpServletRequest sent = new MockHttpServletRequest("POST", "/planned/1");
        sent.addHeader("Accept", "text/html");
        sent.addPreferredLocale(java.util.Locale.ENGLISH);
        MockHttpServletResponse afterASend = new MockHttpServletResponse();
        budget.doFilter(sent, afterASend, (req, res) -> { });
        assertThat(afterASend.getHeader("Refresh")).as("un invio non si ricarica: la Home").isEqualTo("5;url=/dashboard");
        assertThat(afterASend.getContentAsString()).isEqualTo(AthleteRequestBudget.PAGE_EN_SENT);

        MockHttpServletRequest htmx = new MockHttpServletRequest("GET", "/dashboard/box");
        htmx.addHeader("Accept", "text/html");
        htmx.addHeader("HX-Request", "true");
        MockHttpServletResponse swapped = new MockHttpServletResponse();
        budget.doFilter(htmx, swapped, (req, res) -> { });
        assertThat(swapped.getContentType()).startsWith("text/plain");
        assertThat(swapped.getContentAsString()).isEqualTo(AthleteRequestBudget.REFUSAL);
    }

    @Test
    @DisplayName("il riepilogo dell'ora dice che rifiuta, e quante")
    void theSummarySaysRefused() throws Exception {
        for (int i = 0; i < AthleteRequestBudget.PER_TEN_SECONDS + 3; i++) {
            budget.doFilter(new MockHttpServletRequest("GET", "/dashboard"), new MockHttpServletResponse(), (req, res) -> { });
        }
        budget.summarise();
        assertThat(lines.list.get(lines.list.size() - 1).getFormattedMessage())
                .startsWith("Request budget (refusing), last hour").endsWith("3 requests refused");
    }

    /** Una catena che apre la richiesta dopo dentro a questa, fino a {@code depth}: tutte in volo insieme. */
    private FilterChain nested(int depth, List<Integer> refusedStatuses) {
        return (req, res) -> {
            if (depth > 1) {
                MockHttpServletResponse inner = new MockHttpServletResponse();
                budget.doFilter(new MockHttpServletRequest("GET", "/dashboard/box"), inner,
                        nested(depth - 1, refusedStatuses));
                if (inner.getStatus() != 200) {
                    refusedStatuses.add(inner.getStatus());
                }
            }
        };
    }
}
