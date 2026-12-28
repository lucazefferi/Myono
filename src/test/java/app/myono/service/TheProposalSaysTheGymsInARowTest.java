package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.PlannedSession;
import app.myono.model.SportType;

/**
 * La proposta del piano dice le palestre in giorni di fila (06/11, Davide: <i>«Anche palestre di fila deve essere
 * segnalato»</i>): ogni coppia una volta, anche a cavallo di due mesi; una palestra fra due corse no.
 */
class TheProposalSaysTheGymsInARowTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private static PlannedSession one(SportType sport, LocalDate day) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(sport, day, null, null, (short) 60, null, "Seduta");
        return session;
    }

    @Test
    @DisplayName("mer 11 e gio 12 sono una coppia, ven 30 e sab 1 anche, con il mese; palestra, corsa, palestra no")
    void thePairsAreSaid() {
        LocalDate wednesday = LocalDate.of(2026, 11, 11);
        List<String> pairs = PlanProposals.gymsInARow(List.of(
                one(SportType.STRENGTH, wednesday), one(SportType.STRENGTH, wednesday.plusDays(1)),
                one(SportType.STRENGTH, wednesday.plusDays(3)), one(SportType.RUNNING, wednesday.plusDays(4)),
                one(SportType.STRENGTH, wednesday.plusDays(5)),
                one(SportType.STRENGTH, LocalDate.of(2026, 11, 30)), one(SportType.STRENGTH, LocalDate.of(2026, 12, 1))),
                Locale.ITALIAN);
        assertThat(pairs).containsExactly("mer 11 – gio 12 nov", "lun 30 nov – mar 1 dic");
    }

    /** The strength test of week one takes the back card's Monday, and that card starts on another card's Thursday (28/12). */
    @Test
    @DisplayName("il giorno di una scheda è quello di quasi tutte le settimane, non quello della prima")
    void aCardSaysItsUsualDay() {
        LocalDate thursday = LocalDate.of(2026, 12, 31);
        assertThat(PlanProposals.usualDayOf(List.of(thursday, LocalDate.of(2027, 1, 4), LocalDate.of(2027, 1, 11))))
                .as("due lunedì contro un giovedì").isEqualTo(LocalDate.of(2027, 1, 4));
        assertThat(PlanProposals.usualDayOf(List.of(LocalDate.of(2027, 1, 4), thursday))).as("alla pari, il primo")
                .isEqualTo(thursday);
        assertThat(PlanProposals.usualDayOf(List.of())).as("non è in calendario").isNull();
    }
}
