package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteNow;
import app.myono.dto.BoxAdvice;
import app.myono.service.DashboardCommentService.LoadDue;

/**
 * Quando il consiglio in testa si riscrive (01/12, Luca): il primo dopo il check-up, o dalle 13 senza; il sonno al mattino,
 * al più due scritture; le 13 e le 20 solo se un fatto si è mosso; un allenamento subito; dopo un turno di chat nella spesa
 * dell'atleta. Fino ad allora a ogni fatto mosso, e un atleta attivo arrivava a cinque-otto riscritture al giorno.
 */
class TheHeadlineWaitsForItsMomentsTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);
    private static final String SHARED = "i-fatti-di-sempre";

    private static AthleteNow at(int hour, int minute) {
        return new AthleteNow(ROME, TODAY, LocalTime.of(hour, minute));
    }

    /** Il consiglio scritto oggi a quell'ora, con quelle scritture, sui fatti dati. */
    private static BoxAdvice written(int hour, int writes, String facts) {
        return new BoxAdvice("<p>Oggi facile.</p>", TODAY.atTime(hour, 0).atZone(ROME).toInstant(), TODAY, false, writes,
                facts);
    }

    private static String facts(String shared, boolean sleep, String checkUp) {
        return DashboardCommentService.loadFingerprint(shared, sleep, checkUp);
    }

    @Test
    @DisplayName("il primo del giorno aspetta il check-up; con il check-up si scrive; dalle 13 anche senza")
    void theFirstWaitsForTheCheckUp() {
        String now = facts(SHARED, true, "");
        BoxAdvice yesterday = new BoxAdvice("<p>Ieri.</p>", Instant.parse("2026-11-30T18:00:00Z"), TODAY.minusDays(1),
                false, 1, now);

        assertThat(DashboardCommentService.loadDue(yesterday, now, at(9, 0), false, () -> false))
                .isEqualTo(LoadDue.AFTER_THE_CHECK_UP);
        assertThat(DashboardCommentService.loadDue(null, now, at(9, 0), false, () -> false))
                .as("nemmeno uno scritto").isEqualTo(LoadDue.AFTER_THE_CHECK_UP);
        assertThat(DashboardCommentService.loadDue(yesterday, now, at(9, 0), true, () -> false))
                .as("fatto il check-up").isEqualTo(LoadDue.AUTOMATIC);
        assertThat(DashboardCommentService.loadDue(yesterday, now, at(13, 0), false, () -> false))
                .as("alle 13 senza check-up").isEqualTo(LoadDue.AUTOMATIC);
    }

    @Test
    @DisplayName("alle 13 e alle 20 solo se un fatto si è mosso; fra le due finestre un fatto aspetta")
    void theWindowsRewriteOnlyWhatMoved() {
        String morning = facts(SHARED, true, "-c1");
        String moved = facts("la-settimana-si-e-mossa", true, "-c1");

        assertThat(DashboardCommentService.loadDue(written(9, 1, morning), morning, at(13, 30), true, () -> false))
                .as("le 13, niente di mosso").isEqualTo(LoadDue.KEEP);
        assertThat(DashboardCommentService.loadDue(written(9, 1, morning), moved, at(11, 0), true, () -> false))
                .as("mosso alle 11: aspetta le 13").isEqualTo(LoadDue.KEEP);
        assertThat(DashboardCommentService.loadDue(written(9, 1, morning), moved, at(13, 30), true, () -> false))
                .as("le 13, mosso").isEqualTo(LoadDue.AUTOMATIC);
        assertThat(DashboardCommentService.loadDue(written(14, 2, morning), moved, at(17, 0), true, () -> false))
                .as("scritto alle 14, mosso alle 17: aspetta le 20").isEqualTo(LoadDue.KEEP);
        assertThat(DashboardCommentService.loadDue(written(14, 2, morning), moved, at(20, 15), true, () -> false))
                .as("le 20, mosso").isEqualTo(LoadDue.AUTOMATIC);
        assertThat(DashboardCommentService.loadDue(written(20, 3, morning), moved, at(22, 0), true, () -> false))
                .as("dopo l'ultimo delle 20, niente fino a domani").isEqualTo(LoadDue.KEEP);
    }

    @Test
    @DisplayName("il sonno arrivato al mattino riscrive, al più due scritture; dopo le 13 lo legge la finestra")
    void theSleepRewritesTheMorning() {
        String without = facts(SHARED, false, "-c1");
        String with = facts(SHARED, true, "-c1");

        assertThat(DashboardCommentService.loadDue(written(8, 1, without), with, at(10, 0), true, () -> false))
                .isEqualTo(LoadDue.AUTOMATIC);
        assertThat(DashboardCommentService.loadDue(written(8, 2, without), with, at(10, 0), true, () -> false))
                .as("due scritture stamattina").isEqualTo(LoadDue.KEEP);
    }

    @Test
    @DisplayName("un allenamento (segnato) subito; un check-up rifatto subito; un fatto mosso dopo la chat nella spesa dell'atleta")
    void theEventsThatDoNotWait() {
        String morning = facts(SHARED, true, "-c1");
        BoxAdvice stale = new BoxAdvice("<p>Oggi facile.</p>", TODAY.atTime(9, 0).atZone(ROME).toInstant(), TODAY, true, 1,
                morning);
        assertThat(DashboardCommentService.loadDue(stale, morning, at(10, 0), true, () -> false))
                .as("un allenamento arrivato").isEqualTo(LoadDue.AUTOMATIC);

        assertThat(DashboardCommentService.loadDue(written(9, 1, morning), facts(SHARED, true, "-c2"), at(10, 0), true,
                () -> false)).as("un check-up salvato di nuovo").isEqualTo(LoadDue.AUTOMATIC);

        String afterTheChat = facts("una-nota-dalla-chat", true, "-c1");
        assertThat(DashboardCommentService.loadDue(written(9, 1, morning), afterTheChat, at(10, 0), true, () -> true))
                .isEqualTo(LoadDue.ASKED);
        assertThat(DashboardCommentService.loadDue(written(9, 1, morning), morning, at(10, 0), true, () -> true))
                .as("una chat che non ha mosso niente").isEqualTo(LoadDue.KEEP);
    }

    @Test
    @DisplayName("un consiglio salvato prima del 01/12, senza la coda, alle 10 non si riscrive a vuoto")
    void anOldFingerprintIsNotARewrite() {
        String old = DashboardCommentService.storable(SHARED);
        assertThat(DashboardCommentService.loadDue(written(8, 1, old), facts(SHARED, false, ""), at(10, 0), true,
                () -> false)).as("niente sonno, niente check-up: aspetta").isEqualTo(LoadDue.KEEP);
        assertThat(facts(SHARED, true, "-c1762255860")).hasSizeLessThanOrEqualTo(64);
    }
}
