package app.myono;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import app.myono.model.AccountStatus;
import app.myono.model.PlanInForce;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserPrincipal;
import app.myono.service.AthletePlans;

/**
 * Le pagine «Utenti» e «App» sulla catena vera, con i filtri di Spring (DECISIONI 2026-11-21 (8), regole 9 e 10;
 * 2026-11-22 (10), punto 7): per chi non è admin ogni rotta sotto {@code /admin/} è un indirizzo che non c'è, per chi non
 * ha fatto l'accesso il rimando all'accesso; un admin non cambia l'altro admin; un cambio di piano scrive il piano, il
 * registro, e vale subito.
 *
 * <p>Un contesto suo, perché {@code ADMIN_ACCOUNTS} è una proprietà dell'avvio: le due email qui sotto, e nessun'altra.
 */
@SpringBootTest(properties = "app.admin-accounts=it-admin-uno@admin.test,it-admin-due@admin.test")
@AutoConfigureMockMvc
@RequiresDocker
class TheAdminPagesIT extends DatabaseIntegrationTestBase {

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AthletePlans plans;

    private UUID me;
    private UUID other;
    private UUID athlete;
    private UUID waiting;

    @BeforeEach
    void fourAccounts() {
        me = account("it-admin-uno@admin.test", "Luca Admin", "ACTIVE");
        other = account("it-admin-due@admin.test", "Davide Admin", "ACTIVE");
        athlete = account(null, "Giulia Atleta", "ACTIVE");
        waiting = account(null, "Paolo Attesa", "PENDING");
    }

    @AfterEach
    void gone() {
        for (UUID id : new UUID[] {me, other, athlete, waiting}) {
            jdbc.update("DELETE FROM users WHERE id = ?", id);
        }
    }

    private UUID account(String email, String name, String status) {
        UUID id = ItUsers.insert(jdbc, "admin-pages");
        jdbc.update("UPDATE users SET display_name = ?, account_status = ?, onboarding_done_at = now(),"
                + " email = COALESCE(?, email) WHERE id = ?", name, status, email, id);
        return id;
    }

    private CurrentUserPrincipal who(UUID id) {
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, id);
        return new CurrentUserPrincipal(new CurrentUser(id, email, "Atleta", Role.USER), "x", AccountStatus.ACTIVE);
    }

    @Test
    @DisplayName("chi non è admin trova «Non trovato» su ogni rotta, come un indirizzo che non c'è; un anonimo l'accesso")
    void forEverybodyElseThePagesDoNotExist() throws Exception {
        CurrentUserPrincipal plain = who(athlete);
        mvc.perform(get("/non-esiste").with(user(plain))).andExpect(status().isNotFound()).andExpect(view().name("error/404"));
        for (String path : new String[] {"/admin/utenti", "/admin/app", "/admin/app?giorni=7", "/admin/qualcosa"}) {
            mvc.perform(get(path).with(user(plain))).andExpect(status().isNotFound()).andExpect(view().name("error/404"));
        }
        mvc.perform(post("/admin/utenti/{id}/piano", athlete).param("piano", "PREMIUM").with(user(plain)).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(post("/admin/utenti/{id}/attiva", waiting).with(user(plain)).with(csrf()))
                .andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, athlete)).isEqualTo("FREE");
        assertThat(jdbc.queryForObject("SELECT account_status FROM users WHERE id = ?", String.class, waiting))
                .isEqualTo("PENDING");

        mvc.perform(get("/admin/utenti")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/admin/app")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));

        String page = mvc.perform(get("/profile").with(user(plain))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(page).as("il cassetto di un atleta non ha le voci").doesNotContain("/admin/utenti");
    }

    @Test
    @DisplayName("un admin vede le due pagine, senza cache, e le voci nel cassetto")
    void anAdminSeesThem() throws Exception {
        CurrentUserPrincipal admin = who(me);
        String users = mvc.perform(get("/admin/utenti").with(user(admin))).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsString();
        assertThat(users).as("la pagina intera, non fermata a metà").contains("</main>", "/js/app-")
                .contains("Luca Admin", "Davide Admin", "Giulia Atleta", "Paolo Attesa")
                .contains("/admin/utenti/" + waiting + "/attiva")
                .as("la riga dell'altro admin non apre il foglio").doesNotContain("piano=" + other);
        String sheet = mvc.perform(get("/admin/utenti").param("piano", athlete.toString()).with(user(admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(sheet).contains("id=\"piano\"", "/admin/utenti/" + athlete + "/piano", "value=\"PREMIUM\"", "/js/app-")
                .as("«Senza limiti» è solo per sé").doesNotContain("value=\"UNLIMITED\"");
        String mine = mvc.perform(get("/admin/utenti").param("piano", me.toString()).with(user(admin)))
                .andReturn().getResponse().getContentAsString();
        assertThat(mine).contains("value=\"UNLIMITED\"");
        String app = mvc.perform(get("/admin/app").param("giorni", "90").with(user(admin))).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store")).andReturn().getResponse().getContentAsString();
        assertThat(app).contains("</main>", "/js/app-", "zone-list");
        mvc.perform(get("/admin/app").param("giorni", "boh").with(user(admin))).andExpect(status().isOk());
        String drawer = mvc.perform(get("/profile").with(user(admin))).andReturn().getResponse().getContentAsString();
        assertThat(drawer).contains("/admin/utenti", "/admin/app");
    }

    @Test
    @DisplayName("un admin non cambia il piano né lo stato dell'altro admin: il server rifiuta, non solo il bottone")
    void theOtherAdminIsRefused() throws Exception {
        CurrentUserPrincipal admin = who(me);
        mvc.perform(post("/admin/utenti/{id}/piano", other).param("piano", "FREE").with(user(admin)).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/utenti/{id}/piano", other).param("piano", "UNLIMITED").with(user(admin)).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/utenti/{id}/attiva", other).with(user(admin)).with(csrf()))
                .andExpect(status().isForbidden());
        assertThat(jdbc.queryForMap("SELECT plan, admin_lives_plan, plan_since FROM users WHERE id = ?", other))
                .containsEntry("plan", "FREE").containsEntry("admin_lives_plan", false).containsEntry("plan_since", null);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM account_changes WHERE user_id = ?", Integer.class, other))
                .isZero();
    }

    @Test
    @DisplayName("il piano di un atleta: scritto con il suo giorno, una riga nel registro, e vale subito")
    void aPlanChangeIsWrittenRecordedAndLive() throws Exception {
        assertThat(plans.of(athlete)).as("letto, e tenuto in memoria").isEqualTo(PlanInForce.FREE);
        CurrentUserPrincipal admin = who(me);
        mvc.perform(post("/admin/utenti/{id}/piano", athlete).param("piano", "PREMIUM").with(user(admin)).with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/admin/utenti?p=0"));

        Map<String, Object> row = jdbc.queryForMap("SELECT plan, plan_since FROM users WHERE id = ?", athlete);
        assertThat(row.get("plan")).isEqualTo("PREMIUM");
        assertThat(row.get("plan_since")).isNotNull();
        assertThat(jdbc.queryForMap("SELECT actor_id, what, before_value, after_value FROM account_changes WHERE user_id = ?",
                athlete)).containsEntry("actor_id", me).containsEntry("what", "PLAN")
                .containsEntry("before_value", "FREE").containsEntry("after_value", "PREMIUM");
        assertThat(plans.of(athlete)).as("senza aspettare i dieci minuti della cache").isEqualTo(PlanInForce.PREMIUM);

        mvc.perform(post("/admin/utenti/{id}/piano", athlete).param("piano", "PAID").with(user(admin)).with(csrf()))
                .andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, athlete)).isEqualTo("PREMIUM");
    }

    @Test
    @DisplayName("per sé: un piano lo vive com'è, «Senza limiti» lo riporta senza tetti")
    void mineToo() throws Exception {
        CurrentUserPrincipal admin = who(me);
        mvc.perform(post("/admin/utenti/{id}/piano", me).param("piano", "PRO").with(user(admin)).with(csrf()))
                .andExpect(status().is3xxRedirection());
        assertThat(plans.of(me)).isEqualTo(PlanInForce.PRO);
        mvc.perform(post("/admin/utenti/{id}/piano", me).param("piano", "UNLIMITED").with(user(admin)).with(csrf()))
                .andExpect(status().is3xxRedirection());
        assertThat(plans.of(me)).isEqualTo(PlanInForce.UNLIMITED);
        assertThat(jdbc.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, me))
                .as("il piano salvato resta per la prossima volta").isEqualTo("PRO");
    }

    @Test
    @DisplayName("«Attiva» porta un account in attesa ad attivo, una volta, con la sua riga")
    void activation() throws Exception {
        CurrentUserPrincipal admin = who(me);
        mvc.perform(post("/admin/utenti/{id}/attiva", waiting).with(user(admin)).with(csrf()))
                .andExpect(status().is3xxRedirection());
        mvc.perform(post("/admin/utenti/{id}/attiva", waiting).with(user(admin)).with(csrf()))
                .andExpect(status().is3xxRedirection());
        assertThat(jdbc.queryForObject("SELECT account_status FROM users WHERE id = ?", String.class, waiting))
                .isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM account_changes WHERE user_id = ? AND what = 'STATUS'",
                Integer.class, waiting)).as("il doppio tocco non scrive due righe").isEqualTo(1);
    }
}
