package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.PhoneHistoryView.Averages;
import app.myono.dto.PhoneHistoryView.Point;
import app.myono.dto.PhoneHistoryView.Unit;
import app.myono.model.PhoneFigure;

/**
 * <b>L'andamento dei numeri del telefono conta ogni giorno una volta, solo dell'atleta, e dentro alla finestra
 * (23/10).</b>
 *
 * <p>La pagina che si apre dalle caselle della home: le medie e i punti della curva li conta il database. Due telefoni
 * sullo stesso giorno non si sommano (vince la lettura più recente), il giorno di oggi resta fuori quando la finestra
 * finisce prima, un giorno con le calorie a metà non entra nelle calorie, e una settimana comincia il lunedì.
 */
@SpringBootTest
@RequiresDocker
class ThePhoneTrendCountsEachDayOnceIT extends DatabaseIntegrationTestBase {

    /** Un venerdì: la settimana comincia lunedì 19. */
    private static final LocalDate TODAY = LocalDate.parse("2026-10-23");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PhoneHistoryRepository history;

    private void day(UUID athlete, String provider, LocalDate day, int steps, Integer active, Integer basal,
            Instant observed) {
        jdbc.update("""
                INSERT INTO health_daily_steps
                    (user_id, provider, day, time_zone, steps, active_kcal, basal_kcal, observed_at)
                VALUES (?, ?, ?, 'Europe/Rome', ?, ?, ?, ?)""",
                athlete, provider, day, steps, active, basal, Timestamp.from(observed));
    }

    private void night(UUID athlete, String provider, LocalDate day, int minutes, Instant observed) {
        jdbc.update("""
                INSERT INTO health_sleep_nights (user_id, provider, day, time_zone, minutes_asleep, observed_at)
                VALUES (?, ?, ?, 'Europe/Rome', ?, ?)""", athlete, provider, day, minutes, Timestamp.from(observed));
    }

    private void heart(UUID athlete, String provider, LocalDate day, Integer bpm, Integer hrv, Instant observed) {
        jdbc.update("""
                INSERT INTO health_heart_days (user_id, provider, day, time_zone, resting_bpm, hrv_ms, observed_at)
                VALUES (?, ?, ?, 'Europe/Rome', ?, ?, ?)""", athlete, provider, day, bpm, hrv, Timestamp.from(observed));
    }

    private static int whole(BigDecimal value) {
        return value.setScale(0, java.math.RoundingMode.HALF_UP).intValue();
    }

    @Test
    @DisplayName("passi: un giorno una volta, la lettura piu' recente; oggi fuori; i giorni, le settimane da lunedi', i mesi")
    void stepsByWeek() {
        UUID athlete = ItUsers.insert(jdbc, "andamento-passi");
        UUID other = ItUsers.insert(jdbc, "andamento-altro");
        Instant early = Instant.parse("2026-10-22T06:00:00Z");
        Instant later = Instant.parse("2026-10-22T09:00:00Z");
        // Domenica 18: un solo telefono. Lunedì 19: due telefoni, vince il più recente (6000, non 4000 né 10000).
        day(athlete, "HEALTHKIT", LocalDate.parse("2026-10-18"), 8000, null, null, early);
        day(athlete, "HEALTH_CONNECT", LocalDate.parse("2026-10-19"), 4000, null, null, early);
        day(athlete, "HEALTHKIT", LocalDate.parse("2026-10-19"), 6000, null, null, later);
        day(athlete, "HEALTHKIT", LocalDate.parse("2026-10-20"), 8000, null, null, later);
        // Oggi, a metà: fuori.
        day(athlete, "HEALTHKIT", TODAY, 100, null, null, later);
        // Un altro atleta, lo stesso giorno: non c'entra.
        day(other, "HEALTHKIT", LocalDate.parse("2026-10-20"), 99999, null, null, later);

        LocalDate since = TODAY.minusMonths(12);
        Averages averages = history.averages(athlete, PhoneFigure.STEPS, since, TODAY, TODAY.minusDays(7),
                TODAY.minusDays(30)).orElseThrow();
        assertThat(averages.first()).isEqualTo(LocalDate.parse("2026-10-18"));
        assertThat(averages.days()).as("tre giorni: il 19 una volta, oggi fuori").isEqualTo(3);
        assertThat(whole(averages.all())).isEqualTo((8000 + 6000 + 8000) / 3);
        assertThat(averages.weekDays()).isEqualTo(3);

        List<Point> points = history.points(athlete, PhoneFigure.STEPS, since, TODAY, Unit.WEEK);
        assertThat(points).extracting(Point::from)
                .as("la domenica sta nella settimana di prima")
                .containsExactly(LocalDate.parse("2026-10-12"), LocalDate.parse("2026-10-19"));
        assertThat(points.get(1).days()).isEqualTo(2);
        assertThat(whole(points.get(1).value())).isEqualTo(7000);

        assertThat(history.points(athlete, PhoneFigure.STEPS, since, TODAY, Unit.MONTH)).extracting(Point::from)
                .as("per mese, un punto solo")
                .containsExactly(LocalDate.parse("2026-10-01"));

        // Gli ultimi sette giorni della vista S: un punto per giorno, il 19 una volta sola, con la lettura più recente.
        List<Point> byDay = history.points(athlete, PhoneFigure.STEPS, TODAY.minusDays(7), TODAY, Unit.DAY);
        assertThat(byDay).extracting(Point::from).containsExactly(LocalDate.parse("2026-10-18"),
                LocalDate.parse("2026-10-19"), LocalDate.parse("2026-10-20"));
        assertThat(whole(byDay.get(1).value())).isEqualTo(6000);
    }

    @Test
    @DisplayName("calorie: solo i giorni con attive e a riposo, la loro somma e le attive a parte")
    void caloriesNeedBothHalves() {
        UUID athlete = ItUsers.insert(jdbc, "andamento-calorie");
        Instant at = Instant.parse("2026-10-22T09:00:00Z");
        day(athlete, "HEALTHKIT", LocalDate.parse("2026-10-19"), 5000, 500, 1800, at);
        day(athlete, "HEALTHKIT", LocalDate.parse("2026-10-20"), 5000, 300, null, at);
        day(athlete, "HEALTHKIT", LocalDate.parse("2026-10-21"), 5000, null, null, at);

        List<Point> points = history.points(athlete, PhoneFigure.CALORIES, TODAY.minusMonths(12), TODAY, Unit.WEEK);
        assertThat(points).hasSize(1);
        assertThat(points.get(0).days()).as("il 20 senza le calorie a riposo, il 21 senza calorie").isEqualTo(1);
        assertThat(whole(points.get(0).value())).isEqualTo(2300);
        assertThat(whole(points.get(0).active())).isEqualTo(500);
    }

    @Test
    @DisplayName("sonno: stanotte dentro se la finestra la comprende, e niente fuori dalla finestra")
    void sleepIncludesLastNight() {
        UUID athlete = ItUsers.insert(jdbc, "andamento-sonno");
        Instant at = Instant.parse("2026-10-23T07:00:00Z");
        night(athlete, "HEALTHKIT", TODAY, 300, at);
        night(athlete, "HEALTHKIT", TODAY.minusDays(1), 420, at);
        night(athlete, "HEALTHKIT", TODAY.minusYears(2), 600, at);

        Averages averages = history.averages(athlete, PhoneFigure.SLEEP, TODAY.plusDays(1).minusMonths(12),
                TODAY.plusDays(1), TODAY.plusDays(1).minusDays(7), TODAY.plusDays(1).minusDays(30)).orElseThrow();
        assertThat(averages.days()).as("le due notti recenti, non quella di due anni fa").isEqualTo(2);
        assertThat(whole(averages.week())).isEqualTo(360);

        assertThat(history.averages(ItUsers.insert(jdbc, "andamento-vuoto"), PhoneFigure.SLEEP,
                TODAY.minusMonths(12), TODAY, TODAY.minusDays(7), TODAY.minusDays(30)))
                .as("nessuna notte, nessuna media").isEmpty();
    }

    /** The HRV of two phones on one curve would mix SDNN and RMSSD: only the provider of the latest reading counts. */
    @Test
    @DisplayName("cuore: il battito una volta al giorno, oggi dentro; la HRV solo dal telefono dell'ultima")
    void theHeartKeepsOneProvider() {
        UUID athlete = ItUsers.insert(jdbc, "andamento-cuore");
        UUID other = ItUsers.insert(jdbc, "andamento-cuore-altro");
        Instant early = Instant.parse("2026-10-22T06:00:00Z");
        Instant later = Instant.parse("2026-10-22T09:00:00Z");
        heart(athlete, "HEALTH_CONNECT", LocalDate.parse("2026-10-20"), 60, 90, early);
        heart(athlete, "HEALTHKIT", LocalDate.parse("2026-10-20"), 50, 40, later);
        heart(athlete, "HEALTH_CONNECT", LocalDate.parse("2026-10-21"), 56, 95, later);
        heart(athlete, "HEALTHKIT", TODAY, 52, 44, later);
        heart(athlete, "HEALTHKIT", LocalDate.parse("2026-10-22"), 54, null, later);
        heart(other, "HEALTHKIT", TODAY, 99, 200, later);

        LocalDate until = TODAY.plusDays(1);
        LocalDate since = until.minusMonths(12);
        List<Point> resting = history.points(athlete, PhoneFigure.RESTING, since, until, Unit.DAY);
        assertThat(resting).extracting(point -> whole(point.value()))
                .as("un giorno una volta, la lettura più recente, oggi compreso").containsExactly(50, 56, 54, 52);

        List<Point> hrv = history.points(athlete, PhoneFigure.HRV, since, until, Unit.DAY);
        assertThat(hrv).extracting(Point::from).as("solo l'iPhone, che ha mandato l'ultima; il 22 senza HRV")
                .containsExactly(LocalDate.parse("2026-10-20"), TODAY);
        assertThat(hrv).extracting(point -> whole(point.value())).containsExactly(40, 44);
        assertThat(whole(history.averages(athlete, PhoneFigure.HRV, since, until, until.minusDays(7),
                until.minusDays(30)).orElseThrow().all())).isEqualTo(42);

        Point last = history.lastDay(athlete, PhoneFigure.RESTING, since, until).orElseThrow();
        assertThat(last.from()).isEqualTo(TODAY);
        assertThat(whole(last.value())).isEqualTo(52);
        assertThat(history.lastDay(other, PhoneFigure.HRV, since, until).map(point -> whole(point.value())))
                .contains(200);
        assertThat(history.lastDay(UUID.randomUUID(), PhoneFigure.HRV, since, until)).isEmpty();
    }
}
