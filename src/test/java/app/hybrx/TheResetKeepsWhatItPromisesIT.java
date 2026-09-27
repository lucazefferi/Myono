package app.hybrx;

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

import app.hybrx.repository.AccountResetRepository;
import app.hybrx.service.AccountResetTest;
import app.hybrx.service.FitFileStorage;
import app.hybrx.service.GdprService;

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
     * i dispositivi ricordati (il reset non chiude le sessioni) e le ricevute di Strava (la connessione
     * resta, e con lei quello che la sincronizzazione ha già visto).
     */
    private static final Set<String> ALSO_KEPT = Set.of("users", "persistent_logins", "provider_events");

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

        // Il cursore di Strava resta com'era: la sincronizzazione dopo il reset chiede a Strava solo quello che
        // arriva dopo, e gli allenamenti Strava cancellati non tornano - la frase lo dice
        // (TheResetSaysWhatItErasesTest, verifiche del taglio 9).
        jdbc.update("UPDATE provider_connections SET last_synced_at = now() - interval '2 hours' WHERE user_id = ?", a);
        Object cursor = jdbc.queryForObject("SELECT last_synced_at FROM provider_connections WHERE user_id = ?",
                Object.class, a);

        assertThat(gdpr.resetRecordedData(a, "la-password")).isTrue();

        assertThat(jdbc.queryForObject("SELECT last_synced_at FROM provider_connections WHERE user_id = ?",
                Object.class, a)).as("il cursore di Strava, tenuto").isEqualTo(cursor).isNotNull();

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

    private int countOf(String table, UUID athlete) {
        return jdbc.queryForObject("SELECT count(*) FROM \"%s\" WHERE user_id = ?".formatted(table),
                Integer.class, athlete);
    }
}
