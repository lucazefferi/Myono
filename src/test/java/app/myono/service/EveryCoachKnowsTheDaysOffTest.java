package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import app.myono.dto.AvailableWeek;
import app.myono.dto.DayAvailability;

/**
 * Ogni coach sa in quali giorni l'atleta non si allena.
 *
 * <p>Luca, 03/10: <i>«il modello, se fa un'azione, si deve portare in pancia come dato fisso anche tutti i dati contenuti in
 * stile di vita e orari, come fa per il profilo»</i>. Dal 13/11 le ore non ci sono più (Luca: <i>«Togliamo la gestione degli
 * orari»</i>): il blocco dice i giorni di riposo, quelli dei piani e quelli toccati in «Riorganizza» per una settimana, e che
 * le ore non le sa. Le tre superfici che hanno il profilo - la chat, i riquadri della home, il ritratto di chi scrive un piano o
 * una scheda - lo chiamano nel sorgente, come per gli infortuni e le note.
 */
class EveryCoachKnowsTheDaysOffTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 5);

    /** Sabato e domenica di riposo dal piano; questa settimana mercoledì toccato riposo, e domenica toccata «mi alleno». */
    private static List<DayAvailability> thisWeek() {
        return java.util.Arrays.stream(DayOfWeek.values()).map(day -> switch (day) {
            case WEDNESDAY -> new DayAvailability(day, false, true);
            case SATURDAY -> new DayAvailability(day, false, false);
            case SUNDAY -> new DayAvailability(day, true, true);
            default -> new DayAvailability(day, true, false);
        }).toList();
    }

    private static List<DayAvailability> everyDay() {
        return java.util.Arrays.stream(DayOfWeek.values()).map(day -> new DayAvailability(day, true, false)).toList();
    }

    @Test
    @DisplayName("i giorni di riposo per settimana, i tocchi detti a parte, e niente ore")
    void theRestDaysAreWrittenByWeek() {
        String block = DaysOff.render(List.of(new AvailableWeek(MONDAY, thisWeek(), true),
                new AvailableWeek(MONDAY.plusWeeks(1), everyDay(), false)));

        assertThat(block).startsWith(DaysOff.HEADER)
                .contains("a rest day is a REST day")
                .contains("Their hours are not known")
                .contains("- Week of 2026-10-05 (this week, already sorted out by them): rest on Wed, Sat;"
                        + " changed by them for this week only: Wed rest, Sun trains")
                .contains("- Week of 2026-10-12 (next week): no rest day")
                .doesNotContain(" min").doesNotContain("prefers");
    }

    @Test
    @DisplayName("l'impronta cambia con un riposo, non con il lunedì né con un giorno toccato prima del 30/11")
    void theFingerprintFollowsTheDays() {
        java.util.UUID athlete = java.util.UUID.randomUUID();
        var repository = org.mockito.Mockito.mock(app.myono.repository.WeekAvailabilityRepository.class);
        DaysOff daysOff = new DaysOff(new WeekAvailabilityService(repository));
        String free = daysOff.fingerprint(athlete, MONDAY);
        org.mockito.Mockito.when(repository.planDaysOff(org.mockito.ArgumentMatchers.eq(athlete),
                org.mockito.ArgumentMatchers.any())).thenReturn(List.of("SUNDAY"));
        String sundayOff = daysOff.fingerprint(athlete, MONDAY);
        assertThat(sundayOff).isNotEqualTo(free);
        assertThat(daysOff.fingerprint(athlete, MONDAY.plusWeeks(1))).as("un lunedì nuovo, gli stessi giorni").isEqualTo(sundayOff);

        org.mockito.Mockito.when(repository.read(athlete, MONDAY)).thenReturn(java.util.Optional.of(
                new app.myono.repository.WeekAvailabilityRepository.Stored(false, java.util.Map.of(DayOfWeek.SUNDAY, true))));
        assertThat(daysOff.fingerprint(athlete, MONDAY)).as("un giorno toccato non si legge più (revisione del 30/11)")
                .isEqualTo(sundayOff);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ChatService", "DashboardCommentService", "AthletePortrait"})
    @DisplayName("la chat, i riquadri e il ritratto leggono i giorni di riposo, come il profilo")
    void everySurfaceWithAProfileReadsTheDaysOff(String surface) throws IOException {
        String source = Files.readString(
                Path.of("src/main/java/app/myono/service/" + surface + ".java"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)//.*$", "");
        assertThat(source).as(surface).contains("daysOff.appendTo(");
    }
}
