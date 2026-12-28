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
 * record, peso, recupero. La settimana proposta e' andata il 09/10 (L7), e dal 28/11 le schede le progetta
 * una classe sola ({@link GymDesigner}; prima erano due). Dal 28/12 chi rilegge il piano intero e lo corregge
 * ({@link PlanReviewer}) lo legge anche lui. Un fatto sul sorgente, come
 * {@code EveryCoachReadsEveryNoteTest}: chi scrive una scheda chiama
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
    @ValueSource(strings = {"GymDesigner", "PlanReviewer"})
    @DisplayName("chi scrive un piano o una scheda chiama il ritratto, e non ricopia i suoi pezzi")
    void everyPlanWriterCallsThePortrait(String writer) throws IOException {
        String source = source(writer);
        assertThat(source).as(writer).containsPattern("portrait\\.appendTo\\(\\w+, userId, ");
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
                .contains("RecoveryFacts.appendTo(text, sleep.forThePrompt(userId), steps.forThePrompt(userId), heartForThePrompt(userId),")
                .contains("checkIns.lastDays(userId, CHECK_IN_DAYS)")
                .contains("history.records(userId, zone)")
                .contains("sixMonths.render(userId)")
                .contains("loadTrendsOfPlan(userId, card)");
    }
}
