package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.hybrx.CountedStatements;
import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.model.AccountStatus;
import app.hybrx.model.Role;
import app.hybrx.model.UserAccount;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserPrincipal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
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
@Import(CountedStatements.class)
@RequiresDocker
class TheHomeCountsItsQueriesIT extends DatabaseIntegrationTestBase {

    @Autowired private MockMvc mvc;
    @Autowired private UserAccountRepository users;
    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("la home si apre con un numero di query misurato, e sotto la soglia")
    void theHomeIsCounted() throws Exception {
        CurrentUserPrincipal athlete = anAthleteWhoTrains();

        CountedStatements.startOnThisThread();
        mvc.perform(get("/dashboard").with(user(athlete))).andExpect(status().isOk());
        int first = CountedStatements.STATEMENTS.getAndSet(0);
        String page = mvc.perform(get("/dashboard").with(user(athlete))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        int second = CountedStatements.STATEMENTS.get();

        // E la pagina e' arrivata intera: una home che Thymeleaf ferma a meta' risponde 200 lo
        // stesso, e le query contate sarebbero quelle di mezza pagina. La riga di Strava chiude
        // <main>, lo script chiude il telaio (TheHomeRendersWholeTest fa lo stesso senza database).
        assertThat(page).as("fino all'ultima riga della home").contains("id=\"sync\"");
        assertThat(page).as("e fino allo script in fondo al telaio").containsPattern("/js/app[-\\w]*\\.js");

        // Stampato apposta: e' il numero che si legge nel log della CI per decidere.
        System.out.println("S-042 home statements: first=" + first + " second=" + second);
        // Misurato in CI il 23/09: first=64, second=53, soglia a 60. Il 25/09 (S-042) note e
        // infortuni si leggono una volta per pagina e non una per riquadro, e la carta della
        // nutrizione legge l'account una volta invece di quattro: second=44 sul banco, e la soglia
        // scende li'. Chi la supera o toglie query o la alza qui, dicendo perche'. Dal 26/09, con
        // la sola porta del cibo, 42; dal 27/09 il monitor intero e' di nuovo sulla home e legge
        // anche gli obiettivi e i sette giorni: 44 (DECISIONI 2026-09-27 (8)).
        assertThat(second).as("query della seconda apertura della home").isLessThanOrEqualTo(44);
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
                "unused-test-hash", app.hybrx.model.AccountStatus.ACTIVE);
    }
}
