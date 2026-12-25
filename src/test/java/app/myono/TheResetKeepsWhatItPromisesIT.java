package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.myono.repository.AccountResetRepository;
import app.myono.service.AccountResetTest;
import app.myono.service.FitFileStorage;
import app.myono.service.GdprService;

/**
 * «Ricomincia da zero», su un database vero: se ne va quello che la pagina dice, resta quello che dice
 * (taglio 9, 27/09).
 *
 * <p>Il reset non aveva una prova su PostgreSQL: {@code AccountResetTest} tiene l'elenco contro lo schema
 * letto dalle migrazioni, ma nessuno aveva mai premuto il bottone su un database. Qui l'atleta A con una
 * riga in ogni tabella e lo spettatore B ({@link AccountFixture}), il reset con la password vera, e tre
 * domande: per A <b>vuote</b> tutte le tabelle dell'elenco, e il suo marcatore in nessuna colonna di testo
 * fuori da quello che resta di proposito - che prende anche le figlie senza {@code user_id}, gli esercizi
 * di una scheda, le serie, le note di una seduta; <b>intatte</b> le tabelle tenute di proposito, lette da
 * {@link AccountResetTest#DELIBERATELY_KEPT} e non riscritte qui; e B intatto. E la cartella dei file di A
 * non c'è più.
 */
@SpringBootTest
@RequiresDocker
class TheResetKeepsWhatItPromisesIT extends DatabaseIntegrationTestBase {

    /**
     * Dove il marcatore di A può restare dopo il reset, oltre alle tabelle tenute di proposito: l'account,
     * e i dispositivi ricordati (il reset non chiude le sessioni).
     */
    private static final Set<String> ALSO_KEPT = Set.of("users", "persistent_logins");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private GdprService gdpr;
    @Autowired private PasswordEncoder passwords;
    @Autowired private FitFileStorage storage;

    @Test
    @DisplayName("dopo il reset: vuoto quello che se ne va, intatto quello che resta, lo spettatore intero")
    void whatGoesAndWhatStays() throws IOException {
        String mark = "zr" + UUID.randomUUID().toString().substring(0, 8);
        String email = mark + ".atleta@example.test";
        UUID a = ItUsers.insert(jdbc, mark);
        UUID b = ItUsers.insert(jdbc, "spettatore-reset");
        jdbc.update("UPDATE users SET email = ?, password_hash = ?, display_name = ? WHERE id = ?",
                email, passwords.encode("la-password"), mark, a);
        AccountFixture.seed(jdbc, a, b, email, mark);
        storage.store(a, UUID.randomUUID(), new byte[] {1, 2, 3});

        List<String> withUserId = jdbc.queryForList("""
                SELECT table_name FROM information_schema.columns
                 WHERE table_schema = 'public' AND column_name = 'user_id'""", String.class);
        Map<String, Integer> keptBefore = new HashMap<>();
        for (String table : AccountResetTest.DELIBERATELY_KEPT) {
            keptBefore.put(table, countOf(table, a));
        }
        Map<String, Integer> bystanderBefore = new HashMap<>();
        for (String table : withUserId) {
            bystanderBefore.put(table, countOf(table, b));
        }
        for (String table : AccountResetRepository.clearedTables()) {
            assertThat(countOf(table, a)).as("%s senza una riga di A: il reset non proverebbe niente", table)
                    .isPositive();
        }

        jdbc.update("""
                UPDATE users SET birth_date = DATE '1990-05-01', sex = 'male', height_cm = 180, weight_kg = 70,
                       target_weight_kg = 68, waist_cm = 80, neck_cm = 38, max_hr = 190, target_kcal = 2400,
                       intake_intent = ?, intake_limitations = ?, intake_no_diet_conditions = true, alike_asks = true,
                       weight_reminder_days_mask = 3, coach_tone = 'strict', onboarding_done_at = now(),
                       phone_reads_chosen_at = now(), phone_reads_seen = 1, plan = 'PRO', preferred_theme = 'light'
                 WHERE id = ?""", mark, mark, a);
        Map<String, Object> accountBefore = jdbc.queryForMap("SELECT * FROM users WHERE id = ?", a);

        assertThat(gdpr.resetRecordedData(a, "la-password")).isTrue();

        theProfileIsANewAccounts(accountBefore, jdbc.queryForMap("SELECT * FROM users WHERE id = ?", a));

        for (String table : AccountResetRepository.clearedTables()) {
            assertThat(countOf(table, a)).as("%s dopo il reset", table).isZero();
        }
        for (String table : AccountResetTest.DELIBERATELY_KEPT) {
            assertThat(countOf(table, a)).as("%s, tenuta di proposito", table).isEqualTo(keptBefore.get(table));
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ?", Integer.class, a))
                .as("l'account resta").isEqualTo(1);

        Set<String> kept = new TreeSet<>(AccountResetTest.DELIBERATELY_KEPT);
        kept.addAll(ALSO_KEPT);
        List<String> left = new ArrayList<>();
        for (Map<String, Object> column : jdbc.queryForList("""
                SELECT table_name, column_name FROM information_schema.columns
                 WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                   AND data_type IN ('text', 'character varying', 'jsonb', 'json')""")) {
            String table = (String) column.get("table_name");
            if (kept.contains(table)) {
                continue;
            }
            String name = (String) column.get("column_name");
            Integer n = jdbc.queryForObject("SELECT count(*) FROM \"%s\" WHERE \"%s\"::text ILIKE ?"
                    .formatted(table, name), Integer.class, "%" + mark + "%");
            if (n != null && n > 0) {
                left.add(table + "." + name);
            }
        }
        assertThat(left).as("testo di A rimasto dove il reset doveva cancellare, figlie comprese").isEmpty();

        for (String table : withUserId) {
            assertThat(countOf(table, b)).as("lo spettatore, in %s", table).isEqualTo(bystanderBefore.get(table));
        }
        assertThat(Files.exists(storage.directoryFor(a))).as("la cartella dei file di A").isFalse();
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", a, b);
    }

    /** Every column of the account is in one of the two lists: the cleared ones hold a new account's value, the others are as before. */
    private static void theProfileIsANewAccounts(Map<String, Object> before, Map<String, Object> after) {
        Set<String> both = new TreeSet<>(AccountResetRepository.clearedColumns());
        both.addAll(AccountResetRepository.KEPT_COLUMNS);
        assertThat(both).as("ogni colonna di users o si azzera o resta: decidi quale")
                .containsExactlyInAnyOrderElementsOf(after.keySet())
                .hasSize(AccountResetRepository.clearedColumns().size() + AccountResetRepository.KEPT_COLUMNS.size());
        Map<String, Object> ofANewAccount = Map.of("intake_no_diet_conditions", false, "alike_asks", false,
                "weight_reminder_days_mask", 0, "coach_tone", "balanced", "nutrition_tone", "balanced",
                "phone_reads_seen", 0);
        for (String column : AccountResetRepository.clearedColumns()) {
            assertThat(after.get(column)).as("users.%s dopo il reset", column).isEqualTo(ofANewAccount.get(column));
        }
        for (String column : AccountResetRepository.KEPT_COLUMNS) {
            if (!Set.of("updated_at", "data_reset_at").contains(column)) {
                assertThat(after.get(column)).as("users.%s, che resta", column).isEqualTo(before.get(column));
            }
        }
    }

    private int countOf(String table, UUID athlete) {
        return jdbc.queryForObject("SELECT count(*) FROM \"%s\" WHERE user_id = ?".formatted(table),
                Integer.class, athlete);
    }
}
