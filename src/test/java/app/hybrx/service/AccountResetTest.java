package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.repository.AccountResetRepository;

/**
 * What "start again" must and must not delete.
 *
 * <p>The list of tables lives in one constant, and that is exactly the kind of list that rots: a
 * table added next year is a table this feature silently stops clearing, and the athlete is told
 * their data is gone when some of it is not. So the list is checked against the schema itself —
 * every table that hangs off {@code users} is either cleared or named here as deliberately kept,
 * with the reason.
 */
class AccountResetTest {

    /**
     * Everything that cascades from {@code users} in the migrations, as of V27.
     *
     * <p>Hard-coded rather than read from a live database so this runs in the unit suite: a test
     * that needs PostgreSQL is a test that gets skipped. Adding a table without adding it here is
     * what makes this fail, which is the whole point.
     */
    /**
     * Ogni tabella che pende direttamente da {@code users}, letta dalle migrazioni.
     *
     * <p><b>Letta, non scritta a mano.</b> Qui c'era un elenco di sedici nomi battuto a mano, e il
     * commento sopra il repository diceva - e dice tuttora - che «the test that walks the schema is
     * what keeps the list honest». Non camminava su niente: camminava su questa costante. Quattro
     * tabelle nate dopo che era stata scritta - {@code weight_entries}, {@code planned_sessions},
     * {@code plan_proposals}, {@code diet_plans} - mancavano da entrambi gli elenchi, quindi il
     * reset non le svuotava e questo test non poteva accorgersene. Lo storico del peso sopravviveva
     * a un pulsante che promette di cancellare quello che l'atleta ha registrato.
     *
     * <p>Una costante che elenca lo schema ha esattamente il difetto che doveva impedire: marcisce
     * in silenzio, e marcisce insieme alla cosa che sorveglia. Le migrazioni invece sono lo schema:
     * sono immutabili una volta applicate, quindi leggerle qui non e' un'approssimazione, e' la
     * fonte.
     */
    private static List<String> hangsOffUsers() {
        // In ordine di versione, non alfabetico: "V10" viene prima di "V2" per una stringa, e una
        // tabella creata e poi eliminata tornerebbe viva se le due migrazioni fossero lette al
        // contrario.
        List<Path> migrazioni;
        try (Stream<Path> files = Files.list(MIGRATIONS)) {
            migrazioni = files.filter(f -> f.getFileName().toString().endsWith(".sql"))
                    .sorted(Comparator.comparingInt(AccountResetTest::versionOf))
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException("Le migrazioni non si leggono: " + MIGRATIONS, e);
        }

        Map<String, String> tabelle = new LinkedHashMap<>();
        for (Path file : migrazioni) {
            String sql = read(file);
            Matcher creata = CREATE_TABLE.matcher(sql);
            while (creata.find()) {
                tabelle.put(creata.group(1).toLowerCase(Locale.ROOT), creata.group(2));
            }
            Matcher aggiunta = ADDS_USER_ID.matcher(sql);
            while (aggiunta.find()) {
                String nome = aggiunta.group(1).toLowerCase(Locale.ROOT);
                tabelle.merge(nome, " user_id REFERENCES users", String::concat);
            }
            Matcher eliminata = DROP_TABLE.matcher(sql);
            while (eliminata.find()) {
                tabelle.remove(eliminata.group(1).toLowerCase(Locale.ROOT));
            }
        }

        return tabelle.entrySet().stream()
                .filter(entry -> UNDER_USERS.matcher(entry.getValue()).find())
                .map(Map.Entry::getKey)
                .sorted()
                .toList();
    }

    private static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");

    /** {@code CREATE TABLE nome ( ... );} e il suo corpo. */
    private static final Pattern CREATE_TABLE = Pattern.compile(
            "CREATE TABLE(?:\\s+IF NOT EXISTS)?\\s+(\\w+)\\s*\\((.*?)\\n\\s*\\);",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    /** Una tabella che l'atleta se l'e' presa dopo, con una ALTER. */
    private static final Pattern ADDS_USER_ID = Pattern.compile(
            "ALTER TABLE\\s+(\\w+)\\s+ADD COLUMN[^;]*?\\buser_id\\b[^;]*?REFERENCES\\s+users",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    private static final Pattern DROP_TABLE = Pattern.compile(
            "DROP TABLE(?:\\s+IF EXISTS)?\\s+(\\w+)", Pattern.CASE_INSENSITIVE);

    /** La colonna che fa di una tabella una tabella dell'atleta. */
    private static final Pattern UNDER_USERS = Pattern.compile(
            "\\buser_id\\b[^,]*REFERENCES\\s+users", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    private static int versionOf(Path migration) {
        Matcher version = Pattern.compile("^V(\\d+)__").matcher(migration.getFileName().toString());
        return version.find() ? Integer.parseInt(version.group(1)) : Integer.MAX_VALUE;
    }

    private static String read(Path file) {
        try {
            // Solo i commenti di riga: una migrazione che spiega "-- user_id REFERENCES users" in
            // prosa farebbe comparire una tabella che non esiste. Mai i blocchi, che qui non ci sono
            // e che in questo progetto hanno gia' rotto uno scanner ingenuo una volta.
            return Files.readString(file, StandardCharsets.UTF_8).replaceAll("--[^\\n]*", "");
        } catch (IOException e) {
            throw new IllegalStateException("Migrazione illeggibile: " + file, e);
        }
    }

    private static final List<String> DELIBERATELY_KEPT = List.of(
            // The spending ledger. The daily cap is counted from it, so clearing it would make this
            // button a way of buying a fresh allowance.
            "ai_calls",
            // Who the athlete is and what they train for, not what they have done.
            "user_disciplines", "user_goals", "user_photos",
            // Unlinking somebody's Strava without being asked is a surprise; the card does that.
            "provider_connections");

    /**
     * Che il lettore delle migrazioni stia davvero leggendo.
     *
     * <p>Il difetto peggiore di un test che deriva la propria lista e' che la derivazione smetta di
     * funzionare: un'espressione regolare che non trova piu' niente perche' e' cambiata la forma di
     * una migrazione lascia il test verde su una lista vuota, e verde e' esattamente quello che
     * dice anche quando tutto va bene. Quindi prima si controlla che la lista sia una lista.
     */
    @Test
    @DisplayName("lo schema viene letto davvero, non dedotto dal nulla")
    void theSchemaIsActuallyRead() {
        List<String> underUsers = hangsOffUsers();

        assertThat(underUsers)
                .as("le migrazioni descrivono una ventina di tabelle dell'atleta: una manciata"
                        + " significa che il lettore ha smesso di leggere")
                .hasSizeGreaterThanOrEqualTo(15)
                .as("tre che ci sono da sempre, una nata dopo il primo elenco scritto a mano")
                .contains("activities", "workout_sessions", "ai_memory", "weight_entries")
                .as("users non pende da se stessa")
                .doesNotContain("users");
    }

    @Test
    @DisplayName("every table under users is either cleared or deliberately kept")
    void theListCoversTheSchema() {
        List<String> cleared = AccountResetRepository.clearedTables();

        for (String table : hangsOffUsers()) {
            assertThat(cleared.contains(table) || DELIBERATELY_KEPT.contains(table))
                    .as("%s is neither cleared by the reset nor listed as deliberately kept - "
                            + "decide which it is", table)
                    .isTrue();
        }
    }

    @Test
    @DisplayName("the AI ledger is never cleared: a reset must not buy a fresh daily allowance")
    void theLedgerSurvives() {
        assertThat(AccountResetRepository.clearedTables())
                .as("clearing ai_calls would reset the athlete's daily cap on demand")
                .doesNotContain("ai_calls");
    }

    @Test
    @DisplayName("nothing is deleted when the password is wrong")
    void wrongPasswordDeletesNothing() {
        UUID userId = UUID.randomUUID();
        AccountResetRepository reset = mock(AccountResetRepository.class);
        FitFileStorage storage = mock(FitFileStorage.class);
        var encoder = mock(org.springframework.security.crypto.password.PasswordEncoder.class);
        when(encoder.matches(anyString(), any())).thenReturn(false);

        var users = mock(UserService.class);
        when(users.getProfile(userId)).thenReturn(mock(app.hybrx.dto.AthleteProfile.class));
        when(users.findForAuthentication(any())).thenReturn(java.util.Optional.of(
                new app.hybrx.dto.AuthenticationView(
                        userId, "a@example.com", "A", app.hybrx.model.Role.USER,
                        "{bcrypt}hash", true)));

        GdprService gdpr = new GdprService(
                users, reset, mock(DashboardService.class), mock(TelemetryQueryService.class), storage, encoder,
                mock(app.hybrx.service.strava.StravaSyncService.class),
                mock(app.hybrx.config.HealthRateLimiter.class));

        assertThat(gdpr.resetRecordedData(userId, "not-the-password")).isFalse();

        // Both halves matter. The rows are the obvious one; the files are the one that would leave
        // an athlete with a history pointing at nothing.
        verify(reset, never()).deleteRecordedDataOf(any());
        verify(storage, never()).deleteAllFor(any());
    }
}
