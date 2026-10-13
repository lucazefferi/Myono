package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una seduta spuntata a mano è un allenamento fatto, e conta nella settimana.
 *
 * <p><b>Il report.</b> <i>"Non mi mancano due sedute di camminata, al massimo solo una."</i> La
 * camminata era stata fatta e spuntata sull'agenda, ma la riga che dice cosa manca per chiudere la
 * settimana la contava ancora da fare: il conto leggeva soltanto {@code activities}, cioè quello che
 * arriva da un orologio o che l'atleta inserisce come attività. Una seduta programmata e spuntata
 * non passa di lì, e non contarla significa chiedere all'atleta una cosa che ha già fatto.
 *
 * <p><b>Perché non ci sono doppi conteggi.</b> Le giornate sono un insieme di date, non una somma: se
 * un'attività e una seduta spuntata cadono sullo stesso giorno per la stessa disciplina — che è
 * quello che succede sempre quando una corsa arriva dall'orologio e chiude la seduta da sola — quel
 * giorno c'era già e resta uno. È la stessa proprietà per cui questo conto guarda le giornate e non
 * le righe, estesa a una seconda sorgente; {@code WeeklySessionsAreDaysTest} tiene ferma la prima
 * metà della regola e questo la seconda.
 *
 * <p><b>E perché i chilometri no.</b> Una seduta spuntata a mano non porta nessuna distanza:
 * {@code actual_km} non è una colonna di quella tabella, è quello che ci mette l'attività che ha
 * chiuso la seduta. Di una camminata spuntata e basta si sa che è stata fatta, non quanto è stata
 * lunga — e inventarle una distanza per far quadrare un bersaglio in chilometri sarebbe peggio del
 * difetto che questo risolve.
 */
class TickedSessionsCountTest {

    private static final Path REPOSITORY =
            Path.of("src/main/java/app/hybrx/repository/WeekProgressRepository.java");

    private static String source() throws IOException {
        // Senza commenti: qui sopra e nel sorgente le parole "planned_sessions" e "actual_km"
        // compaiono nelle spiegazioni, ed è la trappola in cui questo progetto è già caduto più
        // volte - un test che cerca una stringa trova il commento che spiega perché non deve esserci.
        return Files.readString(REPOSITORY, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)//.*$", "");
    }

    @Test
    @DisplayName("le sedute spuntate come fatte entrano nel conto della settimana")
    void tickedSessionsAreCounted() throws IOException {
        String source = source();

        assertThat(source)
                .as("la seconda sorgente è la tabella delle sedute programmate")
                .contains("FROM planned_sessions")
                .contains("status = 'DONE'");
        assertThat(source)
                .as("e confluisce nello stesso insieme di giornate della prima, che è ciò che rende"
                        + " impossibile contare due volte lo stesso giorno")
                .containsPattern("daysBySport\\.computeIfAbsent\\([\\s\\S]{0,120}"
                        + "rs\\.getDate\\(\"planned_on\"\\)");
    }

    @Test
    @DisplayName("una seduta spuntata non aggiunge chilometri")
    void tickedSessionsBringNoDistance() throws IOException {
        String source = source();

        // Dal metodo delle sedute spuntate: dal 13/10 la query degli allenamenti legge anche lei planned_sessions, per lo
        // sport della seduta che un allenamento ha chiuso, e i suoi metri sono quelli dell'allenamento.
        int ticked = source.indexOf("private void addTickedByHand");
        assertThat(ticked).as("la query sulle sedute spuntate esiste").isGreaterThan(-1);
        assertThat(source.substring(ticked))
                .as("da qui in poi non si tocca il conto dei metri: di una seduta spuntata non si"
                        + " sa quanto è stata lunga")
                .doesNotContain("metersBySport");
    }

    /**
     * Il giorno resta quello dell'atleta.
     *
     * <p>{@code planned_on} è già una data e non un istante, quindi non va convertita — ma il
     * confine della settimana sì: arriva come istante e diventa la data che è nel fuso dell'atleta,
     * non in UTC, o una seduta di lunedì mattina cadrebbe fuori dalla sua stessa settimana.
     */
    @Test
    @DisplayName("il confine della settimana è nel fuso dell'atleta")
    void theWeekStartsWhereTheAthleteLives() throws IOException {
        assertThat(source())
                .contains("weekStart.atZone(zone).toLocalDate()");
    }
}
