package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import app.hybrx.dto.LifestyleGrid;
import app.hybrx.repository.LifestyleRepository;

/**
 * Ogni coach sa quando l'atleta può allenarsi e quando lavora.
 *
 * <p>Luca, 03/10: <i>«il modello, se fa un'azione, si deve portare in pancia come dato fisso anche tutti
 * i dati contenuti in stile di vita e orari, come fa per il profilo»</i>. La pagina c'era dal 30/09 e
 * nessun prompt la leggeva. Qui il blocco si rende da una griglia vera, e le tre superfici che hanno il
 * profilo - la chat, i riquadri della home, il ritratto di chi scrive un piano o una scheda - lo
 * chiamano nel sorgente, come per gli infortuni e le note.
 */
class EveryCoachKnowsTheHoursTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 5);

    /** Lunedì: lavoro 8-18 e allenamento 18-22; martedì solo mattina presto; il resto vuoto. */
    private static LifestyleGrid aWeek() {
        StringBuilder cells = new StringBuilder(".".repeat(LifestyleGrid.SIZE));
        for (int slot = 4; slot < 9; slot++) {
            cells.setCharAt(LifestyleGrid.index(0, slot), 'L');
        }
        cells.setCharAt(LifestyleGrid.index(0, 9), 'A');
        cells.setCharAt(LifestyleGrid.index(0, 10), 'A');
        cells.setCharAt(LifestyleGrid.index(1, 3), 'A');
        return new LifestyleGrid(cells.toString());
    }

    @Test
    @DisplayName("una settimana tipo si legge per giorno, a intervalli, e il vuoto e' detto non disponibile")
    void aTypicalWeekIsWrittenByDay() {
        String block = LifestyleHours.render(new LifestyleRepository.Settings("TIPO", aWeek()), Map.of(), MONDAY);

        assertThat(block)
                .contains("a slot not listed is NOT available")
                .contains("They set a typical week that repeats")
                .contains("Week of 2026-10-05 (this week): Mon train 18-22, work 08-18; Tue train 06-08; Wed -")
                .contains("Week of 2026-10-12 (next week): Mon train 18-22, work 08-18");
    }

    @Test
    @DisplayName("con i turni ogni settimana ha la sua griglia, e quella non compilata lo dice")
    void shiftsAreWeekByWeek() {
        String block = LifestyleHours.render(new LifestyleRepository.Settings("TURNI", LifestyleGrid.empty()),
                Map.of(MONDAY, aWeek()), MONDAY);

        assertThat(block)
                .contains("They work shifts and set each week on its own")
                .contains("(this week): Mon train 18-22, work 08-18")
                .contains("(next week): not filled in for this week");
    }

    @Test
    @DisplayName("l'impronta sono le fasce, non le date: un lunedi' nuovo non riscrive i riquadri, una fascia cambiata si'")
    void theFingerprintHasNoDates() {
        LifestyleRepository.Settings typical = new LifestyleRepository.Settings("TIPO", aWeek());

        assertThat(LifestyleHours.fingerprint(typical, Map.of(), MONDAY))
                .isEqualTo(LifestyleHours.fingerprint(typical, Map.of(), MONDAY.plusWeeks(1)))
                .isNotEqualTo(LifestyleHours.fingerprint(
                        new LifestyleRepository.Settings("TIPO", LifestyleGrid.empty()), Map.of(), MONDAY));
        assertThat(LifestyleHours.render(typical, Map.of(), MONDAY))
                .as("il testo invece porta le date, e va bene cosi'")
                .isNotEqualTo(LifestyleHours.render(typical, Map.of(), MONDAY.plusWeeks(1)));
        assertThat(LifestyleHours.fingerprint(null, Map.of(), MONDAY)).isEqualTo("none");
    }

    @Test
    @DisplayName("niente compilato: il coach e' avvertito, e non immagina")
    void nothingFilledInSaysSo() {
        assertThat(LifestyleHours.render(null, Map.of(), MONDAY))
                .contains("Not filled in yet. Assume nothing about their hours");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ChatService", "DashboardCommentService", "AthletePortrait"})
    @DisplayName("la chat, i riquadri e il ritratto leggono gli orari, come il profilo")
    void everySurfaceWithAProfileReadsTheHours(String surface) throws IOException {
        String source = Files.readString(
                Path.of("src/main/java/app/hybrx/service/" + surface + ".java"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)//.*$", "");
        assertThat(source).as(surface).contains("hours.appendTo(");
    }
}
