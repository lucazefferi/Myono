package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
 * Il conto delle richieste di un atleta in sola misura (15/11, DA-FARE §96, e dal 22/11 con
 * {@code app.request-budget.refuse=false}): ogni richiesta passa, un tetto passato si scrive una volta per finestra, il
 * riepilogo dell'ora dice i massimi, e chi non è entrato o un file statico non contano. Il rifiuto acceso lo prova
 * {@link PastALimitTheRequestIsRefusedTest}.
 *
 * <p>Il filtro vero, con richieste finte e un orologio in mano alla prova: il posto nella catena, dopo l'accesso, lo
 * provano le IT che girano sulla catena vera (la suite intera passa da lì a ogni richiesta).
 */
class AthleteRequestBudgetTest {

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final AthleteRequestBudget budget = new AthleteRequestBudget(now::get, false);
    private final ListAppender<ILoggingEvent> lines = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(AthleteRequestBudget.class);
    private final UUID athlete = UUID.randomUUID();

    @BeforeEach
    void listen() {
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

    private static MockHttpServletRequest request(String method, String path) {
        return new MockHttpServletRequest(method, path);
    }

    private List<String> passedLines() {
        List<String> passed = new ArrayList<>();
        for (ILoggingEvent event : lines.list) {
            if (event.getFormattedMessage().contains(" past ")) {
                passed.add(event.getFormattedMessage());
            }
        }
        return passed;
    }

    @Test
    @DisplayName("trecento richieste in un minuto passano tutte; il minuto e i dieci secondi si scrivono una volta")
    void nothingIsRefusedAndEachLimitIsToldOnce() throws Exception {
        AtomicInteger served = new AtomicInteger();
        for (int i = 0; i < 300; i++) {
            budget.doFilter(request("GET", "/dashboard"), new MockHttpServletResponse(),
                    (req, res) -> served.incrementAndGet());
        }

        assertThat(served.get()).as("in misura non si rifiuta niente").isEqualTo(300);
        assertThat(passedLines()).hasSize(2);
        assertThat(passedLines()).anySatisfy(line -> assertThat(line).contains("ten seconds: 61 of 60"));
        assertThat(passedLines()).anySatisfy(line -> assertThat(line).contains("minute: 241 of 240"));
        assertThat(passedLines()).allSatisfy(line -> assertThat(line).contains(athlete.toString()));
        budget.summarise();
        assertThat(lines.list.get(lines.list.size() - 1).getFormattedMessage())
                .as("dalla sessantunesima in dieci secondi in poi, rifiutate se il tetto fosse acceso")
                .contains("limits passed 2 times").contains("240 requests would have been refused");

        // Passata la finestra, si riparte da zero, e la riga torna solo al tetto passato di nuovo.
        now.addAndGet(60_000);
        budget.doFilter(request("GET", "/dashboard"), new MockHttpServletResponse(), (req, res) -> { });
        assertThat(passedLines()).hasSize(2);
    }

    @Test
    @DisplayName("una più del tetto in volo insieme: una riga, e finite tornano a zero; le pagine in sottofondo dalla settima")
    void theRequestsInFlight() throws Exception {
        int tooMany = AthleteRequestBudget.IN_FLIGHT + 1;
        List<Integer> seen = new ArrayList<>();
        budget.doFilter(request("GET", "/dashboard"), new MockHttpServletResponse(), nested(tooMany, seen, false));
        assertThat(seen).as("le richieste in volo, una dentro l'altra").endsWith(tooMany);
        assertThat(passedLines()).singleElement().satisfies(line -> assertThat(line).contains("in flight: " + tooMany + " of " + AthleteRequestBudget.IN_FLIGHT));
        assertThat(budget.inFlight(athlete)).as("finite, nessuna resta in volo").isZero();

        now.addAndGet(60_000);
        budget.doFilter(ahead(), new MockHttpServletResponse(), nested(7, new ArrayList<>(), true));
        assertThat(passedLines()).last().satisfies(line -> assertThat(line).contains("prepared ahead in flight: 7 of 6"));
    }

    /** One athlete must not be able to hold every connection, and the others' pages with them (25/12, audit V-08). */
    @Test
    @DisplayName("il tetto in volo sta sotto le connessioni al database: una resta sempre agli altri")
    void theOthersKeepAConnection() throws Exception {
        java.util.Properties settings = new java.util.Properties();
        try (var in = getClass().getResourceAsStream("/application.properties")) {
            settings.load(in);
        }
        assertThat(AthleteRequestBudget.IN_FLIGHT)
                .isLessThan(Integer.parseInt(settings.getProperty("spring.datasource.hikari.maximum-pool-size")));
    }

    @Test
    @DisplayName("le scritture si contano a parte: la novecentounesima dell'ora si scrive")
    void theWrites() throws Exception {
        for (int i = 0; i < 901; i++) {
            // Una ogni tre secondi: né i dieci secondi né il minuto passano, l'ora sì (901 in 45 minuti).
            now.addAndGet(3_000);
            budget.doFilter(request("POST", "/sessions/x/sets"), new MockHttpServletResponse(), (req, res) -> { });
        }
        assertThat(passedLines()).singleElement().satisfies(line -> assertThat(line).contains("writes in an hour: 901"));
    }

    @Test
    @DisplayName("chi non è entrato e i file statici non contano")
    void strangersAndStaticFilesAreNotCounted() throws Exception {
        budget.doFilter(request("GET", "/css/app.css"), new MockHttpServletResponse(), nested(13, new ArrayList<>(), false));
        SecurityContextHolder.clearContext();
        for (int i = 0; i < 300; i++) {
            budget.doFilter(request("GET", "/login"), new MockHttpServletResponse(), (req, res) -> { });
        }
        assertThat(passedLines()).isEmpty();
    }

    @Test
    @DisplayName("una richiesta che solleva lascia il suo posto")
    void aFailureLeavesItsPlace() {
        assertThatThrownBy(() -> budget.doFilter(request("GET", "/dashboard"), new MockHttpServletResponse(),
                (req, res) -> {
                    throw new java.io.IOException("connessione caduta");
                })).isInstanceOf(java.io.IOException.class);
        assertThat(budget.inFlight(athlete)).isZero();
    }

    @Test
    @DisplayName("il riepilogo dell'ora dice i massimi senza nomi, e poi ricomincia")
    void theHourlySummary() throws Exception {
        budget.doFilter(request("GET", "/dashboard"), new MockHttpServletResponse(), nested(3, new ArrayList<>(), false));
        budget.summarise();
        String summary = lines.list.get(lines.list.size() - 1).getFormattedMessage();
        assertThat(summary).contains("most in flight 3").doesNotContain(athlete.toString());

        budget.summarise();
        assertThat(lines.list.get(lines.list.size() - 1).getFormattedMessage()).contains("most in flight 0");
    }

    /** Una misura che solleva non tocca la richiesta: questo filtro conta e basta (revisione del 15/11). */
    @Test
    @DisplayName("un errore della misura non diventa un 500: la richiesta passa")
    void aFailingMeasureLetsTheRequestThrough() throws Exception {
        AthleteRequestBudget broken = new AthleteRequestBudget(() -> {
            throw new IllegalStateException("orologio rotto");
        }, true);
        AtomicInteger served = new AtomicInteger();
        broken.doFilter(request("GET", "/dashboard"), new MockHttpServletResponse(), (req, res) -> served.incrementAndGet());
        assertThat(served.get()).isEqualTo(1);
        assertThat(broken.inFlight(athlete)).isZero();
    }

    private static MockHttpServletRequest ahead() {
        MockHttpServletRequest request = request("GET", "/dashboard/box");
        request.addHeader(app.myono.controller.ChatController.PREPARED_AHEAD, "1");
        return request;
    }

    /** Una catena che apre la richiesta dopo dentro a questa, fino a {@code depth}: tutte in volo insieme. */
    private FilterChain nested(int depth, List<Integer> seen, boolean prepared) {
        return (req, res) -> {
            seen.add(budget.inFlight(athlete));
            if (depth > 1) {
                MockHttpServletRequest next = prepared ? ahead() : request("GET", ((MockHttpServletRequest) req).getRequestURI());
                budget.doFilter(next, new MockHttpServletResponse(), nested(depth - 1, seen, prepared));
            }
        };
    }
}
