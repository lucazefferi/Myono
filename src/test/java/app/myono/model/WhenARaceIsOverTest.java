package app.myono.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Quando una gara è finita — che è l'unica cosa che decide se chiedere il risultato.
 *
 * <p>Chiederlo alle nove del mattino a chi ha davanti quattro ore di maratona è la cosa più fuori
 * luogo che l'applicazione possa fare, e sarebbe successo di sicuro: una data senza ora è una data
 * che «è oggi» dalla mezzanotte.
 *
 * <p>Il conto sta in Java e non in SQL né in un prompt — è la regola di questo progetto su ogni
 * numero derivato — quindi è qui che si verifica.
 */
class WhenARaceIsOverTest {

    private static final LocalDate DOMENICA = LocalDate.of(2026, 10, 11);

    @Test
    @DisplayName("ora più durata: una maratona che parte alle 9 finisce alle 13")
    void anHourAndALengthMakeAnEnd() {
        AthleteEvent race = race();
        race.planTiming(LocalTime.of(9, 0), (short) 240);

        assertThat(race.endsAt()).isEqualTo(LocalDateTime.of(2026, 10, 11, 13, 0));
    }

    @Test
    @DisplayName("senza durata la giornata finisce a mezzanotte, non alla partenza")
    void withoutALengthTheDayEndsAtMidnight() {
        AthleteEvent race = race();
        race.planTiming(LocalTime.of(9, 0), null);

        // Non le 9: chiedere "com'è andata" un minuto dopo il via è peggio che chiedere tardi.
        assertThat(race.endsAt()).isEqualTo(DOMENICA.plusDays(1).atStartOfDay());
    }

    @Test
    @DisplayName("senza ora si parte da mezzanotte, quindi l'avviso arriva tardi e non sbagliato")
    void withoutAnHourItAsksLateRatherThanWrong() {
        AthleteEvent race = race();
        race.planTiming(null, (short) 240);

        // Mezzanotte più quattro ore: le 4 del mattino. Tardi rispetto a una gara delle 9, ma mai
        // prima che sia finita, che è il verso in cui conviene sbagliare.
        assertThat(race.endsAt()).isEqualTo(LocalDateTime.of(2026, 10, 11, 4, 0));
    }

    @Test
    @DisplayName("e una data senza niente finisce a fine giornata")
    void aBareDateEndsWithTheDay() {
        assertThat(race().endsAt()).isEqualTo(DOMENICA.plusDays(1).atStartOfDay());
    }

    @Test
    @DisplayName("un intervento e un rientro non finiscono con un numero, e non si chiedono")
    void notEverythingHasAResult() {
        for (EventKind kind : EventKind.values()) {
            AthleteEvent event = new AthleteEvent(
                    UUID.randomUUID(), DOMENICA, kind, "Qualcosa", null, SportType.RUNNING);
            assertThat(event.endsAt() != null)
                    .as(kind + ": ha un risultato da chiedere?")
                    .isEqualTo(kind == EventKind.RACE || kind == EventKind.TEST);
        }
    }

    private static AthleteEvent race() {
        return new AthleteEvent(UUID.randomUUID(), DOMENICA, EventKind.RACE,
                "Maratona di Venezia", null, SportType.RUNNING);
    }
}
