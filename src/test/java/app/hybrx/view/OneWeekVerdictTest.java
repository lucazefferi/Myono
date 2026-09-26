package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.NextWorkout;
import app.hybrx.model.SportType;

/**
 * One reading of the week, and it is the one about targets.
 *
 * <p>Reported with both circled in red, in the same card, eight lines apart: <i>"hai saltato
 * qualcosa, ma sei ancora in tempo: resta 1 seduta e 1 giorno"</i> above <i>"la settimana è
 * completa. Tutto il resto è in più"</i>. Then: <i>"perché questa discordanza? È corretto quello
 * sotto, mostriamo solo un'informazione e che sia quella corretta, fornita dopo ogni allenamento.
 * Lascia solo box di sopra, quello con bordino colorato."</i>
 *
 * <p>They disagreed because they counted different things. The strip counted rows on the calendar,
 * so a run moved from Thursday to Sunday left a row unticked for ever; the card counted the weekly
 * targets the athlete gave themselves, and that run met one. Both cannot be the verdict, and the
 * athlete named the right one.
 *
 * <p>So: the sentence is computed from the gaps, and printed once — in the box with the coloured
 * edge, which is the one that was asked to stay.
 */
class OneWeekVerdictTest {

    private static final Path STRIP =
            Path.of("src/main/resources/templates/fragments/week-strip.html");
    private static final Path CARD =
            Path.of("src/main/resources/templates/fragments/next-workout.html");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static NextWorkout week(List<NextWorkout.Gap> gaps, boolean hasTargets) {
        return new NextWorkout(gaps, hasTargets, null, false);
    }

    /** Targets declared and every one of them met: the sentence the athlete kept. */
    @Test
    @DisplayName("no gaps left, with targets on file, is a finished week")
    void aMetWeekIsComplete() {
        NextWorkout met = week(List.of(), true);

        assertThat(met.isWeekMet()).isTrue();
        assertThat(met.hasSomethingLeft()).isFalse();
    }

    /**
     * And an empty gap list on its own means nothing.
     *
     * <p>This is why the flag exists. Somebody who has declared no target at all also has no gaps,
     * and telling them their week is complete would be congratulating them on a week nobody wrote.
     */
    @Test
    @DisplayName("no targets is not a finished week")
    void noTargetsIsNotAFinishedWeek() {
        NextWorkout blank = week(List.of(), false);

        assertThat(blank.isWeekMet()).isFalse();
        assertThat(blank.hasSomethingLeft()).isFalse();
    }

    @Test
    @DisplayName("something outstanding is listed, not summarised as a count of rows")
    void whatIsLeftIsNamed() {
        NextWorkout owing = week(List.of(
                new NextWorkout.Gap(SportType.RUNNING, new BigDecimal("7.0"), null),
                new NextWorkout.Gap(SportType.STRENGTH, null, 1)), true);

        assertThat(owing.hasSomethingLeft()).isTrue();
        assertThat(owing.isWeekMet()).isFalse();
        assertThat(owing.gaps().get(0).isDistance()).isTrue();
        assertThat(owing.gaps().get(1).sessionsLeft()).isEqualTo(1);
    }

    /** The verdict is in the bordered box, and it reads nextWorkout rather than the calendar. */
    @Test
    @DisplayName("the strip prints the verdict, from the targets")
    void theStripCarriesTheOnlyVerdict() throws IOException {
        String strip = read(STRIP);

        assertThat(strip).contains("nextWorkout.isWeekMet()");
        assertThat(strip)
                .as("the calendar tally is gone: it is what produced the other sentence")
                .doesNotContain("weekGlance.verdict");
    }

    /**
     * E la lista di cio' che manca non si stampa piu'.
     *
     * <p><b>Cancellata con una croce sullo schermo:</b> <i>"elimina il commento sotto al calendario e
     * sostituiscilo col reminder del prossimo evento salvato... l'utente vede già cosa manca e cosa
     * no"</i>. Aveva ragione: le sette colonne sopra portano gia' la spunta, la croce, la disciplina
     * e i chilometri previsti di ogni giorno, e quella frase li rileggeva in prosa — la stessa cosa
     * nella forma che si legge piu' lentamente, sotto quella che si legge senza leggere.
     *
     * <p>{@code gaps()} resta e non e' codice morto: e' quello che il coach legge per sapere cosa
     * manca davvero alla settimana. Qui smette solo di essere stampato — il che e' il motivo per cui
     * questo test guarda il template e non il DTO.
     */
    @Test
    @DisplayName("what is still missing is no longer read back to the athlete")
    void theListOfWhatIsLeftIsGoneFromThePage() throws IOException {
        String strip = read(STRIP);

        // Senza commenti: quello che spiega perche' la frase se n'e' andata nomina, per forza,
        // proprio la cosa che non deve piu' esserci. Sesta occorrenza della trappola in CLAUDE.md.
        String markup = strip.replaceAll("(?s)<!--.*?-->", " ");
        assertThat(markup)
                .as("ne' la frase")
                .doesNotContain("week.verdict.left")
                .as("ne' le sue parti")
                .doesNotContain("week-left-gap")
                .doesNotContain("hasSomethingLeft");
        // Al suo posto la cosa che le sette colonne non possono dire: quanto manca alla prossima
        // data segnata, perche' una gara puo' essere fra cinque mesi - "elimina il commento sotto al
        // calendario e sostituiscilo col reminder del prossimo evento salvato". Nel primo taglio del
        // 26/09 era salita in «Oggi», come nel mock; dopo le verifiche e' tornata qui, dove quella
        // frase la voleva.
        assertThat(markup)
                .as("al suo posto la prossima data segnata")
                .contains("~{fragments/week-strip :: nextDates}")
                .contains("eventRow(${nextEvent}, 'dashboard')");
        String today = Files.readString(
                Path.of("src/main/resources/templates/fragments/home-today.html"),
                StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", " ");
        assertThat(today)
                .as("e non anche in «Oggi»: la stessa data due volte sulla stessa schermata")
                .doesNotContain("nextEvent");
    }

    /** And the card below prints no second one. */
    @Test
    @DisplayName("the card under the strip says nothing about the week any more")
    void theCardHasNoSecondVerdict() throws IOException {
        String card = read(CARD);

        assertThat(card).doesNotContain("next.weekMet");
        assertThat(card).doesNotContain("next.kmLeft");
        assertThat(card).doesNotContain("next.sessionsLeft");
        assertThat(card)
                .as("the strip is still drawn there - it is the columns that were kept")
                .contains("fragments/week-strip :: strip");
    }
}
