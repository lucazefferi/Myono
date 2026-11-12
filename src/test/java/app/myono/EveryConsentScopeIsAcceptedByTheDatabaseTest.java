package app.myono;

import static org.assertj.core.api.Assertions.assertThat;
import app.myono.repository.HealthConsentRepository;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Ogni ambito di consenso che il codice scrive deve essere uno che il vincolo accetta.
 *
 * <p>Scritto dopo che non lo era. V91 ha creato {@code health_consents} con
 * {@code CHECK (scope IN ('steps', 'workouts'))} quando le sorgenti erano due; aggiunto il sonno,
 * {@code grantAll()} ha cominciato a scrivere tre righe nella stessa transazione e la terza violava
 * il vincolo. Nessuna delle tre restava, {@code POST /api/health/consent} rispondeva 500, e la
 * pagina — che quell'errore lo traduce in «controlla la connessione» — non aveva modo di dirlo.
 * L'atleta vedeva «MAI LETTO» per sempre.
 *
 * <p>Perche' non l'ha preso niente: la suite non apre un database (tutto quello che lo fa e'
 * {@code @RequiresDocker} e si salta da solo dove non c'e'), e in Java il sonno era un ambito
 * legittimo. I due lati erano d'accordo ciascuno con se stesso.
 *
 * <p>Quindi questo e' un test in due meta'. La prima e' a runtime e chiede al repository quali
 * stringhe manda davvero al database, passandole per il suo validatore; la seconda e' un fatto
 * sulla sorgente — l'ultimo vincolo scritto per quel nome, in ordine di versione — che e' la sola
 * cosa per cui una lettura di testo e' lo strumento giusto.
 */
class EveryConsentScopeIsAcceptedByTheDatabaseTest {

    private static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");

    /** Il vincolo, ovunque sia stato scritto l'ultima volta: {@code IN ( ... )} per intero. */
    private static final Pattern CONSTRAINT = Pattern.compile(
            "chk_health_consent_scope\\s+CHECK\\s*\\(\\s*scope\\s+IN\\s*\\(([^)]*)\\)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");

    @Test
    @DisplayName("il vincolo accetta ogni ambito che il repository sa scrivere")
    void everyScopeTheCodeWritesIsAllowed() throws IOException {
        Set<String> allowed = allowedByTheLatestConstraint();

        assertThat(scopesTheRepositoryWrites())
                .as("gli ambiti che il repository manda al database")
                .isNotEmpty()
                .allSatisfy(scope -> assertThat(allowed)
                        .as("chk_health_consent_scope non accetta '%s': "
                                + "INSERT fallisce e l'endpoint risponde 500", scope)
                        .contains(scope));
    }

    /**
     * Gli ambiti veri, presi dal lato che li scrive.
     *
     * <p>Non le costanti lette come testo: {@code grant()} li fa passare per il proprio validatore,
     * quindi quello che arriva al finto {@code JdbcTemplate} e' esattamente la stringa che
 * finirebbe nella colonna. Se
     * una costante smettesse di essere un ambito il validatore la rifiuterebbe qui, ed e' il posto
     * giusto per accorgersene.
     */
    private static List<String> scopesTheRepositoryWrites() {
        List<Object[]> written = new ArrayList<>();
        JdbcTemplate capturing = new JdbcTemplate() {
            @Override
            public int update(String sql, Object... args) {
                written.add(args);
                return 1;
            }
        };
        var repository = new HealthConsentRepository(capturing);

        UUID athlete = UUID.randomUUID();
        for (String scope : declaredScopes()) {
            repository.grant(athlete, scope, Instant.now());
        }

        return written.stream()
                .map(args -> (String) args[1])
                .toList();
    }

    /** Le costanti pubbliche del repository: qui ogni {@code String} e' un ambito. */
    private static List<String> declaredScopes() {
        List<String> constants = new ArrayList<>();
        for (Field field : HealthConsentRepository.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())
                    && Modifier.isPublic(field.getModifiers())
                    && field.getType() == String.class) {
                try {
                    constants.add((String) field.get(null));
                } catch (IllegalAccessException unreachable) {
                    throw new AssertionError(unreachable);
                }
            }
        }
        return constants;
    }

    /**
     * Il vincolo in vigore: l'ultimo che lo nomina, in ordine di versione.
     *
     * <p>Numerico e non alfabetico, perche' V9 viene prima di V90 solo in uno dei due ordini e qui
     * sbagliarlo vorrebbe dire leggere un vincolo che e' stato sostituito.
     */
    private static Set<String> allowedByTheLatestConstraint() throws IOException {
        String last = null;
        for (Path file : migrationsInVersionOrder()) {
            String sql = Files.readString(file, StandardCharsets.UTF_8);
            for (Matcher m = CONSTRAINT.matcher(sql); m.find(); ) {
                last = m.group(1);
            }
        }
        assertThat(last).as("nessuna migrazione definisce chk_health_consent_scope").isNotNull();

        Set<String> allowed = new LinkedHashSet<>();
        for (Matcher m = QUOTED.matcher(last); m.find(); ) {
            allowed.add(m.group(1));
        }
        return allowed;
    }

    private static List<Path> migrationsInVersionOrder() throws IOException {
        Pattern version = Pattern.compile("^V(\\d+)__");
        try (Stream<Path> files = Files.list(MIGRATIONS)) {
            return files.filter(p -> p.toString().endsWith(".sql"))
                    .sorted(Comparator.comparingInt(p -> {
                        Matcher m = version.matcher(p.getFileName().toString());
                        return m.find() ? Integer.parseInt(m.group(1)) : Integer.MAX_VALUE;
                    }))
                    .toList();
        }
    }
}
