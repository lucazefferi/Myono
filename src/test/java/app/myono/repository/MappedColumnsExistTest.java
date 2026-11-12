package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni colonna che un mapper legge per nome esiste nella SELECT che la dovrebbe produrre.
 *
 * <p><b>Il difetto, ed è mio, di stasera.</b> Per portare il passo fino al prompt ho aggiunto
 * {@code pace_s_km} alle due metà della UNION dello storico e ho dimenticato la <b>SELECT esterna</b>,
 * che elenca le colonne una per una invece di usare {@code *}. Da quel momento ogni lettura dello
 * storico ha risposto <b>500</b>: la pagina dello storico, e soprattutto
 * {@code POST /dashboard/comment/load}, che è quello che riscrive il commento sotto l'anello.
 *
 * <p>E con un 500 HTMX non sostituisce niente. Quindi il commento è rimasto quello delle 23:07,
 * senza nessun errore a schermo, per un'ora e mezza — mentre io spedivo correzioni che non potevano
 * arrivare e l'atleta rileggeva la stessa frase. <i>"Hai rotto qualcosa recentemente"</i>: sì, e non
 * era la regressione che avevo cercato, era questa, arrivata dopo.
 *
 * <p><b>Perché la suite non l'ha vista.</b> Nessun test qui esegue SQL — non c'è un database — quindi
 * una query sintatticamente valida che nomina una colonna inesistente passa tutti i controlli e
 * fallisce solo davanti all'atleta. Questo non esegue niente neanche lui, ma confronta le due liste
 * che devono corrispondere: i nomi che il mapper chiede e i nomi che la SELECT produce. È la stessa
 * forma di {@code NoteAgeingTest} — due posti che devono restare in riga, e un test che li tiene.
 */
class MappedColumnsExistTest {

    /** {@code rs.getString("kind")}, {@code nullableInt(rs, "duration_min")} e simili. */
    private static final Pattern READS = Pattern.compile(
            "(?:rs\\.get\\w+\\(|nullable\\w+\\(rs,\\s*)\"([a-z_][a-z0-9_]*)\"");

    /**
     * La lista di colonne della SELECT che esce: da {@code SELECT} fino a {@code FROM page}. Dal
     * giro 3 (S-166) lo storico prende prima la pagina e poi conta le serie delle sue righe: la
     * SELECT che produce le colonne del mapper e' quella sulla pagina, non quella sulla UNION.
     */
    private static final Pattern OUTER_SELECT = Pattern.compile(
            "SELECT ((?:(?!SELECT)[\\s\\S])*?)\\n\\s*FROM page p");

    @Test
    @DisplayName("lo storico: ogni colonna letta dal mapper è nella SELECT esterna")
    void theHistoryPageProducesEveryColumnItMaps() throws IOException {
        Path file = Path.of("src/main/java/app/myono/repository/TrainingHistoryRepository.java");
        String source = Files.readString(file, StandardCharsets.UTF_8);

        Matcher outer = OUTER_SELECT.matcher(source);
        assertThat(outer.find())
                .as("la query dello storico legge la pagina con una SELECT che elenca le colonne")
                .isTrue();
        String produced = outer.group(1);

        // I nomi letti dentro toRow, che è il mapper di quella query.
        int mapper = source.indexOf("private static HistoryRow toRow(");
        assertThat(mapper).as("il mapper esiste").isGreaterThan(-1);
        String body = source.substring(mapper, source.indexOf("\n    }", mapper));

        List<String> missing = new ArrayList<>();
        Matcher reads = READS.matcher(body);
        while (reads.find()) {
            String column = reads.group(1);
            if (!produced.contains(column)) {
                missing.add(column);
            }
        }

        assertThat(missing)
                .as("la SELECT esterna elenca le colonne una per una, quindi aggiungerne una alla"
                        + " UNION dentro non basta: la colonna non esce, e ogni lettura dello"
                        + " storico risponde 500. Colonne lette e non prodotte: %s", missing)
                .isEmpty();
    }
}
