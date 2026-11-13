package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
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
 * Al coach arriva un atleta solo, e la conoscenza pubblica non è mai un altro iscritto.
 *
 * <p><b>Chiesto in questi termini.</b> <i>"Il coach dovrà sempre commentare e consigliare basandosi
 * su due cose: i dati dell'utente e tutto ciò che può apprendere dalla conoscenza pubblica."</i> E
 * subito dopo, con l'accento che serve: <i>"conoscenza pubblica cioè dati generici reperibili
 * online, MAI i dati di altri utenti iscritti all'applicazione, è importantissimo."</i>
 *
 * <p>Il permesso di usare la conoscenza generale è nuovo, e apre una domanda che prima non si poneva:
 * <em>da dove</em> arriva ciò che il coach sa. Questo test tiene ferme le due metà della risposta.
 *
 * <p><b>La regola scritta, e la garanzia sotto.</b> Una frase nel prompt è una richiesta, e in due
 * giorni se ne sono viste quattro scavalcate. Quindi la parte che conta non è la frase: è che i dati
 * di un altro atleta <b>non entrino nel prompt</b>, perché ciò che non c'è non si può citare. Ogni
 * lettura che alimenta il coach filtra sull'id dell'atleta — spec §7.6 — e qui si controlla che le
 * letture aggiunte per dargli profondità non facciano eccezione.
 */
class OnlyThisAthleteReachesTheCoachTest {

    private static final Path ACTIVITIES =
            Path.of("src/main/java/app/myono/repository/ActivityQueryRepository.java");
    private static final Path RULES =
            Path.of("src/main/java/app/myono/service/DashboardCommentService.java");

    /**
     * Una query: un blocco di testo, e quelli che lo seguono uniti con {@code +} attraverso costanti o stringhe brevi.
     */
    private static final Pattern QUERY = Pattern.compile(
            "\"\"\".*?\"\"\"(?:(?:\\s*\\+\\s*(?:\"[^\"\\n]*\"|[\\w.]+))*\\s*\\+\\s*\"\"\".*?\"\"\")*",
            Pattern.DOTALL);

    /** Il divieto è scritto, e non per allusione. */
    @Test
    @DisplayName("la regola dice cosa NON è conoscenza pubblica, per esteso")
    void theRuleNamesWhatPublicDoesNotMean() throws IOException {
        String rules = Files.readString(RULES, StandardCharsets.UTF_8);

        assertThat(rules)
                .as("il permesso c'è")
                .contains("YOU HAVE TWO SOURCES AND YOU USE BOTH");
        assertThat(rules)
                .as("e il confine, detto senza scorciatoie: non basta \"solo i suoi dati\","
                        + " perché una media su altri iscritti non è un dato di nessuno in"
                        + " particolare ed è proprio la forma in cui la regola verrebbe aggirata")
                .contains("IT NEVER MEANS ANOTHER PERSON WHO USES THIS APPLICATION")
                .contains("not an average taken over them")
                // "not even anonymously" va a capo nel blocco di testo, quindi si cerca la meta'
                // che sta su una riga sola: e' il dettaglio che rende il divieto non aggirabile.
                .contains("even anonymously, not even as a number");
    }

    /**
     * E la garanzia vera: nessuna lettura che alimenta il coach può vedere un altro atleta.
     *
     * <p>Si leggono tutte le query di {@code ActivityQueryRepository} — è la classe che ha appena
     * ricevuto le due letture nuove, la progressione sulle distanze e il primo giorno di allenamento
     * — e si chiede che ognuna nomini {@code user_id}. Una query senza quel filtro non è un rischio
     * teorico: è il prompt di un atleta con dentro i numeri di un altro.
     */
    @Test
    @DisplayName("ogni query che alimenta il coach filtra sull'atleta")
    void everyQueryIsScopedToOneAthlete() throws IOException {
        String source = Files.readString(ACTIVITIES, StandardCharsets.UTF_8);

        // I blocchi di testo, che è come questa classe scrive le sue query. Una query sola può essere più blocchi uniti da
        // costanti («\"\"\" + " " + ActivityTime.SQL_A + " " + \"\"\"», dal 13/11, perché SpotBugs veda una costante):
        // si legge intera, o il primo pezzo, che non arriva al WHERE, sembrerebbe una lettura senza atleta.
        Matcher queries = QUERY.matcher(source);
        List<String> unscoped = new ArrayList<>();
        while (queries.find()) {
            String sql = queries.group();
            if (!sql.toUpperCase(java.util.Locale.ROOT).contains("SELECT")) {
                continue;
            }
            if (!sql.contains("user_id")) {
                int line = source.substring(0, queries.start()).split("\n", -1).length;
                unscoped.add("riga " + line + ": "
                        + sql.replace("\"\"\"", "").strip().lines().findFirst().orElse("?"));
            }
        }

        assertThat(unscoped)
                .as("una lettura senza user_id mette i numeri di un altro atleta nel prompt di"
                        + " questo, ed è la cosa che l'applicazione promette di non fare."
                        + " Query trovate senza filtro: %s", unscoped)
                .isEmpty();
    }

    /** Le due letture nuove, per nome, così nessuno le toglie da sotto il test di sopra. */
    @Test
    @DisplayName("la progressione e il primo giorno di allenamento sono per atleta")
    void theTwoNewReadsAreScoped() throws IOException {
        String source = Files.readString(ACTIVITIES, StandardCharsets.UTF_8);

        for (String method : new String[] {"distanceProgress", "firstTrainingDay"}) {
            // Prefisso e non firma intera: la progressione prende anche il fuso dell'atleta (S-045),
            // e il primo argomento resta l'id - che e' quello che questa prova guarda.
            int at = source.indexOf(" " + method + "(UUID userId");
            assertThat(at).as("%s esiste e prende l'id dell'atleta", method).isGreaterThan(-1);
            String body = source.substring(at, source.indexOf("\n    }", at));
            assertThat(body)
                    .as("%s deve filtrare sull'atleta", method)
                    .contains("user_id = ?");
        }
    }

    /** Nessuna delle query del coach guarda la tabella degli account altrui. */
    @Test
    @DisplayName("nessuna lettura del coach attraversa la tabella degli utenti")
    void nothingJoinsTheUsersTable() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main/java/app/myono/repository"))) {
            List<String> joins = files
                    .filter(path -> path.toString().endsWith("Repository.java"))
                    .flatMap(path -> {
                        try {
                            return Files.readString(path, StandardCharsets.UTF_8)
                                    .lines()
                                    .filter(line -> line.matches(".*\\bJOIN\\s+users\\b.*"))
                                    .map(line -> path.getFileName() + ": " + line.strip());
                        } catch (IOException unreadable) {
                            return Stream.of();
                        }
                    })
                    .toList();

            assertThat(joins)
                    .as("un JOIN su users in una lettura dell'atleta è il modo in cui i dati di"
                            + " qualcun altro arrivano in un prompt senza che nessuno lo voglia: %s",
                            joins)
                    .isEmpty();
        }
    }
}
