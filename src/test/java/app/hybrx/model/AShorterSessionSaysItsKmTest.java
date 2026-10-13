package app.hybrx.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una seduta accorciata dice i chilometri nuovi anche nella nota (Luca, 13/10, con la carta di oggi: «Fondo lento · 5 km
 * @ 5:48» sopra e «Chilometri 4 km» sotto, e il coach che rispondeva «4 km, non 5»).
 *
 * <p>{@link PlannedSession#resize} cambiava solo la colonna: la nota l'aveva scritta il piano con il numero di allora, e
 * l'accorciamento di un dolore o della settimana riorganizzata la lasciava com'era. Ora il numero vecchio seguito da «km»
 * diventa quello nuovo, una volta sola - il primo, che è quello del titolo - e niente altro della nota cambia.
 */
class AShorterSessionSaysItsKmTest {

    private static PlannedSession run(String km, String note) {
        PlannedSession session = new PlannedSession(UUID.randomUUID());
        session.describe(SportType.RUNNING, LocalDate.of(2026, 10, 13), null, new BigDecimal(km), null, null, note);
        return session;
    }

    @Test
    @DisplayName("«Fondo lento · 5 km @ 5:48» accorciata a 4 dice 4 km")
    void theTitleFollowsTheDistance() {
        PlannedSession session = run("5.00", "Fondo lento · 5 km @ 5:48");

        session.resize(new BigDecimal("4"), java.util.Locale.ITALIAN);

        assertThat(session.getNote()).isEqualTo("Fondo lento · 4 km @ 5:48");
        assertThat(session.getDistanceKm()).isEqualByComparingTo("4");
    }

    @Test
    @DisplayName("la nota del catalogo: il numero dei km cambia, il passo «/km» no")
    void thePaceStays() {
        PlannedSession session = run("5", "Corsa facile · 5 km a 5:48/km · Ritmo da conversazione.");

        session.resize(new BigDecimal("3.5"), java.util.Locale.ITALIAN);

        assertThat(session.getNote()).isEqualTo("Corsa facile · 3,5 km a 5:48/km · Ritmo da conversazione.");
    }

    @Test
    @DisplayName("solo il primo: «gli ultimi 2 km» di un lungo da 18 restano 2")
    void onlyTheFirst() {
        PlannedSession session = run("18", "Lungo · 18 km a 5:40/km · gli ultimi 2 km un po' più svelti, non 18 km tutti.");

        session.resize(new BigDecimal("15"), java.util.Locale.ITALIAN);

        assertThat(session.getNote()).startsWith("Lungo · 15 km a 5:40/km · gli ultimi 2 km")
                .endsWith("non 18 km tutti.");
    }

    @Test
    @DisplayName("una nota senza quei km resta com'è, e tornando indietro torna il numero di prima")
    void anythingElseStays() {
        PlannedSession free = run("5", "Sullo sterrato, con calma");
        free.resize(new BigDecimal("4"), java.util.Locale.ITALIAN);
        assertThat(free.getNote()).isEqualTo("Sullo sterrato, con calma");

        PlannedSession back = run("5", "Fondo lento · 5 km @ 5:48");
        back.resize(new BigDecimal("4"), java.util.Locale.ITALIAN);
        back.resize(new BigDecimal("5"), java.util.Locale.ITALIAN);
        assertThat(back.getNote()).isEqualTo("Fondo lento · 5 km @ 5:48");
    }
}
