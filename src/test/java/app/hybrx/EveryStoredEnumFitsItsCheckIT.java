package app.hybrx;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Ogni enum salvato come testo sta dentro il {@code CHECK} della sua colonna.
 *
 * <p>Il giro 3 dello scan li ha confrontati a mano, sedici, e uno non ci stava:
 * {@code SkipReason.MOVED} non è in {@code chk_planned_skip_reason} (S-191). Oggi nessuna strada lo
 * salva, ma un valore nuovo aggiunto all'enum e dimenticato nella migrazione è un 500 al commit, sul
 * primo atleta che lo sceglie - e la suite, che costruisce i servizi con i mock, non lo vede. Qui lo
 * schema è quello vero, letto dal catalogo di PostgreSQL dopo tutte le migrazioni.
 */
@SpringBootTest
@RequiresDocker
class EveryStoredEnumFitsItsCheckIT extends DatabaseIntegrationTestBase {

    /**
     * Valori che il {@code CHECK} non ammette apposta, con il perché: non si salvano mai, e il
     * modello lo fa rispettare prima del database.
     */
    private static final Map<String, String> NEVER_STORED = Map.of(
            "planned_sessions.skip_reason=MOVED",
            "una seduta spostata non e' saltata: PlannedSession.skip lo rifiuta");

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("ogni valore di un enum salvato come testo è ammesso dal CHECK della colonna")
    void everyValueFits() {
        List<String> outside = new ArrayList<>();
        int compared = 0;
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
        for (var candidate : scanner.findCandidateComponents("app.hybrx.model")) {
            Class<?> entity = load(candidate.getBeanClassName());
            Table table = entity.getAnnotation(Table.class);
            if (table == null) {
                continue;
            }
            for (Field field : entity.getDeclaredFields()) {
                Enumerated enumerated = field.getAnnotation(Enumerated.class);
                Column column = field.getAnnotation(Column.class);
                if (enumerated == null || enumerated.value() != EnumType.STRING || column == null
                        || column.name().isEmpty()) {
                    continue;
                }
                Set<String> allowed = allowedBy(table.name(), column.name());
                if (allowed.isEmpty()) {
                    continue;
                }
                compared++;
                for (Object value : field.getType().getEnumConstants()) {
                    String key = table.name() + "." + column.name() + "=" + ((Enum<?>) value).name();
                    if (!allowed.contains(((Enum<?>) value).name()) && !NEVER_STORED.containsKey(key)) {
                        outside.add(key);
                    }
                }
            }
        }
        assertThat(compared).as("le colonne con un CHECK sono lette davvero").isGreaterThanOrEqualTo(12);
        assertThat(outside)
                .as("un valore dell'enum che il CHECK rifiuta: una migrazione nuova che lo ammette, o"
                        + " una voce in NEVER_STORED con il perche' e il punto che lo impedisce")
                .isEmpty();
    }

    /** I valori della lista {@code IN (...)} di un CHECK sulla colonna, come PostgreSQL la riscrive. */
    private Set<String> allowedBy(String table, String column) {
        Pattern onColumn = Pattern.compile("\\(?" + Pattern.quote(column) + "\\)?(?:::text)?\\s*=\\s*ANY");
        Set<String> values = new LinkedHashSet<>();
        for (String definition : jdbc.queryForList("""
                SELECT pg_get_constraintdef(c.oid)
                  FROM pg_constraint c JOIN pg_class t ON t.oid = c.conrelid
                 WHERE c.contype = 'c' AND t.relname = ?""", String.class, table)) {
            if (!onColumn.matcher(definition).find()) {
                continue;
            }
            Matcher quoted = Pattern.compile("'([^']*)'").matcher(definition);
            while (quoted.find()) {
                values.add(quoted.group(1));
            }
        }
        return values;
    }

    private static Class<?> load(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(name, e);
        }
    }
}
