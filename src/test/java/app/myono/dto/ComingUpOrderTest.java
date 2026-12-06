package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.EventKind;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;

/** La fila delle carte sotto la settimana in «Piano di allenamento» ({@link ComingUp#order}). */
class ComingUpOrderTest {

    /** Lunedi' 2 novembre 2026. */
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 2);

    private static AthleteEventView test(long inDays, String name, SportType sport) {
        return new AthleteEventView(UUID.randomUUID(), TODAY.plusDays(inDays), EventKind.TEST, name, null, sport, inDays,
                null, null, null, false);
    }

    private static PlannedSessionView session(LocalDate day, SportType sport) {
        return new PlannedSessionView(UUID.randomUUID(), sport, day, null, null, null, null, null, null,
                PlannedStatus.PLANNED, null, null);
    }

    /**
     * I test valgono come un allenamento (Luca, 07/11: «Se oggi c'è un test, mi dice oggi c'è il test, prossima seduta, o
     * l'allenamento che c'è dopo, o l'eventuale test che c'è dopo»): in cima la cosa più vicina, sotto la cosa dopo, e basta.
     */
    @Test
    @DisplayName("la fila: il test di oggi, poi la seduta o il test che viene dopo, e niente altro")
    void testsAreSessionsInTheQueue() {
        AthleteEventView today = test(0, "Test dei 5 km", SportType.RUNNING);
        AthleteEventView inThree = test(3, "Test dei 5 km", SportType.RUNNING);
        AthleteEventView inFive = test(5, "Test di forza", SportType.STRENGTH);
        LocalDate gym = TODAY.plusDays(2);
        LocalDate run = TODAY.plusDays(4);
        List<DayPlan> days = List.of(new DayPlan(gym, List.of(session(gym, SportType.STRENGTH))),
                new DayPlan(run, List.of(session(run, SportType.RUNNING))));

        ComingUp.Order order = ComingUp.order(List.of(inFive, today, inThree), days, gym);
        assertThat(order.leadTest()).isEqualTo(today);
        assertThat(order.leadDay()).isNull();
        assertThat(order.nextDay()).as("la palestra fra due giorni viene prima del test fra tre").isEqualTo(gym);
        assertThat(order.nextTest()).as("gli altri test non hanno una carta").isNull();

        ComingUp.Order fromTheGym = ComingUp.order(List.of(inThree, inFive), days, gym);
        assertThat(fromTheGym.leadDay()).isEqualTo(gym);
        assertThat(fromTheGym.nextTest()).as("dopo la palestra, il test").isEqualTo(inThree);
        assertThat(fromTheGym.nextDay()).isNull();

        ComingUp.Order sameDay = ComingUp.order(List.of(inThree), List.of(new DayPlan(inThree.eventOn(),
                List.of(session(inThree.eventOn(), SportType.STRENGTH)))), inThree.eventOn());
        assertThat(sameDay.leadTest()).isEqualTo(inThree);
        assertThat(sameDay.leadDay()).as("lo stesso giorno, in cima tutti e due").isEqualTo(inThree.eventOn());
    }

    /** Luca, 06/12: «quella del check-up che prende il primo posto e sotto rimane solo la prossima in programma». */
    @Test
    @DisplayName("dietro il check-up resta solo la cosa in cima")
    void behindTheCheckUp() {
        LocalDate gym = TODAY.plusDays(2);
        AthleteEventView inThree = test(3, "Test dei 5 km", SportType.RUNNING);
        ComingUp.Order order = ComingUp.order(List.of(inThree), List.of(new DayPlan(gym, List.of(session(gym,
                SportType.STRENGTH)))), gym).behindTheCheckUp();

        assertThat(order.leadDay()).isEqualTo(gym);
        assertThat(order.nextTest()).isNull();
        assertThat(order.nextDay()).isNull();
    }
}
