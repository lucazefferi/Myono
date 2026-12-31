package app.myono;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.List;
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
@SpringBootTest(properties = {"app.admin-accounts=it-admin-uno@admin.test,it-admin-due@admin.test",
        "app.signup.daily-active-limit=2"})
@AutoConfigureMockMvc
@RequiresDocker
class TheAdminPagesIT extends DatabaseIntegrationTestBase {

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AthletePlans plans;
    @Autowired private org.springframework.security.core.session.SessionRegistry sessionRegistry;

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
        // Già visti: i nuovi utenti hanno le loro prove (SignUpsActivateThemselvesIT).
        jdbc.update("UPDATE users SET created_at = LEAST(created_at, now()), users_seen_until = now()");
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
        for (String path : new String[] {"/admin/utenti", "/admin/app", "/admin/app?giorni=7", "/admin/costi",
                "/admin/costi?vista=tutto", "/admin/qualcosa"}) {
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
        mvc.perform(get("/admin/costi")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));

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
        assertThat(sheet).contains("id=\"piano-" + athlete + "\"", "/admin/utenti/" + athlete + "/piano", "value=\"PRO\"", "/js/app-")
                .as("«Senza limiti» è solo per sé").doesNotContain("value=\"UNLIMITED\"")
                .as("il Premium non c'è più (24/11)").doesNotContain("value=\"PREMIUM\"");
        String mine = mvc.perform(get("/admin/utenti").param("piano", me.toString()).with(user(admin)))
                .andReturn().getResponse().getContentAsString();
        assertThat(mine).contains("value=\"UNLIMITED\"");
        String app = mvc.perform(get("/admin/app").param("giorni", "90").with(user(admin))).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store")).andReturn().getResponse().getContentAsString();
        assertThat(app).contains("</main>", "/js/app-", "zone-list");
        // Luca, 22/11: la barra in basso non serve sulle pagine degli admin, e lì si fermava a metà schermo.
        assertThat(users).as("«Utenti» senza la barra in basso").doesNotContain("class=\"bottom-bar\"")
                .doesNotContain("id=\"actions-bar\"");
        assertThat(app).as("«App» senza la barra in basso").doesNotContain("class=\"bottom-bar\"")
                .doesNotContain("id=\"actions-bar\"");
        mvc.perform(get("/admin/app").param("giorni", "boh").with(user(admin))).andExpect(status().isOk());
        // «Costi» (01/12): ogni periodo, e uno che non c'è, è la pagina intera e senza cache, senza la barra in basso.
        for (String range : new String[] {"g", "s", "m", "tutto", "boh"}) {
            String costs = mvc.perform(get("/admin/costi").param("vista", range).with(user(admin)))
                    .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                    .andReturn().getResponse().getContentAsString();
            assertThat(costs).as("«Costi» " + range).contains("</main>", "/js/app-", "id=\"andamento\"")
                    .doesNotContain("class=\"bottom-bar\"");
        }
        String drawer = mvc.perform(get("/profile").with(user(admin))).andReturn().getResponse().getContentAsString();
        assertThat(drawer).contains("/admin/utenti", "/admin/app", "/admin/costi").as("le altre pagine la tengono")
                .contains("class=\"bottom-bar\"");
    }

    /**
     * The sheet left in the page belongs to one person (28/12: «apre sempre info dello stesso dopo averne aperto uno»): every
     * other row names a sheet the page does not hold, so the script follows its link instead of opening the wrong one.
     */
    @Test
    @DisplayName("con il foglio di un atleta nella pagina, la riga di un altro chiede il suo e non riapre quello")
    void anotherRowNeverReopensTheSheetInThePage() throws Exception {
        String page = mvc.perform(get("/admin/utenti").param("piano", athlete.toString()).with(user(who(me))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(page).as("i due fogli dell'atleta aperto")
                .contains("id=\"piano-" + athlete + "\"", "id=\"elimina-" + athlete + "\"")
                .as("la sua riga li riapre senza ricaricare")
                .contains("data-sheet-open=\"piano-" + athlete + "\"", "data-sheet-open=\"elimina-" + athlete + "\"")
                .as("le altre righe chiamano il loro")
                .contains("data-sheet-open=\"piano-" + me + "\"", "data-sheet-open=\"elimina-" + waiting + "\"")
                .as("che nella pagina non c'è: il tocco segue il collegamento")
                .doesNotContain("id=\"piano-" + me + "\"", "id=\"elimina-" + waiting + "\"");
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

    /**
     * La ricerca sulla catena vera (Luca, 22/11): il campo, i trovati, e la ricerca che viaggia con ogni collegamento e
     * modulo della pagina, e con il ritorno dopo un cambio - o aprire una riga trovata riportava all'elenco intero. Il
     * {@code +} di un'email arriva come {@code +}, non come uno spazio.
     */
    @Test
    @DisplayName("la ricerca: trova per nome, la tengono i fogli, il pager e il ritorno dopo un cambio; un + resta un +")
    void theSearchTravels() throws Exception {
        CurrentUserPrincipal admin = who(me);
        String page = mvc.perform(get("/admin/utenti").param("q", "  atleta   GIULIA ").with(user(admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(page).contains("name=\"q\"", "value=\"atleta GIULIA\"", "Giulia Atleta")
                .as("chi non ha quelle parole non c'è").doesNotContain("Paolo Attesa", "Davide Admin")
                .as("la riga apre il foglio con la ricerca")
                .contains("/admin/utenti?p=0&amp;piano=" + athlete + "&amp;q=atleta%20GIULIA#piano-" + athlete);

        String sheet = mvc.perform(get("/admin/utenti").param("q", "giulia").param("piano", athlete.toString())
                .with(user(admin))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(sheet).as("il modulo del foglio la porta").contains("name=\"q\" value=\"giulia\"")
                .as("la X torna ai trovati").contains("href=\"/admin/utenti?p=0&amp;q=giulia\"");

        mvc.perform(post("/admin/utenti/{id}/piano", athlete).param("piano", "PRO").param("q", "luca+prova@x")
                .with(user(admin)).with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/admin/utenti?p=0&q=luca%2Bprova@x"));
        String plus = mvc.perform(get("/admin/utenti").param("q", "luca+prova@x").with(user(admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(plus).contains("value=\"luca+prova@x\"");
    }

    @Test
    @DisplayName("il piano di un atleta: scritto con il suo giorno, una riga nel registro, e vale subito")
    void aPlanChangeIsWrittenRecordedAndLive() throws Exception {
        assertThat(plans.of(athlete)).as("letto, e tenuto in memoria").isEqualTo(PlanInForce.FREE);
        CurrentUserPrincipal admin = who(me);
        mvc.perform(post("/admin/utenti/{id}/piano", athlete).param("piano", "PRO").with(user(admin)).with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/admin/utenti?p=0"));

        Map<String, Object> row = jdbc.queryForMap("SELECT plan, plan_since FROM users WHERE id = ?", athlete);
        assertThat(row.get("plan")).isEqualTo("PRO");
        assertThat(row.get("plan_since")).isNotNull();
        assertThat(jdbc.queryForMap("SELECT actor_id, what, before_value, after_value FROM account_changes WHERE user_id = ?",
                athlete)).containsEntry("actor_id", me).containsEntry("what", "PLAN")
                .containsEntry("before_value", "FREE").containsEntry("after_value", "PRO");
        assertThat(plans.of(athlete)).as("senza aspettare i dieci minuti della cache").isEqualTo(PlanInForce.PRO);

        for (String gone : List.of("PAID", "PREMIUM")) {
            mvc.perform(post("/admin/utenti/{id}/piano", athlete).param("piano", gone).with(user(admin)).with(csrf()))
                    .andExpect(status().isBadRequest());
        }
        assertThat(jdbc.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, athlete)).isEqualTo("PRO");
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

    /**
     * Sotto {@code /admin/} il metodo sbagliato è «Non trovato» come il resto, per chi non è admin (revisione del 22/11): il
     * 405 arriva dalla scelta del gestore, prima del cancello, e diceva che la pagina c'è. Per un admin resta un 405.
     */
    @Test
    @DisplayName("chi non è admin trova «Non trovato» anche con il metodo sbagliato; un admin il 405")
    void theWrongMethodDoesNotTellThePageExists() throws Exception {
        CurrentUserPrincipal plain = who(athlete);
        mvc.perform(get("/admin/utenti/{id}/piano", athlete).with(user(plain)))
                .andExpect(status().isNotFound()).andExpect(view().name("error/404"));
        mvc.perform(post("/admin/utenti").with(user(plain)).with(csrf()))
                .andExpect(status().isNotFound()).andExpect(view().name("error/404"));
        mvc.perform(put("/admin/utenti").with(user(plain)).with(csrf()))
                .andExpect(status().isNotFound()).andExpect(view().name("error/404"));
        mvc.perform(put("/admin/app").with(user(plain)).with(csrf())).andExpect(status().isNotFound());

        CurrentUserPrincipal admin = who(me);
        mvc.perform(get("/admin/utenti/{id}/piano", athlete).with(user(admin))).andExpect(status().isMethodNotAllowed());
        mvc.perform(put("/admin/utenti").with(user(admin)).with(csrf())).andExpect(status().isMethodNotAllowed());
    }

    /** Un numero di pagina enorme nell'indirizzo traboccava in un OFFSET negativo: un 500 (revisione del 22/11). */
    @Test
    @DisplayName("una pagina enorme nell'indirizzo è la prima, non un 500")
    void aHugePageIsTheFirst() throws Exception {
        String page = mvc.perform(get("/admin/utenti").param("p", String.valueOf(Integer.MAX_VALUE)).with(user(who(me))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(page).contains("Giulia Atleta");
    }

    /**
     * «Gratuito» su un atleta in prova chiude la prova adesso (Luca, 22/11): prima la prova restava in vigore sopra al
     * Gratuito scelto, e la riga del registro diceva «da prova a Gratuito» per un cambio che non c'era.
     */
    @Test
    @DisplayName("«Gratuito» su un atleta in prova chiude la prova: vale subito, e il registro dice il cambio vero")
    void freeEndsTheTrial() throws Exception {
        jdbc.update("UPDATE users SET trial_ends_at = now() + interval '10 days' WHERE id = ?", athlete);
        plans.forget(athlete);
        assertThat(plans.of(athlete)).isEqualTo(PlanInForce.TRIAL);

        mvc.perform(post("/admin/utenti/{id}/piano", athlete).param("piano", "FREE").with(user(who(me))).with(csrf()))
                .andExpect(status().is3xxRedirection());

        assertThat(plans.of(athlete)).as("la prova non c'è più").isEqualTo(PlanInForce.FREE);
        assertThat(jdbc.queryForObject("SELECT trial_ends_at <= now() FROM users WHERE id = ?", Boolean.class, athlete))
                .isTrue();
        assertThat(jdbc.queryForMap("SELECT before_value, after_value FROM account_changes WHERE user_id = ?", athlete))
                .containsEntry("before_value", "TRIAL").containsEntry("after_value", "FREE");
    }

    /**
     * Un account in attesa con l'email di un admin non si attiva dalla pagina (Luca, 22/11): la registrazione non verifica
     * l'email, e uno sconosciuto registrato con quella di un admin non ancora iscritto, attivato da qui, era admin. Qui
     * l'altro admin è rimesso in attesa: prima «Attiva» lo attivava, perché un account in attesa non è admin.
     */
    @Test
    @DisplayName("«Attiva» rifiuta un account in attesa con l'email di un admin, e la riga lo dice")
    void anAdminEmailIsActivatedOnlyByHand() throws Exception {
        jdbc.update("UPDATE users SET account_status = 'PENDING' WHERE id = ?", other);
        CurrentUserPrincipal admin = who(me);
        String page = mvc.perform(get("/admin/utenti").with(user(admin))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(page).as("la riga non ha «Attiva»").doesNotContain("/admin/utenti/" + other + "/attiva")
                .contains("/admin/utenti/" + waiting + "/attiva");

        mvc.perform(post("/admin/utenti/{id}/attiva", other).with(user(admin)).with(csrf()))
                .andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT account_status FROM users WHERE id = ?", String.class, other))
                .isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM account_changes WHERE user_id = ?", Integer.class, other))
                .isZero();
    }

    /**
     * L'email di ogni utente, solo agli admin (Luca, 22/11: «nel pannello admin devi mettere anche l'email»): nella riga e nel
     * foglio, scritta con {@code th:text} - un apostrofo, che un'email può avere, esce come entità.
     */
    @Test
    @DisplayName("l'email di ogni riga e del foglio, solo all'admin, scritta come testo")
    void theEmailIsShown() throws Exception {
        String email = "giulia.o'neill-" + athlete + "@example.test";
        jdbc.update("UPDATE users SET email = ? WHERE id = ?", email, athlete);
        String escaped = email.replace("'", "&#39;");
        CurrentUserPrincipal admin = who(me);
        String page = mvc.perform(get("/admin/utenti").with(user(admin))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(page).contains(escaped).doesNotContain(email)
                .contains(jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, waiting));
        String sheet = mvc.perform(get("/admin/utenti").param("piano", athlete.toString()).with(user(admin)))
                .andReturn().getResponse().getContentAsString();
        assertThat(sheet).contains("admin-sheet-email", escaped)
                .as("la riga di pericolo in fondo, e il foglio della conferma chiuso accanto")
                .contains("is-danger", "id=\"elimina-" + athlete + "\"", "/admin/utenti/" + athlete + "/elimina");
        String mine = mvc.perform(get("/admin/utenti").param("piano", me.toString()).with(user(admin)))
                .andReturn().getResponse().getContentAsString();
        assertThat(mine).as("la propria riga non si elimina da qui").doesNotContain("/elimina\"");
    }

    /**
     * «Elimina l'account» dalla pagina (Luca, 22/11: «la possibilità di eliminare account (droppa tutti i suoi dati)»),
     * sulla catena vera: con l'email riscritta l'account se ne va con le sue righe, i suoi dispositivi ricordati e le sue
     * sessioni, e la pagina lo dice. Che non resti niente in nessuna tabella lo prova {@code ThePasswordDeletesEverythingIT}.
     */
    @Test
    @DisplayName("con l'email riscritta l'account se ne va: le righe, «Mantieni l'accesso», le sessioni")
    void anAdminDeletesAnAthlete() throws Exception {
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, athlete);
        jdbc.update("INSERT INTO persistent_logins (username, series, token, last_used) VALUES (?, ?, 't', now())",
                email, "serie-" + athlete);
        jdbc.update("INSERT INTO account_changes (id, user_id, actor_id, what, before_value, after_value)"
                + " VALUES (?, ?, ?, 'PLAN', 'FREE', 'PRO')", UUID.randomUUID(), athlete, me);
        sessionRegistry.registerNewSession("sessione-" + athlete, who(athlete));

        mvc.perform(post("/admin/utenti/{id}/elimina", athlete).param("email", " " + email.toUpperCase() + " ")
                        .param("p", "0").with(user(who(me))).with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/admin/utenti?p=0"))
                .andExpect(flash().attribute("deleted", true));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ?", Integer.class, athlete)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM account_changes WHERE user_id = ?", Integer.class, athlete))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM persistent_logins WHERE username = ?", Integer.class, email))
                .isZero();
        assertThat(sessionRegistry.getSessionInformation("sessione-" + athlete).isExpired())
                .as("la sua sessione si chiude adesso, non al giro del minuto").isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id IN (?, ?)", Integer.class, me, other))
                .isEqualTo(2);
        sessionRegistry.removeSessionInformation("sessione-" + athlete);

        String page = mvc.perform(get("/admin/utenti").with(user(who(me))).flashAttr("deleted", true))
                .andReturn().getResponse().getContentAsString();
        assertThat(page).contains("Account eliminato").doesNotContain("Giulia Atleta");
    }

    @Test
    @DisplayName("un'email sbagliata torna al foglio con la frase e quello che era scritto, e non elimina niente")
    void aWrongEmailDeletesNothing() throws Exception {
        mvc.perform(post("/admin/utenti/{id}/elimina", athlete).param("email", "qualcun-altro@example.test")
                        .param("p", "0").with(user(who(me))).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/utenti?p=0&elimina=" + athlete + "#elimina-" + athlete))
                .andExpect(flash().attribute("deleteError", "admin.delete.wrongEmail"))
                .andExpect(flash().attribute("deleteTyped", "qualcun-altro@example.test"));
        mvc.perform(post("/admin/utenti/{id}/elimina", athlete).with(user(who(me))).with(csrf()))
                .andExpect(status().is3xxRedirection());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ?", Integer.class, athlete)).isEqualTo(1);

        String sheet = mvc.perform(get("/admin/utenti").param("elimina", athlete.toString()).with(user(who(me)))
                        .flashAttr("deleteError", "admin.delete.wrongEmail")
                        .flashAttr("deleteTyped", "qualcun-altro@example.test"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(sheet).contains("id=\"elimina-" + athlete + "\"", "data-sheet-autoopen=\"1\"", "L&#39;email non è quella dell&#39;account",
                "value=\"qualcun-altro@example.test\"", "</main>");
    }

    /**
     * Chi non si elimina, e chi non elimina: sé stessi e l'altro admin sono un 403 (per il proprio account c'è «I tuoi dati»,
     * con la password), un id che non c'è un 404, chi non è admin trova «Non trovato» come ogni rotta sotto {@code /admin/},
     * e un invio senza il gettone CSRF è rifiutato prima del controller. Niente è eliminato.
     */
    @Test
    @DisplayName("sé stessi e l'altro admin: 403; un id che non c'è: 404; chi non è admin: 404; senza CSRF: 403")
    void theDeletionIsRefused() throws Exception {
        String mine = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, me);
        String others = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, other);
        String athletes = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, athlete);
        mvc.perform(post("/admin/utenti/{id}/elimina", me).param("email", mine).with(user(who(me))).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/utenti/{id}/elimina", other).param("email", others).with(user(who(me))).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/utenti/{id}/elimina", UUID.randomUUID()).param("email", athletes).with(user(who(me)))
                .with(csrf())).andExpect(status().isNotFound());
        mvc.perform(post("/admin/utenti/{id}/elimina", waiting).param("email", athletes).with(user(who(athlete)))
                .with(csrf())).andExpect(status().isNotFound()).andExpect(view().name("error/404"));
        mvc.perform(post("/admin/utenti/{id}/elimina", athlete).param("email", athletes).with(user(who(me))))
                .andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id IN (?, ?, ?, ?)", Integer.class,
                me, other, athlete, waiting)).isEqualTo(4);
    }

    /**
     * Il ritorno all'app (22/11 sera): nell'app tornare dal multitasking non ricarica la pagina, e lo script lo dice con
     * {@code POST /api/apertura}. Conta con la regola delle pagine - una volta per mezz'ora di silenzio - e scrive l'ora
     * dell'ultimo accesso; senza il gettone è rifiutato come ogni chiamata dello script.
     */
    @Test
    @DisplayName("il ritorno all'app conta un'apertura, una per silenzio, con l'ora; senza il gettone no")
    void theReturnToTheAppCounts() throws Exception {
        CurrentUserPrincipal plain = who(athlete);
        String app = "Mozilla/5.0 (iPhone; CPU iPhone OS 26_6 like Mac OS X) Mobile/15E148 MyonoApp/1";
        mvc.perform(post("/api/apertura").header("User-Agent", app).with(user(plain))).andExpect(status().isForbidden());
        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/apertura").header("User-Agent", app).with(user(plain)).with(csrf()))
                    .andExpect(status().isNoContent());
        }
        assertThat(jdbc.queryForObject("SELECT COALESCE(sum(opens), 0) FROM app_opens WHERE user_id = ?", Integer.class,
                athlete)).as("due ritorni nella stessa mezz'ora sono un'apertura").isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT last_seen_at IS NOT NULL FROM users WHERE id = ?", Boolean.class, athlete))
                .isTrue();
        assertThat(jdbc.queryForObject("SELECT last_seen_on FROM users WHERE id = ?", String.class, athlete))
                .as("e da dove: l'app su un iPhone").isEqualTo("IPHONE");
    }

    /**
     * Da dove l'ultimo accesso (Luca, 26/11: «a fianco a ognuno venga scritto da dove si collegano, se da iPhone, da
     * Android o da web app, o meglio da dove è stato fatto l'ultimo accesso»): l'app su Android apre una pagina, la riga
     * dell'atleta nella pagina «Utenti» lo dice accanto all'ora; poi lo stesso atleta dal sito, e la riga cambia.
     */
    @Test
    @DisplayName("la pagina «Utenti» dice da dove l'ultimo accesso: l'app per Android, poi il sito")
    void theLastAccessSaysWhereFrom() throws Exception {
        String android = "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 Mobile MyonoApp/1";
        mvc.perform(get("/dashboard").header("User-Agent", android).header("Sec-Fetch-Dest", "document")
                .with(user(who(athlete))));
        assertThat(jdbc.queryForObject("SELECT last_seen_on FROM users WHERE id = ?", String.class, athlete))
                .isEqualTo("ANDROID");
        String page = mvc.perform(get("/admin/utenti").with(user(who(me)))).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString();
        assertThat(page).contains("class=\"admin-device\">Android</span>");
        // I token di oggi sotto la spesa (Luca, 27/11); dal 28/11 sotto la barra di ogni periodo, su quanti: «0 / ≈102k token · 0 aperture».
        assertThat(page).as("i token di oggi sotto la barra, su quanti").containsPattern(">0 / \u2248[0-9,.]+[kM]? token \u00B7 [0-9]+ apertur[ae]</span>");

        jdbc.update("UPDATE users SET last_seen_on = 'WEB' WHERE id = ?", athlete);
        page = mvc.perform(get("/admin/utenti").with(user(who(me)))).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString();
        assertThat(page).contains("class=\"admin-device\">Web app</span>").doesNotContain(">Android</span>");
        assertThatThrownBy(() -> jdbc.update("UPDATE users SET last_seen_on = 'iPhone 16 Pro' WHERE id = ?", athlete))
                .as("una parola delle tre, non il modello del telefono").isInstanceOf(
                        org.springframework.dao.DataIntegrityViolationException.class);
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
