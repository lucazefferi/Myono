package app.myono.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il giorno da cui l'atleta ha spostato a mano una seduta (V265, {@code moved_from}): una riscrittura del piano la conta
 * nella settimana da cui è partita. Spostata due volte dall'atleta resta il primo giorno; spostata dal coach non dice più
 * niente, e lo spostamento a mano dopo riparte dal giorno del coach (revisione del 30/11: restava il primo, e la riscrittura
 * la contava in una settimana che non era più la sua).
 */
class ASessionRemembersWhereItLeftTest {

    private static final LocalDate TUESDAY = LocalDate.of(2026, 12, 1);

    private static PlannedSession on(LocalDate day) {
        PlannedSession session = new PlannedSession(UUID.randomUUID());
        session.describe(SportType.RUNNING, day, null, null, null, null, "lento");
        return session;
    }

    @Test
    @DisplayName("spostata a mano due volte: il giorno di partenza è il primo")
    void twiceByHandKeepsTheFirst() {
        PlannedSession run = on(TUESDAY);
        run.moveByHand(TUESDAY.plusDays(1));
        run.moveByHand(TUESDAY.plusDays(3));
        assertThat(run.getMovedFrom()).isEqualTo(TUESDAY);
        assertThat(run.isMovedByHand()).isTrue();
    }

    @Test
    @DisplayName("spostata dal coach dopo l'atleta: il giorno di partenza se ne va, e a mano dopo riparte dal giorno del coach")
    void theCoachResetsIt() {
        PlannedSession run = on(TUESDAY);
        run.moveByHand(TUESDAY.plusDays(1));
        run.moveTo(TUESDAY.plusDays(6));
        assertThat(run.getMovedFrom()).as("il giorno l'ha scelto il coach").isNull();
        assertThat(run.isMovedByHand()).isFalse();
        run.moveByHand(TUESDAY.plusDays(7));
        assertThat(run.getMovedFrom()).as("riparte dal giorno del coach").isEqualTo(TUESDAY.plusDays(6));
    }

    @Test
    @DisplayName("trascinata sullo stesso giorno: niente spostato, niente giorno di partenza")
    void theSameDayIsNoMove() {
        PlannedSession run = on(TUESDAY);
        run.moveByHand(TUESDAY);
        assertThat(run.getMovedFrom()).isNull();
        assertThat(run.isMovedByHand()).isFalse();
    }
}
