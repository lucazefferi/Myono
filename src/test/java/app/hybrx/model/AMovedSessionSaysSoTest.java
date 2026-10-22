package app.hybrx.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Una seduta spostata lo dice (V171).</b>
 *
 * <p>Luca, 22/10: le osservazioni devono dire <i>«se sposta spesso delle sedute»</i>, e fino a qui una seduta spostata
 * non lo diceva - {@code touched} lo dice anche una nota cambiata. Spostata vuol dire su un altro giorno, dopo la
 * nascita: trascinata, o cambiata dal foglio. Scritta la prima volta, o rimessa sullo stesso giorno, non lo è.
 */
class AMovedSessionSaysSoTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 19);

    private static PlannedSession born() {
        PlannedSession session = new PlannedSession(UUID.randomUUID());
        session.describe(SportType.RUNNING, MONDAY, null, null, null, null, null);
        session.written();
        return session;
    }

    @Test
    @DisplayName("trascinata su un altro giorno e' spostata, sullo stesso giorno no")
    void aDragToAnotherDayIsAMove() {
        PlannedSession same = born();
        same.moveTo(MONDAY);
        assertThat(same.isMoved()).isFalse();

        PlannedSession moved = born();
        moved.moveTo(MONDAY.plusDays(2));
        assertThat(moved.isMoved()).isTrue();
        moved.moveTo(MONDAY);
        assertThat(moved.isMoved()).as("rimessa al suo posto resta una seduta che e' stata spostata").isTrue();
    }

    @Test
    @DisplayName("il foglio che cambia il giorno sposta; la nascita e il foglio che cambia solo la nota no")
    void theSheetMovesOnlyWhenTheDayChanges() {
        PlannedSession fresh = new PlannedSession(UUID.randomUUID());
        fresh.describe(SportType.RUNNING, MONDAY, null, null, null, null, null);
        assertThat(fresh.isMoved()).as("la nascita non e' uno spostamento").isFalse();

        PlannedSession noted = born();
        noted.describe(SportType.RUNNING, MONDAY, null, null, null, null, "con calma");
        assertThat(noted.isMoved()).isFalse();
        assertThat(noted.isTouched()).isTrue();

        PlannedSession rescheduled = born();
        rescheduled.describe(SportType.RUNNING, MONDAY.plusDays(1), null, null, null, null, null);
        assertThat(rescheduled.isMoved()).isTrue();
    }
}
