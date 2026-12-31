package app.myono;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import app.myono.model.Accent;
import app.myono.model.AccountStatus;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserPrincipal;
import app.myono.service.UserService;

/**
 * Who signs up enters at once, up to the day's ceiling, and an admin sees them until «OK, li ho visti» (31/12). The same
 * properties as {@link TheAdminPagesIT}, so the two share one context: a ceiling of two.
 */
@SpringBootTest(properties = {"app.admin-accounts=it-admin-uno@admin.test,it-admin-due@admin.test",
        "app.signup.daily-active-limit=2"})
@AutoConfigureMockMvc
@RequiresDocker
class SignUpsActivateThemselvesIT extends DatabaseIntegrationTestBase {

    private static final String TAG = "@si-attiva.test";

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserService users;

    @BeforeEach
    @AfterEach
    void nobody() {
        jdbc.update("DELETE FROM users WHERE email LIKE ? OR email LIKE '%@admin.test'", "%" + TAG);
        jdbc.update("DELETE FROM signup_days");
    }

    private UserService.Created signUp(String email) {
        return users.createAccount(email, "{noop}x", "Giulia R.", Instant.now(), Accent.DEFAULT, LocalDate.of(1990, 1, 1));
    }

    private int taken() {
        return jdbc.queryForObject("SELECT COALESCE(sum(activated), 0) FROM signup_days", Integer.class);
    }

    @Test
    @DisplayName("i primi due della giornata entrano subito, il terzo resta in attesa; un'email già presa non spende il posto, un account eliminato non lo ridà")
    void upToTheCeiling() {
        assertThat(signUp("uno" + TAG).status()).isEqualTo(AccountStatus.ACTIVE);
        assertThatThrownBy(() -> signUp("uno" + TAG))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(taken()).isEqualTo(1);
        UserService.Created second = signUp("due" + TAG);
        assertThat(second.status()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(jdbc.queryForObject("SELECT account_status FROM users WHERE id = ?", String.class, second.id()))
                .isEqualTo("ACTIVE");
        jdbc.update("DELETE FROM users WHERE id = ?", second.id());
        assertThat(signUp("tre" + TAG).status()).isEqualTo(AccountStatus.PENDING);
    }

    @Test
    @DisplayName("un'email dell'elenco degli admin non si attiva mai da sola, comunque sia scritta, e non spende il posto")
    void anAdminsAddressWaits() {
        assertThat(signUp("IT-Admin-Uno@admin.test").status()).isEqualTo(AccountStatus.PENDING);
        assertThat(taken()).isZero();
    }

    @Test
    @DisplayName("otto iscrizioni insieme: due posti, due attivi")
    void atOnce() throws Exception {
        List<Callable<UserService.Created>> all = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String email = "insieme" + i + TAG;
            all.add(() -> signUp(email));
        }
        int active = 0;
        try (var pool = Executors.newFixedThreadPool(8)) {
            for (Future<UserService.Created> one : pool.invokeAll(all)) {
                active += one.get().status() == AccountStatus.ACTIVE ? 1 : 0;
            }
        }
        assertThat(active).isEqualTo(2);
    }

    private CurrentUserPrincipal admin(String email) {
        UUID id = ItUsers.insert(jdbc, "chi-si-iscrive");
        jdbc.update("UPDATE users SET email = ?, account_status = 'ACTIVE', onboarding_done_at = now() WHERE id = ?", email, id);
        return new CurrentUserPrincipal(new CurrentUser(id, email, "Admin", Role.USER), "x", AccountStatus.ACTIVE);
    }

    private String page(String path, CurrentUserPrincipal who) throws Exception {
        String page = mvc.perform(get(path).with(user(who))).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString();
        assertThat(page).as("la pagina intera").contains("/js/app-");
        return page;
    }

    @Test
    @DisplayName("il pallino, l'avviso in chat e «Nuovi utenti» restano fino a «OK», per ogni admin il suo; chi si iscrive nel frattempo resta nuovo")
    void untilOk() throws Exception {
        CurrentUserPrincipal me = admin("it-admin-uno@admin.test");
        CurrentUserPrincipal other = admin("it-admin-due@admin.test");
        CurrentUserPrincipal athlete = admin("atleta" + TAG);
        // Other classes leave athletes signed up in 2098 in the shared database: they would be new for ever.
        jdbc.update("UPDATE users SET created_at = LEAST(created_at, now()), users_seen_until = now()");
        assertThat(page("/chat", me)).doesNotContain("menu-new-dot", "chat-new-users");

        UUID giulia = signUp("giulia" + TAG).id();
        jdbc.update("UPDATE users SET signup_phone = 'IPHONE', display_name = 'Giulia <b>R.' WHERE id = ?", giulia);

        assertThat(page("/chat", me)).contains("menu-new-dot", "menu-new-count", "chat-new-users",
                        "Un nuovo utente. Ultima iscrizione: Giulia &lt;b&gt;R., con iPhone.")
                .doesNotContain("Giulia <b>R.");
        assertThat(page("/chat", athlete)).as("un atleta non vede chi si iscrive")
                .doesNotContain("menu-new-dot", "chat-new-users", "Giulia");
        String list = page("/admin/utenti", me);
        assertThat(list).contains("name=\"fino\"", "piano=" + giulia);
        String until = list.replaceAll("(?s).*name=\"fino\" value=\"([^\"]+)\".*", "$1");
        assertThat(page("/admin/utenti", me)).as("aprire la pagina non basta").contains("name=\"fino\"");
        assertThat(page("/admin/utenti?q=giulia", me)).as("fra i trovati niente OK").doesNotContain("name=\"fino\"");

        signUp("dopo" + TAG);
        mvc.perform(post("/admin/utenti/visti").param("fino", until).with(user(me)).with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/admin/utenti"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users u, users m WHERE m.id = ? AND u.id <> m.id"
                + " AND u.created_at > m.users_seen_until", Integer.class, me.userId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users u, users m WHERE m.id = ? AND u.id <> m.id"
                + " AND u.created_at > m.users_seen_until", Integer.class, other.userId())).isEqualTo(2);

        mvc.perform(post("/admin/utenti/visti").param("fino", "ieri").with(user(me)).with(csrf()))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/admin/utenti/visti").param("fino", until).with(user(athlete)).with(csrf()))
                .andExpect(status().isNotFound());
    }
}
