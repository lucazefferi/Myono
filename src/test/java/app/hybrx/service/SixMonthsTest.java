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
import app.hybrx.repository.ActivityQueryRepository.FirstOnRecord;
import app.hybrx.repository.ActivityQueryRepository.MonthFigures;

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
                List.of(), Map.of(), List.of(20.0, 22.0), List.of(), List.of(), List.of());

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
                Map.of(area, List.of(old, fresh)), List.of(), List.of(), List.of(), List.of());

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
                Map.of(), List.of(), List.of(), List.of(), List.of());

        assertThat(block).contains("- 2026-06: running 1 sessions, 8 km").contains("- 2026-05: nothing recorded");
    }

    /**
     * Luca, 04/10: alla domanda «come era la cadenza quando ho iniziato a correre?» la chat ha risposto
     * di non avere i dati, e poi <i>«deve valere per tutti i dati presenti nei grafici»</i>. Un mese
     * porta le medie di quello che la pagina dell'allenamento disegna, nell'unità di chi fa lo sport:
     * la cadenza della corsa e del trail in passi con tutti e due i piedi, quella della bici com'è.
     */
    @Test
    @DisplayName("ogni disciplina del mese porta passo, frequenza, cadenza, potenza e dislivello dei grafici")
    void aMonthCarriesWhatTheChartsShow() {
        LocalDate may = LocalDate.of(2026, 5, 10);
        HistoryRow ride = new HistoryRow(HistoryRow.Kind.ACTIVITY, UUID.randomUUID(), at(may.plusDays(3)), "Giro",
                "CYCLING", 60.0, 120, null, null, null, false, null);
        HistoryRow trail = new HistoryRow(HistoryRow.Kind.ACTIVITY, UUID.randomUUID(), at(may.plusDays(5)), "Monte",
                "TRAIL", 14.0, 110, null, null, null, false, null);
        java.time.YearMonth month = java.time.YearMonth.of(2026, 5);

        String block = SixMonths.render(TODAY, ROME,
                List.of(run(may, 10.0, 55), run(may.plusDays(2), 12.5, 70), ride, trail),
                List.of(), List.of(), List.of(), List.of(), Map.of(), List.of(),
                List.of(new MonthFigures(month, "RUNNING", 365.0, 152, 181, 81.4, 245, 120.0),
                        new MonthFigures(month, "CYCLING", 120.0, 138, null, 86.0, 190, 610.0),
                        new MonthFigures(month, "TRAIL", 471.0, null, null, 79.0, null, 0.4)),
                List.of(), List.of());

        assertThat(block)
                .contains("running 2 sessions, 23 km, 2.1 h, pace 6:05 /km, HR 152 bpm avg (181 max),"
                        + " cadence 163 spm, power 245 W avg, climb 120 m")
                .as("la bici in km all'ora e in giri, non raddoppiati")
                .contains("cycling 1 sessions, 60 km, 2.0 h, speed 30.0 km/h, HR 138 bpm avg, cadence 86 rpm,"
                        + " power 190 W avg, climb 610 m")
                .as("il trail è a piedi: passi con tutti e due i piedi; meno di un metro di salita non si dice")
                .contains("trail 1 sessions, 14 km, 1.8 h, pace 7:51 /km, cadence 158 spm\n")
                .doesNotContain("climb 0 m");
    }

    /**
     * «Quando ho iniziato a correre?» non ha risposta nei sei mesi: cominciano sei mesi fa. La riga del
     * primo allenamento registrato la dà, nel giorno dell'atleta, e dice che prima ci può essere altro.
     */
    @Test
    @DisplayName("il primo allenamento registrato di ogni disciplina, nel giorno dell'atleta")
    void theFirstWorkoutOnRecord() {
        // Le 23:30 UTC del 2 novembre sono le 00:30 del 3 a Roma.
        Instant firstRun = Instant.parse("2025-11-02T23:30:00Z");
        String block = SixMonths.render(TODAY, ROME, List.of(), List.of(), List.of(), List.of(), List.of(),
                Map.of(), List.of(), List.of(),
                List.of(new FirstOnRecord("RUNNING", firstRun),
                        new FirstOnRecord("CYCLING", Instant.parse("2026-02-10T08:00:00Z"))), List.of());

        assertThat(block)
                .contains("FIRST WORKOUT ON RECORD in this application, by discipline (they may have trained"
                        + " before it): running 2025-11-03; cycling 2026-02-10\n")
                .as("il giorno in cui cominciano i sei mesi, scritto: al «sì» il coach legge fino a lì")
                .contains("the period starts on " + TODAY.minusDays(180) + ", six months ago, not when they started");
        assertThat(SixMonths.render(TODAY, ROME, List.of(), List.of(), List.of(), List.of(), List.of(), Map.of(),
                List.of(), List.of(), List.of(), List.of()))
                .contains("FIRST WORKOUT ON RECORD in this application, by discipline (they may have trained"
                        + " before it): none\n");
    }

    /**
     * Luca, 04/10, la sera del rilascio: chiesta la cadenza, la chat ha dato il passo; chiesta la potenza
     * massima e la frequenza media, «non ho accesso». Le ultime corse erano scritte con km e minuti, e la
     * corsa del 15 luglio con 162 passi, 346 W (511 massimi) e 165 bpm non era in nessuna riga.
     */
    @Test
    @DisplayName("gli ultimi allenamenti con una misura, uno per riga con tutte le cifre")
    void theLatestMeasuredWorkouts() {
        app.hybrx.dto.ActivitySummary july = new app.hybrx.dto.ActivitySummary(UUID.randomUUID(),
                LocalDate.of(2026, 7, 15).atTime(18, 47).atZone(ROME).toInstant(), "RUNNING", null, 1_750, 5_010.0,
                350.0, 165, 181, null, 81, 346, null, "FIT_UPLOAD", null, null, 511, null);

        String block = SixMonths.render(TODAY, ROME, List.of(), List.of(), List.of(), List.of(), List.of(), Map.of(),
                List.of(), List.of(), List.of(), List.of(july));

        assertThat(block)
                .contains("LATEST WORKOUTS WITH MEASUREMENTS")
                .contains("RUNNING, 5.0 km, 29 min, pace 5:50 min/km, avg HR 165 bpm (max 181), cadence 162 spm,"
                        + " power 346 W avg (max 511)\n");
        assertThat(SixMonths.render(TODAY, ROME, List.of(), List.of(), List.of(), List.of(), List.of(), Map.of(),
                List.of(), List.of(), List.of(), List.of()))
                .contains("LATEST WORKOUTS WITH MEASUREMENTS (the newest that recorded heart rate, cadence, power or"
                        + " climb, newest first; a session in RECENT TRAINING may be newer and have none of them):"
                        + " none recorded\n");
    }
}
