package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.model.AccountStatus;
import app.hybrx.model.Role;
import app.hybrx.model.UserAccount;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserPrincipal;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Scan S-042: quante query costa aprire la home, misurato e non stimato.
 *
 * <p>Il registro diceva 60-90 contando i punti del codice che toccano un repository - un conto fatto
 * leggendo, non eseguendo. Qui ogni istruzione che arriva al driver passa da un contatore attaccato
 * alla connessione, su PostgreSQL vero, con la pagina resa dalla catena vera di Spring MVC. La prima
 * apertura riempie le cache, la seconda è quella che un atleta paga ogni volta: tutte e due si
 * stampano, e la soglia è fissata sulla seconda.
 *
 * <p>Chiesto così: <i>«misura, e decidiamo»</i>. Il primo numero visto in CI è stato 64 alla prima
 * apertura e 53 alla seconda - lo scan ne stimava 60-90 leggendo il codice. La soglia è 60: una
 * regressione non passa, e un'ottimizzazione si vede abbassandola.
 */
@SpringBootTest
@AutoConfigureMockMvc
@RequiresDocker
class TheHomeCountsItsQueriesIT extends DatabaseIntegrationTestBase {

    /** Ogni prepareStatement, createStatement e prepareCall che raggiunge il driver. */
    static final AtomicInteger STATEMENTS = new AtomicInteger();

    @TestConfiguration
    static class CountingDataSource {
        @Bean
        static BeanPostProcessor countStatements() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    return bean instanceof DataSource source ? counting(source) : bean;
                }
            };
        }

        private static DataSource counting(DataSource target) {
            return (DataSource) Proxy.newProxyInstance(DataSource.class.getClassLoader(),
                    new Class<?>[] {DataSource.class}, (proxy, method, args) -> {
                        Object result = invoke(target, method, args);
                        return result instanceof Connection connection ? counting(connection) : result;
                    });
        }

        private static Connection counting(Connection target) {
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                    new Class<?>[] {Connection.class}, (proxy, method, args) -> {
                        String name = method.getName();
                        if (name.equals("prepareStatement") || name.equals("createStatement")
                                || name.equals("prepareCall")) {
                            STATEMENTS.incrementAndGet();
                        }
                        return invoke(target, method, args);
                    });
        }

        private static Object invoke(Object target, java.lang.reflect.Method method, Object[] args)
                throws Throwable {
            try {
                return method.invoke(target, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
    }

    @Autowired private MockMvc mvc;
    @Autowired private UserAccountRepository users;
    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("la home si apre con un numero di query misurato, e sotto la soglia")
    void theHomeIsCounted() throws Exception {
        CurrentUserPrincipal athlete = anAthleteWhoTrains();

        STATEMENTS.set(0);
        mvc.perform(get("/dashboard").with(user(athlete))).andExpect(status().isOk());
        int first = STATEMENTS.getAndSet(0);
        mvc.perform(get("/dashboard").with(user(athlete))).andExpect(status().isOk());
        int second = STATEMENTS.get();

        // Stampato apposta: e' il numero che si legge nel log della CI per decidere.
        System.out.println("S-042 home statements: first=" + first + " second=" + second);
        // Misurato in CI il 23/09: first=64, second=53. La soglia e' quel numero piu' un margine per
        // un blocco nuovo della home: chi la supera o toglie query o alza qui, dicendo perche'.
        assertThat(second).as("query della seconda apertura della home").isLessThanOrEqualTo(60);
    }

    /** Un atleta attivo con qualche allenamento negli ultimi giorni, come la home di tutti i giorni. */
    private CurrentUserPrincipal anAthleteWhoTrains() {
        UUID id = UUID.randomUUID();
        String email = id + "@example.com";
        UserAccount account = new UserAccount(id, email, "unused-test-hash", "Test athlete", Instant.now());
        account.setBirthDate(LocalDate.of(1990, 1, 1));
        account.setAccountStatus(AccountStatus.ACTIVE);
        account.markOnboardingDone();
        account.setTimeZone("Europe/Rome");
        users.saveAndFlush(account);
        for (int day = 0; day < 5; day++) {
            jdbc.update("""
                    INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type,
                                            duration_s, distance_m)
                    VALUES (?, ?, 'STRAVA', ?, ?, 'RUNNING', 1800, 5000)
                    """, UUID.randomUUID(), id, UUID.randomUUID().toString(),
                    Timestamp.from(Instant.now().minus(day, ChronoUnit.DAYS)));
        }
        return new CurrentUserPrincipal(new CurrentUser(id, email, "Test athlete", Role.USER),
                "unused-test-hash", true);
    }
}
