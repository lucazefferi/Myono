package app.hybrx;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * I valori che un {@code CHECK} ammette per ogni sua colonna, letti dalla definizione che PostgreSQL
 * riscrive ({@code pg_get_constraintdef}).
 *
 * <p>Quattro grafie, perché PostgreSQL ne scrive tre per una colonna di testo e una per un array: {@code IN (...)} diventa
 * {@code (col)::text = ANY ((ARRAY['a'::character varying, ...])::text[])} su un {@code varchar} e
 * {@code col = ANY (ARRAY['a'::text, ...])} su un {@code text}; un {@code IN} con un valore solo
 * diventa {@code (col)::text = 'a'::text}; e un {@code OR} resta una fila di uguaglianze. Ogni
 * valore va alla colonna davanti a cui sta, non a tutto il vincolo: su un {@code CHECK} a due colonne
 * i valori di una non valgono per l'altra. La prima versione ne vedeva una sola, e falliva aperta
 * sulle altre (scan, giro 5); {@code TheEnumGuardReadsEveryCheckTest} le prova tutte. La quarta è un array di
 * testo con le sue parole prese da un elenco, {@code col <@ ARRAY['a'::text, ...]} ({@code users.athlete_types},
 * V128): senza, il suo {@code CHECK} non era un elenco per questa lettura, e nessuno lo confrontava con l'enum.
 */
public final class CheckLists {

    private static final Pattern EQUALS = Pattern.compile(
            "\\(?\\b(\\w+)\\)?(?:::[\\w ]+)?\\s*(?:=\\s*(?:ANY\\s*\\(\\(?ARRAY\\[([^\\]]*)\\]|'([^']*)')"
                    + "|<@\\s*\\(?ARRAY\\[([^\\]]*)\\])");
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");

    private CheckLists() {
    }

    /** Colonna → valori ammessi, per una definizione. */
    public static Map<String, Set<String>> read(String definition) {
        Map<String, Set<String>> columns = new LinkedHashMap<>();
        Matcher each = EQUALS.matcher(definition);
        while (each.find()) {
            Set<String> values = columns.computeIfAbsent(each.group(1), c -> new LinkedHashSet<>());
            String list = each.group(2) != null ? each.group(2) : each.group(4);
            if (list != null) {
                Matcher quoted = QUOTED.matcher(list);
                while (quoted.find()) {
                    values.add(quoted.group(1));
                }
            } else {
                values.add(each.group(3));
            }
        }
        return columns;
    }

    /**
     * Il nome della colonna che Spring dà a un campo senza {@code @Column(name)}: un trattino basso
     * fra una minuscola e una maiuscola seguita da una minuscola ({@code CamelCaseToUnderscoresNamingStrategy}),
     * quindi {@code sessionKind} è {@code session_kind} e {@code zone2Type} è {@code zone2type}.
     */
    public static String column(String field) {
        StringBuilder name = new StringBuilder(field);
        for (int i = 1; i < name.length() - 1; i++) {
            if (Character.isLowerCase(name.charAt(i - 1)) && Character.isUpperCase(name.charAt(i))
                    && Character.isLowerCase(name.charAt(i + 1))) {
                name.insert(i++, '_');
            }
        }
        return name.toString().toLowerCase(java.util.Locale.ROOT);
    }
}
