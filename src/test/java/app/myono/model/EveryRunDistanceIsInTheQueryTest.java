package app.myono.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le cinque distanze sono scritte in due posti, e devono restare le stesse.
 *
 * <p>{@link RunDistance} è l'elenco che il modulo offre in un menu; la query dei record è quella
 * che ritaglia le stesse cinque dalle attività. <b>Se divergono, una distanza si può scegliere e
 * poi non si somma mai a quella misurata</b> — cioè torna esattamente il difetto che il menu è lì
 * per chiudere: «1 Km» scritto a mano e il chilometro misurato, due righe per la stessa cosa.
 *
 * <p>È la forma di {@code NoteAgeingTest}: quando una regola deve esistere in due posti, si scrive
 * la prova che li tiene in riga. E una lettura del testo è lo strumento giusto perché quello che si
 * confronta è un <b>fatto sul sorgente</b> — quali stringhe compaiono in una query — non un
 * comportamento.
 */
class EveryRunDistanceIsInTheQueryTest {

    private static final Path QUERY =
            Path.of("src/main/java/app/myono/repository/ActivityQueryRepository.java");

    /** Il metodo che ritaglia i record, senza commenti: il resto del file parla di altro. */
    private static String theRecordsQuery() throws IOException {
        String source = Files.readString(QUERY, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("//[^\n]*", "");
        int from = source.indexOf("records(UUID userId, java.time.ZoneId zone) {");
        assertThat(from).as("il metodo che ritaglia le distanze esiste ancora").isGreaterThan(0);
        int to = source.indexOf("\n    }", from);
        return source.substring(from, to < 0 ? source.length() : to);
    }

    @Test
    @DisplayName("ogni distanza che il menu offre è una che la query sa ritagliare")
    void theQueryKnowsEveryDistanceTheMenuOffers() throws IOException {
        String query = theRecordsQuery();

        for (RunDistance distance : RunDistance.values()) {
            assertThat(query)
                    .as("%s si può scegliere nel modulo: se la query non la ritaglia, un tempo"
                            + " scritto a mano su quella distanza non si somma mai a uno misurato,"
                            + " e diventano due righe per la stessa cosa", distance.id())
                    .contains("'" + distance.id() + "'");
        }
    }

    @Test
    @DisplayName("e ogni distanza che la query ritaglia è una che il menu offre")
    void theMenuOffersEveryDistanceTheQueryCuts() throws IOException {
        String query = theRecordsQuery();
        List<String> known = java.util.Arrays.stream(RunDistance.values())
                .map(RunDistance::id).toList();

        // Il verso opposto, che e' quello che fallisce aperto: una distanza aggiunta solo al SQL
        // sarebbe un record che compare da solo e che l'atleta non puo' scrivere.
        // Solo il CASE delle caselle: la provenienza del record ha un CASE suo, e il suo 'hand' non
        // e' una distanza (scan, giro 3, S-170).
        String cut = query.substring(query.indexOf("CASE WHEN distance_m BETWEEN"),
                query.indexOf("END AS bucket"));
        java.util.regex.Matcher buckets =
                java.util.regex.Pattern.compile("THEN '([a-z0-9]+)'").matcher(cut);
        List<String> found = new java.util.ArrayList<>();
        while (buckets.find()) {
            found.add(buckets.group(1));
        }

        assertThat(found).as("la query ritaglia davvero delle distanze").isNotEmpty();
        assertThat(known).as("ogni casella della query ha una voce nel menu")
                .containsAll(found.stream().distinct().toList());
    }

    @Test
    @DisplayName("e sono in ordine, dalla più corta alla più lunga")
    void theyAreInOrder() {
        List<Integer> metres = java.util.Arrays.stream(RunDistance.values())
                .map(RunDistance::metres).toList();

        assertThat(metres)
                .as("l'ordine dell'elenco E' l'ordine sullo schermo: 'valori ordinati dal piu'"
                        + " piccolo al piu' grande, sempre'")
                .isSorted();
    }

    @Test
    @DisplayName("e le fasce di metri di RunDistance.ofMetres sono quelle di ogni query che ritaglia le distanze")
    void theRangesAreTheQuerys() throws IOException {
        // 26/12: the assessment of a run reads its distance in Java, and a 5 km counted by Java and not by the records
        // query (or the other way round) would be held against a record that is not its own.
        String source = Files.readString(QUERY, StandardCharsets.UTF_8);
        java.util.regex.Matcher ranges = java.util.regex.Pattern
                .compile("BETWEEN\\s+(\\d+)\\s+AND\\s+(\\d+)\\s+THEN\\s+'([a-z0-9]+)'").matcher(source);
        int seen = 0;
        while (ranges.find()) {
            RunDistance distance = RunDistance.from(ranges.group(3));
            assertThat(distance).as("'%s' è una distanza", ranges.group(3)).isNotNull();
            assertThat(new int[] {distance.fromMetres(), distance.toMetres()}).as("%s", distance.id())
                    .containsExactly(Integer.parseInt(ranges.group(1)), Integer.parseInt(ranges.group(2)));
            seen++;
        }
        assertThat(seen).as("le fasce di più di una query").isGreaterThan(RunDistance.values().length);
    }
}
