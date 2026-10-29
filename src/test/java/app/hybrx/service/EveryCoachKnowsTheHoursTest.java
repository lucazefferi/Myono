package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.time.DayOfWeek;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import app.hybrx.dto.AvailableWeek;
import app.hybrx.dto.DayAvailability;
import app.hybrx.model.DayMoment;
import app.hybrx.model.SportType;

/**
 * Ogni coach sa quando l'atleta può allenarsi.
 *
 * <p>Luca, 03/10: <i>«il modello, se fa un'azione, si deve portare in pancia come dato fisso anche tutti
 * i dati contenuti in stile di vita e orari, come fa per il profilo»</i>. La pagina c'era dal 30/09 e
 * nessun prompt la leggeva. Qui il blocco si rende da una settimana vera - dal 29/10 i sette giorni, con i minuti, i momenti e
 * la disciplina preferita -, e le tre superfici che hanno il profilo - la chat, i riquadri della home, il ritratto di chi scrive
 * un piano o una scheda - lo chiamano nel sorgente, come per gli infortuni e le note.
 */
class EveryCoachKnowsTheHoursTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 5);

    /** Lunedì 90 minuti la sera con la corsa, martedì un'ora il mattino o la sera, il resto riposo. */
    private static List<DayAvailability> aWeek() {
        return java.util.Arrays.stream(DayOfWeek.values()).map(day -> switch (day) {
            case MONDAY -> new DayAvailability(day, 90, Set.of(DayMoment.EVENING), SportType.RUNNING);
            case TUESDAY -> new DayAvailability(day, 60, Set.of(DayMoment.EVENING, DayMoment.MORNING), null);
            default -> DayAvailability.rest(day);
        }).toList();
    }

    @Test
    @DisplayName("la settimana si legge per giorno, con i minuti e i momenti; il riposo è detto, la disciplina è un desiderio")
    void aWeekIsWrittenByDay() {
        String block = LifestyleHours.render(List.of(
                new AvailableWeek(MONDAY, aWeek(), AvailableWeek.State.CONFIRMED, null),
                new AvailableWeek(MONDAY.plusWeeks(1), aWeek(), AvailableWeek.State.COPIED, MONDAY)));

        assertThat(block)
                .contains("a day without time is a REST day")
                .contains("A preferred discipline is a wish, not a rule")
                .contains("Week of 2026-10-05 (this week, confirmed by them): Mon 90 min, evening 19-22 (prefers RUNNING);"
                        + " Tue 60 min, morning 6-10, evening 19-22; Wed rest")
                .contains("Week of 2026-10-12 (next week, copied from the week of 2026-10-05, which counts until they"
                        + " change it): Mon 90 min");
    }

    @Test
    @DisplayName("niente impostato: il coach è avvertito, e non immagina")
    void nothingSetSaysSo() {
        assertThat(LifestyleHours.render(List.of(AvailableWeek.neverSet(MONDAY), AvailableWeek.neverSet(MONDAY.plusWeeks(1)))))
                .contains("Not set yet. Assume nothing about their hours");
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
