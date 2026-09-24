package app.hybrx;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni migrazione nuova dice quanto è disposta ad aspettare un lock.
 *
 * <p><b>Scan S-041.</b> Durante un deploy il contenitore vecchio serve ancora: una migrazione che
 * prende una tabella in esclusiva e ne aspetta un'altra, mentre una richiesta tiene la seconda e
 * aspetta la prima, è un deadlock; e una migrazione che resta in coda dietro una transazione lunga
 * blocca, nel frattempo, tutti quelli arrivati dopo di lei. Con {@code SET LOCAL lock_timeout} fallisce
 * in pochi secondi, e un avvio fallito con l'healthcheck attivo (S-004) lascia in piedi il deploy
 * vecchio. Le migrazioni fino a V107 sono già applicate e immutabili: la regola vale da V108.
 */
class EveryNewMigrationSetsALockTimeoutTest {

    private static final int FIRST_WITH_THE_RULE = 108;
    private static final Pattern VERSION = Pattern.compile("^V(\\d+)__");
    /**
     * The first statement, not a line somewhere: written after the {@code ALTER} it bounds nothing,
     * and a search of the whole file stayed green on exactly that (scan S-128).
     */
    private static final Pattern LOCK_TIMEOUT =
            Pattern.compile("(?i)SET\\s+LOCAL\\s+lock_timeout\\s*=\\s*'\\d+s'");
    private static final Pattern COMMENTS = Pattern.compile("(?s)/\\*.*?\\*/|--[^\\n]*");

    @Test
    @DisplayName("da V108 ogni migrazione comincia con SET LOCAL lock_timeout")
    void everyNewMigrationBoundsItsLocks() throws IOException {
        List<String> missing = new ArrayList<>();
        int checked = 0;
        try (Stream<Path> files = Files.list(Path.of("src/main/resources/db/migration"))) {
            for (Path file : files.toList()) {
                Matcher version = VERSION.matcher(file.getFileName().toString());
                if (!version.find() || Integer.parseInt(version.group(1)) < FIRST_WITH_THE_RULE) {
                    continue;
                }
                checked++;
                if (!LOCK_TIMEOUT.matcher(firstStatement(Files.readString(file))).matches()) {
                    missing.add(file.getFileName().toString());
                }
            }
        }
        assertThat(checked).as("la regola ha almeno una migrazione da guardare").isPositive();
        assertThat(missing).as("migrazioni che non cominciano con SET LOCAL lock_timeout "
                + "(OPERAZIONI.md, migrazioni)").isEmpty();
    }

    @Test
    @DisplayName("la regola guarda la prima istruzione, commenti tolti")
    void theRuleIsAboutTheFirstStatement() {
        assertThat(LOCK_TIMEOUT.matcher(firstStatement(
                "-- perché\n/* anche così */\nSET LOCAL lock_timeout = '5s';\nALTER TABLE t ADD c int;"))
                .matches()).isTrue();
        assertThat(LOCK_TIMEOUT.matcher(firstStatement(
                "ALTER TABLE t ADD c int;\nSET LOCAL lock_timeout = '5s';")).matches())
                .as("scritto dopo l'ALTER non limita niente").isFalse();
        assertThat(LOCK_TIMEOUT.matcher(firstStatement(
                "-- SET LOCAL lock_timeout = '5s';\nALTER TABLE t ADD c int;")).matches())
                .as("in un commento non è un'istruzione").isFalse();
    }

    /** The text up to the first semicolon, with the comments taken out. */
    private static String firstStatement(String sql) {
        String code = COMMENTS.matcher(sql).replaceAll(" ").strip();
        int end = code.indexOf(';');
        return (end < 0 ? code : code.substring(0, end)).strip();
    }
}
