package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Chi scrive un piano o una scheda riceve il ritratto completo, e il ritratto porta le note e gli infortuni.
 *
 * <p>Regola di Luca, 03/10: <i>«quando costruisce un piano o una scheda deve tenere conto di tutte le
 * info, abitudini e dati strutturati»</i>. Due superfici scrivevano qualcosa che resta per settimane, e
 * ognuna assemblava il suo contesto da sola: la scheda senza carichi né storico, la settimana senza
 * record, peso, recupero. La settimana proposta e' andata il 09/10 (L7); restano i due che scrivono una
 * scheda. Un fatto sul sorgente, come {@code EveryCoachReadsEveryNoteTest}: tutti e due chiamano
 * {@link AthletePortrait}, e il ritratto chiama a sua volta i blocchi che quelle due
 * prove accettano per suo tramite - altrimenti «legge le note attraverso il ritratto» sarebbe una
 * promessa che nessuno controlla.
 */
class EveryPlanWriterSeesTheWholePortraitTest {

    private static String source(String service) throws IOException {
        return Files.readString(
                Path.of("src/main/java/app/myono/service/" + service + ".java"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)//.*$", "");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GymPlanWriter", "GymPlanFromCatalog"})
    @DisplayName("chi scrive un piano o una scheda chiama il ritratto, e non ricopia i suoi pezzi")
    void everyPlanWriterCallsThePortrait(String writer) throws IOException {
        String source = source(writer);
        assertThat(source).as(writer).contains("portrait.appendTo(text, userId, ");
        assertThat(source).as(writer + ": il profilo e le note stanno nel ritratto, una volta")
                .doesNotContain("notes.appendTo(")
                .doesNotContain("injuries.appendTo(")
                .doesNotContain("- Age: ");
    }

    @Test
    @DisplayName("il ritratto porta le note, gli infortuni, le date, il volume, il peso, il recupero, il check-up, i record e i carichi")
    void thePortraitCarriesEveryPiece() throws IOException {
        String portrait = source("AthletePortrait");
        assertThat(portrait)
                .contains("notes.appendTo(text, userId, today, zone)")
                .contains("injuries.appendTo(text, userId, today)")
                .contains("daysOff.appendTo(text, userId, today)")
                .contains("events.forThePrompt(userId, today, zone)")
                .contains("dashboard.summaryFor(userId)")
                .contains("WeightTrendPrompt.appendTo(text, weights.trendFor(userId))")
                .contains("RecoveryFacts.appendTo(text, sleep.forThePrompt(userId), steps.forThePrompt(userId), today)")
                .contains("checkIns.lastDays(userId, CHECK_IN_DAYS)")
                .contains("history.records(userId, zone)")
                .contains("sixMonths.render(userId)")
                .contains("loadTrendsOfPlan(userId, card)");
    }
}
