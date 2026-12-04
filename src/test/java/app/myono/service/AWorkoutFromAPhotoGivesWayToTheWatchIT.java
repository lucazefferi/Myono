package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.ActivityLap;
import app.myono.dto.NewActivity;
import app.myono.dto.PersonalRecord;
import app.myono.model.Activity;
import app.myono.repository.ActivityLapRepository;
import app.myono.repository.ActivityQueryRepository;

/**
 * Un allenamento letto da una foto, sul database vero (10/10): sopra a quello scritto a mano, nei record, e sotto
 * all'orologio che arriva dopo - <i>«se arriva allenamento da fonte esterna vince lui»</i>.
 */
@SpringBootTest
@RequiresDocker
class AWorkoutFromAPhotoGivesWayToTheWatchIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityService activities;
    @Autowired private WorkoutFromPhoto photos;
    @Autowired private ActivityLapRepository laps;
    @Autowired private ActivityQueryRepository queries;

    private UUID athlete;
    private LocalDate today;

    @BeforeEach
    void anAthlete() {
        jdbc.update("DELETE FROM users");
        athlete = ItUsers.insert(jdbc, "foto");
        today = LocalDate.now(ZoneId.of("Europe/Rome"));
    }

    /** Lo screen: 5,02 km in 22:10, con l'ora d'inizio di due ore fa e cinque giri. */
    private WorkoutFromPhoto.Read theScreen(Instant start) {
        java.time.LocalTime hour = start.atZone(ZoneId.of("Europe/Rome")).toLocalTime().truncatedTo(ChronoUnit.MINUTES);
        return WorkoutFromPhoto.check("RUNNING", start.atZone(ZoneId.of("Europe/Rome")).toLocalDate().toString(),
                hour.toString(), 5.02, 1330, 158, 176, 172, null, 315, 348, 536,
                List.of(new WorkoutFromPhoto.Lap(1000, 270), new WorkoutFromPhoto.Lap(1000, 265),
                        new WorkoutFromPhoto.Lap(1000, 266), new WorkoutFromPhoto.Lap(1000, 264),
                        new WorkoutFromPhoto.Lap(1020, 265)), today).read();
    }

    @Test
    @DisplayName("la foto su una corsa scritta a mano: i numeri, l'ora, i giri; e un record dei 5 km")
    void thePhotoGoesOnTheOneWrittenByHand() {
        // Ieri alle 20 e alle 18, ora di Roma: con «adesso» e «due ore fa», fra mezzanotte e le 2 i due cadevano su giorni
        // diversi, la foto non trovava la corsa dello stesso giorno, e la CI di main era rossa alle 00:08 del 12/10.
        Instant typedAt = today.minusDays(1).atTime(20, 0).atZone(ZoneId.of("Europe/Rome")).toInstant();
        UUID typed = handWritten(typedAt, 5_000.0, 1_380);
        Instant ran = typedAt.minus(2, ChronoUnit.HOURS);

        assertThat(photos.find(athlete, theScreen(ran)).where()).isEqualTo(WorkoutFromPhoto.Where.ON_THE_ONE_WRITTEN);
        assertThat(photos.attach(athlete, typed, theScreen(ran))).isTrue();

        assertThat(jdbc.queryForMap("SELECT source, distance_m, duration_s, avg_hr, avg_cadence, start_time "
                + "FROM activities WHERE id = ?", typed))
                .containsEntry("source", Activity.SOURCE_PHOTO)
                .containsEntry("duration_s", 1330)
                .containsEntry("avg_hr", 158)
                .containsEntry("avg_cadence", 86);
        assertThat(jdbc.queryForMap("SELECT max_hr, calories, avg_power_w, max_power_w FROM activities WHERE id = ?", typed))
                .as("tutti i numeri dello screen, non solo distanza e tempo (Luca: «non ha caricato tutti i dati»)")
                .containsEntry("max_hr", 176).containsEntry("calories", 315)
                .containsEntry("avg_power_w", 348).containsEntry("max_power_w", 536);
        assertThat(jdbc.queryForObject("SELECT start_time FROM activities WHERE id = ?", java.sql.Timestamp.class, typed)
                .toInstant()).as("l'ora vera dello screen, non quella in cui l'ha scritta").isEqualTo(ran);
        assertThat(laps.find(typed, athlete)).hasSize(5);
        assertThat(queries.records(athlete, ZoneId.of("Europe/Rome")))
                .as("una corsa da una foto conta per i record (Luca, 10/10)")
                .extracting(PersonalRecord::distance).contains("5k");
    }

    /** Luca, 10/10: «non ha caricato tutti i dati che gli ho dato» - rimandati gli screen, la seconda lettura vince. */
    @Test
    @DisplayName("una seconda lettura della stessa corsa prende il posto della prima: numeri, giri, una sola osservazione")
    void aSecondReadingReplacesTheFirst() {
        Instant ran = Instant.now().minus(5, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MINUTES);
        java.time.LocalTime hour = ran.atZone(ZoneId.of("Europe/Rome")).toLocalTime();
        String day = ran.atZone(ZoneId.of("Europe/Rome")).toLocalDate().toString();
        UUID read = photos.create(athlete, WorkoutFromPhoto.check("RUNNING", day, hour.toString(), 5.02, 1330, 158, null,
                null, null, null, null, null, List.of(new WorkoutFromPhoto.Lap(2500, 660),
                        new WorkoutFromPhoto.Lap(2520, 670)), today).read(), Locale.ITALIAN);

        WorkoutFromPhoto.Read again = theScreen(ran);
        assertThat(photos.find(athlete, again).where()).isEqualTo(WorkoutFromPhoto.Where.ON_THE_ONE_WRITTEN);
        assertThat(photos.attach(athlete, read, again)).isTrue();

        assertThat(jdbc.queryForMap("SELECT max_hr, calories, avg_power_w FROM activities WHERE id = ?", read))
                .containsEntry("max_hr", 176).containsEntry("calories", 315).containsEntry("avg_power_w", 348);
        assertThat(laps.find(read, athlete)).as("i giri della seconda lettura").hasSize(5);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM activity_sources WHERE activity_id = ? AND provider = 'PHOTO'",
                Integer.class, read)).isEqualTo(1);
    }

    /**
     * Luca, 01/11, con la corsa di HealthKit e gli screenshot dell'orologio: <i>«ho caricato screen ma non ha voluto integrare
     * i dati mancanti solo perché alcuni lo aveva già»</i>. Il telefono ha distanza, tempo e battito, e nient'altro: la foto
     * aggiunge la cadenza, la potenza, le calorie e i giri, e le cifre del telefono restano.
     */
    @Test
    @DisplayName("una corsa del telefono senza cadenza, potenza e giri: la foto li aggiunge, e i numeri del telefono restano")
    void thePhotoFillsWhatThePhoneLeftEmpty() {
        Instant ran = today.minusDays(1).atTime(10, 0).atZone(ZoneId.of("Europe/Rome")).toInstant();
        UUID fromThePhone = activities.createWithResult(athlete, new NewActivity(ran, "RUNNING", 2861, 2858, 10000.0, 169,
                null, 286.1, null, null, null, 26.0, null, null, "hk-1", "HEALTHKIT"), null).activityId();

        WorkoutFromPhoto.Read screen = theScreen(ran);
        assertThat(photos.find(athlete, screen, fromThePhone).where()).isEqualTo(WorkoutFromPhoto.Where.ALREADY_RECORDED);
        assertThat(WorkoutFromPhoto.addsSomething(photos.missingFrom(athlete,
                photos.find(athlete, screen, fromThePhone).activity(), screen))).isTrue();
        assertThat(photos.attach(athlete, fromThePhone, screen)).isTrue();

        assertThat(jdbc.queryForMap("SELECT source, duration_s, avg_hr, max_hr, avg_cadence, avg_power_w, calories "
                + "FROM activities WHERE id = ?", fromThePhone))
                .as("le cifre del telefono restano").containsEntry("source", "HEALTHKIT").containsEntry("duration_s", 2861)
                .containsEntry("avg_hr", 169)
                .as("e la foto porta quello che mancava").containsEntry("max_hr", 176).containsEntry("avg_cadence", 86)
                .containsEntry("avg_power_w", 348).containsEntry("calories", 315);
        assertThat(jdbc.queryForObject("SELECT distance_m FROM activities WHERE id = ?", java.math.BigDecimal.class,
                fromThePhone)).isEqualByComparingTo("10000");
        assertThat(jdbc.queryForObject("SELECT start_time FROM activities WHERE id = ?", java.sql.Timestamp.class,
                fromThePhone).toInstant()).as("l'ora del telefono").isEqualTo(ran);
        assertThat(laps.find(fromThePhone, athlete)).hasSize(5);
    }

    @Test
    @DisplayName("poi arriva l'orologio con la stessa corsa: vince l'orologio, numeri e giri")
    void theWatchArrivesLaterAndWins() {
        Instant ran = Instant.now().minus(3, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MINUTES);
        UUID read = photos.create(athlete, theScreen(ran), Locale.ITALIAN);
        assertThat(laps.find(read, athlete)).hasSize(5);

        UUID merged = activities.createWithResult(athlete, new NewActivity(ran.plusSeconds(40), "RUNNING", 1325, 1310,
                5010.0, 151, 170, 264.5, null, null, 87, 12.0, 380, 55.0, "watch-77", "WATCH"), null).activityId();
        int fromTheWatch = laps.writeIfNone(athlete, merged, "WATCH", List.of(new ActivityLap(1, 268, 1000.0),
                new ActivityLap(2, 266, 1000.0)));

        assertThat(merged).as("la stessa corsa, una riga").isEqualTo(read);
        assertThat(jdbc.queryForMap("SELECT distance_m, avg_hr, calories FROM activities WHERE id = ?", read))
                .containsEntry("avg_hr", 151)
                .containsEntry("calories", 380);
        assertThat(((java.math.BigDecimal) jdbc.queryForObject("SELECT distance_m FROM activities WHERE id = ?",
                java.math.BigDecimal.class, read))).isEqualByComparingTo("5010");
        assertThat(fromTheWatch).as("i giri della foto lasciano il posto a quelli dell'orologio").isEqualTo(2);
        assertThat(laps.find(read, athlete)).hasSize(2);
        assertThat(photos.find(athlete, theScreen(ran)).where())
                .as("una seconda foto della stessa corsa non serve più").isEqualTo(WorkoutFromPhoto.Where.ALREADY_RECORDED);
    }

    @Test
    @DisplayName("i giri di un orologio restano: una foto dopo non li sostituisce")
    void aPhotoNeverReplacesTheWatchsLaps() {
        Instant ran = Instant.now().minus(4, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        UUID watch = activities.createWithResult(athlete, new NewActivity(ran, "RUNNING", 1325, 1310, 5010.0, 151, 170,
                264.5, null, null, 87, 12.0, 380, 55.0, "watch-78", "WATCH"), null).activityId();
        laps.writeIfNone(athlete, watch, "WATCH", List.of(new ActivityLap(1, 268, 1000.0), new ActivityLap(2, 266, 1000.0)));

        assertThat(laps.writeIfNone(athlete, watch, Activity.SOURCE_PHOTO, List.of(new ActivityLap(1, 270, 1000.0))))
                .isZero();
        assertThat(laps.find(watch, athlete)).hasSize(2);
    }

    /**
     * Luca, 04/12, con la corsa delle ripetute registrata dal vivo alle 17:40 e gli screen di Garmin della stessa corsa:
     * <i>«se io carico gli screen su un allenamento vuol dire che sono di quello, devono andare su quello»</i>. La chat
     * proponeva un allenamento nuovo, e al «sì» non cambiava niente.
     */
    @Test
    @DisplayName("gli screen di una corsa registrata dal vivo vanno su quella: la proposta la trova, e il «sì» porta i numeri")
    void thePhotoGoesOnTheLiveRun() {
        Instant ran = today.minusDays(1).atTime(17, 40).atZone(ZoneId.of("Europe/Rome")).toInstant();
        UUID live = activities.createWithResult(athlete, new NewActivity(ran, "RUNNING", 2420, 2380, 7200.0, null, null,
                330.0, null, null, null, 40.0, 410, null, UUID.randomUUID().toString(), Activity.SOURCE_IN_APP), null)
                .activityId();
        WorkoutFromPhoto.Read screen = WorkoutFromPhoto.check("RUNNING", today.minusDays(1).toString(), "17:40", 7.23,
                2425, 162, 181, 174, 31, 455, null, null, List.of(new WorkoutFromPhoto.Lap(1000, 300),
                        new WorkoutFromPhoto.Lap(1000, 240), new WorkoutFromPhoto.Lap(1000, 330)), today).read();

        WorkoutFromPhoto.Found found = photos.find(athlete, screen, live);
        assertThat(found.where()).as("scelta dal suo «+»").isEqualTo(WorkoutFromPhoto.Where.ON_THE_ONE_WRITTEN);
        assertThat(found.activity().getId()).isEqualTo(live);
        WorkoutFromPhoto.Found byTheHour = photos.find(athlete, screen);
        assertThat(byTheHour.where()).as("e trovata per giorno e ora").isEqualTo(WorkoutFromPhoto.Where.ON_THE_ONE_WRITTEN);
        assertThat(byTheHour.activity().getId()).isEqualTo(live);
        assertThat(photos.attach(athlete, live, screen)).isTrue();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM activities WHERE user_id = ?", Integer.class, athlete))
                .as("una corsa sola").isEqualTo(1);
        assertThat(jdbc.queryForMap("SELECT source, avg_hr, max_hr, avg_cadence, elevation_gain_m FROM activities "
                + "WHERE id = ?", live))
                .as("la seduta dal vivo resta sua").containsEntry("source", Activity.SOURCE_IN_APP)
                .as("e la foto porta il battito, la cadenza, il dislivello").containsEntry("avg_hr", 162)
                .containsEntry("max_hr", 181).containsEntry("avg_cadence", 87);
        assertThat(jdbc.queryForObject("SELECT distance_m FROM activities WHERE id = ?", java.math.BigDecimal.class, live))
                .as("i metri dell'orologio al posto di quelli del telefono").isEqualByComparingTo("7230");
        assertThat(jdbc.queryForObject("SELECT start_time FROM activities WHERE id = ?", java.sql.Timestamp.class, live)
                .toInstant()).as("l'inizio resta quello della seduta").isEqualTo(ran);
        assertThat(laps.find(live, athlete)).as("i giri della foto").hasSize(3);
        assertThat(photos.find(athlete, screen).where()).as("una seconda foto ci va sopra di nuovo")
                .isEqualTo(WorkoutFromPhoto.Where.ON_THE_ONE_WRITTEN);
        assertThat(photos.attach(athlete, live, screen)).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM activity_sources WHERE activity_id = ? AND provider = 'PHOTO'",
                Integer.class, live)).isEqualTo(1);
    }

    private UUID handWritten(Instant typedAt, double metres, int seconds) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s, "
                + "moving_time_s, distance_m, title, created_at) VALUES (?, ?, 'MANUAL', ?, ?, 'RUNNING', ?, ?, ?, "
                + "'Corsa', now())", id, athlete, id.toString(), java.sql.Timestamp.from(typedAt), seconds, seconds, metres);
        return id;
    }
}
