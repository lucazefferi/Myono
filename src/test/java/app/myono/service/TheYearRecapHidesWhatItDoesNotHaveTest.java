package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.annotation.Cacheable;

import app.myono.dto.AthleteNow;
import app.myono.dto.AthleteProfile;
import app.myono.dto.BeatenRecord;
import app.myono.dto.PersonalRecord;
import app.myono.dto.RecordRow;
import app.myono.dto.YearRecap;
import app.myono.model.Accent;
import app.myono.model.Lifestyle;
import app.myono.model.LookStyle;
import app.myono.model.RecordMeasure;
import app.myono.model.Sex;
import app.myono.model.SupportedLanguage;
import app.myono.model.Theme;
import app.myono.repository.TelemetryQueryRepository.HeartSeconds;
import app.myono.repository.TelemetryQueryRepository;
import app.myono.repository.YearRecapRepository.MonthRow;
import app.myono.repository.YearRecapRepository.OutingRow;
import app.myono.repository.YearRecapRepository.SportRow;
import app.myono.repository.YearRecapRepository;

/** «Il tuo 2026» (27/12): a story exists only when the year has something to put in it, and says only what it can count. */
class TheYearRecapHidesWhatItDoesNotHaveTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final UUID ATHLETE = UUID.randomUUID();
    private static final Instant FROM = Instant.parse("2025-12-31T23:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-31T23:00:00Z");
    private static final BigDecimal BODY_KG = new BigDecimal("61.5");
    private static final int MAX_HR = 190;

    private final YearRecapRepository year = mock(YearRecapRepository.class);
    private final TelemetryQueryRepository telemetry = mock(TelemetryQueryRepository.class);
    private final UserService users = mock(UserService.class);
    private final MuscleWork muscles = mock(MuscleWork.class);
    private final HistoryAndRecordsService records = mock(HistoryAndRecordsService.class);
    private final YearRecapService recaps = new YearRecapService(year, telemetry, users, new HeartRateZoneCalculator(),
            muscles, records);

    @BeforeEach
    void theAthlete() {
        when(users.getProfile(ATHLETE)).thenReturn(new AthleteProfile("Athlete", "a@b.c", LocalDate.of(1990, 5, 1),
                BODY_KG, new BigDecimal("170"), (short) MAX_HR, SupportedLanguage.ITALIAN, Theme.DARK, Accent.ATOMIC,
                Sex.FEMALE, Lifestyle.ACTIVE, null, null, null, null, null, false, LookStyle.BENTO, false));
    }

    private YearRecap on(String instant) {
        return recaps.of(ATHLETE, AthleteNow.at(ROME, Instant.parse(instant)));
    }

    private YearRecap recap() {
        return on("2026-12-27T10:00:00Z");
    }

    private void sports(SportRow... rows) {
        when(year.bySport(ATHLETE, FROM, TO)).thenReturn(List.of(rows));
    }

    @Test
    @DisplayName("con i soli giorni restano l'inizio, i giorni, che sportivo sei e la fine")
    void onlyTheDays() {
        sports(new SportRow("CROSSFIT", 12, 0, 40_000, 12));
        when(year.months(ATHLETE, ROME, FROM, TO)).thenReturn(List.of(new MonthRow(3, 9, 12)));

        YearRecap recap = recap();

        assertThat(recap.stories()).containsExactly("intro", "days", "portrait", "end");
        assertThat(recap.distances()).isEmpty();
        assertThat(recap.longest()).isNull();
        assertThat(recap.gym()).isNull();
        assertThat(recap.records().beaten()).isZero();
        assertThat(recap.activeDays()).isEqualTo(9);
    }

    @Test
    @DisplayName("un anno con tutto ha sette storie, nell'ordine")
    void theWholeYear() {
        sports(new SportRow("RUNNING", 40, 400_000, 144_000, 40), new SportRow("STRENGTH", 20, 0, 72_000, 20));
        when(year.longest(ATHLETE, ROME, FROM, TO))
                .thenReturn(Optional.of(new OutingRow("RUNNING", 21_100, LocalDate.of(2026, 10, 4))));
        when(muscles.ofAll(eq(ATHLETE), any(), any(), eq(true)))
                .thenReturn(new MuscleWork.YearOfLifting(null, 50_000, null, 18));
        when(records.recordsBeaten(ATHLETE, ROME, 2026)).thenReturn(List.of(run("5k", 0.04)));

        YearRecap recap = recap();

        assertThat(recap.stories()).containsExactly("intro", "days", "distance", "gym", "records", "portrait", "end");
        assertThat(recap.longest()).isEqualTo(new YearRecap.Longest("RUNNING", 21_100, LocalDate.of(2026, 10, 4)));
    }

    @Test
    @DisplayName("la torta: le quattro più allenate, le altre in uno spicchio, e il giro fa cento")
    void theSlicesAddUp() {
        sports(new SportRow("RUNNING", 33, 0, 1, 33), new SportRow("STRENGTH", 34, 0, 1, 34), new SportRow("SWIMMING", 20, 0, 1, 20),
                new SportRow("WALKING", 7, 0, 1, 7), new SportRow("CYCLING", 4, 0, 1, 4), new SportRow("OTHER", 9, 0, 1, 9));
        when(muscles.ofAll(eq(ATHLETE), any(), any(), eq(true))).thenReturn(new MuscleWork.YearOfLifting(null, 0, null, 0));

        List<YearRecap.Discipline> slices = recap().disciplines();

        assertThat(slices).extracting(YearRecap.Discipline::sport).containsExactly("STRENGTH", "RUNNING", "SWIMMING", "WALKING", null);
        assertThat(slices).extracting(YearRecap.Discipline::workouts).containsExactly(34, 33, 20, 7, 13);
        assertThat(slices.stream().mapToInt(YearRecap.Discipline::percent).sum()).isEqualTo(100);
        assertThat(slices.get(4).start() + slices.get(4).percent()).isEqualTo(100);
    }

    @Test
    @DisplayName("i mesi sono sempre dodici, a zero dove non c'è niente")
    void twelveMonths() {
        when(year.months(ATHLETE, ROME, FROM, TO)).thenReturn(List.of(new MonthRow(2, 5, 6), new MonthRow(12, 3, 3)));

        List<YearRecap.Month> months = recap().months();

        assertThat(months).extracting(YearRecap.Month::month).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12);
        assertThat(months.get(0)).isEqualTo(new YearRecap.Month(1, 0, 0));
        assertThat(months.get(1)).isEqualTo(new YearRecap.Month(2, 5, 6));
        assertThat(months.get(11)).isEqualTo(new YearRecap.Month(12, 3, 3));
    }

    /** 28/12, Luca: from the first workout, imported or logged. Who already trained the year before is told all of it. */
    @Test
    @DisplayName("l'anno parte dal primo allenamento: i mesi, i giorni e i minuti a settimana")
    void theYearBeginsWithTheFirstWorkout() {
        sports(new SportRow("RUNNING", 40, 0, 96 * 3_600 / 2, 40));
        when(year.months(ATHLETE, ROME, FROM, TO)).thenReturn(List.of(new MonthRow(9, 3, 3), new MonthRow(12, 9, 9)));
        assertThat(recap().totals().weeklyMinutes()).as("su tutto l'anno").isLessThan(60);

        when(year.firstWorkout(ATHLETE, ROME)).thenReturn(Optional.of(LocalDate.of(2026, 9, 23)));
        YearRecap recap = recap();
        assertThat(recap.months()).containsExactly(new YearRecap.Month(9, 3, 3), new YearRecap.Month(10, 0, 0), new YearRecap.Month(11, 0, 0),
                new YearRecap.Month(12, 9, 9));
        assertThat(recap.daysElapsed()).isEqualTo(96);
        assertThat(recap.whole()).isFalse();
        assertThat(recap.totals().weeklyMinutes()).isEqualTo(210);
        assertThat(on("2027-01-10T10:00:00Z").daysElapsed()).isEqualTo(100);
        assertThat(on("2027-01-10T10:00:00Z").over()).isTrue();

        when(year.firstWorkout(ATHLETE, ROME)).thenReturn(Optional.of(LocalDate.of(2025, 11, 2)));
        assertThat(recap().whole()).isTrue();
        assertThat(recap().daysElapsed()).isEqualTo(361);
        assertThat(recap().months()).hasSize(12);
    }

    @Test
    @DisplayName("una settimana sola non dice quanto uno si allena")
    void oneGoodWeekIsNotAnAverage() {
        sports(new SportRow("RUNNING", 10, 0, 5 * 3_600, 10));
        when(year.firstWorkout(ATHLETE, ROME)).thenReturn(Optional.of(LocalDate.of(2026, 12, 21)));

        assertThat(recap().totals().weeklyMinutes()).isEqualTo(75);
    }

    /** 28/12: «Sei nel top 9% degli europei» is for five whole days a week over all the year told, not for five workouts. */
    @Test
    @DisplayName("i giorni a settimana sono quelli con un allenamento, interi, su tutto il tempo raccontato")
    void theDaysOfAWeekAreWhole() {
        sports(new SportRow("RUNNING", 90, 0, 90 * 3_600, 90));
        when(year.firstWorkout(ATHLETE, ROME)).thenReturn(Optional.of(LocalDate.of(2026, 9, 23)));

        when(year.months(ATHLETE, ROME, FROM, TO)).thenReturn(List.of(new MonthRow(10, 30, 45), new MonthRow(11, 38, 45)));
        assertThat(recap().totals().weeklyDays()).as("68 giorni su 96").isEqualTo(4);
        when(year.months(ATHLETE, ROME, FROM, TO)).thenReturn(List.of(new MonthRow(10, 31, 45), new MonthRow(11, 38, 45)));
        assertThat(recap().totals().weeklyDays()).as("69 giorni su 96").isEqualTo(5);
    }

    @Test
    @DisplayName("il mese migliore ha più giorni; a pari giorni più allenamenti; poi il primo")
    void theBestMonth() {
        when(year.months(ATHLETE, ROME, FROM, TO)).thenReturn(List.of(new MonthRow(1, 10, 30), new MonthRow(4, 12, 13),
                new MonthRow(6, 12, 15), new MonthRow(9, 12, 15)));

        assertThat(recap().bestMonth()).isEqualTo(new YearRecap.Month(6, 12, 15));
    }

    @Test
    @DisplayName("i giorni passati: quelli fino a oggi a dicembre, tutti a gennaio, anche in un anno bisestile")
    void theDaysElapsed() {
        assertThat(on("2026-12-27T10:00:00Z").daysElapsed()).isEqualTo(361);
        assertThat(on("2027-01-10T10:00:00Z").daysElapsed()).isEqualTo(365);
        assertThat(on("2029-01-10T10:00:00Z").daysElapsed()).isEqualTo(366);
        assertThat(on("2027-01-10T10:00:00Z").year()).isEqualTo(2026);
    }

    @Test
    @DisplayName("dalla quinta disciplina in poi una riga sola, e le righe fanno ancora il totale")
    void theFifthRow() {
        sports(new SportRow("HIKING", 3, 50_000, 0, 0), new SportRow("RUNNING", 40, 400_000, 0, 0),
                new SportRow("CYCLING", 9, 200_000, 0, 0), new SportRow("SWIMMING", 6, 10_000, 0, 0),
                new SportRow("TRAIL", 5, 60_000, 0, 0), new SportRow("WALKING", 7, 30_000, 0, 0));

        YearRecap recap = recap();

        assertThat(recap.distances()).containsExactly(new YearRecap.Distance("RUNNING", 400_000, 100),
                new YearRecap.Distance("CYCLING", 200_000, 50), new YearRecap.Distance("TRAIL", 60_000, 15),
                new YearRecap.Distance("HIKING", 50_000, 13), new YearRecap.Distance(null, 40_000, 10));
        assertThat(recap.metres()).isEqualTo(750_000);
    }

    @Test
    @DisplayName("quattro discipline sono quattro righe, senza «Altro»")
    void fourRows() {
        sports(new SportRow("RUNNING", 1, 4_000, 0, 0), new SportRow("CYCLING", 1, 3_000, 0, 0),
                new SportRow("SWIMMING", 1, 2_000, 0, 0), new SportRow("WALKING", 1, 1_000, 0, 0));

        assertThat(recap().distances()).extracting(YearRecap.Distance::sport)
                .containsExactly("RUNNING", "CYCLING", "SWIMMING", "WALKING");
    }

    @Test
    @DisplayName("contano solo le discipline a distanza, e due nomi della stessa sono una riga")
    void onlyTheDistanceSports() {
        sports(new SportRow("OTHER", 4, 90_000, 0, 0), new SportRow("HYROX", 2, 16_000, 0, 0),
                new SportRow("RUNNING", 2, 10_000, 0, 0), new SportRow("Run", 1, 5_000, 0, 0));

        assertThat(recap().distances()).containsExactly(new YearRecap.Distance("RUNNING", 15_000, 100));
    }

    @Test
    @DisplayName("la palestra: le sedute sono tutte, i chili e la media di quelle fatte in app, i minuti di quelle con un tempo")
    void theGym() {
        UUID session = UUID.randomUUID();
        YearRecap.Favourite bench = new YearRecap.Favourite(null, "Panca piana");
        sports(new SportRow("STRENGTH", 5, 0, 10_800, 4));
        when(year.gymSessions(ATHLETE, FROM, TO)).thenReturn(List.of(session));
        when(muscles.ofAll(ATHLETE, List.of(session), BODY_KG, true))
                .thenReturn(new MuscleWork.YearOfLifting(null, 4_201, bench, 2));

        assertThat(recap().gym()).isEqualTo(new YearRecap.Gym(5, 4_201, 2_101, bench, 45, null));
    }

    @Test
    @DisplayName("senza un tempo registrato la durata media non c'è")
    void noAverageWithoutATime() {
        sports(new SportRow("STRENGTH", 5, 0, 0, 0));
        when(muscles.ofAll(any(), any(), any(), eq(true))).thenReturn(new MuscleWork.YearOfLifting(null, 0, null, 0));

        assertThat(recap().gym().averageMinutes()).isNull();
    }

    private void heart(HeartSeconds... rows) {
        when(telemetry.heartSecondsBetween(ATHLETE, MAX_HR, FROM, TO)).thenReturn(List.of(rows));
    }

    @Test
    @DisplayName("il battito dice il tipo di sportivo da cinque allenamenti con la serie")
    void theHeartNeedsFiveWorkouts() {
        heart(new HeartSeconds(MAX_HR, 140, 3_600, 4));
        assertThat(recap().portrait()).isNull();

        heart(new HeartSeconds(MAX_HR, 140, 3_600, 5));
        assertThat(recap().portrait().kind()).isEqualTo(YearRecap.Kind.RHYTHM);
    }

    /** 190 cuts the zones at 95, 114, 133, 152 and 171; 200 at 100, 120, 140, 160 and 180: 171 is zone 5 there and 4 here. */
    @Test
    @DisplayName("ogni allenamento ha le zone della sua massima; sotto la prima il tempo non conta")
    void theZones() {
        heart(new HeartSeconds(MAX_HR, 90, 7_200, 6), new HeartSeconds(MAX_HR, 95, 1_800, 6),
                new HeartSeconds(MAX_HR, 171, 600, 6), new HeartSeconds(200, 171, 1_200, 6));

        YearRecap.Effort effort = recap().portrait().effort();

        assertThat(effort.zones()).containsExactly(50, 0, 0, 33, 17);
        assertThat(effort.hard()).isEqualTo(50);
    }

    @Test
    @DisplayName("con ogni lettura sotto la prima zona il tipo lo dicono gli sport")
    void noTimeInAnyZone() {
        sports(new SportRow("RUNNING", 12, 0, 40_000, 12));
        heart(new HeartSeconds(MAX_HR, 80, 3_600, 8));

        assertThat(recap().portrait().kind()).isEqualTo(YearRecap.Kind.LOYAL);
        assertThat(recap().portrait().effort()).isNull();
    }

    /** The pool has ten connections for every page: ten recaps opened together would take them all for seconds. */
    @Test
    @DisplayName("due anni di battito letti insieme, non di più")
    void twoHeartReadingsAtOnce() throws Exception {
        AtomicInteger reading = new AtomicInteger();
        AtomicInteger most = new AtomicInteger();
        when(telemetry.heartSecondsBetween(ATHLETE, MAX_HR, FROM, TO)).thenAnswer(call -> {
            most.accumulateAndGet(reading.incrementAndGet(), Math::max);
            Thread.sleep(100);
            reading.decrementAndGet();
            return List.of();
        });
        List<Thread> openings = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            openings.add(Thread.startVirtualThread(this::recap));
        }
        for (Thread opening : openings) {
            opening.join();
        }

        assertThat(most.get()).isEqualTo(YearRecapService.HEART_READS_AT_ONCE);
        verify(telemetry, times(6)).heartSecondsBetween(ATHLETE, MAX_HR, FROM, TO);
    }

    /** With sync the year is computed under the lock of the cache, and an import that forgets it waits with its connection. */
    @Test
    @DisplayName("l'anno non si calcola sotto il lucchetto della cache")
    void theYearIsNotComputedUnderTheLockOfTheCache() throws Exception {
        assertThat(YearRecapService.class.getMethod("of", UUID.class, AthleteNow.class).getAnnotation(Cacheable.class).sync())
                .isFalse();
    }

    @Test
    @DisplayName("quattro record mostrati, due di corsa e due di palestra, e il conto resta di tutti")
    void twoAndTwo() {
        BeatenRecord squat = lift("Squat", 0.30);
        BeatenRecord bench = lift("Panca piana", 0.20);
        BeatenRecord row = lift("Rematore", 0.10);
        BeatenRecord five = run("5k", 0.05);
        BeatenRecord ten = run("10k", 0.04);
        BeatenRecord half = run("half", 0.03);
        when(records.recordsBeaten(ATHLETE, ROME, 2026)).thenReturn(List.of(squat, bench, row, five, ten, half));

        YearRecap.Records told = recap().records();

        assertThat(told.beaten()).isEqualTo(6);
        assertThat(told.shown()).containsExactly(squat, bench, five, ten);
    }

    @Test
    @DisplayName("dove una delle due ne ha meno, l'altra riempie i posti")
    void theOtherKindFillsUp() {
        List<BeatenRecord> lifts = new ArrayList<>();
        for (int n = 1; n <= 5; n++) {
            lifts.add(lift("Esercizio " + n, 0.5 - n / 10.0));
        }
        BeatenRecord five = run("5k", 0.01);
        List<BeatenRecord> withARun = new ArrayList<>(lifts);
        withARun.add(five);

        assertThat(YearRecapService.shown(withARun)).containsExactly(lifts.get(0), lifts.get(1), lifts.get(2), five);
        assertThat(YearRecapService.shown(lifts)).containsExactlyElementsOf(lifts.subList(0, 4));
        assertThat(YearRecapService.shown(List.of(lifts.get(0), five))).containsExactly(lifts.get(0), five);
        assertThat(YearRecapService.shown(List.of())).isEmpty();
    }

    private static BeatenRecord run(String distance, double gain) {
        RecordRow row = new RecordRow("records." + distance, null, "21:40", LocalDate.of(2026, 5, 3),
                PersonalRecord.DETECTED, null, new BigDecimal("5000"), RecordMeasure.TIME);
        return new BeatenRecord(row, new BigDecimal("1400"), gain);
    }

    private static BeatenRecord lift(String exercise, double gain) {
        RecordRow row = new RecordRow(null, exercise, "100 kg", LocalDate.of(2026, 5, 3), PersonalRecord.DETECTED, null,
                new BigDecimal("100"), RecordMeasure.LOAD);
        return new BeatenRecord(row, new BigDecimal("80"), gain);
    }
}
