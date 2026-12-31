package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;

/**
 * Le query delle pagine «Utenti» e «App» degli admin (V246) su PostgreSQL: una per pagina, mai una per riga, e quello
 * che contano è quello che c'è.
 *
 * <p>Le righe di «App» contano tutti gli atleti del database, e il database delle IT lo condividono tutte le classi: per
 * questo le righe di queste prove stanno nel 2099, e la finestra della domanda parte da lì.
 */
@SpringBootTest
@RequiresDocker
class TheAdminPagesQueriesIT extends DatabaseIntegrationTestBase {

    private static final Instant FUTURE = Instant.parse("2099-03-10T10:00:00Z");
    private static final LocalDate DAY = LocalDate.of(2099, 3, 10);
    /** L'ora di un'apertura, che diventa l'ora dell'ultimo accesso: al microsecondo, come la tiene PostgreSQL. */
    private static final java.time.Instant SEEN = java.time.Instant.parse("2099-03-10T17:42:00Z");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AdminUsersRepository users;
    @Autowired private AppUsageRepository usage;

    /** Le aperture e i contatori di queste prove stanno nel futuro, e se ne vanno dopo ognuna: le altre li conterebbero. */
    @org.junit.jupiter.api.AfterEach
    void forgetTheFuture() {
        jdbc.update("DELETE FROM app_opens WHERE day >= '2098-01-01'");
        jdbc.update("DELETE FROM feature_uses WHERE day >= '2098-01-01'");
    }

    private UUID athlete(String tag, String status, String plan) {
        UUID id = ItUsers.insert(jdbc, tag);
        jdbc.update("UPDATE users SET account_status = ?, plan = ? WHERE id = ?", status, plan, id);
        return id;
    }

    /** An admin who has already seen everybody, whatever day the sign-ups of these tests are on. */
    private UUID viewer() {
        UUID id = athlete("chi-guarda", "ACTIVE", "PRO");
        jdbc.update("UPDATE users SET users_seen_until = '2150-01-01' WHERE id = ?", id);
        return id;
    }

    @Test
    @DisplayName("«Utenti»: i nuovi prima, poi in attesa, poi per ultimo accesso e in fondo chi non è mai entrato; le aperture e i totali nella stessa query")
    void theUsersPage() {
        UUID pro = athlete("pro", "ACTIVE", "PRO");
        UUID free = athlete("gratuito", "ACTIVE", "FREE");
        UUID pending = athlete("attesa", "PENDING", "FREE");
        UUID never = athlete("mai-entrato", "ACTIVE", "PRO");
        UUID fresh = athlete("nuovo", "ACTIVE", "FREE");
        UUID freshPending = athlete("nuovo-in-attesa", "PENDING", "FREE");
        jdbc.update("UPDATE users SET last_seen_at = NULL WHERE id = ?", never);
        jdbc.update("UPDATE users SET last_seen_at = ? WHERE id = ?", Timestamp.from(SEEN.plusSeconds(60)), free);
        usage.countAnOpening(pro, DAY, SEEN, "WEB");
        usage.countAnOpening(pro, DAY, SEEN, "WEB");
        usage.countAnOpening(pro, DAY.minusDays(3), SEEN, "WEB");
        usage.countAnOpening(pro, DAY.minusMonths(1), SEEN, "WEB");

        UUID me = athlete("admin", "ACTIVE", "PRO");
        jdbc.update("UPDATE users SET users_seen_until = '2140-01-01' WHERE id = ?", me);
        jdbc.update("UPDATE users SET created_at = '2141-01-02', signup_phone = 'IPHONE' WHERE id = ?", fresh);
        jdbc.update("UPDATE users SET created_at = '2141-01-03' WHERE id IN (?, ?)", freshPending, me);

        List<AdminUsersRepository.Row> rows = users.page(me, DAY, List.of(), 100_000, 0);
        List<UUID> order = rows.stream().map(AdminUsersRepository.Row::id).toList();
        assertThat(order.subList(0, 2)).as("i nuovi, dal più recente, attivi o in attesa; mai chi guarda")
                .containsExactly(freshPending, fresh);
        assertThat(rows.stream().filter(AdminUsersRepository.Row::isNew)).hasSize(2);
        assertThat(rows.get(1).signupPhone()).isEqualTo("IPHONE");
        assertThat(rows.get(1).newestAt()).isEqualTo(Instant.parse(
                jdbc.queryForObject("SELECT to_char(created_at AT TIME ZONE 'UTC', 'YYYY-MM-DD\"T\"HH24:MI:SS\"Z\"')"
                        + " FROM users WHERE id = ?", String.class, freshPending)));
        assertThat(order.indexOf(pending)).isLessThan(order.indexOf(free));
        assertThat(order.indexOf(free)).as("l'ultimo entrato prima").isLessThan(order.indexOf(pro));
        assertThat(order.indexOf(pro)).as("chi non è mai entrato in fondo, anche se iscritto dopo")
                .isLessThan(order.indexOf(never));

        app.myono.dto.NewUsers news = users.newUsers(me);
        assertThat(news.count()).isEqualTo(2);
        assertThat(news.at()).isEqualTo(rows.get(0).newestAt());
        jdbc.update("UPDATE users SET created_at = now() WHERE id IN (?, ?, ?)", fresh, freshPending, me);

        AdminUsersRepository.Row row = rows.get(order.indexOf(pro));
        assertThat(row.todayOpens()).isEqualTo(2);
        // Le aperture del mese dal primo giorno del mese di ogni atleta, diverso per ognuno: il Pro dal 5, il Gratuito
        // dal 9, e chi non ha aperto non c'è.
        assertThat(users.monthOpens(List.of(pro, free), List.of(DAY.minusDays(5), DAY.minusDays(1))))
                .containsExactly(Map.entry(pro, 3L));
        assertThat(users.monthOpens(List.of(pro), List.of(DAY.minusDays(2)))).containsEntry(pro, 2L);
        assertThat(row.lastSeenAt()).as("l'ultima apertura scrive l'ora dell'ultimo accesso (V247)").isEqualTo(SEEN);
        assertThat(rows.get(order.indexOf(never)).lastSeenAt()).isNull();
        assertThat(row.email()).isEqualTo(jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class,
                pro));
        Long pendingAll = jdbc.queryForObject("SELECT count(*) FROM users WHERE account_status = 'PENDING'", Long.class);
        Long all = jdbc.queryForObject("SELECT count(*) FROM users", Long.class);
        assertThat(row.pending()).isEqualTo(pendingAll);
        assertThat(row.pending() + row.enrolled()).isEqualTo(all);
        assertThat(users.page(viewer(), DAY, List.of(), 2, 0)).hasSize(2);
    }

    /**
     * La ricerca di «Utenti» (Luca, 22/11: <i>«metti anche campo per inserire nome da cercare»</i>): ogni parola nel nome o
     * nell'email, in qualunque ordine e senza le maiuscole; {@code %} e {@code _} sono caratteri, non un pattern; i due
     * totali restano quelli dell'elenco intero, e {@code matches} conta i trovati in tutte le pagine.
     */
    @Test
    @DisplayName("«Utenti»: la ricerca trova per nome ed email, parole in qualunque ordine; % e _ sono testo; i totali restano")
    void theSearch() {
        UUID luca = athlete("cerca-uno", "ACTIVE", "FREE");
        UUID lucia = athlete("cerca-due", "PENDING", "FREE");
        UUID marked = athlete("cerca-tre", "ACTIVE", "FREE");
        String tag = Long.toHexString(System.nanoTime());
        jdbc.update("UPDATE users SET display_name = ? WHERE id = ?", "Luca Zefferi" + tag, luca);
        jdbc.update("UPDATE users SET display_name = ? WHERE id = ?", "Lucia Zefferi" + tag, lucia);
        jdbc.update("UPDATE users SET display_name = ?, email = ? WHERE id = ?", "Altro", "per_cento" + tag + "@example.com",
                marked);

        assertThat(ids("zefferi" + tag, "LUCA")).as("le parole in qualunque ordine, senza maiuscole")
                .containsExactly(luca);
        assertThat(ids("zefferi" + tag)).containsExactlyInAnyOrder(luca, lucia);
        assertThat(ids("per_cento" + tag)).as("l'email, con il trattino basso come carattere").containsExactly(marked);
        assertThat(ids("per%cento" + tag)).as("% non trova tutto").isEmpty();
        assertThat(ids("perXcento" + tag)).as("_ non è un carattere qualunque").isEmpty();

        List<AdminUsersRepository.Row> found = users.page(viewer(), DAY,
                List.of(AdminUsersRepository.containing("zefferi" + tag)), 1, 0);
        assertThat(found).hasSize(1);
        assertThat(found.get(0).matches()).as("i trovati in tutte le pagine, non in questa").isEqualTo(2);
        Long all = jdbc.queryForObject("SELECT count(*) FROM users", Long.class);
        assertThat(found.get(0).pending() + found.get(0).enrolled()).as("i totali dell'elenco intero").isEqualTo(all);
        assertThat(users.totals()).isEqualTo(new AdminUsersRepository.Totals(found.get(0).pending(),
                found.get(0).enrolled()));
    }

    private List<UUID> ids(String... words) {
        return users.page(viewer(), DAY,
                java.util.Arrays.stream(words).map(AdminUsersRepository::containing).toList(), 100, 0).stream()
                .map(AdminUsersRepository.Row::id).toList();
    }

    @Test
    @DisplayName("«Utenti»: la spesa di ogni atleta della pagina in una query, oggi e dal mese del suo piano, per modello")
    void theSpendOfAPage() {
        UUID one = athlete("spende", "ACTIVE", "FREE");
        UUID two = athlete("spende-poco", "ACTIVE", "FREE");
        UUID notOnThePage = athlete("non-in-pagina", "ACTIVE", "FREE");
        call(one, FUTURE, 1000, 200);
        call(one, FUTURE.minusSeconds(86_400 * 5), 500, 100);
        call(two, FUTURE, 10, 1);
        call(notOnThePage, FUTURE, 99, 9);

        Instant month = Instant.parse("2099-03-01T00:00:00Z");
        Instant day = Instant.parse("2099-03-10T00:00:00Z");
        Map<UUID, AiCallRepository.UserModelSpend> byAthlete = new java.util.HashMap<>();
        Instant week = Instant.parse("2099-03-07T00:00:00Z");
        Map<UUID, AdminUsersRepository.Spend> weeks = new java.util.HashMap<>();
        users.spendFrom(List.of(one, two), List.of(month, month), List.of(week, week), day, List.of(month, month))
                .forEach(spend -> {
                    byAthlete.put(spend.getUserId(), spend);
                    weeks.put(spend.userId(), spend);
                });
        assertThat(byAthlete).containsOnlyKeys(one, two);
        // La settimana di ognuno (28/11, la barra della pagina «Utenti»): la chiamata di cinque giorni fa è prima del 7 marzo.
        assertThat(weeks.get(one).weekIn()).isEqualTo(1000);
        assertThat(weeks.get(one).weekOut()).isEqualTo(200);
        assertThat(byAthlete.get(one).getTodayInput()).isEqualTo(1000);
        assertThat(byAthlete.get(one).getMonthInput()).isEqualTo(1500);
        assertThat(byAthlete.get(one).getMonthOutput()).isEqualTo(300);

        // Il mese di ognuno parte dal suo rinnovo: per il primo da tre giorni fa, e la chiamata di cinque giorni fa non è
        // del suo mese; un mese partito oggi dopo le chiamate di oggi ha zero, e anche oggi: quello che si
        // è speso prima della partenza del piano il tetto non lo conta, e «oggi» più alto della settimana non si legge (28/11).
        byAthlete.clear();
        users.spendFrom(List.of(one, two), List.of(day.minusSeconds(86_400 * 3), FUTURE.plusSeconds(60)),
                        List.of(day.minusSeconds(86_400 * 3), FUTURE.plusSeconds(60)), day,
                        List.of(month, FUTURE.plusSeconds(60)))
                .forEach(spend -> byAthlete.put(spend.getUserId(), spend));
        assertThat(byAthlete.get(one).getMonthInput()).isEqualTo(1000);
        assertThat(byAthlete.get(two).getMonthInput()).isZero();
        assertThat(byAthlete.get(two).getTodayInput()).isZero();
        // Il mese vero (28/11): per il primo dal primo marzo, come se nessuno l'avesse resettato tre giorni fa.
        assertThat(((AdminUsersRepository.Spend) byAthlete.get(one)).realIn()).isEqualTo(1500);
        assertThat(((AdminUsersRepository.Spend) byAthlete.get(two)).realIn()).isZero();
    }

    /**
     * Il giorno vero del piano (V259, 28/11): lo stesso piano riassegnato sposta il mese, non il giorno vero; un piano diverso
     * li sposta tutti e due. E la riga della pagina lo legge, con il mese quando non è mai stato scritto.
     */
    @Test
    @DisplayName("il reset sposta il mese e non il giorno vero; un piano diverso li sposta tutti e due")
    void aResetKeepsTheRealStart() {
        UUID target = athlete("resettato", "ACTIVE", "FREE");
        Instant first = FUTURE.minus(java.time.Duration.ofDays(20));
        users.setPlan(target, "PRO", false, first, true);
        users.setPlan(target, "PRO", false, FUTURE, false);
        assertThat(jdbc.queryForObject("SELECT plan_since FROM users WHERE id = ?", Timestamp.class, target).toInstant())
                .isEqualTo(FUTURE);
        assertThat(jdbc.queryForObject("SELECT plan_anchor FROM users WHERE id = ?", Timestamp.class, target).toInstant())
                .as("il reset non lo sposta").isEqualTo(first);
        assertThat(rowOf(target).planAnchor()).isEqualTo(first);

        users.setPlan(target, "FREE", false, FUTURE, true);
        assertThat(jdbc.queryForObject("SELECT plan_anchor FROM users WHERE id = ?", Timestamp.class, target).toInstant())
                .as("un piano diverso sì").isEqualTo(FUTURE);

        UUID untouched = athlete("mai-cambiato", "ACTIVE", "FREE");
        jdbc.update("UPDATE users SET plan_since = ? WHERE id = ?", Timestamp.from(first), untouched);
        assertThat(rowOf(untouched).planAnchor()).as("mai scritto: è il mese").isEqualTo(first);
        users.setPlan(untouched, "FREE", false, FUTURE, false);
        assertThat(rowOf(untouched).planAnchor()).as("e il primo reset lo fissa al mese di prima").isEqualTo(first);

        // Un account senza plan_since (nato dopo la V245, una prova finita da sola): il primo reset lo fissa all'iscrizione,
        // da cui AthletePlans conta il suo mese (revisione del 28/11). Senza, il giorno vero restava vuoto e il mese vero non
        // c'era.
        UUID fresh = athlete("senza-piano-scritto", "ACTIVE", "FREE");
        jdbc.update("UPDATE users SET plan_since = NULL, plan_anchor = NULL WHERE id = ?", fresh);
        Instant joined = jdbc.queryForObject("SELECT created_at FROM users WHERE id = ?", Timestamp.class, fresh).toInstant();
        users.setPlan(fresh, "FREE", false, FUTURE, false);
        assertThat(rowOf(fresh).planAnchor()).isEqualTo(joined);
    }

    /**
     * La V259 per chi era già stato resettato prima della colonna: il giorno vero viene dal registro dei cambi, dall'ultimo
     * verso un piano diverso, solo se l'ultimo cambio è stato verso lo stesso piano. La stessa istruzione della migrazione,
     * letta dal file, su righe scritte qui.
     */
    @Test
    @DisplayName("V259: chi era già resettato prende il giorno vero dal registro dei cambi; gli altri restano vuoti")
    void theMigrationReadsTheChangeLog() throws Exception {
        UUID admin = athlete("admin-v259", "ACTIVE", "FREE");
        UUID reset = athlete("resettato-prima", "ACTIVE", "FREE");
        UUID changed = athlete("cambiato-davvero", "ACTIVE", "FREE");
        Instant real = FUTURE.minus(java.time.Duration.ofDays(10));
        jdbc.update("UPDATE users SET plan_since = ?, plan_anchor = NULL WHERE id IN (?, ?)", Timestamp.from(FUTURE), reset,
                changed);
        change(admin, reset, "FREE", "PRO", real);
        change(admin, reset, "PRO", "PRO", FUTURE);
        change(admin, changed, "FREE", "PRO", FUTURE);
        String migration = new String(getClass().getResourceAsStream(
                "/db/migration/V259__the_plan_remembers_its_real_start.sql").readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);
        jdbc.execute(migration.substring(migration.indexOf("WITH last_change")));

        assertThat(jdbc.queryForObject("SELECT plan_anchor FROM users WHERE id = ?", Timestamp.class, reset).toInstant())
                .isEqualTo(real);
        assertThat(jdbc.queryForObject("SELECT plan_anchor FROM users WHERE id = ?", Timestamp.class, changed))
                .as("l'ultimo cambio era vero: resta vuoto, cioè il mese").isNull();
    }

    private void change(UUID actor, UUID target, String before, String after, Instant at) {
        jdbc.update("INSERT INTO account_changes (id, user_id, actor_id, what, before_value, after_value, created_at)"
                + " VALUES (?, ?, ?, 'PLAN', ?, ?, ?)", UUID.randomUUID(), target, actor, before, after, Timestamp.from(at));
    }

    private AdminUsersRepository.Row rowOf(UUID id) {
        return users.page(viewer(), DAY, List.of(), 1000, 0).stream()
                .filter(row -> row.id().equals(id)).findFirst().orElseThrow();
    }

    private void call(UUID athlete, Instant at, int in, int out) {
        call(athlete, "chat", at, in, out);
    }

    private void call(UUID athlete, String feature, Instant at, int in, int out) {
        jdbc.update("INSERT INTO ai_calls (id, user_id, feature, created_at, input_tokens, output_tokens, model)"
                + " VALUES (?, ?, ?, ?, ?, ?, 'gpt-6-luna')", UUID.randomUUID(), athlete, feature, Timestamp.from(at), in, out);
    }

    /**
     * La parte automatica di oggi (la riga «Automatica»: della settimana dal 30/11, del giorno dal 01/12): solo le tre corsie
     * che l'app usa da sola, e solo da oggi; la chat e la lettura di un esercizio no, e un commento di ieri nemmeno.
     */
    @Test
    @DisplayName("«Utenti»: la spesa automatica di oggi conta i commenti, i messaggi della giornata e la domanda su una nota")
    void theAutomaticShareOfADay() {
        UUID one = athlete("automatico", "ACTIVE", "PRO");
        call(one, "advice:box-load", FUTURE, 100, 10);
        call(one, "service:day-open", FUTURE, 20, 2);
        call(one, "service:note-follow-up", FUTURE, 3, 1);
        call(one, "chat", FUTURE, 5000, 500);
        call(one, "service:exercise-load", FUTURE, 4000, 400);
        call(one, "advice:box-plans", FUTURE.minusSeconds(86_400), 7000, 700);

        Instant month = Instant.parse("2099-03-01T00:00:00Z");
        Instant week = Instant.parse("2099-03-07T00:00:00Z");
        Instant day = Instant.parse("2099-03-10T00:00:00Z");
        List<AdminUsersRepository.Spend> rows = users.spendFrom(List.of(one), List.of(month), List.of(week), day,
                List.of(month));
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).todayUnpromptedIn()).as("non il commento di ieri").isEqualTo(123);
        assertThat(rows.get(0).todayUnpromptedOut()).isEqualTo(13);
        assertThat(rows.get(0).weekIn()).as("la settimana intera conta tutto").isEqualTo(16123);
    }

    @Test
    @DisplayName("«Utenti»: il piano si scrive con il suo giorno, l'attivazione una volta, il registro per id")
    void theWrites() {
        UUID admin = athlete("admin-scrive", "ACTIVE", "FREE");
        UUID target = athlete("cambiato", "PENDING", "FREE");
        assertThat(users.lockForChange(UUID.randomUUID())).isNull();
        assertThat(users.activate(target)).isTrue();
        assertThat(users.activate(target)).as("già attivo").isFalse();
        users.setPlan(target, "PRO", true, FUTURE, true);
        users.recordChange(UUID.randomUUID(), admin, target, "PLAN", "FREE", "PRO");
        AdminUsersRepository.Account account = users.lockForChange(target);
        assertThat(account.plan()).isEqualTo("PRO");
        assertThat(account.status()).isEqualTo("ACTIVE");
        assertThat(account.adminLivesPlan()).isTrue();
        assertThat(jdbc.queryForObject("SELECT plan_since FROM users WHERE id = ?", Timestamp.class, target).toInstant())
                .isEqualTo(FUTURE);
        users.liveWithoutLimits(target);
        assertThat(users.lockForChange(target).adminLivesPlan()).isFalse();

        jdbc.update("DELETE FROM users WHERE id = ?", admin);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM account_changes WHERE user_id = ? AND actor_id IS NULL",
                Integer.class, target)).as("chi l'ha fatto se ne va, la riga resta all'atleta").isEqualTo(1);
        jdbc.update("DELETE FROM users WHERE id = ?", target);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM account_changes WHERE user_id = ?", Integer.class, target))
                .isZero();
    }

    /**
     * Le scelte di Luca del 22/11 sul piano scritto a mano, sulla riga vera: il piano consuma la prova non ancora partita
     * ({@code trial_owed} falso), il Gratuito chiude quella in corso adesso, e {@code admin_lives_plan} diventa vero solo
     * per il proprio piano. Prima la prova restava in vigore sopra al Gratuito, e restava dovuta sotto un Pro.
     */
    @Test
    @DisplayName("il piano scritto consuma la prova dovuta, il Gratuito chiude quella in corso, l'atleta non vive il piano")
    void aWrittenPlanAndTheTrial() {
        UUID owed = athlete("prova-dovuta", "ACTIVE", "FREE");
        jdbc.update("UPDATE users SET trial_owed = true WHERE id = ?", owed);
        users.setPlan(owed, "PRO", false, FUTURE, true);
        assertThat(jdbc.queryForMap("SELECT trial_owed, trial_ends_at, admin_lives_plan FROM users WHERE id = ?", owed))
                .containsEntry("trial_owed", false).containsEntry("trial_ends_at", null)
                .containsEntry("admin_lives_plan", false);

        UUID onTrial = athlete("in-prova", "ACTIVE", "FREE");
        Instant later = FUTURE.plus(java.time.Duration.ofDays(10));
        jdbc.update("UPDATE users SET trial_ends_at = ? WHERE id = ?", Timestamp.from(later), onTrial);
        users.setPlan(onTrial, "PRO", false, FUTURE, true);
        assertThat(jdbc.queryForObject("SELECT trial_ends_at FROM users WHERE id = ?", Timestamp.class, onTrial)
                .toInstant()).as("il Pro vince sulla prova, che resta com'è").isEqualTo(later);
        users.setPlan(onTrial, "FREE", false, FUTURE, true);
        assertThat(jdbc.queryForObject("SELECT trial_ends_at FROM users WHERE id = ?", Timestamp.class, onTrial)
                .toInstant()).as("il Gratuito la chiude adesso").isEqualTo(FUTURE);
        users.setPlan(onTrial, "FREE", false, later, true);
        assertThat(jdbc.queryForObject("SELECT trial_ends_at FROM users WHERE id = ?", Timestamp.class, onTrial)
                .toInstant()).as("una prova già finita non si sposta").isEqualTo(FUTURE);

        users.setPlan(owed, "PRO", true, FUTURE, true);
        assertThat(users.lockForChange(owed).adminLivesPlan()).as("il proprio piano si vive").isTrue();
        users.setPlan(owed, "FREE", false, FUTURE, true);
        assertThat(users.lockForChange(owed).adminLivesPlan()).as("e un cambio d'altri non lo toglie").isTrue();
    }

    @Test
    @DisplayName("le aperture: una riga per giorno che cresce, e la notte toglie i giorni vecchi")
    void theOpenings() {
        UUID athlete = athlete("apre", "ACTIVE", "FREE");
        usage.countAnOpening(athlete, DAY, SEEN, "WEB");
        usage.countAnOpening(athlete, DAY, SEEN, "WEB");
        usage.countAnOpening(athlete, DAY.minusYears(1), SEEN, "WEB");
        assertThat(jdbc.queryForList("SELECT opens FROM app_opens WHERE user_id = ? ORDER BY day DESC", Integer.class,
                athlete)).containsExactly(2, 1);
        int removed = 0;
        int slice;
        do {
            slice = usage.deleteOpensBefore(DAY.minusDays(90), 1);
            removed += slice;
        } while (slice > 0);
        assertThat(removed).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForList("SELECT opens FROM app_opens WHERE user_id = ?", Integer.class, athlete))
                .containsExactly(2);
    }

    @Test
    @DisplayName("i contatori: un'istruzione per tutti, che crea o fa crescere, e la somma dal giorno dato")
    void theCounters() {
        usage.addUses(List.of(DAY, DAY, DAY.plusDays(1)), List.of("REPLAN_OPENED", "OPEN_WEB", "OPEN_WEB"),
                List.of(2, 3, 4));
        usage.addUses(List.of(DAY), List.of("REPLAN_OPENED"), List.of(5));
        usage.addUses(List.of(), List.of(), List.of());
        Map<String, Long> since = usage.usesSince(DAY);
        assertThat(since).containsEntry("REPLAN_OPENED", 7L).containsEntry("OPEN_WEB", 7L);
        assertThat(usage.usesSince(DAY.plusDays(1))).containsEntry("OPEN_WEB", 4L).doesNotContainKey("REPLAN_OPENED");
        assertThat(usage.deleteUsesBefore(DAY.plusDays(1), 100)).isEqualTo(2);
        usage.deleteUsesBefore(DAY.plusDays(2), 100);
    }

    @Test
    @DisplayName("«App»: le funzioni dalle loro tabelle, usi e persone, in una query")
    void theFeatures() {
        UUID one = athlete("usa", "ACTIVE", "FREE");
        UUID two = athlete("usa-anche", "ACTIVE", "FREE");
        int n = 0;
        for (UUID id : List.of(one, one, two)) {
            jdbc.update("INSERT INTO weight_entries (user_id, weighed_on, weight_kg, created_at) VALUES (?, ?, 70, ?)",
                    id, java.sql.Date.valueOf(DAY.minusDays(n++)), Timestamp.from(FUTURE));
        }
        jdbc.update("INSERT INTO ai_calls (id, user_id, feature, created_at) VALUES (?, ?, 'photo:gym-scan', ?)",
                UUID.randomUUID(), one, Timestamp.from(FUTURE));
        List<AppUsageRepository.FeatureCount> counted = usage.featuresSince(FUTURE.minusSeconds(3600), NOBODY);
        assertThat(counted).extracting(AppUsageRepository.FeatureCount::feature)
                .containsExactlyInAnyOrder("WEIGHT", "CARD_PHOTO");
        AppUsageRepository.FeatureCount weight = counted.stream().filter(c -> c.feature().equals("WEIGHT")).findFirst()
                .orElseThrow();
        assertThat(weight.uses()).isEqualTo(3);
        assertThat(weight.people()).isEqualTo(2);

        AppUsageRepository.StartedAndFinished pairs = usage.startedAndFinishedSince(FUTURE.minusSeconds(3600), NOBODY);
        assertThat(pairs.cardPhotos()).isEqualTo(1);
        assertThat(pairs.workoutsStarted()).isZero();
    }

    /** Dopo FUTURE: le righe di {@link #theFeatures}, che non se ne vanno, restano fuori dalla finestra di questa prova. */
    private static final Instant LATER = Instant.parse("2099-06-10T10:00:00Z");

    private void weighed(UUID athlete, int daysBefore) {
        jdbc.update("INSERT INTO weight_entries (user_id, weighed_on, weight_kg, created_at) VALUES (?, ?, 70, ?)",
                athlete, java.sql.Date.valueOf(DAY.minusDays(daysBefore)), Timestamp.from(LATER));
    }

    /** Nessun admin da lasciare fuori. */
    private static final String[] NOBODY = {};

    /**
     * Gli admin fuori dai conti di «App» (25/11, Luca: «Escludi Davide e Luca dai conteggi sul pannello admin>app. Vogliamo
     * vedere cosa fanno gli utenti non i founder e creatori»): le loro righe ci sono, e non contano.
     */
    @Test
    @DisplayName("«App»: le righe degli admin non contano, in nessuna delle quattro letture")
    void theAdminsAreLeftOut() {
        UUID athlete = athlete("atleta-vero", "ACTIVE", "FREE");
        UUID founder = athlete("fondatore", "ACTIVE", "FREE");
        String[] admins = {jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, founder)};
        weighed(athlete, 0);
        weighed(founder, 1);
        weighed(founder, 2);
        jdbc.update("INSERT INTO ai_calls (id, user_id, feature, created_at) VALUES (?, ?, 'photo:gym-scan', ?)",
                UUID.randomUUID(), founder, Timestamp.from(LATER));
        List<AppUsageRepository.FeatureCount> counted = usage.featuresSince(LATER.minusSeconds(3600), admins);
        assertThat(counted).as("solo il peso dell'atleta vero; la scheda in foto era del fondatore")
                .singleElement().satisfies(count -> {
                    assertThat(count.feature()).isEqualTo("WEIGHT");
                    assertThat(count.uses()).isEqualTo(1);
                    assertThat(count.people()).isEqualTo(1);
                });
        assertThat(usage.startedAndFinishedSince(LATER.minusSeconds(3600), admins).cardPhotos()).isZero();

        jdbc.update("UPDATE users SET created_at = ? WHERE id IN (?, ?)",
                Timestamp.from(Instant.parse("2098-08-03T09:00:00Z")), athlete, founder);
        usage.countAnOpening(athlete, LocalDate.of(2098, 8, 11), SEEN, "WEB");
        usage.countAnOpening(founder, LocalDate.of(2098, 8, 11), SEEN, "WEB");
        AppUsageRepository.Returning returning = usage.returningOf(LocalDate.of(2098, 8, 1), LocalDate.of(2098, 8, 7),
                "Europe/Rome", admins);
        assertThat(returning.enrolled()).isEqualTo(1);
        assertThat(returning.afterSeven()).isEqualTo(1);
        assertThat(usage.looksOfTheActiveSince(LocalDate.of(2098, 8, 10), admins))
                .extracting(AppUsageRepository.LookCount::athletes).containsExactly(1L);
        // Le righe del 2099 contano per ogni prova che guarda da lì in poi: queste se ne vanno.
        jdbc.update("DELETE FROM weight_entries WHERE user_id IN (?, ?)", athlete, founder);
        jdbc.update("DELETE FROM ai_calls WHERE user_id IN (?, ?)", athlete, founder);
    }

    @Test
    @DisplayName("«App»: chi torna dalla data d'iscrizione e dalle aperture; temi e palette degli attivi")
    void returningAndLooks() {
        UUID back = athlete("torna", "ACTIVE", "FREE");
        UUID gone = athlete("sparisce", "ACTIVE", "FREE");
        jdbc.update("UPDATE users SET created_at = ?, preferred_style = 'galassia', preferred_accent = 'neon' WHERE id = ?",
                Timestamp.from(Instant.parse("2098-06-03T09:00:00Z")), back);
        jdbc.update("UPDATE users SET created_at = ? WHERE id = ?",
                Timestamp.from(Instant.parse("2098-06-05T09:00:00Z")), gone);
        usage.countAnOpening(back, LocalDate.of(2098, 6, 11), SEEN, "WEB");
        usage.countAnOpening(gone, LocalDate.of(2098, 6, 5), SEEN, "WEB");

        AppUsageRepository.Returning returning = usage.returningOf(LocalDate.of(2098, 6, 1), LocalDate.of(2098, 6, 7),
                "Europe/Rome", NOBODY);
        assertThat(returning.enrolled()).isEqualTo(2);
        assertThat(returning.afterOne()).isEqualTo(1);
        assertThat(returning.afterSeven()).isEqualTo(1);
        assertThat(returning.afterThirty()).isZero();

        List<AppUsageRepository.LookCount> looks = usage.looksOfTheActiveSince(LocalDate.of(2098, 6, 10), NOBODY);
        assertThat(looks).singleElement().satisfies(look -> {
            assertThat(look.style()).isEqualTo("galassia");
            assertThat(look.accent()).isEqualTo("neon");
            assertThat(look.athletes()).isEqualTo(1);
        });
    }
}
