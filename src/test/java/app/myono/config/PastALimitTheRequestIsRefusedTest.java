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
 * tetti passa tutto; l'uscita passa sempre.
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
    @DisplayName("la tredicesima in volo: 429 fra due secondi, non resta in volo, e le dodici passano")
    void theThirteenthInFlightIsRefused() throws Exception {
        List<Integer> statuses = new ArrayList<>();
        budget.doFilter(new MockHttpServletRequest("GET", "/dashboard"), new MockHttpServletResponse(),
                nested(AthleteRequestBudget.IN_FLIGHT + 1, statuses));

        assertThat(statuses).as("la più interna, la tredicesima").containsExactly(429);
        assertThat(budget.inFlight(athlete)).as("finite, nessuna resta in volo").isZero();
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
    @DisplayName("l'uscita passa sempre, anche oltre un tetto")
    void signingOutIsNeverRefused() throws Exception {
        for (int i = 0; i <= AthleteRequestBudget.PER_TEN_SECONDS; i++) {
            budget.doFilter(new MockHttpServletRequest("GET", "/dashboard"), new MockHttpServletResponse(), (req, res) -> { });
        }
        AtomicInteger out = new AtomicInteger();
        MockHttpServletResponse response = new MockHttpServletResponse();
        budget.doFilter(new MockHttpServletRequest("POST", "/logout"), response, (req, res) -> out.incrementAndGet());
        assertThat(out.get()).isEqualTo(1);
        assertThat(response.getStatus()).isEqualTo(200);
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
