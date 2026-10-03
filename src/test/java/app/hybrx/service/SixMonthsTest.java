package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.HistoryRow;
import app.hybrx.dto.RecordRow;
import app.hybrx.model.AthleteInjury;
import app.hybrx.model.DailyCheckIn;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.RecordArea;
import app.hybrx.model.WeightEntry;

/**
 * Il riassunto dei sei mesi, mese per mese e per ogni disciplina (Luca, 03/10: «dettagliato il più
 * possibile, senza esagerare con i costi, non solo di corsa ma tutti gli sport, gare, infortuni»): una
 * riga per mese con sedute, chilometri e ore per disciplina, programma fatto, medie del check-up e peso;
 * sotto gli infortuni del periodo e i record stabiliti. Contato da Java dalle letture che ci sono già.
 */
class SixMonthsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 3);
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    private static HistoryRow run(LocalDate day, double km, int minutes) {
        return new HistoryRow(HistoryRow.Kind.ACTIVITY, UUID.randomUUID(), at(day), "Corsa", "RUNNING", km, minutes,
                null, null, null, false, null);
    }

    private static HistoryRow gym(LocalDate day) {
        return new HistoryRow(HistoryRow.Kind.GYM, UUID.randomUUID(), at(day), "Gambe", null, null, 55,
                null, 12, 12, false, null);
    }

    private static Instant at(LocalDate day) {
        return day.atTime(18, 0).atZone(ROME).toInstant();
    }

    private static PlannedSession booked(LocalDate day, PlannedStatus status) {
        PlannedSession session = mock(PlannedSession.class);
        when(session.getPlannedOn()).thenReturn(day);
        when(session.getStatus()).thenReturn(status);
        return session;
    }

    private static DailyCheckIn checkUp(LocalDate day, int sleep, int fatigue, int stress) {
        DailyCheckIn checkIn = mock(DailyCheckIn.class);
        when(checkIn.getCheckInDate()).thenReturn(day);
        when(checkIn.getSleepQuality()).thenReturn(sleep);
        when(checkIn.getFatigueLevel()).thenReturn(fatigue);
        when(checkIn.getStressLevel()).thenReturn(stress);
        return checkIn;
    }

    private static WeightEntry weighed(LocalDate day, String kg) {
        WeightEntry entry = mock(WeightEntry.class);
        when(entry.getWeighedOn()).thenReturn(day);
        when(entry.getWeightKg()).thenReturn(new BigDecimal(kg));
        return entry;
    }

    private static AthleteInjury injury(String name, LocalDate from, LocalDate to) {
        AthleteInjury injury = mock(AthleteInjury.class);
        when(injury.getName()).thenReturn(name);
        when(injury.getStartedOn()).thenReturn(from);
        when(injury.getResolvedOn()).thenReturn(to);
        return injury;
    }

    @Test
    @DisplayName("un mese e' una riga: discipline con km e ore, programma fatto, check-up medi, peso medio")
    void aMonthIsOneLine() {
        LocalDate may = LocalDate.of(2026, 5, 10);
        String block = SixMonths.render(TODAY, ROME,
                List.of(run(may, 10.0, 55), run(may.plusDays(2), 12.5, 70), gym(may.plusDays(1))),
                List.of(booked(may, PlannedStatus.DONE), booked(may.plusDays(2), PlannedStatus.DONE),
                        booked(may.plusDays(4), PlannedStatus.SKIPPED)),
                List.of(checkUp(may, 4, 3, 2), checkUp(may.plusDays(1), 3, 3, 2)),
                List.of(weighed(may, "74.6"), weighed(may.plusDays(3), "75.0")),
                List.of(), Map.of(), List.of(20.0, 22.0));

        assertThat(block)
                .startsWith("\nSIX MONTHS, MONTH BY MONTH")
                .contains("- 2026-05: running 2 sessions, 23 km, 2.1 h; strength 1 sessions, 0.9 h; plan done 2 of 3;"
                        + " check-ups 2: sleep 3.5/5, fatigue 3.0/5, stress 2.0/5; weight 74.8 kg avg\n")
                .contains("- 2026-04: nothing recorded\n")
                .contains("- 2026-10: nothing recorded\n")
                .contains("Weekly km over the last 26 weeks")
                .contains("INJURIES IN THE PERIOD: none\n")
                .contains("RECORDS SET IN THE PERIOD: none\n");
        assertThat(block.split("\n")).as("sette mesi, dal parziale di aprile al parziale di ottobre")
                .filteredOn(line -> line.startsWith("- 2026-")).hasSize(7);
    }

    @Test
    @DisplayName("gli infortuni del periodo con le date, i record stabiliti nel periodo, e il tetto detto")
    void injuriesAndRecordsInThePeriod() {
        RecordArea area = RecordArea.values()[0];
        RecordRow old = new RecordRow("10k", "10 km", "48:30", LocalDate.of(2025, 11, 2), null, null, null, null);
        RecordRow fresh = new RecordRow("10k", "10 km", "46:12", LocalDate.of(2026, 5, 11), null, null, null, null);
        String block = SixMonths.render(TODAY, ROME, List.of(), List.of(), List.of(), List.of(),
                List.of(injury("Ginocchio sinistro", LocalDate.of(2026, 9, 12), null),
                        injury("Polpaccio destro", LocalDate.of(2026, 8, 3), LocalDate.of(2026, 9, 20)),
                        injury("Spalla", LocalDate.of(2025, 1, 1), LocalDate.of(2025, 2, 1))),
                Map.of(area, List.of(old, fresh)), List.of());

        assertThat(block)
                .contains("INJURIES IN THE PERIOD: Ginocchio sinistro from 2026-09-12, still open;"
                        + " Polpaccio destro from 2026-08-03 to 2026-09-20\n")
                .doesNotContain("Spalla")
                .contains("RECORDS SET IN THE PERIOD: " + area.id() + ", 10 km: 46:12 (2026-05-11)\n")
                .doesNotContain("48:30");
    }

    @Test
    @DisplayName("un allenamento fuori dal mese del fuso non finisce nel mese sbagliato")
    void theMonthIsTheAthletesMonth() {
        // Le 00:30 del 1° giugno a Roma sono ancora il 31 maggio in UTC: il mese e' quello dell'atleta.
        Instant earlyJune = LocalDate.of(2026, 6, 1).atTime(0, 30).atZone(ROME).toInstant();
        HistoryRow row = new HistoryRow(HistoryRow.Kind.ACTIVITY, UUID.randomUUID(), earlyJune, "Corsa", "RUNNING",
                8.0, 40, null, null, null, false, null);
        assertThat(earlyJune.atZone(ZoneOffset.UTC).toLocalDate()).isEqualTo(LocalDate.of(2026, 5, 31));

        String block = SixMonths.render(TODAY, ROME, List.of(row), List.of(), List.of(), List.of(), List.of(),
                Map.of(), List.of());

        assertThat(block).contains("- 2026-06: running 1 sessions, 8 km").contains("- 2026-05: nothing recorded");
    }
}
